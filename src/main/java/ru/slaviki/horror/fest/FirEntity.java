package ru.slaviki.horror.fest;

import java.util.Arrays;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class FirEntity extends BlockEntity {
	/** Сколько шаров держит ёлка на каждой ступени */
	private static final int PER_STAGE = 6;
	private int[] balls = new int[0];

	public FirEntity(BlockPos pos, BlockState state) {
		super(FestInit.FIR_ENTITY, pos, state);
	}

	public int[] balls() {
		return balls;
	}

	boolean hang(int color, int stage) {
		if (balls.length >= stage * PER_STAGE) {
			return false;
		}
		balls = Arrays.copyOf(balls, balls.length + 1);
		balls[balls.length - 1] = color;
		push();
		return true;
	}

	int takeLast() {
		if (balls.length == 0) {
			return -1;
		}
		int color = balls[balls.length - 1];
		balls = Arrays.copyOf(balls, balls.length - 1);
		push();
		return color;
	}

	private void push() {
		setChanged();
		level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
		tag.putIntArray("Balls", balls);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
		balls = tag.getIntArray("Balls");
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
		return saveWithoutMetadata(lookup);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}
}
