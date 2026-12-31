package ru.slaviki.horror.intruder;

import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.badge.Badges;
import ru.slaviki.horror.story.Status;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.yule.Feast;
import ru.slaviki.horror.story.yule.GiftBlock;
import ru.slaviki.horror.story.yule.SackBlock;
import ru.slaviki.horror.story.yule.SnowmanBlock;
import ru.slaviki.horror.story.yule.TreeBlock;

/** Праздник портится: снеговик идёт к окну, свёрток для лишнего, мешок у двери */
public class FeastTests implements FabricGameTest {
	private static final long DAY = 24000;

	/** Дом с окном на юг и дверью на восток, внутри цель */
	private static void house(DoubleTests.Yard yard, boolean stands) {
		BlockPos o = yard.o.offset(6, 1, 12);
		for (BlockPos pos : BlockPos.betweenClosed(o, o.offset(8, 4, 8))) {
			BlockPos in = pos.subtract(o);
			boolean wall = in.getX() == 0 || in.getX() == 8 || in.getZ() == 0 || in.getZ() == 8 || in.getY() == 4;
			yard.level.setBlock(pos, (wall && stands ? Blocks.OAK_PLANKS : Blocks.AIR).defaultBlockState(), 2);
		}
		if (stands) {
			yard.level.setBlock(o.offset(4, 1, 8), Blocks.GLASS.defaultBlockState(), 2);
			var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST);
			yard.level.setBlock(o.offset(8, 0, 4), door, 2);
			yard.level.setBlock(o.offset(8, 1, 4), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
		}
	}

	private static void tidy(DoubleTests.Yard yard) {
		house(yard, false);
		for (BlockPos pos : BlockPos.betweenClosed(yard.o.offset(0, 1, 0), yard.o.offset(21, 7, 48))) {
			if (!yard.level.getBlockState(pos).isAir()) {
				yard.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
			}
		}
		yard.level.getEntitiesOfClass(ItemEntity.class, new AABB(yard.o).inflate(60)).forEach(ItemEntity::discard);
	}

	private static void finish(DoubleTests.Yard yard) {
		tidy(yard);
		Director.of(yard.level.getServer()).quench();
		yard.end();
		yard.test.succeed();
	}

	private static void click(ServerLevel level, ServerPlayer player, BlockPos pos) {
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		level.getBlockState(pos).useWithoutItem(level, player, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
	}

	private static List<String> status(ServerPlayer player, BlockPos pos) {
		Vec3 was = player.position();
		player.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + 2.5);
		List<String> lines = Status.ask(player, pos).stream().map(line -> ((TranslatableContents) line.getContents()).getKey().replace("status.slaviki_story.", "")).toList();
		player.moveTo(was.x, was.y, was.z);
		return lines;
	}

