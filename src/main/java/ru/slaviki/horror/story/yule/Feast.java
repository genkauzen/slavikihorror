package ru.slaviki.horror.story.yule;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.gear.Watch;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.House;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.Finale;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.Towers;
import ru.slaviki.horror.track.Tracks;

/**
 * Праздник, который портится: снеговик ближе к дому, свёрток для того, кого нет, и мешок у двери.
 * У каждого одно правило, и любое можно не трогать: само пройдёт и ничего не отнимет.
 */
public final class Feast extends SavedData {
	/** Ночь от полудня до полудня: в полночь она не делится */
	static final int DAY = 24000, NOON = 12000;

	public final Frosty frosty = new Frosty(this);
	public final Presents presents = new Presents(this);
	public final Knocks knocks = new Knocks(this);
	public final Echo echo = new Echo(this);

	public static Feast of(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Feast::new, Feast::load, null), "slaviki_feast");
	}

	public void tick(ServerLevel level) {
		if (level.players().isEmpty()) {
			return;
		}
		presents.tick(level);
		knocks.tick(level);
		if (level.getGameTime() % 20 == 7) {
			frosty.tick(level);
		}
		if (level.getGameTime() % 20 == 17) {
			echo.tick(level);
		}
	}

	static long night(ServerLevel level) {
		return Math.floorDiv(level.getDayTime() - NOON, (long) DAY);
	}

	/** Тик этой ночи: 12000 - полдень, 24000 - рассвет, до 36000 */
	static int hour(ServerLevel level) {
		return (int) (level.getDayTime() - night(level) * DAY);
	}

	/** Можно ли начинать: он сам не здесь и ночь не последняя */
	static boolean calm(ServerLevel level) {
		Director director = Director.of(level.getServer());
		return director != null && director.body() == null && !Finale.active(level);
	}

	/**
	 * Видит ли кто-нибудь блок на этом месте, сам или в камеру. Сам блок закрывает взгляд в свою середину, поэтому точки у его боков.
	 * Угол взят с запасом под самый широкий обзор.
	 */
	static boolean seen(ServerLevel level, BlockPos at, double tall) {
		Vec3 feet = Vec3.atBottomCenterOf(at);
		for (ServerPlayer player : level.players()) {
			BlockPos camera = player.isSpectator() ? null : Watch.camera(player);
			for (double y : new double[]{.25, tall * .6, tall + .1}) {
				for (int i = 0; i < 4; i++) {
					Vec3 point = feet.add(i == 0 ? .47 : i == 1 ? -.47 : 0, y, i == 2 ? .47 : i == 3 ? -.47 : 0);
					if (Sight.looks(player, point, 75) || camera != null && camera.closerThan(at, 48) && Sight.clear(level, camera.getCenter().add(0, 1, 0), point)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** Место, где не испортишь чужого: воздух, тонкий снег или трава */
	static boolean empty(ServerLevel level, BlockPos at) {
		BlockState state = level.getBlockState(at);
		return state.isAir() || state.is(Blocks.SNOW) || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN);
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.put("Frosty", frosty.save());
		tag.put("Presents", presents.save());
		tag.put("Knocks", knocks.save());
		tag.put("Echo", echo.save());
		return tag;
	}

	private static Feast load(CompoundTag tag, HolderLookup.Provider registries) {
		Feast feast = new Feast();
		feast.frosty.load(tag.getCompound("Frosty"));
		feast.presents.load(tag.getCompound("Presents"));
		feast.knocks.load(tag.getCompound("Knocks"));
		if (tag.contains("Echo")) {
			feast.echo.load(tag.getCompound("Echo"));
		}
		return feast;
	}

	/** Как после перезагрузки мира */
	public static Feast copy(Feast feast, HolderLookup.Provider registries) {
		return load(feast.save(new CompoundTag(), registries), registries);
	}

	/**
	 * Редкие тихие мелочи в спокойные ночи, когда никто не смотрит: снеговик повернулся к дому или осыпался в сугроб,
	 * ёлка ненадолго погасила огни (игрушки и лица не теряются). Хранит и паузу далёкого появления гостя в тумане.
	 */
	public static final class Echo {
		private static final int DAY = 4, REST = 4, GLIMPSE_REST = 6;
		private static final int FROM = 14000, LATE = 21000, DAWN = 23500;
		private static final int DIM_MIN = 20 * 60, DIM_MAX = 20 * 150;
		private static final double SNOWMAN_TALL = 1.7, TREE_TALL = 2.2;

		private final Feast feast;
		private long night = -REST;
		private long glimpseNight = -GLIMPSE_REST;
		private BlockPos dimTree;
		private int dimLeft;

		Echo(Feast feast) {
			this.feast = feast;
		}

		public BlockPos dimTree() {
			return dimTree;
		}

		public long lastNight() {
			return night;
		}

		public boolean canGlimpse(ServerLevel level) {
			return Feast.night(level) >= glimpseNight + GLIMPSE_REST;
		}

		public void recordGlimpse(ServerLevel level) {
			glimpseNight = Feast.night(level);
			feast.setDirty();
		}

		private boolean otherActive() {
			return feast.frosty.at() != null || feast.presents.extra() != null || feast.knocks.sack() != null;
		}

		void tick(ServerLevel level) {
			if (dimTree != null) {
				dimLeft = Math.max(0, dimLeft - 20);
				if (dimLeft <= 0 || Feast.hour(level) >= DAWN || ru.slaviki.horror.park.Atlas.live(level, dimTree) && !(level.getBlockState(dimTree).getBlock() instanceof TreeBlock)) {
					restore(level);
				} else {
					feast.setDirty();
				}
				return;
			}
			long tonight = Feast.night(level);
			int hour = Feast.hour(level);
			if (tonight >= night + REST && hour > FROM && hour < LATE && Night.day(level.getDayTime()) >= DAY
					&& !otherActive() && level.random.nextInt(120) == 0) {
				trigger(level);
			}
		}

		/** Вызвать одну тихую мелочь при соблюдении всех запретов (спокойная ночь, нет других событий, никто не смотрит) */
		public boolean trigger(ServerLevel level) {
			if (!Feast.calm(level) || otherActive() || dimTree != null) {
				return false;
			}
			boolean snowmanFirst = level.random.nextFloat() < .6f;
			boolean done = snowmanFirst ? (snowmanWhim(level) || treeWhim(level)) : (treeWhim(level) || snowmanWhim(level));
			if (done) {
				night = Feast.night(level);
				feast.setDirty();
			}
			return done;
		}

		private boolean snowmanWhim(ServerLevel level) {
			Director director = Director.of(level.getServer());
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator()) {
					continue;
				}
				House house = director == null ? null : director.home(player);
				Vec3 center = house != null ? house.bounds.getCenter() : player.position();
				for (BlockPos pos : SnowmanBlock.near(level, center, 40)) {
					if (feast.frosty.leads(pos) || house != null && house.contains(pos) || !ru.slaviki.horror.park.Atlas.live(level, pos)) {
						continue;
					}
					BlockState state = level.getBlockState(pos);
					if (!(state.getBlock() instanceof SnowmanBlock) || Feast.seen(level, pos, SNOWMAN_TALL) || Sight.nearest(level, pos.getCenter()) <= 4) {
						continue;
					}
					if (level.random.nextBoolean()) {
						int was = state.getValue(SnowmanBlock.TURN);
						int want = house != null ? SnowmanBlock.turn(pos.getCenter(), house.bounds.getCenter()) : (was + 4) % 8;
						if (want == was) {
							want = (was + 4) % 8;
						}
						level.setBlock(pos, state.setValue(SnowmanBlock.TURN, want), 3);
						level.playSound(null, pos, SoundEvents.SNOW_STEP, SoundSource.BLOCKS, .25f, .55f);
					} else {
						boolean hadBucket = state.getValue(SnowmanBlock.DRESS) == SnowmanBlock.ALL;
						BlockState pile = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2 + level.random.nextInt(2));
						level.setBlock(pos, pile.canSurvive(level, pos) ? pile : Blocks.AIR.defaultBlockState(), 3);
						if (hadBucket) {
							Block.popResource(level, pos, new ItemStack(Items.BUCKET));
						}
						Vec3 from = Vec3.atBottomCenterOf(pos);
						Vec3 away = house != null ? from.subtract(house.bounds.getCenter()).multiply(1, 0, 1) : Vec3.ZERO;
						away = away.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : away.normalize();
						Tracks.of(level).lay(level, from, from.add(away.scale(.4)), Tracks.Shape.BARE, 1.0);
					}
					return true;
				}
			}
			return false;
		}

		private boolean treeWhim(ServerLevel level) {
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator()) {
					continue;
				}
				BlockPos low = TreeBlock.near(level, player.blockPosition(), 48);
				if (low == null || !ru.slaviki.horror.park.Atlas.live(level, low) || !ru.slaviki.horror.park.Atlas.live(level, low.above())) {
					continue;
				}
				BlockState state = level.getBlockState(low);
				if (!(state.getBlock() instanceof TreeBlock) || !state.getValue(CopperBulbBlock.LIT)
						|| Feast.seen(level, low, TREE_TALL) || Sight.nearest(level, low.getCenter()) <= 4) {
					continue;
				}
				List<BlockPos> changed = new ArrayList<>(2);
				for (BlockPos at : new BlockPos[]{low, low.above()}) {
					BlockState half = level.getBlockState(at);
					if (half.getBlock() instanceof TreeBlock && half.getValue(CopperBulbBlock.LIT)) {
						level.setBlock(at, half.setValue(CopperBulbBlock.LIT, false), 3);
						changed.add(at.immutable());
					}
				}
				if (changed.isEmpty()) {
					return false;
				}
				Towers.of(level).string(changed, false);
				level.playSound(null, low, StoryInit.LIGHT_SWITCH_CLICK, SoundSource.BLOCKS, .3f, 1.4f);
				dimTree = low.immutable();
				dimLeft = DIM_MIN + level.random.nextInt(DIM_MAX - DIM_MIN + 1);
				return true;
			}
			return false;
		}

		public void restore(ServerLevel level) {
			if (dimTree == null || !ru.slaviki.horror.park.Atlas.live(level, dimTree)) {
				return;
			}
			List<BlockPos> changed = new ArrayList<>(2);
			for (BlockPos at : new BlockPos[]{dimTree, dimTree.above()}) {
				if (!ru.slaviki.horror.park.Atlas.live(level, at)) {
					continue;
				}
				BlockState half = level.getBlockState(at);
				if (half.getBlock() instanceof TreeBlock && !half.getValue(CopperBulbBlock.LIT)) {
					level.setBlock(at, half.setValue(CopperBulbBlock.LIT, true), 3);
					changed.add(at.immutable());
				}
			}
			if (!changed.isEmpty()) {
				Towers.of(level).string(changed, true);
			}
			dimTree = null;
			dimLeft = 0;
			feast.setDirty();
		}

		CompoundTag save() {
			CompoundTag tag = new CompoundTag();
			tag.putLong("Night", night);
			tag.putLong("GlimpseNight", glimpseNight);
			if (dimTree != null) {
				tag.putLong("DimTree", dimTree.asLong());
				tag.putInt("DimLeft", dimLeft);
			}
			return tag;
		}

		void load(CompoundTag tag) {
			night = tag.contains("Night") ? tag.getLong("Night") : -REST;
			glimpseNight = tag.contains("GlimpseNight") ? tag.getLong("GlimpseNight") : -GLIMPSE_REST;
			if (tag.contains("DimTree")) {
				dimTree = BlockPos.of(tag.getLong("DimTree"));
				dimLeft = Math.max(0, tag.getInt("DimLeft"));
			}
		}
	}
}
