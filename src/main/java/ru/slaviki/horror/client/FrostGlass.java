package ru.slaviki.horror.client;

import java.util.function.Supplier;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.BlendMode;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.night.Frost;
import ru.slaviki.horror.night.Glass;

/**
 * Пыль и иней поверх любого стекла и любой стеклянной панели. Иней растёт от краёв всего окна, а не каждого блока.
 * В тёплой комнате от него остаются кромка у рамы и перья в углах: сквозь такое окно видно двор.
 */
public final class FrostGlass extends ForwardingBakedModel {
	private static final ResourceLocation FROST = own("frost"), EDGE = own("frost_edge"), CORNER = own("frost_corner"), RIM = own("frost_rim"), DUST = own("glass_dust");
	/** Эти стёкла сейчас оттаивают: иней на них рисует Windows, по клеткам. Читают потоки сборки */
	public static final java.util.Set<BlockPos> MELTING = java.util.concurrent.ConcurrentHashMap.newKeySet();

	private static ResourceLocation own(String name) {
		return ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "block/" + name);
	}

	public static TextureAtlasSprite sprite(boolean edge) {
		return sprite(edge ? EDGE : FROST);
	}

	private static TextureAtlasSprite sprite(ResourceLocation name) {
		return Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS).getSprite(name);
	}

	private FrostGlass(BakedModel model) {
		wrapped = model;
	}

	static void init() {
		ModelLoadingPlugin.register(plugin -> plugin.modifyModelAfterBake().register((model, context) -> {
			ModelResourceLocation id = context.topLevelId();
			boolean glass = model != null && id != null && !id.getVariant().equals("inventory")
					&& Frost.glass(BuiltInRegistries.BLOCK.get(id.id()).defaultBlockState());
			return glass ? new FrostGlass(model) : model;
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
		if (renderer == null) {
			return;
		}
		boolean melting = MELTING.contains(pos), frost = !melting && Frost.on(world, pos, state), rim = !melting && !frost && Frost.rim(world, pos, state);
		RenderMaterial material = renderer.materialFinder().blendMode(BlendMode.TRANSLUCENT).find();
		QuadEmitter out = context.getEmitter();
		boolean pane = state.getBlock() instanceof IronBarsBlock;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			float[] span = span(state, side.getAxis() == Direction.Axis.Z);
			if (span == null) {
				continue;
			}
			if (!pane && Frost.glass(world.getBlockState(pos.relative(side)))) {
				continue;
			}
			// у панели стёкла в глубине блока, поэтому пыль чуть ближе к раме, а иней поверх неё
			layer(out, material, side, pane ? .4365f : -.001f, sprite(DUST), -1, span);
			if (rim) {
				boolean[] open = new boolean[4];
				for (int edge = 0; edge < 4; edge++) {
					open[edge] = reaches(span, edge) && open(world, pos, side, edge);
					if (open[edge]) {
						layer(out, material, side, pane ? .4355f - edge * .0004f : -.002f - edge * .0004f, sprite(RIM), edge, span);
					}
				}
				for (int k = 0; k < 4; k++) {
					// нижние углы холоднее: туда перья доросли всегда, а вверху через одно окно
					boolean right = k % 2 == 1, top = k > 1;
					if (open[top ? 1 : 0] && open[right ? 3 : 2] && (!top || (pos.asLong() * 31 + k) % 3 != 0)) {
						layer(out, material, side, pane ? .4335f - k * .0004f : -.004f - k * .0004f, sprite(CORNER), 4 + k, span);
					}
				}
				continue;
			}
			if (!frost) {
				continue;
			}
			whole(out, material, side, pane ? .4355f : -.002f, pos, span);
			for (int edge = 0; edge < 4; edge++) {
				if (reaches(span, edge) && open(world, pos, side, edge)) {
					layer(out, material, side, pane ? .4345f - edge * .0004f : -.003f - edge * .0004f, sprite(EDGE), edge, span);
				}
			}
		}
	}

	/**
	 * Где у стекла есть сама плоскость: доли клетки к большей координате. alongX - стекло идёт с запада на восток. null - в эту сторону стекла нет.
	 * У панели без соседа остаётся половина, и всё, что рисуется поверх, не должно висеть в воздухе рядом с ней.
	 */
	public static float[] span(BlockState state, boolean alongX) {
		if (!(state.getBlock() instanceof IronBarsBlock)) {
			return new float[]{0, 1};
		}
		boolean low = state.getValue(alongX ? IronBarsBlock.WEST : IronBarsBlock.NORTH), high = state.getValue(alongX ? IronBarsBlock.EAST : IronBarsBlock.SOUTH);
		return low || high ? new float[]{low ? 0 : .4375f, high ? 1 : .5625f} : null;
	}

	/** Доходит ли стекло до этого края клетки: нет - узору от рамы расти неоткуда */
	public static boolean reaches(float[] span, int edge) {
		return edge < 2 || (edge == 2 ? span[0] == 0 : span[1] == 1);
	}

	/** Прямоугольник по форме стекла. Лево и право у противоположных сторон поменяны местами */
	private static void square(QuadEmitter out, Direction side, float[] span, float depth) {
		boolean back = side == Direction.NORTH || side == Direction.EAST;
		out.square(side, back ? 1 - span[1] : span[0], 0, back ? 1 - span[0] : span[1], 1, depth);
	}

	/** Край ли это всего окна: дальше в эту сторону стекла нет. 0 - низ, 1 - верх, 2 и 3 - по сторонам к меньшей и большей координате */
	public static boolean open(BlockAndTintGetter world, BlockPos pos, Direction side, int edge) {
		Direction along = side.getAxis() == Direction.Axis.Z ? Direction.EAST : Direction.SOUTH;
		Direction to = edge == 0 ? Direction.DOWN : edge == 1 ? Direction.UP : edge == 2 ? along.getOpposite() : along;
		return !Frost.glass(world.getBlockState(pos.relative(to)));
	}

	/** Перья по всему стеклу: узор занимает два блока, поэтому соседние стёкла продолжают друг друга */
	private static void whole(QuadEmitter out, RenderMaterial material, Direction side, float depth, BlockPos pos, float[] span) {
		TextureAtlasSprite sprite = sprite(FROST);
		boolean x = side.getAxis() == Direction.Axis.Z;
		square(out, side, span, depth);
		for (int i = 0; i < 4; i++) {
			out.uv(i, sprite.getU(Glass.half(x ? pos.getX() : pos.getZ(), x ? out.x(i) : out.z(i))), sprite.getV(1 - Glass.half(pos.getY(), out.y(i))));
		}
		out.color(-1, -1, -1, -1);
		out.material(material);
		out.emit();
	}

	/** edge: -1 - на всё стекло, 0..3 - от края, 4..7 - из угла */
	private static void layer(QuadEmitter out, RenderMaterial material, Direction side, float depth, TextureAtlasSprite sprite, int edge, float[] span) {
		square(out, side, span, depth);
		for (int i = 0; i < 4; i++) {
			float along = side.getAxis() == Direction.Axis.Z ? out.x(i) : out.z(i);
			float[] uv = edge > 3 ? Glass.corner(edge % 2 == 1, edge > 5, along, out.y(i)) : Glass.edge(Math.max(0, edge), along, out.y(i));
			out.uv(i, sprite.getU(uv[0]), sprite.getV(uv[1]));
		}
		out.color(-1, -1, -1, -1);
		out.material(material);
		out.emit();
	}
}
