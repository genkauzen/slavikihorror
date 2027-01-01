package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.gear.Snowshoes;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.story.Generator;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.StoryTestAccess;
import ru.slaviki.horror.story.Towers;
import ru.slaviki.horror.story.Vigil;
import ru.slaviki.horror.story.build.PlacePiece;
import ru.slaviki.horror.voice.Radios;
import ru.slaviki.tests.story.BuildChecks;

/** Место за столом: второй щелчок, сухая вахта, вопрос Гущина. Состояние одно на мир, поэтому каждый тест идёт отдельной партией. */
public class VigilTests implements FabricGameTest {
	private static final int DAY = 24000, EVENING = 11300;

	@SuppressWarnings("removal")
	private static ServerPlayer person(GameTestHelper test, Vec3 at) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.moveTo(at.x, at.y, at.z);
		return player;
	}

	/** Убирает за собой и при провале: чужие тесты считают людей и дни */
	private static void clean(ServerLevel level, long time, ServerPlayer... players) {
		Director.of(level.getServer()).dismiss();
		for (ServerPlayer player : players) {
			ServerPlayer now = level.getServer().getPlayerList().getPlayer(player.getUUID());
			if (now != null) {
				level.getServer().getPlayerList().remove(now);
			}
		}
		level.getDataStorage().set("slaviki_story", new Story());
		level.getDataStorage().set("slaviki_vigil", new Vigil());
		level.getDataStorage().set("slaviki_story_towers", new Towers());
		level.setDayTime(time);
	}

	private static String text(ServerPlayer reader) {
		var log = Story.of(reader.serverLevel()).shift().view(reader).getList("Log", 10);
		return log.isEmpty() ? "" : log.getCompound(log.size() - 1).getString("Text");
	}

	/** Первые два сообщения и первый акт не тронуты, ложь в четвёртый раз подряд не приходит, между сценами сутки */
	@GameTest(template = EMPTY_STRUCTURE, batch = "vigil_early")
	public void notBeforeTime(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		long time = level.getDayTime();
		try {
			level.setDayTime(DAY * 8L + EVENING);
			StoryTestAccess.vigil(level, Vigil.Step.COUNT);
			Story.of(level).setAct(level, 1);
			test.assertTrue(StoryTestAccess.letter(level, 1) == -1, "спросил в первом акте");
			Story.of(level).setAct(level, 2);
			test.assertTrue(StoryTestAccess.letter(level, -3) == -1, "четвёртая ложь подряд");
			CompoundTag tag = new CompoundTag();
			test.assertTrue(StoryTestAccess.vigil(level, tag).step() == Vigil.Step.CLICK, "старый мир начинает не с начала");
			tag.putString("Step", "НЕТ_ТАКОЙ");
			test.assertTrue(StoryTestAccess.vigil(level, tag).step() == Vigil.Step.CLICK, "незнакомая ступень");
			test.assertTrue(StoryTestAccess.letter(level, 1) == 0, "не спросил в срок");
			test.assertTrue(StoryTestAccess.letter(level, 1) == -1, "спросил дважды за вечер");
			level.setDayTime(DAY * 9L + EVENING);
			StoryTestAccess.vigil(level, Vigil.Step.CLICK);
			test.assertTrue(StoryTestAccess.letter(level, 1) == -1, "спросил раньше щелчка");
			// новая история: третьего сообщения ещё не было
			level.getDataStorage().set("slaviki_story", new Story());
			Story.of(level).setAct(level, 2);
			CompoundTag count = new CompoundTag();
			count.putString("Step", "COUNT");
			count.putLong("At", -1);
			level.getDataStorage().set("slaviki_vigil", StoryTestAccess.vigil(level, count));
			test.assertTrue(StoryTestAccess.letter(level, 1) == -1, "спросил раньше третьего сообщения");
		} finally {
			clean(level, time);
		}
		test.succeed();
	}

	/** Узнали по «ты»: он стоит снаружи, награда как за любое разоблачение, история закончена */
	@GameTest(template = EMPTY_STRUCTURE, batch = "vigil_exposed")
	public void exposedStaysOutside(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		long time = level.getDayTime();
		ServerPlayer a = person(test, test.absoluteVec(new Vec3(2, 2, 2))), b = person(test, test.absoluteVec(new Vec3(4, 2, 2)));
		List<Shift.Sign> signs = new ArrayList<>();
		Shift.SIGN.register((where, sign, about) -> signs.add(sign));
		try {
			a.getInventory().add(new ItemStack(Radios.RADIO));
			level.setDayTime(DAY * 8L + EVENING);
			StoryTestAccess.vigil(level, Vigil.Step.COUNT);
			StoryTestAccess.evening(level);
			test.assertTrue(text(a).equals("1.count.0.b") && text(b).equals("1.count.0.b"), "вопрос: " + text(a));
			CompoundTag saved = StoryTestAccess.saved(level);
			test.assertTrue(saved.getString("Kind").equals("CALM") && saved.getString("Kind2").equals("COUNT"), "1.0 на этом упадёт: " + saved);
			StoryTestAccess.again(level);
			test.assertTrue(text(a).equals("1.count.0.b"), "после загрузки другое: " + text(a));
			CompoundTag before = StoryTestAccess.shift(level);
			test.assertTrue(before.getInt("Count") == 4 && before.getInt("Streak") == -1, "счёт лжи: " + before);
			test.assertTrue(Story.of(level).shift().answer(a, Shift.REFUSED), "не принял ответ");
			Vigil vigil = StoryTestAccess.again(level);
			test.assertTrue(vigil.over() && vigil.end() == Vigil.End.EXPOSED && signs.getLast() == Shift.Sign.EXPOSED, vigil.step() + " " + vigil.end() + " " + signs);
			CompoundTag after = StoryTestAccess.shift(level);
			test.assertTrue(after.getBoolean("RichNext") && java.util.Arrays.stream(after.getIntArray("Blamed")).sum() == 0, "награда или вина: " + after);
			level.setDayTime(DAY * 9L + 1000);
			test.assertTrue(!StoryTestAccess.guest(level) && !StoryTestAccess.speaks(level), "за столом кто-то есть");
		} finally {
			clean(level, time, a, b);
		}
		test.succeed();
	}

	/** Поверили: никто не умер, утром на одного больше, вечером можно исправить, наутро снова сколько было */
	@GameTest(template = EMPTY_STRUCTURE, batch = "vigil_seated")
	public void believedThenMended(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		long time = level.getDayTime();
		BlockPos desk = test.absolutePos(new BlockPos(2, 2, 2));
		ServerPlayer a = person(test, desk.south().getCenter()), b = person(test, desk.south().east().getCenter());
		List<Shift.Sign> signs = new ArrayList<>();
		Shift.SIGN.register((where, sign, about) -> signs.add(sign));
		try {
			level.getDataStorage().set("slaviki_story_towers", new Towers());
			level.setBlock(desk, StoryInit.TERMINAL.defaultBlockState(), 3);
			Towers.Tower tower = Towers.of(level).byDevice(desk);
			tower.reserve = Towers.RESERVE;
			a.getInventory().add(new ItemStack(Radios.RADIO));
			level.setDayTime(DAY * 8L + EVENING);
			StoryTestAccess.vigil(level, Vigil.Step.COUNT);
			int helpers = Story.of(level).shift().helpers();
			StoryTestAccess.evening(level);
			test.assertTrue(Story.of(level).shift().answer(a, Shift.TOOK), "не принял ответ");
			Vigil vigil = StoryTestAccess.again(level);
			test.assertTrue(vigil.step() == Vigil.Step.SEATED && signs.getLast() == Shift.Sign.CALM, vigil.step() + " " + signs);
			test.assertTrue(!StoryTestAccess.guest(level), "сел за стол в тот же вечер");
			level.setDayTime(DAY * 9L + 500);
			tower.reserve = Towers.RESERVE;
			int people = (int) level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).count();
			StoryTestAccess.second(level);
			test.assertTrue(StoryTestAccess.guest(level) && StoryTestAccess.speaks(level), "в сводке его нет");
			test.assertTrue(tower.tape.getLast().text().equals("#roll " + (people + 1)), "лента: " + tower.tape);
			List<ItemEntity> sheets = level.getEntitiesOfClass(ItemEntity.class, new AABB(desk).inflate(4), e -> "seat".equals(e.getItem().get(StoryInit.NOTE_PLACE)));
			test.assertTrue(sheets.size() == 1, "листов ведомости " + sheets.size());
			sheets.forEach(ItemEntity::discard);
			test.assertTrue(Story.of(level).nextNote(a, "seat") == 51, "не та записка");
			StoryTestAccess.again(level);
			StoryTestAccess.second(level);
			test.assertTrue(tower.tape.stream().filter(l -> l.text().startsWith("#roll")).count() == 1, "напечатал дважды");

			level.setDayTime(DAY * 9L + EVENING);
			tower.reserve = Towers.RESERVE;
			StoryTestAccess.evening(level);
			test.assertTrue(text(a).equals("1.count.1.b"), "второй вопрос: " + text(a));
			test.assertTrue(Story.of(level).shift().answer(a, Shift.REFUSED), "не дал исправить");
			vigil = StoryTestAccess.again(level);
			test.assertTrue(vigil.end() == Vigil.End.MENDED && !StoryTestAccess.guest(level), "остался за столом: " + vigil.end());
			level.setDayTime(DAY * 10L + 500);
			tower.reserve = Towers.RESERVE;
			StoryTestAccess.second(level);
			test.assertTrue(tower.tape.getLast().text().equals("#roll " + people), "лента после: " + tower.tape);
			test.assertTrue(a.isAlive() && b.isAlive() && Story.of(level).shift().helpers() == helpers && Story.of(level).act() == 2, "задело людей или сюжет");
			level.setDayTime(DAY * 11L + EVENING);
			test.assertTrue(StoryTestAccess.letter(level, 1) == -1, "спросил после конца");
		} finally {
			level.setBlock(desk, Blocks.AIR.defaultBlockState(), 3);
			clean(level, time, a, b);
		}
		test.succeed();
	}

	/** Не отвечают: спросит ещё раз и отстанет, обычный эфир продолжается */
	@GameTest(template = EMPTY_STRUCTURE, batch = "vigil_silent")
	public void silenceEndsQuietly(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		long time = level.getDayTime();
		ServerPlayer a = person(test, test.absoluteVec(new Vec3(2, 2, 2)));
		try {
			StoryTestAccess.vigil(level, Vigil.Step.COUNT);
			int asked = 0;
			for (int day = 8; day < 18; day++) {
				level.setDayTime(DAY * (long) day + EVENING);
				StoryTestAccess.evening(level);
				asked += text(a).startsWith("1.count") && StoryTestAccess.saved(level).getLong("Day") == day + 1 ? 1 : 0;
				StoryTestAccess.again(level);
			}
			Vigil vigil = Vigil.of(level.getServer());
			test.assertTrue(asked == 2 && vigil.end() == Vigil.End.LOST, "спросил " + asked + ", конец " + vigil.end());
			test.assertTrue(!text(a).startsWith("1.count") && StoryTestAccess.shift(level).getInt("Count") > 6, "эфир замолчал: " + text(a));

			// сел за стол, и больше ему не отвечают: три вечера, и место остыло
			StoryTestAccess.vigil(level, Vigil.Step.COUNT);
			a.getInventory().add(new ItemStack(Radios.RADIO));
			level.setDayTime(DAY * 20L + EVENING);
			StoryTestAccess.evening(level);
			test.assertTrue(Story.of(level).shift().answer(a, Shift.TOOK), "не принял ответ");
			for (int day = 21; day < 34; day++) {
				level.setDayTime(DAY * (long) day + EVENING);
				StoryTestAccess.evening(level);
			}
			test.assertTrue(Vigil.of(level.getServer()).end() == Vigil.End.LOST && !StoryTestAccess.guest(level), "сидит до сих пор");
		} finally {
			clean(level, time, a);
		}
		test.succeed();
	}

	/** Листы лежат каждый на своём месте, пока история идёт, а потом вместе со всеми */
	@GameTest(template = EMPTY_STRUCTURE)
	public void sheetsKeepTheirPlace(GameTestHelper test) {
		test.assertTrue(StoryTestAccess.note(Set.of(), "click", false) == 49 && StoryTestAccess.note(Set.of(), "fork", false) == 50
				&& StoryTestAccess.note(Set.of(), "seat", false) == 51, "номера листов");
		List<Integer> old = java.util.stream.IntStream.range(0, 49).boxed().toList();
		test.assertTrue(StoryTestAccess.note(old, "well", false) == 52, "до конца истории доступен лист отрога");
		List<Integer> complete = new java.util.ArrayList<>(old);
		complete.add(52);
		test.assertTrue(StoryTestAccess.note(complete, "well", false) == -1 && StoryTestAccess.note(complete, "well", true) == 49, "пропущенный лист не найти или найти раньше времени");
		test.succeed();
	}

	/** Развилка - три хода; коридор, поворот и зал не в счёт */
	@GameTest(template = EMPTY_STRUCTURE, batch = "vigil_fork")
	public void forkIsThreeWays(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos o = new BlockPos(5200, 40, 5200);
		boolean[] seen = new boolean[4];
		for (int kind = 0; kind < 4; kind++) {
			for (BlockPos pos : BlockPos.betweenClosed(o.offset(-10, -2, -10), o.offset(10, 5, 10))) {
				level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
			}
			Direction[] ways = kind == 0 ? new Direction[]{Direction.NORTH, Direction.EAST, Direction.WEST} : kind == 1 ? new Direction[]{Direction.EAST, Direction.WEST}
					: kind == 2 ? new Direction[]{Direction.NORTH, Direction.EAST} : new Direction[0];
			for (Direction way : ways) {
				for (int i = 0; i < 9; i++) {
					level.setBlock(o.relative(way, i), Blocks.AIR.defaultBlockState(), 2);
					level.setBlock(o.relative(way, i).above(), Blocks.AIR.defaultBlockState(), 2);
				}
			}
			if (kind == 3) {
				for (BlockPos pos : BlockPos.betweenClosed(o.offset(-8, 0, -8), o.offset(8, 2, 8))) {
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
				}
			}
			seen[kind] = StoryTestAccess.forks(level, o);
		}
		test.assertTrue(seen[0] && !seen[1] && !seen[2] && !seen[3], "развилка/коридор/поворот/зал: " + java.util.Arrays.toString(seen));
		test.succeed();
	}

	// ---------- вышка ----------

	/** Вышка под током, двое внутри, люк открыт */
	private static final class Lookout {
		final GameTestHelper test;
		final ServerLevel level;
		final PlacePiece piece;
		final BlockPos room, door;
		final Towers.Tower tower;
		final long time;
		final ServerPlayer a, b;

		Lookout(GameTestHelper test, int kind) {
			this.test = test;
			level = test.getLevel();
			time = level.getDayTime();
			level.getDataStorage().set("slaviki_story_towers", new Towers());
			piece = BuildChecks.tower(level, kind, 24);
			room = piece.origin.above(25);
			door = piece.origin.offset(-4, 25, 1);
			chunks(true);
			a = person(test, Vec3.atBottomCenterOf(room.offset(2, 0, 1)));
			b = person(test, Vec3.atBottomCenterOf(room.offset(1, 0, 2)));
			for (String mark : new String[]{"generator", "terminal", "radio", "fuse", "switch"}) {
				net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.invoker().onLoad(level.getBlockEntity(piece.mark(mark)), level);
			}
			tower = Towers.of(level).byDevice(piece.mark("terminal"));
			BlockPos machine = piece.mark("generator");
			for (var part : List.of(StoryInit.COIL, StoryInit.LAMP, StoryInit.FUSE)) {
				Generator.insert(a, machine, new ItemStack(part));
			}
			Generator.insert(a, machine, new ItemStack(Items.COAL, 8));
			Generator.crank(a, machine);
			look(a, 180);
			look(b, -90);
		}

		static void look(ServerPlayer who, float yaw) {
			who.setYRot(yaw);
			who.setYHeadRot(yaw);
		}

		private void chunks(boolean on) {
			for (int x = piece.origin.getX() - 64 >> 4; x <= piece.origin.getX() + 64 >> 4; x++) {
				for (int z = piece.origin.getZ() - 64 >> 4; z <= piece.origin.getZ() + 64 >> 4; z++) {
					level.setChunkForced(x, z, on);
					if (on) {
						level.getChunk(x, z);
					}
				}
			}
		}

		void hatch(boolean open) {
			for (int z = 0; z <= 2; z++) {
				BlockPos at = piece.origin.offset(-6, 24, z);
				if (level.getBlockState(at).getBlock() instanceof HatchBlock) {
					level.setBlock(at, level.getBlockState(at).setValue(TrapDoorBlock.OPEN, open), 3);
				}
			}
		}

		House house() {
			return Director.of(level.getServer()).look(a);
		}

		SecondClickAct plan() {
			return SecondClickAct.plan(new Stage(level, a, house(), 2, 0, false, new Memory.Person()));
		}

		void end() {
			chunks(false);
			clean(level, time, a, b);
		}

		void check(boolean good, String what) {
			if (!good) {
				Intruder me = Director.of(level.getServer()).body();
				String about = me == null ? "тела нет" : "тело " + me.position().subtract(Vec3.atLowerCornerOf(room)) + (me.act() instanceof SecondClickAct act ? " " + act.state() : "");
				end();
				test.fail(what + "; " + about);
			}
		}
	}

	/** Поднялся, открыл и закрыл дверь ровно один раз, людей в комнате не тронул; утром это знает терминал */
	@GameTest(template = EMPTY_STRUCTURE, batch = "vigil_click", timeoutTicks = 3200)
	public void doorClicksTwice(GameTestHelper test) {
		clicks(test, 0);
	}

	/** Косяк, за которым встанет, случаен: второй раз на другой вышке */
	@GameTest(template = EMPTY_STRUCTURE, batch = "vigil_click2", timeoutTicks = 3200)
	public void doorClicksTwiceAgain(GameTestHelper test) {
		clicks(test, 2);
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "vigil_click3", timeoutTicks = 3200)
	public void doorClicksTwiceOnceMore(GameTestHelper test) {
		clicks(test, 1);
	}

	private static void clicks(GameTestHelper test, int kind) {
		Lookout s = new Lookout(test, kind);
		s.hatch(true);
		var leaf = s.level.getBlockState(s.door);
		s.check(leaf.getBlock() instanceof DoorBlock, "у вышки нет двери");
		s.level.setDayTime(DAY * 8L + 14000);
		StoryTestAccess.vigil(s.level, Vigil.Step.CLICK);
		int[] swings = {0};
		boolean[] was = {false, false};
		Vec3[] nearest = {null};
		int[] ticks = {0};
		boolean[] done = {false};
		java.util.LinkedHashMap<String, String> trail = new java.util.LinkedHashMap<>();     // шаг и чем он кончился: по ним видно, где затея сорвалась
		test.onEachTick(() -> {
			if (done[0]) {
				return;
			}
			int tick = ticks[0]++;
			s.level.setDayTime(DAY * 8L + 14000 + tick);
			Intruder me = Director.of(s.level.getServer()).body();
			if (tick == 5) {
				s.b.moveTo(s.piece.origin.getX() + 24.5, s.piece.origin.getY(), s.piece.origin.getZ() + .5);
			}
			if (tick == 60) {
				s.check(me == null, "вышел, а вернулись не все");
				s.b.moveTo(s.room.getX() + 1.5, s.room.getY(), s.room.getZ() + 2.5);
			}
			if (!was[1]) {
				// дальше решает сама история: все дома, дверь закрыта
				was[1] = me != null && me.act() instanceof SecondClickAct;
				s.check(was[1] || tick < 1200, "группа вернулась, а он не идёт: " + (s.plan() == null ? "нет места" : "место есть"));
				return;
			}
			if (me != null && me.act() instanceof SecondClickAct act) {
				trail.merge(act.state().split(" ")[0], " " + act.state().split(" ")[1] + ":" + me.blockPosition().subtract(s.door).toShortString() + act.why(), (old, now) -> tick % 20 == 0 || !act.why().isEmpty() ? old + now : old);
			}
			boolean open = s.level.getBlockState(s.door).getValue(DoorBlock.OPEN);
			if (open != was[0]) {
				was[0] = open;
				swings[0]++;
				nearest[0] = me == null ? null : me.position();
				s.check(nearest[0] != null && nearest[0].distanceTo(Vec3.atCenterOf(s.door)) < 3.2, "дверь ходит сама");
				s.check(!s.house().contains(me.blockPosition()), "он в комнате");
			}
			if (was[1] && me == null || tick > 3000) {
				done[0] = true;
				s.check(tick < 2600, "не смог уйти");
				Vigil vigil = Vigil.of(s.level.getServer());
				s.check(swings[0] == 2 && vigil.step() == Vigil.Step.DRY, "дверь ходила " + swings[0] + ", ступень " + vigil.step() + ", было " + trail);
				s.check(s.a.getHealth() == s.a.getMaxHealth() && s.b.getHealth() == s.b.getMaxHealth(), "кого-то задел");
				StoryTestAccess.again(s.level);
				s.level.setDayTime(DAY * 8L + 23300);
				s.tower.reserve = Towers.RESERVE;
				StoryTestAccess.second(s.level);
				String line = s.tower.tape.stream().map(Towers.Line::text).filter(t -> t.startsWith("#click")).findFirst().orElse("");
				s.check(line.matches("#click_2 2[0-3]:[0-5][0-9]"), "лента: " + s.tower.tape);
				List<ItemEntity> sheets = s.level.getEntitiesOfClass(ItemEntity.class, new AABB(s.room).inflate(8), e -> "click".equals(e.getItem().get(StoryInit.NOTE_PLACE)) && e.tickCount < 5);
				s.check(sheets.size() == 1, "листов " + sheets.size());
				sheets.forEach(ItemEntity::discard);
				s.end();
				test.succeed();
			}
		});
	}

	/** Нет двери, люк закрыт, кто-то на мостике, дверь настежь: сцены нет, и ничего не достроено */
	@GameTest(template = EMPTY_STRUCTURE, batch = "vigil_no_door", timeoutTicks = 200)
	public void waitsForTheRightEvening(GameTestHelper test) {
		Lookout s = new Lookout(test, 1);
		test.runAfterDelay(20, () -> {
			s.check(s.plan() != null, "при всех условиях сцены нет");
			s.hatch(false);
			s.check(s.plan() == null, "люк закрыт, а он идёт");
			s.hatch(true);
			s.b.moveTo(s.room.getX() - 4.5, s.room.getY(), s.room.getZ() - 3.5);
			s.check(s.plan() == null, "человек на мостике, а он идёт");
			s.b.moveTo(s.room.getX() + 1.5, s.room.getY(), s.room.getZ() + 2.5);
			var leaf = s.level.getBlockState(s.door);
			((DoorBlock) leaf.getBlock()).setOpen(null, s.level, leaf, s.door, true);
			s.check(s.plan() == null, "дверь и так открыта");
			s.level.setBlock(s.door.above(), Blocks.AIR.defaultBlockState(), 2 | 16);
			s.level.setBlock(s.door, Blocks.AIR.defaultBlockState(), 2 | 16);
			s.check(s.plan() == null && s.level.getBlockState(s.door).isAir(), "двери нет");
			s.end();
			test.succeed();
		});
	}

	/** Самописец: мостик за северной стеной - снаружи, южный угол комнаты - внутри */
	@GameTest(template = EMPTY_STRUCTURE, batch = "vigil_tape", timeoutTicks = 200)
	public void recorderKnowsTheWalls(GameTestHelper test) {
		Lookout s = new Lookout(test, 2);
		test.runAfterDelay(20, () -> {
			Intruder body = IntruderInit.TYPE.create(s.level);
			s.b.moveTo(s.room.getX() + 2.5, s.room.getY(), s.room.getZ() + 3.4);
			body.moveTo(s.room.getX() + 1.5, s.room.getY(), s.room.getZ() - 4.7);
			String north = Recorder.word(s.level, s.tower, body);
			body.moveTo(s.room.getX() - 2.5, s.room.getY(), s.room.getZ() + 2.5);
			String inside = Recorder.word(s.level, s.tower, body);
			s.b.moveTo(s.room.getX() + 5.5, s.room.getY(), s.room.getZ() + .5);
			body.moveTo(s.room.getX() - 5, s.room.getY(), s.room.getZ() - 2.5);
			String apart = Recorder.word(s.level, s.tower, body);
			int people = Recorder.people(s.level, s.tower);
			s.check("steps_n".equals(north), "на северном мостике: " + north);
			s.check("cabin_3".equals(inside), "в южной части комнаты: " + inside);
			s.check(apart == null && people == 1, "человек на мостике, а «все внутри»: " + apart + ", в кабине " + people);
			s.end();
			test.succeed();
		});
	}

	// ---------- снаружи ----------

	/** За замыкающим идёт двойник без следов; в снегоступах снег не улика */
	@GameTest(template = EMPTY_STRUCTURE, batch = "vigil_dry", timeoutTicks = 900)
	public void oneChainOfTracks(GameTestHelper test) {
		DoubleTests.Yard yard = new DoubleTests.Yard(test, 420);
		for (BlockPos pos : BlockPos.betweenClosed(yard.o, yard.o.offset(48, 0, 48))) {
			yard.level.setBlock(pos, Blocks.SNOW_BLOCK.defaultBlockState(), 2);
		}
		Memory.of(yard.level).person(yard.friend).manner.watched = 1000000;
		boolean[] begun = {false};
		for (int wait = 140; wait <= 300; wait += 40) {
			boolean over = wait == 300;
			yard.later(wait, () -> {
				if (begun[0]) {
					return;
				}
				DryWatch.Clue snow = DryWatch.clue(yard.level, yard.target);
				yard.friend.setItemSlot(EquipmentSlot.FEET, new ItemStack(Snowshoes.ITEM));
				DryWatch.Clue shoes = DryWatch.clue(yard.level, yard.target);
				yard.friend.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
				yard.check(snow == DryWatch.Clue.TRACKS || !over, "по снегу не прочесть: " + snow);
				yard.check(shoes != DryWatch.Clue.TRACKS, "снегоступы, а верит следам");
				String problem = DryWatch.follow(yard.level, yard.target);
				yard.check(problem == null || !over, "не пошёл: " + problem);
				if (problem == null) {
					begun[0] = true;
					yard.check(yard.body().traceless && DryWatch.walks(yard.level), "оставит следы");
				}
			});
		}
		int[] met = {-1};
		yard.each(() -> {
			yard.sounds(yard.target);
			if (begun[0] && met[0] < 0 && DryWatch.beside(yard.level, yard.target.getUUID())) {
				met[0] = 1;
				yard.end();
				test.succeed();
			}
		});
	}

	/** Повторы для приёмки, см. DoubleTests.repeats */
	@net.minecraft.gametest.framework.GameTestGenerator
	public java.util.Collection<net.minecraft.gametest.framework.TestFunction> repeats() {
		return DoubleTests.times("vigiltests.repeat.outcast", 1500, this::outcastKeepsAway);
	}

	/** Не приняли: встал в стороне, ближе не подходит; пошли к нему - уходит */
	@GameTest(template = EMPTY_STRUCTURE, batch = "vigil_outcast", timeoutTicks = 1500)
	public void outcastKeepsAway(GameTestHelper test) {
		DoubleTests.Yard yard = new DoubleTests.Yard(test, 421);
		yard.later(5, () -> {
			yard.place(yard.target, 8, 24, -90);
			yard.place(yard.friend, 6, 22, -90);
		});
		int[] stood = {0};
		boolean[] came = {false, false};
		yard.each(() -> {
			Intruder me = yard.body();
			if (!came[0]) {
				if (yard.level.getGameTime() % 20 != 0) {
					return;
				}
				// Проверяем дистанцию и отступление с места наблюдения, без случайного обхода стены.
				var act = OutcastAct.plan(Stage.of(yard.level, yard.target, null, false));
				if (act != null && Director.of(yard.level.getServer()).enter(act, act.stage(), false) == null) {
					came[0] = true;
				}
				return;
			}
			if (me == null && stood[0] == 0) {
				came[0] = false;        // спугнули по дороге: история пошлёт его ещё раз
				return;
			}
			if (me == null || came[1] && me.act().leaves() && me.distanceTo(yard.target) > 14) {
				yard.check(came[1], "ушёл сам");
				yard.end();
				test.succeed();
				return;
			}
			if (me.act() instanceof OutcastAct act && act.stands() && !came[1]) {
				yard.check(me.distanceTo(yard.target) > 12, "подошёл: до места " + me.position().distanceTo(act.stage()) + ", уходит " + act.leaves() + ", стоял " + stood[0] + ", ближайший в " + Sight.nearest(yard.level, me.position()) + ", свет " + ru.slaviki.horror.night.Night.daylight(yard.level.getDayTime()));
				if (++stood[0] == 300) {
					came[1] = true;
					Vec3 near = me.position().add(yard.target.position().subtract(me.position()).multiply(1, 0, 1).normalize().scale(8));
					yard.target.moveTo(near.x, near.y, near.z);
				}
			}
			yard.check(!came[1] || yard.target.isAlive() && yard.target.getHealth() == yard.target.getMaxHealth(), "напал");
		});
	}
}
