package ru.slaviki.studio;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.world.phys.Vec3;

/** Журнал звуков съёмки: что, когда и откуда прозвучало. Дорожку по нему собирает tools/mix.py, сам Mac молчит. */
final class Sounds implements SoundEventListener {
	private static final Sounds LISTENER = new Sounds();
	private static boolean added;
	private static PrintWriter log;
	private static Path files;

	private Sounds() {
	}

	static void start(Path video) throws IOException {
		Minecraft mc = Minecraft.getInstance();
		files = mc.gameDirectory.toPath().toAbsolutePath().normalize().getParent().resolve("build/studio-sounds");
		log = new PrintWriter(Files.newBufferedWriter(Path.of(video.toString().replace(".mp4", ".tsv"))));
		if (!added) {
			added = true;
			mc.getSoundManager().addListener(LISTENER);
		}
	}

	static void stop() {
		if (log != null) {
			log.close();
			log = null;
		}
	}

	@Override
	public void onPlaySound(SoundInstance one, WeighedSoundEvents events, float range) {
		if (log == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Sound sound = one.getSound();
		var camera = mc.gameRenderer.getMainCamera();
		double gain = Math.min(1, one.getVolume()), pan = 0;
		if (!one.isRelative() && one.getAttenuation() != SoundInstance.Attenuation.NONE) {
			Vec3 to = new Vec3(one.getX(), one.getY(), one.getZ()).subtract(ru.slaviki.horror.gear.client.CameraView.active()
					? mc.player.getEyePosition() : camera.getPosition());     // с планшетом слышно своими ушами, а не из камеры
			gain *= Math.max(0, 1 - to.length() / range);
			var left = camera.getLeftVector();
			pan = to.length() < .3 ? 0 : -(to.x * left.x() + to.y * left.y() + to.z * left.z()) / to.length();
		}
		String name = sound.getPath().getNamespace() + "/" + sound.getPath().getPath();
		try {
			Path copy = files.resolve(name);
			if (!Files.exists(copy)) {
				Files.createDirectories(copy.getParent());
				try (InputStream in = mc.getResourceManager().open(sound.getPath())) {
					Files.copy(in, copy);
				}
			}
		} catch (IOException e) {
			e.printStackTrace();
			return;
		}
		log.printf(Locale.ROOT, "%.3f\t%s\t%.4f\t%.4f\t%.3f\t%s\t%s%n", Studio.seconds(), name, gain, one.getPitch(), pan,
				one.isLooping() ? "loop" : "one", one.getLocation());
	}
}
