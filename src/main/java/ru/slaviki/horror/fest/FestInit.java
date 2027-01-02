package ru.slaviki.horror.fest;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.ArrayList;
import java.util.List;

/** Новогодний вайб: украшения, частицы, небо и меню (клиентская часть в client). */
public final class FestInit implements ModInitializer {
	public static final String ID = "slaviki_fest";
	/** Порядок цветов нити: красный, зелёный, синий, жёлтый, тёплый белый */
	public static final String[] STRING_COLORS = {"red", "green", "blue", "yellow", "warm"};
	/** Восемь видов шаров */
	public static final String[] BAUBLES = {"red", "gold", "blue", "silver", "green", "purple", "white", "pink"};

	private static final List<Item> TAB = new ArrayList<>();

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, path);
	}

	public static final Block HOOK = block("light_hook", new LightHookBlock(soft().noCollission().instabreak().noLootTable()
			.lightLevel(s -> s.getValue(LightHookBlock.LIT) ? 9 : 0)));
	public static final Block FIR = block("fir", new FirBlock(soft().strength(.4f).sound(SoundType.GRASS).noOcclusion().noLootTable()
			.lightLevel(s -> s.getValue(FirBlock.STAGE) >= 2 ? 10 : 0)));
	public static final Block DEER = shown("deer_figure", new FigureBlock(soft().lightLevel(s -> 12), Block.box(1, 0, 5, 15, 16, 11)));
	public static final Block STAR = shown("star_figure", new FigureBlock(soft().lightLevel(s -> 12), Block.box(2, 0, 6, 14, 16, 10)));
	public static final Block FLAKE = shown("flake_figure", new FigureBlock(soft().lightLevel(s -> 12), Block.box(2, 0, 6, 14, 16, 10)));
	public static final Block FLAKE_LAMP = shown("flake_lamp", new HangBlock(soft().lightLevel(s -> 14).noCollission(), 13, 3, 13, 3));
	public static final Block WREATH = shown("wreath", new HangBlock(soft().sound(SoundType.GRASS).noCollission(), 13, 3, 13, 2));
	public static final Block TINSEL_SILVER = shown("tinsel_silver", new HangBlock(soft().noCollission(), 16, 9, 15, 2));
	public static final Block TINSEL_GOLD = shown("tinsel_gold", new HangBlock(soft().noCollission(), 16, 9, 15, 2));
	public static final Block TINSEL_RED = shown("tinsel_red", new HangBlock(soft().noCollission(), 16, 9, 15, 2));
	public static final Block CANDLE = shown("window_candle", new CandleBlock(soft().lightLevel(s -> 10).noCollission()));
	public static final Block GLOBE = shown("snow_globe", new GlobeBlock(soft().sound(SoundType.GLASS).noOcclusion().lightLevel(s -> 5)));
	public static final Block BLOWUP = shown("blowup_snowman", new BlowupBlock(soft().sound(SoundType.WOOL).noOcclusion().lightLevel(s -> 9)));

	public static final BlockEntityType<LightHookEntity> HOOK_ENTITY = entity("light_hook", LightHookEntity::new, HOOK);
	public static final BlockEntityType<FirEntity> FIR_ENTITY = entity("fir", FirEntity::new, FIR);

	public static final Item SAPLING = item("fir_sapling", new BlockItem(FIR, new Item.Properties()));
	public static final Item[] STRINGS = new Item[STRING_COLORS.length];
	public static final Item[] BAUBLE_ITEMS = new Item[BAUBLES.length];

	public static final SimpleParticleType BULLFINCH = particle("bullfinch");
	public static final SimpleParticleType TIT = particle("tit");
	public static final SimpleParticleType BREATH = particle("breath");

	static {
		for (int i = 0; i < STRINGS.length; i++) {
			STRINGS[i] = item("light_string_" + STRING_COLORS[i], new LightStringItem(new Item.Properties().stacksTo(16), i));
		}
		for (int i = 0; i < BAUBLE_ITEMS.length; i++) {
			BAUBLE_ITEMS[i] = item("bauble_" + BAUBLES[i], new Item(new Item.Properties()));
		}
	}

	private static BlockBehaviour.Properties soft() {
		return BlockBehaviour.Properties.of().strength(.3f).sound(SoundType.METAL);
	}

	private static Block block(String name, Block block) {
		return Registry.register(BuiltInRegistries.BLOCK, id(name), block);
	}

	/** Блок с предметом во вкладке */
	private static Block shown(String name, Block block) {
		block(name, block);
		item(name, new BlockItem(block, new Item.Properties()));
		return block;
	}

	private static Item item(String name, Item item) {
		TAB.add(item);
		return Registry.register(BuiltInRegistries.ITEM, id(name), item);
	}

	private static <T extends BlockEntity> BlockEntityType<T> entity(String name, BlockEntityType.BlockEntitySupplier<T> make, Block block) {
		return Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(name), BlockEntityType.Builder.of(make, block).build(null));
	}

	private static SimpleParticleType particle(String name) {
		return Registry.register(BuiltInRegistries.PARTICLE_TYPE, id(name), FabricParticleTypes.simple());
	}

	@Override
	public void onInitialize() {
		FestSounds.init();
		CreativeModeTab tab = FabricItemGroup.builder().title(Component.translatable("itemGroup.slaviki_fest"))
				.icon(() -> new ItemStack(SAPLING))
				.displayItems((params, out) -> TAB.forEach(out::accept)).build();
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("new_year"), tab);
	}
}
