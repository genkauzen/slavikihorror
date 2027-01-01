package ru.slaviki.horror.gear.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientWorldEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.glfw.GLFW;
import ru.slaviki.horror.gear.GearNet;
import ru.slaviki.horror.gear.ManualItem;
import ru.slaviki.horror.gear.Things;

public class GearClient implements ClientModInitializer {
	static final KeyMapping SAVE = new KeyMapping("key.slaviki_gear.save", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, KeyMapping.CATEGORY_MISC);

	@Override
	public void onInitializeClient() {
		KeyBindingHelper.registerKeyBinding(SAVE);
		BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), Things.TRIPOD, Things.MARKER, Things.SENSOR_BLOCK, Things.MONITOR_BLOCK,
				Things.HEATER, Things.FAN, Things.WEATHER_STATION, Things.SEARCHLIGHT);
		BlockEntityRenderers.register(Things.FAN_ENTITY, FanRenderer::new);
		BlockEntityRenderers.register(Things.SEARCHLIGHT_ENTITY, SearchlightRenderer::new);
		// иней вокруг обогревателя тает и нарастает в пересборке чанков, одного соседства блоку мало
		ru.slaviki.horror.gear.FanEntity.hum = FanHum::at;
		ru.slaviki.horror.gear.Running.changed = (level, pos) -> {
			Minecraft mc = Minecraft.getInstance();
			if (mc.level == level) {
				mc.levelRenderer.setBlocksDirty(pos.getX() - 8, pos.getY() - 3, pos.getZ() - 8, pos.getX() + 8, pos.getY() + 3, pos.getZ() + 8);
			}
		};
		ClientWorldEvents.AFTER_CLIENT_WORLD_CHANGE.register((mc, level) -> {
			// новый мир ещё пуст: всё записанное раньше осталось в прежнем
			Things.WARM.forget(true);
			Things.BEAMS.forget(true);
			Things.WIND.forget(true);
		});
		BlockEntityRenderers.register(Things.TRIPOD_ENTITY, TripodRenderer::new);
		BlockEntityRenderers.register(Things.MARKER_ENTITY, MarkerRenderer::new);
		BlockEntityRenderers.register(Things.MONITOR_ENTITY, MonitorRenderer::new);
		WornRenderer.init();
		ModelLoadingPlugin.register(plugin -> {
			plugin.addModels(FanRenderer.HEAD, FanRenderer.BLADES, SearchlightRenderer.YOKE, SearchlightRenderer.HEAD, SearchlightRenderer.LENS, TripodRenderer.HEAD, TripodRenderer.LAMP, MarkerRenderer.LAMP, WornRenderer.SHOE);
			GlowModel.init(plugin);
		});
		ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
			@Override
			public ResourceLocation getFabricId() {
				return Things.id("effects");
			}

			@Override
			public void onResourceManagerReload(ResourceManager manager) {
				Fx.reload();
				MonitorCapture.reload();
			}
		});
		ManualItem.open = () -> Minecraft.getInstance().setScreen(new ManualScreen());

		receive(GearNet.TabletState.TYPE, TabletScreen::receive);
		receive(GearNet.WatchStart.TYPE, CameraView::start);
		receive(GearNet.Steer.TYPE, CameraView::steer);
		receive(GearNet.WatchStop.TYPE, p -> {
			TabletScreen.lost();
			CameraView.stop();
		});
		receive(GearNet.Speaker.TYPE, TabletSound::beside);
		receive(GearNet.MonitorSpeaker.TYPE, MonitorCapture::speaker);
		receive(GearNet.MonitorFeed.TYPE, MonitorCapture::receive);
		receive(GearNet.World.TYPE, p -> MapStore.enter(p.id()));
		receive(GearNet.AskName.TYPE, p -> Minecraft.getInstance().setScreen(new NameScreen(p.pos())));
		receive(GearNet.AskFrames.TYPE, p -> HeadCam.upload(p.id(), p.count()));
		receive(GearNet.PlayTape.TYPE, p -> {
			Minecraft mc = Minecraft.getInstance();
			if (mc.screen instanceof TabletScreen screen && screen.isMonitor()) {
				screen.openTape(p);
			} else {
				mc.setScreen(new TapeScreen(p));
			}
		});
		receive(GearNet.WallTape.TYPE, WallTapes::receive);
		receive(GearNet.TapeAt.TYPE, WallTapes::at);
		receive(GearNet.TapeFrames.TYPE, TapeScreen::receive);
		receive(GearNet.TapeSounds.TYPE, TapeScreen::receiveSounds);
		receive(GearNet.TapeVoice.TYPE, TapeScreen::receiveVoice);

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			Meal.tick(mc);
			CameraView.tick(mc);
			MonitorCapture.tick(mc);
			WallTapes.tick(mc);
			HeadCam.tick(mc);
			MapStore.tick(mc);
		});
		HudRenderCallback.EVENT.register(HeadCam::hud);
		// приходит и при обрыве связи, поэтому всё клиентское - в главном потоке
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(() -> {
			Things.WARM.forget(true);
			Things.BEAMS.forget(true);
			CameraView.stop();
			WallTapes.clear();
			MonitorCapture.dispose();
			HeadCam.forget();
			MapStore.leave();
		}));
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
			MonitorCapture.dispose();
			MapStore.leave();
			MapStore.shutdown();
			HeadCam.close();
			Fx.close();
		});
	}

	private static <T extends CustomPacketPayload> void receive(CustomPacketPayload.Type<T> type, java.util.function.Consumer<T> action) {
		ClientPlayNetworking.registerGlobalReceiver(type, (payload, context) -> action.accept(payload));
	}

	static void send(CustomPacketPayload payload) {
		if (Minecraft.getInstance().getConnection() != null && ClientPlayNetworking.canSend(payload.type())) {
			ClientPlayNetworking.send(payload);
		}
	}
}
