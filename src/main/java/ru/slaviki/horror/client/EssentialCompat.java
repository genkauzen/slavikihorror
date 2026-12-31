package ru.slaviki.horror.client;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Адаптивная совместимость с Essential Mod: мод и сборка работают и с ним, и без него.
 * Раскладки главного меню переключаются через loading_requirements в FancyMenu,
 * а здесь фиксируем режим и даём другим клиентским экранам проверить наличие Essential.
 */
public final class EssentialCompat {
	private static final Logger LOG = LoggerFactory.getLogger("slavikihorror/essential");
	private static final boolean PRESENT = FabricLoader.getInstance().isModLoaded("essential")
			|| FabricLoader.getInstance().isModLoaded("essential-container");

	private EssentialCompat() {
	}

	public static boolean loaded() {
		return PRESENT;
	}

	public static void init() {
		if (PRESENT) {
			LOG.info("Essential обнаружен — включён адаптивный режим меню и мультиплеера");
		} else {
			LOG.info("Essential не установлен — стандартный режим меню и мультиплеера");
		}
	}
}
