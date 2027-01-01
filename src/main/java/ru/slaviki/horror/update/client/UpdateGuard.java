package ru.slaviki.horror.update.client;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.slf4j.LoggerFactory;
import ru.slaviki.horror.update.Manifest;
import ru.slaviki.horror.update.Updates;

/** До запуска игры: если новая версия трижды не дошла до меню, возвращает прошлую и закрывается. Классов игры здесь быть не должно: рано */
public final class UpdateGuard implements PreLaunchEntrypoint {
	/** Тестовый релиз со своего компьютера: tools/update.py */
	static final String BENCH = System.getProperty("slaviki.update");
	private static Updates updates;

	@Override
	public void onPreLaunch() {
		if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT && updates().starting()) {
			LoggerFactory.getLogger("slavikihorror/update").error("После обновления игра три раза не дошла до меню. Возвращаю прошлую версию, запустите игру ещё раз");
			System.exit(0);
		}
	}

	static synchronized Updates updates() {
		if (updates == null) {
			updates = new Updates(FabricLoader.getInstance().getGameDir(), version("slavikihorror"), version("minecraft"), version("fabricloader"), shipped(), BENCH == null ? Updates.LATEST : URI.create(BENCH));
		}
		return updates;
	}

	static String version(String mod) {
		return FabricLoader.getInstance().getModContainer(mod).orElseThrow().getMetadata().getVersion().getFriendlyString();
	}

	private static Manifest shipped() {
		try (var in = UpdateGuard.class.getClassLoader().getResourceAsStream("slaviki_pack.json")) {
			return in == null ? null : Manifest.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
		} catch (IOException | Manifest.Bad broken) {
			return null;
		}
	}
}
