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
			if (data.known.contains("plow")) data.known.add("still");
			if (data.known.contains("buran")) data.known.addAll(java.util.List.of("wire", "lamp", "glass", "ski"));
			return data;
		}, null), "slaviki_ride");
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
		for (String name : known) tag.putBoolean(name, true);
		return tag;
	}

	/** Закрытые рецепты других частей: имя чертежа и рецепт */
	private static final java.util.Map<String, String> OTHERS = java.util.Map.of("stove", "slaviki_frost:stove", "warm_suit", "slaviki_wear:warm_suit",
			"lure_speaker", "slaviki_two:lure_speaker");

	/** Что собирают по этому чертежу, для картинки */
	public static net.minecraft.world.item.Item item(String name) {
		String other = OTHERS.get(name);
		return other == null ? RideInit.ITEMS.getOrDefault(name, RideInit.ITEMS.get("buran")) : net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(other));
	}

	public static boolean machine(String name) {
		return switch (name) {
			case "buran", "plow", "rover", "taiga" -> true;
			default -> false;
		};
	}

	static Stream<String> names() {
		return Stream.concat(Stream.of("all"), Stream.concat(RideInit.ITEMS.keySet().stream().filter(k -> !k.equals("key") && !k.equals("pump")), OTHERS.keySet().stream().sorted()));
	}

	/** Имя чертежа, которым закрыт рецепт; null - рецепт открыт всегда */
	private static String name(net.minecraft.resources.ResourceLocation recipe) {
		if (recipe.getNamespace().equals(RideInit.ID))
			return machine(recipe.getPath()) || recipe.getPath().equals("pump") ? null : recipe.getPath();
		return OTHERS.entrySet().stream().filter(e -> e.getValue().equals(recipe.toString())).map(java.util.Map.Entry::getKey).findFirst().orElse(null);
	}

	public static boolean has(MinecraftServer server, String name) {
		return of(server).known.contains(name);
	}

	public static boolean locked(MinecraftServer server, RecipeHolder<?> recipe) {
		String name = name(recipe.id());
		return name != null && !has(server, name);
	}

	public static boolean open(MinecraftServer server, String name) {
		if (names().noneMatch(name::equals)) return false;
		var data = of(server);
		var group = switch (name) {
			case "all" -> names().skip(1);
			case "buran" -> Stream.of("buran", "plug", "hose", "belt", "canister", "sled", "wire", "glass", "ski", "lamp");
			case "plow" -> Stream.of("plow", "still");
			default -> Stream.of(name);
		};
		var added = group.filter(data.known::add).toList();
		if (added.isEmpty()) return false;
		data.setDirty();
		var recipes = server.getRecipeManager().getRecipes().stream()
				.filter(r -> name(r.id()) != null && added.contains(name(r.id()))).toList();
		for (var p : server.getPlayerList().getPlayers()) {
			p.awardRecipes(recipes);
			// один тост на открытие: «all» и «buran» не засыпают экран
			ServerPlayNetworking.send(p, new RideInit.Blueprint(added.get(0)));
			if (name.equals("plow") && added.contains("still") && added.contains("plow"))
				ServerPlayNetworking.send(p, new RideInit.Blueprint("still"));
		}
		for (String key : added) OPENED.invoker().opened(server, key);
		return true;
	}
}
