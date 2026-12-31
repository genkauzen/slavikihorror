package ru.slaviki.horror.gear.client;

import java.nio.ByteBuffer;

import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL32C;

/**
 * Снимает уменьшенную копию экрана без ожидания видеокарты в родном формате GL_BGRA (PACK_ALIGNMENT=4).
 * Не вызывает синхронный swizzle на macOS Metal/OpenGL и Windows, не дёргает glFlush на каждом кадре.
 */
final class Grabber implements AutoCloseable {
	record Shot(byte[] bgra, int tag) {
		/** Совместимость для тестов и утилит (tools/gear/Mock.java) */
		byte[] bgr() {
			int pixels = bgra.length / 4;
			byte[] out = new byte[pixels * 3];
			for (int i = 0, s = 0, d = 0; i < pixels; i++, s += 4, d += 3) {
				out[d] = bgra[s];
				out[d + 1] = bgra[s + 1];
				out[d + 2] = bgra[s + 2];
			}
			return out;
		}
	}

	private static final int SLOTS = 4;
	private final int width;
	private final int height;
	private final int size;
	private final int[] buffers = new int[SLOTS];
	private final long[] fences = new long[SLOTS];
	private final int[] tags = new int[SLOTS];
	private final int texture;
	private final int target;
	private int write;
	private int read;
	private int pending;

	Grabber(int width, int height) {
		this.width = width;
		this.height = height;
		size = width * height * 4;
		int oldTexture = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
		int oldRead = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING), oldDraw = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
		int oldPack = GL11C.glGetInteger(GL21C.GL_PIXEL_PACK_BUFFER_BINDING), oldUnpack = GL11C.glGetInteger(GL21C.GL_PIXEL_UNPACK_BUFFER_BINDING);
		GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, 0);
		texture = GL11C.glGenTextures();
		GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, texture);
		GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL12C.GL_TEXTURE_MAX_LEVEL, 0);
		GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_RGBA8, width, height, 0, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, (ByteBuffer) null);
		target = GL30C.glGenFramebuffers();
		GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, target);
		GL30C.glFramebufferTexture2D(GL30C.GL_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL11C.GL_TEXTURE_2D, texture, 0);
		GL15C.glGenBuffers(buffers);
		for (int buffer : buffers) {
			GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, buffer);
			GL15C.glBufferData(GL21C.GL_PIXEL_PACK_BUFFER, size, GL15C.GL_STREAM_READ);
		}
		GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, oldPack);
		GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, oldUnpack);
		GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, oldRead);
		GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, oldDraw);
		GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, oldTexture);
	}

	boolean hasPending() {
		return pending > 0;
	}

	boolean grab(int source, int sourceWidth, int sourceHeight, int tag) {
		return grab(source, 0, 0, sourceWidth, sourceHeight, tag);
	}

	boolean grab(int source, int x0, int y0, int x1, int y1, int tag) {
		if (fences[write] != 0) {
			return false;
		}
		int oldRead = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
		int oldDraw = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
		int oldPack = GL11C.glGetInteger(GL21C.GL_PIXEL_PACK_BUFFER_BINDING);
		boolean scissor = GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST);
		if (scissor) {
			GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
		}
		GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, source);
		GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, target);
		GL30C.glBlitFramebuffer(x0, y0, x1, y1, 0, 0, width, height, GL11C.GL_COLOR_BUFFER_BIT, GL11C.GL_LINEAR);
		GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, target);
		GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, buffers[write]);
		GL11C.glPixelStorei(GL11C.GL_PACK_ALIGNMENT, 4);
		GL11C.glReadPixels(0, 0, width, height, GL12C.GL_BGRA, GL11C.GL_UNSIGNED_BYTE, 0L);
		fences[write] = GL32C.glFenceSync(GL32C.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
		GL11C.glFlush();
		tags[write] = tag;
		write = (write + 1) % SLOTS;
		pending++;
		GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, oldPack);
		GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, oldRead);
		GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, oldDraw);
		if (scissor) {
			GL11C.glEnable(GL11C.GL_SCISSOR_TEST);
		}
		return true;
	}

	/** Готовый кадр (BGRA, строки снизу вверх) или null. Никогда не ждёт и не делает glFlush. */
	Shot poll() {
		if (pending == 0) {
			return null;
		}
		long fence = fences[read];
		if (fence == 0) {
			return null;
		}
		int state = GL32C.glClientWaitSync(fence, 0, 0);
		if (state != GL32C.GL_ALREADY_SIGNALED && state != GL32C.GL_CONDITION_SATISFIED) {
			return null;
		}
		GL32C.glDeleteSync(fence);
		fences[read] = 0;
		pending--;
		int slot = read;
		read = (read + 1) % SLOTS;
		int oldPack = GL11C.glGetInteger(GL21C.GL_PIXEL_PACK_BUFFER_BINDING);
		GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, buffers[slot]);
		ByteBuffer data = GL30C.glMapBufferRange(GL21C.GL_PIXEL_PACK_BUFFER, 0, size, GL30C.GL_MAP_READ_BIT);
		byte[] bgra = null;
		if (data != null) {
			bgra = new byte[size];
			data.get(bgra);
			GL15C.glUnmapBuffer(GL21C.GL_PIXEL_PACK_BUFFER);
		}
		GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, oldPack);
		return bgra == null ? null : new Shot(bgra, tags[slot]);
	}

	@Override
	public void close() {
		for (int i = 0; i < SLOTS; i++) {
			if (fences[i] != 0) {
				GL32C.glDeleteSync(fences[i]);
				fences[i] = 0;
			}
		}
		pending = 0;
		GL15C.glDeleteBuffers(buffers);
		GL30C.glDeleteFramebuffers(target);
		GL11C.glDeleteTextures(texture);
	}
}
