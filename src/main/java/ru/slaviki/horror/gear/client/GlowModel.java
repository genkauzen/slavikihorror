package ru.slaviki.horror.gear.client;

import java.util.function.Supplier;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import ru.slaviki.horror.gear.Gear;

/** Экран планшета в руке светится сам: грани с tintindex 99 рисуются полной яркостью, ночь у нас чёрная */
final class GlowModel extends ForwardingBakedModel {
	private static final int GLOW = 99;

	private GlowModel(BakedModel model) {
		wrapped = model;
	}

	static void init(ModelLoadingPlugin.Context plugin) {
		plugin.modifyModelAfterBake().register((model, context) -> {
			var id = context.topLevelId();
			return model != null && id != null && id.id().getNamespace().equals(Gear.ID) && id.id().getPath().equals("tablet") ? new GlowModel(model) : model;
		});
	}

	@Override
	public boolean isVanillaAdapter() {
		return false;
	}

	@Override
	public void emitItemQuads(ItemStack stack, Supplier<RandomSource> random, RenderContext context) {
		var renderer = RendererAccess.INSTANCE.getRenderer();
		RenderMaterial glow = renderer == null ? null : renderer.materialFinder().emissive(true).disableDiffuse(true).find();
		context.pushTransform(quad -> {
			if (glow != null && quad.colorIndex() == GLOW) {
				quad.material(glow);
				quad.colorIndex(-1);
			}
			return true;
		});
		super.emitItemQuads(stack, random, context);
		context.popTransform();
	}
}
