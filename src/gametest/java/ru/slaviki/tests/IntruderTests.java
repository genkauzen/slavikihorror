package ru.slaviki.tests;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Hiding;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.fall.Down;
import ru.slaviki.horror.intruder.End;
import ru.slaviki.horror.intruder.Act;
import ru.slaviki.horror.intruder.House;
import ru.slaviki.horror.intruder.HuntAct;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.IntruderInit;
import ru.slaviki.horror.intruder.IntruderTestAccess;
import ru.slaviki.horror.intruder.Ledge;
import ru.slaviki.horror.intruder.Memory;
import ru.slaviki.horror.intruder.PeekAct;
import ru.slaviki.horror.intruder.ScarecrowAct;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.intruder.Stage;
import ru.slaviki.horror.intruder.Trick;

/** Intruder: честные глаза и уши, осанка, память, осмотр дома, кооп */
public class IntruderTests implements FabricGameTest {
	/** Просто стоит на месте */
	private static final class Still extends Act {
		private final Vec3 at;
		int runs;

		Still(GameTestHelper test, ServerPlayer target, Vec3 at) {
			super("still", test.getLevel(), target);
			this.at = at;
		}

		@Override
		public Vec3 stage() {
			return at;
		}

		/** Манекен: на подошедших не бросается, тесты проверяют тело, а не нрав */
		@Override
		protected boolean posing() {
			return true;
		}

