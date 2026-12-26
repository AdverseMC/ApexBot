package dev.apexbot.build;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.apexbot.api.BotBody;
import dev.apexbot.config.JsonFile;
import dev.apexbot.text.Paint;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What everyone has selected for {@code /bot build save}. An operator clicks on blocks with a wooden axe or a stick, or the item
 * from {@code /bot build tool_item}: left for one corner, right for the opposite one. Works from what the server knows, so they need no mod.
 * Selections are forgotten when the server stops, the item is not.
 */
public final class Selections {
	private static final String ITEM = "item";
	private static final int OUTLINE_TICKS = 10;
	/** Longer edges get the same number of dots, further apart. */
	private static final int MOST_DOTS = 32;
	private static final DustParticleOptions DOT = new DustParticleOptions(0xFFFFFF, 0.8F);

	private static final class Corners {
		private final ServerLevel level;
		private @Nullable BlockPos first;
		private @Nullable BlockPos second;

		Corners(final ServerLevel level) {
			this.level = level;
		}

		@Nullable Selection selection() {
			return this.first == null || this.second == null ? null : Selection.between(this.level, this.first, this.second);
		}
	}

	private final Map<UUID, Corners> corners = new HashMap<>();
	private final JsonFile file;
	/** Null as long as nobody has chosen one. In singleplayer, the client asks for it too. */
	private volatile @Nullable Item tool;

	/** @param path where the chosen tool is remembered */
	public Selections(final Path path) {
		this.file = new JsonFile(path);
		JsonObject json = this.file.read();
		if (json != null && json.get(ITEM) instanceof JsonPrimitive name) {
			Identifier id = Identifier.tryParse(name.getAsString());
			this.tool = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
		}
	}

	/** @return false if it could not be saved. The reason is in the log. */
	public boolean setTool(final Item item) {
		this.tool = item;
		JsonObject json = new JsonObject();
		json.addProperty(ITEM, BuiltInRegistries.ITEM.getKey(item).toString());
		return this.file.write(json);
	}

	/** In words, such as "a wooden axe or a stick". */
	public String toolName() {
		Item chosen = this.tool;
		return chosen == null ? "a wooden axe or a stick" : "the selection tool (" + new ItemStack(chosen).getHoverName().getString() + ")";
	}

	/** Whether a click selects something right now. While sneaking, the tool does what it always does. */
	public boolean isSelecting(final Player player) {
		return holdsTool(player) && !player.isShiftKeyDown() && !player.isSpectator() && !(player instanceof BotBody) && player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	private boolean holdsTool(final Player player) {
		ItemStack held = player.getMainHandItem();
		Item chosen = this.tool;
		return chosen == null ? held.is(Items.WOODEN_AXE) || held.is(Items.STICK) : held.is(chosen);
	}

	/** @param isFirst which of the two corners */
	public void select(final ServerPlayer player, final BlockPos pos, final boolean isFirst) {
		Corners chosen = this.corners.get(player.getUUID());
		if (chosen == null || chosen.level != player.level()) {
			chosen = new Corners(player.level());
			this.corners.put(player.getUUID(), chosen);
		}

		BlockPos before = isFirst ? chosen.first : chosen.second;
		if (pos.equals(before)) {
			// The button is still down
			return;
		}

		if (isFirst) {
			chosen.first = pos.immutable();
		} else {
			chosen.second = pos.immutable();
		}

		Selection selection = chosen.selection();
		String text = (isFirst ? "First" : "Second") + " corner: " + pos.toShortString();
		if (selection == null) {
			text += ". " + (isFirst ? "Right" : "Left") + "-click the opposite one";
		} else {
			text += ". Selected " + describe(selection.size());
		}

		player.sendSystemMessage(Paint.text(text, Paint.PLAIN));
	}

	public static String describe(final Vec3i size) {
		return size.getX() + " x " + size.getY() + " x " + size.getZ();
	}

	/** Null as long as a corner is missing. */
	public @Nullable Selection of(final ServerPlayer player) {
		Corners chosen = this.corners.get(player.getUUID());
		return chosen == null ? null : chosen.selection();
	}

	public void forget(final ServerPlayer player) {
		this.corners.remove(player.getUUID());
	}

	/** Shows people what they have selected, as long as they hold the tool. */
	public void tick(final int now) {
		if (this.corners.isEmpty() || now % OUTLINE_TICKS != 0) {
			return;
		}

		this.corners.forEach((id, chosen) -> {
			Selection selection = chosen.selection();
			if (selection != null && chosen.level.getEntity(id) instanceof ServerPlayer player && holdsTool(player)) {
				drawOutline(player, selection);
			}
		});
	}

	private static void drawOutline(final ServerPlayer player, final Selection selection) {
		Vec3 low = Vec3.atLowerCornerOf(selection.low());
		Vec3 size = Vec3.atLowerCornerOf(selection.size());
		for (Direction.Axis along : Direction.Axis.values()) {
			double length = size.get(along);
			int dots = (int)Math.min(MOST_DOTS, length + 1.0);
			Direction.Axis one = along == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X;
			Direction.Axis other = along == Direction.Axis.Z ? Direction.Axis.Y : Direction.Axis.Z;
			for (int edge = 0; edge < 4; edge++) {
				Vec3 corner = low.with(one, low.get(one) + (edge & 1) * size.get(one)).with(other, low.get(other) + (edge >> 1) * size.get(other));
				for (int i = 0; i < dots; i++) {
					Vec3 dot = corner.with(along, corner.get(along) + length * i / (dots - 1));
					selection.level().sendParticles(player, DOT, true, false, dot.x, dot.y, dot.z, 1, 0.0, 0.0, 0.0, 0.0);
				}
			}
		}
	}
}
