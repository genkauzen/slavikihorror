package ru.slaviki.horror.ride;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.saveddata.SavedData;

public final class Unlocks extends SavedData {
	public interface Listener {
		void opened(MinecraftServer server, String name);
	}

	public static final Event<Listener> OPENED = EventFactory.createArrayBacked(Listener.class, listeners -> (server, name) -> {
		for (Listener listener : listeners) listener.opened(server, name);
	});
	private final Set<String> known = new HashSet<>();

	private static Unlocks of(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Unlocks::new, (tag, lookup) -> {
			Unlocks data = new Unlocks();
			data.known.addAll(tag.getAllKeys());
			return data;
		}, null), "slaviki_ride");
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
		for (String name : known) tag.putBoolean(name, true);
		return tag;
	}

	static Stream<String> names() {
		return Stream.concat(Stream.of("all"), RideInit.ITEMS.keySet().stream().filter(k -> !k.equals("key")));
	}

	public static boolean has(MinecraftServer server, String name) {
		return of(server).known.contains(name);
	}

	public static boolean locked(MinecraftServer server, RecipeHolder<?> recipe) {
		var id = recipe.id();
		return id.getNamespace().equals(RideInit.ID) && !has(server, id.getPath());
	}

	public static boolean open(MinecraftServer server, String name) {
		if (names().noneMatch(name::equals)) return false;
		var data = of(server);
		var group = switch (name) {
			case "all" -> names().skip(1);
			case "buran" -> Stream.of("buran", "plug", "hose", "belt", "canister", "sled");
			default -> Stream.of(name);
		};
		var added = group.filter(data.known::add).toList();
		if (added.isEmpty()) return false;
		data.setDirty();
		var recipes = server.getRecipeManager().getRecipes().stream()
				.filter(r -> r.id().getNamespace().equals(RideInit.ID) && added.contains(r.id().getPath())).toList();
		for (var p : server.getPlayerList().getPlayers()) {
			p.awardRecipes(recipes);
			// один тост на открытие: «all» и «buran» не засыпают экран
			ServerPlayNetworking.send(p, new RideInit.Blueprint(added.get(0)));
		}
		for (String key : added) OPENED.invoker().opened(server, key);
		return true;
	}
}
