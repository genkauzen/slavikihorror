package ru.slaviki.horror.story.client;

import java.util.function.Supplier;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.story.StoryInit;

/** Лампочки гирлянды и ёлки видны в полной темноте. Их грани в json помечены "tintindex": 7. */
final class YuleLights extends ForwardingBakedModel {
	private static final int LAMP = 7;

	private YuleLights(BakedModel model) {
		wrapped = model;
	}

	static void init() {
		ColorProviderRegistry.BLOCK.register((state, level, pos, index) -> index == 0 ? FoliageColor.getEvergreenColor() : -1, StoryInit.TREE);
		ColorProviderRegistry.ITEM.register((stack, index) -> index == 0 ? 0xFF000000 | FoliageColor.getEvergreenColor() : -1, StoryInit.TREE);
		ItemProperties.register(StoryInit.TOY, StoryInit.id("kind"), (stack, level, entity, seed) -> stack.getOrDefault(StoryInit.TOY_KIND, 0) / 16f);
		ModelLoadingPlugin.register(plugin -> plugin.modifyModelAfterBake().register((model, context) -> {
			var id = context.topLevelId();
			boolean ours = model != null && id != null && id.id().getNamespace().equals(StoryInit.ID)
					&& (id.id().getPath().equals("garland") || id.id().getPath().equals("yule_tree"));
			return ours ? new YuleLights(model) : model;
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
			if (quad.colorIndex() == LAMP) {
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
