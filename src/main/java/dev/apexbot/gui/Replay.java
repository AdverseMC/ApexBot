package dev.apexbot.gui;

import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import dev.apexbot.command.ApprenticeSkin;
import dev.apexbot.teach.Act;
import dev.apexbot.teach.Frame;
import dev.apexbot.teach.Recording;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState.ShadowPiece;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.jspecify.annotations.Nullable;

/** A recorded move that can be watched: who and what is where at any time. Times are in ticks, and can lie between two of them. */
final class Replay {
	private static final UUID FOE = UUID.nameUUIDFromBytes("apexbot:apprentice".getBytes(StandardCharsets.UTF_8));
	private static final int HIT_TICKS = 8;

	final Recording recording;
	final Stage stage;
	private final List<Frame> frames;
	private final Set<Integer> hurtFoe;
	/** What is in each hand in every tick. */
	private final List<ItemStack> mainHand;
	private final List<ItemStack> offhand;
	private final boolean hasElytra;
	private final Supplier<PlayerSkin> foeSkin;
	private final ClientLevel level;
	private Actor person;
	private @Nullable Actor foe;
	/** How many ticks the two have done. */
	private int done;

	/** Something to draw. @param look how Minecraft draws it */
	record Thing(EntityRenderState look, Vec3 pos) {
	}

	/** @param age from 0 to 1 */
	record Ring(Vec3 pos, double size, int color, double age) {
	}

	/** One moment. */
	record Scene(Stage stage, double time, List<Thing> things, List<Ring> rings, @Nullable BuildModel blocks) {
	}

	Replay(final Recording recording, final ClientLevel level, final LocalPlayer player) {
		this.recording = recording;
		this.level = level;
		this.frames = recording.frames();
		this.stage = new Stage(recording, level, level.getBiome(player.blockPosition()).value());
		this.hurtFoe = recording.acts().stream().filter(act -> act.kind() == Act.Kind.ATTACK && act.victim() != null && act.victim().foe()).map(Act::tick).collect(Collectors.toSet());
		this.mainHand = this.held(InteractionHand.MAIN_HAND);
		this.offhand = this.held(InteractionHand.OFF_HAND);
		this.hasElytra = this.frames.stream().anyMatch(Frame::gliding);
		this.foeSkin = Minecraft.getInstance().getSkinManager().createLookup(
			new GameProfile(FOE, "Apprentice", new PropertyMap(ImmutableMultimap.<String, Property>of("textures", ApprenticeSkin.SKIN))), false
		);
		this.begin();
	}

	/** In ticks. */
	int length() {
		return this.frames.size();
	}

	// ---- What they hold ----

	/** Recordings say when they take something else, and what it is at each click. */
	private List<ItemStack> held(final InteractionHand hand) {
		List<Act> acts = this.recording.acts().stream().filter(act -> act.hand() == hand && (act.kind() == Act.Kind.HOLD || !act.item().isEmpty())).toList();
		ItemStack[] result = new ItemStack[this.frames.size()];
		// Nobody writes down what is in the offhand before they use it
		ItemStack now = hand == InteractionHand.OFF_HAND && !acts.isEmpty() ? acts.getFirst().item() : ItemStack.EMPTY;
		int next = 0;
		for (int tick = 0; tick < result.length; tick++) {
			for (; next < acts.size() && acts.get(next).tick() <= tick; next++) {
				now = acts.get(next).item();
			}

			result[tick] = now;
		}

		for (int i = 0; i < acts.size(); i++) {
			Act act = acts.get(i);
			if (act.kind() == Act.Kind.USE && act.item().is(Items.CROSSBOW)) {
				this.showLoading(act, i + 1 < acts.size() ? acts.get(i + 1) : null, result);
			}
		}

		return List.of(result);
	}

	/** That a crossbow is loaded, or no longer is, can only be seen at the next click. */
	private void showLoading(final Act act, final @Nullable Act next, final ItemStack[] result) {
		ItemStack after;
		if (Flight.isLoaded(act.item())) {
			after = act.item().copy();
			after.remove(DataComponents.CHARGED_PROJECTILES);
		} else if (next != null && Flight.isLoaded(next.item())) {
			after = next.item();
		} else {
			return;
		}

		int end = next == null ? result.length : next.tick();
		for (int tick = act.tick() + Math.max(act.ticks(), 1); tick < end; tick++) {
			result[tick] = after;
		}
	}

	static boolean isRiptide(final ItemStack item) {
		return item.getEnchantments().keySet().stream().anyMatch(enchantment -> enchantment.is(Enchantments.RIPTIDE));
	}

	// ---- The two people ----

	private void begin() {
		LocalPlayer player = Minecraft.getInstance().player;
		Frame first = this.frames.getFirst();
		this.person = new Actor(this.level, player.getGameProfile(), player::getSkin, player::isModelPartShown);
		this.person.setMainArm(player.getMainArm());
		this.person.begin(first.pos(), first.yaw(), first.pitch());
		if (this.hasElytra) {
			this.person.wear(new ItemStack(Items.ELYTRA));
		}

		this.foe = null;
		if (first.foe() != null) {
			this.foe = new Actor(this.level, new GameProfile(FOE, "Apprentice"), this.foeSkin, part -> part != PlayerModelPart.CAPE);
			this.foe.begin(first.foe(), yawTo(first.foe(), first.pos()), 0.0F);
		}

		this.done = 0;
	}

	private static float yawTo(final Vec3 from, final Vec3 to) {
		return (float)Math.toDegrees(Math.atan2(to.z - from.z, to.x - from.x)) - 90.0F;
	}

