package ru.slaviki.horror;

import net.fabricmc.loader.api.FabricLoader;

/** Команды проверки (/horror, /intruder, /story) есть только у нас: в тестовой игре или рядом с модом slavikidev. У игроков их нет. */
public final class Debug {
	public static final boolean ON = FabricLoader.getInstance().isDevelopmentEnvironment() || FabricLoader.getInstance().isModLoaded("slavikidev");

	private Debug() {
	}
}
