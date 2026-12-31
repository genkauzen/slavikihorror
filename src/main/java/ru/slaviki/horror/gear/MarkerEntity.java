package ru.slaviki.horror.gear;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.minecraft.world.level.block.state.BlockState;

/** GPS-маячок: имя, цвет (в состоянии блока) и заряд на 30 дней */
public class MarkerEntity extends BatteryEntity {
	public static final int CAPACITY = 30 * Things.DAY;
	public static final int NAME = 24;

	private String name = "";
	/** Кто поставил и ещё не подписал. Подписать может только он. */
	private UUID unnamedBy;

	public MarkerEntity(BlockPos pos, BlockState state) {
		super(Things.MARKER_ENTITY, CAPACITY, pos, state);
	}

	public String name() {
		return name;
	}

	public MarkerBlock.Color color() {
		return getBlockState().getValue(MarkerBlock.COLOR);
	}

	void awaitName(ServerPlayer player) {
		unnamedBy = player.getUUID();
	}

	/** Имя из окна при установке */
	public boolean sign(ServerPlayer player, String text) {
		if (!player.getUUID().equals(unnamedBy) || !name.isEmpty() || !player.canInteractWithBlock(worldPosition, 4)) {
			return false;
		}
		unnamedBy = null;
		name = clean(text);
		changed();
		return true;
	}

	static String clean(String text) {
		String clean = StringUtil.filterText(text).strip();
		return clean.length() > NAME ? clean.substring(0, NAME) : clean;
	}

	@Override
	public void changed() {
		super.changed();
		if (level instanceof ServerLevel server) {
			GearState.of(server.getServer()).putMarker(this);
		}
	}

	@Override
	protected void applyImplicitComponents(DataComponentInput input) {
		super.applyImplicitComponents(input);
		Component custom = input.get(DataComponents.CUSTOM_NAME);
		name = custom == null ? "" : clean(custom.getString());
	}

	@Override
	protected void collectImplicitComponents(DataComponentMap.Builder components) {
		super.collectImplicitComponents(components);
		if (!name.isEmpty()) {
			components.set(DataComponents.CUSTOM_NAME, Component.literal(name));
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.putString("name", name);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		name = tag.getString("name");
	}
}
