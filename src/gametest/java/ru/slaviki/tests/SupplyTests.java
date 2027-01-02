package ru.slaviki.tests;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.GearState;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.story.DeviceBlock;
import ru.slaviki.horror.story.Generator;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.story.RadioStation;
import ru.slaviki.horror.story.Status;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.StoryNet;
import ru.slaviki.horror.story.Terminal;
import ru.slaviki.horror.story.Towers;

/** Снабжение: каждый рецепт мода собирается на верстаке, резерв рации честный, подпись у прицела говорит правду */
public class SupplyTests implements FabricGameTest {
	/** За этим надо идти в Ад или Край: само вещество или то, что без него не собрать */
	private static final Set<String> FAR = Set.of("blaze", "quartz", "glowstone", "nether", "magma_cream", "ghast", "soul_", "crimson", "warped", "basalt",
			"blackstone", "shroomlight", "wither", "chorus", "purpur", "shulker", "end_", "dragon", "elytra", "copper_bulb", "redstone_lamp", "comparator",
			"observer", "daylight_detector", "brewing_stand", "ender_eye", "ender_chest", "beacon", "crying_obsidian", "respawn_anchor", "lodestone");

	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper test, BlockPos at) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5);
		return player;
	}

	private static void leave(ServerPlayer player) {
		player.server.getPlayerList().remove(player);
	}

	private static boolean far(ItemStack stack) {
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return FAR.stream().anyMatch(word -> word.equals("end_") ? id.startsWith(word) : id.contains(word));
	}

	// ---------- рецепты ----------

	/** Файл рецепта с ошибкой игра молча выбрасывает, поэтому сверяем с файлами, а не со списком игры */
	private static Set<String> files() throws IOException {
		Set<String> found = new TreeSet<>();
		Path data = FabricLoader.getInstance().getModContainer("slavikihorror").orElseThrow().findPath("data").orElseThrow();
		try (var all = Files.walk(data)) {
			all.filter(path -> path.toString().endsWith(".json")).map(data::relativize).filter(path -> path.getNameCount() == 3 && path.getName(1).toString().equals("recipe"))
					.forEach(path -> found.add(path.getName(0) + ":" + path.getName(2).toString().replace(".json", "")));
		}
		return found;
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void everyRecipeCrafts(GameTestHelper test) throws IOException {
		ServerLevel level = test.getLevel();
		ServerPlayer player = player(test, test.absolutePos(new BlockPos(1, 2, 1)));
		// чертежи второй главы закрыты до сюжета, здесь проверяем сами рецепты
		ru.slaviki.horror.ride.Unlocks.open(level.getServer(), "all");
		var manager = level.getRecipeManager();
		List<String> wrong = new ArrayList<>();
		Set<String> files = files();
		test.assertTrue(files.size() >= 78 && files.contains("slaviki_story:lamp"), "файлов рецептов: " + files.size());
		for (String id : files) {
			RecipeHolder<?> recipe = manager.byKey(net.minecraft.resources.ResourceLocation.parse(id)).orElse(null);
			if (recipe == null) {
				wrong.add(id + ": игра не прочла");
				continue;
			}
			if (!player.getRecipeBook().contains(recipe)) {
				wrong.add(id + ": нет в книге рецептов");
			}
			List<Ingredient> parts = recipe.value().getIngredients();
			int wide = recipe.value() instanceof ShapedRecipe shaped ? shaped.getWidth() : 3;
			CraftingMenu bench = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, player.blockPosition()));
			for (int i = 0; i < parts.size(); i++) {
				Ingredient part = parts.get(i);
				if (part == Ingredient.EMPTY) {
					continue;
				}
				ItemStack pick = java.util.Arrays.stream(part.getItems()).filter(stack -> !far(stack)).findFirst().orElse(ItemStack.EMPTY);
				if (pick.isEmpty() || pick.is(Items.BARRIER)) {
					wrong.add(id + ": взять негде " + java.util.Arrays.toString(part.getItems()));
				}
				bench.getSlot(1 + i / wide * 3 + i % wide).set(pick.copyWithCount(1));
			}
			ItemStack made = bench.getSlot(0).getItem(), want = recipe.value().getResultItem(level.registryAccess());
			if (!ItemStack.isSameItem(made, want) || made.getCount() != want.getCount()) {
				wrong.add(id + ": вышло " + made + " вместо " + want);
			}
		}
		leave(player);
		test.assertTrue(wrong.isEmpty(), "рецепты: " + wrong);
		test.succeed();
	}

	// ---------- резерв ----------

	private record Post(BlockPos at) {
		BlockPos terminal() {
			return at;
		}

		BlockPos radio() {
			return at.east();
		}

		BlockPos lamp() {
			return at.east(2);
		}

		BlockPos box() {
			return at.offset(1, 0, 3);
		}

		BlockPos generator() {
			return at.offset(3, 0, 1);
		}
	}

	private static Post post(ServerLevel level, BlockPos at) {
		level.setDayTime(1000);
		level.getDataStorage().set("slaviki_story", new Story());
		level.getDataStorage().set("slaviki_story_towers", new Towers());
		Post post = new Post(at);
		for (BlockPos pos : BlockPos.betweenClosed(at, at.offset(3, 1, 4))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		}
		level.setBlock(at.offset(1, 0, 4), Blocks.OAK_PLANKS.defaultBlockState(), 3);
		level.setBlock(post.terminal(), StoryInit.TERMINAL.defaultBlockState(), 3);
		level.setBlock(post.radio(), StoryInit.RADIO.defaultBlockState().setValue(RadioBlock.ON, true), 3);
		level.setBlock(post.lamp(), Blocks.WAXED_EXPOSED_COPPER_BULB.defaultBlockState(), 3);
		level.setBlock(post.box(), StoryInit.FUSE_BOX.defaultBlockState(), 3);
		level.setBlock(post.generator(), StoryInit.GENERATOR.defaultBlockState(), 3);
		return post;
	}

	private static void start(ServerPlayer player, Post post) {
		for (var part : List.of(StoryInit.COIL, StoryInit.LAMP, StoryInit.FUSE)) {
			Generator.insert(player, post.generator(), new ItemStack(part));
		}
		Generator.insert(player, post.generator(), new ItemStack(Items.COAL, 3));
		Generator.crank(player, post.generator());
	}

	private static void clear(ServerLevel level, Post post) {
		for (BlockPos pos : BlockPos.betweenClosed(post.at(), post.at().offset(3, 1, 4))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		}
		level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(post.at()).inflate(12)).forEach(net.minecraft.world.entity.Entity::discard);
	}

	private static void use(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.serverLevel();
		level.getBlockState(pos).useWithoutItem(level, player, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
	}

	private static boolean lit(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).getValue(DeviceBlock.LIT);
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_reserve", timeoutTicks = 200)
	public void radioOutlivesTheLight(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Post post = post(level, test.absolutePos(new BlockPos(2, 2, 2)));
		ServerPlayer player = player(test, post.at().offset(1, 0, 2));
		start(player, post);
		Towers towers = Towers.of(level);
		Towers.Tower tower = towers.byDevice(post.radio());
		test.assertTrue(tower.alive() && tower.fuel == Towers.FULL && tower.reserve == 0, "три угля - полный бак, резерв пуст: " + tower.fuel + ", " + tower.reserve);
		towers.burn(level, 6000);
		test.assertTrue(tower.reserve == 3000, "за пять минут накопилось " + tower.reserve);
		towers.burn(level, 6000);
		test.assertTrue(tower.reserve == Towers.RESERVE && tower.fuel == Towers.FULL - 12000, "за десять минут накопилось " + tower.reserve);
		test.runAfterDelay(15, () -> {
			test.assertTrue(level.getBlockState(post.lamp()).getValue(CopperBulbBlock.LIT), "лампа не горит при токе");
			use(player, post.box());
			int full = tower.reserve;
			test.assertTrue(!tower.alive() && tower.engine() && lit(level, post.radio()) && lit(level, post.terminal()) && !lit(level, post.box()), "рубильник вниз: рация и терминал должны жить, щиток нет");
			towers.burn(level, 2000);
			test.assertTrue(tower.reserve == full - 2000, "генератор крутится вхолостую, а резерв " + tower.reserve);
			for (int i = 0; i < 20; i++) {
				use(player, post.box());
			}
			test.assertTrue(!tower.alive() && tower.reserve == full - 2000, "рубильником нащёлкали резерв " + tower.reserve);
		});
		test.runAfterDelay(50, () -> {
			test.assertTrue(!level.getBlockState(post.lamp()).getValue(CopperBulbBlock.LIT) && towers.lights(level).keySet().stream().noneMatch(p -> p.closerThan(post.lamp(), 8)), "лампы горят от резерва");
			int lines = tower.tape.size();
			Terminal.act(player, post.terminal(), StoryNet.WRITE, "мы без света");
			test.assertTrue(tower.tape.size() == lines + 1, "терминал на резерве не пишет");
			RadioStation.open(player, post.radio());
			test.assertTrue(RadioStation.watching(player.getUUID()), "рация на резерве не открылась");

			CompoundTag saved = towers.save(new CompoundTag(), level.registryAccess());
			test.assertTrue(Towers.load(saved, level.registryAccess()).byDevice(post.radio()).reserve == tower.reserve, "резерв не сохранился");
			CompoundTag old = saved.getList("Towers", Tag.TAG_COMPOUND).getCompound(0);
			old.remove("Reserve");
			Towers.Tower before = Towers.load(saved, level.registryAccess()).byDevice(post.radio());
			test.assertTrue(before.reserve == Towers.RESERVE && before.fuel == tower.fuel, "старый мир с работающим генератором: " + before.reserve + ", " + before.fuel);
			old.putBoolean("Running", false);
			test.assertTrue(Towers.load(saved, level.registryAccess()).byDevice(post.radio()).reserve == 0, "старый мир с заглохшим генератором");
		});
		test.runAfterDelay(65, () -> {
			test.assertTrue(RadioStation.watching(player.getUUID()), "экран рации закрылся, хотя резерв есть");
			towers.burn(level, Towers.RESERVE);
			test.assertTrue(tower.reserve == 0 && !tower.talks(), "резерв не кончился");
		});
		test.runAfterDelay(85, () -> {
			test.assertTrue(!lit(level, post.radio()) && !lit(level, post.terminal()) && !RadioStation.watching(player.getUUID()), "резерв кончился, а рация живёт");
			use(player, post.box());
			towers.burn(level, tower.fuel + 1000);
			test.assertTrue(tower.fuel == 0 && !tower.running && tower.reserve == Towers.RESERVE - 1000, "уголь кончился за ночь: резерв " + tower.reserve);
			// блок угля больше бака: лишнее возвращается
			player.getInventory().clearContent();
			ItemStack block = new ItemStack(Items.COAL_BLOCK);
			Generator.insert(player, post.generator(), block);
			test.assertTrue(block.isEmpty() && tower.fuel == Towers.FULL && player.getInventory().countItem(Items.COAL) == 6, "сдача с блока: " + player.getInventory().countItem(Items.COAL));
			clear(level, post);
			leave(player);
			test.succeed();
		});
	}

	// ---------- батарейки и подпись ----------

	private static List<String> keys(ServerPlayer player, BlockPos pos) {
		return Status.ask(player, pos).stream().map(Component::getContents)
				.map(text -> text instanceof TranslatableContents words ? words.getKey().substring(words.getKey().lastIndexOf('.') + 1) : "?").toList();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_status", timeoutTicks = 100)
	public void statusTellsTheTruth(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Post post = post(level, test.absolutePos(new BlockPos(2, 2, 2)));
		ServerPlayer player = player(test, post.at().offset(1, 0, 2));
		BlockPos camera = post.at().offset(0, 0, 3), sensor = post.at().offset(0, 0, 4);
		test.assertTrue(keys(player, post.generator()).equals(List.of("engine_dry", "missing")), "пустой генератор: " + keys(player, post.generator()));
		test.assertTrue(keys(player, post.radio()).equals(List.of("missing")), "рация без тока: " + keys(player, post.radio()));
		start(player, post);
		Towers towers = Towers.of(level);
		test.assertTrue(keys(player, post.generator()).equals(List.of("engine")) && keys(player, post.box()).equals(List.of("box"))
				&& keys(player, post.terminal()).equals(List.of("on", "reserve")), "под током: " + keys(player, post.generator()) + keys(player, post.box()) + keys(player, post.terminal()));
		towers.burn(level, 4000);
		use(player, post.box());
		test.assertTrue(keys(player, post.generator()).equals(List.of("engine", "breaker_off")) && keys(player, post.box()).equals(List.of("box_off", "box_flip"))
				&& keys(player, post.radio()).equals(List.of("on_reserve", "reserve")), "рубильник вниз: " + keys(player, post.generator()) + keys(player, post.box()) + keys(player, post.radio()));

		// камеры прежних тестов тоже считаются соседями
		GearState.of(level.getServer()).tablets().forEach(tablet -> tablet.cams.clear());
		level.setBlock(camera, Things.TRIPOD.defaultBlockState(), 3);
		BlockState wall = Things.SENSOR_BLOCK.defaultBlockState();
		level.setBlock(sensor, wall, 2 | 16);
		TripodEntity tripod = (TripodEntity) level.getBlockEntity(camera);
		tripod.setCharge(TripodEntity.CAPACITY);
		test.assertTrue(keys(player, camera).equals(List.of("charge", "unlinked")) && keys(player, sensor).equals(List.of("sensor_idle", "sensor_need")), "камера: " + keys(player, camera) + keys(player, sensor));
		tripod.setCharge(0);
		test.assertTrue(keys(player, camera).equals(List.of("flat", "flat_need")), "севшая камера: " + keys(player, camera));
		test.assertTrue(keys(player, post.at().offset(1, 0, 4)).isEmpty(), "подпись у досок");
		player.moveTo(post.at().getX() + 30, post.at().getY(), post.at().getZ());
		test.assertTrue(keys(player, post.generator()).isEmpty(), "ответил издалека");

		// батарейки хватает на вечер, четыре часа игры
		for (var item : List.of(Things.TABLET, Things.HEADCAM, Things.CAMERA_ITEM, Things.MARKER_ITEM)) {
			test.assertTrue(Battery.capacity(new ItemStack(item)) >= 20 * 60 * 60 * 4, item + " сядет раньше: " + Battery.capacity(new ItemStack(item)));
		}
		clear(level, post);
		leave(player);
		test.succeed();
	}
}
