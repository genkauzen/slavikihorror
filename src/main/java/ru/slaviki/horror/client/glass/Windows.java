package ru.slaviki.horror.client.glass;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import ru.slaviki.horror.client.DarkNight;
import ru.slaviki.horror.client.FrostGlass;
import ru.slaviki.horror.client.atmos.Atmosphere;
import ru.slaviki.horror.home.ShutterBlock;
import ru.slaviki.horror.night.Frost;
import ru.slaviki.horror.night.Glass;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.night.Panes;

/**
 * Окна ночью. Из светлой комнаты стекло чёрное; погасил свет или прижался - видно двор. С улицы окно янтарное, свет лежит на снегу.
 * Чернота стоит не на стекле, а в двух шагах за ним, поэтому лицо вплотную к окну освещено комнатой и его видно.
 */
public final class Windows {
	private static final int NEAR = 1, FAR = 3, UP = 2;
	private static final double SEEN = 48;

	/** Одно стекло: out - на улицу, open - край ли окна снизу, сверху и по сторонам */
	private record Pane(BlockPos pos, Direction out, boolean[] open, float inside, float outside, float[] ground, float face, boolean frost, float from, float to) {
		double plane() {
			return out.getAxis() == Direction.Axis.Z ? pos.getZ() + .5 : pos.getX() + .5;
		}
	}

	/** Соседние стёкла одной стены */
	private record Window(List<Pane> panes, AABB box, Direction out) {
		Vec3 center() {
			return box.getCenter();
		}
	}

	private static final class Spot {
		final Panes.Melt melt;
		final long since;
		final Set<BlockPos> panes = new HashSet<>();

		Spot(Panes.Melt melt, long since) {
			this.melt = melt;
			this.since = since;
		}
	}

