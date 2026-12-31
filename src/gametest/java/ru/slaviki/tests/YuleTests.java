package ru.slaviki.tests;

import java.util.HashSet;
import java.util.Set;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.night.Sleigh;
import ru.slaviki.horror.night.Storm;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.yule.GarlandBlock;
import ru.slaviki.horror.story.yule.GiftBlock;
import ru.slaviki.horror.story.yule.TreeBlock;
import ru.slaviki.horror.story.yule.Yule;

/** Декабрь: упряжка, свёртки, ёлка и огни */
public class YuleTests implements FabricGameTest {
	private static final BlockPos AT = new BlockPos(4, 2, 4);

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

	private static BlockHitResult hit(GameTestHelper test, BlockPos at) {
		BlockPos pos = test.absolutePos(at);
		return new BlockHitResult(pos.getCenter(), Direction.UP, pos, false);
	}

	/** Прилетает редко, только в ясную лунную ночь; 60 на 40 в пользу хорошего */
	@GameTest(template = EMPTY_STRUCTURE)
	public void sleighIsRareAndMostlyKind(GameTestHelper test) {
		int all = 0, broken = 0, feasts = 0, nights = 0;
		for (long seed = 1; seed <= 400; seed++) {
			for (long day = 0; day < 31; day++) {
				Sleigh.Flight flight = Sleigh.flight(seed, day);
				nights++;
				if (flight == null) {
					continue;
				}
				test.assertTrue(day >= 2, "прилетел в первые ночи");
				test.assertTrue(Math.floorMod(day, 8L) != 4, "летит без луны");
				test.assertTrue(Storm.at(seed, day * 24000 + flight.at()) == Storm.Sky.CLEAR, "летит в непогоду");
				test.assertTrue(flight.equals(Sleigh.flight(seed, day)), "исход не повторяется");
				all++;
				broken += flight.broken() ? 1 : 0;
				feasts += day == 23 || day == 30 ? 1 : 0;
			}
		}
		float share = broken / (float) all, often = (all - feasts) / (float) nights;
		test.assertTrue(share > .36f && share < .44f, "ломается в " + share);
		test.assertTrue(often > .05f && often < .15f, "обычными ночами летает в " + often);
		test.assertTrue(feasts > 400 * .8, "на праздники прилетел " + feasts + " раз из 800");
		test.succeed();
	}

	/** Что у двери, решает упряжка; в праздники носят и без неё */
	@GameTest(template = EMPTY_STRUCTURE)
	public void parcelsFollowTheSleigh(GameTestHelper test) {
		int his = 0, all = 0;
		for (long seed = 1; seed <= 300; seed++) {
			for (long night = 0; night < 40; night++) {
				Sleigh.Flight flight = Sleigh.flight(seed, night);
				Boolean verdict = Yule.verdict(seed, night);
				if (flight != null) {
					test.assertTrue(verdict == flight.broken(), "свёрток спорит с упряжкой");
				} else if (night < 23 || night > 30) {
					test.assertTrue(verdict == null, "свёрток без повода");
				} else {
					all++;
					his += verdict ? 1 : 0;
				}
			}
		}
		float share = his / (float) all;
		test.assertTrue(share > .2f && share < .3f, "его свёртков " + share);
		test.succeed();
	}

	/** Двенадцать разных игрушек, каждая один раз; потерянную можно найти снова; пережили сохранение */
	@GameTest(template = EMPTY_STRUCTURE)
	public void toysDoNotRepeat(GameTestHelper test) {
		Yule yule = new Yule();
		RandomSource random = RandomSource.create(4);
		Set<Integer> kinds = new HashSet<>();
		for (int i = 0; i < Yule.TOYS; i++) {
			kinds.add(yule.nextToy(random));
		}
		test.assertTrue(kinds.size() == Yule.TOYS, "повторы: " + kinds);
		for (int kind = 0; kind < Yule.TOYS - 1; kind++) {
			test.assertTrue(yule.hang(kind), "не повесилась " + kind);
		}
		test.assertTrue(!yule.hang(3), "одна и та же дважды");
		test.assertTrue(yule.nextToy(random) == Yule.TOYS - 1, "потерянная не находится снова");
		test.assertTrue(yule.hung() == Yule.TOYS - 1, "висит " + yule.hung());
		test.succeed();
	}

