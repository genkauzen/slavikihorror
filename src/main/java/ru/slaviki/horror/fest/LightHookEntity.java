package ru.slaviki.horror.fest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class LightHookEntity extends BlockEntity {
	private BlockPos other;
	private boolean master;
	private int mode;

	public LightHookEntity(BlockPos pos, BlockState state) {
		super(FestInit.HOOK_ENTITY, pos, state);
	}

	public BlockPos other() {
		return other;
	}

	public boolean master() {
		return master;
	}

	public int mode() {
		return mode;
	}

	void link(BlockPos to, boolean main) {
		other = to.immutable();
		master = main;
		push();
	}

	void unlink() {
		other = null;
	}

	void setMode(int mode) {
		this.mode = mode;
		push();
	}

	private void push() {
		setChanged();
		if (level != null) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
		if (other != null) {
			tag.putLong("Other", other.asLong());
		}
		tag.putBoolean("Master", master);
		tag.putInt("Mode", mode);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
		other = tag.contains("Other") ? BlockPos.of(tag.getLong("Other")) : null;
		master = tag.getBoolean("Master");
		mode = tag.getInt("Mode");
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
