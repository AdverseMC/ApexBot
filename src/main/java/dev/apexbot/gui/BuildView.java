package dev.apexbot.gui;

import dev.apexbot.build.Build;
import dev.apexbot.gui.BuildPicture.Look;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/** A build in 3D. */
final class BuildView extends ModelView {
	/** From the south. */
	static final float FIRST_TURN = 210.0F;
	static final float FIRST_TILT = 30.0F;
	/** In pixels of the menu. */
	private static final double MAX_BLOCK_SIZE = 64.0;
	private static final int GAP = 4;

	private final Build build;
	private final Biome biome;
	private int layers;
	private @Nullable BuildModel model;
	/** Null if the model is up to date. */
	private @Nullable CompletableFuture<BuildModel> nextModel;

	BuildView(final String name, final Build build, final Biome biome) {
		super(name, FIRST_TURN, FIRST_TILT, MAX_BLOCK_SIZE);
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
			this.nextModel = BuildModel.make(this.build, this.layers, this.biome);
		}
	}

	/** So that it always fits with its compass, however far it is turned. */
	@Override
	double fittingScale() {
		double width = Math.hypot(this.build.size().getX(), this.build.size().getZ()) + 2.0 * BuildCompass.reach(this.build.size());
		double angle = Math.toRadians(FIRST_TILT);
		double height = width * Math.sin(angle) + this.build.size().getY() * Math.cos(angle);
		return Math.min((this.width - 2 * GAP) / width, (this.height - 2 * GAP) / height);
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		this.updateModel();
		if (this.model == null || this.model.isTooMuch()) {
			String text = this.model == null ? "Loading..." : "Too much to show at once. Try fewer layers";
			graphics.centeredText(Minecraft.getInstance().font, text, this.getX() + this.width / 2, this.getY() + this.height / 2, Style.LILAC);
			return;
		}

		Look look = new Look(this.model, this.turn, this.tilt, (float)this.scale(), this.moveX, this.moveY, true);
		BuildPicture.draw(graphics, look, this.getX(), this.getY(), this.getRight(), this.getBottom());
	}
}
