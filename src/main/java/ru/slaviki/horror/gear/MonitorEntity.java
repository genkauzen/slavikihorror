package ru.slaviki.horror.gear;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Состояние настенного монитора: к какому планшету привязан, какая камера выбрана, звук и ночной режим. */
public class MonitorEntity extends BlockEntity {
	public static final Set<MonitorEntity> LOADED = ConcurrentHashMap.newKeySet();

	private UUID tabletId;
	private int camIndex = -1;
	private GlobalPos camPos;
	private boolean soundOn = true;
	private boolean nightMode = true;
	private String camName = "";
	/** Как камеру зовут на стене: имя от игроков или '#' и то, что рядом с ней */
	private String camSpot = "";
	private long lastNoiseTick = -100;

	private static boolean registered;

	public MonitorEntity(BlockPos pos, BlockState state) {
		super(Things.MONITOR_ENTITY, pos, state);
	}

	static void init() {
		if (registered) {
			return;
		}
		registered = true;
		ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof MonitorEntity monitor) {
				LOADED.add(monitor);
			}
		});
		ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof MonitorEntity monitor) {
				LOADED.remove(monitor);
			}
		});
	}

	public UUID tabletId() {
		return tabletId;
	}

	public int camIndex() {
		return camIndex;
	}

	public GlobalPos camPos() {
		return camPos;
	}

	public boolean isSoundOn() {
		return soundOn;
	}

	public boolean isNightMode() {
		return nightMode;
	}

	public void setNightMode(boolean nightMode) {
		this.nightMode = nightMode;
		changed();
	}

	public String camName() {
		return camName;
	}

	public String camSpot() {
		return camSpot;
	}

	private static String spot(GearState.Cam cam) {
		return !cam.name.isEmpty() ? cam.name : cam.spot.kind().isEmpty() ? "" : "#" + cam.spot.kind();
	}

	/** Камеру назвали или вокруг неё что-то построили: подпись на стене догоняет */
	void rename(GearState.Cam cam) {
		if (cam.pos.equals(camPos) && !spot(cam).equals(camSpot)) {
			camSpot = spot(cam);
			changed();
		}
	}

	public boolean isOn() {
		return camIndex >= 0 && tabletId != null;
	}

	boolean allowNoise(long now) {
		if (now - lastNoiseTick < 10) {
			return false;
		}
		lastNoiseTick = now;
		return true;
	}

	public Component bind(ServerPlayer player, ItemStack stack) {
		Tablets.Access access = Tablets.turnOn(player, stack);
		if (access == Tablets.Access.EMPTY) {
			Tablets.denied(player);
			return Component.translatable("message.slaviki_gear.tablet_empty");
		}
		GearState.Tablet tablet = Tablets.of(player, stack);
		if (access != Tablets.Access.OK) {
			Tablets.denied(player);
			return Component.translatable("message.slaviki_gear.locked", tablet.ownerName);
		}
		this.tabletId = tablet.id;
		ServerLevel level = player.serverLevel();
		long now = level.getServer().overworld().getGameTime();
		if (tablet.cams.isEmpty()) {
			this.camIndex = -1;
			this.camPos = null;
			this.camName = "";
			syncBlockState();
			changed();
			level.playSound(null, worldPosition, Things.CAMERA_LINK, SoundSource.BLOCKS, .6f, 1f);
			return Component.translatable("message.slaviki_gear.monitor.no_cameras");
		}
		int pick = 0;
		for (int i = 0; i < tablet.cams.size(); i++) {
			GearState.Cam cam = tablet.cams.get(i);
			if (cam.works(now) && cam.pos.dimension() == level.dimension()) {
				pick = i;
				break;
			}
		}
		selectCam(tablet, pick);
		syncBlockState();
		changed();
		level.playSound(null, worldPosition, Things.CAMERA_LINK, SoundSource.BLOCKS, .6f, 1f);
		return Component.translatable("message.slaviki_gear.monitor.linked", pick + 1);
	}

	public Component cycle(ServerLevel level) {
		if (tabletId == null) {
			camIndex = -1;
			camPos = null;
			camName = "";
			syncBlockState();
			changed();
			return Component.translatable("message.slaviki_gear.monitor.unlinked");
		}
		long now = level.getServer().overworld().getGameTime();
		GearState.Tablet tablet = GearState.of(level.getServer()).tablet(tabletId, now);
		if (tablet.cams.isEmpty()) {
			camIndex = -1;
			camPos = null;
			camName = "";
			syncBlockState();
			changed();
			return Component.translatable("message.slaviki_gear.monitor.no_cameras");
		}
		int next;
		if (camIndex < 0) {
			next = 0;
		} else if (camIndex + 1 >= tablet.cams.size()) {
			next = -1;
		} else {
			next = camIndex + 1;
		}
		if (next < 0) {
			camIndex = -1;
			camPos = null;
			camName = "";
			syncBlockState();
			changed();
			return Component.translatable("message.slaviki_gear.monitor.off");
		}
		selectCam(tablet, next);
		syncBlockState();
		changed();
		GearState.Cam cam = tablet.cams.get(next);
		if (!cam.works(now) || cam.pos.dimension() != level.dimension()) {
			return Component.translatable("message.slaviki_gear.monitor.offline", next + 1);
		}
		return Component.translatable("message.slaviki_gear.monitor.camera", next + 1, Battery.percent(cam.part(now)));
	}

	public boolean toggleSound() {
		soundOn = !soundOn;
		syncBlockState();
		changed();
		return soundOn;
	}

	public boolean toggleNight(ServerLevel level) {
		nightMode = !nightMode;
		changed();
		Watch.syncMonitor(level, worldPosition);
		return nightMode;
	}

	public boolean select(ServerLevel level, int index) {
		if (tabletId == null) {
			return false;
		}
		long now = level.getServer().overworld().getGameTime();
		GearState.Tablet tablet = GearState.of(level.getServer()).tablet(tabletId, now);
		if (index < 0 || index >= tablet.cams.size()) {
			return false;
		}
		selectCam(tablet, index);
		syncBlockState();
		changed();
		Watch.syncMonitor(level, worldPosition);
		return true;
	}

	public void powerOff(ServerLevel level) {
		camIndex = -1;
		camPos = null;
		camName = "";
		syncBlockState();
		changed();
		Watch.syncMonitor(level, worldPosition);
	}

	private void selectCam(GearState.Tablet tablet, int index) {
		this.camIndex = index;
		GearState.Cam cam = tablet.cams.get(index);
		this.camPos = cam.pos;
		this.camName = "#" + (index + 1);
		this.camSpot = spot(cam);
	}

	/** Текущая привязанная камера, даже если села или в другом измерении. Обновляет индекс, если список изменился. */
	public GearState.Cam resolveCam(ServerLevel level) {
		if (tabletId == null || camIndex < 0) {
			return null;
		}
		long now = level.getServer().overworld().getGameTime();
		GearState.Tablet tablet = GearState.of(level.getServer()).tablet(tabletId, now);
		if (tablet.cams.isEmpty()) {
			return null;
		}
		if (camPos != null) {
			int found = tablet.index(camPos);
			if (found >= 0) {
				if (found != camIndex) {
					camIndex = found;
					camName = "#" + (found + 1);
					changed();
				}
				return tablet.cams.get(found);
			}
			// камера была снята/удалена
			return null;
		}
		if (camIndex < tablet.cams.size()) {
			GearState.Cam cam = tablet.cams.get(camIndex);
			camPos = cam.pos;
			camName = "#" + (camIndex + 1);
			changed();
			return cam;
		}
		return null;
	}

	/** Работающая камера в этом же измерении, null - сигнала нет */
	public GearState.Cam liveCam(ServerLevel level) {
		GearState.Cam cam = resolveCam(level);
		if (cam == null) {
			return null;
		}
		long now = level.getServer().overworld().getGameTime();
		if (!cam.works(now) || cam.pos.dimension() != level.dimension()) {
			return null;
		}
		if (ru.slaviki.horror.park.Atlas.live(level, cam.pos.pos()) && !(level.getBlockEntity(cam.pos.pos()) instanceof TripodEntity)) {
			GearState.of(level.getServer()).removeCamera(cam.pos);
			return null;
		}
		return cam;
	}

	private void syncBlockState() {
		if (level != null && !level.isClientSide) {
			MonitorBlock.updateState(level, worldPosition, isOn(), soundOn);
		}
	}

	public void changed() {
		setChanged();
		if (level != null && !level.isClientSide) {
			BlockState state = getBlockState();
			level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		if (tabletId != null) {
			tag.putUUID("tablet", tabletId);
		}
		tag.putInt("cam_index", camIndex);
		if (camPos != null) {
			tag.putString("cam_dim", camPos.dimension().location().toString());
			tag.putLong("cam_pos", camPos.pos().asLong());
		}
		tag.putBoolean("sound_on", soundOn);
		tag.putBoolean("night_mode", nightMode);
		tag.putString("cam_name", camName);
		tag.putString("cam_spot", camSpot);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		tabletId = tag.hasUUID("tablet") ? tag.getUUID("tablet") : null;
		camIndex = tag.contains("cam_index") ? tag.getInt("cam_index") : -1;
		if (tag.contains("cam_dim") && tag.contains("cam_pos")) {
			camPos = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(tag.getString("cam_dim"))), BlockPos.of(tag.getLong("cam_pos")));
		} else {
			camPos = null;
		}
		soundOn = !tag.contains("sound_on") || tag.getBoolean("sound_on");
		nightMode = !tag.contains("night_mode") || tag.getBoolean("night_mode");
		camName = tag.getString("cam_name");
		camSpot = tag.getString("cam_spot");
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
