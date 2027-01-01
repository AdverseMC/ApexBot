package dev.apexbot.teach;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import dev.apexbot.teach.Act.Change;
import dev.apexbot.teach.Act.Spot;
import dev.apexbot.teach.Act.Victim;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Recordings as JSON. Each frame is one line of text: {@code x y z yaw pitch keys}, and the opponent's {@code x y z}. The keys are
 * w a s d as on a keyboard, j jump, c sneak, r run, and also g on the ground, f flying and e gliding with an elytra.
 */
final class RecordingFormat {
	private static final String KEYS = "wsadjcrgfe";
	/** Files without a number are from before stabs were noticed exactly. */
	private static final int FORMAT = 2;

	private final DynamicOps<JsonElement> ops;

	RecordingFormat(final HolderLookup.Provider registries) {
		this(registries.createSerializationContext(JsonOps.INSTANCE));
	}

	RecordingFormat(final DynamicOps<JsonElement> ops) {
		this.ops = ops;
	}

	// ---- Writing ----

	JsonObject write(final Recording recording) {
		JsonObject json = new JsonObject();
		json.addProperty("minecraft", SharedConstants.getCurrentVersion().name());
		json.addProperty("format", FORMAT);
		JsonArray frames = new JsonArray();
		recording.frames().forEach(frame -> frames.add(write(frame)));
		json.add("frames", frames);
		JsonArray acts = new JsonArray();
		recording.acts().forEach(act -> acts.add(this.write(act)));
		json.add("actions", acts);
		return json;
	}

	private static String write(final Frame frame) {
		Input keys = frame.keys();
		boolean[] pressed = {
			keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), keys.shift(), keys.sprint(), frame.onGround(), frame.flying(), frame.gliding()
		};
		StringBuilder letters = new StringBuilder();
		for (int i = 0; i < pressed.length; i++) {
			letters.append(pressed[i] ? KEYS.substring(i, i + 1) : "");
		}

