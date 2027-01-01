package dev.apexbot.build;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.apexbot.api.BotBody;
import dev.apexbot.config.JsonFile;
import dev.apexbot.text.Paint;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * What everyone has selected for {@code /bot build save}. An operator clicks on blocks with a golden axe, or the item
 * from {@code /bot build tool_item} or the menu: left for one corner, right for the opposite one. Works from what the server knows, so they need no mod.
 * Selections are forgotten when the server stops, the item is not.
 */
public final class Selections {
	private static final String ITEM = "item";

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
	/** In singleplayer, the client asks for it too. */
	private volatile Item tool = Items.GOLDEN_AXE;

	/** @param path where the chosen tool is remembered */
	public Selections(final Path path) {
		this.file = new JsonFile(path);
		JsonObject json = this.file.read();
		if (json != null && json.get(ITEM) instanceof JsonPrimitive name) {
			Identifier id = Identifier.tryParse(name.getAsString());
			this.tool = id == null ? this.tool : BuiltInRegistries.ITEM.getOptional(id).orElse(this.tool);
		}
	}

	/** @return false if it could not be saved. The reason is in the log. */
	public boolean setTool(final Item item) {
		this.tool = item;
		JsonObject json = new JsonObject();
		json.addProperty(ITEM, BuiltInRegistries.ITEM.getKey(item).toString());
		return this.file.write(json);
	}

	public Item tool() {
		return this.tool;
	}

	/** In words, such as "the selection tool (Golden Axe)". */
	public String toolName() {
		return "the selection tool (" + new ItemStack(this.tool).getHoverName().getString() + ")";
	}

	/** Whether a click selects something right now. While sneaking, the tool does what it always does. */
	public boolean isSelecting(final Player player) {
		return holdsTool(player) && !player.isShiftKeyDown() && !player.isSpectator() && !(player instanceof BotBody) && player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	private boolean holdsTool(final Player player) {
		return player.getMainHandItem().is(this.tool);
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
			text += ". Selected " + describe(selection.size()) + BuildLimits.warning(selection);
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

	/** Shows people what they have selected, as long as they hold the tool. In the other hand it only shows, and clicks do what they always do. */
	public void tick(final Outlines outlines) {
		this.corners.forEach((id, chosen) -> {
			if (chosen.level.getEntity(id) instanceof ServerPlayer player && (holdsTool(player) || player.getOffhandItem().is(this.tool))) {
				outlines.show(player, new Outlines.Box(Optional.ofNullable(chosen.first), Optional.ofNullable(chosen.second), true));
			}
		});
	}
}
