package ru.slaviki.horror.wear;

import java.util.List;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

public final class WarmRecipe extends SavedData {
	private boolean unlocked;

	private static WarmRecipe state(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(WarmRecipe::new, (tag, lookup) -> {
			var recipe = new WarmRecipe();
			recipe.unlocked = tag.getBoolean("unlocked");
			return recipe;
		}, null), "slaviki_wear");
	}

	public static boolean open(MinecraftServer server) {
		return state(server).unlocked;
	}

	public static void unlock(MinecraftServer server) {
		var recipe = state(server);
		recipe.unlocked = true;
		recipe.setDirty();
		for (var player : server.getPlayerList().getPlayers()) player.awardRecipesByKey(List.of(WearInit.id("warm_suit")));
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putBoolean("unlocked", unlocked);
		return tag;
	}
}
