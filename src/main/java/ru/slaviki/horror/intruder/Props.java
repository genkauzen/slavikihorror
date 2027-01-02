package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.home.MudBlock;
import ru.slaviki.horror.night.Cold;

/** Вещи, которые он оставляет во второй главе: дерево поперёк дороги, фигура под снегом, число на двери, пятно бензина */
public final class Props {
	public static final Block CHALK_MARK = block("chalk_mark", new ChalkBlock(BlockBehaviour.Properties.of().noCollission().instabreak().noLootTable().noOcclusion()
			.sound(SoundType.CALCITE).pushReaction(PushReaction.DESTROY)));
	public static final Block SNOW_FIGURE = block("snow_figure", new DriftBlock(BlockBehaviour.Properties.of().noCollission().strength(.4f).noLootTable().noOcclusion()
			.sound(SoundType.SNOW).pushReaction(PushReaction.DESTROY)));
	public static final Block FUEL_STAIN = block("fuel_stain", new MudBlock(BlockBehaviour.Properties.of().noCollission().instabreak().noLootTable().replaceable().noOcclusion()
			.sound(SoundType.SNOW).pushReaction(PushReaction.DESTROY)));
	public static final Item CHALK = item("chalk", new Item(new Item.Properties().durability(24)));
	public static final Item SHEEPSKIN = item("sheepskin", new Sheepskin(new Item.Properties().stacksTo(1)));

	private Props() {
	}

	/** Чужой тулуп: завернулся, и мороз на три минуты отстал. Сразу второй раз не греет */
	private static final class Sheepskin extends Item {
		Sheepskin(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
			ItemStack held = player.getItemInHand(hand);
			if (player instanceof ServerPlayer who) {
				Cold.warm(who);
				who.getCooldowns().addCooldown(this, 20 * 60 * 6);
				level.playSound(null, who.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, .8f, .7f);
			}
			return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
		}
	}

