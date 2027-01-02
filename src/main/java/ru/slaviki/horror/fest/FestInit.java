package ru.slaviki.horror.fest;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.ResourceLocation;

public final class FestInit implements ModInitializer {
	public static final String ID = "slaviki_fest";

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, path);
	}

	@Override
	public void onInitialize() {
	}
}
