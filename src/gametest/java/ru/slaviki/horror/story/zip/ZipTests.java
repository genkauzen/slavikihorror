package ru.slaviki.horror.story.zip;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.story.StoryInit;

/** Канатный спуск: сел, приехал, вдвоём, спрыгнул, опору сломали, вышел из игры */
public class ZipTests implements FabricGameTest {
	private static final int LONG = 30, HIGH = 14;

	/** Башенка на HIGH блоков и пол внизу; возвращает верхнюю половину верхней опоры */
	private static BlockPos line(GameTestHelper test) {
		var level = test.getLevel();
		BlockPos ground = test.absolutePos(new BlockPos(2, 1, 0));
		for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-3, 0, -3), ground.offset(3, 0, LONG + 4))) {
			level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
			for (int up = 1; up < HIGH + 6; up++) {
				level.setBlock(pos.above(up), Blocks.AIR.defaultBlockState(), 2);
			}
		}
		// дальний конец троса за краем пробного участка: без этого там ничего не движется
		for (int z = ground.getZ() - 4 >> 4; z <= ground.getZ() + LONG + 8 >> 4; z++) {
			level.setChunkForced(ground.getX() >> 4, z, true);
		}
		level.setBlock(ground.above(HIGH), Blocks.STONE.defaultBlockState(), 2);
		level.setBlock(ground.offset(0, HIGH, -1), Blocks.STONE.defaultBlockState(), 2);
		BlockPos top = post(test, ground.above(HIGH + 1)), low = post(test, ground.offset(0, 1, LONG));
		((ZipPost) level.getBlockEntity(top)).tie(low);
		return top;
	}

	private static BlockPos post(GameTestHelper test, BlockPos foot) {
		var state = StoryInit.ZIP_POST.defaultBlockState().setValue(ZipPostBlock.FACING, Direction.SOUTH);
		test.getLevel().setBlock(foot, state, 2);
		test.getLevel().setBlock(foot.above(), state.setValue(ZipPostBlock.HALF, DoubleBlockHalf.UPPER), 3);
		return foot.above();
	}

	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper test, BlockPos top) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.moveTo(top.getX() + .5, top.getY() - 1, top.getZ() - .5);
		return player;
	}

	private static void leave(ServerPlayer... players) {
		for (ServerPlayer player : players) {
			player.server.getPlayerList().remove(player);
		}
	}

	private static double ground(GameTestHelper test) {
		return test.absolutePos(new BlockPos(2, 2, 0)).getY();
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_zip_a")
	public void ridesDownAndStandsOnGround(GameTestHelper test) {
		BlockPos top = line(test);
		ServerPlayer player = player(test, top);
		test.assertTrue(Zip.ride(test.getLevel(), top, player), "не поехал");
		double[] last = {player.getY()};
		test.onEachTick(() -> {
			if (player.getVehicle() instanceof ZipRoller) {
				test.assertTrue(player.getY() <= last[0] + .01, "поехал вверх");
				last[0] = player.getY();
			}
		});
		test.succeedWhen(() -> {
			test.assertTrue(!player.isPassenger(), "ещё едет, " + player.position());
			test.assertTrue(Math.abs(player.getY() - ground(test)) < .6, "не на земле: " + player.position());
			test.assertTrue(Math.abs(player.getZ() - (top.getZ() + LONG)) < 4, "не у нижней опоры: " + player.position());
			test.assertTrue(player.getHealth() == player.getMaxHealth(), "ушибся");
			test.assertTrue(test.getLevel().getEntitiesOfClass(ZipRoller.class, new AABB(top).inflate(60)).isEmpty(), "ролик остался висеть");
			leave(player);
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 500, batch = "slaviki_zip_b")
	public void twoRideOneAfterAnother(GameTestHelper test) {
		BlockPos top = line(test);
		ServerPlayer first = player(test, top), second = player(test, top);
		test.assertTrue(Zip.ride(test.getLevel(), top, first), "первый не поехал");
		test.assertTrue(!Zip.ride(test.getLevel(), top, second), "второй сел первому на голову");
		boolean[] both = {false};
		test.onEachTick(() -> {
			if (!second.isPassenger() && second.getY() > top.getY() - 2) {
				Zip.ride(test.getLevel(), top, second);
			}
			if (first.getVehicle() instanceof ZipRoller a && second.getVehicle() instanceof ZipRoller b) {
				both[0] = true;
				test.assertTrue(a.travel() - b.travel() > 1.2, "второй налетел на первого");
			}
		});
		test.succeedWhen(() -> {
			test.assertTrue(both[0] && !first.isPassenger() && !second.isPassenger(), "ещё едут");
			test.assertTrue(first.getY() < ground(test) + .6 && second.getY() < ground(test) + .6, "кто-то наверху");
			leave(first, second);
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_zip_c")
	public void jumpsOffWithShiftUnhurt(GameTestHelper test) {
		BlockPos top = line(test);
		ServerPlayer player = player(test, top);
		player.setShiftKeyDown(true);
		test.assertTrue(!Zip.ride(test.getLevel(), top, player), "присевший сел и тут же упал бы");
		player.setShiftKeyDown(false);
		test.assertTrue(Zip.ride(test.getLevel(), top, player), "не поехал");
		test.runAfterDelay(15, () -> player.setShiftKeyDown(true));
		test.runAfterDelay(18, () -> {
			test.assertTrue(!player.isPassenger(), "Shift не отпускает");
			test.assertTrue(player.getY() > ground(test) + 4, "спрыгнул не в воздухе: " + player.getY());
			land(test, player);
		});
		finish(test, player, 19);
	}

	/** Упасть с высоты, как это сделал бы настоящий игрок: пакетов у проверочного нет, падение считаем за него */
	private static void land(GameTestHelper test, ServerPlayer player) {
		test.assertTrue(Zip.soft(player), "падение не смягчено");
		player.causeFallDamage((float) (player.getY() - ground(test)) + 10, 1, player.damageSources().fall());
		test.assertTrue(player.getHealth() == player.getMaxHealth(), "разбился: " + player.getHealth());
		test.assertTrue(((ru.slaviki.horror.fall.Downed) player).slaviki$down() == 0, "сбит с ног");
		player.moveTo(player.getX(), ground(test), player.getZ());
		player.setOnGround(true);
	}

	/** Постоял на земле - дальше падает, как все. Шаги заводятся заранее: добавленные на ходу проверка выполняет дважды */
	private static void finish(GameTestHelper test, ServerPlayer player, int after) {
		test.runAfterDelay(after + 20, () -> {
			test.assertTrue(!Zip.soft(player), "бережёт от падений и дальше");
			leave(player);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_zip_d")
	public void brokenPostDropsRiderUnhurt(GameTestHelper test) {
		BlockPos top = line(test);
		ServerPlayer player = player(test, top);
		test.assertTrue(Zip.ride(test.getLevel(), top, player), "не поехал");
		test.runAfterDelay(15, () -> test.getLevel().destroyBlock(top.offset(0, -HIGH - 1, LONG), true));
		finish(test, player, 30);
		test.runAfterDelay(29, () -> {
			var level = test.getLevel();
			test.assertTrue(!player.isPassenger(), "висит на оборванном тросе");
			test.assertTrue(((ZipPost) level.getBlockEntity(top)).to() == null && !level.getBlockState(top).getValue(ZipPostBlock.ROPE), "трос остался без опоры");
			int[] drops = new int[2];
			for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(top).inflate(50))) {
				drops[0] += item.getItem().is(StoryInit.ZIP_ROPE) ? item.getItem().getCount() : 0;
				drops[1] += item.getItem().is(StoryInit.ZIP_POST.asItem()) ? item.getItem().getCount() : 0;
			}
			test.assertTrue(drops[0] == 1 && drops[1] == 1, "выпало мотков " + drops[0] + ", опор " + drops[1]);
			land(test, player);
		});
	}

	/** Вышел на середине - вернулся на ту же середину */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_zip_e")
	public void rollerRemembersItsWay(GameTestHelper test) {
		BlockPos top = line(test);
		ServerPlayer player = player(test, top);
		Zip.ride(test.getLevel(), top, player);
		test.runAfterDelay(20, () -> {
			ZipRoller roller = (ZipRoller) player.getVehicle();
			CompoundTag saved = new CompoundTag();
			test.assertTrue(roller.save(saved), "ролик не сохраняется вместе с игроком");
			ZipRoller again = (ZipRoller) EntityType.create(saved, test.getLevel()).orElseThrow();
			test.assertTrue(Math.abs(again.travel() - roller.travel()) < .01 && again.rope().equals(roller.rope()), "забыл путь");
			leave(player);
		});
		test.runAfterDelay(24, () -> {
			test.assertTrue(test.getLevel().getEntitiesOfClass(ZipRoller.class, new AABB(top).inflate(60)).isEmpty(), "пустой ролик остался");
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100, batch = "slaviki_zip_f")
	public void ropeTiesTwoPostsHighToLow(GameTestHelper test) {
		var level = test.getLevel();
		BlockPos top = line(test), low = top.offset(0, -HIGH, LONG);
		((ZipPost) level.getBlockEntity(top)).tie(null);
		ServerPlayer player = player(test, top);
		ItemStack rope = new ItemStack(StoryInit.ZIP_ROPE, 3);
		player.setItemInHand(InteractionHand.MAIN_HAND, rope);
		// начали снизу: всё равно поедут сверху
		for (BlockPos pos : new BlockPos[]{low.below(), top}) {
			rope.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false)));
		}
		test.assertTrue(low.equals(((ZipPost) level.getBlockEntity(top)).to()) && ((ZipPost) level.getBlockEntity(low)).to() == null, "трос натянут не туда");
		test.assertTrue(rope.getCount() == 2 && !rope.has(StoryInit.ZIP_FROM), "моток не потрачен");
		test.assertTrue(!Rope.steep(top, top.offset(40, -1, 0)) && Rope.steep(top, top.offset(90, -10, 0)), "наклон считается не так");
		test.assertTrue(!Zip.ride(level, low, player), "поехал снизу вверх");
		for (int length = 5; length <= 96; length += 7) {
			Rope line = Rope.of(BlockPos.ZERO.above(100), new BlockPos(length, 100 - Math.max(2, (int) Math.ceil(length * .07)), 0));
			for (double part = 0; part < 1; part += .05) {
				test.assertTrue(line.at(part + .05).y < line.at(part).y, "трос длиной " + length + " местами идёт вверх");
			}
		}
		leave(player);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void bothRecipesWork(GameTestHelper test) {
		ItemStack iron = new ItemStack(Items.IRON_INGOT), fence = new ItemStack(Items.SPRUCE_FENCE), string = new ItemStack(Items.STRING), no = ItemStack.EMPTY;
		var level = test.getLevel();
		var post = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(1, 3, java.util.List.of(iron, fence, fence)), level);
		var rope = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(3, 3, java.util.List.of(no, string, no, string, iron, string, no, string, no)), level);
		test.assertTrue(post.isPresent() && post.get().value().getResultItem(level.registryAccess()).is(StoryInit.ZIP_POST.asItem()), "опора не собирается");
		test.assertTrue(rope.isPresent() && rope.get().value().getResultItem(level.registryAccess()).is(StoryInit.ZIP_ROPE), "трос не собирается");
		test.succeed();
	}
}
