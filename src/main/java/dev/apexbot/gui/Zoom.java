package dev.apexbot.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;

/**
 * Looks closer while a key is held. Minecraft already widens the view of a player who runs, by a number that changes in every tick and moves smoothly in between. This divides that number, and puts the real one back before
 * Minecraft goes on with it.
 */
final class Zoom {
	private static final KeyMapping KEY = new KeyMapping("key.apexbot.zoom", InputConstants.KEY_Z, MainMenu.CATEGORY);
	private static final float NORMAL = 4.0F;
	private static final float MOST = 50.0F;
	private static final float WHEEL_STEP = 1.25F;
	/** How much of the way in each tick, and what is close enough. */
	private static final float SPEED = 0.35F;
	private static final float CLOSE = 0.02F;

	private static float wanted = NORMAL;
	private static float zoom = 1.0F;
	/** What Minecraft would use. */
	private static float viewBefore;
	private static float view;
	/** While zoomed, the mouse is slower. This is the player's own setting, or negative if it is in use. */
	private static double mouseSpeed = -1.0;
	private static long slowSince;

	private Zoom() {
	}

	static void register() {
		KeyMappingHelper.registerKeyMapping(KEY);
		ClientTickEvents.START_CLIENT_TICK.register(client -> {
			if (zoom != 1.0F) {
				client.gameRenderer.mainCamera().fovModifier = view;
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(Zoom::tick);
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> restoreMouse(client.options));
		ClientHotbarScrollEvents.ALLOW.register((inventory, slotsAcross, slots, across, amount) -> {
			if (!isHeld()) {
				return true;
			}

			wanted = Math.clamp(wanted * (float)Math.pow(WHEEL_STEP, Math.signum(amount)), 1.0F, MOST);
			return false;
		});
	}

	private static boolean isHeld() {
		return Extra.ZOOM.isOn() && KEY.isDown() && Minecraft.getInstance().player != null;
	}

	private static void tick(final Minecraft client) {
		Camera camera = client.gameRenderer.mainCamera();
		float zoomBefore = zoom;
		viewBefore = zoomBefore == 1.0F ? camera.oldFovModifier : view;
		view = camera.fovModifier;
		if (isHeld()) {
			glide(wanted);
			slowMouse(client.options);
		} else {
			wanted = NORMAL;
			glide(1.0F);
			zoom = zoom - 1.0F < CLOSE ? 1.0F : zoom;
			restoreMouse(client.options);
		}

		if (zoom != 1.0F || zoomBefore != 1.0F) {
			camera.oldFovModifier = viewBefore / zoomBefore;
			camera.fovModifier = view / zoom;
		}
	}

	/** From 1 to 2 looks as far as from 2 to 4, so this multiplies instead of adding. */
	private static void glide(final float goal) {
		zoom *= (float)Math.pow(goal / zoom, SPEED);
	}

	/** So that things on the screen move past as fast as without zoom. */
	private static void slowMouse(final Options options) {
		if (mouseSpeed < 0.0) {
			mouseSpeed = options.sensitivity().get();
			slowSince = System.currentTimeMillis();
		}

		// Minecraft turns the player by the third power of this
		double real = (mouseSpeed * 0.6 + 0.2) / Math.cbrt(zoom);
		options.sensitivity().set(Math.max((real - 0.2) / 0.6, 0.0));
	}

	private static void restoreMouse(final Options options) {
		if (mouseSpeed >= 0.0) {
			options.sensitivity().set(mouseSpeed);
			mouseSpeed = -1.0;
			// F11, for example, saves all settings, and the slow mouse with them
			if (options.getFile().lastModified() >= slowSince) {
				options.save();
			}
		}
	}
}
