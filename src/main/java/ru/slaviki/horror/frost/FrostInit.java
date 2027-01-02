package ru.slaviki.horror.frost;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.ResourceLocation;

public final class FrostInit implements ModInitializer {
	public static final String ID = "slaviki_frost";

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, path);
	}

	@Override
	public void onInitialize() {
	}
}