	private static boolean dropped(ServerLevel level, BlockPos at, net.minecraft.world.item.Item item) {
		return level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3)).stream().anyMatch(e -> e.getItem().is(item));
	}

	/** Пустой рукой снимается по одной вещи, потом всё обратно. С вещью в руке - ничего */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100, batch = "slaviki_feast1")
	public void snowmanUndresses(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		BlockPos at = BlockPos.containing(yard.at(10, 24));
		yard.level.setBlock(at, StoryInit.SNOWMAN.defaultBlockState(), 3);
		yard.check(yard.level.getBlockState(at).getValue(SnowmanBlock.DRESS) == SnowmanBlock.ALL, "слеплен голым");
		yard.target.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SNOWBALL));
		yard.level.getBlockState(at).useWithoutItem(yard.level, yard.target, new BlockHitResult(at.getCenter(), Direction.UP, at, false));
		yard.check(yard.level.getBlockState(at).getValue(SnowmanBlock.DRESS) == SnowmanBlock.ALL, "раздет снежком");
		for (int want : new int[]{2, 1, 0, 3}) {
			click(yard.level, yard.target, at);
			yard.check(yard.level.getBlockState(at).getValue(SnowmanBlock.DRESS) == want, "вместо " + want + " осталось " + yard.level.getBlockState(at).getValue(SnowmanBlock.DRESS));
		}
		finish(yard);
	}

	/** Идёт к окну, только пока не видят; у окна стоит лицом внутрь; следующей ночью возвращается, где стоял */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_feast2")
	public void snowmanComesToTheWindow(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		var level = yard.level;
		house(yard, true);
		BlockPos home = BlockPos.containing(yard.at(12, 40));
		level.setBlock(home, StoryInit.SNOWMAN.defaultBlockState().setValue(SnowmanBlock.TURN, 3), 3);
		var frosty = Feast.of(level.getServer()).frosty;
		// Иней перекрывает обзор даже при прямом взгляде.
		ru.slaviki.horror.night.Frost.wipe(level, yard.o.offset(10, 2, 20));
		// смотрит в окно, прямо на него
		yard.place(yard.target, 10, 17, 0);
		yard.place(yard.friend, 36, 16, -90);
		level.setDayTime(DAY * 5 + 14000);
		yard.later(5, () -> {
			yard.check(Director.of(level.getServer()).look(yard.target) != null, "дом не нашёлся");
			yard.check(frosty.begin(level), "не вышел");
		});
		yard.later(70, () -> {
			yard.check(frosty.at() != null && frosty.at().equals(home), "двинулся на глазах");
			yard.place(yard.target, 10, 17, 180);
		});
		// первый шаг он делает, как только отвернулись, но ждёт своей минуты: проспали ночь - и он сразу у окна
		yard.later(80, () -> level.setDayTime(DAY * 5 + 22600));
		yard.later(130, () -> {
			BlockPos at = frosty.at();
			yard.check(at != null && at.equals(frosty.goal()) && !at.equals(home), "не дошёл: " + at + ", шёл к " + frosty.goal());
			yard.check(level.getBlockState(home).isAir(), "остался и на старом месте");
			yard.check(at.closerToCenterThan(yard.at(10, 20), 3.5), "стоит не у окна: " + at.subtract(yard.o));
			yard.check(level.getBlockState(at).is(StoryInit.SNOWMAN) && level.getBlockState(at).getValue(SnowmanBlock.TURN) == 0, "лицом не в окно");
			yard.check(status(yard.friend, at).equals(List.of("snowman_moved", "snowman_need")), "нет подсказки");
			Feast copy = Feast.copy(Feast.of(level.getServer()), level.registryAccess());
			yard.check(copy.frosty.moved(at) && copy.frosty.goal().equals(at), "забыл себя после загрузки");
			level.setDayTime(DAY * 6 + 22700);
		});
		yard.later(180, () -> {
			yard.check(frosty.at() == null, "не ушёл от окна");
			yard.check(level.getBlockState(home).is(StoryInit.SNOWMAN) && level.getBlockState(home).getValue(SnowmanBlock.TURN) == 3, "не вернулся, где стоял");
			finish(yard);
		});
	}

	/** Сняли ведро - дальше не идёт. Сломали ходившего - внутри лоскут */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 500, batch = "slaviki_feast3")
	public void bucketStopsHim(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		var level = yard.level;
		house(yard, true);
		BlockPos home = BlockPos.containing(yard.at(12, 40));
		level.setBlock(home, StoryInit.SNOWMAN.defaultBlockState(), 3);
		var frosty = Feast.of(level.getServer()).frosty;
		yard.place(yard.target, 10, 17, 180);
		level.setDayTime(DAY * 10 + 14000);
		yard.later(5, () -> {
			yard.check(Director.of(level.getServer()).look(yard.target) != null, "дом не нашёлся");
			yard.check(frosty.begin(level), "не вышел");
		});
		yard.later(60, () -> {
			BlockPos at = frosty.at();
			yard.check(at != null && !at.equals(home), "не сделал первый шаг");
			yard.check(at.distSqr(home) < 60, "прыгнул слишком далеко");
			click(level, yard.target, at);
		});
		yard.later(100, () -> {
			yard.check(frosty.at() == null, "без ведра всё ещё ходит");
			BlockPos now = SnowmanBlock.near(level, home.getCenter(), 20).getFirst();
			click(level, yard.target, now);
			click(level, yard.target, now);
			click(level, yard.target, now);
			yard.check(frosty.begin(level), "одетый не вышел снова");
			level.setDayTime(DAY * 10 + 22600);
		});
		yard.later(150, () -> {
			BlockPos at = frosty.at();
			yard.check(at != null && frosty.moved(at), "не дошёл");
			yard.target.gameMode.destroyBlock(at);
			yard.check(frosty.at() == null, "сломан, а ходит");
			yard.check(dropped(level, at, Badges.SCRAP), "лоскута нет");
			finish(yard);
		});
	}

	/** Окон у земли нет: встанет внизу у стены, а не на крыше */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_feast7")
	public void noWindowNoRoof(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		var level = yard.level;
		house(yard, true);
		level.setBlock(yard.o.offset(10, 2, 20), Blocks.OAK_PLANKS.defaultBlockState(), 2);
		BlockPos home = BlockPos.containing(yard.at(12, 40));
		level.setBlock(home, StoryInit.SNOWMAN.defaultBlockState(), 3);
		var frosty = Feast.of(level.getServer()).frosty;
		yard.place(yard.target, 10, 17, 180);
		level.setDayTime(DAY * 15 + 14000);
		yard.later(5, () -> {
			yard.check(Director.of(level.getServer()).look(yard.target) != null, "дом не нашёлся");
			yard.check(frosty.begin(level), "не вышел");
			yard.check(frosty.goal().getY() == home.getY() && frosty.goal().closerToCenterThan(yard.at(10, 16), 13), "идёт не к дому: " + frosty.goal().subtract(yard.o));
			level.setDayTime(DAY * 15 + 22600);
		});
		yard.later(60, () -> {
			yard.check(frosty.at() != null && frosty.moved(frosty.at()) && frosty.at().getY() == home.getY(), "не дошёл");
			click(level, yard.target, frosty.at());
		});
		yard.later(90, () -> {
			yard.check(frosty.at() == null, "без ведра всё ещё ходит");
			finish(yard);
		});
	}

	/** Мир прежней версии: снеговик без нового свойства одет, свёрток без бирки открывается как раньше */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100, batch = "slaviki_feast8")
	public void oldWorldsOpen(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		var level = yard.level;
		var tag = new net.minecraft.nbt.CompoundTag();
		tag.putString("Name", "slaviki_story:snowman");
		var turn = new net.minecraft.nbt.CompoundTag();
		turn.putString("turn", "5");
		tag.put("Properties", turn);
		var state = net.minecraft.nbt.NbtUtils.readBlockState(level.holderLookup(net.minecraft.core.registries.Registries.BLOCK), tag);
		yard.check(state.is(StoryInit.SNOWMAN) && state.getValue(SnowmanBlock.TURN) == 5 && state.getValue(SnowmanBlock.DRESS) == SnowmanBlock.ALL, "старый снеговик: " + state);
		BlockPos at = BlockPos.containing(yard.at(10, 24));
		level.setBlock(at, StoryInit.GIFT.defaultBlockState(), 3);
		level.removeBlockEntity(at);
		yard.check(status(yard.target, at).isEmpty(), "у обычного свёртка подпись");
		click(level, yard.target, at);
		yard.check(level.getBlockState(at).isAir() && !level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3)).isEmpty(), "старый свёрток не открылся");
		finish(yard);
	}

	private static void light(DoubleTests.Yard yard, BlockPos tree) {
		for (BlockPos at : new BlockPos[]{tree, tree.above()}) {
			yard.level.setBlock(at, StoryInit.TREE.defaultBlockState().setValue(TreeBlock.HALF, at.equals(tree) ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER).setValue(CopperBulbBlock.LIT, true), 2);
		}
	}

	/** Каждому свой, и один лишний. Свой открыл - тихо; лишний - огни погасли и загорелись, а ждут открывшего */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 500, batch = "slaviki_feast4")
	public void openOnlyYours(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		var level = yard.level;
		Director director = Director.of(level.getServer());
		BlockPos tree = BlockPos.containing(yard.at(10, 30));
		light(yard, tree);
		var presents = Feast.of(level.getServer()).presents;
		yard.place(yard.target, 10, 14, 180);
		yard.later(5, () -> {
			director.quench();
			yard.check(presents.lay(level, tree), "не положил");
			List<BlockPos> all = BlockPos.betweenClosedStream(tree.offset(-3, -1, -3), tree.offset(3, 1, 3)).filter(pos -> level.getBlockState(pos).is(StoryInit.GIFT)).map(BlockPos::immutable).toList();
			yard.check(all.size() == 3, "на двоих свёртков " + all.size());
			BlockPos mine = all.stream().filter(pos -> yard.target.getUUID().equals(((GiftBlock.Tag) level.getBlockEntity(pos)).owner())).findFirst().orElse(null);
			yard.check(mine != null, "своего нет");
			yard.check(status(yard.target, mine).equals(List.of("gift_for")), "имени не видно");
			yard.check(status(yard.target, presents.extra()).equals(List.of("gift_nobody")), "лишний не подписан");
			click(level, yard.target, mine);
			yard.check(!director.wants(yard.target) && level.getBlockState(tree).getValue(CopperBulbBlock.LIT), "наказал за свой");
			click(level, yard.target, presents.extra());
			yard.check(presents.extra() == null, "лишний не забыт");
		});
		yard.later(60, () -> {
			yard.check(!level.getBlockState(tree).getValue(CopperBulbBlock.LIT) && !level.getBlockState(tree.above()).getValue(CopperBulbBlock.LIT), "огни горят");
			yard.check(director.wants(yard.target) || Memory.of(level).gone(level), "не запомнил, кто открыл");
			yard.check(yard.target.getHealth() == yard.target.getMaxHealth(), "ударил");
		});
		yard.later(300, () -> {
			yard.check(level.getBlockState(tree).getValue(CopperBulbBlock.LIT) && level.getBlockState(tree.above()).getValue(CopperBulbBlock.LIT), "огни не вернулись");
			finish(yard);
		});
	}

	/** Лишний не тронули сутки: на его месте обычный свёрток */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_feast5")
	public void patienceIsRewarded(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		var level = yard.level;
		BlockPos tree = BlockPos.containing(yard.at(10, 30));
		light(yard, tree);
		var presents = Feast.of(level.getServer()).presents;
		yard.place(yard.target, 10, 14, 180);
		level.setDayTime(DAY * 18 + 18000);
		BlockPos[] at = {null};
		yard.later(5, () -> {
			yard.check(presents.extra() != null || presents.lay(level, tree), "не положил");
			at[0] = presents.extra();
			level.setDayTime(DAY * 19 + 6000);
		});
		yard.later(50, () -> {
			yard.check(at[0].equals(presents.extra()), "подменил в первый же день");
			level.setDayTime(DAY * 19 + 23000);
		});
		yard.later(100, () -> {
			yard.check(presents.extra() == null, "всё ещё лежит");
			yard.check(level.getBlockState(at[0]).is(StoryInit.GIFT) && level.getBlockState(at[0]).getValue(GiftBlock.WRAP) != GiftBlock.HIS
					&& ((GiftBlock.Tag) level.getBlockEntity(at[0])).owner() == null, "свёрток не стал обычным");
			finish(yard);
		});
	}

	/** Мешок: первый подарок свой, потом предупреждение, потом ошибка. Утром нетронутое - обычным свёртком */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_feast6")
	public void takeOneEach(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		var level = yard.level;
		Director director = Director.of(level.getServer());
		house(yard, true);
		yard.place(yard.target, 10, 16, 90);
		yard.place(yard.friend, 9, 18, 90);
		var knocks = Feast.of(level.getServer()).knocks;
		BlockPos[] at = {null};
		int[] first = {0};
		yard.later(5, () -> {
			director.quench();
			yard.check(director.look(yard.target) != null, "дом не нашёлся");
			first[0] = knocks.times();
			yard.check(knocks.come(level), "не пришёл");
			at[0] = knocks.sack();
			int gifts = level.getBlockState(at[0]).getValue(SackBlock.GIFTS);
			yard.check(gifts == 2 + first[0], "подарков " + gifts);
			yard.check(at[0].closerToCenterThan(yard.at(14, 16), 5), "не у двери: " + at[0].subtract(yard.o));
			click(level, yard.target, at[0]);
			yard.check(level.getBlockState(at[0]).getValue(SackBlock.GIFTS) == gifts - 1 && !dropped(level, at[0], Items.ROOTED_DIRT), "первый не выдал");
			click(level, yard.target, at[0]);
			yard.check(level.getBlockState(at[0]).is(StoryInit.SACK) && !director.wants(yard.target), "наказал без предупреждения");
			Feast copy = Feast.copy(Feast.of(level.getServer()), level.registryAccess());
			yard.check(at[0].equals(copy.knocks.sack()) && copy.knocks.times() == first[0] + 1, "забыл мешок после загрузки");
			click(level, yard.target, at[0]);
			yard.check(level.getBlockState(at[0]).isAir() && knocks.sack() == null, "мешок остался");
			yard.check(dropped(level, at[0], Items.ROOTED_DIRT), "внутри не земля");
			yard.check(director.wants(yard.target) || Memory.of(level).gone(level), "не запомнил, кто взял");
			yard.check(knocks.come(level), "не пришёл второй раз");
			at[0] = knocks.sack();
			yard.check(level.getBlockState(at[0]).getValue(SackBlock.GIFTS) == 3 + first[0], "во второй раз не на один больше");
			level.setDayTime(level.getDayTime() + 6000);
		});
		yard.later(60, () -> {
			yard.check(knocks.sack() == null && level.getBlockState(at[0]).is(StoryInit.GIFT) && level.getBlockState(at[0]).getValue(GiftBlock.WRAP) != GiftBlock.HIS, "утром нет обычного свёртка");
			finish(yard);
		});
	}
}
