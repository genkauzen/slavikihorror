package ru.slaviki.horror.gear.client;

import java.util.concurrent.CompletableFuture;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.EntityBoundSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.gear.GearNet;
import ru.slaviki.horror.voice.Ears;

/** Звук, пойманный микрофоном камеры и сыгранный планшетом. Камеру поворачивают - он переезжает вслед за кадром. */
final class TabletSound implements TickableSoundInstance {
	private final SoundInstance inner;
	private final WeighedSoundEvents choice;
	private Vec3 seen;

	/** choice - уже выбранный вариант записи: второй выбор дал бы другой */
	TabletSound(SoundInstance inner, WeighedSoundEvents choice) {
		this.inner = inner;
		this.choice = choice;
		look();
	}

	/** Чужой планшет рядом. Свою камеру не слышит: иначе камера поймала бы планшет. */
	static final class Beside extends EntityBoundSoundInstance {
		private Beside(GearNet.Speaker p, Entity holder) {
			super(p.sound().value(), SoundSource.PLAYERS, p.volume(), p.pitch(), holder, p.seed());
		}
	}

	static void beside(GearNet.Speaker p) {
		Minecraft mc = Minecraft.getInstance();
		Entity holder = mc.level == null ? null : mc.level.getEntity(p.holder());
		if (holder != null) {
			mc.getSoundManager().play(new Beside(p, holder));
		}
	}

	/** Дальность звука, вариант записи уже должен быть выбран */
	static float range(SoundInstance sound) {
		return Math.max(sound.getVolume(), 1) * sound.getSound().getAttenuationDistance();
	}

	private void look() {
		Vec3 now = CameraView.seen(new Vec3(inner.getX(), inner.getY(), inner.getZ()));
		if (now != null) {
			seen = now;
		}
	}

	@Override
	public void tick() {
		if (inner instanceof TickableSoundInstance moving) {
			moving.tick();
		}
		look();
	}

	@Override
	public boolean isStopped() {
		return inner instanceof TickableSoundInstance moving && moving.isStopped();
	}

	@Override
	public ResourceLocation getLocation() {
		return inner.getLocation();
	}

	@Override
	public WeighedSoundEvents resolve(SoundManager manager) {
		return choice;
	}

	@Override
	public Sound getSound() {
		return inner.getSound();
	}

	@Override
	public SoundSource getSource() {
		return inner.getSource();
	}

	@Override
	public boolean isLooping() {
		return inner.isLooping();
	}

	@Override
	public boolean isRelative() {
		return true;
	}

	@Override
	public int getDelay() {
		return inner.getDelay();
	}

	@Override
	public float getVolume() {
		return Ears.picked(inner.getVolume(), Math.max(0, 1 - seen.length() / range(inner))) * Ears.SPEAKER;
	}

	@Override
	public float getPitch() {
		return inner.getPitch();
	}

	@Override
	public double getX() {
		return seen.x;
	}

	@Override
	public double getY() {
		return seen.y;
	}

	/** Звуковой движок считает вперёд отрицательным */
	@Override
	public double getZ() {
		return -seen.z;
	}

	@Override
	public Attenuation getAttenuation() {
		return Attenuation.NONE;
	}

	@Override
	public CompletableFuture<AudioStream> getAudioStream(SoundBufferLibrary loader, ResourceLocation id, boolean repeat) {
		return inner.getAudioStream(loader, id, repeat);
	}
}
