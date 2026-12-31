package ru.slaviki.tests;

import java.util.List;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import ru.slaviki.horror.story.CableBlock;
import ru.slaviki.horror.story.DeviceBlock;
import ru.slaviki.horror.story.FuseBoxBlock;
import ru.slaviki.horror.story.Generator;
import ru.slaviki.horror.story.GeneratorBlock;
import ru.slaviki.horror.story.LightSwitchBlock;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.story.RadioStation;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.StoryTestAccess;
import ru.slaviki.horror.story.Towers;
import ru.slaviki.horror.voice.Air;
import ru.slaviki.horror.voice.Voice;

/** Электричество и станция в самодельном доме: генератор во дворе, щиток, два выключателя, лампы и рация внутри. */
public class PowerTests implements FabricGameTest {
	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper test, BlockPos at) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5);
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

	/** Дом: всё считается от угла комнаты */
	private record House(BlockPos at) {
		BlockPos generator() {
			return at.offset(0, 0, 18);
		}

		BlockPos radio() {
			return at.offset(2, 0, 2);
		}

		BlockPos box() {
			return at.offset(0, 1, 1);
		}

		BlockPos first() {
			return at.offset(1, 1, 1);
		}

		BlockPos second() {
			return at.offset(5, 1, 1);
		}

		BlockPos lamp() {
			return at.offset(3, 3, 2);
		}

		List<BlockPos> all() {
			return List.of(generator(), radio(), box(), first(), second(), lamp());
		}
	}

	private static void put(ServerLevel level, BlockPos pos, BlockState state) {
		level.getChunk(pos);
		level.setBlock(pos, state, 3);
	}

	private static House house(ServerLevel level, BlockPos at) {
		level.setDayTime(1000);
		level.getDataStorage().set("slaviki_story", new Story());
		level.getDataStorage().set("slaviki_story_towers", new Towers());
		House house = new House(at);
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, 0, 0), at.offset(6, 3, 3))) {
			put(level, pos.immutable(), Blocks.AIR.defaultBlockState());
		}
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, 0, 0), at.offset(6, 2, 0))) {
			put(level, pos.immutable(), Blocks.OAK_PLANKS.defaultBlockState());
		}
		put(level, house.generator(), StoryInit.GENERATOR.defaultBlockState());
		put(level, house.radio(), StoryInit.RADIO.defaultBlockState());
		put(level, house.box(), StoryInit.FUSE_BOX.defaultBlockState().setValue(DeviceBlock.FACING, Direction.SOUTH));
		put(level, house.first(), StoryInit.LIGHT_SWITCH.defaultBlockState().setValue(DeviceBlock.FACING, Direction.SOUTH));
		put(level, house.second(), StoryInit.LIGHT_SWITCH.defaultBlockState().setValue(DeviceBlock.FACING, Direction.SOUTH));
		put(level, house.lamp(), Blocks.WAXED_EXPOSED_COPPER_BULB.defaultBlockState());
		return house;
	}

	private static void start(ServerPlayer player, House house) {
		for (var part : List.of(StoryInit.COIL, StoryInit.LAMP, StoryInit.FUSE)) {
			Generator.insert(player, house.generator(), new ItemStack(part));
		}
		Generator.insert(player, house.generator(), new ItemStack(Items.COAL, 8));
		Generator.crank(player, house.generator());
	}

	/** ПКМ пустой рукой */
	private static void use(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.serverLevel();
		level.getBlockState(pos).useWithoutItem(level, player, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
	}

	private static boolean on(ServerLevel level, BlockPos lamp) {
		return level.getBlockState(lamp).getValue(CopperBulbBlock.LIT);
	}

	private static Towers.Tower tower(ServerLevel level, House house) {
		return Towers.of(level).byDevice(house.radio());
	}

	private static void reload(ServerLevel level) {
		level.getDataStorage().set("slaviki_story_towers", Towers.load(Towers.of(level).save(new CompoundTag(), level.registryAccess()), level.registryAccess()));
	}

	private static void clear(GameTestHelper test, House house) {
		ServerLevel level = test.getLevel();
		for (BlockPos pos : house.all()) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		}
		for (BlockPos pos : BlockPos.betweenClosed(house.at().offset(-1, 0, 0), house.at().offset(6, 2, 0))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		}
		test.assertTrue(Towers.of(level).all().isEmpty(), "дом разобран, а вышка осталась: " + Towers.of(level).all().size());
		level.getEntitiesOfClass(ItemEntity.class, new AABB(house.at()).inflate(24)).forEach(ItemEntity::discard);
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_power_house", timeoutTicks = 300)
	public void houseHasPowerAndSwitches(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		House house = house(level, test.absolutePos(new BlockPos(2, 2, 2)));
		ServerPlayer first = player(test, house.at().offset(2, 0, 3)), second = player(test, house.at().offset(3, 0, 3));
		test.assertTrue(Towers.of(level).all().size() == 1, "дом распался на части: " + Towers.of(level).all().size());
		test.assertTrue(Towers.why(level, tower(level, house)) != null, "без генератора не объясняет, почему темно");
		start(first, house);
		test.runAfterDelay(15, () -> {
			test.assertTrue(on(level, house.lamp()) && level.getBlockState(house.radio()).getValue(DeviceBlock.LIT), "дом без света");
			test.assertTrue(level.getBlockState(house.generator()).getValue(GeneratorBlock.FUEL) == 4, "окошко топлива");
			use(first, house.first());
			test.assertTrue(!on(level, house.lamp()) && !level.getBlockState(house.first()).getValue(LightSwitchBlock.ON)
					&& !level.getBlockState(house.second()).getValue(LightSwitchBlock.ON), "первый выключатель не погасил комнату");
			use(second, house.second());
			test.assertTrue(on(level, house.lamp()), "второй выключатель не работает как проходной");
			use(second, house.second());
			reload(level);
		});
		test.runAfterDelay(40, () -> {
			test.assertTrue(!on(level, house.lamp()), "после перезагрузки мира погашенная лампа горит");
			use(first, house.first());
			test.assertTrue(on(level, house.lamp()), "после перезагрузки выключатель молчит");
			use(first, house.box());
			test.assertTrue(!tower(level, house).alive() && !level.getBlockState(house.box()).getValue(FuseBoxBlock.ON), "рубильник не выключился");
			test.assertTrue(tower(level, house).engine() && level.getBlockState(house.generator()).getValue(DeviceBlock.LIT), "генератор заглох от рубильника");
		});
		test.runAfterDelay(80, () -> {
			test.assertTrue(!on(level, house.lamp()) && !level.getBlockState(house.radio()).getValue(DeviceBlock.LIT), "рубильник выключен, а ток есть");
			RadioStation.open(first, house.radio());
			test.assertTrue(!RadioStation.watching(first.getUUID()), "станция открылась без тока");
			use(second, house.box());
			test.assertTrue(tower(level, house).alive(), "рубильник не включился");
		});
		test.runAfterDelay(120, () -> {
			test.assertTrue(on(level, house.lamp()), "после рубильника лампа не вернулась");
			Towers towers = Towers.of(level);
			test.assertTrue(towers.blow(level, tower(level, house)), "предохранитель не выбило");
			test.assertTrue(!tower(level, house).alive() && level.getBlockState(house.box()).getValue(FuseBoxBlock.BLOWN), "выбило, а ток есть");
			ItemStack fuse = new ItemStack(StoryInit.FUSE, 2);
			first.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, fuse);
			level.getBlockState(house.box()).useItemOn(fuse, level, first, net.minecraft.world.InteractionHand.MAIN_HAND,
					new BlockHitResult(house.box().getCenter(), Direction.SOUTH, house.box(), false));
			test.assertTrue(tower(level, house).alive() && fuse.getCount() == 1, "новый предохранитель не помог");
			test.assertTrue(!towers.blow(level, tower(level, house)), "выбивает чаще раза в десять минут");
			use(first, house.first());
			level.setBlock(house.first(), Blocks.AIR.defaultBlockState(), 3);
			level.setBlock(house.second(), Blocks.AIR.defaultBlockState(), 3);
		});
		test.runAfterDelay(160, () -> {
			test.assertTrue(on(level, house.lamp()), "выключатели сломаны, а комната навсегда темна");
			use(first, house.box());
			level.setBlock(house.box(), Blocks.AIR.defaultBlockState(), 3);
			test.assertTrue(tower(level, house).alive(), "щиток сломан при выключенном рубильнике, а тока нет");
			tower(level, house).reserve = 0;
			level.setBlock(house.generator(), Blocks.AIR.defaultBlockState(), 3);
		});
		test.runAfterDelay(200, () -> {
			test.assertTrue(!on(level, house.lamp()) && !level.getBlockState(house.radio()).getValue(DeviceBlock.LIT), "без генератора всё горит");
			leave(test, first, second);
			clear(test, house);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_power_station", timeoutTicks = 300)
	public void twoPlayersShareStation(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		House house = house(level, test.absolutePos(new BlockPos(2, 2, 2)));
		BlockPos radio = house.radio();
		ServerPlayer first = player(test, house.at().offset(2, 0, 3)), second = player(test, house.at().offset(3, 0, 3));
		start(first, house);
		test.runAfterDelay(15, () -> {
			use(first, radio);
			use(second, radio);
			test.assertTrue(RadioStation.watching(first.getUUID()) && RadioStation.watching(second.getUUID()), "станция не открылась обоим");
			RadioStation.act(first, radio, RadioStation.TALK, 1);
			test.assertTrue(!Voice.current().air.talking(first.getUUID()), "говорит в выключенную");
			RadioStation.act(first, radio, RadioStation.POWER, 1);
			BlockState state = level.getBlockState(radio);
			test.assertTrue(state.getValue(RadioBlock.ON), "тумблер: " + state);
			CompoundTag view = RadioStation.view(level, radio);
			test.assertTrue(view.getInt("Air") == 0 && view.getList("Towers", Tag.TAG_COMPOUND).isEmpty(), "вид станции: " + view);
			RadioStation.act(first, radio, RadioStation.TALK, 1);
			view = RadioStation.view(level, radio);
			test.assertTrue(Voice.current().air.talking(first.getUUID()) && view.getInt("Air") > 5900 && view.getString("Who").equals(first.getScoreboardName()), "кнопка эфира не работает: " + view);
			RadioStation.act(second, radio, RadioStation.TALK, 1);
			test.assertTrue(!Voice.current().air.talking(first.getUUID()) && !Voice.current().air.talking(second.getUUID()), "второе нажатие не остановило эфир");
			RadioStation.act(second, radio, RadioStation.TALK, 1);
			RadioStation.act(second, radio, RadioStation.CLOSE, 0);
			test.assertTrue(Voice.current().air.talking(second.getUUID()) && !RadioStation.watching(second.getUUID()), "закрыл экран, и эфир пропал");
			use(second, radio);
		});
		test.runAfterDelay(25, () -> {
			test.assertTrue(Voice.current().air.talking(second.getUUID()), "эфир не держится сам");
			second.kill();
			first.moveTo(radio.getX() + 30, radio.getY(), radio.getZ());
		});
		test.runAfterDelay(35, () -> {
			test.assertTrue(!Voice.current().air.talking(second.getUUID()) && !RadioStation.watching(second.getUUID()), "погибший всё у станции");
			test.assertTrue(!RadioStation.watching(first.getUUID()) && !Voice.current().air.talking(first.getUUID()), "ушёл, а всё говорит");
			RadioStation.act(first, radio, RadioStation.TALK, 1);
			test.assertTrue(!Voice.current().air.talking(first.getUUID()), "жмёт кнопку издалека");
			first.moveTo(radio.getX() + .5, radio.getY(), radio.getZ() + 1.5);
			use(first, radio);
			RadioStation.act(first, radio, RadioStation.TALK, 1);
			RadioStation.ghost(level, radio, RadioStation.KNOCKS);
			level.setBlock(radio, Blocks.AIR.defaultBlockState(), 3);
		});
		test.runAfterDelay(75, () -> {
			test.assertTrue(!Voice.current().air.talking(first.getUUID()) && !RadioStation.watching(first.getUUID()), "станцию сломали посреди передачи");
			put(level, radio, StoryInit.RADIO.defaultBlockState().setValue(RadioBlock.ON, true));
		});
		test.runAfterDelay(100, () -> {
			use(first, radio);
			RadioStation.act(first, radio, RadioStation.TALK, 1);
			test.assertTrue(Voice.current().air.talking(first.getUUID()), "новая станция не работает");
			leave(test, first);
		});
		test.runAfterDelay(110, () -> {
			test.assertTrue(!Voice.current().air.talking(first.getUUID()), "вышел из игры, а ключ стучит");
			leave(test, second);
			clear(test, house);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_power_unload", timeoutTicks = 200)
	public void stateSurvivesUnload(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		House house = house(level, test.absolutePos(new BlockPos(2, 2, 2)));
		ServerPlayer player = player(test, house.at().offset(2, 0, 3));
		start(player, house);
		use(player, house.first());
		use(player, house.box());
		// кусок мира выгружают и загружают: блок-сущности снова сообщают о себе, состояние берётся из сохранения
		reload(level);
		Towers.Tower tower = tower(level, house);
		test.assertTrue(!tower.breaker && tower.dark.contains(house.lamp()) && tower.boxes.contains(house.box()) && tower.switches.size() == 2,
				"после загрузки забыто состояние щитка и выключателей");
		test.runAfterDelay(30, () -> {
			// пока куска не было, блоки остались со старыми значениями; загрузка блок-сущности должна всё поправить
			level.setBlock(house.lamp(), level.getBlockState(house.lamp()).setValue(CopperBulbBlock.LIT, true), 3);
			level.setBlock(house.radio(), level.getBlockState(house.radio()).setValue(DeviceBlock.LIT, true), 3);
			ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.invoker().onLoad(level.getBlockEntity(house.radio()), level);
		});
		test.runAfterDelay(45, () -> {
			test.assertTrue(!on(level, house.lamp()) && !level.getBlockState(house.radio()).getValue(DeviceBlock.LIT), "после загрузки куска всё горит без тока");
			use(player, house.box());
			test.assertTrue(tower(level, house).alive() && !on(level, house.lamp()), "рубильник зажёг выключенную лампу");
			leave(test, player);
			clear(test, house);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_power_drop", timeoutTicks = 100)
	public void devicesDropAndCraft(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		House house = house(level, test.absolutePos(new BlockPos(2, 2, 2)));
		ServerPlayer player = player(test, house.at().offset(2, 0, 3));
		start(player, house);
		level.getEntitiesOfClass(ItemEntity.class, new AABB(house.at()).inflate(24)).forEach(ItemEntity::discard);
		// стену убрали - щиток упал сам
		level.destroyBlock(house.box().north(), false);
		test.assertTrue(level.getBlockState(house.box()).isAir(), "щиток висит в воздухе");
		for (BlockPos pos : List.of(house.first(), house.radio(), house.generator())) {
			level.destroyBlock(pos, true);
		}
		List<ItemStack> dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(house.at()).inflate(24)).stream().map(ItemEntity::getItem).toList();
		for (var item : List.of(StoryInit.FUSE_BOX.asItem(), StoryInit.LIGHT_SWITCH.asItem(), StoryInit.RADIO.asItem(), StoryInit.GENERATOR.asItem(),
				StoryInit.COIL, StoryInit.LAMP, StoryInit.FUSE)) {
			test.assertTrue(dropped.stream().anyMatch(stack -> stack.is(item)), "не выпало: " + item);
		}
		var lever = new ItemStack(Items.LEVER);
		var grid = CraftingInput.of(1, 3, List.of(lever, new ItemStack(Items.GOLD_NUGGET), new ItemStack(Items.COPPER_INGOT)));
		test.assertTrue(level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).isPresent(), "нет рецепта выключателя");
		ItemStack iron = new ItemStack(Items.IRON_INGOT);
		var box = CraftingInput.of(3, 3, List.of(iron, iron, iron, iron, new ItemStack(StoryInit.FUSE), iron, iron, lever, iron));
		test.assertTrue(level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, box, level).isPresent(), "нет рецепта щитка");
		leave(test, player);
		clear(test, house);
		test.succeed();
	}

	/** Провод сам заворачивает: пол - стена - потолок, и вокруг внешнего угла */
	@GameTest(template = EMPTY_STRUCTURE)
	public void cableBendsAroundCorners(GameTestHelper test) {
		for (int y = 1; y <= 4; y++) {
			test.setBlock(4, y, 3, Blocks.STONE);
		}
		test.setBlock(3, 1, 3, Blocks.STONE);
		test.setBlock(2, 1, 3, Blocks.STONE);
		test.setBlock(5, 4, 3, Blocks.STONE);
		BlockState cable = StoryInit.CABLE.defaultBlockState();
		test.setBlock(2, 2, 3, cable);
		test.setBlock(3, 2, 3, cable);
		test.setBlock(3, 3, 3, cable.setValue(CableBlock.WALL, Direction.EAST));
		test.setBlock(3, 4, 3, cable.setValue(CableBlock.WALL, Direction.EAST));
		test.setBlock(4, 5, 3, cable);
		test.setBlock(5, 5, 3, cable);
		String floor = test.getBlockState(new BlockPos(3, 2, 3)).toString(), wall = test.getBlockState(new BlockPos(3, 3, 3)).toString(),
				edge = test.getBlockState(new BlockPos(3, 4, 3)).toString(), top = test.getBlockState(new BlockPos(4, 5, 3)).toString();
		test.assertTrue(floor.contains("b=climb") && floor.contains("d=flat"), "на полу у стены: " + floor);
		test.assertTrue(wall.contains("a=flat") && wall.contains("c="), "на стене: " + wall);
		test.assertTrue(edge.contains("a=flat") && top.contains("d=flat") && top.contains("b=flat"), "на внешнем углу: " + edge + " " + top);
		test.setBlock(4, 3, 3, Blocks.AIR);
		test.assertTrue(test.getBlockState(new BlockPos(3, 3, 3)).isAir(), "провод висит без стены");
		test.succeed();
	}

	/** Заглушённый чужой рукой генератор: света нет, вторая попытка не раньше срока, люди заводят заново */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_cut")
	public void generatorCanBeCut(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		House house = house(level, test.absolutePos(new BlockPos(1, 60, 1)));
		ServerPlayer player = player(test, house.at());
		start(player, house);
		Towers towers = Towers.of(level);
		Towers.Tower tower = towers.byDevice(house.generator());
		test.assertTrue(tower.alive() && towers.lights(level).containsKey(tower.at()), "не завелось или не светит издалека");
		test.assertTrue(towers.cut(level, tower) && !tower.alive() && towers.lights(level).isEmpty(), "свет остался");
		int fuel = tower.fuel;
		Generator.crank(player, house.generator());
		test.assertTrue(tower.alive() && tower.fuel == fuel, "не завели заново");
		test.assertTrue(!towers.cut(level, tower) && tower.alive(), "заглушил второй раз подряд");
		leave(test, player);
		house.all().forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3));
		test.succeed();
	}

	/** Обрыв линии: свет гаснет, номер столбика честный, сращивается с любого конца пролёта; не чинили - к утру само */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_line")
	public void brokenLineIsSplicedByHand(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		House house = house(level, test.absolutePos(new BlockPos(1, 60, 1)));
		List<BlockPos> posts = new java.util.ArrayList<>();
		ServerPlayer player = player(test, house.at());
		try {
			start(player, house);
			for (int i = 0; i < 6; i++) {
				BlockPos post = house.at().offset(12 + i * 13, 0, 2);
				level.setChunkForced(post.getX() >> 4, post.getZ() >> 4, true);
				put(level, post.below(), Blocks.STONE.defaultBlockState());
				put(level, post, StoryInit.WAYMARK.defaultBlockState().setValue(ru.slaviki.horror.story.PropBlock.FACING, Direction.EAST));
				posts.add(post);
			}
			Towers.Tower tower = tower(level, house);
			test.assertTrue(tower.alive() && StoryTestAccess.span(level, tower) == 6, "вышка " + tower.alive() + ", столбиков " + StoryTestAccess.span(level, tower));
			int number = StoryTestAccess.snap(level, tower);
			test.assertTrue(number >= 3 && number <= 6 && !tower.alive() && !on(level, house.lamp()), "не оборвалось: " + number);
			BlockPos broken = posts.get(number - 1);
			test.assertTrue(level.getBlockState(broken).getValue(ru.slaviki.horror.story.trail.WaymarkBlock.CUT), "провод на месте");
			use(player, house.box());
			use(player, house.box());
			test.assertTrue(!tower(level, house).alive(), "щиток включился при обрыве");
			reload(level);
			test.assertTrue(tower(level, house).severed == number, "обрыв забылся");
			// с дальнего конца пролёта, а у последнего столбика - с него самого
			use(player, number < 6 ? posts.get(number) : broken);
			if (!tower(level, house).breaker) {
				use(player, house.box());
			}
			test.assertTrue(tower(level, house).alive() && on(level, house.lamp()), "срастили, а тока нет");
			test.assertTrue(!level.getBlockState(broken).getValue(ru.slaviki.horror.story.trail.WaymarkBlock.CUT), "провод всё ещё лежит");
			Towers.of(level).sever(level, tower(level, house), broken, number);
			test.assertTrue(!tower(level, house).alive(), "второй обрыв не погасил");
			level.setDayTime(24000 + 500);
			test.runAfterDelay(45, () -> {
				boolean healed = tower(level, house).alive();
				clearLine(level, posts);
				leave(test, player);
				house.all().forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3));
				test.assertTrue(healed, "к утру не вернулось");
				test.succeed();
			});
		} catch (RuntimeException e) {
			clearLine(level, posts);
			leave(test, player);
			throw e;
		}
	}

	private static void clearLine(ServerLevel level, List<BlockPos> posts) {
		for (BlockPos post : posts) {
			level.setBlock(post, Blocks.AIR.defaultBlockState(), 3);
			level.setChunkForced(post.getX() >> 4, post.getZ() >> 4, false);
		}
	}
}
