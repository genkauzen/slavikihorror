package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.gear.MonitorEntity;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.story.build.PlacePiece;
import ru.slaviki.horror.story.trail.Haunt;
import ru.slaviki.horror.voice.Radios;

/**
 * Доска поручений смены: всегда два выхода (дальний и ближний).
 * Закрыли один - сразу появился другой, до 4 закрытий в день.
 */
public final class Board {
	public static final int CAP = 4;
	private static final int STALE_DAYS = 2;
	private static final int COOLDOWN_DAYS = 4;

	public static final class Slot {
		Outing outing;
		BlockPos at;
		int have;
		int goal;
		long since;
		boolean came;
		boolean again;
		int base;
		int a;
		int b;
		int timer;
		final Set<Integer> seen = new HashSet<>();
		boolean placed;
		boolean twisted;

		CompoundTag save() {
			CompoundTag tag = new CompoundTag();
			tag.putString("Id", outing.name());
			if (at != null) {
				tag.putLong("At", at.asLong());
			}
			tag.putInt("Have", have);
			tag.putInt("Goal", goal);
			tag.putLong("Since", since);
			tag.putBoolean("Came", came);
			tag.putBoolean("Again", again);
			tag.putInt("Base", base);
			tag.putInt("A", a);
			tag.putInt("B", b);
			tag.putInt("Timer", timer);
			tag.putIntArray("Seen", new ArrayList<>(seen));
			tag.putBoolean("Placed", placed);
			tag.putBoolean("Twisted", twisted);
			return tag;
		}

		static Slot load(CompoundTag tag) {
			Outing outing = Outing.byName(tag.getString("Id"));
			if (outing == null) {
				return null;
			}
			Slot s = new Slot();
			s.outing = outing;
			s.at = tag.contains("At") ? BlockPos.of(tag.getLong("At")) : null;
			s.have = tag.getInt("Have");
			s.goal = Math.max(1, tag.getInt("Goal"));
			s.since = tag.getLong("Since");
			s.came = tag.getBoolean("Came");
			s.again = tag.getBoolean("Again");
			s.base = tag.getInt("Base");
			s.a = tag.getInt("A");
			s.b = tag.getInt("B");
			s.timer = tag.getInt("Timer");
			for (int v : tag.getIntArray("Seen")) {
				s.seen.add(v);
			}
			s.placed = tag.getBoolean("Placed");
			s.twisted = tag.getBoolean("Twisted");
			return s;
		}
	}

	private Slot far;
	private Slot near;
	private long doneDay = -1;
	private int doneToday;
	private long nightSignDay = -1;
	private final Map<String, Long> lastUsed = new HashMap<>();
	/** Отложенные звуковые/текстовые последствия (игровое время -> действие) */
	private final List<Pending> pending = new ArrayList<>();

	private record Pending(long at, String kind, BlockPos pos, String arg) {
	}

	public Slot far() {
		return far;
	}

	public Slot near() {
		return near;
	}

	public int doneToday(long day) {
		return doneDay == day ? doneToday : 0;
	}

	/** Назначить обе вылазки, если пусты или просрочены. Не зовётся из view()! */
	void tick(ServerLevel level, Story story) {
		long day = Story.day(level);
		if (doneDay != day) {
			doneDay = day;
			doneToday = 0;
			story.setDirty();
		}
		runPending(level, story);
		if (doneToday >= CAP) {
			return;
		}
		List<ServerPlayer> here = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList();
		if (here.isEmpty()) {
			return;
		}
		if (far != null && !far.came && day - far.since >= STALE_DAYS) {
			far = null;
			story.setDirty();
		}
		if (near != null && !near.came && day - near.since >= STALE_DAYS) {
			near = null;
			story.setDirty();
		}
		if (far == null) {
			far = pick(level, story, true, here, day);
			story.setDirty();
		}
		if (near == null) {
			near = pick(level, story, false, here, day);
			story.setDirty();
		}
		if (far != null) {
			step(level, story, far, here, day);
		}
		if (near != null) {
			step(level, story, near, here, day);
		}
	}