		String text = String.format(Locale.ROOT, "%s %.1f %.1f %s", write(frame.pos()), frame.yaw(), frame.pitch(), letters.isEmpty() ? "-" : letters);
		return frame.foe() == null ? text : text + " " + write(frame.foe());
	}

	private static String write(final Vec3 pos) {
		return String.format(Locale.ROOT, "%.4f %.4f %.4f", pos.x, pos.y, pos.z);
	}

	private static String write(final BlockPos pos) {
		return pos.getX() + " " + pos.getY() + " " + pos.getZ();
	}

	private <T> JsonElement write(final Codec<T> codec, final T value) {
		return codec.encodeStart(this.ops, value).getOrThrow(IllegalArgumentException::new);
	}

	private JsonObject write(final Act act) {
		JsonObject json = new JsonObject();
		json.addProperty("tick", act.tick());
		json.addProperty("do", act.kind().name().toLowerCase(Locale.ROOT));
		if (act.kind() != Act.Kind.HOLD) {
			json.addProperty("look", String.format(Locale.ROOT, "%.1f %.1f", act.yaw(), act.pitch()));
		}

		if (act.hand() == InteractionHand.OFF_HAND) {
			json.addProperty("offhand", true);
		}

		if (!act.item().isEmpty()) {
			json.add("item", this.write(ItemStack.CODEC, act.item()));
		}

		if (act.spot() != null) {
			json.addProperty("block", write(act.spot().block()));
			json.addProperty("face", act.spot().face().getName());
			json.addProperty("point", write(act.spot().point()));
			json.add("on", this.write(BlockState.CODEC, act.spot().state()));
		}

		if (act.victim() != null) {
			json.addProperty("entity", act.victim().type());
			json.addProperty("entity_at", write(act.victim().at()));
			json.addProperty("opponent", act.victim().foe());
		}

		if (act.change() != null) {
			json.addProperty("cell", write(act.change().cell()));
			json.add("before", this.write(BlockState.CODEC, act.change().before()));
			json.add("after", this.write(BlockState.CODEC, act.change().after()));
		}

		if (act.ticks() > 0) {
			json.addProperty("ticks", act.ticks());
		}

		if (act.kind() == Act.Kind.ATTACK) {
			json.addProperty("charge", act.charge());
		}

		return json;
	}

	// ---- Reading ----

	/** @throws RuntimeException if something in it is missing or wrong */
	Recording read(final JsonObject json) {
		List<Frame> frames = new ArrayList<>();
		json.getAsJsonArray("frames").forEach(frame -> frames.add(readFrame(frame.getAsString())));
		if (frames.isEmpty()) {
			throw new IllegalArgumentException("it is empty");
		}

		List<Act> acts = new ArrayList<>();
		json.getAsJsonArray("actions").forEach(act -> acts.add(this.readAct(act.getAsJsonObject())));
		return new Recording(List.copyOf(frames), json.has("format") ? List.copyOf(acts) : withoutFalseStabs(acts));
	}

	/** The first recordings took changing to a spear for a stab. */
	private static List<Act> withoutFalseStabs(final List<Act> acts) {
		List<Act> result = new ArrayList<>();
		int heldFrom = 0;
		for (Act act : acts) {
			heldFrom = act.kind() == Act.Kind.HOLD ? act.tick() : heldFrom;
			if (act.kind() != Act.Kind.ATTACK || act.victim() != null || act.tick() != heldFrom || heldFrom == 0) {
				result.add(act);
			}
		}

		return List.copyOf(result);
	}

	private static Frame readFrame(final String text) {
		String[] words = text.split(" ");
		String keys = words[5];
		return new Frame(
			position(words, 0), Float.parseFloat(words[3]), Float.parseFloat(words[4]),
			new Input(keys.contains("w"), keys.contains("s"), keys.contains("a"), keys.contains("d"), keys.contains("j"), keys.contains("c"), keys.contains("r")),
			keys.contains("g"), keys.contains("f"), keys.contains("e"), words.length > 6 ? position(words, 6) : null
		);
	}

	private static Vec3 position(final String[] words, final int from) {
		return new Vec3(Double.parseDouble(words[from]), Double.parseDouble(words[from + 1]), Double.parseDouble(words[from + 2]));
	}

	private static Vec3 position(final JsonElement json) {
		return position(json.getAsString().split(" "), 0);
	}

	private static BlockPos cell(final JsonElement json) {
		String[] words = json.getAsString().split(" ");
		return new BlockPos(Integer.parseInt(words[0]), Integer.parseInt(words[1]), Integer.parseInt(words[2]));
	}

	private static Direction direction(final JsonElement json) {
		return Direction.valueOf(json.getAsString().toUpperCase(Locale.ROOT));
	}

	private <T> T read(final Codec<T> codec, final JsonElement json) {
		return codec.parse(this.ops, json).getOrThrow(IllegalArgumentException::new);
	}

	private Act readAct(final JsonObject json) {
		String[] look = json.has("look") ? json.get("look").getAsString().split(" ") : new String[] {"0", "0"};
		return new Act(
			json.get("tick").getAsInt(),
			Act.Kind.valueOf(json.get("do").getAsString().toUpperCase(Locale.ROOT)),
			json.has("offhand") ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND,
			json.has("item") ? this.read(ItemStack.CODEC, json.get("item")) : ItemStack.EMPTY,
			Float.parseFloat(look[0]),
			Float.parseFloat(look[1]),
			json.has("block") ? new Spot(cell(json.get("block")), direction(json.get("face")), position(json.get("point")), this.read(BlockState.CODEC, json.get("on"))) : null,
			json.has("entity") ? new Victim(json.get("entity").getAsString(), position(json.get("entity_at")), json.get("opponent").getAsBoolean()) : null,
			json.has("cell") ? new Change(cell(json.get("cell")), this.read(BlockState.CODEC, json.get("before")), this.read(BlockState.CODEC, json.get("after"))) : null,
			json.has("ticks") ? json.get("ticks").getAsInt() : 0,
			json.has("charge") ? json.get("charge").getAsFloat() : 1.0F
		);
	}
}
