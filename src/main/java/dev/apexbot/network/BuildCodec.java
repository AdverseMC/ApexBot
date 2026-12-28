package dev.apexbot.network;

import dev.apexbot.build.Build;
import io.netty.buffer.ByteBuf;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * All blocks of a build, as small as possible: how far each is from the one before it, and the number that Minecraft gives to that kind of block.
 * As blocks are saved in rows, this is mostly 4 bytes for each.
 */
final class BuildCodec implements StreamCodec<ByteBuf, Build> {
	@Override
	public void encode(final ByteBuf out, final Build build) {
		writeStep(out, BlockPos.ZERO, build.size());
		VarInt.write(out, build.blocks().size());
		BlockPos last = BlockPos.ZERO;
		for (Map.Entry<BlockPos, BlockState> block : build.blocks().entrySet()) {
			writeStep(out, last, block.getKey());
			VarInt.write(out, Block.getId(block.getValue()));
			last = block.getKey();
		}
	}

	@Override
	public Build decode(final ByteBuf in) {
		Vec3i size = readStep(in, BlockPos.ZERO);
		int count = VarInt.read(in);
		Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
		BlockPos last = BlockPos.ZERO;
		for (int i = 0; i < count; i++) {
			last = readStep(in, last);
			blocks.put(last, Block.stateById(VarInt.read(in)));
		}

		return new Build(size, blocks);
	}

	private static void writeStep(final ByteBuf out, final Vec3i from, final Vec3i to) {
		writeSigned(out, to.getX() - from.getX());
		writeSigned(out, to.getY() - from.getY());
		writeSigned(out, to.getZ() - from.getZ());
	}

	private static BlockPos readStep(final ByteBuf in, final BlockPos from) {
		return from.offset(readSigned(in), readSigned(in), readSigned(in));
	}

	/** 0, -1, 1, -2, 2 become 0, 1, 2, 3, 4, because small numbers take less room, but negative ones do not. */
	private static void writeSigned(final ByteBuf out, final int number) {
		VarInt.write(out, number << 1 ^ number >> 31);
	}

	private static int readSigned(final ByteBuf in) {
		int number = VarInt.read(in);
		return number >>> 1 ^ -(number & 1);
	}
}