	private void runPending(ServerLevel level, Story story) {
		long now = level.getGameTime();
		List<Pending> added = new ArrayList<>();
		pending.removeIf(p -> {
			if (now < p.at) {
				return false;
			}
			switch (p.kind) {
				case "well_knock" -> {
					int knocks = Math.min(6, Math.max(2, Integer.parseInt(p.arg)));
					for (int i = 0; i < knocks; i++) {
						added.add(new Pending(now + i * 16L, "knock_one", p.pos, ""));
					}
				}
				case "knock_one" -> level.playSound(null, p.pos, StoryInit.KNOCK, SoundSource.BLOCKS, .9f, .65f);
				case "zip_clink" -> level.playSound(null, p.pos, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, .85f, .9f);
				case "two_halves_lie" -> {
					for (ServerPlayer sp : level.players()) {
						if (Radios.working(sp) != null) {
							sp.playNotifySound(StoryInit.SHIFT, SoundSource.VOICE, .6f, 1);
							sp.displayClientMessage(Component.translatable("message.slaviki_story.outing.two_halves_lie", p.arg), false);
						}
					}
				}
				case "dead_air_after" -> {
					for (ServerPlayer sp : level.players()) {
						if (Radios.working(sp) != null) {
							sp.playNotifySound(StoryInit.SHIFT, SoundSource.VOICE, .65f, 1);
							sp.displayClientMessage(Component.translatable("message.slaviki_story.outing.dead_air_after", p.arg), false);
						}
					}
				}
				case "echo_line" -> {
					Towers.Tower t = Towers.of(level).all().stream().filter(Towers.Tower::talks).findFirst().orElse(null);
					if (t != null) {
						String modified = p.arg.replaceFirst("\\S+$", "дома");
						Towers.of(level).write(level, t, "—", modified);
					}
				}
				default -> {
				}
			}
			return true;
		});
		if (!added.isEmpty()) {
			pending.addAll(added);
		}
	}

	private Slot pick(ServerLevel level, Story story, boolean wantFar, List<ServerPlayer> here, long day) {
		BlockPos from = here.getFirst().blockPosition();
		List<Outing> pool = new ArrayList<>();
		for (Outing o : Outing.values()) {
			if (o.far == wantFar && o.act <= story.act() && fits(level, story, o, from, here)) {
				pool.add(o);
			}
		}
		if (pool.isEmpty()) {
			return null;
		}
		List<Outing> fresh = pool.stream().filter(o -> !lastUsed.containsKey(o.name()) || day - lastUsed.get(o.name()) >= COOLDOWN_DAYS).toList();
		List<Outing> choose = fresh.isEmpty() ? pool : fresh;
		Outing picked = choose.get(level.random.nextInt(choose.size()));
		Slot s = new Slot();
		s.outing = picked;
		s.goal = picked.goal;
		s.since = day;
		s.again = lastUsed.containsKey(picked.name());
		lastUsed.put(picked.name(), day);
		setup(level, story, s, from, here);
		return s;
	}

	private boolean fits(ServerLevel level, Story story, Outing o, BlockPos from, List<ServerPlayer> here) {
		return switch (o) {
			case WELL_LIGHT, CAMP_PIT, CAMP_FIRE, HUT_NIGHT, VILLAGE_PLATES, VILLAGE_LAMP, CRYPT_CANDLES, CASTLE_LAMPS ->
					findTarget(level, story, from, o.site, o == Outing.CASTLE_LAMPS ? 3200 : 1200) != null;
			case ZIP_RIDE -> findTarget(level, story, from, Sites.RIDGE, 3200) != null
					|| findTarget(level, story, from, Sites.PERCH, 3200) != null;
			case SCRATCHED -> scratchedMark(level, story) != null;
			case HIS_TOWER -> !story.notes().contains(43) && ParkMap.nearestPos(level, from, Sites.HIS, List.of(), 3200) != null;
			case ZIP_RIG -> lastUsed.containsKey(Outing.ZIP_RIDE.name()) || here.stream().anyMatch(p -> p.getInventory().contains(st -> st.is(StoryInit.ZIP_ROPE)));
			case MONITOR -> MonitorEntity.LOADED.stream().anyMatch(m -> !m.isRemoved() && m.getLevel() == level && m.tabletId() != null);
			case ECHO_LINE -> Towers.of(level).all().stream().filter(Towers.Tower::talks).count() >= 2;
			case RINK_LIGHTS, POST_LETTER -> findTarget(level, story, from, o.site, 3200) != null;
			case BUS_SHEET -> !story.notes().contains(Notes.BUS_SHEET) && findTarget(level, story, from, o.site, 3200) != null;
			case RELAY_ON -> !Relay.on(level) && findTarget(level, story, from, o.site, 3200) != null;
			default -> true;
		};
	}

