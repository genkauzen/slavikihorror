package ru.slaviki.horror.torch;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.SlavikiHorror;

public final class Torches {
	public static final Block UNLIT = block("unlit_torch", new UnlitTorch.Standing(BlockBehaviour.Properties.ofFullCopy(Blocks.TORCH).lightLevel(state -> 0)));
	// dropsLike запоминает имя сразу, поэтому первый блок к этому моменту уже зарегистрирован
	public static final Block UNLIT_WALL = block("unlit_wall_torch", new UnlitTorch.Wall(BlockBehaviour.Properties.ofFullCopy(Blocks.WALL_TORCH).lightLevel(state -> 0).dropsLike(UNLIT)));
	public static final Item UNLIT_ITEM = Registry.register(BuiltInRegistries.ITEM, id("unlit_torch"),
			new StandingAndWallBlockItem(UNLIT, UNLIT_WALL, new Item.Properties(), Direction.DOWN));

	private Torches() {
	}

	private static ResourceLocation id(String name) {
		return ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, name);
	}

	private static Block block(String name, Block block) {
		return Registry.register(BuiltInRegistries.BLOCK, id(name), block);
	}

	public static void init() {
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(tab -> tab.addAfter(Items.TORCH, UNLIT_ITEM));
	}

	/** Во что превращается факел от дождя, null - не гаснет (факел душ, чужие факелы) */
	static BlockState unlit(BlockState state) {
		if (state.is(Blocks.TORCH)) {
			return UNLIT.defaultBlockState();
		}
		return state.is(Blocks.WALL_TORCH) ? UNLIT_WALL.withPropertiesOf(state) : null;
	}

	/** Ближайший горящий факел, null - нет */
	public static BlockPos near(ServerLevel level, BlockPos center, int radius) {
		return BlockPos.findClosestMatch(center, radius, 5, pos -> ru.slaviki.horror.park.Atlas.live(level, pos) && unlit(level.getBlockState(pos)) != null).orElse(null);
	}

	/** Погасить без дождя. false - здесь нечего гасить. */
	public static boolean snuff(ServerLevel level, BlockPos pos) {
		BlockState dead = unlit(level.getBlockState(pos));
		if (dead == null) {
			return false;
		}
		level.setBlockAndUpdate(pos, dead);
		level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, .22f, 1.5f);
		level.sendParticles(ParticleTypes.SMOKE, pos.getX() + .5, pos.getY() + .7, pos.getZ() + .5, 4, .04, .06, .04, .005);
		return true;
	}

	static BlockState lit(BlockState state) {
		return state.getBlock() instanceof WallTorchBlock ? Blocks.WALL_TORCH.withPropertiesOf(state) : Blocks.TORCH.defaultBlockState();
	}
}
