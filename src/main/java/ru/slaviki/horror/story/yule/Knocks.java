package ru.slaviki.horror.story.yule;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.House;
import ru.slaviki.horror.intruder.IntruderSounds;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.night.Sleigh;
import ru.slaviki.horror.story.StoryInit;

/**
 * Дед Мороз: ровно три мерных удара в дверь и мешок на пороге. Правило: берите по одному.
 * В первый раз подарков по числу людей, во второй - на один больше. Кто взял второй, того и навестят.
 */
public final class Knocks {
	private static final int[] DAYS = {22, 26};
	private static final int FROM = 13200, TO = 16500, GONE = 23500;
	/** Тики до ударов: сначала бубенцы */
	private static final int[] BEATS = {80, 104, 128};

	private final Feast feast;
	private int times;
	private BlockPos sack, door;
	private long night;
	private final Set<UUID> took = new HashSet<>(), warned = new HashSet<>();
	/** Тики от прихода; -1 - уже постучал */
	private int beat = -1;

	Knocks(Feast feast) {
		this.feast = feast;
	}

	public BlockPos sack() {
		return sack;
	}

	public int times() {
		return times;
	}

	void tick(ServerLevel level) {
		if (beat >= 0) {
			knock(level);
		}
		if (level.getGameTime() % 20 != 13) {
			return;
		}
		if (sack != null) {
			leave(level);
			return;
		}
		int hour = Feast.hour(level);
		if (times < DAYS.length && hour > FROM && hour < TO && Night.day(level.getDayTime()) >= DAYS[times] && (times == 0 || Feast.night(level) > night) && Feast.calm(level)) {
			come(level);
		}
	}

	/** Поставить мешок у двери дома, где сейчас все. false - некому, негде или кто-то смотрит */
	public boolean come(ServerLevel level) {
		Director director = Director.of(level.getServer());
		if (director == null || sack != null) {
			return false;
		}
		for (ServerPlayer player : level.players()) {
			House house = player.isSpectator() ? null : director.home(player);
			if (house == null || !house.contains(player.blockPosition())) {
				continue;
			}
			for (House.Opening one : house.openings) {
				BlockPos at = one.kind() == House.Kind.DOOR ? Yule.porch(level, one) : null;
				if (at == null || Feast.seen(level, at, .9) || outside(level, house, at)) {
					continue;
				}
				int people = (int) level.players().stream().filter(p -> !p.isSpectator() && p.position().closerThan(at.getCenter(), 48)).count();
				level.setBlock(at, StoryInit.SACK.defaultBlockState().setValue(SackBlock.GIFTS, Math.clamp(people + times, 1, SackBlock.MOST)), 3);
				Yule.steps(level, at, house.bounds.getCenter(), false);
				sack = at;
				door = one.pos();
				night = Feast.night(level);
				took.clear();
				warned.clear();
				times++;
				beat = 0;
				feast.setDirty();
				return true;
			}
		}
		return false;
	}

	/** Рядом с порогом кто-то гуляет: при нём не приходит */
	private static boolean outside(ServerLevel level, House house, BlockPos at) {
		return level.players().stream().anyMatch(p -> !p.isSpectator() && !house.contains(p.blockPosition()) && p.position().closerThan(at.getCenter(), 14));
	}

	private void knock(ServerLevel level) {
		if (sack == null || !ru.slaviki.horror.park.Atlas.live(level, door)) {
			beat = -1;
			return;
		}
		if (beat == 0) {
			level.playSound(null, sack, Sleigh.BELLS, SoundSource.BLOCKS, .5f, 1);
		}
		for (int one : BEATS) {
			if (beat == one) {
				BlockState state = level.getBlockState(door);
				level.playSound(null, door, state.getSoundType() == SoundType.METAL ? IntruderSounds.KNOCK_IRON : IntruderSounds.KNOCK_WOOD, SoundSource.BLOCKS, 1.1f, 1.05f);
			}
		}
		beat = beat >= BEATS[2] ? -1 : beat + 1;
	}

	/** Под утро мешка уже нет, а нетронутое лежит на его месте обычным свёртком */
	private void leave(ServerLevel level) {
		if (!ru.slaviki.horror.park.Atlas.live(level, sack)) {
			return;
		}
		BlockState state = level.getBlockState(sack);
		if (!(state.getBlock() instanceof SackBlock)) {
			forget();
		} else if ((Feast.night(level) > night || Feast.hour(level) > GONE) && !Feast.seen(level, sack, .9)) {
			BlockPos at = sack;
			forget();
			level.removeBlock(at, false);
			if (state.getValue(SackBlock.GIFTS) > 0) {
				Yule.put(level, at, false);
			}
		}
	}

	private void forget() {
		sack = door = null;
		beat = -1;
		feast.setDirty();
	}

	void take(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer who) {
		int left = state.getValue(SackBlock.GIFTS);
		if (left == 0) {
			who.displayClientMessage(Component.translatable("message.slaviki_story.sack_empty"), true);
		} else if (took.add(who.getUUID())) {
			feast.setDirty();
			level.setBlock(pos, state.setValue(SackBlock.GIFTS, left - 1), 3);
			level.playSound(null, pos, StoryInit.PAPER, SoundSource.BLOCKS, 1, 1);
			GiftBlock.inside(level, false).forEach(stack -> Block.popResource(level, pos, stack));
		} else if (warned.add(who.getUUID())) {
			feast.setDirty();
			who.displayClientMessage(Component.translatable("message.slaviki_story.sack_yours"), true);
		} else {
			level.removeBlock(pos, false);
			wrong(level, pos, who);
		}
	}

	/** Взяли второй или порвали мешок: бубенцы смолкли, внутри земля */
	void wrong(ServerLevel level, BlockPos pos, ServerPlayer who) {
		if (pos.equals(sack)) {
			forget();
		}
		level.playSound(null, pos, StoryInit.PAPER, SoundSource.BLOCKS, 1, .6f);
		var hush = new ClientboundStopSoundPacket(Sleigh.BELLS.getLocation(), SoundSource.BLOCKS);
		level.players().stream().filter(p -> p.position().closerThan(Vec3.atCenterOf(pos), 64)).forEach(p -> p.connection.send(hush));
		GiftBlock.inside(level, true).forEach(stack -> Block.popResource(level, pos, stack));
		if (Director.of(level.getServer()) != null) {
			Director.of(level.getServer()).invited(who);
		}
	}

	CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putInt("Times", times);
		tag.putLong("Night", night);
		if (sack != null) {
			tag.putLong("Sack", sack.asLong());
			tag.putLong("Door", door.asLong());
			tag.put("Took", list(took));
			tag.put("Warned", list(warned));
		}
		return tag;
	}

	private static ListTag list(Set<UUID> all) {
		ListTag list = new ListTag();
		all.forEach(id -> list.add(NbtUtils.createUUID(id)));
		return list;
	}

	void load(CompoundTag tag) {
		times = tag.getInt("Times");
		night = tag.getLong("Night");
		if (tag.contains("Sack")) {
			sack = BlockPos.of(tag.getLong("Sack"));
			door = BlockPos.of(tag.getLong("Door"));
			tag.getList("Took", Tag.TAG_INT_ARRAY).forEach(id -> took.add(NbtUtils.loadUUID(id)));
			tag.getList("Warned", Tag.TAG_INT_ARRAY).forEach(id -> warned.add(NbtUtils.loadUUID(id)));
		}
	}
}
