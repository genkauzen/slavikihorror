package ru.slaviki.horror.gear;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** Обогреватель: от вышки бесплатно, без неё доедает вставленную батарейку */
public class HeaterEntity extends PluggedEntity {
	/** Одной батарейки хватает на игровые сутки без сети */
	public static final int CAPACITY = Things.DAY;
	private int charge;

	public HeaterEntity(BlockPos pos, BlockState state) {
		super(Things.HEATER_ENTITY, Things.WARM, pos, state);
	}

	public int charge() {
		return charge;
	}

	@Override
	boolean fed(ServerLevel level) {
		return charge > 0 || super.fed(level);
	}

	/** Новая батарейка из руки. false - это не батарейка или прежняя почти полна */
	public boolean refill(ItemStack battery, Player player) {
		if (!Battery.isBattery(battery) || charge > CAPACITY * .98f) {
			return false;
		}
		if (!level.isClientSide) {
			battery.consume(1, player);
			charge = CAPACITY;
			setChanged();
			level.playSound(null, worldPosition, Things.BATTERY_INSERT, SoundSource.BLOCKS, .7f, 1);
			refresh();
		}
		return true;
	}

	@Override
	void tick() {
		if (Math.floorMod(level.getGameTime() + worldPosition.hashCode(), STEP) != 0) {
			return;
		}
		if (charge > 0 && getBlockState().getValue(ON) && !mains((ServerLevel) level, worldPosition)) {
			charge = Math.max(0, charge - STEP);
			setChanged();
		}
		refresh();
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.putInt("charge", charge);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		charge = tag.getInt("charge");
	}
}
