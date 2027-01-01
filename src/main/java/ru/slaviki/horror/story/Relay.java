package ru.slaviki.horror.story;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Ретранслятор на мачте: включённый, держит эфир чистым до следующего рассвета. */
public final class Relay extends SavedData {
	private static final String FILE = "slaviki_relay";
	/** Время мира, на котором он замолчит; 0 - не включали */
	private long until;

	private static Relay of(ServerLevel level) {
		return level.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Relay::new, Relay::load, null), FILE);
	}

	public static boolean on(ServerLevel level) {
		long now = level.getServer().overworld().getDayTime(), until = of(level).until;
		// и сверху, и снизу: время могли перевести назад
		return now < until && now >= until - 24000;
	}

	static void switchOn(ServerLevel level) {
		Relay relay = of(level);
		relay.until = (Math.floorDiv(level.getServer().overworld().getDayTime(), 24000L) + 1) * 24000L;
		relay.setDirty();
	}

	static Relay load(CompoundTag tag, HolderLookup.Provider registries) {
		Relay relay = new Relay();
		relay.until = tag.getLong("Until");
		return relay;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putLong("Until", until);
		return tag;
	}
}