	/** Ёлка: игрушка из руки, третья приносит свёрток с биркой */
	@GameTest(template = EMPTY_STRUCTURE, batch = "yule")
	public void treeTakesToys(GameTestHelper test) {
		for (BlockPos floor : BlockPos.betweenClosed(1, 1, 1, 7, 1, 7)) {
			test.setBlock(floor, Blocks.STONE);
		}
		var level = test.getLevel();
		Yule yule = Yule.of(level.getServer());
		ServerPlayer player = player(test, AT.west(2));
		test.setBlock(AT, StoryInit.TREE);
		test.setBlock(AT.above(), StoryInit.TREE.defaultBlockState().setValue(TreeBlock.HALF, DoubleBlockHalf.UPPER));
		int before = yule.hung();
		try {
			for (int i = 0; i < 3 - before % 3; i++) {
				ItemStack toy = new ItemStack(StoryInit.TOY);
				toy.set(StoryInit.TOY_KIND, yule.nextToy(level.random));
				player.setItemInHand(InteractionHand.MAIN_HAND, toy);
				test.getBlockState(AT.above()).useItemOn(toy, level, player, InteractionHand.MAIN_HAND, hit(test, AT.above()));
				test.assertTrue(player.getMainHandItem().isEmpty(), "игрушка осталась в руке");
			}
			int stage = yule.hung() / 3;
			test.assertTrue(stage > before / 3 && test.getBlockState(AT).getValue(TreeBlock.STAGE) == stage && test.getBlockState(AT.above()).getValue(TreeBlock.STAGE) == stage, "ёлка не нарядилась");
			boolean gift = BlockPos.betweenClosedStream(AT.offset(-3, -1, -3), AT.offset(3, 1, 3)).anyMatch(pos -> test.getBlockState(pos).is(StoryInit.GIFT) && test.getBlockState(pos).getValue(GiftBlock.WRAP) != GiftBlock.HIS);
			test.assertTrue(gift, "за три игрушки нет свёртка");
			test.setBlock(AT, Blocks.AIR);
			test.assertTrue(test.getBlockState(AT.above()).isAir(), "макушка повисла в воздухе");
		} finally {
			leave(test, player);
		}
		test.succeed();
	}

