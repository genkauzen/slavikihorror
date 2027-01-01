package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Хитрости игроков: на каждую у него разумный ответ */
public class WitTests implements FabricGameTest {
	private static final BlockPos DOOR = new BlockPos(3, 2, 5);

	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper test, BlockPos at) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.getAbilities().invulnerable = true;
		Vec3 pos = test.absoluteVec(Vec3.atBottomCenterOf(at));
		player.moveTo(pos.x, pos.y, pos.z);
		return player;
	}

	private static Intruder body(GameTestHelper test, BlockPos at) {
		Intruder body = IntruderInit.TYPE.create(test.getLevel());
		Vec3 pos = test.absoluteVec(Vec3.atBottomCenterOf(at));
		body.moveTo(pos.x, pos.y, pos.z, 0, 0);
		test.getLevel().addFreshEntity(body);
		return body;
	}

	/** Мир тестов живёт между прогонами: сначала чисто, потом пол */
	private static void clear(GameTestHelper test) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 7, 7, 7)) {
			test.setBlock(pos, pos.getY() == 1 ? Blocks.OBSIDIAN : Blocks.AIR);
		}
		test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(BlockPos.ZERO)).inflate(12)).forEach(ItemEntity::discard);
	}

	/** Коробка 5x4x4 с человеком внутри, вход в западной стене */
	private static void box(GameTestHelper test, Block wall) {
		for (BlockPos pos : BlockPos.betweenClosed(3, 2, 3, 7, 5, 7)) {
			boolean shell = pos.getX() == 3 || pos.getX() == 7 || pos.getZ() == 3 || pos.getZ() == 7 || pos.getY() == 5;
			test.setBlock(pos, shell ? wall : Blocks.AIR);
		}
	}

	private static void ironDoor(GameTestHelper test) {
		var door = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
		BlockPos at = test.absolutePos(DOOR);
		test.getLevel().setBlock(at, door, 18);
		test.getLevel().setBlock(at.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 18);
	}

	private record Hunt(ServerPlayer target, Intruder body, HuntAct act) {
		void end(GameTestHelper test) {
			body.discard();
			test.getLevel().getServer().getPlayerList().remove(target);
			clear(test);
		}
	}

	private static Hunt hunt(GameTestHelper test) {
		return hunt(test, new BlockPos(1, 2, 2));
	}

	private static Hunt hunt(GameTestHelper test, BlockPos from) {
		ServerPlayer target = player(test, new BlockPos(5, 2, 5));
		Intruder body = body(test, from);
		HuntAct act = new HuntAct(Stage.of(test.getLevel(), target, null, true), body.position());
		act.begin(body);
		body.senses().hint(target, 1);
		return new Hunt(target, body, act);
	}

	/** Железная дверь даёт время, но не навсегда, и остаётся целой на полу */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 620, skyAccess = true, batch = "slaviki_wit1")
	public void ironDoorBuysTime(GameTestHelper test) {
		clear(test);
		box(test, Blocks.OBSIDIAN);
		ironDoor(test);
		Hunt hunt = hunt(test);
		int[] fell = {0};
		test.onEachTick(() -> {
			if (test.getTick() % 20 == 0 && fell[0] == 0) {
				hunt.body.senses().hint(hunt.target, 1);
			}
			if (fell[0] == 0 && !test.getBlockState(DOOR).is(Blocks.IRON_DOOR)) {
				fell[0] = (int) test.getTick();
			}
		});
		test.runAfterDelay(600, () -> {
			boolean dropped = !test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(DOOR)).inflate(4), i -> i.getItem().is(Items.IRON_DOOR)).isEmpty();
			hunt.end(test);
			test.assertTrue(fell[0] >= Breach.IRON_DOOR, "дверь упала на тике " + fell[0]);
			test.assertTrue(dropped, "дверь пропала совсем");
			test.succeed();
		});
	}

	private static void force(GameTestHelper test, boolean on) {
		for (int x = -36; x <= 12; x += 12) {
			for (int z = -12; z <= 20; z += 16) {
				BlockPos at = test.absolutePos(new BlockPos(x, 2, z));
				test.getLevel().setChunkForced(at.getX() >> 4, at.getZ() >> 4, on);
			}
		}
	}

	/** Повторы для приёмки, см. DoubleTests.repeats */
	@net.minecraft.gametest.framework.GameTestGenerator
	public java.util.Collection<net.minecraft.gametest.framework.TestFunction> repeats() {
		return DoubleTests.times("wittests.repeat.far", 760, this::comesToALockedHouse);
	}

	/** Издалека пролома не видно: он подходит к запертому дому, а не уходит, раз шесть секунд никого не видел */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 760, skyAccess = true, batch = "slaviki_wit_far")
	public void comesToALockedHouse(GameTestHelper test) {
		clear(test);
		force(test, true);
		BlockPos.betweenClosed(-19, 1, -5, 13, 1, 12).forEach(pos -> {
			test.setBlock(pos, Blocks.STONE);
			for (int y = 1; y <= 4; y++) {
				test.setBlock(pos.above(y), Blocks.AIR);
			}
		});
		box(test, Blocks.OBSIDIAN);
		ironDoor(test);
		Hunt[] hunt = new Hunt[1];
		boolean[] fell = new boolean[1];
		test.runAfterDelay(20, () -> hunt[0] = hunt(test, new BlockPos(-17, 2, 3)));      // дальний край успевает ожить
		StringBuilder story = new StringBuilder();      // чем он был занят: по одной строке тест не разобрать
		test.onEachTick(() -> {
			fell[0] |= !test.getBlockState(DOOR).is(Blocks.IRON_DOOR);
			if (hunt[0] != null && test.getTick() % 40 == 0) {
				var at = hunt[0].body.position().subtract(Vec3.atLowerCornerOf(test.absolutePos(BlockPos.ZERO)));
				var trace = hunt[0].body.senses().of(hunt[0].target);
				var heard = trace.where.subtract(Vec3.atLowerCornerOf(test.absolutePos(BlockPos.ZERO)));
				story.append(" | %d %s в %.0f %.0f %.0f, думает %.0f %.0f %.0f ±%.0f".formatted(test.getTick(), hunt[0].act.state().split(",")[0], at.x, at.y, at.z, heard.x, heard.y, heard.z, trace.error));
			}
		});
		test.runAfterDelay(740, () -> {
			String state = hunt[0].act.state();
			hunt[0].end(test);
			force(test, false);
			BlockPos.betweenClosed(-19, 1, -5, 13, 1, 12).forEach(pos -> test.setBlock(pos, Blocks.AIR));
			test.assertTrue(fell[0], "к железной двери так и не подошёл: " + state + story);
			test.succeed();
		});
	}

	/** Кнопка снаружи открывает и ему: дверь не ломает, а входит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 420, skyAccess = true, batch = "slaviki_wit2")
	public void pressesTheButton(GameTestHelper test) {
		clear(test);
		box(test, Blocks.OBSIDIAN);
		ironDoor(test);
		test.setBlock(new BlockPos(2, 3, 4), Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.WALL).setValue(ButtonBlock.FACING, Direction.WEST));
		Hunt hunt = hunt(test);
		boolean[] seen = new boolean[2];
		test.onEachTick(() -> {
			if (test.getTick() % 20 == 0 && !seen[0]) {
				hunt.body.senses().hint(hunt.target, 1);
			}
			seen[0] |= test.getBlockState(DOOR).is(Blocks.IRON_DOOR) && test.getBlockState(DOOR).getValue(DoorBlock.OPEN);
			seen[1] |= !hunt.body.isRemoved() && hunt.body.getX() > test.absolutePos(DOOR).getX() + .6;
		});
		test.runAfterDelay(400, () -> {
			boolean whole = test.getBlockState(DOOR).is(Blocks.IRON_DOOR);
			hunt.end(test);
			test.assertTrue(seen[0], "не нажал кнопку");
			test.assertTrue(seen[1], "открыл и не вошёл");
			test.assertTrue(whole, "сломал дверь, которую мог открыть");
			test.succeed();
		});
	}

	/** Из всех стен выбирает самую слабую; обсидиан не берёт */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_wit3")
	public void takesTheWeakestWall(GameTestHelper test) {
		clear(test);
		box(test, Blocks.OBSIDIAN);
		ServerLevel level = test.getLevel();
		Intruder body = body(test, new BlockPos(1, 2, 2));
		Vec3 to = test.absoluteVec(Vec3.atBottomCenterOf(new BlockPos(5, 2, 5)));
		try {
			test.assertTrue(Breach.plan(level, body, to) == null, "взял обсидиан");
			test.assertTrue(Breach.toll(level, test.absolutePos(new BlockPos(3, 2, 5))) > 1000, "обсидиан по силам");
			test.setBlock(new BlockPos(3, 2, 4), Blocks.STONE_BRICKS);
			test.setBlock(new BlockPos(3, 3, 4), Blocks.STONE_BRICKS);
			int stone = Breach.toll(level, test.absolutePos(new BlockPos(3, 2, 4)));
			test.setBlock(new BlockPos(3, 2, 6), Blocks.GLASS);
			int glass = Breach.toll(level, test.absolutePos(new BlockPos(3, 2, 6)));
			test.setBlock(new BlockPos(3, 3, 6), Blocks.OAK_PLANKS);
			int planks = Breach.toll(level, test.absolutePos(new BlockPos(3, 3, 6)));
			test.assertTrue(glass < planks && planks < stone, "стекло " + glass + ", доски " + planks + ", камень " + stone);
			test.assertTrue(Breach.plan(level, body, to) != null, "есть стекло, а он стоит");
		} finally {
			body.discard();
			clear(test);
		}
		test.succeed();
	}

	/** Снежок отвлекает дважды, на третий раз он понимает, откуда кидали */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_wit4")
	public void thrownThingsDistract(GameTestHelper test) {
		clear(test);
		ServerLevel level = test.getLevel();
		ServerPlayer target = player(test, new BlockPos(1, 2, 7));
		Intruder body = body(test, new BlockPos(6, 2, 1));
		try {
			Senses senses = body.senses();
			Vec3 lands = test.absoluteVec(new Vec3(7, 2, 5));
			Snowball ball = new Snowball(level, target);
			ball.setPos(lands);
			Senses.Trace trace = senses.of(target);
			for (int i = 1; i <= 3; i++) {
				trace.heard = -1000;
				senses.handleGameEvent(level, holder(GameEvent.PROJECTILE_LAND), GameEvent.Context.of(ball), lands);
				test.assertTrue(trace.where != null && trace.where.distanceTo(lands) < .1 == i < 3, "бросок " + i + ": " + trace.where);
			}
			test.assertTrue(trace.where.distanceTo(target.position()) < lands.distanceTo(target.position()), "не понял, откуда бросали");
			// по шерсти не слышно, по камню слышно
			trace.where = null;
			test.setBlock(new BlockPos(1, 1, 7), Blocks.WHITE_WOOL);
			target.setOnGround(true);
			senses.handleGameEvent(level, holder(GameEvent.STEP), GameEvent.Context.of(target), target.position());
			test.assertTrue(trace.where == null, "услышал шаг по шерсти");
		} finally {
			body.discard();
			level.getServer().getPlayerList().remove(target);
			clear(test);
		}
		test.succeed();
	}

	private static Holder<GameEvent> holder(Holder<GameEvent> event) {
		return event;
	}

	/** Музыка уводит его от людей: приходит и вынимает пластинку. Второй раз на ту же не идёт */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 520, skyAccess = true, batch = "slaviki_wit5")
	public void musicLures(GameTestHelper test) {
		clear(test);
		BlockPos at = new BlockPos(6, 2, 6);
		test.setBlock(at, Blocks.JUKEBOX);
		ServerLevel level = test.getLevel();
		JukeboxBlockEntity box = (JukeboxBlockEntity) level.getBlockEntity(test.absolutePos(at));
		box.setTheItem(new ItemStack(Items.MUSIC_DISC_13));
		ServerPlayer target = player(test, new BlockPos(1, 2, 7));
		target.moveTo(target.getX() + 60, target.getY(), target.getZ());      // далеко и не слышно
		Intruder body = body(test, new BlockPos(1, 2, 1));
		HuntAct act = new HuntAct(Stage.of(level, target, null, true), body.position());
		act.begin(body);
		boolean[] out = {false};
		test.onEachTick(() -> out[0] |= box.getTheItem().isEmpty());
		test.runAfterDelay(500, () -> {
			body.discard();
			level.getServer().getPlayerList().remove(target);
			clear(test);
			test.assertTrue(out[0], "музыку не тронул");
			test.succeed();
		});
	}

	/** Собаку чужим лицом не обмануть, ничья собака молчит */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_wit6")
	public void petsKnowHim(GameTestHelper test) {
		clear(test);
		ServerPlayer owner = player(test, new BlockPos(1, 2, 7));
		Intruder body = body(test, new BlockPos(5, 2, 5));
		var own = test.spawn(EntityType.WOLF, new BlockPos(2, 2, 2));
		var wild = test.spawn(EntityType.WOLF, new BlockPos(2, 2, 4));
		var horse = test.spawn(EntityType.HORSE, new BlockPos(7, 2, 2));
		try {
			test.assertTrue(Pets.horses(test.getLevel(), body).isEmpty(), "дикая лошадь его чует");
			horse.setTamed(true);
			test.assertTrue(Pets.horses(test.getLevel(), body).contains(horse), "своя лошадь его не чует");
			own.tame(owner);
			var near = Pets.near(test.getLevel(), body);
			test.assertTrue(near.contains(own) && !near.contains(wild), "чуют: " + near);
		} finally {
			own.discard();
			horse.discard();
			wild.discard();
			body.discard();
			test.getLevel().getServer().getPlayerList().remove(owner);
			clear(test);
		}
		test.succeed();
	}
}