	private void setup(ServerLevel level, Story story, Slot s, BlockPos from, List<ServerPlayer> here) {
		switch (s.outing) {
			case WELL_LIGHT, CAMP_PIT, CAMP_FIRE, HUT_NIGHT, VILLAGE_PLATES, VILLAGE_LAMP, CRYPT_CANDLES, CASTLE_LAMPS ->
					s.at = findTarget(level, story, from, s.outing.site, s.outing == Outing.CASTLE_LAMPS ? 3200 : 1200);
			case ZIP_RIDE -> {
				BlockPos r = findTarget(level, story, from, Sites.RIDGE, 3200);
				BlockPos p = findTarget(level, story, from, Sites.PERCH, 3200);
				s.at = r == null ? p : p == null ? r : r.distSqr(from) <= p.distSqr(from) ? r : p;
			}
			case SCRATCHED -> {
				ParkMap.Mark m = scratchedMark(level, story);
				s.at = m == null ? null : new BlockPos(m.x(), level.getSeaLevel(), m.z());
			}
			case HIS_TOWER -> s.at = ParkMap.nearestPos(level, from, Sites.HIS, List.of(), 3200);
			case TWO_HALVES -> {
				double angle = level.random.nextDouble() * Math.PI * 2;
				int dist = 100 + level.random.nextInt(80);
				BlockPos spot = from.offset((int) (Math.cos(angle) * dist), 0, (int) (Math.sin(angle) * dist));
				s.at = spot;
				s.a = spot.getX();
				s.b = spot.getZ();
			}
			case DEAD_AIR -> {
				double angle = level.random.nextDouble() * Math.PI * 2;
				int dist = 70 + level.random.nextInt(60);
				s.at = from.offset((int) (Math.cos(angle) * dist), 0, (int) (Math.sin(angle) * dist));
			}
			case MONITOR -> MonitorEntity.LOADED.stream().filter(m -> !m.isRemoved() && m.getLevel() == level && m.tabletId() != null)
					.findFirst().ifPresent(m -> s.at = m.getBlockPos().immutable());
			case RINK_LIGHTS, BUS_SHEET, RELAY_ON, POST_LETTER -> s.at = findTarget(level, story, from, s.outing.site, 3200);
			default -> s.at = null;
		}
	}

	private static BlockPos findTarget(ServerLevel level, Story story, BlockPos from, String kind, double maxDist) {
		List<BlockPos> visited = story.dossier().been().stream()
				.filter(p -> p.kind().equals(kind))
				.map(p -> new BlockPos(p.x(), level.getSeaLevel(), p.z()))
				.toList();
		BlockPos unvisited = ParkMap.nearestPos(level, from, kind, visited, maxDist);
		if (unvisited != null) {
			return unvisited;
		}
		return ParkMap.nearestPos(level, from, kind, List.of(), maxDist);
	}

	private static ParkMap.Mark scratchedMark(ServerLevel level, Story story) {
		long day = Story.day(level);
		for (Dossier.Place p : story.dossier().heard()) {
			if (Haunt.today(level.getSeed(), day, p.x(), p.z())) {
				return new ParkMap.Mark(0, p.x(), p.z());
			}
		}
		return null;
	}