	private static final Map<Long, List<Pane>> FOUND = new HashMap<>();
	private static List<Window> windows = List.of();
	/** Свет комнаты за этим стеклом: гаснет и загорается не сразу. Прошлый тик и нынешний */
	private static final Map<BlockPos, float[]> LIGHT = new HashMap<>();
	private static final List<Spot> SPOTS = new ArrayList<>();
	private static int near, far;
	private Windows() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(Windows::tick);
		WorldRenderEvents.AFTER_ENTITIES.register(Windows::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> clear());
		ClientPlayNetworking.registerGlobalReceiver(Panes.Melt.TYPE, (melt, context) -> melt(context.client(), melt));
		WorldRenderEvents.AFTER_TRANSLUCENT.register(Windows::shine);
	}

	private static void clear() {
		FOUND.clear();
		LIGHT.clear();
		SPOTS.clear();
		FrostGlass.MELTING.clear();
		windows = List.of();
	}

	// ---------- где окна ----------

	private static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.isPaused()) {
			return;
		}
		if (!DarkNight.applies(level)) {
			windows = List.of();
			return;
		}
		SectionPos at = SectionPos.of(BlockPos.containing(mc.gameRenderer.getMainCamera().getPosition()));
		boolean changed = false;
		for (int i = 0; i < 3; i++) {
			changed |= scan(level, at, near = (near + 1) % 27, NEAR, NEAR);
		}
		int side = FAR * 2 + 1, all = side * side * (UP * 2 + 1);
		for (int i = 0; i < 3; i++) {
			changed |= scan(level, at, far = (far + 1) % all, FAR, UP);
		}
		if (level.getGameTime() % 40 == 0) {
			changed |= FOUND.keySet().removeIf(key -> Math.abs(SectionPos.x(key) - at.x()) > FAR + 1 || Math.abs(SectionPos.z(key) - at.z()) > FAR + 1 || Math.abs(SectionPos.y(key) - at.y()) > UP + 1);
		}
		if (changed) {
			windows = join();
		}
		Set<BlockPos> alive = new HashSet<>();
		for (Window window : windows) {
			for (Pane pane : window.panes) {
				alive.add(pane.pos);
				float[] light = LIGHT.computeIfAbsent(pane.pos, p -> new float[]{pane.inside, pane.inside});
				light[0] = light[1];
				light[1] += Mth.clamp(pane.inside - light[1], -.9f, .9f);
			}
		}
		LIGHT.keySet().retainAll(alive);
		thaw(mc, level);
	}

	private static boolean scan(ClientLevel level, SectionPos at, int index, int flat, int tall) {
		int side = flat * 2 + 1;
		int x = at.x() + index % side - flat, z = at.z() + index / side % side - flat, y = at.y() + index / (side * side) - tall;
		long key = SectionPos.asLong(x, y, z);
		if (y < level.getMinSection() || y >= level.getMaxSection() || !level.hasChunk(x, z)) {
			return FOUND.remove(key) != null;
		}
		LevelChunkSection section = level.getChunk(x, z).getSection(level.getSectionIndexFromSectionY(y));
		if (section.hasOnlyAir() || !section.maybeHas(Frost::glass)) {
			return FOUND.remove(key) != null;
		}
		List<Pane> panes = new ArrayList<>();
		for (int i = 0; i < 4096; i++) {
			int dx = i & 15, dz = i >> 4 & 15, dy = i >> 8;
			BlockState state = section.getBlockState(dx, dy, dz);
			if (Frost.glass(state)) {
				Pane pane = pane(level, new BlockPos((x << 4) + dx, (y << 4) + dy, (z << 4) + dz), state);
				if (pane != null) {
					panes.add(pane);
				}
			}
		}
		if (panes.isEmpty()) {
			return FOUND.remove(key) != null;
		}
		FOUND.put(key, panes);
		return true;
	}

	/** null - стекло не между комнатой и улицей или закрыто ставнями */
	private static Pane pane(ClientLevel level, BlockPos pos, BlockState state) {
		boolean bars = state.getBlock() instanceof IronBarsBlock;
		for (Direction side : new Direction[]{Direction.NORTH, Direction.WEST}) {
			float[] span = FrostGlass.span(state, side == Direction.NORTH);
			if (span == null) {
				continue;
			}
			BlockPos a = pos.relative(side), b = pos.relative(side.getOpposite());
			BlockState one = level.getBlockState(a), two = level.getBlockState(b);
			if (one.isSolidRender(level, a) || two.isSolidRender(level, b) || Frost.glass(one) || Frost.glass(two)) {
				continue;
			}
			int skyA = level.getBrightness(LightLayer.SKY, a), skyB = level.getBrightness(LightLayer.SKY, b);
			if (skyA == skyB || Math.max(skyA, skyB) < 8) {
				continue;
			}
			Direction out = skyA > skyB ? side : side.getOpposite();
			BlockState beyond = level.getBlockState(pos.relative(out));
			if (beyond.getBlock() instanceof ShutterBlock && !beyond.getValue(ShutterBlock.OPEN)) {
				continue;
			}
			int inside = Math.max(lamp(level, pos.relative(out, -1)), lamp(level, pos.relative(out, -2)));
			// свет комнаты проходит сквозь стекло и слабеет. Не слабеет - значит, у двора есть своя лампа
			int close = lamp(level, pos.relative(out)), away = lamp(level, pos.relative(out, 3));
			boolean[] open = new boolean[4];
			for (int i = 0; i < 4; i++) {
				open[i] = FrostGlass.open(level, pos, out, i);
			}
			return new Pane(pos, out, open, inside, away >= close && away > 2 ? away : 0, open[0] ? ground(level, pos, out) : null, bars ? .072f : .506f, Frost.on(level, pos, state), span[0], span[1]);
		}
		return null;
	}

	private static int lamp(ClientLevel level, BlockPos pos) {
		return level.getBrightness(LightLayer.BLOCK, pos);
	}

	/** Высоты земли на пяти блоках перед окном, NaN - свету лечь не на что */
	private static float[] ground(ClientLevel level, BlockPos pos, Direction out) {
		float[] heights = new float[5];
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int i = 0; i < heights.length; i++) {
			heights[i] = Float.NaN;
			at.setWithOffset(pos, out.getStepX() * (i + 1), 1, out.getStepZ() * (i + 1));
			for (int down = 0; down < 6; down++, at.move(Direction.DOWN)) {
				BlockState state = level.getBlockState(at);
				// тонкий снег ничего не держит, но свет ложится именно на него
				boolean snow = state.getBlock() instanceof net.minecraft.world.level.block.SnowLayerBlock;
				if (snow || !state.getCollisionShape(level, at).isEmpty()) {
					double top = at.getY() + state.getShape(level, at).max(Direction.Axis.Y);
					heights[i] = down == 0 && !snow || !snow && !flat(level, at) ? Float.NaN : (float) top;
					break;
				}
			}
			if (Float.isNaN(heights[i]) && i > 0) {
				break;       // дальше стена или обрыв
			}
		}
		return heights;
	}

	private static boolean flat(ClientLevel level, BlockPos pos) {
		return net.minecraft.world.level.block.Block.isFaceFull(level.getBlockState(pos).getCollisionShape(level, pos), Direction.UP);
	}

	private static List<Window> join() {
		Map<BlockPos, Pane> left = new HashMap<>();
		FOUND.values().forEach(list -> list.forEach(pane -> left.put(pane.pos, pane)));
		List<Window> joined = new ArrayList<>();
		while (!left.isEmpty()) {
			Pane first = left.values().iterator().next();
			ArrayDeque<Pane> queue = new ArrayDeque<>(List.of(first));
			left.remove(first.pos);
			List<Pane> panes = new ArrayList<>();
			AABB box = null;
			while (!queue.isEmpty()) {
				Pane pane = queue.poll();
				panes.add(pane);
				AABB one = new AABB(pane.pos);
				box = box == null ? one : box.minmax(one);
				for (Direction to : Direction.values()) {
					Pane next = to.getAxis() == first.out.getAxis() ? null : left.get(pane.pos.relative(to));
					if (next != null && next.out == first.out) {
						left.remove(next.pos);
						queue.add(next);
					}
				}
			}
			joined.add(new Window(even(panes), box, first.out));
		}
		return List.copyOf(joined);
	}

	/** Свет один на всё окно: иначе рядом с фонарём одна панель чёрная, соседняя прозрачная, и отражение рвётся по клеткам */
	private static List<Pane> even(List<Pane> panes) {
		float inside = 0, outside = 0;
		for (Pane pane : panes) {
			inside += pane.inside / panes.size();
			outside += pane.outside / panes.size();
		}
		List<Pane> same = new ArrayList<>(panes.size());
		for (Pane pane : panes) {
			same.add(new Pane(pane.pos, pane.out, pane.open, inside, outside, pane.ground, pane.face, pane.frost, pane.from, pane.to));
		}
		return List.copyOf(same);
	}

	// ---------- картинка ----------

	private static void render(WorldRenderContext context) {
		if (windows.isEmpty() && SPOTS.isEmpty() || !Atmosphere.customSky() || context.world() == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = context.world();
		float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
		Vec3 eye = context.camera().getPosition();
		float day = Night.daylight(level.getDayTime());
		Matrix4f at = context.matrixStack().last().pose();
		if (context.consumers() instanceof MultiBufferSource.BufferSource drawn) {
			drawn.endBatch();       // люди и звери уже на экране, дальше рисуем сами
		}
		RenderSystem.enableBlend();
		RenderSystem.enableDepthTest();
		RenderSystem.disableCull();
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		Tesselator tesselator = Tesselator.getInstance();
		for (int solid = 0; solid < 2; solid++) {
			// плотная чернота закрывает двор и для тумана, слабая - нет
			RenderSystem.defaultBlendFunc();
			RenderSystem.depthMask(solid == 1);
			BufferBuilder out = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
			for (Window window : windows) {
				double inner = plane(window, eye);
				if (inner <= .02 || inner > 16 || window.center().distanceToSqr(eye) > 20 * 20 || !visible(context, window.box.expandTowards(Vec3.atLowerCornerOf(window.out.getNormal()).scale(2)))) {
					continue;
				}
				for (Pane pane : window.panes) {
					float a = Glass.black(light(pane, partial), pane.outside, day, away(window, pane, eye, inner));
					if (a > .015f && a > .5f == (solid == 1)) {
						hood(out, at, pane, eye, inner, a);
					}
				}
			}
			draw(out);
		}
		RenderSystem.depthMask(false);
		RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
		BufferBuilder glow = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		for (Window window : windows) {
			double away = Math.sqrt(window.center().distanceToSqr(eye));
			if (away > SEEN || !visible(context, window.box.inflate(6))) {
				continue;
			}
			for (Pane pane : window.panes) {
				if (pane.ground != null) {
					spill(glow, at, pane, eye, light(pane, partial), day, (float) Math.min(1, 1.6 - away / 32));
				}
			}
		}
		draw(glow);
		RenderSystem.defaultBlendFunc();
		frost(level, at, eye, partial);
		RenderSystem.enableCull();
		RenderSystem.depthMask(true);
		RenderSystem.disableBlend();
		RenderSystem.setShaderColor(1, 1, 1, 1);
	}

	/** Янтарное окно для того, кто на улице. После самого стекла и инея, иначе иней его закрасит */
	private static void shine(WorldRenderContext context) {
		if (windows.isEmpty() || !Atmosphere.customSky() || context.world() == null) {
			return;
		}
		float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false), day = Night.daylight(context.world().getDayTime());
		Vec3 eye = context.camera().getPosition();
		Matrix4f at = context.matrixStack().last().pose();
		RenderSystem.enableBlend();
		RenderSystem.enableDepthTest();
		RenderSystem.disableCull();
		RenderSystem.depthMask(false);
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
		BufferBuilder glow = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		for (Window window : windows) {
			double away = Math.sqrt(window.center().distanceToSqr(eye));
			if (away > SEEN || plane(window, eye) > -.02 || !visible(context, window.box)) {
				continue;
			}
			for (Pane pane : window.panes) {
				float a = Glass.amber(light(pane, partial), day, away, pane.frost);
				if (a > .01f) {
					sheet(glow, at, pane, eye, pane.face, .95f, .58f, .22f, a);
				}
			}
		}
		draw(glow);
		RenderSystem.defaultBlendFunc();
		RenderSystem.enableCull();
		RenderSystem.depthMask(true);
		RenderSystem.disableBlend();
	}

	private static void draw(BufferBuilder out) {
		MeshData mesh = out.build();
		if (mesh != null) {
			BufferUploader.drawWithShader(mesh);
		}
	}

	private static boolean visible(WorldRenderContext context, AABB box) {
		return context.frustum() == null || context.frustum().isVisible(box);
	}

	private static float light(Pane pane, float partial) {
		float[] light = LIGHT.get(pane.pos);
		return light == null ? pane.inside : Mth.lerp(partial, light[0], light[1]);
	}

	/** Расстояние от глаз до плоскости стекла: плюс - из комнаты */
	private static double plane(Window window, Vec3 eye) {
		Pane pane = window.panes.getFirst();
		Direction out = window.out;
		return out.getAxis() == Direction.Axis.Z ? (pane.plane() - eye.z) * out.getStepZ() : (pane.plane() - eye.x) * out.getStepX();
	}

	private static double away(Window window, Pane pane, Vec3 eye, double inner) {
		double side = window.out.getAxis() == Direction.Axis.Z ? pane.pos.getX() + .5 - eye.x : pane.pos.getZ() + .5 - eye.z;
		return Math.hypot(inner, Math.max(0, Math.abs(side) - 1.2));
	}

	/**
	 * Чернота в двух шагах за стеклом: клетка окна, продолженная от глаза вдаль, поэтому она закрывает двор ровно сквозь это стекло.
	 * Боковых стенок у неё нет: они резали отражение каждого, кто стоит не прямо перед окном, и целым в стекле был только ты сам.
	 */
	private static void hood(BufferBuilder out, Matrix4f at, Pane pane, Vec3 eye, double inner, float a) {
		int alpha = (int) (a * 255);
		boolean z = pane.out.getAxis() == Direction.Axis.Z;
		double far = (inner + Glass.HOOD) / inner;
		for (int i = 0; i < 4; i++) {
			double along = i == 0 || i == 3 ? pane.from : pane.to, up = i < 2 ? 0 : 1;
			double x = z ? pane.pos.getX() + along : pane.plane(), w = z ? pane.plane() : pane.pos.getZ() + along;
			out.addVertex(at, (float) ((x - eye.x) * far), (float) ((pane.pos.getY() + up - eye.y) * far), (float) ((w - eye.z) * far)).setColor(4, 5, 8, alpha);
		}
	}

	private static void sheet(BufferBuilder out, Matrix4f at, Pane pane, Vec3 eye, float deep, float r, float g, float b, float a) {
		for (int i = 0; i < 4; i++) {
			corner(out, at, pane, eye, i == 0 || i == 3 ? pane.from : pane.to, i < 2 ? 0 : 1, deep).setColor(r, g, b, a);
		}
	}

	/** along - вдоль окна к большей координате, deep - наружу от середины стекла */
	private static com.mojang.blaze3d.vertex.VertexConsumer corner(BufferBuilder out, Matrix4f at, Pane pane, Vec3 eye, float along, float up, float deep) {
		boolean z = pane.out.getAxis() == Direction.Axis.Z;
		double x = z ? pane.pos.getX() + along : pane.plane() + pane.out.getStepX() * deep;
		double w = z ? pane.plane() + pane.out.getStepZ() * deep : pane.pos.getZ() + along;
		return out.addVertex(at, (float) (x - eye.x), (float) (pane.pos.getY() + up - eye.y), (float) (w - eye.z));
	}

	/** Полоса света на снегу перед окном */
	private static void spill(BufferBuilder out, Matrix4f at, Pane pane, Vec3 eye, float room, float day, float far) {
		boolean z = pane.out.getAxis() == Direction.Axis.Z;
		for (int i = 0; i < pane.ground.length; i++) {
			float y = pane.ground[i];
			if (Float.isNaN(y) || far <= 0) {
				continue;
			}
			// чем выше окно над землёй, тем свет слабее
			float drop = Mth.clamp(1.15f - (pane.pos.getY() - y) * .16f, 0, 1) * .30f * far;
			for (int j = 0; j < 4; j++) {
				float along = j == 0 || j == 3 ? 0 : 1, deep = i + .5f + (j < 2 ? 0 : 1);
				// у крайних стёкол свет к краю мягче
				float soft = along == 0 && pane.open[2] || along == 1 && pane.open[3] ? .35f : 1;
				float a = Glass.spill(room, day, deep) * drop * soft;
				double x = z ? pane.pos.getX() + along : pane.plane() + pane.out.getStepX() * deep;
				double w = z ? pane.plane() + pane.out.getStepZ() * deep : pane.pos.getZ() + along;
				float lift = .012f + (float) Math.sqrt(eye.distanceToSqr(x, y, w)) * .0008f;
				out.addVertex(at, (float) (x - eye.x), (float) (y + lift - eye.y), (float) (w - eye.z)).setColor(1, .62f, .26f, a);
			}
		}
	}

	// ---------- тёплые пятна на инее ----------

	private static void melt(Minecraft mc, Panes.Melt melt) {
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		Spot spot = new Spot(melt, level.getGameTime());
		BlockPos middle = BlockPos.containing(melt.x(), melt.y(), melt.z());
		for (int up = -1; up <= 1; up++) {
			for (int side = -1; side <= 1; side++) {
				BlockPos pos = middle.offset(melt.alongX() ? side : 0, up, melt.alongX() ? 0 : side);
				if (Frost.on(level, pos, level.getBlockState(pos))) {
					spot.panes.add(pos);
				}
			}
		}
		SPOTS.add(spot);
		spot.panes.forEach(pos -> dirty(mc, pos, true));
	}

	private static void dirty(Minecraft mc, BlockPos pos, boolean melts) {
		if (melts ? FrostGlass.MELTING.add(pos) : FrostGlass.MELTING.remove(pos)) {
			mc.levelRenderer.setBlocksDirty(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ());
		}
	}

	private static void thaw(Minecraft mc, ClientLevel level) {
		long now = level.getGameTime();
		for (Iterator<Spot> i = SPOTS.iterator(); i.hasNext(); ) {
			Spot spot = i.next();
			if (now - spot.since > spot.melt.grow() + spot.melt.stay() + 200) {
				i.remove();
				spot.panes.stream().filter(pos -> SPOTS.stream().noneMatch(other -> other.panes.contains(pos))).forEach(pos -> dirty(mc, pos, false));
			}
		}
	}

	/** Иней по клеткам на тех стёклах, где сейчас есть пятно */
	private static void frost(ClientLevel level, Matrix4f at, Vec3 eye, float partial) {
		if (SPOTS.isEmpty()) {
			return;
		}
		double now = level.getGameTime() + partial;
		// тем же светом, что и сам блок: иначе при подмене иней мигнёт. Шейдер частиц, потому что position_color_tex_lightmap карту света не читает
		RenderSystem.setShader(GameRenderer::getParticleShader);
		Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
		RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
		BufferBuilder out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
		Set<BlockPos> done = new HashSet<>();
		int n = Glass.CELLS;
		float[] left = new float[n * n];
		for (Spot first : SPOTS) {
			for (BlockPos pos : first.panes) {
				BlockState state = level.getBlockState(pos);
				if (!done.add(pos) || !Frost.on(level, pos, state)) {
					continue;
				}
				boolean x = first.melt.alongX();
				float[] span = FrostGlass.span(state, x);
				if (span == null) {
					continue;
				}
				for (int i = 0; i < left.length; i++) {
					double in = (i % n + .5) / n, along = in + (x ? pos.getX() : pos.getZ()), up = (i / n + .5) / n + pos.getY();
					if (in < span[0] || in > span[1]) {
						left[i] = 0;
						continue;
					}
					left[i] = 1;
					for (Spot spot : SPOTS) {
						if (spot.panes.contains(pos)) {
							double r = Glass.thaw(now - spot.since, spot.melt.grow(), spot.melt.stay()), dx = along - (x ? spot.melt.x() : spot.melt.z()), dy = up - spot.melt.y();
							left[i] = Math.min(left[i], spot.melt.palm() ? Glass.palm(dx, dy, r) : Glass.round(dx, dy, r));
						}
					}
				}
				float light = x ? .8f : .6f;
				// запечённый иней у цельного стекла лежит на грани и освещён комнатой, у панели - в глубине блока. Этот встаёт туда же
				boolean pane = state.getBlock() instanceof net.minecraft.world.level.block.IronBarsBlock;
				boolean far = x ? eye.z > pos.getZ() + .5 : eye.x > pos.getX() + .5;
				Direction side = x ? far ? Direction.SOUTH : Direction.NORTH : far ? Direction.EAST : Direction.WEST;
				int packed = net.minecraft.client.renderer.LevelRenderer.getLightColor(level, pane ? pos : pos.relative(side));
				double deep = .5 + (far ? 1 : -1) * (pane ? .0665 : .505);
				for (int edge = -1; edge < 4; edge++) {
					if (edge >= 0 && !(FrostGlass.reaches(span, edge) && FrostGlass.open(level, pos, side, edge))) {
						continue;
					}
					TextureAtlasSprite sprite = FrostGlass.sprite(edge >= 0);
					for (int row = 0; row < n; row++) {
						for (int cell = 0; cell < n; ) {
							float a = left[row * n + cell];
							int end = cell + 1;
							while (end < n && Math.abs(left[row * n + end] - a) < .004f) {
								end++;
							}
							if (a > .01f) {
								for (int j = 0; j < 4; j++) {
									float s = (j == 0 || j == 3 ? cell : end) / (float) n, t = (row + (j < 2 ? 0 : 1)) / (float) n;
									float[] uv = edge < 0 ? new float[]{Glass.half(x ? pos.getX() : pos.getZ(), s), 1 - Glass.half(pos.getY(), t)} : Glass.edge(edge, s, t);
									double wx = x ? pos.getX() + s : pos.getX() + deep, wz = x ? pos.getZ() + deep : pos.getZ() + s;
									out.addVertex(at, (float) (wx - eye.x), (float) (pos.getY() + t - eye.y), (float) (wz - eye.z))
											.setColor(light, light, light, a).setUv(sprite.getU(uv[0]), sprite.getV(uv[1])).setLight(packed);
								}
							}
							cell = end;
						}
					}
				}
			}
		}
		RenderSystem.depthMask(true);       // мгла считает по глубине: без неё иней светлее настоящего
		draw(out);
		RenderSystem.depthMask(false);
		Minecraft.getInstance().gameRenderer.lightTexture().turnOffLightLayer();
	}
}
