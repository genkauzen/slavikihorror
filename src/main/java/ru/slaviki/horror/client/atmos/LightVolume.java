package ru.slaviki.horror.client.atmos;

import java.nio.ByteBuffer;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/** Карта света мира вокруг камеры: 96x48x96 блоков, в видеопамяти. Собирается по столбу секций за кадр, поэтому не заметна. */
final class LightVolume {
	static final int WIDE = 96;
	static final int HIGH = 48;
	private static final int SX = WIDE / 16;
	private static final int SY = HIGH / 16;

	final int texture;
	final int noise;
	/** Угол готовой карты в мире */
	double x, y, z;
	boolean ready;

	private final ByteBuffer data = MemoryUtil.memCalloc(WIDE * HIGH * WIDE * 4);
	private ClientLevel level;
	private int nx, ny, nz;
	private int column = -1;

	LightVolume() {
		texture = GL11.glGenTextures();
		GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);
		smooth(GL12.GL_CLAMP_TO_EDGE);
		GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
		GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL11.GL_RGBA8, WIDE, HIGH, WIDE, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, data);
		noise = GL11.glGenTextures();
		GL11.glBindTexture(GL12.GL_TEXTURE_3D, noise);
		smooth(GL11.GL_REPEAT);
		ByteBuffer random = MemoryUtil.memAlloc(32 * 32 * 32);
		RandomSource source = RandomSource.create(7);
		for (int i = 0; i < random.capacity(); i++) {
			random.put(i, (byte) source.nextInt(256));
		}
		GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL30.GL_R8, 32, 32, 32, 0, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, random);
		MemoryUtil.memFree(random);
		GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
		GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
	}

	private static void smooth(int wrap) {
		GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_S, wrap);
		GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_T, wrap);
		GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_R, wrap);
	}

	/**
	 * Нижняя секция карты. Секций по высоте нечётное число, поэтому камера стоит в средней: и вниз, и вверх видно не меньше 16 блоков.
	 * По ширине их чётное, там середина на границе секций, и правило другое.
	 */
	static int bottom(double cameraY) {
		return SectionPos.blockToSectionCoord(Mth.floor(cameraY)) - SY / 2;
	}

	/** Один шаг сборки. Первый раз и после телепорта - быстрее, но тоже по частям, чтобы кадр не вставал. */
	void update(ClientLevel world, Vec3 camera) {
		boolean jump = world != level || !ready || Math.abs(camera.x - x - WIDE / 2.) > 28 || Math.abs(camera.z - z - WIDE / 2.) > 28
				|| Math.abs(camera.y - y - HIGH / 2.) > 16;
		level = world;
		if (jump && (column < 0 || Math.abs(camera.x - nx * 16 - WIDE / 2.) > 28 || Math.abs(camera.z - nz * 16 - WIDE / 2.) > 28
				|| Math.abs(camera.y - ny * 16 - HIGH / 2.) > 16)) {
			column = -1;
		}
		int steps = jump ? 6 : 1;
		do {
			if (column < 0) {
				nx = SectionPos.blockToSectionCoord(Mth.floor(camera.x) + 8) - SX / 2;
				ny = bottom(camera.y);
				nz = SectionPos.blockToSectionCoord(Mth.floor(camera.z) + 8) - SX / 2;
				column = 0;
			}
			for (int s = 0; s < SY; s++) {
				section(column % SX, s, column / SX);
			}
			if (++column == SX * SX) {
				upload();
				column = -1;
			}
		} while (--steps > 0 && column > 0);
	}

	private void section(int cx, int cy, int cz) {
		SectionPos pos = SectionPos.of(nx + cx, ny + cy, nz + cz);
		DataLayer block = layer(LightLayer.BLOCK, pos);
		DataLayer sky = layer(LightLayer.SKY, pos);
		// над верхней секцией карты света нет, там открытое небо
		int noSky = sky == null && level.getLightEngine().getRawBrightness(pos.center(), 0) > 0 ? 15 : 0;
		LevelChunk chunk = pos.y() < level.getMinSection() || pos.y() >= level.getMaxSection() ? null : level.getChunkSource().getChunkNow(pos.x(), pos.z());
		LevelChunkSection blocks = chunk == null ? null : chunk.getSection(chunk.getSectionIndexFromSectionY(pos.y()));
		if (blocks != null && blocks.hasOnlyAir()) {
			blocks = null;
		}
		for (int by = 0; by < 16; by++) {
			for (int bz = 0; bz < 16; bz++) {
				int at = (((cz * 16 + bz) * HIGH + cy * 16 + by) * WIDE + cx * 16) * 4;
				for (int bx = 0; bx < 16; bx++, at += 4) {
					data.put(at, (byte) ((block == null ? 0 : block.get(bx, by, bz)) * 17));
					data.put(at + 1, (byte) ((sky == null ? noSky : sky.get(bx, by, bz)) * 17));
					data.put(at + 2, blocks == null ? (byte) 0 : solid(blocks.getBlockState(bx, by, bz)));
				}
			}
		}
	}

	/** Что задерживает луч фонарика: стена целиком, листва наполовину, закрытая дверь тоже стена */
	private static byte solid(BlockState state) {
		if (state.isAir()) {
			return 0;
		}
		if (state.getBlock() instanceof LeavesBlock) {
			return (byte) 110;
		}
		if (state.getBlock() instanceof DoorBlock) {
			return (byte) (state.getValue(DoorBlock.OPEN) ? 0 : 255);
		}
		return (byte) (state.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) ? 255 : 0);
	}

	private DataLayer layer(LightLayer kind, SectionPos pos) {
		LayerLightEventListener engine = level.getLightEngine().getLayerListener(kind);
		return engine.getDataLayerData(pos);
	}

	private void upload() {
		GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);
		GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
		GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
		GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
		GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
		GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, 0, 0, 0, WIDE, HIGH, WIDE, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, data);
		GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
		GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
		x = nx * 16;
		y = ny * 16;
		z = nz * 16;
		ready = true;
	}
}
