package dev.apexbot.teach;

import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where somebody was at the end of one tick of a {@link Recording}, and what they pressed in it.
 *
 * @param pos measured from the corner of the block they started on
 * @param keys sprint means that they really ran, whichever way they started it
 * @param flying as in creative mode
 * @param gliding with an elytra
 * @param foe the feet of the opponent, or null in a file from before that was written down
 */
public record Frame(Vec3 pos, float yaw, float pitch, Input keys, boolean onGround, boolean flying, boolean gliding, @Nullable Vec3 foe) {
	boolean hasKeys() {
		return this.keys.forward() || this.keys.backward() || this.keys.left() || this.keys.right() || this.keys.jump() || this.keys.shift();
	}
}