	private static Block block(String name, Block block) {
		return Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, name), block);
	}

	private static Item item(String name, Item item) {
		return Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, name), item);
	}

	static void init() {
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> {
			tab.accept(CHALK);
			tab.accept(SHEEPSKIN);
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (level instanceof ServerLevel server && trunk(state)) {
				chopped(server, pos);
			}
		});
	}

	// ---------- дерево поперёк дороги ----------

	static boolean trunk(BlockState state) {
		return state.is(Blocks.SPRUCE_LOG);
	}

	private static boolean part(BlockState state) {
		return trunk(state) || state.is(Blocks.SPRUCE_FENCE) || state.is(Blocks.COARSE_DIRT);
	}

	/** Клетки будущего ствола от комля к вершине; пусто - здесь ему не лечь */
	static List<BlockPos> bed(ServerLevel level, Ways.Lane lane) {
		boolean east = Math.abs(lane.along().x) < Math.abs(lane.along().z);
		int reach = (int) Math.ceil(lane.half()) + 2;
		int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
		BlockPos middle = BlockPos.containing(lane.axis());
		List<BlockPos> cells = new ArrayList<>();
		for (int i = -reach; i <= reach; i++) {
			BlockPos column = east ? middle.offset(i, 0, 0) : middle.offset(0, 0, i);
			if (!level.isPositionEntityTicking(column)) {
				return List.of();
			}
			BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			low = Math.min(low, feet.getY());
			high = Math.max(high, feet.getY());
			cells.add(feet);
		}
		if (high - low > 1 || Math.abs(high - lane.axis().y) > 12) {
			return List.of();
		}
		int y = high;
		List<BlockPos> bed = cells.stream().map(pos -> new BlockPos(pos.getX(), y, pos.getZ())).toList();
		return bed.stream().allMatch(pos -> free(level, pos) && free(level, pos.above())) ? bed : List.of();
	}

	private static boolean free(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return (state.isAir() || state.canBeReplaced()) && state.getFluidState().isEmpty();
	}

	/** Сухая ель легла поперёк: комель с землёй, голые сучья, снег на стволе */
	static Roadbook.Tree fell(ServerLevel level, List<BlockPos> bed, long day) {
		RandomSource random = level.random;
		Direction.Axis axis = bed.getFirst().getX() == bed.getLast().getX() ? Direction.Axis.Z : Direction.Axis.X;
		List<BlockPos> all = new ArrayList<>();
		BlockState log = Blocks.SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
		for (BlockPos pos : bed.subList(1, bed.size())) {
			level.setBlock(pos, log, 3);
			all.add(pos.immutable());
		}
		for (BlockPos root : new BlockPos[]{bed.getFirst(), bed.getFirst().above()}) {
			level.setBlock(root, Blocks.COARSE_DIRT.defaultBlockState(), 3);
			all.add(root.immutable());
		}
		Direction side = axis == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
		for (int i = bed.size() / 2; i < bed.size(); i++) {
			BlockPos on = bed.get(i);
			BlockPos branch = i % 2 == 0 ? on.above() : on.relative(random.nextBoolean() ? side : side.getOpposite());
			if (free(level, branch)) {
				level.setBlock(branch, Block.updateFromNeighbourShapes(Blocks.SPRUCE_FENCE.defaultBlockState(), level, branch), 3);
				all.add(branch.immutable());
			}
		}
		for (BlockPos pos : bed.subList(1, bed.size())) {
			if (level.getBlockState(pos.above()).isAir() && random.nextInt(4) > 0) {
				level.setBlock(pos.above(), Blocks.SNOW.defaultBlockState(), 2);
			}
		}
		Roadbook.Tree tree = new Roadbook.Tree(day, List.copyOf(all));
		Roadbook book = Roadbook.of(level);
		book.trees.add(tree);
		book.setDirty();
		return tree;
	}

	/** Подрубили ствол: вместе с этим бревном отваливаются соседние. Трёх ударов топором хватает на проезд */
	private static void chopped(ServerLevel level, BlockPos at) {
		for (Roadbook.Tree tree : Roadbook.of(level).trees) {
			if (tree.blocks().contains(at)) {
				for (BlockPos pos : tree.blocks()) {
					if (pos.distManhattan(at) <= 1 && part(level.getBlockState(pos))) {
						level.destroyBlock(pos, trunk(level.getBlockState(pos)));
					}
				}
				return;
			}
		}
	}

	static void clear(ServerLevel level, Roadbook.Tree tree) {
		for (BlockPos pos : tree.blocks()) {
			if (part(level.getBlockState(pos))) {
				level.destroyBlock(pos, false);
				if (level.getBlockState(pos.above()).is(Blocks.SNOW)) {
					level.removeBlock(pos.above(), false);
				}
			}
		}
		Roadbook book = Roadbook.of(level);
		book.trees.remove(tree);
		book.setDirty();
	}

	static boolean plow(ServerLevel level, AABB blade) {
		Roadbook book = Roadbook.of(level);
		if (book.trees.isEmpty() && book.drift == null) {
			return false;
		}
		AABB reach = blade.inflate(.7, .6, .7);
		boolean did = false;
		for (Roadbook.Tree tree : List.copyOf(book.trees)) {
			BlockPos hit = tree.blocks().stream().filter(pos -> reach.intersects(new AABB(pos)) && part(level.getBlockState(pos))).findFirst().orElse(null);
			if (hit != null) {
				clear(level, tree);
				Block.popResource(level, hit.above(), new ItemStack(Items.SPRUCE_LOG, 4));
				did = true;
			}
		}
		if (book.drift != null && reach.intersects(new AABB(book.drift).inflate(1, 0, 1)) && level.getBlockState(book.drift).is(SNOW_FIGURE)) {
			DriftBlock.dig(level, book.drift, null);
			did = true;
		}
		return did;
	}

	// ---------- мелочи ----------

	/** Повесить вещь на виду: не падает, не пропадает, берётся, если подойти */
	static ItemEntity hang(ServerLevel level, Vec3 at, ItemStack thing) {
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, thing, 0, 0, 0);
		item.setNoGravity(true);
		item.setUnlimitedLifetime();
		item.setInvulnerable(true);
		item.setPickUpDelay(20);
		level.addFreshEntity(item);
		return item;
	}

	/** Сбросил снег с сиденья: облачко и горка у двери */
	static void brush(ServerLevel level, Vec3 door) {
		level.sendParticles(ParticleTypes.SNOWFLAKE, door.x, door.y + .8, door.z, 26, .35, .4, .35, .03);
		level.sendParticles(ParticleTypes.ITEM_SNOWBALL, door.x, door.y + .6, door.z, 14, .3, .2, .3, .02);
		BlockPos pos = BlockPos.containing(door);
		BlockState now = level.getBlockState(pos);
		if (now.isAir() || now.is(Blocks.SNOW)) {
			int layers = now.is(Blocks.SNOW) ? now.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS) : 0;
			BlockState pile = Blocks.SNOW.defaultBlockState().setValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS, Math.min(6, layers + 3));
			if (pile.canSurvive(level, pos)) {
				level.setBlock(pos, pile, 3);
			}
		}
		level.playSound(null, pos, SoundEvents.SNOW_BREAK, SoundSource.BLOCKS, .7f, .8f);
	}
}
