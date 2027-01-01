package ru.slaviki.horror.gear.client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;
import ru.slaviki.horror.api.Threats;
import ru.slaviki.horror.client.atmos.Atmosphere;
import ru.slaviki.horror.client.intruder.GrabView;
import ru.slaviki.horror.gear.GearNet;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.gear.Watch;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.night.Storm;

/**
 * Живой рендер настенного монитора в отдельный TextureTarget (512x288) ДО основного renderLevel.
 * Безопасно для Sodium, ImmediatelyFast, EntityCulling, macOS Retina и Iris: не меняет Window.width/height
 * и не вызывает renderLevel внутри BlockEntityRenderer.
 */
public final class MonitorCapture {
	private static final Logger LOG = LogUtils.getLogger();

	public static final int WIDTH = 512;
	public static final int HEIGHT = 288;
	private static final long MIN_INTERVAL_MS = 85L;
	private static final long IRIS_INTERVAL_MS = 180L;
	private static final int VISIBLE_FRAMES = 5;
	private static final double HEAR_DIST_SQR = Watch.MONITOR_HEAR * Watch.MONITOR_HEAR;

	private static final ResourceLocation FEED_TEX_ID = Things.id("dynamic/monitor_feed");
	private static final ResourceLocation STATIC_TEX_ID = Things.id("dynamic/monitor_static");
	private static final ResourceLocation WHITE_TEX_ID = Things.id("dynamic/monitor_white");

	private static final Map<BlockPos, GearNet.MonitorFeed> FEEDS = new ConcurrentHashMap<>();
	private static final Map<BlockPos, Long> VISIBLE = new ConcurrentHashMap<>();

	private static TextureTarget target;
	private static FeedTexture feedTexture;
	private static DynamicTexture staticTexture;
	private static DynamicTexture whiteTexture;
	private static long lastStaticMs;
	private static boolean registered;
	private static boolean whiteRegistered;
	private static boolean staticRegistered;

	private static boolean capturing;
	private static boolean nightActive;
	private static GearNet.MonitorFeed currentFeed;
	private static BlockPos activePos;
	private static long frameSeq;
	private static long lastCaptureMs;
	private static boolean failedOnce;

	private static ChunkPos openedCenter;
	private static Entity marker;
	private static ClientLevel markerLevel;

	private MonitorCapture() {
	}

	/** Обёртка вокруг colorTextureId из TextureTarget, чтобы Minecraft не удалил текстуру сам */
	private static final class FeedTexture extends AbstractTexture {
		@Override
		public int getId() {
			return target != null ? target.getColorTextureId() : -1;
		}

		@Override
		public void load(ResourceManager manager) {
		}

		@Override
		public void releaseId() {
		}
	}

	public static boolean active() {
		return capturing;
	}

	static boolean night() {
		return capturing && nightActive;
	}

	public static int textureId() {
		return target != null ? target.getColorTextureId() : -1;
	}

	static ResourceLocation feedTextureId() {
		return FEED_TEX_ID;
	}

	static ResourceLocation overlayTextureId(Minecraft mc) {
		if (!whiteRegistered) {
			whiteTexture = new DynamicTexture(1, 1, false);
			whiteTexture.getPixels().setPixelRGBA(0, 0, 0xFFFFFFFF);
			whiteTexture.upload();
			mc.getTextureManager().register(WHITE_TEX_ID, whiteTexture);
			whiteRegistered = true;
		}
		return WHITE_TEX_ID;
	}

	static ResourceLocation staticTextureId(Minecraft mc) {
		if (!staticRegistered) {
			staticTexture = new DynamicTexture(32, 18, false);
			fillStatic(0L);
			mc.getTextureManager().register(STATIC_TEX_ID, staticTexture);
			staticRegistered = true;
		}
		long now = Util.getMillis();
		if (now - lastStaticMs >= 95L) {
			lastStaticMs = now;
			fillStatic(now);
		}
		return STATIC_TEX_ID;
	}

	private static void fillStatic(long seed) {
		NativeImage img = staticTexture.getPixels();
		RandomSource rng = RandomSource.create(seed ^ 0x51A71C3L);
		for (int y = 0; y < 18; y++) {
			int band = (y == Math.floorMod((int) (seed / 90L), 18)) ? 26 : 0;
			for (int x = 0; x < 32; x++) {
				int v = 24 + rng.nextInt(72) + band;
				int r = Math.min(255, v);
				int g = Math.min(255, v + 6);
				int b = Math.min(255, v + 2);
				img.setPixelRGBA(x, y, 0xFF000000 | (b << 16) | (g << 8) | r);
			}
		}
		staticTexture.upload();
	}

	static void markVisible(BlockPos pos) {
		VISIBLE.put(pos, frameSeq);
	}

