package dev.apexbot.gui;

import dev.apexbot.network.FoodPackets.Food;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Saturation, exhaustion, and what the food in the player's hand would do, on Minecraft's own bars. The idea is from the mod AppleSkin.
 *
 * <p>Without this mod on the server, there is only what Minecraft tells: the saturation is sometimes a bit old, and there is no exhaustion.
 */
final class FoodOverlay {
	private static final int ICON = 9;
	private static final int ICONS = 10;
	private static final int STEP = 8;
	/** From the middle of the screen to the end of the bars, and from the bottom to their top. */
	private static final int HALF_WIDTH = 91;
	private static final int HEIGHT = 39;
	private static final int BAR_WIDTH = 81;
	private static final int LOW_HEALTH = 4;

	private static final float BRIGHTEST = 0.7F;
	private static final float EXHAUSTION_ALPHA = 0.7F;
	private static final float BACKGROUND_ALPHA = 0.3F;
	/** What the food would do comes and goes once in this many ticks. */
	private static final int PULSE = 30;

	/** With one of these, nobody can tell how much health the player will have. */
	private static final List<Holder<MobEffect>> HEALTH_EFFECTS = List.of(MobEffects.POISON, MobEffects.WITHER, MobEffects.REGENERATION);
	private static final Identifier EXHAUSTION = Identifier.fromNamespaceAndPath("apexbot", "hud/exhaustion");

	/** Low bars tremble. With the same seed as Minecraft, these are the same random numbers, so that everything here trembles along. */
	private final RandomSource random = RandomSource.create();
	private float exhaustion;
	private boolean isHealing = true;
	/** Since the player has food in the hand. */
	private int heldTicks;

	/** What the server says. */
	void update(final Player player, final Food food) {
		player.getFoodData().setSaturation(food.saturation());
		this.exhaustion = food.exhaustion();
		this.isHealing = food.isHealing();
	}

	void forget() {
		this.exhaustion = 0.0F;
		this.isHealing = true;
	}

	void tick() {
		Player player = player();
		this.heldTicks = player == null || this.heldMeal(player) == null ? 0 : this.heldTicks + 1;
	}

	private float alpha() {
		return (0.5F - 0.5F * (float)Math.cos(this.heldTicks * 2.0 * Math.PI / PULSE)) * BRIGHTEST;
	}

	/** Null if there is nothing to show, also while looking through somebody else's eyes, because nobody knows their saturation. */
	private static @Nullable Player player() {
		Minecraft client = Minecraft.getInstance();
		return Extra.SATURATION.isOn() && client.getCameraEntity() == client.player ? client.player : null;
	}

	/** The one in the main hand comes first, as when eating. Null if the player cannot eat now. */
	private @Nullable Meal heldMeal(final Player player) {
		for (ItemStack item : new ItemStack[] {player.getMainHandItem(), player.getOffhandItem()}) {
			Meal meal = Meal.of(item);
			if (meal != null && player.canEat(meal.canAlwaysEat())) {
				return meal;
			}
		}

		return null;
	}

	private static int ticks() {
		return Minecraft.getInstance().gui.hud.getGuiTicks();
	}

	// ---- Hearts ----

