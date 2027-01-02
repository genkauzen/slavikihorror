package ru.slaviki.horror.fest.client;

import java.util.Set;
import java.util.function.Supplier;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.fest.FestInit;

/** Лампы фигур видны в полной темноте: их грани в json помечены "tintindex": 7. Так же, как гирлянда первой главы. */
final class Glow extends ForwardingBakedModel {
	private static final Set<String> LIT = Set.of("deer_figure", "star_figure", "flake_figure", "flake_lamp", "wreath", "window_candle", "snow_globe", "blowup_snowman");

	private Glow(BakedModel model) {
		wrapped = model;
	}

	static void init() {
		ModelLoadingPlugin.register(plugin -> plugin.modifyModelAfterBake().register((model, context) -> {
			var id = context.topLevelId();
			boolean ours = model != null && id != null && id.id().getNamespace().equals(FestInit.ID) && LIT.contains(id.id().getPath());
			return ours ? new Glow(model) : model;
		}));
	}

	@Override
	public boolean isVanillaAdapter() {
		return false;
	}

	private static boolean glow(RenderContext context) {
		var renderer = RendererAccess.INSTANCE.getRenderer();
		if (renderer == null) {
			return false;
		}
		RenderMaterial bright = renderer.materialFinder().emissive(true).disableDiffuse(true).ambientOcclusion(TriState.FALSE).find();
		context.pushTransform(quad -> {
			if (quad.colorIndex() == 7) {
				quad.material(bright).colorIndex(-1);
			}
			return true;
		});
		return true;
	}

	@Override
	public void emitBlockQuads(BlockAndTintGetter world, BlockState state, BlockPos pos, Supplier<RandomSource> random, RenderContext context) {
		boolean pushed = glow(context);
		super.emitBlockQuads(world, state, pos, random, context);
		if (pushed) {
			context.popTransform();
		}
	}

	@Override
	public void emitItemQuads(ItemStack stack, Supplier<RandomSource> random, RenderContext context) {
		boolean pushed = glow(context);
		super.emitItemQuads(stack, random, context);
		if (pushed) {
			context.popTransform();
		}
	}
}