	static boolean hasLiveFrame(BlockPos pos) {
		if (target == null || !registered || !pos.equals(activePos)) {
			return false;
		}
		GearNet.MonitorFeed feed = FEEDS.get(pos);
		return feed != null && feed.active() && feed.camPos() != null;
	}

	static boolean isNightFeed(BlockPos pos) {
		GearNet.MonitorFeed feed = FEEDS.get(pos);
		return feed != null && feed.night();
	}

	static void receive(GearNet.MonitorFeed feed) {
		if (!feed.active() || feed.camPos() == null) {
			FEEDS.remove(feed.monitorPos());
			if (feed.monitorPos().equals(activePos)) {
				activePos = null;
			}
		} else {
			FEEDS.put(feed.monitorPos(), feed);
		}
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> updateChunks(mc));
	}

	static void speaker(GearNet.MonitorSpeaker p) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			return;
		}
		Vec3 center = p.monitorPos().getCenter();
		if (center.distanceToSqr(mc.player.getEyePosition()) > HEAR_DIST_SQR) {
			return;
		}
		mc.getSoundManager().play(new SimpleSoundInstance(
				p.sound().value(),
				SoundSource.BLOCKS,
				p.volume(),
				p.pitch(),
				RandomSource.create(p.seed()),
				center.x, center.y, center.z
		));
	}

	static void yieldCameraChunks() {
		openedCenter = null;
	}

	static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			return;
		}
		updateChunks(mc);
	}

	private static void updateChunks(Minecraft mc) {
		if (CameraView.active()) {
			openedCenter = null;
			return;
		}
		if (mc.level == null || mc.player == null) {
			openedCenter = null;
			return;
		}
		GearNet.MonitorFeed best = pickNearestFeed(mc, false);
		if (best == null || best.camPos() == null || best.camPos().dimension() != mc.level.dimension()) {
			if (openedCenter != null) {
				((CameraChunks) mc.level.getChunkSource()).slaviki$closeCamera();
				openedCenter = null;
			}
			return;
		}
		ChunkPos center = new ChunkPos(best.camPos().pos());
		int reach = Math.max(0, mc.options.getEffectiveRenderDistance() - Watch.RADIUS);
		if (center.getChessboardDistance(mc.player.chunkPosition()) > reach) {
			if (!center.equals(openedCenter)) {
				((CameraChunks) mc.level.getChunkSource()).slaviki$openCamera(center, Watch.RADIUS);
				openedCenter = center;
			}
		} else if (openedCenter != null) {
			((CameraChunks) mc.level.getChunkSource()).slaviki$closeCamera();
			openedCenter = null;
		}
	}

	private static BlockPos pickNearestVisible(Minecraft mc) {
		if (VISIBLE.isEmpty() || FEEDS.isEmpty()) {
			return null;
		}
		BlockPos bestPos = null;
		double bestDist = Double.MAX_VALUE;
		Vec3 playerPos = mc.player.position();
		for (var entry : VISIBLE.entrySet()) {
			if (frameSeq - entry.getValue() > VISIBLE_FRAMES) {
				VISIBLE.remove(entry.getKey());
				continue;
			}
			BlockPos pos = entry.getKey();
			GearNet.MonitorFeed feed = FEEDS.get(pos);
			if (feed == null || !feed.active() || feed.camPos() == null || feed.camPos().dimension() != mc.level.dimension()) {
				continue;
			}
			BlockPos camBlock = feed.camPos().pos();
			if (!mc.level.getChunkSource().hasChunk(camBlock.getX() >> 4, camBlock.getZ() >> 4)) {
				continue;
			}
			double d = pos.getCenter().distanceToSqr(playerPos);
			if (d <= Watch.MONITOR_REACH * Watch.MONITOR_REACH && d < bestDist) {
				bestDist = d;
				bestPos = pos;
			}
		}
		return bestPos;
	}

	private static GearNet.MonitorFeed pickNearestFeed(Minecraft mc, boolean requireLoaded) {
		GearNet.MonitorFeed best = null;
		double bestDist = Double.MAX_VALUE;
		Vec3 playerPos = mc.player.position();
		for (var entry : FEEDS.entrySet()) {
			GearNet.MonitorFeed feed = entry.getValue();
			if (!feed.active() || feed.camPos() == null || feed.camPos().dimension() != mc.level.dimension()) {
				continue;
			}
			if (requireLoaded && !mc.level.getChunkSource().hasChunk(feed.camPos().pos().getX() >> 4, feed.camPos().pos().getZ() >> 4)) {
				continue;
			}
			double d = entry.getKey().getCenter().distanceToSqr(playerPos);
			if (d <= Watch.MONITOR_REACH * Watch.MONITOR_REACH && d < bestDist) {
				bestDist = d;
				best = feed;
			}
		}
		return best;
	}

	/** Точка и углы объектива, пока идёт рендер монитора */
	public static CameraView.Shot shot() {
		if (!capturing || currentFeed == null || currentFeed.camPos() == null) {
			return null;
		}
		Vec3 lens = TripodEntity.lens(currentFeed.camPos().pos(), currentFeed.yaw(), currentFeed.pitch());
		return new CameraView.Shot(lens, currentFeed.yaw(), currentFeed.pitch(), 0f);
	}

	/** Для ванильной сетки секций при съёмке далёкой камеры */
	static Vec3 grid(Player player) {
		if (!capturing || currentFeed == null || currentFeed.camPos() == null || player == null) {
			return null;
		}
		int reach = Math.max(0, Minecraft.getInstance().options.getEffectiveRenderDistance() - Watch.RADIUS);
		if (new ChunkPos(currentFeed.camPos().pos()).getChessboardDistance(player.chunkPosition()) > reach) {
			return TripodEntity.lens(currentFeed.camPos().pos(), currentFeed.yaw(), currentFeed.pitch());
		}
		return null;
	}

	/** Таблица света для ночного режима монитора */
	public static void lightmap(NativeImage pixels) {
		Minecraft mc = Minecraft.getInstance();
		if (capturing && nightActive && mc.level != null) {
			float day = Night.daylight(mc.level.getDayTime());
			for (int sky = 0; sky < 16; sky++) {
				for (int block = 0; block < 16; block++) {
					float light = Math.max(block / 15.0F, sky / 15.0F * (0.28F + 0.58F * day));
					int c = (int) (255.0F * (0.46F + 0.54F * light * light));
					pixels.setPixelRGBA(block, sky, 0xFF000000 | c << 16 | c << 8 | c);
				}
			}
		}
	}

	/** Дымка перед краем чанков камеры при съёмке монитора */
	public static void fog() {
		if (capturing) {
			float end = (Watch.RADIUS - 1) * 16;
			RenderSystem.setShaderFogStart(Math.min(RenderSystem.getShaderFogStart(), end * .55f));
			RenderSystem.setShaderFogEnd(Math.min(RenderSystem.getShaderFogEnd(), end));
		}
	}

	/** Зовётся из GearGameRendererMixin в HEAD renderLevel */
	public static void beforeRenderLevel(DeltaTracker delta) {
		frameSeq++;
		if (!capturing) {
			WallTapes.frame();
		}
		if (capturing || failedOnce || CameraView.active() || GrabView.leads()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.isPaused()) {
			return;
		}
		BlockPos chosenPos = pickNearestVisible(mc);
		if (chosenPos == null) {
			return;
		}
		GearNet.MonitorFeed feed = FEEDS.get(chosenPos);
		if (feed == null || !feed.active() || feed.camPos() == null) {
			return;
		}
		boolean iris = Atmosphere.irisActive();
		long now = Util.getMillis();
		if (now - lastCaptureMs < (iris ? IRIS_INTERVAL_MS : MIN_INTERVAL_MS)) {
			return;
		}
		RenderTarget main = mc.getMainRenderTarget();
		if (main.width <= 0 || main.height <= 0) {
			return;
		}

		// сохраняем всё состояние GL и камеры до входа в рекурсивный renderLevel
		int prevFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
		int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
		int prevUnit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
		int[] prevTex = new int[4];
		for (int i = 0; i < prevTex.length; i++) {
			GlStateManager._activeTexture(GL13.GL_TEXTURE0 + i);
			prevTex[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		}
		GlStateManager._activeTexture(prevUnit);
		int prevVpX = GlStateManager.Viewport.x();
		int prevVpY = GlStateManager.Viewport.y();
		int prevVpW = GlStateManager.Viewport.width();
		int prevVpH = GlStateManager.Viewport.height();
		boolean prevHideGui = mc.options.hideGui;
		CameraType prevType = mc.options.getCameraType();
		Entity prevCamera = mc.getCameraEntity();
		float prevFogStart = RenderSystem.getShaderFogStart();
		float prevFogEnd = RenderSystem.getShaderFogEnd();

		if (marker == null || markerLevel != mc.level) {
			marker = EntityType.MARKER.create(mc.level);
			markerLevel = mc.level;
		}
		if (marker == null) {
			return;
		}
		Vec3 lens = TripodEntity.lens(feed.camPos().pos(), feed.yaw(), feed.pitch());
		marker.moveTo(lens.x, lens.y, lens.z, feed.yaw(), feed.pitch());
		marker.setOldPosAndRot();

		lastCaptureMs = now;
		try {
			ensureTarget(mc);
			capturing = true;
			nightActive = feed.night();
			currentFeed = feed;

			mc.options.hideGui = true;
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.setCameraEntity(marker);
			mc.gameRenderer.lightTexture().tick();

			// с Iris и без него рисуем в main FBO (без мутации Window.width/height) и делаем blit downsample в 256x144
			main.clear(Minecraft.ON_OSX);
			main.bindWrite(true);
			mc.gameRenderer.renderLevel(delta);
			mc.renderBuffers().bufferSource().endBatch();

			blitCrop16x9(main, target);
			float near = CameraView.clientInterference(mc.level, lens) * 0.72f;
			float storm = Storm.force(mc.level, 1.0f) * 0.25f;
			float noise = Mth.clamp(1.0f - (1.0f - near) * (1.0f - storm), 0.0f, 1.0f);
			Fx.applyMonitorNight(target, feed.night(), noise);
			activePos = chosenPos;
		} catch (Throwable t) {
			activePos = null;
			if (!failedOnce) {
				failedOnce = true;
				LOG.error("Сбой рендера настенного монитора (переход на помехи, Iris={})", iris, t);
			}
		} finally {
			capturing = false;
			nightActive = false;
			currentFeed = null;

			mc.setCameraEntity(prevCamera);
			mc.options.hideGui = prevHideGui;
			mc.options.setCameraType(prevType);
			mc.gameRenderer.lightTexture().tick();
			mc.levelRenderer.needsUpdate();
			RenderSystem.setShaderFogStart(prevFogStart);
			RenderSystem.setShaderFogEnd(prevFogEnd);

			for (int i = 0; i < prevTex.length; i++) {
				GlStateManager._activeTexture(GL13.GL_TEXTURE0 + i);
				GlStateManager._bindTexture(prevTex[i]);
			}
			GlStateManager._activeTexture(prevUnit);
			GlStateManager._glUseProgram(prevProgram);
			BufferUploader.invalidate();

			main.clear(Minecraft.ON_OSX);
			if (prevFbo == main.frameBufferId || prevFbo == 0) {
				main.bindWrite(true);
			} else {
				GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
				GlStateManager._viewport(prevVpX, prevVpY, prevVpW, prevVpH);
			}
			RenderSystem.defaultBlendFunc();
			RenderSystem.disableBlend();
			RenderSystem.enableDepthTest();
			RenderSystem.depthMask(true);
			RenderSystem.enableCull();
			RenderSystem.resetTextureMatrix();
		}
	}

	private static void blitCrop16x9(RenderTarget from, RenderTarget to) {
		int mw = from.width;
		int mh = from.height;
		float want = (float) WIDTH / HEIGHT;
		int sx0 = 0, sy0 = 0, sx1 = mw, sy1 = mh;
		if ((float) mw / mh > want) {
			int sw = Math.round(mh * want);
			sx0 = (mw - sw) / 2;
			sx1 = sx0 + sw;
		} else {
			int sh = Math.round(mw / want);
			sy0 = (mh - sh) / 2;
			sy1 = sy0 + sh;
		}
		GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
		GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to.frameBufferId);
		GlStateManager._glBlitFrameBuffer(sx0, sy0, sx1, sy1, 0, 0, to.width, to.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
	}

	private static void ensureTarget(Minecraft mc) {
		if (target == null) {
			target = new TextureTarget(WIDTH, HEIGHT, true, Minecraft.ON_OSX);
			target.setFilterMode(GL11.GL_LINEAR);
		}
		if (!registered) {
			feedTexture = new FeedTexture();
			mc.getTextureManager().register(FEED_TEX_ID, feedTexture);
			registered = true;
		}
	}

	static void reload() {
		failedOnce = false;
	}

	static void dispose() {
		Minecraft mc = Minecraft.getInstance();
		if (openedCenter != null && !CameraView.active() && mc.level != null) {
			((CameraChunks) mc.level.getChunkSource()).slaviki$closeCamera();
		}
		openedCenter = null;
		FEEDS.clear();
		VISIBLE.clear();
		activePos = null;
		marker = null;
		markerLevel = null;
		capturing = false;
		nightActive = false;
		currentFeed = null;
		failedOnce = false;
		lastCaptureMs = 0L;

		if (RenderSystem.isOnRenderThread()) {
			releaseGl(mc);
		} else {
			RenderSystem.recordRenderCall(() -> releaseGl(mc));
		}
	}

	private static void releaseGl(Minecraft mc) {
		if (target != null) {
			Fx.releaseTarget(target);
			target.destroyBuffers();
			target = null;
		}
		if (registered) {
			mc.getTextureManager().release(FEED_TEX_ID);
			feedTexture = null;
			registered = false;
		}
		if (staticRegistered) {
			mc.getTextureManager().release(STATIC_TEX_ID);
			staticTexture = null;
			staticRegistered = false;
		}
		if (whiteRegistered) {
			mc.getTextureManager().release(WHITE_TEX_ID);
			whiteTexture = null;
			whiteRegistered = false;
		}
	}
}
