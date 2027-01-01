package dev.apexbot.gui;

import dev.apexbot.gui.MovePicture.Camera;
import dev.apexbot.teach.Act;
import dev.apexbot.teach.Frame;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A move in 3D at one moment, and above it what happens right then. */
final class MoveView extends ModelView {
	private static final float FIRST_TILT = 22.0F;
	/** From the side, but not quite, so that they do not hide each other. */
	private static final float ASIDE = 25.0F;
	/** In pixels of the menu. */
	private static final double MAX_BLOCK_SIZE = 90.0;
	private static final double MAX_FIRST_BLOCK_SIZE = 40.0;
	/** If all of it does not fit in this size, the picture follows whoever does it. Smaller people could not be seen well. */
	private static final double MIN_BLOCK_SIZE = 7.0;
	/** When it follows. */
	private static final double FOLLOWING_BLOCK_SIZE = 16.0;
	private static final int TEXT_HEIGHT = 18;
	private static final int GAP = 6;
	/** When following, it looks at the middle of the way during this many ticks before and after. */
	private static final int SMOOTH_TICKS = 12;
	/** Above somebody's feet. */
	private static final double ICON_HEIGHT = 2.5;

	private final Replay replay;
	private final Vec3 middle;
	/** What all of it takes on the screen if a block is 1 wide: half its size, and how far to move it so that there is as much free on each side. */
	private final double halfWidth;
	private final double halfHeight;
	private final float shiftX;
	private final float shiftY;
	private double time;
	private boolean showsPath;

	MoveView(final String name, final Replay replay) {
		super(name, firstTurn(replay), FIRST_TILT, MAX_BLOCK_SIZE);
		this.replay = replay;
		AABB all = replay.stage.bounds;
		this.middle = all.getCenter();
		Camera camera = new Camera(this.middle, this.turn, FIRST_TILT, 1.0F, 0.0F, 0.0F);
		double left = 0.0;
		double right = 0.0;
		double top = 0.0;
		double bottom = 0.0;
		for (Frame frame : replay.recording.frames()) {
			for (Vec3 feet : frame.foe() == null ? List.of(frame.pos()) : List.of(frame.pos(), frame.foe())) {
				for (Vec3 end : List.of(feet, feet.add(0.0, 2.0, 0.0))) {
					double[] place = camera.place(end);
					left = Math.min(left, place[0]);
					right = Math.max(right, place[0]);
					top = Math.min(top, place[1]);
					bottom = Math.max(bottom, place[1]);
				}
			}
		}

		this.halfWidth = (right - left) / 2.0 + 0.6;
		this.halfHeight = (bottom - top) / 2.0 + 0.3;
		this.shiftX = (float)-(left + right) / 2.0F;
		this.shiftY = (float)-(top + bottom) / 2.0F;
	}

	/** With the opponent at the right. */
	private static float firstTurn(final Replay replay) {
		Frame first = replay.recording.frames().getFirst();
		Vec3 end = first.foe() != null ? first.foe() : replay.recording.frames().getLast().pos();
		Vec3 way = end.subtract(first.pos());
		double angle = way.horizontalDistance() < 0.5 ? first.yaw() + 90.0 : Math.toDegrees(Math.atan2(way.z, way.x));
		return (float)angle + 180.0F - ASIDE;
	}

	void show(final double timeNow, final boolean showsPathNow) {
		this.time = timeNow;
		this.showsPath = showsPathNow;
	}

	private ScreenRectangle picture() {
		return new ScreenRectangle(this.getX(), this.getY() + TEXT_HEIGHT, this.width, this.height - TEXT_HEIGHT);
	}

	private double completeScale() {
		ScreenRectangle area = this.picture();
		return Math.min((area.width() / 2.0 - GAP) / this.halfWidth, (area.height() / 2.0 - GAP) / this.halfHeight);
	}

	@Override
	double fittingScale() {
		return this.isFollowing() ? FOLLOWING_BLOCK_SIZE : Math.min(this.completeScale(), MAX_FIRST_BLOCK_SIZE);
	}

	private boolean isFollowing() {
		return this.completeScale() < MIN_BLOCK_SIZE;
	}

	private Vec3 center() {
		if (!this.isFollowing()) {
			return this.middle;
		}

		Vec3 sum = Vec3.ZERO;
		for (int i = -SMOOTH_TICKS; i <= SMOOTH_TICKS; i++) {
			sum = sum.add(this.replay.person(Math.clamp(this.time + i, 0.0, this.replay.length())));
		}

		return sum.scale(1.0 / (2 * SMOOTH_TICKS + 1)).add(0.0, 1.0, 0.0);
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		ScreenRectangle area = this.picture();
		boolean isFollowing = this.isFollowing();
		Camera camera = new Camera(this.center(), this.turn, this.tilt, (float)this.scale(), this.moveX + (isFollowing ? 0.0F : this.shiftX), this.moveY + (isFollowing ? 0.0F : this.shiftY));
		MovePicture.draw(graphics, this.replay.at(this.time), camera, this.showsPath, area);
		Act now = this.replay.actAt(this.time);
		if (this.showsPath) {
			graphics.enableScissor(area.left(), area.top(), area.right(), area.bottom());
			for (Act act : this.replay.recording.acts()) {
				if (act.kind() != Act.Kind.HOLD) {
					double[] place = camera.place(this.replay.person(act.tick()).add(0.0, ICON_HEIGHT, 0.0));
					int x = area.left() + area.width() / 2 + (int)Math.round(place[0]) - ActText.ICON_SIZE / 2;
					int y = area.top() + area.height() / 2 + (int)Math.round(place[1]) - ActText.ICON_SIZE;
					ActText.drawIcon(graphics, act, x, y, act == now);
				}
			}

			graphics.disableScissor();
		}

		Font font = Minecraft.getInstance().font;
		String clock = String.format(Locale.ROOT, "%.1f of %.1f s", Math.min(this.time, this.replay.length()) / 20.0, this.replay.length() / 20.0);
		graphics.text(font, clock, this.getRight() - font.width(clock), this.getY() + 4, Style.LILAC);
		if (now != null) {
			graphics.item(ActText.icon(now), this.getX(), this.getY());
			graphics.text(font, Box.shorten(ActText.describe(now, this.replay.recording.frames()), this.width - font.width(clock) - 30), this.getX() + 20, this.getY() + 4, Style.WHITE);
		}
	}
}
