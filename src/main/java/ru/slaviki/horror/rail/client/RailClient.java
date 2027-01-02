package ru.slaviki.horror.rail.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.NoopRenderer;
import ru.slaviki.horror.rail.CarAnchorEntity;
import ru.slaviki.horror.rail.CarKind;
import ru.slaviki.horror.rail.RailInit;

/** Клиентская регистрация моделей вагонов, рендера якоря, поезда-призрака и качки на рессорах. */
public final class RailClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		for (CarKind kind : CarKind.values()) {
			EntityModelLayerRegistry.registerModelLayer(RailModel.layerId(kind), () -> RailModel.layer(kind));
		}
		BlockEntityRenderers.register(RailInit.CAR_ANCHOR_ENTITY, CarRenderer::new);
		EntityRendererRegistry.register(RailInit.SEAT, NoopRenderer::new);
		EntityRendererRegistry.register(RailInit.GHOST_TRAIN, GhostTrainRenderer::new);

		ClientPlayNetworking.registerGlobalReceiver(RailInit.Sway.TYPE, (payload, ctx) -> ctx.client().execute(() -> {
			var level = ctx.client().level;
			if (level != null && level.getBlockEntity(payload.anchor()) instanceof CarAnchorEntity anchor) {
				anchor.kickSway(payload.roll(), payload.pitch());
			}
		}));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
			if (mc.level != null) {
				CarAnchorEntity.clearLevel(mc.level);
			}
		});
	}
}
