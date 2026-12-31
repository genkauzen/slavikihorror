package ru.slaviki.horror.gear;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Стоящий прибор. Помнит, когда сядет, поэтому разряжается и в незагруженных чанках. */
public abstract class BatteryEntity extends BlockEntity {
	private final int capacity;
	private long emptyAt;

	protected BatteryEntity(BlockEntityType<?> type, int capacity, BlockPos pos, BlockState state) {
		super(type, pos, state);
		this.capacity = capacity;
	}

	public int charge() {
		return level == null ? 0 : (int) Math.clamp(emptyAt - level.getGameTime(), 0, capacity);
	}

	public boolean works() {
		return charge() > 0;
	}

	public float part() {
		return (float) charge() / capacity;
	}

	public long emptyAt() {
		return emptyAt;
	}

	public void setCharge(int ticks) {
		emptyAt = level.getGameTime() + ticks;
		changed();
	}

	/** Новая батарейка из руки */
	public boolean refill(ItemStack battery, Player player) {
		if (!Battery.isBattery(battery) || charge() > capacity * .98f) {
			return false;
		}
		if (!level.isClientSide) {
			battery.consume(1, player);
			setCharge(capacity);
			level.playSound(null, worldPosition, Things.BATTERY_INSERT, net.minecraft.sounds.SoundSource.BLOCKS, .7f, 1);
		}
		return true;
	}

	public GlobalPos where() {
		return GlobalPos.of(level.dimension(), worldPosition);
	}

	/** Сохранить и показать игрокам */
	public void changed() {
		setChanged();
		if (!level.isClientSide) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	@Override
	protected void applyImplicitComponents(DataComponentInput input) {
		super.applyImplicitComponents(input);
		if (level != null) {
			emptyAt = level.getGameTime() + Math.min(input.getOrDefault(Things.CHARGE, 0), capacity);
		}
	}

	@Override
	protected void collectImplicitComponents(DataComponentMap.Builder components) {
		super.collectImplicitComponents(components);
		components.set(Things.CHARGE, charge());
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.putLong("empty_at", emptyAt);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		emptyAt = tag.getLong("empty_at");
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveCustomOnly(registries);
	}
}