	void drawOnHealth(final GuiGraphicsExtractor graphics) {
		Player player = player();
		if (player == null) {
			return;
		}

		this.random.setSeed(ticks() * 312871);
		int health = Mth.ceil(player.getHealth());
		int absorption = Mth.ceil(player.getAbsorptionAmount());
		int hearts = Mth.ceil(Math.max(player.getMaxHealth(), health) / 2.0F) + Mth.ceil(absorption / 2.0F);
		int[] shaking = new int[hearts];
		for (int i = hearts - 1; i >= 0 && health + absorption <= LOW_HEALTH; i--) {
			shaking[i] = this.random.nextInt(2);
		}

		Meal meal = this.heldMeal(player);
		if (meal == null || player.level().getDifficulty() == Difficulty.PEACEFUL || HEALTH_EFFECTS.stream().anyMatch(player::hasEffect)) {
			return;
		}

		// Only what the food adds to what the player heals anyway
		int without = Mth.ceil(player.getHealth() + Meal.NONE.healing(player, this.exhaustion, this.isHealing));
		int after = Mth.ceil(player.getHealth() + meal.healing(player, this.exhaustion, this.isHealing));
		String kind = player.level().getLevelData().isHardcore() ? "hardcore_" : "";
		int rowHeight = Math.max(10 - (Mth.ceil((Math.max(player.getMaxHealth(), health) + absorption) / 2.0F / ICONS) - 2), 3);
		for (int i = without / 2; i * 2 < after && after > without; i++) {
			int x = graphics.guiWidth() / 2 - HALF_WIDTH + i % ICONS * STEP;
			int y = graphics.guiHeight() - HEIGHT - i / ICONS * rowHeight + shaking[i];
			draw(graphics, "heart/container" + (kind.isEmpty() ? "" : "_hardcore"), x, y, this.alpha() * BACKGROUND_ALPHA);
			draw(graphics, "heart/" + kind + (i * 2 + 1 == after ? "half" : "full"), x, y, this.alpha());
		}
	}

	// ---- Food ----

	void drawBehindFood(final GuiGraphicsExtractor graphics) {
		if (player() != null) {
			int width = (int)(Math.clamp(this.exhaustion / Meal.MAX_EXHAUSTION, 0.0F, 1.0F) * BAR_WIDTH);
			if (width > 0) {
				GuiParts.drawPart(graphics, EXHAUSTION, BAR_WIDTH, ICON, BAR_WIDTH - width, graphics.guiWidth() / 2 + HALF_WIDTH - width, graphics.guiHeight() - HEIGHT, width, EXHAUSTION_ALPHA);
			}
		}
	}

	void drawOnFood(final GuiGraphicsExtractor graphics) {
		Player player = player();
		if (player == null) {
			return;
		}

		int food = player.getFoodData().getFoodLevel();
		float saturation = player.getFoodData().getSaturationLevel();
		boolean isShaking = saturation <= 0.0F && ticks() % (food * 3 + 1) == 0;
		Meal meal = this.heldMeal(player);
		int foodAfter = meal == null ? food : meal.foodAfter(player);
		float saturationAfter = meal == null ? saturation : meal.saturationAfter(player);
		String kind = meal != null && meal.isBad() ? "_hunger" : "";
		for (int i = 0; i < ICONS; i++) {
			int x = graphics.guiWidth() / 2 + HALF_WIDTH - i * STEP - ICON;
			int y = graphics.guiHeight() - HEIGHT + (isShaking ? this.random.nextInt(3) - 1 : 0);
			drawOutline(graphics, saturation / 2.0F - i, x, y, 1.0F);
			if (i >= food / 2 && i * 2 < foodAfter && foodAfter > food) {
				draw(graphics, "food_empty" + kind, x, y, this.alpha() * BACKGROUND_ALPHA);
				draw(graphics, "food_" + (i * 2 + 1 == foodAfter ? "half" : "full") + kind, x, y, this.alpha());
			}

			if (saturationAfter > saturation && i >= (int)(saturation / 2.0F)) {
				drawOutline(graphics, saturationAfter / 2.0F - i, x, y, this.alpha());
			}
		}
	}

	/** @param filled how much of this icon, from 0 to 1 */
	private static void drawOutline(final GuiGraphicsExtractor graphics, final float filled, final int x, final int y, final float alpha) {
		int quarters = quarters(filled);
		if (quarters > 0) {
			GuiParts.drawPicture(graphics, Identifier.fromNamespaceAndPath("apexbot", "hud/saturation_" + quarters), x, y, ICON, ICON, alpha);
		}
	}

	/** Rounded up, so that even a little can be seen. */
	static int quarters(final float filled) {
		return Mth.ceil(Math.clamp(filled, 0.0F, 1.0F) * 4.0F);
	}

	private static void draw(final GuiGraphicsExtractor graphics, final String picture, final int x, final int y, final float alpha) {
		GuiParts.drawPicture(graphics, Identifier.withDefaultNamespace("hud/" + picture), x, y, ICON, ICON, alpha);
	}
}
