package dev.apexbot.gui;

import com.google.common.collect.Ordering;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;

/** The level and the time left on each potion effect in the corner of the screen. */
final class EffectTimers {
	/** Where Minecraft draws the icons. */
	private static final int ICON = 24;
	private static final int DISTANCE = 25;
	private static final int TOP = 1;
	private static final int DEMO = 15;
	private static final int SECOND_ROW = 26;

	private static final float SCALE = 0.75F;
	private static final float MARGIN = 2.5F;
	private static final int DIGIT_HEIGHT = 7;
	private static final int COLOR = 0xCCFFFFFF;
	private static final int ENDING = 0xFFFF0000;
	private static final int ENDING_SECONDS = 20;
	/** Minecraft has Roman numerals up to here. */
	private static final int MAX_NUMERAL = 10;

	private EffectTimers() {
	}

	static void draw(final GuiGraphicsExtractor graphics) {
		Minecraft client = Minecraft.getInstance();
		Screen screen = client.gui.screen();
		// The inventory shows them itself, with times
		if (!Extra.EFFECT_TIMERS.isOn() || client.player == null || screen != null && screen.showsActiveEffects()) {
			return;
		}

		float tickRate = client.player.level().tickRateManager().tickrate();
		int good = 0;
		int bad = 0;
		for (MobEffectInstance effect : Ordering.natural().reverse().sortedCopy(client.player.getActiveEffects())) {
			if (!effect.showIcon()) {
				continue;
			}

			boolean isGood = effect.getEffect().value().isBeneficial();
			int x = graphics.guiWidth() - DISTANCE * (isGood ? ++good : ++bad);
			int y = TOP + (client.isDemo() ? DEMO : 0) + (isGood ? 0 : SECOND_ROW);
			String level = level(effect.getAmplifier() + 1);
			drawSmall(graphics, client.font, level, x + ICON - MARGIN - (client.font.width(level) - 1) * SCALE, y + MARGIN, COLOR);
			// Those of a beacon start over all the time
			if (!effect.isAmbient()) {
				int seconds = (int)(effect.getDuration() / tickRate);
				boolean isEnding = !effect.isInfiniteDuration() && seconds <= ENDING_SECONDS;
				drawSmall(graphics, client.font, effect.isInfiniteDuration() ? "\u221E" : time(seconds), x + MARGIN, y + ICON - MARGIN - DIGIT_HEIGHT * SCALE, isEnding ? ENDING : COLOR);
			}
		}
	}

	/** Nothing for the first. */
	private static String level(final int level) {
		return level <= 1 ? "" : level <= MAX_NUMERAL ? Component.translatable("enchantment.level." + level).getString() : String.valueOf(level);
	}

	/** Such as 45, 1:05, or 2h. */
	static String time(final int seconds) {
		if (seconds < 60) {
			return String.valueOf(seconds);
		}

		return seconds < 3600 ? seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60 : seconds / 3600 + "h";
	}

	private static void drawSmall(final GuiGraphicsExtractor graphics, final Font font, final String text, final float x, final float y, final int color) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(SCALE, SCALE);
		graphics.text(font, text, 0, 0, color, false);
		graphics.pose().popMatrix();
	}
}
