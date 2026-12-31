package ru.slaviki.horror.voice.client;

import java.util.function.Supplier;

import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/** Лампочка светится в полной темноте. Её грани в json помечены "tintindex": 7. */
final class LampModel extends ForwardingBakedModel {
	private static final int LAMP = 7;

	LampModel(BakedModel model) {
		super(model);
	}

	@Override
	public boolean isVanillaAdapter() {
		return false;
	}

	@Override
	public void emitItemQuads(ItemStack stack, Supplier<RandomSource> random, RenderContext context) {
		var renderer = RendererAccess.INSTANCE.getRenderer();
		if (renderer == null) {
			super.emitItemQuads(stack, random, context);
			return;
		}
		RenderMaterial bright = renderer.materialFinder().emissive(true).disableDiffuse(true).find();
		context.pushTransform(quad -> {
			if (quad.colorIndex() == LAMP) {
				quad.material(bright).colorIndex(-1);
			}
			return true;
		});
		super.emitItemQuads(stack, random, context);
		context.popTransform();
	}
}
