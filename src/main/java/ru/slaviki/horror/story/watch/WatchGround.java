package ru.slaviki.horror.story.watch;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.story.Dossier;
import ru.slaviki.horror.story.ParkMap;
import ru.slaviki.horror.story.Sites;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.Towers;

/** Изменения мира. Выгруженные места ждут возвращения людей. */
final class WatchGround {
	private record Pending(BlockPos at, int snow, int score) {
	}

	private final List<Pending> pending = new ArrayList<>();
	private BlockPos fire;
	private int snow;

	BlockPos fire() {
		return fire;
	}

	boolean light(ServerLevel level, BlockPos cabin) {
		for (int i = 0; i < 80; i++) {
			double angle = level.random.nextDouble() * Math.PI * 2;
			int radius = 61 + level.random.nextInt(49);
			BlockPos column = cabin.offset((int) Math.round(Math.cos(angle) * radius), 0, (int) Math.round(Math.sin(angle) * radius));
			if (!ru.slaviki.horror.park.Atlas.live(level, column)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			BlockPos at = level.getBlockState(top.below()).is(Blocks.SNOW) ? top.below() : top;
			var state = level.getBlockState(at);
			var base = level.getBlockState(at.below());
			if ((!state.isAir() && !state.is(Blocks.SNOW)) || !level.getBlockState(at.above()).isAir()
					|| !base.isFaceSturdy(level, at.below(), Direction.UP) || !base.getFluidState().isEmpty()
					|| !(base.is(BlockTags.DIRT) || base.is(BlockTags.SAND) || base.is(BlockTags.BASE_STONE_OVERWORLD)
					|| base.is(Blocks.SNOW_BLOCK) || base.is(Blocks.GRAVEL))) {
				continue;
			}
			var flame = at.getCenter().add(0, .35, 0);
			if (level.players().stream().anyMatch(p -> Sight.looks(p, flame, 60))
					|| !Sight.clear(level, cabin.getCenter().add(0, 1.1, 0), flame) && !bridgeView(level, cabin, at)) {
				continue;
			}
			if (level.setBlock(at, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true), 3)) {
				fire = at;
				snow = state.is(Blocks.SNOW) ? state.getValue(SnowLayerBlock.LAYERS) : 0;
				return true;
			}
		}
		return false;
	}

