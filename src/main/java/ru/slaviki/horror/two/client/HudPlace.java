package ru.slaviki.horror.two.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/** Где строка цели: слева сверху или по центру. Выбор каждого, лежит в config/slaviki-goal-place.txt */
public final class HudPlace {
	/** null - ещё не читали */
	static Boolean middle;

	private HudPlace() {
	}

	private static Path saved() {
		return FabricLoader.getInstance().getConfigDir().resolve("slaviki-goal-place.txt");
	}

	public static boolean middle() {
		if (middle == null) {
			try {
				middle = Files.exists(saved()) && Files.readString(saved()).trim().equals("middle");
			} catch (IOException e) {
				middle = false;
			}
		}
		return middle;
	}

	public static void flip() {
		middle = !middle();
		try {
			Files.writeString(saved(), middle ? "middle" : "left");
		} catch (IOException e) {
			LoggerFactory.getLogger("slavikihorror/two").warn("Не записан {}", saved(), e);
		}
	}
}
