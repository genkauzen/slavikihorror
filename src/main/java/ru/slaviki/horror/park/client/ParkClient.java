package ru.slaviki.horror.park.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import ru.slaviki.horror.park.ParkInit;
import ru.slaviki.horror.park.build.Decor;

public final class ParkClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		BlockEntityRenderers.register(ParkInit.SIGN_ENTITY, SignRenderer::new);
		BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), ParkInit.POST, ParkInit.LAMP, ParkInit.POLE,
				Decor.PRICE_TAG, Decor.WALL_PHONE, Decor.RADIATOR, Decor.COAT_RACK, Decor.CEILING_LAMP);
		BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.translucent(), Decor.FRIDGE_CASE, Decor.SIDEBOARD, Decor.BOTTLE_CRATE);
	}
}