	private static boolean bridgeView(ServerLevel level, BlockPos cabin, BlockPos at) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			for (int i = 1; i <= 10; i++) {
				BlockPos pos = cabin.relative(side, i);
				if (ru.slaviki.horror.park.Atlas.live(level, pos) && level.getBlockState(pos).is(BlockTags.WOODEN_TRAPDOORS)
						&& Sight.clear(level, pos.relative(side.getOpposite()).getCenter().add(0, 1.1, 0), at.getCenter().add(0, .35, 0))) {
					return true;
				}
			}
		}
		return false;
	}

	boolean sees(ServerLevel level, ServerPlayer player) {
		return ru.slaviki.horror.park.Atlas.live(level, fire) && level.getBlockState(fire).is(Blocks.CAMPFIRE) && level.getBlockState(fire).getValue(CampfireBlock.LIT)
				&& Sight.looks(player, fire.getCenter().add(0, .35, 0), .85);
	}

	void deferFire() {
		if (fire != null) {
			pending.add(new Pending(fire, snow, -1));
			fire = null;
		}
	}

	void extinguish(ServerLevel level) {
		deferFire();
		tidy(level);
	}

	void reward(ServerLevel level, BlockPos foot, int done) {
		pending.add(new Pending(foot, 0, done));
		tidy(level);
	}

	boolean tidy(ServerLevel level) {
		return pending.removeIf(job -> {
			BlockPos at = job.at();
			if (!ru.slaviki.horror.park.Atlas.live(level, at)) {
				return false;
			}
			if (job.score() >= 0) {
				return barrel(level, at, job.score());
			}
			if (level.getBlockState(at).is(Blocks.CAMPFIRE)) {
				level.sendParticles(ParticleTypes.SMOKE, at.getX() + .5, at.getY() + .6, at.getZ() + .5, 8, .15, .25, .15, .02);
				level.setBlock(at, job.snow() == 0 ? Blocks.AIR.defaultBlockState()
						: Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, job.snow()), 3);
			}
			return true;
		});
	}

	static boolean barrel(ServerLevel level, BlockPos foot, int done) {
		for (int radius = 1; radius <= 8; radius++) {
			for (BlockPos pos : BlockPos.betweenClosed(foot.offset(-radius, -2, -radius), foot.offset(radius, 2, radius))) {
				if (Math.max(Math.abs(pos.getX() - foot.getX()), Math.abs(pos.getZ() - foot.getZ())) != radius || !ru.slaviki.horror.park.Atlas.live(level, pos)) {
					continue;
				}
				var state = level.getBlockState(pos);
				if ((!state.isAir() && !state.is(Blocks.SNOW)) || !level.getBlockState(pos.above()).isAir()
						|| !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
					continue;
				}
				BlockPos at = pos.immutable();
				if (level.setBlock(at, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP), 3)
						&& level.getBlockEntity(at) instanceof RandomizableContainerBlockEntity box) {
					box.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, StoryInit.id("chests/shift_rich")), level.random.nextLong());
					// Первое чтение разворачивает таблицу. Занятые ячейки не трогаем.
					List<ItemStack> extra = new ArrayList<>();
					extra.add(new ItemStack(Things.BATTERY));
					if (done > 0) {
						extra.add(new ItemStack(Items.GOLDEN_CARROT, done * 2));
					}
					for (int slot = 0; slot < box.getContainerSize() && !extra.isEmpty(); slot++) {
						if (box.getItem(slot).isEmpty()) {
							box.setItem(slot, extra.removeFirst());
						}
					}
					box.setChanged();
					return true;
				}
			}
		}
		return false;
	}

	/** Северо-западная антенна в Lookouts выше остальных. */
	static BlockPos rail(ServerLevel level, BlockPos cabin) {
		BlockPos mast = null;
		for (BlockPos p : BlockPos.betweenClosed(cabin.offset(-11, 4, -11), cabin.offset(11, 10, 11))) {
			if (ru.slaviki.horror.park.Atlas.live(level, p) && level.getBlockState(p).is(Blocks.LIGHTNING_ROD) && level.getBlockState(p.below()).is(Blocks.IRON_BARS)) {
				mast = p.immutable();
				break;
			}
		}
		BlockPos center = mast == null ? cabin : new BlockPos(mast.getX(), cabin.getY(), mast.getZ());
		int range = mast == null ? 10 : 4;
		return BlockPos.betweenClosedStream(center.offset(-range, 0, -range), center.offset(range, 0, range))
				.filter(p -> ru.slaviki.horror.park.Atlas.live(level, p) && level.getBlockState(p).is(BlockTags.WOODEN_TRAPDOORS))
				.map(BlockPos::immutable).min(Comparator.comparingDouble(center::distSqr)).orElse(null);
	}

	static void reveal(ServerLevel level, BlockPos cabin) {
		Story story = Story.of(level);
		Dossier dossier = story.dossier();
		Dossier.Place best = null;
		double distance = 3200;
		List<Dossier.Place> known = new ArrayList<>(dossier.been());
		known.addAll(dossier.heard());
		for (ParkMap.Mark m : ParkMap.known(level)) {
			known.add(new Dossier.Place(m.siteKind(), m.x(), m.z()));
		}
		for (Towers.Tower t : Towers.of(level).all()) {
			known.add(new Dossier.Place(Sites.TOWERS, t.at().getX(), t.at().getZ()));
		}
		for (String kind : Dossier.KINDS) {
			List<BlockPos> skip = known.stream().filter(p -> p.kind().equals(kind)).map(p -> new BlockPos(p.x(), 0, p.z())).toList();
			BlockPos at = ParkMap.nearestPos(level, cabin, kind, skip, distance + 64);
			if (at != null) {
				double far = Math.hypot(at.getX() - cabin.getX(), at.getZ() - cabin.getZ());
				if (far < distance) {
					distance = far;
					best = new Dossier.Place(kind, at.getX(), at.getZ());
				}
			}
		}
		if (best != null && dossier.hear(best)) {
			story.setDirty();
		}
	}

	void save(CompoundTag tag) {
		if (fire != null) {
			tag.putLong("Fire", fire.asLong());
			tag.putInt("Snow", snow);
		}
		ListTag jobs = new ListTag();
		for (Pending job : pending) {
			CompoundTag t = new CompoundTag();
			t.putLong("At", job.at().asLong());
			t.putInt("Snow", job.snow());
			t.putInt("Score", job.score());
			jobs.add(t);
		}
		tag.put("Pending", jobs);
	}

	void load(CompoundTag tag) {
		if (tag.contains("Fire")) {
			fire = BlockPos.of(tag.getLong("Fire"));
			snow = Math.clamp(tag.getInt("Snow"), 0, 8);
		}
		for (Tag entry : tag.getList("Pending", Tag.TAG_COMPOUND)) {
			if (entry instanceof CompoundTag job && job.contains("At") && job.contains("Score")) {
				pending.add(new Pending(BlockPos.of(job.getLong("At")), Math.clamp(job.getInt("Snow"), 0, 8), Math.clamp(job.getInt("Score"), -1, 4)));
			}
		}
	}
}
