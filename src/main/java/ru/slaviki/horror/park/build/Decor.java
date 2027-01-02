package ru.slaviki.horror.park.build;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.park.ParkInit;

/** Мелкая обстановка домов второй главы. Все блоки смотрят лицом в комнату, спиной к стене. Модели: tools/furnish_art.py */
public final class Decor {
	private static final List<Block> ALL = new ArrayList<>();

	// коробки в пикселях при facing=north: x1,y1,z1,x2,y2,z2; стена за спиной - сторона z=16
	public static final Block TV = piece("tv", false, new double[]{1, 0, 3, 15, 11, 14});
	public static final Block RADIOLA = piece("radiola", false, new double[]{1, 0, 4, 15, 8, 14});
	public static final Block FRIDGE = piece("fridge", false, new double[]{2, 0, 3, 14, 16, 15});
	public static final Block DISHES = piece("dishes", true, new double[]{3, 0, 3, 13, 8, 13});
	public static final Block JARS = piece("jar_shelf", true, new double[]{0, 2, 10, 16, 12, 16});
	public static final Block SCALES = piece("scales", false, new double[]{2, 0, 5, 14, 10, 11});
	public static final Block PIANO = two("piano", new double[]{0, 0, 5, 16, 16, 16});
	public static final Block GLOBE = piece("globe", false, new double[]{4, 0, 4, 12, 13, 12});
	public static final Block LAMP = piece("table_lamp", false, new double[]{4, 0, 4, 12, 12, 12});
	public static final Block PHONE = piece("telephone", true, new double[]{3, 0, 5, 13, 6, 12});
	public static final Block TYPEWRITER = piece("typewriter", false, new double[]{2, 0, 3, 14, 7, 13});
	public static final Block BOOKS = piece("book_stack", true, new double[]{3, 0, 4, 13, 7, 12});
	public static final Block COAT = piece("coat_hook", true, new double[]{3, 0, 12, 13, 16, 16});
	public static final Block SUITCASE = piece("suitcase", false, new double[]{1, 0, 5, 15, 9, 13});
	public static final Block TYRE = piece("tyre", false, new double[]{2, 0, 2, 14, 10, 14});
	public static final Block VALVE = two("valve", new double[]{3, 3, 9, 13, 13, 16});
	public static final Block PIPE = two("pipe", new double[]{0, 10, 10, 16, 16, 16});
	public static final Block POSTER = register("poster", new Poster(wall()));
	public static final Block CARPET = two("wall_carpet", new double[]{0, 0, 15, 16, 16, 16});
	public static final Block CALENDAR = piece("calendar", true, new double[]{3, 1, 15, 13, 15, 16});
	public static final Block MANDARINS = piece("mandarins", false, new double[]{1, 0, 2, 15, 8, 14});
	public static final Block SEWING = piece("sewing_machine", false, new double[]{1, 0, 4, 15, 11, 12});
	public static final Block REGISTER = piece("cash_register", false, new double[]{3, 0, 3, 13, 10, 13});
	public static final Block CANISTER = piece("canister", false, new double[]{4, 0, 5, 12, 12, 11});
	public static final Block DRIP = piece("drip", true, new double[]{4, 0, 4, 12, 16, 12});

	// магазин: витрина-холодильник, полки с товарами, ящик с бутылками, ценники
	public static final Block FRIDGE_CASE = register("fridge_case", new Piece(metal(), new double[]{0, 0, 1, 16, 16, 15}));
	public static final Block SHELF_GROATS = piece("shelf_groats", true, new double[]{0, 0, 8, 16, 16, 16});
	public static final Block SHELF_CANS = piece("shelf_cans", true, new double[]{0, 0, 8, 16, 16, 16});
	public static final Block SHELF_BREAD = piece("shelf_bread", true, new double[]{0, 0, 8, 16, 16, 16});
	public static final Block BOTTLE_CRATE = piece("bottle_crate", false, new double[]{1, 0, 2, 15, 11, 14});
	public static final Block PRICE_TAG = piece("price_tag", true, new double[]{3, 0, 7, 13, 6, 15});

	// советские квартиры и школа
	public static final Block SIDEBOARD = two("sideboard", new double[]{0, 0, 4, 16, 16, 16});
	public static final Block WALL_PHONE = piece("wall_phone", true, new double[]{4, 2, 11, 12, 14, 16});
	public static final Block RADIATOR = register("radiator", new Piece(metal().noCollission().instabreak(), new double[]{1, 1, 11, 15, 11, 16}));
	public static final Block GAS_STOVE = register("gas_stove", new Piece(metal(), new double[]{1, 0, 1, 15, 16, 15}));
	public static final Block SINK = register("sink", new Piece(metal(), new double[]{1, 0, 2, 15, 15, 16}));
	public static final Block SCHOOL_DESK = piece("school_desk", false, new double[]{0, 0, 1, 16, 13, 15});
	public static final Block CHALKBOARD = two("chalkboard", new double[]{0, 0, 14, 16, 16, 16});
	public static final Block COAT_RACK = piece("coat_rack", true, new double[]{0, 0, 11, 16, 16, 16});
	public static final Block CEILING_LAMP = register("ceiling_lamp", new CeilingLamp(BlockBehaviour.Properties.of()
			.mapColor(MapColor.QUARTZ).strength(.3f).sound(SoundType.GLASS).noOcclusion().noCollission()
			.pushReaction(PushReaction.DESTROY).lightLevel(s -> s.getValue(CeilingLamp.LIT) ? 12 : 0)));

