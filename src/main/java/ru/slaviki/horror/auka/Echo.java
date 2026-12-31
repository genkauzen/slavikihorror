package ru.slaviki.horror.auka;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Восемь звуков, которые умеет повторять Аука. Все - звуки самой игры, те же, что человек только что издал. */
public enum Echo {
	STONE(SoundEvents.STONE_HIT, 5, 5, .9f), WOOD(SoundEvents.WOOD_HIT, 5, 5, .9f), SOIL(SoundEvents.GRAVEL_HIT, 4, 5, .8f), SNOW(SoundEvents.SNOW_STEP, 5, 9, .5f),
	DOOR(SoundEvents.WOODEN_DOOR_OPEN, 1, 0, .8f), CHEST(SoundEvents.CHEST_OPEN, 1, 0, .7f), TORCH(SoundEvents.WOOD_PLACE, 1, 0, .8f), METAL(SoundEvents.METAL_HIT, 4, 6, .9f);

	final SoundEvent sound;
	/** Сколько ударов подряд и через сколько тиков */
	final int times, every;
	final float volume;

	Echo(SoundEvent sound, int times, int every, float volume) {
		this.sound = sound;
		this.times = times;
		this.every = every;
		this.volume = volume;
	}

	/** Чем звучит сломанный блок. null - такого он не умеет. */
	static Echo broken(BlockState state) {
		SoundType type = state.getSoundType();
		if (type == SoundType.WOOD || type == SoundType.CHERRY_WOOD || type == SoundType.LADDER) {
			return WOOD;
		}
		if (type == SoundType.METAL || type == SoundType.COPPER || type == SoundType.ANVIL || type == SoundType.CHAIN) {
			return METAL;
		}
		if (type == SoundType.GRAVEL || type == SoundType.GRASS || type == SoundType.ROOTED_DIRT || type == SoundType.SAND || type == SoundType.MUD) {
			return SOIL;
		}
		if (type == SoundType.SNOW || type == SoundType.POWDER_SNOW) {
			return SNOW;
		}
		return state.requiresCorrectToolForDrops() || type == SoundType.STONE || type == SoundType.DEEPSLATE ? STONE : null;
	}

	/** Чем звучит то, что открывают рукой */
	static Echo used(BlockState state) {
		if (state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock) {
			return DOOR;
		}
		return state.getBlock() instanceof ChestBlock ? CHEST : null;
	}
}
