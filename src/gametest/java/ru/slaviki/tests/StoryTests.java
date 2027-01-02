package ru.slaviki.tests;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.intruder.Memory;
import ru.slaviki.horror.story.DeviceBlock;
import ru.slaviki.horror.story.Errand;
import ru.slaviki.horror.story.Finale;
import ru.slaviki.horror.story.Generator;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.story.Relic;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.Notes;
import ru.slaviki.horror.story.Sites;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.StoryNet;
import ru.slaviki.horror.story.Task;
import ru.slaviki.horror.story.Terminal;
import ru.slaviki.horror.story.Tomb;
import ru.slaviki.horror.story.Towers;
import ru.slaviki.horror.voice.Air;
import ru.slaviki.horror.voice.Voice;

/** Сеть вышек, общие дела, записки, поручения, последняя ночь. Состояние одно на мир, поэтому каждый тест идёт отдельной партией. */
public class StoryTests implements FabricGameTest {
	private static final int NIGHT = 13000;

	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper test, Vec3 at) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.moveTo(at.x, at.y, at.z);
		return player;
	}

	private static void leave(GameTestHelper test, ServerPlayer... players) {
		for (ServerPlayer player : players) {
			ServerPlayer now = test.getLevel().getServer().getPlayerList().getPlayer(player.getUUID());
			if (now != null) {
				test.getLevel().getServer().getPlayerList().remove(now);
			}
		}
	}

	/** Чистая история и чистая сеть */
	private static Story fresh(ServerLevel level, long dayTime) {
		level.setDayTime(dayTime);
		level.getDataStorage().set("slaviki_story", new Story());
		level.getDataStorage().set("slaviki_story_towers", new Towers());
		return Story.of(level);
	}

	private static Story reload(ServerLevel level) {
		Story again = Story.load(Story.of(level).save(new CompoundTag(), level.registryAccess()), level.registryAccess());
		level.getDataStorage().set("slaviki_story", again);
		level.getDataStorage().set("slaviki_story_towers", Towers.load(Towers.of(level).save(new CompoundTag(), level.registryAccess()), level.registryAccess()));
		return again;
	}

	/** Вышка в миниатюре: терминал, рация, лампа и генератор; возвращает место терминала */
	private static BlockPos tower(ServerLevel level, BlockPos at) {
		level.getChunk(at);
		level.getChunk(at.offset(0, 0, 3));
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, 0, 0), at.offset(2, 0, 3))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		}
		level.setBlock(at, StoryInit.TERMINAL.defaultBlockState(), 3);
		level.setBlock(radio(at), StoryInit.RADIO.defaultBlockState(), 3);
		level.setBlock(at.east(2), Blocks.WAXED_EXPOSED_COPPER_BULB.defaultBlockState(), 3);
		level.setBlock(generator(at), StoryInit.GENERATOR.defaultBlockState(), 3);
		return at;
	}

	private static BlockPos radio(BlockPos tower) {
		return tower.east();
	}

	private static BlockPos generator(BlockPos tower) {
		return tower.south(3);
	}

	private static void start(ServerPlayer player, BlockPos tower) {
		BlockPos generator = generator(tower);
		for (var part : List.of(StoryInit.COIL, StoryInit.LAMP, StoryInit.FUSE)) {
			Generator.insert(player, generator, new ItemStack(part));
		}
		Generator.insert(player, generator, new ItemStack(Items.COAL, 8));
		Generator.crank(player, generator);
	}

	private static void clear(ServerLevel level, BlockPos... towers) {
		for (BlockPos at : towers) {
			for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, 0, 0), at.offset(2, 0, 3))) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
			}
		}
	}

	// ---------- сеть ----------

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_net", timeoutTicks = 200)
	public void networkLivesAndDies(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		fresh(level, 1000);
		BlockPos a = tower(level, test.absolutePos(new BlockPos(2, 2, 2)));
		BlockPos b = tower(level, a.east(130));
		BlockPos c = tower(level, a.east(260));
		BlockPos far = tower(level, a.south(700));
		Towers towers = Towers.of(level);
		test.assertTrue(towers.all().size() == 4, "вышек в сети: " + towers.all().size());
		ServerPlayer first = player(test, a.getCenter());
		ServerPlayer second = player(test, c.getCenter());

		Generator.crank(first, generator(a));
		test.assertTrue(towers.living() == 0, "завёлся без деталей и угля");
		ItemStack coal = new ItemStack(Items.COAL, 20);
		Generator.insert(first, generator(a), coal);
		test.assertTrue(coal.getCount() == 17 && towers.byDevice(a).charge() == 100, "полный бак - 3 угля, осталось " + coal.getCount());
		Generator.crank(first, generator(a));
		test.assertTrue(towers.living() == 0, "завёлся без деталей");
		start(first, a);
		test.assertTrue(towers.living() == 1 && Towers.linked(level, radio(a)).isEmpty(), "одна вышка сама с собой");
		start(second, c);
		test.assertTrue(Towers.linked(level, radio(a)).isEmpty(), "связь через 260 блоков без середины");
		start(second, far);
		start(second, b);
		List<BlockPos> linked = Towers.linked(level, radio(a));
		test.assertTrue(linked.size() == 2 && linked.contains(radio(b)) && linked.contains(radio(c)), "первая связана не с теми: " + linked);
		test.assertTrue(Towers.linked(level, radio(far)).isEmpty(), "дальняя вышка попала в чужую сеть");
		test.runAfterDelay(25, () -> {
			test.assertTrue(level.getBlockState(a).getValue(DeviceBlock.LIT) && level.getBlockState(radio(a)).getValue(DeviceBlock.LIT), "приборы не зажглись");
			test.assertTrue(level.getBlockState(a.east(2)).getValue(CopperBulbBlock.LIT), "лампа вышки не зажглась");
			reload(level);
			test.assertTrue(Towers.linked(level, radio(a)).size() == 2, "после перезагрузки мира сеть пропала");
			Generator.stop(first, generator(b));
			test.assertTrue(Towers.linked(level, radio(a)).size() == 2, "середина на резерве, а связь пропала");
			Towers.of(level).all().forEach(tower -> tower.reserve = 0);
			test.assertTrue(Towers.linked(level, radio(a)).isEmpty() && Towers.linked(level, radio(b)).isEmpty(), "середину заглушили, а связь осталась");
			Generator.crank(first, generator(b));
			Towers.of(level).burn(level, Towers.FULL + Towers.RESERVE);
			test.assertTrue(Towers.of(level).living() == 0, "уголь кончился, а сеть живёт");
			Towers.of(level).burn(level, Towers.RESERVE);
			test.assertTrue(!Towers.of(level).byDevice(a).talks(), "запас вышел, а рация говорит");
			level.setBlock(generator(a), Blocks.AIR.defaultBlockState(), 3);
			test.assertTrue(Towers.of(level).byDevice(a).generator == null, "сломанный генератор числится");
		});
		test.runAfterDelay(50, () -> {
			test.assertTrue(!level.getBlockState(a).getValue(DeviceBlock.LIT) && !level.getBlockState(a.east(2)).getValue(CopperBulbBlock.LIT), "без тока светится");
			clear(level, a, b, c, far);
			test.assertTrue(Towers.of(level).all().isEmpty(), "пустые вышки не забыты");
			leave(test, first, second);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_terminal", timeoutTicks = 200)
	public void terminalIsSharedAndGuarded(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level, 1000);
		BlockPos a = tower(level, test.absolutePos(new BlockPos(2, 2, 2)));
		BlockPos b = tower(level, a.east(120));
		ServerPlayer first = player(test, a.getCenter());
		ServerPlayer second = player(test, b.getCenter());
		start(first, a);
		start(second, b);
		Terminal.act(first, a, StoryNet.WRITE, "#alarm  иду на вышку\u00a7c\n" + "я".repeat(100));
		Towers towers = Towers.of(level);
		var tape = towers.byDevice(a).tape;
		String text = tape.getLast().text();
		test.assertTrue(text.length() <= Terminal.LINE && !text.startsWith("#") && !text.contains("\n") && !text.contains("\u00a7"), "строка не очищена: " + text);
		test.assertTrue(story.done(Task.LEAVE_LINE), "дело «оставить строку» не отмечено");
		int before;
		// тревога звенит на обеих вышках сети, но не чаще раза в полминуты
		int[] rang = {0};
		ru.slaviki.horror.api.Noise.listen((where, at, source, loudness) -> rang[0] += loudness == 48 && source == first ? 1 : 0);
		Terminal.act(first, a, StoryNet.WRITE, "! он у ворот");
		Terminal.act(first, a, StoryNet.WRITE, "! сюда");
		test.assertTrue(rang[0] == 2, "тревога прозвенела раз: " + rang[0]);
		text = tape.getLast().text();
		before = tape.size();
		Terminal.act(second, a, StoryNet.WRITE, "издалека");
		test.assertTrue(tape.size() == before, "написал с другой вышки");
		CompoundTag view = Terminal.view(level, towers.byDevice(b));
		test.assertTrue(view.getList("Towers", Tag.TAG_COMPOUND).size() == 2 && view.contains("Sky") && view.getList("Tape", Tag.TAG_COMPOUND).toString().contains(text), "вторая вышка не видит строку: " + view);
		test.assertTrue(Towers.inside(level, towers.byDevice(a)).equals(List.of(first.getScoreboardName())), "кто внутри: " + Towers.inside(level, towers.byDevice(a)));
		clear(level, a, b);
		leave(test, first, second);
		test.succeed();
	}

	/** В бочке всегда памятка, записка и карта, а сверху снаряжение на удачу. На карте все вышки группы и ни одна не за краем. */
	@GameTest(template = EMPTY_STRUCTURE)
	public void towerBarrelHasMapAndGear(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		var table = level.getServer().reloadableRegistries().getLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,
				net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("slaviki_story", "chests/tower")));
		var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(level).withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN,
				test.absoluteVec(net.minecraft.world.phys.Vec3.ZERO)).create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST);
		java.util.Set<String> gear = new java.util.HashSet<>();
		for (int i = 0; i < 60; i++) {
			var items = table.getRandomItems(params);
			test.assertTrue(items.stream().filter(s -> s.is(StoryInit.MEMO)).count() == 1 && items.stream().filter(s -> s.is(net.minecraft.world.item.Items.MAP)).count() == 1, "в бочке " + items);
			items.stream().map(s -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem())).filter(id -> id.getNamespace().equals("slaviki_gear")).forEach(id -> gear.add(id.getPath()));
		}
		test.assertTrue(gear.containsAll(List.of("battery", "camera", "marker", "sensor")), "снаряжение: " + gear);
		BlockPos at = test.absolutePos(BlockPos.ZERO);
		var towers = List.of(at, at.offset(210, 0, 90), at.offset(-120, 0, 200));
		ItemStack map = ru.slaviki.horror.story.TowerMap.draw(level, towers, new ItemStack(net.minecraft.world.item.Items.MAP));
		var data = net.minecraft.world.item.MapItem.getSavedData(map, level);
		int half = 64 << data.scale;
		test.assertTrue(map.get(net.minecraft.core.component.DataComponents.MAP_DECORATIONS).decorations().size() == 3, "отметок не три");
		test.assertTrue(towers.stream().allMatch(t -> Math.abs(t.getX() - data.centerX) < half - 8 && Math.abs(t.getZ() - data.centerZ) < half - 8), "вышка за краем карты");
		test.succeed();
	}

	// ---------- дела ----------

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_tasks", timeoutTicks = 300)
	public void tasksAreShared(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level, 1000);
		BlockPos a = tower(level, test.absolutePos(new BlockPos(2, 2, 2)));
		ServerPlayer first = player(test, a.getCenter());
		ServerPlayer second = player(test, a.offset(30, 0, 0).getCenter());
		start(first, a);
		test.assertTrue(story.done(Task.START_GENERATOR) && story.done(Task.FIND_TOWER), "первый завёл генератор, дело не отмечено");
		test.assertTrue(second.getInventory().contains(Battery.BATTERIES), "второй остался без награды");
		first.getInventory().add(new ItemStack(StoryInit.NOTE));
		first.getInventory().tick();
		test.assertTrue(story.done(Task.READ_NOTE) && story.notes().size() == 1, "записка не отмечена: " + story.notes());
		CompoundTag seen = story.view(level);
		leave(test, second);
		ServerPlayer again = player(test, a.offset(30, 0, 0).getCenter());
		test.assertTrue(Story.of(level).view(level).equals(seen), "вернувшийся видит другое");
		test.assertTrue(reload(level).view(level).equals(seen), "после перезагрузки мира дела другие");
		test.runAfterDelay(25, () -> {
			test.assertTrue(Story.act(level) == 1, "акт 2 начался в первый день");
			level.setDayTime(24000L * 6 + 1000);
		});
		test.runAfterDelay(50, () -> {
			test.assertTrue(Story.act(level) == 2, "на седьмой день акт не сменился: " + Story.act(level));
			clear(level, a);
			leave(test, first, again);
			test.succeed();
		});
	}

	/** В большую рацию говорят без своей, и слышно её на другой вышке; без кровати приходят в себя на вышке */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_tower_radio", timeoutTicks = 100)
	public void towersTalkAndShelter(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		fresh(level, 1000);
		BlockPos a = tower(level, test.absolutePos(new BlockPos(2, 2, 2))), b = tower(level, a.offset(60, 0, 0));
		ServerPlayer talker = player(test, radio(a).south().getCenter()), listener = player(test, radio(b).south().getCenter());
		start(talker, a);
		start(listener, b);
		for (BlockPos tower : List.of(a, b)) {
			level.setBlock(tower.offset(1, -1, 1), Blocks.OAK_PLANKS.defaultBlockState(), 3);
			level.setBlock(tower.offset(1, 3, 1), Blocks.OAK_PLANKS.defaultBlockState(), 3);
		}
		Air air = Voice.current().air;
		test.runAfterDelay(15, () -> {
			air.press(talker, true);
			test.assertTrue(!air.talking(talker.getUUID()), "говорит в выключенную рацию");
			for (BlockPos tower : List.of(a, b)) {
				level.setBlock(radio(tower), level.getBlockState(radio(tower)).setValue(RadioBlock.ON, true), 3);
			}
			air.press(talker, true);
			test.assertTrue(air.talking(talker.getUUID()) && air.rooms(talker.getUUID()) == 1, "вторая вышка молчит");
			air.press(talker, false);
			test.assertTrue(air.talking(talker.getUUID()), "отпустил клавишу, и станция замолчала");
			// станции старых миров стоят на разных каналах, а эфир теперь один
			level.setBlock(radio(b), level.getBlockState(radio(b)).cycle(RadioBlock.CHANNEL), 3);
		});
		test.runAfterDelay(25, () -> {
			// эфир живёт в своём потоке по настоящим часам, а тики теста летят быстрее
			for (int i = 0; i < 50 && !(air.rooms(talker.getUUID()) == 1); i++) {
				java.util.concurrent.locks.LockSupport.parkNanos(20_000_000);
			}
			test.assertTrue(air.rooms(talker.getUUID()) == 1, "старый канал станции ещё что-то значит");
			talker.moveTo(a.offset(12, 0, 0).getCenter());
		});
		test.runAfterDelay(41, () -> {
			test.assertTrue(!air.talking(talker.getUUID()), "отошёл, а рация всё говорит");
			listener.setRespawnPosition(level.dimension(), null, 0, false, false);
			listener.moveTo(b.offset(20, 0, 0).getCenter());
			listener.kill();
		});
		test.runAfterDelay(51, () -> {
			ServerPlayer back = level.getServer().getPlayerList().getPlayer(listener.getUUID());
			test.assertTrue(back != null && back.isAlive() && back.position().distanceTo(b.getCenter()) < 5, "очнулся не на вышке: " + (back == null ? null : back.position()));
			leave(test, talker, listener);
			clear(level, a, b);
			fresh(level, 1000);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_notes")
	public void notesComeInOrder(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level, 1000);
		ServerPlayer first = player(test, test.absoluteVec(new Vec3(2, 2, 2)));
		ServerPlayer second = player(test, test.absoluteVec(new Vec3(4, 2, 2)));
		List<Integer> order = new ArrayList<>();
		order.add(story.nextNote(first, Sites.TOWERS));
		order.add(story.nextNote(second, Sites.TOWERS));
		order.add(story.nextNote(first, Sites.CAMP));
		order.add(story.nextNote(second, Sites.CASTLE));
		test.assertTrue(order.equals(List.of(0, 2, 1, 19)), "порядок записок: " + order);
		// журнал дежурств лежит только на его вышке, а листы истории о месте за столом - только у неё
		for (int i = order.size(); i < 24; i++) {
			int id = story.nextNote(i % 2 == 0 ? first : second, Sites.WELL);
			test.assertTrue(id >= 0 && id < 49 && id != 43 && !Sites.CASTLE.equals(Notes.place(id)), "не из этого места: " + id);
		}
		while (story.notesLeft()) {
			int before = story.notes().size();
			story.nextNote(first, Sites.WELL);
			test.assertTrue(story.notes().size() == before + 1, "поручение дано, а записки нет: " + story.notes());
		}
		// журнала дежурств и трёх листов ещё нет, но и поручения «найти записку» уже не будет
		test.assertTrue(!story.notes().contains(43) && java.util.stream.IntStream.range(49, 52).noneMatch(story.notes()::contains), "чужая записка нашлась где попало: " + story.notes());
		test.assertTrue(!Errand.FIND_NOTE.id().isEmpty() && story.notes().contains(story.nextNote(second, Sites.WELL)), "вместо знакомого листа показали неизвестный");
		test.assertTrue(story.nextNote(first, Sites.HIS) == 43, "на его вышке не журнал");
		leave(test, first, second);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_command")
	public void commandIsForTheOwner(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		fresh(level, 1000);
		ServerPlayer player = player(test, test.absoluteVec(new Vec3(2, 2, 2)));
		var commands = level.getServer().getCommands();
		commands.performPrefixedCommand(player.createCommandSourceStack().withPermission(0), "story act 3");
		test.assertTrue(Story.act(level) == 1, "команда доступна без прав");
		var owner = player.createCommandSourceStack().withPermission(2);
		commands.performPrefixedCommand(owner, "story act 3");
		commands.performPrefixedCommand(owner, "story note 24");
		commands.performPrefixedCommand(owner, "story relics");
		commands.performPrefixedCommand(owner, "story where");
		test.assertTrue(Story.act(level) == 3, "акт не сменился");
		test.assertTrue(player.getInventory().items.stream().anyMatch(stack -> Integer.valueOf(23).equals(stack.get(StoryInit.NOTE_ID))), "записка не выдана");
		test.assertTrue(player.getInventory().contains(new ItemStack(StoryInit.SOIL)), "вещи не выданы");
		leave(test, player);
		fresh(level, 1000);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_errand")
	public void errandIsDoneTogether(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level, 1000);
		ServerPlayer first = player(test, test.absoluteVec(new Vec3(2, 2, 2)));
		ServerPlayer second = player(test, test.absoluteVec(new Vec3(4, 2, 2)));
		story.set(Errand.BREAD, 1);
		first.awardStat(Stats.ITEM_CRAFTED.get(Items.BREAD), 2);
		test.assertTrue(!story.errandDone(), "зачтено раньше времени");
		story = reload(level);
		first.awardStat(Stats.ITEM_CRAFTED.get(Items.CAKE), 1);
		second.awardStat(Stats.ITEM_CRAFTED.get(Items.BREAD), 1);
		test.assertTrue(story.errandDone(), "вдвоём испекли три хлеба, поручение не зачтено");
		story.set(Errand.LIGHT_LAMPS, 1);
		first.awardStat(Stats.ITEM_USED.get(Items.LANTERN), 3);
		test.assertTrue(!story.errandDone(), "лампы зачтены днём");
		level.setDayTime(12500);
		first.awardStat(Stats.ITEM_USED.get(Items.LANTERN), 3);
		test.assertTrue(story.errandDone(), "лампы вечером не зачтены");
		level.setDayTime(1000);
		leave(test, first, second);
		test.succeed();
	}

	/** Дела смены: у ложной лыжни другой шаг, всё переживает перезапуск, костры считаются только врозь */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_duty", skyAccess = true, timeoutTicks = 200)
	public void dutiesWork(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level, 1000);
		ServerPlayer first = player(test, test.absoluteVec(new Vec3(2, 2, 2)));
		story.set(Errand.SKIER, 1);
		test.runAfterDelay(45, () -> {
			var real = Story.of(level).duty().trail(true);
			var wrong = Story.of(level).duty().trail(false);
			test.assertTrue(real.size() == 9 && wrong.size() == 4, "лыжни нет: " + real.size() + " и " + wrong.size());
			Story again = reload(level);
			test.assertTrue(again.duty().trail(true).equals(real) && again.duty().trail(false).equals(wrong), "лыжня забылась после перезапуска");
			// вешки, что встали рядом, убираем за собой не нужно: дальше считаем костры
			again.set(Errand.FIRES, 1);
			test.assertTrue(again.duty().trail(true).isEmpty(), "старое дело не убрано");
			test.setBlock(1, 2, 1, net.minecraft.world.level.block.Blocks.CAMPFIRE);
			test.setBlock(4, 2, 4, net.minecraft.world.level.block.Blocks.CAMPFIRE);
			test.runAfterDelay(45, () -> {
				test.assertTrue(Story.of(level).progressToday() == 1, "два костра рядом зачтены как " + Story.of(level).progressToday());
				leave(test, first);
				fresh(level, 1000);
				test.succeed();
			});
		});
	}

	/** В декабре нет дня без дела, и одно и то же не приходит дважды за неделю */
	@GameTest(template = EMPTY_STRUCTURE)
	public void decemberHasNoHoles(GameTestHelper test) {
		String hole = ru.slaviki.horror.story.StoryTestAccess.december();
		test.assertTrue(hole == null, "дыра: " + hole);
		test.succeed();
	}

	/** Кружки: ставятся по одной до шести, лишняя появляется раз и уходит пустой, сломали - выпали все */
	@GameTest(template = EMPTY_STRUCTURE)
	public void mugsAreCounted(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		test.setBlock(2, 1, 2, StoryInit.TABLE);
		BlockPos at = test.absolutePos(new BlockPos(2, 2, 2));
		level.setBlock(at, ru.slaviki.horror.home.MugsBlock.of(2, 1), 3);
		test.assertTrue(ru.slaviki.horror.home.MugsBlock.strange(level, at), "лишней некуда встать");
		test.assertFalse(ru.slaviki.horror.home.MugsBlock.strange(level, at), "лишних две");
		test.assertTrue(level.getBlockState(at).getValue(ru.slaviki.horror.home.MugsBlock.COUNT) == 3 && ru.slaviki.horror.home.MugsBlock.hot(level.getBlockState(at)) == 1, "кружек " + level.getBlockState(at));
		ServerPlayer player = player(test, test.absoluteVec(new Vec3(2, 2, 4)));
		level.getBlockState(at).useWithoutItem(level, player, new net.minecraft.world.phys.BlockHitResult(at.getCenter(), net.minecraft.core.Direction.UP, at, false));
		test.assertTrue(level.getBlockState(at).getValue(ru.slaviki.horror.home.MugsBlock.COUNT) == 2 && player.getInventory().contains(stack -> stack.is(ru.slaviki.horror.home.Tea.MUG)), "лишняя не взялась");
		leave(test, player);
		test.succeed();
	}

	/** Накрытый стол: кружек на одну больше; забрали лишнюю - решено, и это переживает перезапуск */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_places", skyAccess = true)
	public void tableIsLaidForOneMore(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		fresh(level, 1000);
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				test.setBlock(x, 1, z, Blocks.DIRT);
			}
		}
		ServerPlayer player = player(test, test.absoluteVec(new Vec3(2, 2, 2)));
		BlockPos mugs = ru.slaviki.horror.story.StoryTestAccess.place(level, Errand.SUPPER, player, false);
		test.assertTrue(mugs != null && ru.slaviki.horror.home.MugsBlock.hot(level.getBlockState(mugs)) == 2, "стол не накрыт на одного больше: " + mugs);
		reload(level);
		ru.slaviki.horror.story.StoryTestAccess.second(level, player);
		test.assertTrue(Story.of(level).errandDone(), "подошли, а дело не засчитано");
		level.setBlock(mugs, ru.slaviki.horror.home.MugsBlock.of(1, 1), 3);
		ru.slaviki.horror.story.StoryTestAccess.second(level, player);
		test.assertTrue(Story.of(level).duty().save().getCompound("Places").getInt("State") == 1, "лишнюю забрали, а ночь не решена");
		leave(test, player);
		fresh(level, 1000);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_loot")
	public void bookIsFoundOnce(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level, 1000);
		var table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, StoryInit.id("chests/hut")));
		var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO).create(LootContextParamSets.CHEST);
		test.assertTrue(table.getRandomItems(params).stream().anyMatch(stack -> stack.is(StoryInit.LEDGER)), "в сторожке нет книги");
		ServerPlayer player = player(test, test.absoluteVec(new Vec3(2, 2, 2)));
		player.getInventory().add(new ItemStack(StoryInit.LEDGER));
		test.runAfterDelay(25, () -> {
			test.assertTrue(story.relics().contains(Relic.LEDGER), "книга в руках, а не найдена");
			test.assertTrue(table.getRandomItems(params).stream().noneMatch(stack -> stack.is(StoryInit.LEDGER)), "вторая книга");
			leave(test, player);
			test.succeed();
		});
	}

	// ---------- последняя ночь ----------

	/** Плита со свечами, акт 4, ночь */
	private static BlockPos tomb(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		// манекен упавшего соседнего теста стоит в шестидесяти блоках и держит плиту вместо всех
		leave(test, level.getServer().getPlayerList().getPlayers().toArray(new ServerPlayer[0]));
		Story story = fresh(level, 24000L * 24 + NIGHT);
		story.setAct(level, 4);
		BlockPos pos = test.absolutePos(new BlockPos(3, 2, 3));
		level.setBlock(pos, StoryInit.SARCOPHAGUS.defaultBlockState(), 3);
		for (BlockPos at : new BlockPos[]{pos.east(), pos.west(), pos.north(), pos.south()}) {
			level.setBlock(at.below(), Blocks.STONE.defaultBlockState(), 3);
			level.setBlock(at, Blocks.CANDLE.defaultBlockState(), 3);
		}
		story.setTomb(pos);
		return pos;
	}

	private static void lay(ServerPlayer player, BlockPos tomb, Relic... relics) {
		for (Relic relic : relics) {
			Tomb.lay(player, tomb, new ItemStack(relic.item()));
		}
	}

	private static long lit(ServerLevel level, BlockPos tomb) {
		return BlockPos.betweenClosedStream(tomb.offset(-1, 0, -1), tomb.offset(1, 0, 1)).map(level::getBlockState).filter(state -> state.getBlock() instanceof CandleBlock && state.getValue(CandleBlock.LIT)).count();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_finale_win", timeoutTicks = 300)
	public void finaleIsWonByOneSurvivor(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos tomb = tomb(test);
		int[] moments = new int[3];
		Finale.BEGIN.register((l, at) -> moments[0] += at.equals(tomb) ? 1 : 0);
		Finale.DAWN.register((l, at) -> moments[1] += at.equals(tomb) ? 1 : 0);
		Finale.FAIL.register((l, at) -> moments[2] += at.equals(tomb) ? 1 : 0);
		ServerPlayer first = player(test, tomb.above().getCenter());
		ServerPlayer second = player(test, tomb.above().getCenter());
		level.setDayTime(24000L * 24 + 1000);
		lay(first, tomb, Relic.LEDGER);
		test.assertTrue(!level.getBlockState(tomb).getValue(Relic.LEDGER.property), "вещь легла днём");
		level.setDayTime(24000L * 24 + NIGHT);
		lay(first, tomb, Relic.LEDGER, Relic.BELL);
		test.assertTrue(!Finale.active(level) && moments[0] == 0, "началось с двух вещей");
		lay(second, tomb, Relic.SOIL);
		test.assertTrue(Finale.active(level) && moments[0] == 1 && lit(level, tomb) == 4, "последняя ночь не началась");
		test.assertTrue(!Finale.start(level), "началась второй раз");
		test.assertTrue(EntitySleepEvents.ALLOW_SLEEPING.invoker().allowSleep(first, tomb) != null, "последнюю ночь можно проспать");
		Tomb.take(first, tomb);
		test.assertTrue(level.getBlockState(tomb).getValue(Relic.BELL.property), "вещь сняли посреди ночи");
		second.kill();
		reload(level);
		level.setDayTime(24000L * 24 + 18500);
		test.runAfterDelay(25, () -> {
			test.assertTrue(Finale.active(level) && lit(level, tomb) > 0 && lit(level, tomb) < 4, "свечи не считают время: " + lit(level, tomb));
			level.setDayTime(24000L * 24 + 22690);
		});
		test.runAfterDelay(30, () -> level.setDayTime(24000L * 24 + 22710));
		test.runAfterDelay(55, () -> {
			test.assertTrue(!Finale.active(level) && Story.won(level) && moments[1] == 1 && moments[2] == 0, "один дожил, а победы нет");
			test.assertTrue(ru.slaviki.horror.intruder.IntruderTestAccess.gone(level), "победили, а он не изгнан");
			ru.slaviki.horror.intruder.IntruderTestAccess.back(level);      // соседним тестам он ещё нужен
			level.getDataStorage().set("slavikihorror_intruder", new Memory(1));
			test.assertTrue(Story.of(level).done(Task.SEE_DAWN) && !Finale.start(level), "после победы всё ещё можно начать");
			leave(test, first, second);
			fresh(level, 1000);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_finale_fail", timeoutTicks = 300)
	public void finaleFailsAndCanBeRepeated(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos tomb = tomb(test);
		ServerPlayer first = player(test, tomb.above().getCenter());
		ServerPlayer second = player(test, tomb.offset(200, 0, 0).getCenter());
		lay(first, tomb, Relic.values());
		test.assertTrue(Finale.active(level), "не началось");
		first.kill();
		level.setDayTime(24000L * 24 + 22710);
		test.runAfterDelay(25, () -> {
			// умерший успел бы вернуться к плите, но эта ночь для него кончилась; второй далеко
			test.assertTrue(!Finale.active(level) && !Story.won(level), "победа без живых у плиты");
			BlockState slab = level.getBlockState(tomb);
			test.assertTrue(!slab.getValue(Relic.SOIL.property), "вещи остались на плите");
			long back = level.getServer().getPlayerList().getPlayers().stream().flatMap(p -> p.getInventory().items.stream()).filter(stack -> Relic.of(stack.getItem()) != null).count();
			test.assertTrue(back == 3, "вернулось вещей: " + back);
			second.moveTo(tomb.above().getCenter());
			level.setDayTime(24000L * 25 + NIGHT);
			lay(second, tomb, Relic.values());
			test.assertTrue(!Finale.active(level), "повтор на следующий же день");
			level.setDayTime(24000L * 27 + NIGHT);
			lay(second, tomb, Relic.values());
			test.assertTrue(Finale.active(level), "через три дня повторить нельзя");
			leave(test, first, second);
			fresh(level, 1000);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_finale_leave", timeoutTicks = 1600)
	public void finaleFailsWhenEveryoneLeaves(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos tomb = tomb(test);
		// вещи получает первый встречный: забытые соседними тестами люди забрали бы их себе
		leave(test, level.getServer().getPlayerList().getPlayers().toArray(ServerPlayer[]::new));
		ServerPlayer first = player(test, tomb.above().getCenter());
		lay(first, tomb, Relic.values());
		leave(test, first);
		test.runAfterDelay(100, () -> test.assertTrue(Finale.active(level), "минутный вылет из игры уже провал"));
		test.runAfterDelay(Finale.GRACE + 45, () -> {
			test.assertTrue(!Finale.active(level) && !Story.won(level), "все вышли, а ночь идёт");
			ServerPlayer later = player(test, tomb.above().getCenter());
			test.runAfterDelay(25, () -> {
				long back = later.getInventory().items.stream().filter(stack -> Relic.of(stack.getItem()) != null).count();
				test.assertTrue(back == 3, "зашедшему позже вернулось вещей: " + back);
				leave(test, later);
				fresh(level, 1000);
				test.succeed();
			});
		});
	}

	private static CompoundTag letter(Story story, ServerPlayer reader) {
		var log = story.shift().view(reader).getList("Log", Tag.TAG_COMPOUND);
		return log.getCompound(log.size() - 1);
	}

	/** Сгоревшая книга не должна навсегда закрыть последнюю ночь */
	@GameTest(template = EMPTY_STRUCTURE)
	public void lostRelicComesBack(GameTestHelper test) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		String wrong = ru.slaviki.horror.story.StoryTestAccess.lostRelic(player);
		test.getLevel().getServer().getPlayerList().remove(player);
		test.assertTrue(wrong == null, wrong);
		test.succeed();
	}

	/** 31-го поздравляет тот, кому верили; отвечать нечего, второй раз не поздравляют */
	@GameTest(template = EMPTY_STRUCTURE, batch = "shiftYear")
	public void newYearOnAir(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level, 24000 * 30 + 11300);
		ServerPlayer a = player(test, test.absoluteVec(new Vec3(2, 2, 2)));
		a.getInventory().add(new ItemStack(ru.slaviki.horror.voice.Radios.RADIO));
		test.runAfterDelay(45, () -> {
			try {
				test.assertTrue(story.shift().any(), "31-го в эфире тишина");
				test.assertTrue(letter(story, a).getString("Text").endsWith("year.0.a"), "вместо поздравления: " + letter(story, a));
				test.assertFalse(story.shift().answer(a, Shift.TOOK), "на поздравление просят ответ");
			} finally {
				leave(test, a);
				level.getDataStorage().set("slaviki_story", new Story());
			}
			test.succeed();
		});
	}

	/** Он забрал человека: к утру без глаз на ёлке появляется игрушка с лицом, её можно снять */
	@GameTest(template = EMPTY_STRUCTURE, batch = "yuleFace")
	public void faceOnTheTree(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		level.setDayTime(24000 * 6 + 1000);
		// у мира есть своя ёлочная память: пойманный в соседнем тесте повесил бы на эту же ёлку второе лицо
		level.getDataStorage().set("slaviki_yule", new ru.slaviki.horror.story.yule.Yule());
		BlockPos tree = test.absolutePos(new BlockPos(3, 2, 3));
		level.setBlockAndUpdate(tree.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
		var state = StoryInit.TREE.defaultBlockState();
		level.setBlock(tree, state, 2);
		level.setBlock(tree.above(), state.setValue(ru.slaviki.horror.story.yule.TreeBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 2);
		ServerPlayer a = player(test, Vec3.atBottomCenterOf(tree).add(0, 0, 12));
		a.setYRot(0);
		a.setYHeadRot(0);
		var yule = new ru.slaviki.horror.story.yule.Yule();
		yule.took(a);
		yule = ru.slaviki.horror.story.yule.Yule.copy(yule, level.registryAccess());
		var kept = yule;
		test.onEachTick(() -> kept.tick(level));
		test.runAfterDelay(45, () -> {
			try {
				ItemStack face = ru.slaviki.horror.story.yule.Yule.takeFace(level, tree);
				test.assertTrue(face != null && face.has(net.minecraft.core.component.DataComponents.PROFILE), "лица на ёлке нет");
				test.assertTrue(ru.slaviki.horror.story.yule.Yule.takeFace(level, tree) == null, "повесили дважды");
			} finally {
				level.removeBlock(tree, false);
				leave(test, a);
			}
			test.succeed();
		});
	}

	/** Эфир прежней смены: ответ один на всех, подделку видно только утром, живых нельзя обвинять безнаказанно, всё переживает перезаход */
	@GameTest(template = EMPTY_STRUCTURE, batch = "shift")
	public void lastCrew(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level, 24000 * 4 + 12000);
		ServerPlayer a = player(test, test.absoluteVec(new Vec3(2, 2, 2))), b = player(test, test.absoluteVec(new Vec3(4, 2, 2)));
		List<Shift.Sign> signs = new ArrayList<>();
		Shift.SIGN.register((where, sign, about) -> signs.add(sign));
		try {
			story.shift().force(level, Shift.Kind.CACHE, 0, false);
			test.assertFalse(story.shift().answer(a, Shift.TOOK), "ответил без рации");
			a.getInventory().add(new ItemStack(ru.slaviki.horror.voice.Radios.RADIO));
			b.getInventory().add(new ItemStack(ru.slaviki.horror.voice.Radios.RADIO));
			test.assertTrue(story.shift().answer(a, Shift.TOOK), "с рацией не ответил");
			test.assertFalse(story.shift().answer(b, Shift.REFUSED), "ответили дважды");
			CompoundTag seen = letter(story, b);
			test.assertTrue(seen.contains("X") && !seen.contains("Known"), "нет места тайника или разгадка видна сразу: " + seen);
			test.assertTrue(story.shift().helpers() == 1, "поверили живому, а помощника нет");
			story = reload(level);
			test.assertTrue(letter(story, b).equals(seen), "после перезагрузки сообщение другое");
			level.setDayTime(24000 * 5 + 1000);
			test.assertTrue(letter(story, b).getBoolean("Known") && !letter(story, b).getBoolean("Fake"), "утром не видно, что писал живой");

			level.setDayTime(24000 * 5 + 12000);
			story.shift().force(level, Shift.Kind.CALM, 2, true);
			test.assertTrue(signs.getLast() == Shift.Sign.HUNT, "ложное «спите» не привело его: " + signs);
			test.assertTrue(story.shift().answer(b, Shift.REFUSED) && signs.getLast() == Shift.Sign.EXPOSED, "разоблачили, а он не узнал");

			for (int i = 0; i < 2; i++) {
				story.shift().force(level, Shift.Kind.CACHE, 0, false);
				story.shift().answer(a, Shift.REFUSED);
			}
			test.assertTrue(story.shift().helpers() == 0, "дважды прогнали живого, а он всё ещё помогает");

			story.shift().force(level, Shift.Kind.CACHE, 1, false);
			level.setDayTime(24000 * 5 + 18500);
			test.assertFalse(story.shift().answer(a, Shift.TOOK), "ответил после полуночи");
		} finally {
			leave(test, a, b);
			level.getDataStorage().set("slaviki_story", new Story());
		}
		test.succeed();
	}

	// ---------- 1.3.0: доска вылазок, слухи, сводка, миграция ----------

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_13_heard")
	public void heardSurvivesReloadAndGuidesToThirdTower(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		fresh(level, 1000);
		ru.slaviki.horror.story.StoryTestAccess.been(level, Sites.TOWERS, -67, 190);
		ru.slaviki.horror.story.StoryTestAccess.been(level, Sites.TOWERS, -205, 274);
		ru.slaviki.horror.story.StoryTestAccess.hear(level, Sites.TOWERS, 652, 727);
		reload(level);
		test.assertTrue(ru.slaviki.horror.story.StoryTestAccess.heardAt(level, Sites.TOWERS, 652, 727), "Heard не пережил перезагрузку");
		ServerPlayer p = player(test, new Vec3(-67, 70, 190));
		CompoundTag view = Story.of(level).view(level, p);
		var places = view.getList("Places", Tag.TAG_COMPOUND);
		boolean foundThird = false;
		for (int i = 0; i < places.size(); i++) {
			CompoundTag pl = places.getCompound(i);
			if (pl.getString("Kind").equals(Sites.TOWERS) && pl.getInt("X") == 652 && pl.getInt("Z") == 727 && !pl.getBoolean("Seen")) {
				foundThird = true;
			}
		}
		test.assertTrue(foundThird, "третья вышка не видна в Places после перезагрузки: " + places);
		// без потушенных посещённых вышек NetWay/NetFar указывает прямо на услышанную третью вышку
		fresh(level, 1000);
		ru.slaviki.horror.story.StoryTestAccess.hear(level, Sites.TOWERS, 652, 727);
		reload(level);
		CompoundTag pure = Story.of(level).view(level, p);
		test.assertTrue(pure.contains("NetWay") && pure.contains("NetFar") && !pure.getBoolean("NetDark") && pure.getInt("NetFar") >= 850,
				"нет стрелки на третью вышку: " + pure);
		leave(test, p);
		fresh(level, 1000);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_13_sector")
	public void castleDirectionAfterSectorWithFourNotes(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level, 24000L * 16 + 1000);
		story.setAct(level, 3);
		ServerPlayer p = player(test, test.absoluteVec(new Vec3(2, 2, 2)));
		for (int i = 0; i < 4; i++) {
			ru.slaviki.horror.story.StoryTestAccess.giveNote(level, i);
		}
		test.assertTrue(ru.slaviki.horror.story.StoryTestAccess.sector(level), "sector() отказал в акте 3");
		test.assertTrue(story.done(Task.HEAR_SECTOR), "HEAR_SECTOR не закрылся");
		CompoundTag view = story.view(level, p);
		test.assertTrue(view.getBoolean("CastleKnown"), "CastleKnown false после HEAR_SECTOR");
		test.assertTrue(Sites.find(level, Sites.CASTLE) == null || (view.contains("Castle") && ru.slaviki.horror.story.StoryTestAccess.knows(level, Sites.CASTLE)), "нет направления на замок: " + view);
		leave(test, p);
		fresh(level, 1000);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_13_tails", timeoutTicks = 120)
	public void patienceAdvanceKeepsTailsAndGivesNote65(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		fresh(level, 24000L * 10 + 1000);
		ServerPlayer p = player(test, test.absoluteVec(new Vec3(2, 2, 2)));
		test.runAfterDelay(25, () -> {
			Story story = Story.of(level);
			test.assertTrue(story.act() == 2, "терпение не перевело акт 1 -> 2 на 11-й день: " + story.act());
			CompoundTag view = story.view(level, p);
			var tails = view.getList("Tails", Tag.TAG_COMPOUND);
			test.assertTrue(tails.size() == 2 && tails.getCompound(0).getString("Id").equals(Task.FIND_TOWER.id())
					&& tails.getCompound(1).getString("Id").equals(Task.READ_NOTE.id()), "хвосты неверны: " + tails);
			test.assertTrue(view.contains("Lead"), "нет Lead в view");
			story.finish(level, Task.THREE_TOWERS);
		});
		test.runAfterDelay(55, () -> {
			Story story = Story.of(level);
			test.assertTrue(story.notes().contains(65), "записка 65 не выдалась автоматически после THREE_TOWERS: " + story.notes());
			leave(test, p);
			fresh(level, 1000);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_13_board")
	public void boardKeepsTwoSlotsCapsAtFourAndIgnoresUnknown(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level, 1000);
		ServerPlayer p = player(test, test.absoluteVec(new Vec3(2, 2, 2)));
		CompoundTag broken = new CompoundTag();
		CompoundTag unk = new CompoundTag();
		unk.putString("Id", "FUTURE_OUTING");
		broken.put("Far", unk);
		ru.slaviki.horror.story.StoryTestAccess.loadBoard(level, broken);
		test.assertTrue(story.board().far() == null, "незнакомый Id не проигнорирован");

		ru.slaviki.horror.story.StoryTestAccess.boardTick(level);
		test.assertTrue(story.board().far() != null || story.board().near() != null, "доска пуста после tick");
		var farOuting = new ru.slaviki.horror.story.Outing[]{
				ru.slaviki.horror.story.Outing.WELL_LIGHT, ru.slaviki.horror.story.Outing.ZIP_RIDE,
				ru.slaviki.horror.story.Outing.SCRATCHED, ru.slaviki.horror.story.Outing.WELL_LIGHT};
		for (int i = 0; i < 4; i++) {
			ru.slaviki.horror.story.StoryTestAccess.setSlot(level, true, farOuting[i]);
			switch (i) {
				case 0, 3 -> ru.slaviki.horror.story.StoryTestAccess.wellLit(level, p.blockPosition());
				case 1 -> ru.slaviki.horror.story.StoryTestAccess.zipArrived(level, p);
				case 2 -> ru.slaviki.horror.story.StoryTestAccess.scratched(level);
			}
		}
		test.assertTrue(story.board().doneToday(Story.day(level)) == 4, "закрыто за день: " + story.board().doneToday(Story.day(level)));
		ru.slaviki.horror.story.StoryTestAccess.boardTick(level);
		test.assertTrue(story.board().far() == null, "после лимита 4 выдалась 5-я вылазка");
		reload(level);
		test.assertTrue(Story.of(level).board().doneToday(Story.day(level)) == 4, "счёт доски не пережил перезагрузку");
		leave(test, p);
		fresh(level, 1000);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_13_halves")
	public void outingConditionsSoloAndDuo(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level, 1000);
		leave(test, level.getServer().getPlayerList().getPlayers().toArray(ServerPlayer[]::new));
		ServerPlayer a = player(test, test.absoluteVec(new Vec3(2, 2, 2)));
		ru.slaviki.horror.story.StoryTestAccess.setSlot(level, false, ru.slaviki.horror.story.Outing.TWO_HALVES);
		CompoundTag solo = story.view(level, a).getCompound("Board").getCompound("Near");
		test.assertTrue(solo.getBoolean("HalfBoth") && solo.contains("X") && solo.contains("Z"), "в соло нет обоих координат TWO_HALVES: " + solo);
		ServerPlayer b = player(test, test.absoluteVec(new Vec3(4, 2, 2)));
		CompoundTag va = story.view(level, a).getCompound("Board").getCompound("Near");
		CompoundTag vb = story.view(level, b).getCompound("Board").getCompound("Near");
		test.assertTrue(!va.getString("Half").isEmpty() && !vb.getString("Half").isEmpty() && !va.getString("Half").equals(vb.getString("Half")),
				"вдвоём дали одинаковые половины: " + va + " / " + vb);
		leave(test, a, b);
		fresh(level, 1000);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_13_night")
	public void boardNightDoesNotOverrideShift(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level, 24000L * 5 + 12000);
		List<Shift.Sign> signs = new ArrayList<>();
		Shift.SIGN.register((where, sign, about) -> signs.add(sign));
		ru.slaviki.horror.story.StoryTestAccess.boardNight(level, Shift.Sign.HUNT);
		int first = signs.size();
		test.assertTrue(first >= 1, "первый board.night не подал знак");
		ru.slaviki.horror.story.StoryTestAccess.boardNight(level, Shift.Sign.HUNT);
		test.assertTrue(signs.size() == first, "board.night сработал дважды за день");
		level.setDayTime(24000L * 6 + 12000);
		story.shift().force(level, Shift.Kind.CACHE, 0, false);
		int afterShift = signs.size();
		ru.slaviki.horror.story.StoryTestAccess.boardNight(level, Shift.Sign.HUNT);
		test.assertTrue(signs.size() == afterShift, "board.night перебил сообщение Shift");
		fresh(level, 1000);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_13_epilogue")
	public void postWinSlabGivesNote68(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level, 24000L * 25 + 1000);
		BlockPos pos = test.absolutePos(new BlockPos(3, 2, 3));
		level.setBlock(pos, StoryInit.SARCOPHAGUS.defaultBlockState(), 3);
		story.setTomb(pos);
		ru.slaviki.horror.story.StoryTestAccess.markWon(level);
		ServerPlayer p = player(test, pos.above().getCenter());
		Tomb.take(p, pos);
		test.assertTrue(story.done(Task.OWN_NAMES) && story.notes().contains(68), "плита после победы не дала записку 68: " + story.notes());
		test.assertTrue(p.getInventory().items.stream().anyMatch(st -> Integer.valueOf(68).equals(st.get(StoryInit.NOTE_ID))), "записка 68 не в инвентаре");
		leave(test, p);
		fresh(level, 1000);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_13_legacy")
	public void legacyDay17Act2LoadsWithLeadAndBoard(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		level.setDayTime(24000L * 16 + 1000);
		CompoundTag old = new CompoundTag();
		old.putInt("Act", 2);
		old.putBoolean("Won", false);
		old.putInt("Most", 2);
		var done = new net.minecraft.nbt.ListTag();
		done.add(net.minecraft.nbt.StringTag.valueOf("FIND_TOWER"));
		done.add(net.minecraft.nbt.StringTag.valueOf("READ_NOTE"));
		done.add(net.minecraft.nbt.StringTag.valueOf("START_GENERATOR"));
		old.put("Done", done);
		old.putIntArray("Notes", new int[]{0, 1, 2, 3});
		Story loaded = Story.load(old, level.registryAccess());
		level.getDataStorage().set("slaviki_story", loaded);
		ServerPlayer p = player(test, test.absoluteVec(new Vec3(2, 2, 2)));
		ru.slaviki.horror.story.StoryTestAccess.boardTick(level);
		CompoundTag view = loaded.view(level, p);
		test.assertTrue(!view.getCompound("Lead").getString("Id").isEmpty(), "пустой Lead на старом мире: " + view);
		test.assertTrue(view.getCompound("Board").contains("Far") || view.getCompound("Board").contains("Near"), "пустая доска на старом мире: " + view);
		leave(test, p);
		fresh(level, 1000);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_places_again", skyAccess = true)
	public void supperAgainCanBeResolved(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		fresh(level, 1000);
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				test.setBlock(x, 1, z, Blocks.DIRT);
			}
		}
		ServerPlayer p = player(test, test.absoluteVec(new Vec3(2, 2, 2)));
		BlockPos mugs = ru.slaviki.horror.story.StoryTestAccess.place(level, Errand.SUPPER, p, true);
		test.assertTrue(mugs != null, "стол again не поставился");
		ru.slaviki.horror.story.StoryTestAccess.second(level, p);
		level.setBlock(mugs, Blocks.AIR.defaultBlockState(), 3);
		ru.slaviki.horror.story.StoryTestAccess.second(level, p);
		test.assertTrue(Story.of(level).duty().save().getCompound("Places").getInt("State") == 1, "уборка кружек не закрыла supper_again");
		leave(test, p);
		fresh(level, 1000);
		test.succeed();
	}

	/** Story.view() отдаёт явные X/Z для Lead, вылазок, Relics, Net и незабранного тела */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_13_coords")
	public void journalViewIncludesCoordinates(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level, 24000L * 6 + 1000);
		ru.slaviki.horror.story.StoryTestAccess.hear(level, Sites.TOWERS, 652, 727);
		ServerPlayer p = player(test, new Vec3(0, 70, 0));
		ru.slaviki.horror.home.DeathTrack.onDeath(p, true);
		CompoundTag view = story.view(level, p);
		test.assertTrue(view.contains("NetX") && view.contains("NetZ") && view.getInt("NetX") == 652 && view.getInt("NetZ") == 727,
				"нет NetX/NetZ: " + view);
		test.assertTrue(view.contains("LastDeath", Tag.TAG_COMPOUND) && view.getCompound("LastDeath").contains("X") && view.getCompound("LastDeath").contains("Z"),
				"нет LastDeath в view: " + view);
		leave(test, p);
		fresh(level, 1000);
		test.succeed();
	}
}
