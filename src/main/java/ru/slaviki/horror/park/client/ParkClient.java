package ru.slaviki.horror.park.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import ru.slaviki.horror.park.ParkInit;

public final class ParkClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		BlockEntityRenderers.register(ParkInit.SIGN_ENTITY, SignRenderer::new);
		BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), ParkInit.POST, ParkInit.LAMP, ParkInit.POLE);
	}
}
