package ru.slaviki.horror.ride;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.ResourceLocation;

public final class RideInit implements ModInitializer {
	public static final String ID = "slaviki_ride";

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, path);
	}

	@Override
	public void onInitialize() {
	}
}
