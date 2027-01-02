package ru.slaviki.horror.story.yule;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.Towers;

/**
 * Свёртки под ёлкой, каждому свой, и один на имя того, кого среди вас нет. Правило: открывай только свой.
 * Открыл чужой - огни гаснут по одному в его сторону, и ночью придут именно к нему. Не тронули лишний до следующего утра - он станет обычным.
 */
public final class Presents {
	/** На Николу, 19 декабря */
	private static final int DAY = 19;
	private static final int FROM = 15000, TO = 23000, SWAP = 22700;
	private static final int EVERY = 4, MOST = 60, REACH = 24, BLIND = 20 * 8;

	private final Feast feast;
	private boolean done;
	private long night;
	/** Свёрток лишнего */
	private BlockPos extra;
	/** Погашенные огни: только их и зажжёт обратно */
	private final List<BlockPos> dark = new ArrayList<>();
	private final List<BlockPos> going = new ArrayList<>();
	private int relight;
	private UUID opener;

	Presents(Feast feast) {
		this.feast = feast;
	}

	public BlockPos extra() {
		return extra;
	}

	void tick(ServerLevel level) {
		lights(level);
		if (level.getGameTime() % 20 != 3) {
			return;
		}
		if (extra != null) {
			spare(level);
		}
		int hour = Feast.hour(level);
		if (!done && hour > FROM && hour < TO && Night.day(level.getDayTime()) >= DAY && Feast.calm(level)) {
			for (ServerPlayer player : level.players()) {
				BlockPos tree = player.isSpectator() ? null : TreeBlock.near(level, player.blockPosition(), 48);
				if (tree != null && !Feast.seen(level, tree, 2) && Sight.nearest(level, tree.getCenter()) > 4) {
					lay(level, tree);
					return;
				}
			}
		}
	}

	/** Разложить под этой ёлкой. false - не хватает места */
	public boolean lay(ServerLevel level, BlockPos tree) {
		List<ServerPlayer> people = level.players().stream().filter(p -> !p.isSpectator() && p.position().closerThan(tree.getCenter(), 96)).toList();
		List<BlockPos> spots = new ArrayList<>();
		for (BlockPos at : BlockPos.withinManhattan(tree, 3, 1, 3)) {
			if (at.distManhattan(tree) > 1 && Yule.free(level, at) && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) {
				spots.add(at.immutable());
			}
			if (spots.size() > people.size()) {
				break;
			}
		}
		if (people.isEmpty() || spots.size() <= people.size()) {
			return false;
		}
		// лишний не с краю, а среди ваших
		BlockPos his = spots.remove(level.random.nextInt(spots.size()));
		for (int i = 0; i < people.size(); i++) {
			put(level, spots.get(i), level.random.nextInt(GiftBlock.HIS), people.get(i).getUUID(), people.get(i).getScoreboardName());
		}
		put(level, his, GiftBlock.HIS, GiftBlock.NOBODY, "");
		Yule.of(level.getServer()).klimov(level);
		extra = his;
		night = Feast.night(level);
		done = true;
		feast.setDirty();
		return true;
	}

	private static void put(ServerLevel level, BlockPos at, int wrap, UUID owner, String name) {
		level.setBlock(at, StoryInit.GIFT.defaultBlockState().setValue(GiftBlock.WRAP, wrap).setValue(GiftBlock.FACING, Direction.from2DDataValue(level.random.nextInt(4))), 3);
		if (level.getBlockEntity(at) instanceof GiftBlock.Tag tag) {
			tag.sign(owner, name);
		}
	}

	/** Сутки не трогали: бирки больше нет, свёрток как все */
	private void spare(ServerLevel level) {
		if (!ru.slaviki.horror.park.Atlas.live(level, extra)) {
			return;
		}
		if (!level.getBlockState(extra).is(StoryInit.GIFT)) {
			extra = null;
			feast.setDirty();
			return;
		}
		long tonight = Feast.night(level);
		if ((tonight > night + 1 || tonight == night + 1 && Feast.hour(level) > SWAP) && !Feast.seen(level, extra, .6)) {
			put(level, extra, level.random.nextInt(GiftBlock.HIS), null, "");
			extra = null;
			feast.setDirty();
		}
	}

	/** Открыли или сломали чужой */
	void wrong(ServerLevel level, BlockPos pos, ServerPlayer who) {
		if (pos.equals(extra)) {
			extra = null;
			feast.setDirty();
		}
		if (dark.isEmpty() && going.isEmpty()) {
			for (BlockPos at : BlockPos.withinManhattan(pos, REACH, 10, REACH)) {
				if (going.size() < MOST && ru.slaviki.horror.park.Atlas.live(level, at) && lit(level.getBlockState(at))) {
					going.add(at.immutable());
				}
			}
			// дальние от него гаснут первыми
			Vec3 to = who.position();
			going.sort(Comparator.comparingDouble(at -> -at.getCenter().distanceToSqr(to)));
			opener = who.getUUID();
			feast.setDirty();
		}
		if (going.isEmpty() || !who.getUUID().equals(opener)) {
			invite(level, who.getUUID());
		}
	}

	private static boolean lit(BlockState state) {
		return (state.getBlock() instanceof GarlandBlock || state.getBlock() instanceof TreeBlock) && state.getValue(CopperBulbBlock.LIT);
	}

	private static void set(ServerLevel level, BlockPos at, boolean on) {
		BlockState state = level.getBlockState(at);
		if ((state.getBlock() instanceof GarlandBlock || state.getBlock() instanceof TreeBlock) && state.getValue(CopperBulbBlock.LIT) != on) {
			level.setBlock(at, state.setValue(CopperBulbBlock.LIT, on), 3);
			Towers.of(level).string(List.of(at), on);      // иначе сеть вышки тут же зажжёт её сама
		}
	}

	private void lights(ServerLevel level) {
		if (!going.isEmpty() && level.getGameTime() % EVERY == 0) {
			BlockPos at = going.removeFirst();
			if (ru.slaviki.horror.park.Atlas.live(level, at) && lit(level.getBlockState(at))) {
				set(level, at, false);
				dark.add(at);
				level.playSound(null, at, StoryInit.LIGHT_SWITCH_CLICK, SoundSource.BLOCKS, .4f, 1.7f);
			}
			if (going.isEmpty()) {
				relight = BLIND;
				if (opener != null) {
					invite(level, opener);
				}
			}
			feast.setDirty();
		} else if (going.isEmpty() && !dark.isEmpty() && --relight <= 0) {
			dark.forEach(at -> set(level, at, true));
			dark.clear();
			opener = null;
			feast.setDirty();
		}
	}

	private static void invite(ServerLevel level, UUID who) {
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(who);
		if (player != null && Director.of(level.getServer()) != null) {
			Director.of(level.getServer()).invited(player);
		}
	}

	CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putBoolean("Done", done);
		tag.putLong("Night", night);
		if (extra != null) {
			tag.putLong("Extra", extra.asLong());
		}
		// выключили посреди темноты: после загрузки огни сразу загорятся
		tag.putLongArray("Dark", dark.stream().mapToLong(BlockPos::asLong).toArray());
		return tag;
	}

	void load(CompoundTag tag) {
		done = tag.getBoolean("Done");
		night = tag.getLong("Night");
		extra = tag.contains("Extra") ? BlockPos.of(tag.getLong("Extra")) : null;
		for (long at : tag.getLongArray("Dark")) {
			dark.add(BlockPos.of(at));
		}
	}
}
