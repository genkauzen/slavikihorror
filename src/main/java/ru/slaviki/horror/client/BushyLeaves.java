package ru.slaviki.horror.client;

import java.util.List;
import java.util.function.Supplier;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Пышная листва: к кубу добавлены торчащие наклонные ветки из его же текстуры, поэтому работает с любыми деревьями.
 * Ветки есть только у наружных листьев, внутри кроны их не видно и рисовать их незачем.
 */
final class BushyLeaves extends ForwardingBakedModel {
	private static final float HALF = .68f;
	/** Четыре плоскости: по две оси на каждую */
	private static final float[][][] PLANES = {
			{{.707f, 0, .707f}, {0, 1, 0}},
			{{.707f, 0, -.707f}, {0, 1, 0}},
			{{1, 0, 0}, {0, .5f, .866f}},
			{{0, 0, 1}, {.866f, .5f, 0}},
	};

	private BushyLeaves(BakedModel model) {
		wrapped = model;
	}

	static void init() {
		ModelLoadingPlugin.register(plugin -> plugin.modifyModelAfterBake().register((model, context) -> {
			ModelResourceLocation id = context.topLevelId();
			boolean leaves = model != null && id != null && !id.getVariant().equals("inventory")
					&& BuiltInRegistries.BLOCK.get(id.id()) instanceof LeavesBlock;
			return leaves ? new BushyLeaves(model) : model;
		}));
	}

	@Override
	public boolean isVanillaAdapter() {
		return false;
	}

	@Override
	public void emitBlockQuads(BlockAndTintGetter world, BlockState state, BlockPos pos, Supplier<RandomSource> random, RenderContext context) {
		super.emitBlockQuads(world, state, pos, random, context);
		var renderer = RendererAccess.INSTANCE.getRenderer();
		if (renderer == null || !Minecraft.useFancyGraphics() || !outer(world, pos)) {
			return;
		}
		RenderMaterial material = renderer.materialFinder().ambientOcclusion(TriState.FALSE).disableDiffuse(true).find();
		TextureAtlasSprite sprite = getParticleIcon();
		List<BakedQuad> top = getQuads(state, Direction.UP, random.get());
		int tint = top.isEmpty() ? 0 : top.getFirst().getTintIndex();
		// у каждого листа свой сдвиг, иначе крона выглядит сеткой
		long seed = state.getSeed(pos);
		float dx = ((seed & 15) / 15f - .5f) * .22f;
		float dy = ((seed >> 4 & 15) / 15f - .5f) * .22f;
		float dz = ((seed >> 8 & 15) / 15f - .5f) * .22f;
		QuadEmitter out = context.getEmitter();
		for (float[][] plane : PLANES) {
			quad(out, plane[0], plane[1], dx, dy, dz, sprite, material, tint, false);
			quad(out, plane[0], plane[1], dx, dy, dz, sprite, material, tint, true);
		}
	}

	private static boolean outer(BlockAndTintGetter world, BlockPos pos) {
		var near = new BlockPos.MutableBlockPos();
		for (Direction side : Direction.values()) {
			near.setWithOffset(pos, side);
			BlockState other = world.getBlockState(near);
			if (!(other.getBlock() instanceof LeavesBlock) && !other.isSolidRender(world, near)) {
				return true;
			}
		}
		return false;
	}

	private static void quad(QuadEmitter out, float[] a, float[] b, float dx, float dy, float dz, TextureAtlasSprite sprite, RenderMaterial material, int tint, boolean back) {
		for (int i = 0; i < 4; i++) {
			int corner = back ? 3 - i : i;
			float u = corner == 0 || corner == 1 ? -HALF : HALF;
			float v = corner == 1 || corner == 2 ? -HALF : HALF;
			out.pos(i, .5f + dx + a[0] * u + b[0] * v, .5f + dy + a[1] * u + b[1] * v, .5f + dz + a[2] * u + b[2] * v);
			out.uv(i, u < 0 ? 0 : 1, v < 0 ? 1 : 0);
			// низ веток темнее: объём без тени
			int shade = v < 0 ? 0xA8 : 0xE6;
			out.color(i, 0xFF000000 | shade << 16 | shade << 8 | shade);
		}
		out.spriteBake(sprite, MutableQuadView.BAKE_NORMALIZED);
		out.material(material).colorIndex(tint).cullFace(null).nominalFace(Direction.UP);
		out.emit();
	}
}
