package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Безопасная возня с сундуками и бочками: крышка, безобидный предмет-приманка и жёсткий белый список.
 * Редкое, именное, зачарованное, ломающееся, книги, карты и любые вещи модов slaviki* никогда не трогает.
 */
final class Bait {
	private static final Set<Item> SAFE_JUNK = Set.of(
			Items.STICK, Items.COAL, Items.COBBLESTONE, Items.TORCH, Items.BREAD, Items.SNOWBALL,
			Items.ARROW, Items.STRING, Items.FLINT, Items.IRON_NUGGET, Items.OAK_PLANKS,
			Items.SPRUCE_PLANKS, Items.DIRT, Items.GRAVEL);

	private static final List<Item> FALLBACK_BAIT = List.of(
			Items.TORCH, Items.COAL, Items.STICK, Items.SNOWBALL, Items.IRON_NUGGET);

	private Bait() {
	}

	static boolean isContainer(BlockState state) {
		return state.getBlock() instanceof ChestBlock || state.getBlock() instanceof BarrelBlock;
	}

	static boolean isContainer(ServerLevel level, BlockPos pos) {
		return ru.slaviki.horror.park.Atlas.live(level, pos) && isContainer(level.getBlockState(pos)) && level.getBlockEntity(pos) instanceof Container;
	}

	static void lid(ServerLevel level, BlockPos pos, boolean open) {
		if (!ru.slaviki.horror.park.Atlas.live(level, pos)) {
			return;
		}
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof ChestBlock) {
			level.blockEvent(pos, state.getBlock(), 1, open ? 1 : 0);
			level.playSound(null, pos, open ? SoundEvents.CHEST_OPEN : SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS,
					.55f, .88f + level.random.nextFloat() * .1f);
		} else if (state.getBlock() instanceof BarrelBlock) {
			if (state.hasProperty(BarrelBlock.OPEN) && state.getValue(BarrelBlock.OPEN) != open) {
				level.setBlock(pos, state.setValue(BarrelBlock.OPEN, open), 3);
			}
			level.playSound(null, pos, open ? SoundEvents.BARREL_OPEN : SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS,
					.55f, .88f + level.random.nextFloat() * .1f);
		}
	}

	static boolean isSafeJunk(ItemStack stack) {
		if (stack.isEmpty() || stack.isEnchanted() || stack.has(DataComponents.CUSTOM_NAME) || stack.has(DataComponents.CUSTOM_DATA)) {
			return false;
		}
		if (stack.isDamageableItem() || stack.has(DataComponents.MAX_DAMAGE) || stack.has(DataComponents.DAMAGE)) {
			return false;
		}
		if (stack.has(DataComponents.WRITTEN_BOOK_CONTENT) || stack.has(DataComponents.WRITABLE_BOOK_CONTENT) || stack.has(DataComponents.MAP_ID)) {
			return false;
		}
		if (BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().startsWith("slaviki")) {
			return false;
		}
		return SAFE_JUNK.contains(stack.getItem());
	}

	static ItemStack sampleBait(Container container, RandomSource random) {
		if (container != null) {
			List<Integer> safe = new ArrayList<>();
			for (int slot = 0; slot < container.getContainerSize(); slot++) {
				if (isSafeJunk(container.getItem(slot))) {
					safe.add(slot);
				}
			}
			if (!safe.isEmpty()) {
				int slot = safe.get(random.nextInt(safe.size()));
				ItemStack stack = container.getItem(slot);
				if (stack.getCount() > 2) {
					ItemStack taken = container.removeItem(slot, 1);
					container.setChanged();
					return taken;
				}
				return stack.copyWithCount(1);
			}
		}
		return fallbackBait(random);
	}

	static ItemStack fallbackBait(RandomSource random) {
		return new ItemStack(FALLBACK_BAIT.get(random.nextInt(FALLBACK_BAIT.size())));
	}

	static void dropBait(ServerLevel level, Vec3 at, ItemStack stack, Vec3 toward) {
		if (stack.isEmpty()) {
			return;
		}
		Vec3 dir = toward == null ? Vec3.ZERO : toward.subtract(at).multiply(1, 0, 1);
		Vec3 push = dir.lengthSqr() < 1e-4 ? Vec3.ZERO : dir.normalize().scale(.11);
		ItemEntity entity = new ItemEntity(level, at.x, at.y + .25, at.z, stack.copyWithCount(1), push.x, .16, push.z);
		entity.setPickUpDelay(20);
		level.addFreshEntity(entity);
	}

	/** Ближайший сундук или бочка, к которым можно подойти сбоку */
	static BlockPos findContainer(ServerLevel level, BlockPos from, int radius, int dy) {
		BlockPos best = null;
		double bestDist = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(from.offset(-radius, -dy, -radius), from.offset(radius, dy, radius))) {
			if (!isContainer(level, pos)) {
				continue;
			}
			double dist = pos.distSqr(from);
			if (dist >= bestDist || beside(level, pos, Vec3.atBottomCenterOf(from)) == null) {
				continue;
			}
			best = pos.immutable();
			bestDist = dist;
		}
		return best;
	}

	/** Ближайшая проходимая клетка сбоку от сундука или бочки */
	static Vec3 beside(ServerLevel level, BlockPos container, Vec3 from) {
		Vec3 best = null;
		double bestDist = Double.MAX_VALUE;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockPos feet = container.relative(side);
			if (!Sight.standable(level, feet)) {
				continue;
			}
			Vec3 spot = Vec3.atBottomCenterOf(feet);
			double dist = spot.distanceToSqr(from);
			if (dist < bestDist) {
				best = spot;
				bestDist = dist;
			}
		}
		return best;
	}
}
