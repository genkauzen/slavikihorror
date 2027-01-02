package ru.slaviki.horror.two.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/** Где строка цели: слева сверху или по центру. Выбор каждого, лежит в config/slaviki-goal-place.txt */
public final class HudPlace {
	private static final Path SAVED = FabricLoader.getInstance().getConfigDir().resolve("slaviki-goal-place.txt");
	private static Boolean middle;

	private HudPlace() {
	}

	public static boolean middle() {
		if (middle == null) {
			try {
				middle = Files.exists(SAVED) && Files.readString(SAVED).trim().equals("middle");
			} catch (IOException e) {
				middle = false;
			}
		}
		return middle;
	}

	public static void flip() {
		middle = !middle();
		try {
			Files.writeString(SAVED, middle ? "middle" : "left");
		} catch (IOException e) {
			LoggerFactory.getLogger("slavikihorror/two").warn("Не записан {}", SAVED, e);
		}
	}
}
