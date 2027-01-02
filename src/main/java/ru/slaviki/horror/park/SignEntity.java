package ru.slaviki.horror.park;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Что написано на указателе */
public final class SignEntity extends BlockEntity {
	private List<Crossings.Line> lines = List.of();

	public SignEntity(BlockPos pos, BlockState state) {
		super(ParkInit.SIGN_ENTITY, pos, state);
	}

	public List<Crossings.Line> lines() {
		return lines;
	}

	void set(List<Crossings.Line> now) {
		lines = now;
		setChanged();
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		ListTag list = new ListTag();
		for (Crossings.Line line : lines) {
			CompoundTag one = new CompoundTag();
			one.putString("To", line.to().id());
			one.putInt("Way", line.way());
			one.putInt("Far", line.far());
			list.add(one);
		}
		tag.put("Lines", list);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		List<Crossings.Line> now = new ArrayList<>();
		for (Tag each : tag.getList("Lines", Tag.TAG_COMPOUND)) {
			CompoundTag one = (CompoundTag) each;
			for (Place place : Place.values()) {
				if (place.id().equals(one.getString("To"))) {
					now.add(new Crossings.Line(place, one.getInt("Way") & 3, one.getInt("Far")));
				}
			}
		}
		lines = List.copyOf(now);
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
