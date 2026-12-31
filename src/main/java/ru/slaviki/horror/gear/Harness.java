package ru.slaviki.horror.gear;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import ru.slaviki.horror.api.Noise;

/** Монтажный пояс: сорвался с вышки - верёвка от края подхватит и медленно спустит. Щелчок карабина слышен далеко. */
public final class Harness {
	public static final Item ITEM = Things.item("harness", new WornItem(EquipmentSlot.LEGS, new Item.Properties()));
	/** Сколько пролетит, пока верёвка не натянется, и дальше какого места от края она не достаёт */
	private static final float SLACK = 3.2f;
	private static final double REACH = 5, LONG = 64, HEARD = 24;
	private static final AttributeModifier SLOW = new AttributeModifier(Things.id("harness"), -.93, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	private static final float THICK = .07f;

	/** Один человек: где в последний раз стоял и верёвка, если уже висит */
	private static final class Line {
		ServerPlayer who;
		Vec3 edge;
		Rope rope;
	}

	private static final Map<UUID, Line> LINES = new HashMap<>();

	private Harness() {
	}

	static void init() {
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> tab.accept(ITEM));
	}

	public static boolean on(LivingEntity who) {
		return who.getItemBySlot(EquipmentSlot.LEGS).is(ITEM);
	}

	/** Висит ли сейчас на верёвке */
	public static boolean hangs(ServerPlayer who) {
		Line line = LINES.get(who.getUUID());
		return line != null && line.who == who && line.rope != null;
	}

	static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			tick(player);
		}
		// вышел или умер на верёвке: она не должна остаться в воздухе
		LINES.values().removeIf(line -> {
			boolean gone = line.who.hasDisconnected() || line.who.isRemoved() || !line.who.isAlive() || server.getPlayerList().getPlayer(line.who.getUUID()) != line.who;
			if (gone) {
				release(line);
			}
			return gone;
		});
	}

	static void clear() {
		LINES.values().forEach(Harness::release);
		LINES.clear();
	}

	private static void tick(ServerPlayer player) {
		Line line = LINES.get(player.getUUID());
		if (!on(player) || !player.isAlive()) {
			if (line != null) {
				release(line);
				LINES.remove(player.getUUID());
			}
			return;
		}
		if (line == null || line.who != player) {
			if (line != null) {
				release(line);
			}
			line = new Line();
			line.who = player;
			LINES.put(player.getUUID(), line);
		}
		boolean held = player.onGround() || player.onClimbable();
		if (held || player.isPassenger() || player.isInWater() || player.isFallFlying() || player.getAbilities().flying || player.isSpectator()
				|| line.rope != null && (line.rope.level() != player.level() || line.edge.distanceTo(player.position()) > LONG)) {
			if (line.rope != null) {
				release(line);
				player.resetFallDistance();
				player.serverLevel().playSound(null, player, SoundEvents.LEASH_KNOT_BREAK, SoundSource.PLAYERS, .6f, 1.2f);
			}
			line.edge = held ? player.position() : null;
			return;
		}
		if (line.rope != null) {
			player.resetFallDistance();
			line.rope.stretch(player);
		} else if (line.edge != null && player.fallDistance > SLACK && line.edge.y > player.getY() && line.edge.subtract(player.position()).horizontalDistance() < REACH) {
			hang(player, line);
		}
	}

	private static void hang(ServerPlayer player, Line line) {
		ServerLevel level = player.serverLevel();
		AttributeInstance gravity = player.getAttribute(Attributes.GRAVITY);
		if (gravity != null) {
			gravity.addOrUpdateTransientModifier(SLOW);
		}
		player.setDeltaMovement(Vec3.ZERO);
		player.hurtMarked = true;       // иначе клиент полетит дальше с прежней скоростью
		player.resetFallDistance();
		line.rope = new Rope(level, line.edge);
		line.rope.stretch(player);
		level.addFreshEntity(line.rope);
		level.playSound(null, player, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1, .8f);
		level.playSound(null, player, SoundEvents.LEASH_KNOT_PLACE, SoundSource.PLAYERS, 1, .7f);
		Noise.make(level, player.position(), player, HEARD);
	}

	private static void release(Line line) {
		AttributeInstance gravity = line.who.getAttribute(Attributes.GRAVITY);
		if (gravity != null) {
			gravity.removeModifier(SLOW.id());
		}
		if (line.rope != null) {
			line.rope.discard();
			line.rope = null;
		}
	}

	/** Верёвка от края до пояса, видна всем. В мир не сохраняется */
	private static final class Rope extends Display.BlockDisplay {
		Rope(ServerLevel level, Vec3 edge) {
			super(EntityType.BLOCK_DISPLAY, level);
			setPos(edge.x, edge.y + .05, edge.z);
		}

		@Override
		public boolean shouldBeSaved() {
			return false;
		}

		void stretch(ServerPlayer player) {
			Vec3 to = player.position().add(0, .95, 0).subtract(position());
			Quaternionf turn = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), to.toVector3f());
			Vector3f middle = turn.transform(new Vector3f(-THICK / 2, 0, -THICK / 2));
			CompoundTag shape = new CompoundTag(), tag = new CompoundTag();
			shape.put("translation", floats(middle.x, middle.y, middle.z));
			shape.put("scale", floats(THICK, (float) to.length(), THICK));
			shape.put("left_rotation", floats(turn.x, turn.y, turn.z, turn.w));
			shape.put("right_rotation", floats(0, 0, 0, 1));
			tag.put("transformation", shape);
			tag.putInt("start_interpolation", 0);
			tag.putInt("interpolation_duration", 2);
			tag.put("block_state", NbtUtils.writeBlockState(Blocks.ORANGE_WOOL.defaultBlockState()));
			readAdditionalSaveData(tag);
		}

		private static ListTag floats(float... all) {
			ListTag list = new ListTag();
			for (float each : all) {
				list.add(FloatTag.valueOf(each));
			}
			return list;
		}
	}
}