		@Override
		protected void run() {
			runs++;
			me.look(at.add(0, 1.6, 10), 180);
		}
	}

	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper test, BlockPos at) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		Vec3 pos = test.absoluteVec(Vec3.atBottomCenterOf(at));
		player.moveTo(pos.x, pos.y, pos.z);
		return player;
	}

	private static void leave(GameTestHelper test, ServerPlayer player) {
		test.getLevel().getServer().getPlayerList().remove(player);
	}

	/** Соседние участки живут вместе с площадкой: уйдя в спящий, тело замерло бы, и тест ругал бы его зря */
	private static void awake(GameTestHelper test, boolean on) {
		if (!on) {
			return;       // соседу по пачке чанк ещё нужен, а после пачки движок отпустит всё сам
		}
		var middle = new net.minecraft.world.level.ChunkPos(test.absolutePos(new BlockPos(4, 2, 4)));
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				test.getLevel().setChunkForced(middle.x + x, middle.z + z, on);
			}
		}
	}

	private static void floor(GameTestHelper test) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				test.setBlock(x, 1, z, Blocks.STONE);
			}
		}
	}

	private static Intruder intruder(GameTestHelper test, BlockPos at, ServerPlayer target) {
		Intruder body = IntruderInit.TYPE.create(test.getLevel());
		Vec3 pos = test.absoluteVec(Vec3.atBottomCenterOf(at));
		body.moveTo(pos.x, pos.y, pos.z, 0, 0);
		body.setYBodyRot(0);
		body.setYHeadRot(0);
		new Still(test, target, pos).begin(body);
		test.getLevel().addFreshEntity(body);
		return body;
	}

	/** Голова наклоняется к тому, на что он смотрит: стандартный LookControl обнулял наклон каждый тик */
	@GameTest(template = EMPTY_STRUCTURE)
	public void headLooksDown(GameTestHelper test) {
		floor(test);
		ServerPlayer player = player(test, new BlockPos(6, 2, 6));
		Intruder body = intruder(test, new BlockPos(3, 2, 2), player);
		test.runAfterDelay(20, () -> {
			float pitch = body.getXRot();
			body.discard();
			leave(test, player);
			test.assertTrue(pitch > 5, "голова не наклонилась: " + pitch);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void sightIsHonest(GameTestHelper test) {
		Vec3 from = test.absoluteVec(new Vec3(1.5, 3.5, 4.5)), to = test.absoluteVec(new Vec3(6.5, 3.5, 4.5));
		var level = test.getLevel();
		test.assertTrue(Sight.clear(level, from, to), "не видит сквозь воздух");
		for (Block block : new Block[]{Blocks.GLASS, Blocks.GLASS_PANE, Blocks.IRON_BARS, Blocks.WHITE_STAINED_GLASS, Blocks.OAK_FENCE, Blocks.TORCH}) {
			test.setBlock(3, 3, 4, block);
			test.assertTrue(Sight.clear(level, from, to), "не видит сквозь " + block);
		}
		for (Block block : new Block[]{Blocks.STONE, Blocks.OAK_PLANKS, Blocks.BOOKSHELF}) {
			test.setBlock(3, 3, 4, block);
			test.assertTrue(!Sight.clear(level, from, to), "видит сквозь " + block);
		}
		test.setBlock(3, 3, 4, Blocks.OAK_LEAVES);
		test.assertTrue(Sight.clear(level, from, to), "один блок листвы закрыл всё");
		test.setBlock(4, 3, 4, Blocks.OAK_LEAVES);
		test.setBlock(5, 3, 4, Blocks.OAK_LEAVES);
		test.assertTrue(!Sight.clear(level, from, to), "густая крона прозрачна");
		for (int x = 3; x < 6; x++) {
			test.setBlock(x, 3, 4, Blocks.AIR);
		}
		var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST);
		test.setBlock(3, 3, 4, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		test.assertTrue(!Sight.clear(level, from, to), "видит сквозь низ двери");
		test.succeed();
	}

	/** Крадущийся за стеной неизвестен; шаг слышен, но место приблизительное */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 60)
	public void hearsButDoesNotCheat(GameTestHelper test) {
		floor(test);
		for (int x = 0; x < 8; x++) {
			for (int y = 2; y < 8; y++) {
				test.setBlock(x, y, 3, Blocks.STONE);
			}
		}
		ServerPlayer target = player(test, new BlockPos(6, 2, 6));
		ServerPlayer quiet = player(test, new BlockPos(2, 2, 6));
		Intruder body = intruder(test, new BlockPos(3, 2, 1), target);
		test.runAfterDelay(20, () -> {
			var trace = body.senses().of(quiet);
			test.assertTrue(trace.where == null && !trace.visible, "знает о том, кого не видел и не слышал");
			quiet.gameEvent(GameEvent.STEP);
			test.assertTrue(trace.where != null, "не услышал шаг за стеной");
			test.assertTrue(!body.senses().sees(quiet) && trace.error > 0, "услышал и сразу знает точное место");
			leave(test, target);
			leave(test, quiet);
			body.discard();
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 60)
	public void seesWhoStandsInFront(GameTestHelper test) {
		floor(test);
		ServerPlayer front = player(test, new BlockPos(3, 2, 6));
		Intruder body = intruder(test, new BlockPos(3, 2, 1), front);
		test.runAfterDelay(30, () -> {
			test.assertTrue(body.senses().sees(front), "не видит игрока в пяти блоках перед собой, заметность " + body.senses().of(front).notice);
			leave(test, front);
			body.discard();
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 80, skyAccess = true)
	public void foldsUnderLowRoof(GameTestHelper test) {
		floor(test);
		for (int x = 0; x < 4; x++) {
			for (int z = 0; z < 8; z++) {
				test.setBlock(x, 4, z, Blocks.STONE);
			}
		}
		ServerPlayer target = player(test, new BlockPos(7, 2, 7));
		Intruder low = intruder(test, new BlockPos(1, 2, 4), target);
		Intruder high = intruder(test, new BlockPos(6, 2, 4), target);
		test.runAfterDelay(30, () -> {
			test.assertTrue(low.bend() == 1, "под потолком 2 блока не сложился: " + low.bend());
			test.assertTrue(high.bend() == 0, "под небом согнулся: " + high.bend());
			leave(test, target);
			low.discard();
			high.discard();
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true)
	public void findsWindowsAndDoors(GameTestHelper test) {
		floor(test);
		for (int x = 2; x <= 6; x++) {
			for (int z = 3; z <= 7; z++) {
				boolean wall = x == 2 || x == 6 || z == 3 || z == 7;
				for (int y = 2; y <= 4; y++) {
					test.setBlock(x, y, z, wall ? Blocks.OAK_PLANKS : Blocks.AIR);
				}
				test.setBlock(x, 5, z, Blocks.OAK_PLANKS);
			}
		}
		test.setBlock(3, 3, 3, Blocks.GLASS);
		var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
		test.setBlock(5, 2, 3, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		test.setBlock(5, 3, 3, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		BlockPos bed = test.absolutePos(new BlockPos(4, 2, 5));
		House.Scan scan = new House.Scan(test.getLevel(), bed);
		for (int i = 0; i < 100 && !scan.tick(50); i++) {
			// порциями, как в игре
		}
		House house = scan.result();
		test.assertTrue(house != null && house.contains(bed), "не признал дом");
		test.assertTrue(!house.contains(test.absolutePos(new BlockPos(4, 2, 1))), "улица посчитана домом");
		long windows = house.openings.stream().filter(o -> o.kind() == House.Kind.WINDOW).count();
		test.assertTrue(windows == 1 && house.openings.size() == 2, "нашёл " + house.openings);
		var window = house.openings.stream().filter(o -> o.kind() == House.Kind.WINDOW).findFirst().orElseThrow();
		test.assertTrue(window.out() == Direction.NORTH && window.floor() == test.absolutePos(new BlockPos(0, 2, 0)).getY(), "окно не туда: " + window);
		// ночует не у себя: кровать далеко, а дом - тот, где он сейчас
		ServerPlayer guest = player(test, new BlockPos(4, 2, 5));
		guest.setRespawnPosition(test.getLevel().dimension(), bed.offset(60, 0, 60), 0, true, false);
		House visit = ru.slaviki.horror.intruder.IntruderTestAccess.look(test.getLevel(), guest);
		leave(test, guest);
		test.assertTrue(visit != null && visit.contains(bed), "дом, где гость ночует, не найден");
		test.succeed();
	}

	/** Выглянул - игрок видит глаз, спрятался - не видит ничего. С обеих сторон ствола. */
	@GameTest(template = EMPTY_STRUCTURE)
	public void trunkHidesAndShows(GameTestHelper test) {
		// высоко над соседними тестами: нужно 12 свободных блоков
		BlockPos tree = new BlockPos(4, 40, 4);
		for (int y = 0; y < 6; y++) {
			test.setBlock(tree.above(y), Blocks.OAK_LOG);
		}
		ServerPlayer player = player(test, tree.north(12));
		player.setYRot(0);
		player.setYHeadRot(0);
		player.setXRot(-8);
		Intruder body = intruder(test, tree, player);
		body.moveTo(body.getX(), body.getY(), body.getZ() + 1.5, 180, 0);
		body.setYBodyRot(180);
		for (float side : new float[]{-1, 1}) {
			body.peek(side * .01f);
			test.assertTrue(!Sight.looks(player, body.eyes(), 9), "спрятался, но виден, сторона " + side);
			for (float out : new float[]{.6f, 1}) {
				body.peek(side * out);
				test.assertTrue(Sight.looks(player, body.eyes(), 9), "выглянул на " + out + ", но не виден, сторона " + side);
			}
		}
		// с угла ствол шире: туда он выходит дальше
		player.moveTo(player.getX() + 9, player.getY(), player.getZ() + 3, 45, -8);
		Vec3 trunk = test.absoluteVec(Vec3.atBottomCenterOf(tree));
		Vec3 left = PeekAct.left(trunk, player.position());
		Vec3 spot = trunk.add(trunk.subtract(player.position()).multiply(1, 0, 1).normalize().scale(1.5));
		player.lookAt(EntityAnchorArgument.Anchor.EYES, trunk.add(0, 3, 0));
		for (float side : new float[]{-1, 1}) {
			Vec3 at = spot.add(left.scale(side * PeekAct.corner(trunk, player.position())));
			body.moveTo(at.x, at.y, at.z, 225, 0);
			body.setYBodyRot(225);
			body.peek(side * .6f);
			test.assertTrue(Sight.looks(player, body.eyes(), 9), "с угла выглянул, но не виден, сторона " + side);
		}
		for (int y = 0; y < 6; y++) {
			test.setBlock(tree.above(y), Blocks.AIR);
		}
		body.discard();
		leave(test, player);
		test.succeed();
	}

	private static HuntAct hunt(GameTestHelper test, ServerPlayer target, Intruder body) {
		HuntAct act = new HuntAct(Stage.of(test.getLevel(), target, null, true), body.position());
		act.begin(body);
		return act;
	}

	/** Увидел рядом - схватил, через секунду смерть именно от него; второй игрок цел */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, skyAccess = true)
	public void huntCatchesOnlyTarget(GameTestHelper test) {
		floor(test);
		ServerPlayer target = player(test, new BlockPos(4, 2, 6));
		ServerPlayer other = player(test, new BlockPos(0, 2, 0));
		for (int i = 0; i < 70; i++) {
			target.tick();      // проходит неуязвимость после входа
		}
		Intruder body = intruder(test, new BlockPos(4, 2, 2), target);
		strikes(test, target, 1);
		HuntAct act = hunt(test, target, body);
		test.succeedWhen(() -> {
			test.assertTrue(act.killed() && !target.isAlive(), "не поймал: " + body.position().distanceTo(target.position()) + " уходит " + act.leaves() + " видит "
					+ body.senses().sees(target) + " страх " + act.fear() + " жив " + target.isAlive() + " " + target.getAbilities().invulnerable + " " + target.isInvulnerable());
			test.assertTrue(other.isAlive(), "убил не того");
			leave(test, target);
			leave(test, other);
			body.discard();
		});
	}

	/** Сделать вид, что он уже ловил этого человека n раз */
	private static void strikes(GameTestHelper test, ServerPlayer player, int n) {
		for (int i = 0; i < n; i++) {
			IntruderTestAccess.struck(test.getLevel(), player);
		}
	}

	/** Первая поимка не убивает: ранит и отпускает, рана капает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300, skyAccess = true)
	public void firstCatchLetsGo(GameTestHelper test) {
		floor(test);
		ServerPlayer target = player(test, new BlockPos(4, 2, 6));
		for (int i = 0; i < 70; i++) {
			target.tick();
		}
		Intruder body = intruder(test, new BlockPos(4, 2, 2), target);
		HuntAct act = hunt(test, target, body);
		test.succeedWhen(() -> {
			test.assertTrue(target.isAlive() && !act.killed(), "убил при первой встрече");
			test.assertTrue(IntruderTestAccess.bleeds(test.getLevel(), target), "не ранил");
			test.assertTrue(!IntruderTestAccess.holds(act) && act.fear() > .5f, "ещё не отпустил, страх " + act.fear());
			test.assertTrue(target.getHealth() <= 7 && target.getHealth() > 0, "здоровье " + target.getHealth());
			leave(test, target);
			body.discard();
		});
	}

	/** Прощает один раз за всю игру: это помнит и мир после перезапуска */
	@GameTest(template = EMPTY_STRUCTURE)
	public void mercyIsSpentOnce(GameTestHelper test) {
		floor(test);
		ServerPlayer player = player(test, new BlockPos(4, 2, 4));
		test.assertTrue(!IntruderTestAccess.kills(test.getLevel(), player), "убивает с первого раза");
		strikes(test, player, 1);
		test.assertTrue(IntruderTestAccess.kills(test.getLevel(), player), "простил дважды");
		test.assertTrue(IntruderTestAccess.killsAfterReload(test.getLevel(), player), "после перезапуска снова прощает");
		leave(test, player);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_end_eat", timeoutTicks = 400, skyAccess = true)
	public void swallowsWhole(GameTestHelper test) {
		ends(test, End.EAT);
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_end_tear", timeoutTicks = 400, skyAccess = true)
	public void tearsApart(GameTestHelper test) {
		ends(test, End.TEAR);
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_end_drag", timeoutTicks = 400, skyAccess = true)
	public void dragsAway(GameTestHelper test) {
		ends(test, End.DRAG);
	}

	/** Каждая смерть доходит до конца, не раньше срока и именно та, что задумана */
	private static void ends(GameTestHelper test, End end) {
		floor(test);
		ServerPlayer target = player(test, new BlockPos(0, 2, 0));
		for (int i = 0; i < 70; i++) {
			target.tick();
		}
		strikes(test, target, 1);
		Intruder body = intruder(test, new BlockPos(3, 2, 3), target);
		HuntAct act = hunt(test, target, body);
		Act.forcedEnd = end;
		int[] held = new int[1];
		test.onEachTick(() -> held[0] += body.holdsVictim() && target.isAlive() ? 1 : 0);
		test.succeedWhen(() -> {
			test.assertTrue(act.killed() && !target.isAlive(), end + " не убил, держал " + held[0]);
			test.assertTrue(IntruderTestAccess.ending(act).equals("убил: " + end.name().toLowerCase(java.util.Locale.ROOT)), "другая смерть: " + IntruderTestAccess.ending(act));
			test.assertTrue(held[0] >= end.hit - 8, "слишком быстро: " + held[0]);
			Act.forcedEnd = null;
			leave(test, target);
			body.discard();
		});
	}

	/** Высоко упал - лежит и сам встаёт; с пяти блоков или на сено - нет */
	@GameTest(template = EMPTY_STRUCTURE)
	public void hardFallKnocksDown(GameTestHelper test) {
		floor(test);
		ServerPlayer player = player(test, new BlockPos(4, 2, 4));
		Down.landed(player, 5, 1);
		test.assertTrue(!Down.lies(player), "сбит с ног после пяти блоков");
		Down.landed(player, 20, .2f);
		test.assertTrue(!Down.lies(player), "сбит с ног на сене");
		Down.landed(player, 12, 1);
		test.assertTrue(Down.lies(player), "упал с двенадцати блоков и стоит");
		player.setOnGround(true);
		player.tick();
		player.doTick();
		test.assertTrue(player.getPose() == net.minecraft.world.entity.Pose.SWIMMING, "друзья видят его не лежащим: " + player.getPose());
		for (int i = 0; i < 90; i++) {
			player.doTick();
		}
		test.assertTrue(!Down.lies(player) && player.getPose() == net.minecraft.world.entity.Pose.STANDING, "не встал: " + player.getPose());
		leave(test, player);
		test.succeed();
	}

	/** Молчишь в шкафу - не найдёт, зашумел - вытащит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 500, skyAccess = true)
	public void silentHidingWorks(GameTestHelper test) {
		floor(test);
		ServerPlayer target = player(test, new BlockPos(6, 2, 6));
		Vec3 front = test.absoluteVec(Vec3.atBottomCenterOf(new BlockPos(6, 2, 5)));
		boolean[] pulled = {false};
		Hiding.enter(target, new Hiding.Spot(test.absolutePos(new BlockPos(6, 2, 6)), front, .6f, p -> pulled[0] = true));
		Intruder body = intruder(test, new BlockPos(2, 2, 2), target);
		hunt(test, target, body);
		body.senses().hint(target, 5);      // сам он знал бы только «где-то в двадцати блоках»
		test.runAfterDelay(120, () -> {
			test.assertTrue(target.isAlive() && !pulled[0], "нашёл молчащего");
			test.assertTrue(!body.senses().sees(target), "видит сквозь шкаф");
		});
		StringBuilder trail = new StringBuilder();
		test.onEachTick(() -> {
			if (test.getTick() % 15 == 0 && body.act() instanceof ru.slaviki.horror.intruder.HuntAct act) {
				Vec3 off = body.position().subtract(front);
				trail.append(String.format(java.util.Locale.ROOT, " %s@%.0f,%.0f,%.0f", act.state().split(" ")[0], off.x, off.y, off.z));
			}
			if (test.getTick() > 130 && test.getTick() % 10 == 0 && Hiding.of(target) != null) {
				IntruderTestAccess.hears(body, target, 30);
			}
		});
		test.succeedWhen(() -> {
			test.assertTrue(pulled[0], "не пришёл на шум: " + (body.act() instanceof ru.slaviki.horror.intruder.HuntAct act ? act.state() : body.act()) + trail);
			Hiding.leave(target);
			leave(test, target);
			body.discard();
		});
	}

	/** Спрятался у него на глазах - молчание не спасает; спрятался, пока он не видел, - спасает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300, skyAccess = true)
	public void hidingInHisSightIsUseless(GameTestHelper test) {
		floor(test);
		ServerPlayer target = player(test, new BlockPos(3, 2, 6));
		Vec3 front = test.absoluteVec(Vec3.atBottomCenterOf(new BlockPos(3, 2, 5)));
		boolean[] pulled = {false};
		Hiding.Spot spot = new Hiding.Spot(test.absolutePos(new BlockPos(3, 2, 6)), front, .6f, p -> pulled[0] = true);
		Intruder body = intruder(test, new BlockPos(3, 2, 1), target);
		boolean[] hid = {false};
		test.onEachTick(() -> {
			if (!hid[0] && body.senses().sees(target)) {
				hid[0] = true;
				Hiding.enter(target, spot);
				hunt(test, target, body);
			}
		});
		test.succeedWhen(() -> {
			test.assertTrue(hid[0], "так и не увидел человека перед собой");
			test.assertTrue(pulled[0], "видел, как спрятался, и не вытащил");
			Hiding.leave(target);
			leave(test, target);
			body.discard();
		});
	}

	/** Прямо перед собой замечает сразу, краем глаза неподвижного - нет, за спиной - никогда */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 60, skyAccess = true)
	public void seesWhereHeLooks(GameTestHelper test) {
		floor(test);
		ServerPlayer front = player(test, new BlockPos(3, 2, 7));
		ServerPlayer side = player(test, new BlockPos(0, 2, 4));
		ServerPlayer back = player(test, new BlockPos(3, 2, 0));
		Intruder body = intruder(test, new BlockPos(3, 2, 3), front);
		test.onEachTick(() -> {
			if (body.senses().sees(front)) {
				test.assertTrue(body.senses().of(side).notice < .8f, "краем глаза видит так же, как прямо: " + body.senses().of(side).notice);
				test.assertTrue(body.senses().of(back).notice == 0, "видит затылком");
				leave(test, front);
				leave(test, side);
				leave(test, back);
				body.discard();
				test.succeed();
			}
		});
	}

	/** Чужое лицо и облик шахты переживают передачу, а трюки знают свои условия */
	@GameTest(template = EMPTY_STRUCTURE)
	public void tricksKnowTheirPlace(GameTestHelper test) {
		ServerPlayer target = player(test, new BlockPos(4, 2, 4));
		Stage calm = Stage.of(test.getLevel(), target, null, false);
		for (Trick trick : Trick.ALL) {
			double weight = trick.weight().applyAsDouble(calm);
			test.assertTrue(Double.isFinite(weight) && weight >= 0, trick.id() + " вес " + weight);
			test.assertTrue(Trick.of(trick.id()) == trick, "дважды: " + trick.id());
		}
		test.assertTrue(calm.phase() == 0 || Memory.of(test.getLevel()).phase(test.getLevel()) > 0, "в новом мире сразу охотится");
		leave(test, target);
		test.succeed();
	}

	/** Цель вышла из игры посреди сцены: он не падает и не зависает, а уходит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 80, skyAccess = true)
	public void leavesWhenTargetQuits(GameTestHelper test) {
		floor(test);
		ServerPlayer target = player(test, new BlockPos(6, 2, 6));
		Intruder body = intruder(test, new BlockPos(2, 2, 2), target);
		test.runAfterDelay(10, () -> {
			test.assertTrue(!body.act().leaves(), "ушёл раньше времени");
			leave(test, target);
		});
		test.runAfterDelay(30, () -> {
			test.assertTrue(body.isRemoved() || body.act().leaves(), "остался без цели");
			body.discard();
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void swordDoesNothing(GameTestHelper test) {
		floor(test);
		ServerPlayer target = player(test, new BlockPos(4, 2, 4));
		Intruder body = intruder(test, new BlockPos(2, 2, 2), target);
		body.hurt(test.getLevel().damageSources().playerAttack(target), 100);
		test.assertTrue(body.isAlive() && body.act().leaves(), "удар убил его или не вспугнул");
		body.discard();
		leave(test, target);
		test.succeed();
	}

	/** Навес высотой 4 выступает на блок: берётся за край и встаёт наверху, а не падает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, skyAccess = true)
	public void climbsOverhang(GameTestHelper test) {
		floor(test);
		for (int x = 3; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				test.setBlock(x, 6, z, Blocks.OAK_PLANKS);
				if (x > 3) {
					for (int y = 2; y < 6; y++) {
						test.setBlock(x, y, z, Blocks.OAK_PLANKS);
					}
				}
			}
		}
		var level = test.getLevel();
		Direction in = test.getTestRotation().rotate(Direction.EAST);
		Ledge ledge = Ledge.find(level, test.absolutePos(new BlockPos(0, 2, 4)), in, 6);
		test.assertTrue(ledge != null, "не нашёл край");
		ServerPlayer target = player(test, new BlockPos(0, 2, 0));
		Intruder body = intruder(test, new BlockPos(1, 2, 4), target);
		boolean[] up = {false};
		test.onEachTick(() -> up[0] = up[0] || body.haul(ledge));
		test.runAfterDelay(140, () -> {
			test.assertTrue(up[0] && body.getY() > ledge.grip().y - .1 && body.onGround(), "не удержался на крыше: " + body.position() + " край " + ledge.grip());
			test.assertTrue(!body.noPhysics && !body.climbs(), "остался без физики");
			body.discard();
			leave(test, target);
			test.succeed();
		});
	}

	/** Человек забрался на площадку без лестницы: в погоне лезет за ним по стене, а не топчется внизу */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, skyAccess = true)
	public void huntClimbsAfterYou(GameTestHelper test) {
		floor(test);
		for (int x = 4; x < 8; x++) {
			for (int z = 1; z < 7; z++) {
				for (int y = 2; y < 6; y++) {
					test.setBlock(x, y, z, Blocks.OAK_PLANKS);
				}
			}
		}
		ServerPlayer target = player(test, new BlockPos(7, 6, 4));
		Intruder body = intruder(test, new BlockPos(1, 2, 4), target);
		hunt(test, target, body);
		double bottom = body.getY();
		boolean[] up = {false};
		test.onEachTick(() -> {
			body.senses().hint(target, 0);
			up[0] = up[0] || body.getY() > bottom + 3.5;
			if (up[0]) {
				body.discard();
				leave(test, target);
				test.succeed();
			}
		});
		test.runAfterDelay(390, () -> test.assertTrue(up[0], "остался внизу: " + body.position() + " цель " + target.position()));
	}

	/** Фигура за стеной не видна тому, кто за ней, но видна тому, кто сбоку: такое укрытие от двоих не годится */
	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true)
	public void figureSeenFromAside(GameTestHelper test) {
		floor(test);
		for (int x = 2; x < 6; x++) {
			for (int y = 2; y < 7; y++) {
				test.setBlock(x, y, 4, Blocks.STONE);
			}
		}
		Vec3 feet = test.absoluteVec(new Vec3(4, 2, 6));
		test.assertTrue(!Sight.figure(test.getLevel(), test.absoluteVec(new Vec3(4, 3.6, .5)), feet), "виден сквозь стену");
		test.assertTrue(Sight.figure(test.getLevel(), test.absoluteVec(new Vec3(.5, 3.6, 7)), feet), "сбоку не виден");
		test.succeed();
	}

	/** Человек на столбе, куда не залезть: подходит ближе и смотрит, а не замирает, где стоял, и потом уходит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 760, skyAccess = true, batch = "slaviki_shore")
	public void waitsWhereNoWay(GameTestHelper test) {
		awake(test, true);
		floor(test);
		for (int y = 2; y < 8; y++) {
			test.setBlock(6, y, 6, Blocks.STONE);
		}
		ServerPlayer target = player(test, new BlockPos(6, 8, 6));
		Intruder body = intruder(test, new BlockPos(1, 2, 1), target);
		HuntAct act = new HuntAct(Stage.of(test.getLevel(), target, null, true), body.position());
		act.begin(body);
		body.senses().hint(target, 1);
		boolean[] left = {false};
		test.onEachTick(() -> left[0] |= body.isRemoved() || act.leaves());
		test.runAfterDelay(720, () -> {
			body.discard();
			leave(test, target);
			awake(test, false);
			test.assertTrue(left[0], "стоит под столбом вечно: " + act.state());
			test.succeed();
		});
	}

	/** Вода в два блока глубиной его не останавливает: переходит и вылезает на другой берег */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 260, skyAccess = true, batch = "slaviki_wade")
	public void wadesAcross(GameTestHelper test) {
		floor(test);
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = 2; y < 4; y++) {
					test.setBlock(x, y, z, z > 1 && z < 6 && x > 0 && x < 7 ? Blocks.WATER : Blocks.STONE);
				}
			}
		}
		for (int y = 4; y < 7; y++) {      // обойти по краю нельзя
			for (int z = 2; z < 6; z++) {
				test.setBlock(0, y, z, Blocks.STONE);
				test.setBlock(7, y, z, Blocks.STONE);
			}
		}
		ServerPlayer target = player(test, new BlockPos(4, 4, 7));
		target.getAbilities().invulnerable = true;
		Intruder body = intruder(test, new BlockPos(3, 4, 0), target);
		new HuntAct(Stage.of(test.getLevel(), target, null, true), body.position()).begin(body);
		body.senses().hint(target, 1);
		double shore = test.absoluteVec(new Vec3(0, 0, 5.7)).z;
		boolean[] over = {false};
		test.onEachTick(() -> {
			over[0] |= body.getZ() > shore;
		});
		test.runAfterDelay(200, () -> {
			String where = body.position().toString();
			body.discard();
			leave(test, target);
			test.assertTrue(over[0], "увяз в воде: " + where);
			test.succeed();
		});
	}

	/** К нему подошли вплотную и смотрят: разворачивается к человеку и бросается, а не идёт мимо */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 60, batch = "slaviki_faced")
	public void answersWhoComesClose(GameTestHelper test) {
		floor(test);
		ServerPlayer target = player(test, new BlockPos(3, 2, 2));
		Intruder body = intruder(test, new BlockPos(3, 2, 6), target);
		Vec3 pos = body.position();
		new Act("walk", test.getLevel(), target) {
			@Override
			public Vec3 stage() {
				return pos;
			}

			@Override
			protected void run() {
				me.go(pos.add(0, 0, 1), Intruder.CREEP);
			}
		}.begin(body);
		boolean[] mouth = {false};
		test.onEachTick(() -> mouth[0] |= body.jaw() > .5f || body.holdsVictim());
		test.runAfterDelay(20, () -> {
			body.discard();
			leave(test, target);
			test.assertTrue(mouth[0], "прошёл мимо, будто человека нет");
			test.succeed();
		});
	}

	/** Закрытую дверь открывает, ждёт створку и проходит, а не топчется в проёме и не захлопывает её перед собой */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 260)
	public void walksThroughDoor(GameTestHelper test) {
		floor(test);
		for (int x = 0; x < 8; x++) {
			for (int y = 2; y < 8; y++) {
				if (x != 3 || y > 3) {
					test.setBlock(x, y, 4, Blocks.STONE);
				}
			}
		}
		var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
		test.setBlock(new BlockPos(3, 2, 4), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		test.setBlock(new BlockPos(3, 3, 4), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		ServerPlayer target = player(test, new BlockPos(6, 2, 1));
		Intruder body = intruder(test, new BlockPos(3, 2, 1), target);
		Vec3 inside = test.absoluteVec(new Vec3(3.5, 2, 6.5));
		int[] seen = {0};
		int[] shuts = {0};
		test.onEachTick(() -> {
			boolean open = test.getBlockState(new BlockPos(3, 2, 4)).getValue(DoorBlock.OPEN);
			shuts[0] += seen[0] == 1 && !open ? 1 : 0;
			seen[0] = open ? 1 : seen[0];
			if (body.getNavigation().isDone()) {
				body.go(inside, Intruder.CREEP);
			}
		});
		test.runAfterDelay(240, () -> {
			double far = body.position().distanceTo(inside);
			body.discard();
			leave(test, target);
			test.assertTrue(seen[0] == 1 && shuts[0] == 0, "дверь: открыта " + seen[0] + ", захлопнута тиков " + shuts[0]);
			test.assertTrue(far < 1.3, "не вошёл, до места " + far);
			test.succeed();
		});
	}

	/** Дорога не должна идти сквозь генератор, шкаф и саркофаг */
	@GameTest(template = EMPTY_STRUCTURE)
	public void furnitureIsNoRoad(GameTestHelper test) {
		for (net.minecraft.world.level.block.Block block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
			var state = block.defaultBlockState();
			if (block instanceof ru.slaviki.horror.story.DeviceBlock || block instanceof ru.slaviki.horror.home.WardrobeBlock) {
				test.assertTrue(!state.isPathfindable(net.minecraft.world.level.pathfinder.PathComputationType.LAND), "путь сквозь " + block);
			}
		}
		test.succeed();
	}

	/** Чучело: стоит с раскинутыми руками, пока не подойдут вплотную, тогда оживает и уходит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 140, skyAccess = true, batch = "slaviki_scarecrow")
	public void scarecrowWakes(GameTestHelper test) {
		floor(test);
		ServerPlayer target = player(test, new BlockPos(4, 2, 7));
		Intruder body = intruder(test, new BlockPos(4, 2, 1), target);
		Vec3 pos = body.position();
		new ScarecrowAct(Stage.of(test.getLevel(), target, null, true), pos).begin(body);
		test.onEachTick(() -> {
			if (!body.isRemoved()) {
				target.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, body.position().add(0, 2.4, 0));
			}
		});
		test.runAfterDelay(30, () -> {
			test.assertTrue(body.crossed() && body.position().distanceTo(pos) < .1, "не притворяется чучелом");
			Vec3 near = test.absoluteVec(new Vec3(4.5, 2, 5));
			target.moveTo(near.x, near.y, near.z);
		});
		test.runAfterDelay(110, () -> {
			boolean awake = body.isRemoved() || !body.crossed();
			body.discard();
			leave(test, target);
			test.assertTrue(awake, "не ожил, хотя подошли вплотную");
			test.succeed();
		});
	}

	/** Подходит к стволу, к бугру и к двухблочному проёму: приседает только перед проёмом */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 60, skyAccess = true)
	public void ducksOnlyUnderCeilings(GameTestHelper test) {
		floor(test);
		for (int y = 2; y < 8; y++) {
			test.setBlock(1, y, 6, Blocks.OAK_LOG);
			if (y > 3) {
				test.setBlock(6, y, 5, Blocks.STONE);
			}
		}
		test.setBlock(3, 2, 5, Blocks.DIRT);
		test.setBlock(4, 2, 5, Blocks.DIRT);
		ServerPlayer target = player(test, new BlockPos(7, 2, 7));
		Intruder[] bodies = {intruder(test, new BlockPos(1, 2, 1), target), intruder(test, new BlockPos(3, 2, 1), target), intruder(test, new BlockPos(6, 2, 1), target)};
		float[] most = new float[3];
		test.onEachTick(() -> {
			for (int i = 0; i < 3; i++) {
				bodies[i].setDeltaMovement(0, bodies[i].getDeltaMovement().y, .1);
				most[i] = Math.max(most[i], bodies[i].bend());
			}
		});
		test.runAfterDelay(30, () -> {
			for (Intruder body : bodies) {
				body.discard();
			}
			leave(test, target);
			test.assertTrue(most[0] == 0, "присел перед стволом: " + most[0]);
			test.assertTrue(most[1] == 0, "присел перед бугром: " + most[1]);
			test.assertTrue(most[2] > .9f, "не пригнулся перед проёмом: " + most[2]);
			test.succeed();
		});
	}

	/** Свалился в яму глубиной четыре блока: берётся за край и вылезает, а не прыгает на дне */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 260, skyAccess = true)
	public void climbsOutOfPit(GameTestHelper test) {
		floor(test);
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = 2; y < 6; y++) {
					if (x < 3 || x > 4 || z < 3 || z > 5) {
						test.setBlock(x, y, z, Blocks.STONE);
					}
				}
			}
		}
		ServerPlayer target = player(test, new BlockPos(0, 6, 0));
		Intruder body = intruder(test, new BlockPos(3, 2, 4), target);
		body.hurt(test.getLevel().damageSources().playerAttack(target), 1);
		double bottom = body.getY();
		boolean[] out = {false};
		test.onEachTick(() -> out[0] = out[0] || !body.isRemoved() && body.getY() > bottom + 3.9 && body.onGround());
		test.runAfterDelay(220, () -> {
			test.assertTrue(out[0], "остался в яме: " + body.position());
			body.discard();
			leave(test, target);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void memorySurvivesSave(GameTestHelper test) {
		var level = test.getLevel();
		ServerPlayer first = player(test, new BlockPos(1, 2, 1));
		ServerPlayer second = player(test, new BlockPos(6, 2, 6));
		Memory memory = new Memory(1);
		long time = level.getDayTime();
		level.setDayTime(18000);
		for (int i = 0; i < 50; i++) {
			memory.sample(level);
		}
		level.setDayTime(time);
		Memory again = Memory.load(memory.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
		test.assertTrue(first.blockPosition().equals(again.home(first)), "забыл дом первого: " + again.home(first));
		test.assertTrue(again.home(second) != null && !again.home(second).equals(again.home(first)), "перепутал дома");
		test.assertTrue(Math.abs(again.knowledge(level) - memory.knowledge(level)) < .001f && again.knowledge(level) > 0, "забыл, сколько знает");
		leave(test, first);
		leave(test, second);
		test.succeed();
	}

	/** Чем дальше, тем чаще охота, а двух тихих ночей подряд не бывает */
	@GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
	public void nightsGetWorse(GameTestHelper test) {
		test.assertTrue(ru.slaviki.horror.intruder.IntruderTestAccess.spares(), "нападает в тихую ночь");
		int calm = ru.slaviki.horror.intruder.IntruderTestAccess.hunts(1, 1000), mid = ru.slaviki.horror.intruder.IntruderTestAccess.hunts(3, 1000),
				late = ru.slaviki.horror.intruder.IntruderTestAccess.hunts(4, 1000);
		test.assertTrue(calm == 0 && mid > 170 && mid < 350 && late > mid + 120 && late < 600, "охот из 1000 ночей: " + calm + ", " + mid + ", " + late);
		test.succeed();
	}

	/** Заперт в замкнутой каменной камере на виду: реагирует на огонь и уходит за разумное время, а не стоит минутами */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 500, skyAccess = true)
	public void intruderEscapesTrappedBoxAndReactsToFire(GameTestHelper test) {
		floor(test);
		for (int x = 2; x <= 6; x++) {
			for (int z = 2; z <= 6; z++) {
				for (int y = 2; y <= 6; y++) {
					boolean edge = x == 2 || x == 6 || z == 2 || z == 6 || y == 6;
					test.setBlock(x, y, z, edge ? Blocks.STONE : Blocks.AIR);
				}
			}
		}
		// окошко, через которое игрок смотрит прямо на него
		test.setBlock(2, 3, 4, Blocks.GLASS);
		test.setBlock(2, 4, 4, Blocks.GLASS);
		ServerPlayer target = player(test, new BlockPos(0, 2, 4));
		target.setYRot(-90);
		target.setXRot(0);
		Intruder body = intruder(test, new BlockPos(4, 2, 4), target);
		body.hurt(test.getLevel().damageSources().inFire(), 1);
		test.assertTrue(body.act() != null && body.act().leaves(), "не перешёл в уход от огня");
		Vec3 boxCenter = test.absoluteVec(new Vec3(4.5, 2, 4.5));
		boolean[] gone = {false};
		test.onEachTick(() -> gone[0] = gone[0] || body.isRemoved() || body.position().distanceTo(boxCenter) > 6);
		test.runAfterDelay(420, () -> {
			test.assertTrue(gone[0], "застрял в замкнутой коробке на виду: " + body.position());
			if (!body.isRemoved()) {
				body.discard();
			}
			leave(test, target);
			test.succeed();
		});
	}
}
