package ru.slaviki.horror.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourcePackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.client.atmos.Atmosphere;
import ru.slaviki.horror.client.intruder.IntruderRenderer;
import ru.slaviki.horror.client.sky.NightSky;
import ru.slaviki.horror.night.Frost;
import ru.slaviki.horror.night.Winter;
import ru.slaviki.horror.torch.Torches;

public class HorrorClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ru.slaviki.horror.update.client.UpdateMenu.init();
		net.fabricmc.fabric.api.client.networking.v1.ClientLoginNetworking.registerGlobalReceiver(ru.slaviki.horror.update.Handshake.ID, (client, handler, buf, listeners) ->
				java.util.concurrent.CompletableFuture.completedFuture(net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create().writeUtf(ru.slaviki.horror.update.Handshake.version())));
		ru.slaviki.horror.diary.client.ClientWatch.init();
		CrawlKey.init();
		HeldLight.init();
		Flickers.init();
		DayCounter.init();
		BushyLeaves.init();
		FrostGlass.init();
		ru.slaviki.horror.client.glass.Windows.init();
		// мокрые холодные текстуры. В списке текстур их можно выключить, тогда чистая ваниль.
		ResourceManagerHelper.registerBuiltinResourcePack(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "forest"),
				FabricLoader.getInstance().getModContainer(SlavikiHorror.MOD_ID).orElseThrow(), Component.translatable("pack.slavikihorror.forest"), ResourcePackActivationType.DEFAULT_ENABLED);
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(Frost.Wipe.TYPE, (wipe, context) -> {
			Frost.mark(wipe.pos(), wipe.clean());
			var pos = wipe.pos();
			context.client().levelRenderer.setBlocksDirty(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ());
		});
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			if (!client.hasSingleplayerServer()) {
				Frost.forget();
			}
		});
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(ru.slaviki.horror.night.Storm.Turn.TYPE, (turn, context) -> {
			if (context.client().level == null) {
				return;
			}
			var kinds = ru.slaviki.horror.night.Weather.Kind.values();
			int nowIdx = turn.now(), nextIdx = turn.next();
			if (nowIdx < 0 || nowIdx >= kinds.length || nextIdx < 0 || nextIdx >= kinds.length) {
				return;
			}
			long now = context.client().level.getGameTime();
			if (!context.client().hasSingleplayerServer()) {
				ru.slaviki.horror.night.Weather.set(kinds[nowIdx], now, kinds[nextIdx], turn.left() <= 0 ? Long.MAX_VALUE : now + turn.left());
			}
		});
		boolean[] frost = {false};
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level == null || mc.level.getGameTime() % 100 != 0) {
				return;
			}
			Winter.update(mc.level);
			if (Frost.season() != frost[0]) {
				frost[0] = Frost.season();
				mc.levelRenderer.allChanged();      // стёкла по всему миру затянуло или оттаяло
			}
		});
		IntruderRenderer.init();
		ru.slaviki.horror.client.badge.BadgeView.init();
		TrackRenderer.init();
		Rimed.init();
		FlareLight.init();
		BlockRenderLayerMap.INSTANCE.putBlock(ru.slaviki.horror.signal.Signals.BELL, RenderType.cutout());
		Atmosphere.init();
		ru.slaviki.horror.client.atmos.Shelter.init();
		ru.slaviki.horror.client.music.Dread.init();
		NightSky.init();
		ru.slaviki.horror.client.sky.SleighView.init();
		BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), Torches.UNLIT, Torches.UNLIT_WALL);
		ItemProperties.register(ru.slaviki.horror.gear.Flashlight.ITEM, ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "on"),
				(stack, level, entity, seed) -> ru.slaviki.horror.gear.Flashlight.on(stack) ? 1 : 0);
		// в своей вытянутой руке он лежит иначе, чем в руке куклы
		boolean hands = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("hmi_animations");
		ItemProperties.register(ru.slaviki.horror.gear.Flashlight.ITEM, ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "mine"),
				(stack, level, entity, seed) -> hands && entity != null && entity == net.minecraft.client.Minecraft.getInstance().player
						&& net.minecraft.client.Minecraft.getInstance().options.getCameraType().isFirstPerson() ? 1 : 0);
		// факел в руке под водой выглядит потухшим
		ItemProperties.register(Items.TORCH, ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "wet"),
				(stack, level, entity, seed) -> entity instanceof Player player && player.isUnderWater() ? 1 : 0);
	}
}
