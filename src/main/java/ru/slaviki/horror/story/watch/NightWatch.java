package ru.slaviki.horror.story.watch;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import ru.slaviki.horror.gear.Flashlight;
import ru.slaviki.horror.gear.SearchlightBlock;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.LurkAct;
import ru.slaviki.horror.intruder.Memory;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.intruder.StairsAct;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.Sites;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.StoryNet;
import ru.slaviki.horror.story.Towers;
import ru.slaviki.horror.story.cases.Cases;

/** Одна вышка на ночь. Сроки считаем по игровым тикам, рассвет по солнцу. */
public final class NightWatch extends SavedData {
	enum Event { FIRE, CALL, ICE, CHOKE, COUNT }

	private static final int GRACE = 90 * 20, GAP = 120 * 20;
	private long night = Long.MIN_VALUE;
	private int tower = -1;
	private BlockPos cabin, foot, rail;
	private final Set<UUID> crew = new HashSet<>();
	private final Set<Event> used = EnumSet.noneOf(Event.class);
	private final Map<UUID, Long> aimed = new HashMap<>();
	private final WatchGround ground = new WatchGround();
	private int total, done, ice, people;
	private long lastHere, next, until;
	private Event event;
	private Shift.Caller caller;

	public static NightWatch of(MinecraftServer s) {
		return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(NightWatch::new, NightWatch::load, null), "slaviki_watch");
	}

	public static void init() {
		AttackBlockCallback.EVENT.register((player, level, hand, pos, side) -> {
			if (player instanceof ServerPlayer p && level.dimension() == Level.OVERWORLD
					&& of(p.serverLevel().getServer()).hit(p, pos)) {
				return InteractionResult.FAIL;
			}
			return InteractionResult.PASS;
		});
	}

	// Зимой после полуночи игрового дня ещё несколько секунд темно.
	static long night(long time) {
		return Night.day(time - 600);
	}

	private boolean active(ServerLevel level) {
		return tower >= 0 && night(level.getDayTime()) == night && Night.daylight(level.getDayTime()) < .6f;
	}

	public boolean iced(int id) {
		return tower == id && ice > 0;
	}

	private boolean signup(ServerLevel level, Towers.Tower own, ServerPlayer player) {
		long time = level.getDayTime();
		return level.dimension() == Level.OVERWORLD && !player.isSpectator() && player.isAlive() && own.alive() && own.talks()
				&& Night.daylight(time) < .6f && (tower < 0 ? night(time) != night && Math.floorMod(time, 24000L) >= 10000
				: active(level) && own.id == tower && !crew.contains(player.getUUID()));
	}

	public void view(ServerLevel level, Towers.Tower own, ServerPlayer player, CompoundTag tag) {
		if (signup(level, own, player)) {
			tag.putBoolean("WatchJoin", true);
		} else if (level.dimension() == Level.OVERWORLD && active(level) && own.id == tower && crew.contains(player.getUUID())) {
			tag.putBoolean("Watch", true);
			if (event == Event.CALL) {
				tag.putString("Caller", caller.key());
				tag.putInt("Who", caller.who());
			} else if (event == Event.COUNT) {
				tag.putInt("Claim", people + 1);
			}
		}
	}

	public void act(ServerPlayer player, Towers.Tower own, int action, String text) {
		ServerLevel level = player.serverLevel();
		long now = level.getGameTime();
		if (action == StoryNet.WATCH && signup(level, own, player)) {
			if (tower < 0) {
				tower = own.id;
				cabin = own.at();
				foot = own.generator;
				night = night(level.getDayTime());
				total = 3 + level.random.nextInt(2);
				done = 0;
				used.clear();
				lastHere = now;
				next = now + 20 * 15;
			}
			crew.add(player.getUUID());
			setDirty();
			return;
		}
		if (level.dimension() != Level.OVERWORLD || !active(level) || own.id != tower || !own.talks() || now >= until
				|| !crew.contains(player.getUUID()) || player.isSpectator() || !player.isAlive()) {
			return;
		}
		if (event == Event.CALL && (action == StoryNet.ADMIT || action == StoryNet.REFUSE)) {
			boolean open = action == StoryNet.ADMIT;
			if (open && caller.fake()) {
				Shift.SIGN.invoker().heard(level, Shift.Sign.VISIT, player.getUUID());
			}
			finish(level, open != caller.fake());
		} else if (event == Event.COUNT && action == StoryNet.COUNT && text.matches("[0-9]{1,6}")) {
			boolean right = Integer.parseInt(text) == people;
			if (right) {
				level.playSound(null, cabin, StoryInit.KNOCK, SoundSource.BLOCKS, 1, 1);
			} else {
				play(level, player, StairsAct.ID);
			}
			finish(level, right);
		}
	}

	private static void play(ServerLevel level, ServerPlayer player, String trick) {
		Director director = Director.of(level.getServer());
		if (director != null && director.free()) {
			director.play(trick, player, false);
		}
	}

	private boolean aboard(ServerPlayer p) {
		return p.isAlive() && !p.isSpectator() && crew.contains(p.getUUID())
				&& Math.abs(p.getY() - cabin.getY()) <= 5 && flat(p, cabin) <= 13;
	}

	private static double flat(ServerPlayer p, BlockPos pos) {
		return Math.hypot(p.getX() - pos.getX() - .5, p.getZ() - pos.getZ() - .5);
	}

	public void tick(ServerLevel level) {
		if (ground.tidy(level)) {
			setDirty();
		}
		if (tower < 0) {
			return;
		}
		long now = level.getGameTime();
		if (now - lastHere > GRACE || !active(level)) {
			boolean dawn = now - lastHere <= GRACE && (night(level.getDayTime()) > night || Night.daylight(level.getDayTime()) >= .6f);
			finish(level, false);
			ice = 0;
			tower = -1;
			if (dawn) {
				if (done > 0) {
					ground.reward(level, foot, done);      // ящик заслуживают руками, а не тем, что просидели у печки
				}
				if (done >= 2) {
					Cases.of(level.getServer()).clue(level, cabin);
				}
			}
			for (ServerPlayer player : level.players()) {
				if (crew.contains(player.getUUID())) {
					player.displayClientMessage(Component.translatable("watch.slaviki_story." + (!dawn ? "left" : done > 0 ? "dawn" : "idle"), done), false);
				}
			}
			crew.clear();
			setDirty();
			return;
		}

		Towers.Tower own = Towers.of(level).byDevice(foot);
		List<ServerPlayer> here = level.players().stream().filter(this::aboard).toList();
		boolean staffed = own != null && own.id == tower && own.alive() && !here.isEmpty();
		if (staffed) {
			lastHere = now;
			setDirty();
		}
		if (ice > 0 && ru.slaviki.horror.park.Atlas.live(level, rail)) {
			level.sendParticles(ParticleTypes.SNOWFLAKE, rail.getX() + .5, rail.getY() + 1.3, rail.getZ() + .5, 12, .2, .25, .2, .02);
		}
		if (event != null && now >= until) {
			finish(level, false);
		}
		if (!staffed || event != null || now < next || used.size() >= total) {
			return;
		}
		Director director = Director.of(level.getServer());
		if (director != null && director.body() != null && director.body().distanceToSqr(cabin.getCenter()) < 128 * 128) {
			return;
		}
		start(level, own, here, now);
	}

	public void cranked(ServerLevel level, Towers.Tower own) {
		if (level.dimension() == Level.OVERWORLD && event == Event.CHOKE && tower == own.id && foot.equals(own.generator)
				&& own.engine() && level.getGameTime() < until && active(level)) {
			finish(level, true);
		}
	}

	private void start(ServerLevel level, Towers.Tower own, List<ServerPlayer> here, long now) {
		List<Event> options = new ArrayList<>(EnumSet.allOf(Event.class));
		options.removeAll(used);
		// После обледенения оба ответа могут стать недоступны.
		if (total - used.size() > 1 && (options.contains(Event.CALL) || options.contains(Event.COUNT))) {
			options.remove(Event.ICE);
		}
		while (!options.isEmpty()) {
			Event pick = options.remove(level.random.nextInt(options.size()));
			switch (pick) {
				case FIRE -> {
					if (!ground.light(level, cabin)) {
						continue;
					}
				}
				case CALL -> {
					caller = Story.of(level).shift().caller(level, here);
					broadcast(level, Component.translatable("shift.slaviki_story.who." + caller.who()).append(". ").append(Component.translatable(caller.key())));
				}
				case ICE -> {
					rail = WatchGround.rail(level, cabin);
					if (rail == null) {
						continue;
					}
					ice = 6;
					level.playSound(null, rail, StoryInit.MAST, SoundSource.BLOCKS, 2, 1);
				}
				case CHOKE -> {
					Towers.of(level).stop(level, own);
					level.playSound(null, foot, StoryInit.STOP, SoundSource.BLOCKS, 2, .6f);
					if (level.random.nextInt(4) == 0 && Memory.of(level).phase(level) > 2 && !Memory.of(level).peaceful(level)) {
						play(level, here.getFirst(), LurkAct.ID);
					}
				}
				case COUNT -> {
					people = (int) level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() && flat(p, foot) <= 12
							&& Math.abs(p.getY() - foot.getY()) <= 5).count();
					broadcast(level, Component.translatable("watch.slaviki_story.claim", people + 1));
				}
			}
			event = pick;
			used.add(pick);
			until = now + GRACE;
			next = now + GAP;
			setDirty();
			return;
		}
		next = now + 200;
	}

	private static void broadcast(ServerLevel level, Component words) {
		for (ServerPlayer p : level.players()) {
			if (Shift.hears(p)) {
				p.playNotifySound(StoryInit.SHIFT, SoundSource.VOICE, .9f, 1);
				p.displayClientMessage(words, false);
			}
		}
	}

	private void finish(ServerLevel level, boolean success) {
		if (success) {
			done++;
		}
		if (event == Event.FIRE) {
			ground.extinguish(level);
			aimed.clear();
		}
		event = null;
		setDirty();
	}

	/** Только для бинокля: секундный опрос пропускает, как уводят прицел. */
	public void scan(ServerLevel level) {
		long now = level.getGameTime();
		if (event != Event.FIRE || now >= until || !active(level)) {
			return;
		}
		aimed.keySet().removeIf(id -> level.players().stream().noneMatch(p -> p.getUUID().equals(id)));
		for (ServerPlayer p : level.players()) {
			if (!aboard(p) || !p.isScoping() || !ground.sees(level, p)) {
				aimed.remove(p.getUUID());
			} else if (now - aimed.computeIfAbsent(p.getUUID(), id -> now) >= 40) {
				WatchGround.reveal(level, cabin);
				finish(level, true);
				return;
			}
		}
	}

	boolean hit(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.serverLevel();
		if (pos.equals(ground.fire()) && level.getBlockState(pos).is(Blocks.CAMPFIRE)) {
			return true;
		}
		if (ice <= 0 || !pos.equals(rail) || !active(level) || !aboard(player) || !player.canInteractWithBlock(pos, 0)
				|| Math.abs(player.getY() - pos.getY()) > 1.5 || !level.getBlockState(pos).is(BlockTags.WOODEN_TRAPDOORS)) {
			return false;
		}
		var point = pos.getCenter().add(0, .6, 0);
		boolean lit = level.players().stream().anyMatch(other -> other != player && other.isAlive() && !other.isSpectator()
				&& (SearchlightBlock.lit(level, point, other)
				|| other.distanceToSqr(point) <= 24 * 24 && (Flashlight.on(other.getMainHandItem()) || Flashlight.on(other.getOffhandItem()))
				&& Sight.looks(other, point, 18)));
		ice = Math.max(0, ice - (lit ? 2 : 1));
		level.playSound(null, pos, StoryInit.MAST, SoundSource.BLOCKS, .8f, 1.6f - ice * .1f);
		if (ice == 0 && event == Event.ICE) {
			finish(level, level.getGameTime() < until);
		}
		setDirty();
		return true;
	}

	public CompoundTag goal(ServerLevel level, ServerPlayer reader) {
		if (reader == null || reader.level() != level || event == null || !crew.contains(reader.getUUID()) || !active(level)) {
			return null;
		}
		CompoundTag tag = new CompoundTag();
		tag.putString("Kind", "watch");
		tag.putString("Id", event.name().toLowerCase(Locale.ROOT));
		tag.putBoolean("Timer", true);
		tag.putInt("Goal", GRACE / 20);
		tag.putInt("Have", Math.clamp((level.getGameTime() - until + GRACE) / 20, 0, GRACE / 20));
		BlockPos target = switch (event) {
			case FIRE -> ground.fire();
			case ICE -> rail;
			case CHOKE -> foot;
			default -> null;
		};
		if (target != null) {
			tag.putInt("Way", Sites.way(reader.blockPosition(), target));
			tag.putInt("X", target.getX());
			tag.putInt("Z", target.getZ());
		}
		return tag;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		ground.save(tag);
		tag.putLong("Night", night);
		if (tower < 0) {
			return tag;
		}
		tag.putInt("Tower", tower);
		tag.putLong("Cabin", cabin.asLong());
		tag.putLong("Foot", foot.asLong());
		ListTag list = new ListTag();
		for (UUID id : crew) {
			CompoundTag member = new CompoundTag();
			member.putUUID("Id", id);
			list.add(member);
		}
		tag.put("Crew", list);
		for (Event prior : used) {
			tag.putBoolean(prior.name(), true);
		}
		tag.putInt("Total", total);
		tag.putInt("Done", done);
		tag.putLong("LastHere", lastHere);
		tag.putLong("Next", next);
		if (ice > 0) {
			tag.putLong("Rail", rail.asLong());
			tag.putInt("Ice", ice);
		}
		if (event != null) {
			tag.putString("Event", event.name());
			tag.putLong("Until", until);
			if (event == Event.CALL) {
				tag.putInt("Who", caller.who());
				tag.putBoolean("Fake", caller.fake());
			}
			if (event == Event.COUNT) {
				tag.putInt("People", people);
			}
		}
		return tag;
	}

	static NightWatch load(CompoundTag tag, HolderLookup.Provider registries) {
		NightWatch w = new NightWatch();
		w.ground.load(tag);
		if (tag.contains("Night")) {
			w.night = tag.getLong("Night");
		}
		if (tag.contains("Tower") && tag.contains("Cabin") && tag.contains("Foot") && tag.contains("Night")) {
			w.tower = tag.getInt("Tower");
			w.cabin = BlockPos.of(tag.getLong("Cabin"));
			w.foot = BlockPos.of(tag.getLong("Foot"));
			for (Tag entry : tag.getList("Crew", Tag.TAG_COMPOUND)) {
				if (entry instanceof CompoundTag member && member.hasUUID("Id")) {
					w.crew.add(member.getUUID("Id"));
				}
			}
			for (Event e : Event.values()) {
				if (tag.getBoolean(e.name())) {
					w.used.add(e);
					if (e.name().equals(tag.getString("Event"))) {
						w.event = e;
					}
				}
			}
			w.total = Math.clamp(tag.getInt("Total"), 3, 4);
			w.done = Math.clamp(tag.getInt("Done"), 0, w.used.size());
			w.lastHere = tag.getLong("LastHere");
			w.next = tag.getLong("Next");
			w.until = tag.getLong("Until");
			if (tag.contains("Rail")) {
				w.ice = Math.clamp(tag.getInt("Ice"), 0, 6);
				w.rail = BlockPos.of(tag.getLong("Rail"));
			}
			w.people = tag.getInt("People");
			w.caller = new Shift.Caller(Math.clamp(tag.getInt("Who"), 0, Shift.KLIMOV), tag.getBoolean("Fake"));
			if (w.event == Event.FIRE && w.ground.fire() == null || w.event == Event.ICE && w.ice == 0) {
				w.event = null;
			}
		}
		if (w.event != Event.FIRE) {
			w.ground.deferFire();
		}
		return w;
	}
}
