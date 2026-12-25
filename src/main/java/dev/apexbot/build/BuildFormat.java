package dev.apexbot.build;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Builds as JSON. {@code palette} lists every kind of block once. Each entry of {@code blocks} is {@code x y z number}: where the block is, measured
 * from the center of the build, and which one of the palette it is, counted from 0.
 */
final class BuildFormat {
	private final DynamicOps<JsonElement> ops;

	BuildFormat(final HolderLookup.Provider registries) {
		this.ops = registries.createSerializationContext(JsonOps.INSTANCE);
	}

	JsonObject write(final Build build) {
		Map<BlockState, Integer> numbers = new LinkedHashMap<>();
		JsonArray palette = new JsonArray();
		JsonArray blocks = new JsonArray();
		build.blocks().forEach((pos, state) -> {
			Integer number = numbers.get(state);
			if (number == null) {
				number = numbers.size();
				numbers.put(state, number);
				palette.add(BlockState.CODEC.encodeStart(this.ops, state).getOrThrow(IllegalArgumentException::new));
			}

			blocks.add(write(pos) + " " + number);
		});

		JsonObject json = new JsonObject();
		json.addProperty("minecraft", SharedConstants.getCurrentVersion().name());
		json.addProperty("size", write(build.size()));
		json.add("palette", palette);
		json.add("blocks", blocks);
		return json;
	}

	private static String write(final Vec3i pos) {
		return pos.getX() + " " + pos.getY() + " " + pos.getZ();
	}

	/** @throws RuntimeException if something in it is missing or wrong */
	Build read(final JsonObject json) {
		if (!json.has("palette")) {
			throw new IllegalArgumentException("it was recorded with an older version of the mod. Select what was built and save it again");
		}

		List<BlockState> palette = new ArrayList<>();
		json.getAsJsonArray("palette").forEach(state -> palette.add(BlockState.CODEC.parse(this.ops, state).getOrThrow(IllegalArgumentException::new)));
		Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
		json.getAsJsonArray("blocks").forEach(block -> {
			String[] words = block.getAsString().split(" ");
			blocks.put(BlockPos.ZERO.offset(position(words)), palette.get(Integer.parseInt(words[3])));
		});
		if (blocks.isEmpty()) {
			throw new IllegalArgumentException("it is empty");
		}

		return new Build(position(json.get("size").getAsString().split(" ")), blocks);
	}

	private static Vec3i position(final String[] words) {
		return new Vec3i(Integer.parseInt(words[0]), Integer.parseInt(words[1]), Integer.parseInt(words[2]));
	}
}