	/** So that the next tick to come is this one. The way back is only possible from the beginning, which takes no time. */
	private void goTo(final int tick) {
		if (this.done > tick) {
			this.begin();
		}

		while (this.done < tick) {
			this.step(this.done++);
		}
	}

	private void step(final int tick) {
		Frame frame = this.frames.get(tick);
		this.person.hold(InteractionHand.MAIN_HAND, this.mainHand.get(tick));
		this.person.hold(InteractionHand.OFF_HAND, this.offhand.get(tick));
		for (Act act : this.recording.acts()) {
			if (act.tick() == tick) {
				this.start(act);
			}

			if (act.kind() == Act.Kind.DIG && tick >= act.tick() && tick <= act.tick() + act.ticks()) {
				this.person.swing(act.hand(), act.item().getAttackAnimation());
			}

			if (act.kind() == Act.Kind.USE && act.ticks() > 0 && tick == act.tick() + act.ticks() && act.item().is(Items.TRIDENT) && isRiptide(act.item())) {
				this.person.spin();
			}
		}

		this.person.step(frame.pos(), frame.yaw(), frame.pitch(), frame.keys().shift() && !frame.flying(), frame.gliding());
		if (this.foe != null && frame.foe() != null) {
			if (this.hurtFoe.contains(tick)) {
				this.foe.hurt();
			}

			// Recordings do not say where the opponent looks
			Vec3 way = frame.pos().subtract(frame.foe());
			float yaw = way.horizontalDistance() < 0.5 ? this.foe.getYRot() : yawTo(frame.foe(), frame.pos());
			this.foe.step(frame.foe(), yaw, (float)-Math.toDegrees(Math.atan2(way.y, Math.max(way.horizontalDistance(), 1.0))), false, false);
		}
	}

	private void start(final Act act) {
		if (act.kind() == Act.Kind.ATTACK) {
			this.person.swing(act.hand(), act.item().getAttackAnimation());
		} else if (act.kind() == Act.Kind.USE && act.ticks() > 1) {
			this.person.use(act.hand(), act.ticks());
		} else if (act.kind() == Act.Kind.USE || act.kind() == Act.Kind.CLICK) {
			this.person.swing(act.hand(), act.item().getInteractAnimation());
		}
	}

	// ---- One moment ----

	Vec3 person(final double time) {
		int tick = Math.clamp((int)time, 0, this.length() - 1);
		Vec3 from = this.frames.get(Math.max(tick - 1, 0)).pos();
		Vec3 to = this.frames.get(tick).pos();
		return to.subtract(from).horizontalDistance() > 2.0 && !this.frames.get(tick).gliding() ? to : from.lerp(to, Math.clamp(time - tick, 0.0, 1.0));
	}

	/** What they did last, or null. */
	@Nullable Act actAt(final double time) {
		Act last = null;
		for (Act act : this.recording.acts()) {
			if (act.kind() != Act.Kind.HOLD && act.tick() <= time) {
				last = act;
			}
		}

		return last;
	}

	Scene at(final double wanted) {
		double time = Math.clamp(wanted, 0.0, this.length());
		int tick = Math.min((int)time, this.length() - 1);
		float part = (float)(time - tick);
		this.goTo(tick + 1);
		List<Thing> things = new ArrayList<>();
		things.add(this.look(this.person, this.person.getPosition(part), part, 0.5F));
		if (this.foe != null) {
			things.add(this.look(this.foe, this.foe.getPosition(part), part, 0.5F));
		}

		for (Stage.Prop prop : this.stage.props) {
			if (time >= prop.from() && time < prop.until()) {
				prop.thing().tickCount = tick;
				if (prop.thing() instanceof EndCrystal crystal) {
					crystal.time = tick;
				}

				things.add(this.look(prop.thing(), prop.pos(), part, 0.5F));
			}
		}

		for (Flight flight : this.stage.flights) {
			if (flight.isInTheAir(time)) {
				things.add(this.look(flight.thing(), flight.moveTo(time), part, 0.15F));
			}
		}

		List<Ring> rings = this.stage.hits.stream().filter(hit -> time >= hit.tick() && time < hit.tick() + HIT_TICKS).map(hit -> new Ring(hit.pos(), hit.size(), hit.color(), (time - hit.tick()) / HIT_TICKS)).toList();
		return new Scene(this.stage, time, things, rings, this.stage.blocksAt(time));
	}

	private Thing look(final Entity thing, final Vec3 pos, final float part, final float shadow) {
		EntityRenderState look = Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(thing, part);
		// Minecraft looked up what is in the real world at that place
		look.lightCoords = LightCoordsUtil.FULL_BRIGHT;
		look.nameTag = null;
		look.scoreText = null;
		look.shadowPieces.clear();
		look.shadowRadius = shadow;
		double ground = this.stage.groundBelow(pos);
		// The higher up, the fainter. But it always shows where they are
		float strength = (float)Math.clamp(0.55 - (pos.y - ground) * 0.06, 0.25, 0.55);
		for (int x = Mth.floor(pos.x - shadow); x <= Mth.floor(pos.x + shadow); x++) {
			for (int z = Mth.floor(pos.z - shadow); z <= Mth.floor(pos.z + shadow); z++) {
				look.shadowPieces.add(new ShadowPiece((float)(x - pos.x), (float)(ground - pos.y), (float)(z - pos.z), Shapes.block(), strength));
			}
		}

		return new Thing(look, pos);
	}
}