	/** Свёрток открывается рукой, внутри что-то есть, у его свёртка - земля */
	@GameTest(template = EMPTY_STRUCTURE, batch = "yule2")
	public void parcelOpens(GameTestHelper test) {
		ServerPlayer player = player(test, AT.west(2));
		for (int wrap : new int[]{0, GiftBlock.HIS}) {
			test.setBlock(AT.below(), Blocks.STONE);
			test.setBlock(AT, StoryInit.GIFT.defaultBlockState().setValue(GiftBlock.WRAP, wrap));
			test.getBlockState(AT).useWithoutItem(test.getLevel(), player, hit(test, AT));
			test.assertTrue(test.getBlockState(AT).isAir(), "свёрток остался");
			var items = test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(AT)).inflate(2));
			test.assertTrue(items.size() >= 2, "внутри пусто: " + items.size());
			test.assertTrue(items.stream().anyMatch(i -> i.getItem().is(net.minecraft.world.item.Items.ROOTED_DIRT)) == (wrap == GiftBlock.HIS), "земля не у того");
			items.forEach(ItemEntity::discard);
		}
		leave(test, player);
		test.succeed();
	}

	/** Гирлянда: висит и на стене, и под свесом, щелчок зажигает всю нитку, без опоры падает */
	@GameTest(template = EMPTY_STRUCTURE)
	public void garlandIsOneString(GameTestHelper test) {
		ServerPlayer player = player(test, AT.south(2));
		for (int i = -2; i <= 2; i++) {
			test.setBlock(AT.offset(i, 1, 0), Blocks.SPRUCE_PLANKS);
			test.setBlock(AT.offset(i, 0, 0), StoryInit.GARLAND.defaultBlockState().setValue(GarlandBlock.FACING, Direction.SOUTH));
		}
		test.getBlockState(AT).useWithoutItem(test.getLevel(), player, hit(test, AT));
		for (int i = -2; i <= 2; i++) {
			test.assertTrue(test.getBlockState(AT.offset(i, 0, 0)).getValue(CopperBulbBlock.LIT), "не горит " + i);
		}
		test.setBlock(AT.above(), Blocks.AIR);
		test.assertTrue(test.getBlockState(AT).isAir(), "висит в воздухе");
		leave(test, player);
		test.succeed();
	}

	/** Echo: не срабатывает на глазах, гасит ёлку не теряя игрушек, переживает загрузку */
	@GameTest(template = EMPTY_STRUCTURE, batch = "yule_echo")
	public void echoStaysUnseenAndSafe(GameTestHelper test) {
		var level = test.getLevel();
		long wasTime = level.getDayTime();
		// Echo берёт любого снеговика или ёлку рядом с любым игроком, а мир у тестов общий:
		// поднимаемся выше чужих построек (дальше радиусов 40 и 48) и убираем игроков, забытых другими тестами.
		BlockPos tree = AT.above(100).east(3);
		ServerPlayer player = player(test, tree.west(6));
		player.setYRot(-90);
		player.setYHeadRot(-90);
		player.setXRot(0);
		for (ServerPlayer other : java.util.List.copyOf(level.players())) {
			if (other != player) {
				leave(test, other);
			}
		}
		test.setBlock(tree.west(6).below(), Blocks.STONE);
		test.setBlock(tree.below(), Blocks.STONE);
		test.setBlock(tree, StoryInit.TREE.defaultBlockState().setValue(CopperBulbBlock.LIT, true));
		test.setBlock(tree.above(), StoryInit.TREE.defaultBlockState().setValue(TreeBlock.HALF, DoubleBlockHalf.UPPER).setValue(CopperBulbBlock.LIT, true));
		var feast = ru.slaviki.horror.story.yule.Feast.of(level.getServer());
		var yule = Yule.of(level.getServer());
		int hungBefore = yule.hung();
		try {
			level.setDayTime(24000L * 14 + 18000);
			// игрок смотрит прямо на ёлку: echo не трогает
			test.assertFalse(feast.echo.trigger(level), "сработал на глазах");
			test.assertTrue(test.getBlockState(tree).getValue(CopperBulbBlock.LIT), "ёлка погасла на глазах");
			// отворачивается
			player.setYRot(90);
			player.setYHeadRot(90);
			boolean fired = feast.echo.trigger(level);
			test.assertTrue(fired, "не сработал без взгляда");
			test.assertTrue(yule.hung() == hungBefore, "потерялись игрушки");
			var copy = ru.slaviki.horror.story.yule.Feast.copy(feast, level.registryAccess());
			test.assertTrue(copy.echo.lastNight() == feast.echo.lastNight(), "не сохранилась пауза Echo");
			test.assertTrue(copy.echo.dimTree() != null && copy.echo.dimTree().equals(feast.echo.dimTree()), "не сохранилась погашенная ёлка");
			test.assertTrue(!test.getBlockState(tree).getValue(CopperBulbBlock.LIT), "ёлка не погасла");
			test.assertTrue(copy.echo.canGlimpse(level), "сломалась пауза далёкого появления");
			copy.echo.recordGlimpse(level);
			test.assertFalse(copy.echo.canGlimpse(level), "не сработала пауза далёкого появления");
			feast.echo.restore(level);
			test.assertTrue(feast.echo.dimTree() == null && test.getBlockState(tree).getValue(CopperBulbBlock.LIT), "огни ёлки не вернулись");
		} finally {
			feast.echo.restore(level);
			level.setDayTime(wasTime);
			test.setBlock(tree, Blocks.AIR);
			test.setBlock(tree.above(), Blocks.AIR);
			test.setBlock(tree.below(), Blocks.AIR);
			test.setBlock(tree.west(6).below(), Blocks.AIR);
			leave(test, player);
		}
		test.succeed();
	}
}
