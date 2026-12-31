package ru.slaviki.horror.gear.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import ru.slaviki.horror.client.intruder.VeilsClient;
import ru.slaviki.horror.gear.Watch;
import ru.slaviki.horror.intruder.Veils;
import ru.slaviki.horror.night.Night;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;

/**
 * Ночной режим камеры: ровный слабый свет везде, лампы и небо ярче, цвет потом убирает шейдер. Выключен - на экране настоящий свет, как глазами.
 * Выбор у каждого игрока свой и помнится для каждой камеры: файл рядом с его картой этого мира.
 */
public final class NightEye {
	private static final Logger LOG = LogUtils.getLogger();
	private static final float FLOOR = .42f;
	/** Камеры, на которых режим выключен. Незнакомая камера ночью видит */
	private static final Set<String> OFF = new HashSet<>();
	private static Path read;
	private static String camera = "";

	private NightEye() {
	}

	/** Включили эту камеру: вспомнить, как её смотрели в прошлый раз */
	static void open(Level level, BlockPos pos) {
		camera = level.dimension().location() + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
		Path file = file();
		if (file == null || file.equals(read)) {
			return;
		}
		read = file;
		OFF.clear();
		if (Files.exists(file)) {
			try {
				OFF.addAll(Files.readAllLines(file));
			} catch (IOException e) {
				LOG.warn("Ночной режим камер {} не читается, у всех включён", file, e);
			}
		}
	}

	private static Path file() {
		return MapStore.home() == null ? null : MapStore.home().resolve("night_off.txt");
	}

	/** Игрок смотрит в камеру, и она сейчас видит в темноте */
	public static boolean on() {
		return CameraView.active() && !OFF.contains(camera);
	}

	/** Синхронизация режима с настенным монитором (серверное поле MonitorEntity.nightMode) */
	static void sync(boolean nightOn) {
		if (camera.isEmpty()) {
			return;
		}
		if (nightOn) {
			OFF.remove(camera);
		} else {
			OFF.add(camera);
		}
	}

	static void toggle() {
		if (!OFF.remove(camera)) {
			OFF.add(camera);
		}
		if (file() != null) {
			try {
				Files.createDirectories(file().getParent());
				Files.write(file(), OFF.stream().sorted().toList());
			} catch (IOException e) {
				LOG.error("Ночной режим камер {} не сохранился", file(), e);
			}
		}
	}

	public static void lightmap(NativeImage pixels) {
		Minecraft mc = Minecraft.getInstance();
		if (on() && mc.level != null) {
			float day = Night.daylight(mc.level.getDayTime());

			for (int sky = 0; sky < 16; sky++) {
				for (int block = 0; block < 16; block++) {
					float light = Math.max(block / 15.0F, sky / 15.0F * (0.25F + 0.6F * day));
					int c = (int)(255.0F * (0.42F + 0.58000004F * light * light));
					pixels.setPixelRGBA(block, sky, 0xFF000000 | c << 16 | c << 8 | c);
				}
			}
		}
	}

	public static boolean warm(Entity entity) {
		return on() && (entity instanceof Player || entity instanceof Animal || VeilsClient.has(entity.getId(), Veils.Kind.UNCANNY));
	}

	public static void fog() {
		if (CameraView.active()) {
			float end = (Watch.RADIUS - 1) * 16;
			RenderSystem.setShaderFogStart(Math.min(RenderSystem.getShaderFogStart(), end * .55f));
			RenderSystem.setShaderFogEnd(Math.min(RenderSystem.getShaderFogEnd(), end));
		}
	}
}
