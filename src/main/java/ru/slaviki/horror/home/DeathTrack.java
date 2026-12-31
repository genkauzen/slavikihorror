package ru.slaviki.horror.home;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import ru.slaviki.horror.gear.Clock;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.Sites;

/**
 * Хранит координаты последней смерти и судьбу тела (обычная смерть, убийство Интрудером, унёс/бросил тело).
 * Доступно каждому игроку без читов через /lastdeath и /corpse, а также показывается в журнале «Места».
 */
public final class DeathTrack extends SavedData {
	public static final class Record {
		public GlobalPos diedAt;
		public boolean byIntruder;
		public UUID corpseId;
		public GlobalPos corpseAt;
		public boolean carrying;
		public boolean dragged;
		public boolean looted;
		public long day;
		public int clock;
		transient long corpseTime = -1;
		transient boolean announced;
	}

	private final Map<UUID, Record> records = new HashMap<>();

	public static DeathTrack of(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(DeathTrack::new, DeathTrack::load, null), "slaviki_home_deaths");
	}

	public Record get(UUID playerId) {
		return records.get(playerId);
	}

	public static void onDeath(ServerPlayer player, boolean byIntruder) {
		DeathTrack data = of(player.server);
		BlockPos pos = player.blockPosition();
		if (pos.getY() < player.level().getMinBuildHeight()) {
			GlobalPos footing = Corpse.stoodAt(player);
			if (footing != null && footing.dimension() == player.level().dimension()) {
				pos = footing.pos();
			}
		}
		long time = player.serverLevel().getDayTime();
		long gameTime = player.server.overworld().getGameTime();
		Record prev = data.records.get(player.getUUID());
		Record rec = new Record();
		rec.diedAt = GlobalPos.of(player.level().dimension(), pos.immutable());
		rec.byIntruder = byIntruder;
		rec.day = Night.day(time);
		rec.clock = (int) Math.floorMod(time, 24000L);
		rec.announced = false;
		// ServerPlayer.die() вызывает dropEquipment() (Corpse.bury -> corpseBorn) РАНЬШЕ AFTER_DEATH: сохраняем тело этого же тика
		if (prev != null && prev.corpseTime == gameTime) {
			rec.corpseId = prev.corpseId;
			rec.corpseAt = prev.corpseAt;
			rec.carrying = prev.carrying;
			rec.dragged = prev.dragged;
			rec.looted = prev.looted;
			rec.corpseTime = prev.corpseTime;
		}
		data.records.put(player.getUUID(), rec);
		data.setDirty();
	}

	public static void corpseBorn(ServerPlayer player, Corpse corpse) {
		DeathTrack data = of(player.server);
		Record rec = data.records.get(player.getUUID());
		long gameTime = player.server.overworld().getGameTime();
		if (rec == null || rec.announced) {
			rec = new Record();
			long time = player.serverLevel().getDayTime();
			rec.diedAt = GlobalPos.of(corpse.level().dimension(), corpse.blockPosition().immutable());
			rec.day = Night.day(time);
			rec.clock = (int) Math.floorMod(time, 24000L);
			rec.announced = false;
			data.records.put(player.getUUID(), rec);
		}
		rec.corpseId = corpse.getUUID();
		rec.corpseAt = GlobalPos.of(corpse.level().dimension(), corpse.blockPosition().immutable());
		rec.carrying = false;
		rec.dragged = false;
		rec.looted = false;
		rec.corpseTime = gameTime;
		data.setDirty();
	}

	public static void corpseMoved(Corpse corpse, boolean draggedByIntruder) {
		if (corpse.owner() == null || !(corpse.level() instanceof ServerLevel level)) {
			return;
		}
		DeathTrack data = of(level.getServer());
		Record rec = data.records.get(corpse.owner());
		if (rec == null || (rec.corpseId != null && !rec.corpseId.equals(corpse.getUUID()))) {
			return;
		}
		rec.corpseAt = GlobalPos.of(level.dimension(), corpse.blockPosition().immutable());
		if (draggedByIntruder) {
			rec.dragged = true;
		}
		data.setDirty();
	}

	public static void corpseCarried(Corpse corpse) {
		if (corpse.owner() == null || !(corpse.level() instanceof ServerLevel level)) {
			return;
		}
		DeathTrack data = of(level.getServer());
		Record rec = data.records.get(corpse.owner());
		if (rec == null || (rec.corpseId != null && !rec.corpseId.equals(corpse.getUUID()))) {
			return;
		}
		rec.carrying = true;
		rec.dragged = true;
		rec.corpseAt = GlobalPos.of(level.dimension(), corpse.blockPosition().immutable());
		data.setDirty();
	}

	public static void corpseDropped(Corpse corpse) {
		if (corpse.owner() == null || !(corpse.level() instanceof ServerLevel level)) {
			return;
		}
		DeathTrack data = of(level.getServer());
		Record rec = data.records.get(corpse.owner());
		if (rec == null || (rec.corpseId != null && !rec.corpseId.equals(corpse.getUUID()))) {
			return;
		}
		rec.carrying = false;
		rec.corpseAt = GlobalPos.of(level.dimension(), corpse.blockPosition().immutable());
		data.setDirty();

		ServerPlayer owner = level.getServer().getPlayerList().getPlayer(corpse.owner());
		if (owner != null && rec.announced && !Comeback.playing(owner)) {
			int moved = rec.diedAt != null && rec.diedAt.dimension() == level.dimension()
					? (int) Math.round(Math.sqrt(rec.diedAt.pos().distSqr(rec.corpseAt.pos())))
					: 0;
			owner.sendSystemMessage(Component.translatable("message.slaviki_home.corpse_dropped",
					coordButton(rec.corpseAt.pos()), moved).withStyle(ChatFormatting.GOLD));
		}
	}

	public static void corpseLooted(Corpse corpse) {
		if (corpse.owner() == null || !(corpse.level() instanceof ServerLevel level)) {
			return;
		}
		DeathTrack data = of(level.getServer());
		Record rec = data.records.get(corpse.owner());
		if (rec == null || (rec.corpseId != null && !rec.corpseId.equals(corpse.getUUID()))) {
			return;
		}
		rec.looted = true;
		rec.carrying = false;
		data.setDirty();
	}

	/** Если сущность тела сейчас загружена в мире, берём её живые координаты */
	public static GlobalPos liveCorpsePos(MinecraftServer server, Record rec) {
		if (rec.corpseId != null && rec.corpseAt != null) {
			ServerLevel level = server.getLevel(rec.corpseAt.dimension());
			if (level != null) {
				Entity found = level.getEntity(rec.corpseId);
				if (found instanceof Corpse body && body.isAlive()) {
					return GlobalPos.of(level.dimension(), body.blockPosition());
				}
			}
		}
		return rec.corpseAt;
	}

	/** Сообщение после окончания сцены возвращения (чтобы не пролетело мимо в темноте) */
	public static void announce(ServerPlayer player) {
		DeathTrack data = of(player.server);
		Record rec = data.records.get(player.getUUID());
		if (rec == null || rec.announced || rec.diedAt == null) {
			return;
		}
		rec.announced = true;
		String dim = dimName(rec.diedAt.dimension());
		String key = rec.byIntruder ? "message.slaviki_home.death_intruder" : "message.slaviki_home.death_coords";
		player.sendSystemMessage(Component.translatable(key, coordButton(rec.diedAt.pos()), dim)
				.withStyle(rec.byIntruder ? ChatFormatting.RED : ChatFormatting.YELLOW));

		if (rec.corpseAt != null && !rec.looted) {
			GlobalPos live = liveCorpsePos(player.server, rec);
			if (rec.carrying) {
				player.sendSystemMessage(Component.translatable("message.slaviki_home.death_carrying").withStyle(ChatFormatting.GOLD));
			} else if (rec.dragged && live != null) {
				int dist = rec.diedAt.dimension() == live.dimension() ? (int) Math.round(Math.sqrt(rec.diedAt.pos().distSqr(live.pos()))) : 0;
				player.sendSystemMessage(Component.translatable("message.slaviki_home.death_dragged", coordButton(live.pos()), dist).withStyle(ChatFormatting.GOLD));
			} else {
				player.sendSystemMessage(Component.translatable("message.slaviki_home.death_corpse_here").withStyle(ChatFormatting.GRAY));
			}
		}
	}

	public static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("lastdeath").requires(src -> true).executes(ctx -> show(ctx.getSource())));
		dispatcher.register(Commands.literal("corpse").requires(src -> true).executes(ctx -> show(ctx.getSource())));
	}

	private static int show(CommandSourceStack source) {
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			return 0;
		}
		DeathTrack data = of(player.server);
		Record rec = data.records.get(player.getUUID());
		if (rec == null || rec.diedAt == null) {
			var vanilla = player.getLastDeathLocation();
			if (vanilla.isEmpty()) {
				source.sendSuccess(() -> Component.translatable("message.slaviki_home.lastdeath_none").withStyle(ChatFormatting.GRAY), false);
				return 0;
			}
			GlobalPos gp = vanilla.get();
			source.sendSuccess(() -> buildLine("message.slaviki_home.lastdeath_header", player, gp, false, 0, 0), false);
			return 1;
		}
		source.sendSuccess(() -> buildLine("message.slaviki_home.lastdeath_header", player, rec.diedAt, rec.byIntruder, rec.day, rec.clock), false);
		if (rec.corpseAt == null) {
			source.sendSuccess(() -> Component.translatable("message.slaviki_home.lastdeath_no_corpse").withStyle(ChatFormatting.GRAY), false);
		} else if (rec.looted) {
			source.sendSuccess(() -> Component.translatable("message.slaviki_home.lastdeath_looted").withStyle(ChatFormatting.GREEN), false);
		} else {
			GlobalPos live = liveCorpsePos(player.server, rec);
			String distStr = distanceSuffix(player, live);
			if (rec.carrying) {
				source.sendSuccess(() -> Component.translatable("message.slaviki_home.lastdeath_carrying", coordButton(live.pos()), distStr).withStyle(ChatFormatting.GOLD), false);
			} else if (rec.dragged) {
				source.sendSuccess(() -> Component.translatable("message.slaviki_home.lastdeath_dragged", coordButton(live.pos()), distStr).withStyle(ChatFormatting.GOLD), false);
			} else {
				source.sendSuccess(() -> Component.translatable("message.slaviki_home.lastdeath_corpse", coordButton(live.pos()), distStr).withStyle(ChatFormatting.AQUA), false);
			}
		}
		return 1;
	}

	private static Component buildLine(String key, ServerPlayer player, GlobalPos pos, boolean byIntruder, long day, int clock) {
		String dim = dimName(pos.dimension());
		String dist = distanceSuffix(player, pos);
		String cause = Component.translatable(byIntruder ? "message.slaviki_home.cause_intruder" : "message.slaviki_home.cause_normal").getString();
		String when = day > 0 ? ", " + Component.translatable("screen.slaviki_gear.day", day).getString() + " " + Clock.text(clock) : "";
		return Component.translatable(key, coordButton(pos.pos()), dim + dist, cause + when)
				.withStyle(byIntruder ? ChatFormatting.RED : ChatFormatting.YELLOW);
	}

	private static String distanceSuffix(ServerPlayer player, GlobalPos pos) {
		if (player.level().dimension() != pos.dimension()) {
			return "";
		}
		int dist = (int) Math.round(Math.hypot(player.getX() - pos.pos().getX(), player.getZ() - pos.pos().getZ()));
		String way = Component.translatable("way.slaviki_story." + Sites.way(player.blockPosition(), pos.pos())).getString();
		return " • " + dist + " м (" + way + ")";
	}

	private static MutableComponent coordButton(BlockPos pos) {
		String text = pos.getX() + " " + pos.getY() + " " + pos.getZ();
		String pretty = "X " + pos.getX() + ", Y " + pos.getY() + ", Z " + pos.getZ();
		return Component.literal("[" + pretty + "]").withStyle(style -> style
				.withColor(ChatFormatting.WHITE)
				.withUnderlined(true)
				.withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, text))
				.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("message.slaviki_home.copy_coords"))));
	}

	private static String dimName(ResourceKey<Level> dim) {
		String path = dim.location().getPath();
		return switch (path) {
			case "overworld" -> Component.translatable("message.slaviki_home.dim_overworld").getString();
			case "the_nether" -> Component.translatable("message.slaviki_home.dim_nether").getString();
			case "the_end" -> Component.translatable("message.slaviki_home.dim_end").getString();
			default -> dim.location().toString();
		};
	}

	/** Для журнала «Места»: показывает место невыпотрошенного тела (или последней смерти) */
	public static CompoundTag journalTag(ServerLevel level, ServerPlayer reader) {
		if (reader == null) {
			return null;
		}
		Record rec = of(level.getServer()).records.get(reader.getUUID());
		if (rec == null || rec.looted) {
			return null;
		}
		GlobalPos target = rec.corpseAt != null ? liveCorpsePos(level.getServer(), rec) : rec.diedAt;
		if (target == null || target.dimension() != level.dimension()) {
			return null;
		}
		CompoundTag tag = new CompoundTag();
		tag.putInt("X", target.pos().getX());
		tag.putInt("Y", target.pos().getY());
		tag.putInt("Z", target.pos().getZ());
		tag.putBoolean("Dragged", rec.dragged);
		tag.putBoolean("Carrying", rec.carrying);
		tag.putBoolean("Intruder", rec.byIntruder);
		tag.putInt("Way", Sites.way(reader.blockPosition(), target.pos()));
		tag.putInt("Far", Math.max(5, (int) Math.round(Math.hypot(reader.getX() - target.pos().getX(), reader.getZ() - target.pos().getZ()) / 5) * 5));
		return tag;
	}

	private static void writePos(CompoundTag tag, String prefix, GlobalPos pos) {
		if (pos != null) {
			tag.putString(prefix + "Dim", pos.dimension().location().toString());
			tag.putLong(prefix + "Pos", pos.pos().asLong());
		}
	}

	private static GlobalPos readPos(CompoundTag tag, String prefix) {
		if (!tag.contains(prefix + "Dim") || !tag.contains(prefix + "Pos")) {
			return null;
		}
		ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(tag.getString(prefix + "Dim")));
		return GlobalPos.of(dim, BlockPos.of(tag.getLong(prefix + "Pos")));
	}

	@Override
	public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
		ListTag list = new ListTag();
		for (var entry : records.entrySet()) {
			Record r = entry.getValue();
			CompoundTag tag = new CompoundTag();
			tag.putUUID("Id", entry.getKey());
			writePos(tag, "Died", r.diedAt);
			tag.putBoolean("Intruder", r.byIntruder);
			if (r.corpseId != null) {
				tag.putUUID("CorpseId", r.corpseId);
			}
			writePos(tag, "Corpse", r.corpseAt);
			tag.putBoolean("Carrying", r.carrying);
			tag.putBoolean("Dragged", r.dragged);
			tag.putBoolean("Looted", r.looted);
			tag.putLong("Day", r.day);
			tag.putInt("Clock", r.clock);
			list.add(tag);
		}
		root.put("Deaths", list);
		return root;
	}

	public static DeathTrack load(CompoundTag root, HolderLookup.Provider registries) {
		DeathTrack data = new DeathTrack();
		for (Tag t : root.getList("Deaths", Tag.TAG_COMPOUND)) {
			CompoundTag tag = (CompoundTag) t;
			Record r = new Record();
			r.diedAt = readPos(tag, "Died");
			r.byIntruder = tag.getBoolean("Intruder");
			r.corpseId = tag.hasUUID("CorpseId") ? tag.getUUID("CorpseId") : null;
			r.corpseAt = readPos(tag, "Corpse");
			r.carrying = tag.getBoolean("Carrying");
			r.dragged = tag.getBoolean("Dragged");
			r.looted = tag.getBoolean("Looted");
			r.day = tag.getLong("Day");
			r.clock = tag.getInt("Clock");
			r.announced = true;
			data.records.put(tag.getUUID("Id"), r);
		}
		return data;
	}
}