	private void step(ServerLevel level, Story story, Slot s, List<ServerPlayer> here, long day) {
		int time = (int) Math.floorMod(level.getDayTime(), 24000L);
		if (s.at != null && !s.came && here.stream().anyMatch(p -> Math.hypot(p.getX() - s.at.getX(), p.getZ() - s.at.getZ()) < 24)) {
			s.came = true;
			story.setDirty();
		}
		switch (s.outing) {
			case CAMP_PIT -> {
				if (s.at == null || !ru.slaviki.horror.park.Atlas.live(level, s.at)) {
					return;
				}
				PlacePiece piece = Sites.piece(level, s.at, Sites.CAMP);
				if (piece == null) {
					return;
				}
				BlockPos p1 = piece.mark("pit1"), p2 = piece.mark("pit2");
				if (p1 != null && p2 != null && !level.getBlockState(p1).canBeReplaced() && !level.getBlockState(p2).canBeReplaced()) {
					finish(level, story, s);
				}
			}
			case CAMP_FIRE -> {
				if (s.at == null || !ru.slaviki.horror.park.Atlas.live(level, s.at) || time < 13000) {
					return;
				}
				PlacePiece piece = Sites.piece(level, s.at, Sites.CAMP);
				BlockPos fire = piece == null ? s.at : piece.mark("fire");
				if (fire == null) {
					fire = s.at;
				}
				BlockState st = level.getBlockState(fire);
				boolean lit = st.getBlock() instanceof CampfireBlock && st.getValue(CampfireBlock.LIT);
				BlockPos center = fire;
				if (lit && here.stream().anyMatch(p -> p.blockPosition().distSqr(center) <= 7 * 7)) {
					s.have++;
					story.setDirty();
					if (s.have == 60) {
						Director d = Director.of(level.getServer());
						if (d != null) {
							ServerPlayer who = here.stream().min(Comparator.comparingDouble(p -> p.blockPosition().distSqr(center))).orElse(here.getFirst());
							d.rumor(who, center.getCenter(), 8);
						}
					}
					if (s.have >= s.goal) {
						finish(level, story, s);
					}
				}
			}
			case HUT_NIGHT -> {
				if (s.at == null || !ru.slaviki.horror.park.Atlas.live(level, s.at) || time < 13000) {
					return;
				}
				PlacePiece piece = Sites.piece(level, s.at, Sites.HUT);
				BlockPos room = piece == null ? s.at : piece.mark("room");
				BlockPos door = piece == null ? null : piece.mark("door");
				BlockPos center = room == null ? s.at : room;
				boolean inside = here.stream().anyMatch(p -> p.blockPosition().distSqr(center) <= 5 * 5);
				boolean shut = door == null || !level.getBlockState(door).hasProperty(net.minecraft.world.level.block.DoorBlock.OPEN)
						|| !level.getBlockState(door).getValue(net.minecraft.world.level.block.DoorBlock.OPEN);
				if (inside && shut) {
					s.have++;
					story.setDirty();
					if (s.have >= s.goal) {
						if (door != null) {
							level.playSound(null, door, SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, .8f, .9f);
							level.playSound(null, door, SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.BLOCKS, .8f, .9f);
						}
						finish(level, story, s);
					}
				} else if (s.have > 0) {
					s.have = 0;
					story.setDirty();
				}
			}
			case VILLAGE_PLATES -> {
				if (s.at == null || !ru.slaviki.horror.park.Atlas.live(level, s.at)) {
					return;
				}
				PlacePiece piece = Sites.piece(level, s.at, Sites.VILLAGE);
				if (piece == null) {
					return;
				}
				int done = 0;
				for (int i = 0; i < 5; i++) {
					BlockPos y = piece.mark("yard" + i);
					if (y == null) {
						continue;
					}
					int plates = countBlocks(level, y, 4, Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE);
					if (s.seen.contains(i) || (s.came && plates < 2)) {
						s.seen.add(i);
						done++;
					}
				}
				if (done != s.have) {
					s.have = done;
					story.setDirty();
				}
				if (s.have >= s.goal) {
					finish(level, story, s);
				}
			}
			case VILLAGE_LAMP -> {
				if (s.at == null || !ru.slaviki.horror.park.Atlas.live(level, s.at)) {
					return;
				}
				PlacePiece piece = Sites.piece(level, s.at, Sites.VILLAGE);
				BlockPos lamp = piece == null ? null : piece.mark("lamp");
				if (lamp == null) {
					replace(level, story, s, true);
					return;
				}
				boolean lit = level.getBlockState(lamp).getBlock() instanceof LanternBlock;
				if (!lit) {
					night(level, story, Shift.Sign.HUNT, null);
					finish(level, story, s, false);
				} else if (s.came && time >= 13500) {
					finish(level, story, s, true);
				}
			}
			case CRYPT_CANDLES -> {
				if (s.at == null || !ru.slaviki.horror.park.Atlas.live(level, s.at)) {
					return;
				}
				PlacePiece piece = Sites.piece(level, s.at, Sites.CRYPT);
				BlockPos grave = piece == null ? s.at : piece.mark("grave");
				if (grave == null) {
					grave = s.at;
				}
				int lit = 0;
				for (BlockPos p : BlockPos.betweenClosed(grave.offset(-5, -1, -5), grave.offset(5, 3, 5))) {
					BlockState st = level.getBlockState(p);
					if (st.getBlock() instanceof CandleBlock && st.getValue(CandleBlock.LIT)) {
						lit++;
					}
				}
				s.have = Math.min(s.goal, lit);
				if (lit >= 2) {
					story.dossier().hear(new Dossier.Place(Sites.CRYPT, s.at.getX(), s.at.getZ()));
					finish(level, story, s);
				}
			}
			case CASTLE_LAMPS -> {
				if (s.at == null || !ru.slaviki.horror.park.Atlas.live(level, s.at)) {
					return;
				}
				BlockPos tomb = story.tomb() != null ? story.tomb() : s.at;
				int count = countBlocks(level, tomb, 8, Blocks.LANTERN) + countBlocks(level, tomb, 8, Blocks.SOUL_LANTERN);
				if (!s.placed) {
					s.base = count;
					s.goal = Math.max(1, here.size());
					s.placed = true;
					story.setDirty();
				}
				s.have = Math.max(0, count - s.base);
				if (s.have >= s.goal) {
					finish(level, story, s);
				}
			}
			case TWO_HALVES -> {
				if (s.at == null) {
					return;
				}
				if (!s.placed && ru.slaviki.horror.park.Atlas.live(level, s.at)) {
					BlockPos feet = Duty.ground(level, s.at);
					if (feet != null) {
						s.at = feet;
						s.placed = true;
						level.setBlock(feet, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP), 3);
						if (level.getBlockEntity(feet) instanceof RandomizableContainerBlockEntity box) {
							box.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, StoryInit.id("chests/shift_rich")), level.random.nextLong());
						}
						story.setDirty();
					}
				}
				if (s.placed && !s.twisted) {
					s.timer++;
					if (s.timer >= 180) {
						s.twisted = true;
						int fake = s.b + (level.random.nextBoolean() ? 37 : -41);
						pending.add(new Pending(level.getGameTime() + 10, "two_halves_lie", s.at, String.valueOf(fake)));
						story.setDirty();
					}
				}
				if (s.placed && here.stream().anyMatch(p -> Math.hypot(p.getX() - s.at.getX(), p.getZ() - s.at.getZ()) < 6)) {
					finish(level, story, s);
				}
			}
			case DEAD_AIR -> {
				if (s.at == null) {
					return;
				}
				if (!s.placed && ru.slaviki.horror.park.Atlas.live(level, s.at)) {
					BlockPos feet = Duty.ground(level, s.at);
					if (feet != null) {
						s.at = feet;
						s.placed = true;
						level.setBlock(feet, StoryInit.DEAD_RADIO.defaultBlockState(), 3);
						story.setDirty();
					}
				}
				if (s.placed && ru.slaviki.horror.park.Atlas.live(level, s.at)) {
					if (!level.getBlockState(s.at).is(StoryInit.DEAD_RADIO)) {
						String name = here.getFirst().getScoreboardName();
						pending.add(new Pending(level.getGameTime() + 100, "dead_air_after", s.at, name));
						finish(level, story, s);
					} else if (level.getGameTime() % 60 == 0 && here.stream().anyMatch(p -> p.blockPosition().distSqr(s.at) < 40 * 40)) {
						level.playSound(null, s.at, StoryInit.HISS, SoundSource.BLOCKS, .7f, .9f);
					}
				}
			}
			case MONITOR -> {
				if (s.at == null || !ru.slaviki.horror.park.Atlas.live(level, s.at) || time < 13000) {
					return;
				}
				if (!(level.getBlockEntity(s.at) instanceof MonitorEntity mon)) {
					replace(level, story, s, true);
					return;
				}
				if (mon.liveCam(level) != null && here.stream().anyMatch(p -> p.blockPosition().distSqr(s.at) <= 4 * 4)) {
					s.have++;
					story.setDirty();
					if (s.have >= s.goal) {
						finish(level, story, s);
					}
				}
			}
			case HIS_TOWER -> {
				if (story.notes().contains(43)) {
					finish(level, story, s);
				}
			}
			case RINK_LIGHTS -> {
				// гирлянды могли зажечь ещё до вылазки или по одной, рукой
				if (s.at != null && ru.slaviki.horror.park.Atlas.live(level, s.at) && Park.lit(level, Sites.piece(level, s.at, Sites.RINK))) {
					finish(level, story, s);
				}
			}
			case BUS_SHEET -> {
				if (story.notes().contains(Notes.BUS_SHEET)) {
					finish(level, story, s);
				} else {
					recover(level, story, s, here, Notes.BUS_SHEET);
				}
			}
			case RELAY_ON -> {
				if (Relay.on(level)) {
					finish(level, story, s);
				}
			}
			case POST_LETTER -> {
				if (level.getServer().getPlayerList().getPlayers().stream().noneMatch(Park::holdsLetter)) {
					recover(level, story, s, here, Notes.LETTER);
				}
			}
			default -> {
			}
		}
	}

	/** Бумага пропала вместе с сундуком или сумкой: вылазка не должна зависнуть. Полторы минуты на месте - и она находится */
	private static void recover(ServerLevel level, Story story, Slot s, List<ServerPlayer> here, int note) {
		if (s.at == null) {
			return;
		}
		ServerPlayer near = here.stream().filter(p -> Math.hypot(p.getX() - s.at.getX(), p.getZ() - s.at.getZ()) < 10).findFirst().orElse(null);
		if (near != null) {
			story.setDirty();
			if (++s.timer >= 90) {
				s.timer = 0;
				story.give(near, note);
			}
		}
	}

	private static int countBlocks(ServerLevel level, BlockPos center, int r, net.minecraft.world.level.block.Block block) {
		int c = 0;
		for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -3, -r), center.offset(r, 3, r))) {
			if (level.getBlockState(p).is(block)) {
				c++;
			}
		}
		return c;
	}

	private void replace(ServerLevel level, Story story, Slot s, boolean sayGone) {
		// о деле, которого никто не видел на экране, говорить незачем
		if (sayGone && story.shown.containsValue(Goals.id(s))) {
			level.players().forEach(p -> p.displayClientMessage(Component.translatable("message.slaviki_story.outing.replaced"), false));
		}
		if (s == far) {
			far = null;
		} else if (s == near) {
			near = null;
		}
		story.setDirty();
	}

	private void finish(ServerLevel level, Story story, Slot s) {
		finish(level, story, s, false);
	}

	private void finish(ServerLevel level, Story story, Slot s, boolean altMessage) {
		Outing o = s.outing;
		String msgKey = o.id() + (altMessage ? "_left" : s.again && hasAgain(o) ? "_again" : "");
		if (s == far) {
			far = null;
		} else if (s == near) {
			near = null;
		}
		doneToday++;
		story.setDirty();
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			player.displayClientMessage(Component.translatable("message.slaviki_story.outing." + msgKey), false);
			player.playNotifySound(StoryInit.PENCIL, SoundSource.PLAYERS, .7f, 1);
			reward(player, o, altMessage);
		}
		if (o.note >= 0) {
			story.give(level, o.note);
		}
	}

	private static boolean hasAgain(Outing o) {
		return o == Outing.WELL_LIGHT || o == Outing.CAMP_PIT;
	}

	private static void reward(ServerPlayer player, Outing o, boolean alt) {
		switch (o) {
			case WELL_LIGHT -> {
				give(player, Reward.battery(), 2);
				give(player, ru.slaviki.horror.signal.Signals.FLARE, 1);
			}
			case CAMP_PIT -> {
				give(player, Items.COOKED_BEEF, 3);
				give(player, StoryInit.FUSE, 1);
			}
			case ZIP_RIDE -> {
				give(player, StoryInit.ZIP_ROPE, 1);
				give(player, StoryInit.ZIP_POST.asItem(), 2);
			}
			case ZIP_RIG -> {
				give(player, ru.slaviki.horror.gear.Harness.ITEM, 1);
				give(player, StoryInit.WAYMARK.asItem(), 4);
			}
			case SCRATCHED -> {
				give(player, ru.slaviki.horror.signal.Signals.FLARE, 2);
				give(player, StoryInit.WAYMARK.asItem(), 2);
			}
			case CAMP_FIRE -> {
				give(player, Items.COOKED_BEEF, 3);
				give(player, Reward.battery(), 2);
			}
			case HUT_NIGHT -> {
				give(player, StoryInit.COIL, 1);
				give(player, StoryInit.LAMP, 1);
			}
			case VILLAGE_PLATES -> {
				give(player, Items.GOLDEN_CARROT, 3);
				give(player, StoryInit.FUSE, 1);
			}
			case CRYPT_CANDLES, HIS_TOWER -> {
				give(player, Reward.battery(), 3);
				if (o == Outing.HIS_TOWER) {
					give(player, StoryInit.ZIP_ROPE, 1);
				}
			}
			case VILLAGE_LAMP -> {
				if (alt) {
					give(player, Items.BREAD, 4);
				} else {
					give(player, ru.slaviki.horror.signal.Signals.FLARE, 2);
					give(player, Items.GOLDEN_APPLE, 1);
				}
			}
			case CASTLE_LAMPS -> {
				give(player, ru.slaviki.horror.signal.Signals.FLARE, 2);
				give(player, Items.GOLDEN_CARROT, 2);
			}
			case MONITOR -> give(player, Reward.battery(), 3);
			case DEAD_AIR -> {
				give(player, StoryInit.LAMP, 1);
				give(player, Reward.battery(), 2);
			}
			case ECHO_LINE -> {
				give(player, StoryInit.FUSE, 1);
				give(player, StoryInit.COIL, 1);
			}
			case RINK_LIGHTS -> {
				give(player, Items.COOKIE, 4);
				give(player, Reward.battery(), 1);
			}
			case BUS_SHEET -> {
				give(player, Reward.battery(), 2);
				give(player, StoryInit.WAYMARK.asItem(), 2);
			}
			case RELAY_ON -> {
				give(player, Reward.battery(), 2);
				give(player, StoryInit.COIL, 1);
			}
			case POST_LETTER -> {
				give(player, Items.GOLDEN_APPLE, 1);
				give(player, Items.COOKIE, 4);
			}
			default -> give(player, Reward.battery(), 2);
		}
	}

	private static void give(ServerPlayer player, net.minecraft.world.item.Item item, int count) {
		ItemStack stack = new ItemStack(item, count);
		if (!player.addItem(stack)) {
			player.drop(stack, false);
		}
	}

	/** Не чаще раза в день и только если сегодня не было сообщения смены */
	void night(ServerLevel level, Story story, Shift.Sign sign, UUID about) {
		long day = Story.day(level);
		if (nightSignDay == day || story.shift().anyToday(day)) {
			return;
		}
		nightSignDay = day;
		story.setDirty();
		Shift.SIGN.invoker().heard(level, sign, about);
	}

	// ---------- хуки из мира ----------

	public void wellLit(ServerLevel level, Story story, BlockPos pos) {
		if (far != null && far.outing == Outing.WELL_LIGHT) {
			int n = level.players().size() + 1;
			pending.add(new Pending(level.getGameTime() + 20, "well_knock", pos, String.valueOf(n)));
			finish(level, story, far);
		}
	}

	public void zipArrived(ServerLevel level, Story story, ServerPlayer rider) {
		if (far != null && far.outing == Outing.ZIP_RIDE) {
			pending.add(new Pending(level.getGameTime() + 60, "zip_clink", rider.blockPosition(), ""));
			finish(level, story, far);
		}
	}

	public void zipRigged(ServerLevel level, Story story) {
		if (near != null && near.outing == Outing.ZIP_RIG) {
			finish(level, story, near);
		}
	}

	public void scratched(ServerLevel level, Story story, ParkMap.Mark mark) {
		if (far != null && far.outing == Outing.SCRATCHED) {
			finish(level, story, far);
		}
	}

	public void rinkLit(ServerLevel level, Story story) {
		if (far != null && far.outing == Outing.RINK_LIGHTS) {
			finish(level, story, far);
		}
	}

	/** Письмо положили под ёлку. true - вылазка этого ждала */
	public boolean letterLaid(ServerLevel level, Story story) {
		if (far == null || far.outing != Outing.POST_LETTER) {
			return false;
		}
		finish(level, story, far);
		return true;
	}

	public void wrote(ServerLevel level, Story story, Towers.Tower tower, String text) {
		if (near != null && near.outing == Outing.ECHO_LINE && tower != null) {
			if (near.seen.add(tower.id)) {
				near.have = near.seen.size();
				story.setDirty();
				if (near.have >= near.goal) {
					pending.add(new Pending(level.getGameTime() + 1200, "echo_line", tower.at(), text));
					finish(level, story, near);
				}
			}
		}
	}

	// ---------- вид для журнала (строго без побочных эффектов!) ----------

	CompoundTag view(ServerLevel level, Story story, ServerPlayer reader) {
		CompoundTag tag = new CompoundTag();
		long day = Story.day(level);
		tag.putInt("Done", doneToday(day));
		tag.putInt("Cap", CAP);
		if (far != null) {
			tag.put("Far", slotView(level, far, reader));
		}
		if (near != null) {
			tag.put("Near", slotView(level, near, reader));
		}
		return tag;
	}

	static CompoundTag slotView(ServerLevel level, Slot s, ServerPlayer reader) {
		CompoundTag t = new CompoundTag();
		t.putString("Id", s.outing.id());
		t.putInt("Have", s.have);
		t.putInt("Goal", s.goal);
		if (s.outing.site != null && s.outing != Outing.HIS_TOWER) {
			t.putString("Site", s.outing.site);
		}
		if (s.outing == Outing.TWO_HALVES) {
			List<ServerPlayer> online = level.getServer().getPlayerList().getPlayers();
			if (reader == null || online.size() <= 1) {
				t.putBoolean("HalfBoth", true);
				t.putInt("X", s.a);
				t.putInt("Z", s.b);
			} else {
				int idx = online.indexOf(reader);
				if (idx < 0 || idx % 2 == 0) {
					t.putString("Half", "x");
					t.putInt("Val", s.a);
				} else {
					t.putString("Half", "z");
					t.putInt("Val", s.b);
				}
			}
			return t;
		}
		if (reader != null && s.at != null) {
			double dist = Math.hypot(reader.getX() - s.at.getX(), reader.getZ() - s.at.getZ());
			if (s.outing == Outing.HIS_TOWER) {
				t.putInt("Way", Sites.way(reader.blockPosition(), s.at));
			} else if (s.outing == Outing.DEAD_AIR && dist < 40) {
				t.putBoolean("NearEar", true);
			} else {
				t.putInt("Way", Sites.way(reader.blockPosition(), s.at));
				t.putInt("Far", Math.max(5, (int) Math.round(dist / 5) * 5));
				t.putInt("X", s.at.getX());
				t.putInt("Z", s.at.getZ());
			}
		}
		return t;
	}

	// ---------- сохранение ----------

	CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		if (far != null) {
			tag.put("Far", far.save());
		}
		if (near != null) {
			tag.put("Near", near.save());
		}
		tag.putLong("DoneDay", doneDay);
		tag.putInt("DoneToday", doneToday);
		tag.putLong("NightSignDay", nightSignDay);
		CompoundTag used = new CompoundTag();
		lastUsed.forEach(used::putLong);
		tag.put("LastUsed", used);
		return tag;
	}

	void load(CompoundTag tag) {
		far = tag.contains("Far", Tag.TAG_COMPOUND) ? Slot.load(tag.getCompound("Far")) : null;
		near = tag.contains("Near", Tag.TAG_COMPOUND) ? Slot.load(tag.getCompound("Near")) : null;
		doneDay = tag.contains("DoneDay") ? tag.getLong("DoneDay") : -1;
		doneToday = tag.getInt("DoneToday");
		nightSignDay = tag.contains("NightSignDay") ? tag.getLong("NightSignDay") : -1;
		lastUsed.clear();
		CompoundTag used = tag.getCompound("LastUsed");
		for (String k : used.getAllKeys()) {
			lastUsed.put(k, used.getLong(k));
		}
	}
}
