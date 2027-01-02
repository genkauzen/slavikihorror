package ru.slaviki.horror.two;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.ResourceLocation;

public final class TwoInit implements ModInitializer {
	public static final String ID = "slaviki_two";

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, path);
	}

	@Override
	public void onInitialize() {
	}
}
