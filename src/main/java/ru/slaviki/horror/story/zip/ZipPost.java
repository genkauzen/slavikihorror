package ru.slaviki.horror.story.zip;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import ru.slaviki.horror.story.StoryInit;

/** Верхняя половина опоры помнит, куда уходит трос. С одной опоры вниз - один трос, сверху к ней могут прийти несколько. */
public final class ZipPost extends BlockEntity {
	private BlockPos to;

	public ZipPost(BlockPos pos, BlockState state) {
		super(StoryInit.ZIP_POST_ENTITY, pos, state);
	}

	/** Верхняя половина нижней опоры; null - троса нет */
	public BlockPos to() {
		return to;
	}

	/** При создании мира: соседей ещё нет, рассылать некому */
	public void set(BlockPos to) {
		this.to = to == null ? null : to.immutable();
		setChanged();
	}

	public void tie(BlockPos to) {
		set(to);
		if (level != null && getBlockState().getBlock() instanceof ZipPostBlock) {
			level.setBlock(worldPosition, getBlockState().setValue(ZipPostBlock.ROPE, to != null), 3);
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
		}
	}

	/** Трос снят: моток падает к опоре */
	void cut() {
		if (to != null && level != null && !level.isClientSide) {
			to = null;
			Block.popResource(level, worldPosition, new ItemStack(StoryInit.ZIP_ROPE));
			level.playSound(null, worldPosition, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1, .8f);
		}
	}

	/** Стоит ли на этом месте верхняя половина опоры. Незагруженное считается целым. */
	static boolean stands(Level level, BlockPos top) {
		if (!ru.slaviki.horror.park.Atlas.live(level, top)) {
			return true;
		}
		BlockState state = level.getBlockState(top);
		return state.getBlock() instanceof ZipPostBlock && state.getValue(ZipPostBlock.HALF) == DoubleBlockHalf.UPPER;
	}

	/** Нижнюю опору сломали: трос падает */
	void tick() {
		if (to != null && level.getGameTime() % 10 == 0 && !stands(level, to)) {
			cut();
			tie(null);
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		if (to != null) {
			tag.putLong("To", to.asLong());
		}
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		to = tag.contains("To") ? BlockPos.of(tag.getLong("To")) : null;
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveCustomOnly(registries);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}
}
