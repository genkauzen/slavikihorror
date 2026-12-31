package ru.drist.cam.overhaul;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;

/** config/drist-cam.json: 0 выключает, 1 обычная сила */
public class Config {
	public float strafe = 1;
	public float speed = 1;
	public float turn = 1;
	public float landing = 1;
	public float idle = 1;
	public float crawl = 1;
	public float explosions = 1;

	static Config load() {
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		Path file = FabricLoader.getInstance().getConfigDir().resolve("drist-cam.json");
		try {
			if (Files.exists(file)) {
				Config read = gson.fromJson(Files.readString(file), Config.class);
				return read == null ? new Config() : read;
			}
			Config fresh = new Config();
			Files.createDirectories(file.getParent());
			Files.writeString(file, gson.toJson(fresh));
			return fresh;
		} catch (IOException | JsonParseException e) {
			LogUtils.getLogger().warn("config/drist-cam.json не прочитан, беру обычные значения", e);
			return new Config();
		}
	}
}
