package ru.slaviki.horror.wear;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.ResourceLocation;

public final class WearInit implements ModInitializer {
	public static final String ID = "slaviki_wear";

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, path);
	}

	@Override
	public void onInitialize() {
	}
}
