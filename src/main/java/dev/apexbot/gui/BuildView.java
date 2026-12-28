package dev.apexbot.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.apexbot.build.Build;
import dev.apexbot.gui.BuildPicture.Look;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.util.CommonColors;
import net.minecraft.util.Util;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;
import org.joml.Matrix3x2f;

/** A build in 3D. The left mouse button turns it, the right one moves it, and the mouse wheel zooms. */
final class BuildView extends DrawnWidget {
	private static final float DEGREES_PER_PIXEL = 0.75F;
	/** For each step of the mouse wheel. */
	private static final double ZOOM_STEP = 1.2;
	private static final double MIN_ZOOM = 0.5;
	/** In pixels of the menu. */
	private static final double MAX_BLOCK_SIZE = 64.0;
	private static final int GAP = 4;

	private final Build build;
	private final Biome biome;
	private int layers;
	private @Nullable BuildModel model;
	/** Null if the model is up to date. */
	private @Nullable CompletableFuture<BuildModel> nextModel;
	/** At first, from the south. */
	private float turn = 210.0F;
	private float tilt = 30.0F;
	/** 1 if all of it fits. */
	private double zoom = 1.0;
	/** In blocks. */
	private float moveX;
	private float moveY;

	BuildView(final String name, final Build build, final Biome biome) {
		super(0, 0, Component.literal(name));
		this.active = true;
		this.build = build.complete();
		this.biome = biome;
		this.layers = build.size().getY();
	}

	/** Leaves out everything above. */
	void setLayers(final int layers) {
		this.layers = layers;
	}

	private void updateModel() {
		if (this.nextModel != null && this.nextModel.isDone()) {
			this.model = this.nextModel.join();
			this.nextModel = null;
		}

		if (this.nextModel == null && (this.model == null || this.model.layers != this.layers)) {
			int wanted = this.layers;
			this.nextModel = CompletableFuture.supplyAsync(() -> new BuildModel(this.build, wanted, this.biome, Minecraft.getInstance()), Util.backgroundExecutor());
		}
	}

	/** So that it always fits with its compass, however far it is turned. */
	private double fittingScale() {
		double width = Math.hypot(this.build.size().getX(), this.build.size().getZ()) + 2.0 * BuildCompass.reach(this.build.size());
		double angle = Math.toRadians(30.0);
		double height = width * Math.sin(angle) + this.build.size().getY() * Math.cos(angle);
		return Math.min((this.width - 2 * GAP) / width, (this.height - 2 * GAP) / height);
	}

	private double scale() {
		return Math.min(this.fittingScale() * this.zoom, MAX_BLOCK_SIZE);
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		this.updateModel();
		if (this.model == null || this.model.isTooMuch()) {
			String text = this.model == null ? "Loading..." : "Too much to show at once. Try fewer layers";
			graphics.centeredText(Minecraft.getInstance().font, text, this.getX() + this.width / 2, this.getY() + this.height / 2, CommonColors.LIGHT_GRAY);
			return;
		}

		Look look = new Look(this.model, this.turn, this.tilt, (float)this.scale(), this.moveX, this.moveY);
		graphics.guiRenderState.addPicturesInPictureState(new BuildPicture(look, this.getX(), this.getY(), this.getRight(), this.getBottom(), new Matrix3x2f(graphics.pose())));
	}

	@Override
	protected boolean isValidClickButton(final MouseButtonInfo button) {
		return button.button() == InputConstants.MOUSE_BUTTON_LEFT || button.button() == InputConstants.MOUSE_BUTTON_RIGHT;
	}

	@Override
	public void playDownSound(final SoundManager sounds) {
		// It is no button
	}

	@Override
	protected void onDrag(final MouseButtonEvent event, final double x, final double y) {
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			this.moveX += (float)(x / this.scale());
			this.moveY += (float)(y / this.scale());
		} else {
			this.turn += (float)x * DEGREES_PER_PIXEL;
			this.tilt = (float)Math.clamp(this.tilt + y * DEGREES_PER_PIXEL, -90.0, 90.0);
		}
	}

	@Override
	public boolean mouseScrolled(final double x, final double y, final double scrollX, final double scrollY) {
		this.zoom = Math.clamp(this.zoom * Math.pow(ZOOM_STEP, scrollY), MIN_ZOOM, Math.max(1.0, MAX_BLOCK_SIZE / this.fittingScale()));
		return true;
	}
}
