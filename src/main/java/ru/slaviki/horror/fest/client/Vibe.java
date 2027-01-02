package ru.slaviki.horror.fest.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.client.atmos.Atmosphere;
import ru.slaviki.horror.fest.FestInit;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.park.Atlas;

/** Дневная жизнь посёлков: дым из труб, тёплые окна в сумерках, снег с веток, снегири с синицами и пар изо рта. */
public final class Vibe {
	private static final int SIDE = 20, DOWN = 6, UP = 14, PER_TICK = 1500;
	private static final int WIDE = SIDE * 2 + 1, CELLS = WIDE * WIDE * (DOWN + UP + 1);

	private record Pane(BlockPos pos, Direction out, boolean thin) {
	}

	private static final List<BlockPos> CHIMNEYS = new ArrayList<>(), NEXT_CHIMNEYS = new ArrayList<>();
	private static final List<Pane> PANES = new ArrayList<>(), NEXT_PANES = new ArrayList<>();
	private static BlockPos centre = BlockPos.ZERO;
	private static int cursor;

	private Vibe() {
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(Vibe::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
		WorldRenderEvents.AFTER_TRANSLUCENT.register(Vibe::glow);
	}

	private static void clear() {
		CHIMNEYS.clear();
		PANES.clear();
		NEXT_CHIMNEYS.clear();
		NEXT_PANES.clear();
		cursor = 0;
	}

	private static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		Player me = mc.player;
		if (level == null || me == null || mc.isPaused()) {
			return;
		}
		if (level.dimension() != Level.OVERWORLD) {
			clear();
			return;
		}
		scan(level, me);
		float day = Night.daylight(level.getDayTime());
		RandomSource random = level.random;
		for (Player player : level.players()) {
			breath(level, player, me, day);
		}
		if (day < .15f) {
			return;      // ночью всё стихает
		}
		for (BlockPos pipe : CHIMNEYS) {
			if (random.nextInt(day > .5f ? 14 : 22) == 0) {
				level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, pipe.getX() + .3 + random.nextDouble() * .4, pipe.getY() + 1.1,
						pipe.getZ() + .3 + random.nextDouble() * .4, .004, .06, .002);
			}
		}
		if (random.nextInt(50) == 0) {
			clump(level, me, random);
		}
		if (random.nextInt(120) == 0 && day > .5f && level.getRainLevel(1) < .3f) {
			flock(level, me, random);
		}
	}

	/** Обходит куб вокруг игрока понемногу: окна и трубы только в посёлках */
	private static void scan(ClientLevel level, Player me) {
		if (cursor == 0) {
			centre = me.blockPosition();
			if (Atlas.place(centre.getX(), centre.getZ()) == null) {
				CHIMNEYS.clear();
				PANES.clear();
				return;
			}
			NEXT_CHIMNEYS.clear();
			NEXT_PANES.clear();
		}
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int end = Math.min(CELLS, cursor + PER_TICK); cursor < end; cursor++) {
			at.set(centre.getX() + cursor % WIDE - SIDE, centre.getY() + cursor / (WIDE * WIDE) - DOWN, centre.getZ() + cursor / WIDE % WIDE - SIDE);
			BlockState state = level.getBlockState(at);
			if (state.isAir()) {
				continue;
			}
			if (NEXT_CHIMNEYS.size() < 24 && chimney(state) && chimney(level.getBlockState(at.below())) && level.getBlockState(at.above()).isAir()
					&& level.canSeeSky(at.above())) {
				NEXT_CHIMNEYS.add(at.immutable());
			} else if (NEXT_PANES.size() < 96 && window(state)) {
				pane(level, at.immutable(), state);
			}
		}
		if (cursor >= CELLS) {
			cursor = 0;
			CHIMNEYS.clear();
			CHIMNEYS.addAll(NEXT_CHIMNEYS);
			PANES.clear();
			PANES.addAll(NEXT_PANES);
		}
	}

	private static boolean chimney(BlockState state) {
		Block b = state.getBlock();
		return b == Blocks.BRICKS || b == Blocks.BRICK_WALL || b == Blocks.STONE_BRICK_WALL || b == Blocks.COBBLESTONE_WALL || b == Blocks.COBBLED_DEEPSLATE_WALL;
	}

	private static boolean window(BlockState state) {
		Block b = state.getBlock();
		return b != Blocks.IRON_BARS && (b instanceof IronBarsBlock || b instanceof TransparentBlock && b != Blocks.TINTED_GLASS);
	}

	/** Окно светится с той стороны, где небо, если по другую сторону крыша */
	private static void pane(ClientLevel level, BlockPos pos, BlockState state) {
		for (Direction out : Direction.Plane.HORIZONTAL) {
			BlockPos front = pos.relative(out), back = pos.relative(out.getOpposite());
			if (level.getBlockState(front).isAir() && level.getBlockState(back).isAir() && roofed(level, back) && !roofed(level, front.relative(out))) {
				NEXT_PANES.add(new Pane(pos, out, state.getBlock() instanceof IronBarsBlock));
				return;
			}
		}
	}

	private static boolean roofed(ClientLevel level, BlockPos pos) {
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) > pos.getY() + 1;
	}

	private static void breath(ClientLevel level, Player player, Player me, float day) {
		if ((player.tickCount + player.getId() * 31) % (day > .15f ? 64 : 90) > 2 || player.isSpectator() || player.isInvisible() || player.isUnderWater()
				|| player.distanceToSqr(me) > 24 * 24 || Atmosphere.snow() < .5f) {
			return;
		}
		Vec3 eye = player.getEyePosition(), look = player.getViewVector(1);
		if (roofed(level, BlockPos.containing(eye)) && level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, BlockPos.containing(eye)) > 8) {
			return;      // в натопленном доме пара нет
		}
		// свой пар чуть дальше и ниже, чтобы не застил глаза
		boolean own = player == me && Minecraft.getInstance().options.getCameraType().isFirstPerson();
		Vec3 at = eye.add(look.scale(own ? .55 : .35)).add(0, own ? -.32 : -.18, 0);
		level.addParticle(FestInit.BREATH, at.x, at.y, at.z, look.x * .02, .004, look.z * .02);
	}

	private static void clump(ClientLevel level, Player me, RandomSource random) {
		int x = me.getBlockX() + random.nextInt(33) - 16, z = me.getBlockZ() + random.nextInt(33) - 16;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
		for (int i = 0; i < 12; i++, at.move(Direction.DOWN)) {
			BlockState state = level.getBlockState(at);
			if (state.is(BlockTags.LEAVES) && level.getBlockState(at.below()).isAir()) {
				var snow = new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.SNOW_BLOCK.defaultBlockState());
				for (int n = 0; n < 14; n++) {
					level.addParticle(snow, at.getX() + .25 + random.nextDouble() * .5, at.getY() - .05 - random.nextDouble() * .3, at.getZ() + .25 + random.nextDouble() * .5, 0, 0, 0);
				}
				return;
			}
		}
	}

	private static void flock(ClientLevel level, Player me, RandomSource random) {
		double a = random.nextDouble() * Math.PI * 2, far = 8 + random.nextDouble() * 12;
		int x = Mth.floor(me.getX() + Math.cos(a) * far), z = Mth.floor(me.getZ() + Math.sin(a) * far);
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		BlockPos ground = new BlockPos(x, y - 1, z);
		BlockState state = level.getBlockState(ground), above = level.getBlockState(ground.above());
		boolean snow = state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || above.is(Blocks.SNOW) || state.is(Blocks.GRASS_BLOCK);
		if (!snow || Math.abs(y - me.getY()) > 8) {
			return;
		}
		SimpleParticleType kind = random.nextBoolean() ? FestInit.BULLFINCH : FestInit.TIT;
		double top = above.is(Blocks.SNOW) ? above.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS) / 8.0 : 0;
		for (int i = 1 + random.nextInt(3); i > 0; i--) {
			level.addParticle(kind, x + random.nextDouble(), y + top + .11, z + random.nextDouble(), 0, 0, 0);
		}
	}

	/** Тёплый блик на стёклах в сумерках: не свет, просто краска поверх окна */
	private static void glow(WorldRenderContext context) {
		ClientLevel level = context.world();
		if (PANES.isEmpty() || !Atmosphere.customSky()) {
			return;
		}
		float t = level.getDayTime() % 24000;
		float dusk = Mth.clamp((t - 11200) / 1200, 0, 1) * Mth.clamp((16500 - t) / 2500, 0, 1);
		dusk = Math.max(dusk, level.getRainLevel(1) * .35f * Night.daylight(level.getDayTime()));
		if (dusk <= .02f) {
			return;
		}
		Vec3 eye = context.camera().getPosition();
		BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		for (Pane pane : PANES) {
			float breathe = 1 + .06f * Mth.sin((level.getGameTime() % 24000) * .11f + pane.pos().hashCode() % 7);
			int color = (int) (dusk * breathe * 70) << 24 | 0xFFB45A;
			double x = pane.pos().getX() + .5 - eye.x, y = pane.pos().getY() - eye.y, z = pane.pos().getZ() + .5 - eye.z;
			Direction out = pane.out(), side = out.getClockWise();
			double off = pane.thin() ? .07 : .505;
			x += out.getStepX() * off;
			z += out.getStepZ() * off;
			float sx = side.getStepX() * .44f, sz = side.getStepZ() * .44f;
			buffer.addVertex((float) x - sx, (float) y + .06f, (float) z - sz).setColor(color);
			buffer.addVertex((float) x + sx, (float) y + .06f, (float) z + sz).setColor(color);
			buffer.addVertex((float) x + sx, (float) y + .94f, (float) z + sz).setColor(color);
			buffer.addVertex((float) x - sx, (float) y + .94f, (float) z - sz).setColor(color);
		}
		MeshData mesh = buffer.build();
		if (mesh == null) {
			return;
		}
		RenderSystem.getModelViewStack().pushMatrix().set(context.positionMatrix());
		RenderSystem.applyModelViewMatrix();
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		RenderSystem.setShaderColor(1, 1, 1, 1);
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		RenderSystem.enableBlend();
		RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
		BufferUploader.drawWithShader(mesh);
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableBlend();
		RenderSystem.enableCull();
		RenderSystem.depthMask(true);
		RenderSystem.getModelViewStack().popMatrix();
		RenderSystem.applyModelViewMatrix();
	}
}
