package ru.slaviki.horror.park;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.ResourceLocation;

public final class ParkInit implements ModInitializer {
	public static final String ID = "slaviki_park";

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, path);
	}

	@Override
	public void onInitialize() {
	}
}
