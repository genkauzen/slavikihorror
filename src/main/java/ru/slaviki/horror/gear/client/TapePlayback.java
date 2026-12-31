package ru.slaviki.horror.gear.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import ru.slaviki.horror.gear.GearNet;
import ru.slaviki.horror.gear.Tape;
import ru.slaviki.horror.gear.Things;

/** Общий плеер VHS-кассеты: используется и в телевизоре (TapeScreen), и прямо в настенном мониторе (TabletScreen). */
final class TapePlayback {
	private static final ResourceLocation VIDEO = Things.id("tape_screen");
	private static final int GAP = 1000 / Tape.FPS;

	private record Ready(int index, int[] pixels) {
	}

	private final Minecraft mc;
	private final GearNet.PlayTape tape;
	private final List<Tape.Frame> frames = new ArrayList<>();
	private final AtomicReference<Ready> ready = new AtomicReference<>();
	private final TapeAudio audio;

	private DynamicTexture video;
	private boolean painted;
	private boolean playing = true;
	private boolean muted;
	private int shown;
	private int asked = -1;
	private long nextAt;
	private int frame;

	TapePlayback(Minecraft mc, GearNet.PlayTape tape) {
		this.mc = mc;
		this.tape = tape;
		this.audio = new TapeAudio(tape.voiceBytes(), tape.voiceRate());
		this.video = new DynamicTexture(Tape.WIDTH, Tape.HEIGHT, true);
		mc.getTextureManager().register(VIDEO, video);
	}

	UUID id() {
		return tape.id();
	}

	GearNet.PlayTape meta() {
		return tape;
	}

	boolean playing() {
		return playing;
	}

	boolean muted() {
		return muted;
	}

	int shown() {
		return shown;
	}

	int total() {
		return tape.frames();
	}

	int tickCount() {
		return frame;
	}

	boolean loading() {
		return tape.frames() > 0 && !painted;
	}

	ResourceLocation texture() {
		return painted ? VIDEO : null;
	}

	float noise() {
		return shown < frames.size() && shown < tape.frames() ? frames.get(shown).noise() / 100f : 1f;
	}

	void receiveFrames(GearNet.TapeFrames part) {
		if (tape.id().equals(part.id())) {
			frames.addAll(part.frames());
		}
	}

	void receiveSounds(GearNet.TapeSounds part) {
		if (tape.id().equals(part.id())) {
			audio.setSounds(part.cues());
		}
	}

	void receiveVoice(GearNet.TapeVoice part) {
		if (tape.id().equals(part.id())) {
			audio.appendVoice(part.offset(), part.data(), currentMs(), playing, muted);
		}
	}

	private int currentMs() {
		return shown * 1000 / Tape.FPS;
	}

	void tick() {
		frame++;
		if (playing && !muted && frame % 30 == 1 && shown < tape.frames()) {
			float volume = .04f + noise() * .32f;
			mc.getSoundManager().play(SimpleSoundInstance.forUI(Things.STATIC, 1, volume));
		}
	}

	void togglePlay() {
		if (tape.frames() > 0 && shown >= tape.frames()) {
			restart();
			return;
		}
		playing = !playing;
		nextAt = 0;
		audio.update(mc, playing, currentMs(), muted);
	}

	void restart() {
		shown = 0;
		asked = -1;
		nextAt = 0;
		playing = true;
		audio.restart(muted);
	}

	void toggleMute() {
		muted = !muted;
		audio.update(mc, playing, currentMs(), muted);
	}

	void seekToFraction(float fraction) {
		if (tape.frames() <= 0) {
			return;
		}
		int maxIdx = Math.max(0, Math.min(tape.frames() - 1, frames.size() - 1));
		shown = Math.clamp(Math.round(fraction * tape.frames()), 0, maxIdx);
		asked = -1;
		nextAt = 0;
		audio.seek(currentMs(), playing, muted);
	}

	void advance() {
		long now = Util.getMillis();
		if (nextAt == 0 && !frames.isEmpty()) {
			nextAt = now + GAP;
		}
		if (playing && shown < tape.frames() && shown < frames.size() && now >= nextAt) {
			shown++;
			nextAt = Math.max(nextAt + GAP, now - GAP);
		}
		if (shown < frames.size() && shown != asked) {
			int index = asked = shown;
			byte[] jpeg = frames.get(index).jpeg();
			Util.backgroundExecutor().execute(() -> {
				try {
					int[] pixels = Jpeg.decode(jpeg, Tape.WIDTH, Tape.HEIGHT);
					TvArt.gain(pixels);
					ready.set(new Ready(index, pixels));
				} catch (IOException | RuntimeException e) {
					ready.set(null);
				}
			});
		}
		Ready next = ready.getAndSet(null);
		NativeImage image = video == null ? null : video.getPixels();
		if (next != null && image != null) {
			for (int i = 0; i < next.pixels.length; i++) {
				image.setPixelRGBA(i % Tape.WIDTH, i / Tape.WIDTH, TabletScreen.abgr(next.pixels[i]));
			}
			video.upload();
			painted = true;
		}
		audio.update(mc, playing && !loading() && shown < tape.frames(), currentMs(), muted);
	}

	TvArt.State state() {
		return new TvArt.State(tape.label(), texture(), loading(), playing, shown, tape.frames(), noise(), frame,
				tape.death(), tape.hasAudio(), muted);
	}

	void close() {
		audio.close();
		GearClient.send(GearNet.StopTape.INSTANCE);
		if (video != null) {
			mc.getTextureManager().release(VIDEO);
			video = null;
		}
	}
}