	private Decor() {
	}

	public static List<Block> all() {
		return ALL;
	}

	public static BlockState ceilingLamp(boolean lit) {
		return CEILING_LAMP.defaultBlockState().setValue(CeilingLamp.LIT, lit);
	}

	static void init() {
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(tab -> ALL.forEach(tab::accept));
	}

	private static BlockBehaviour.Properties props() {
		return BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(.6f).sound(SoundType.WOOD).noOcclusion().pushReaction(PushReaction.DESTROY);
	}

	private static BlockBehaviour.Properties metal() {
		return BlockBehaviour.Properties.of().mapColor(MapColor.QUARTZ).strength(.8f).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.DESTROY);
	}

	private static BlockBehaviour.Properties wall() {
		return props().noCollission().instabreak();
	}

	/** thin - без столкновения: мелочь на стене и на столе не мешает ходить */
	private static Block piece(String name, boolean thin, double[] box) {
		return register(name, new Piece(thin ? wall() : props(), box));
	}

	private static Block two(String name, double[] box) {
		boolean thin = box[2] >= 9;
		return register(name, new Twin(thin ? wall() : props(), box));
	}

	private static Block register(String name, Block block) {
		ResourceLocation id = ResourceLocation.fromNamespaceAndPath(ParkInit.ID, name);
		Registry.register(BuiltInRegistries.BLOCK, id, block);
		Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties()));
		ALL.add(block);
		return block;
	}

	static class Piece extends HorizontalDirectionalBlock {
		private final VoxelShape[] shapes = new VoxelShape[4];

		Piece(Properties properties, double[] b) {
			super(properties);
			for (Direction dir : Direction.Plane.HORIZONTAL) {
				double[] r = switch (dir) {
					case EAST -> new double[]{16 - b[5], b[1], b[0], 16 - b[2], b[4], b[3]};
					case SOUTH -> new double[]{16 - b[3], b[1], 16 - b[5], 16 - b[0], b[4], 16 - b[2]};
					case WEST -> new double[]{b[2], b[1], 16 - b[3], b[5], b[4], 16 - b[0]};
					default -> b;
				};
				shapes[dir.get2DDataValue()] = Block.box(r[0], r[1], r[2], r[3], r[4], r[5]);
			}
			registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
		}

		@Override
		protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
			return simpleCodec(p -> new Piece(p, new double[]{0, 0, 0, 16, 16, 16}));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(FACING);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return shapes[state.getValue(FACING).get2DDataValue()];
		}

		@Override
		protected boolean isPathfindable(BlockState state, PathComputationType type) {
			return !hasCollision;
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
		}
	}

	/** Два вида под одним именем: половины пианино, угол трубы, манометр вместо вентиля, второй ковёр */
	static class Twin extends Piece {
		public static final IntegerProperty PIECE = IntegerProperty.create("piece", 0, 1);

		Twin(Properties properties, double[] box) {
			super(properties, box);
			registerDefaultState(defaultBlockState().setValue(PIECE, 0));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(FACING, PIECE);
		}

		/** Приседая ставят второй вид */
		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			return super.getStateForPlacement(context).setValue(PIECE, context.getPlayer() != null && context.getPlayer().isShiftKeyDown() ? 1 : 0);
		}
	}

	static class Poster extends Piece {
		public static final IntegerProperty ART = IntegerProperty.create("art", 0, 3);

		Poster(Properties properties) {
			super(properties, new double[]{2, 1, 15, 14, 15, 16});
			registerDefaultState(defaultBlockState().setValue(ART, 0));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(FACING, ART);
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			return super.getStateForPlacement(context).setValue(ART, context.getLevel().random.nextInt(4));
		}
	}

	/** Плафон на потолке: горит тёплым светом (lit=true) или погашен (lit=false) */
	static class CeilingLamp extends Block {
		public static final BooleanProperty LIT = BlockStateProperties.LIT;
		private static final VoxelShape SHAPE = Block.box(4, 12, 4, 12, 16, 12);

		CeilingLamp(Properties properties) {
			super(properties);
			registerDefaultState(stateDefinition.any().setValue(LIT, true));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(LIT);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return SHAPE;
		}

		@Override
		protected boolean isPathfindable(BlockState state, PathComputationType type) {
			return true;
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			return defaultBlockState().setValue(LIT, true);
		}
	}
}
