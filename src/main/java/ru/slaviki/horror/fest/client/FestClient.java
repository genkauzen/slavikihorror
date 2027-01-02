package ru.slaviki.horror.fest.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import ru.slaviki.horror.fest.FestInit;

public final class FestClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		BlockRenderLayerMap.INSTANCE.putBlock(FestInit.GLOBE, RenderType.translucent());
		BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), FestInit.WREATH, FestInit.TINSEL_GOLD, FestInit.TINSEL_RED, FestInit.TINSEL_SILVER);
		BlockEntityRenderers.register(FestInit.HOOK_ENTITY, LightRenderer::new);
		BlockEntityRenderers.register(FestInit.FIR_ENTITY, FirRenderer::new);
		ParticleFactoryRegistry.getInstance().register(FestInit.BULLFINCH, Flakes.Bird::provider);
		ParticleFactoryRegistry.getInstance().register(FestInit.TIT, Flakes.Bird::provider);
		ParticleFactoryRegistry.getInstance().register(FestInit.BREATH, Flakes.Breath::provider);
		Glow.init();
		Vibe.init();
	}
}
