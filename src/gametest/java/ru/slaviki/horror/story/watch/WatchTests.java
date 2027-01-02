package ru.slaviki.horror.story.watch;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.story.StoryNet;
import ru.slaviki.horror.story.Towers;

public class WatchTests implements FabricGameTest {
	private static CompoundTag saved(NightWatch watch, ServerLevel level) {
		return watch.save(new CompoundTag(), level.registryAccess());
	}

	private static Towers.Tower tower(int id, BlockPos pos) {
		Towers.Tower t = new Towers.Tower();
		t.id = id;
		t.generator = pos.below(20);
		t.terminals.add(pos);
		t.running = true;
		t.fuel = 6000;
		return t;
	}

	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper test) {
		ServerPlayer p = test.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		return p;
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void oneWatchAndOneAnswer(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		long time = level.getDayTime();
		ServerPlayer a = player(test), b = player(test);
		try {
			NightWatch w = NightWatch.load(new CompoundTag(), level.registryAccess());
			Towers.Tower own = tower(1, a.blockPosition()), other = tower(2, a.blockPosition().east(50));
			level.setDayTime(6000);
			w.act(a, own, StoryNet.WATCH, "");
			test.assertTrue(!saved(w, level).contains("Tower"), "записали днём");
			level.setDayTime(15000);
			own.running = false;
			own.reserve = 600;
			w.act(a, own, StoryNet.WATCH, "");
			test.assertTrue(!saved(w, level).contains("Tower"), "записали на резерве");
			own.running = true;
			w.act(a, own, StoryNet.WATCH, "");
			w.act(b, other, StoryNet.WATCH, "");
			CompoundTag tag = saved(w, level);
			test.assertTrue(tag.getInt("Tower") == 1 && tag.getList("Crew", Tag.TAG_COMPOUND).size() == 1, "другая вышка перехватила смену");
			test.assertTrue(tag.getInt("Total") == 3 || tag.getInt("Total") == 4, "неверное число событий");
			w.act(b, own, StoryNet.WATCH, "");
			tag = saved(w, level);
			test.assertTrue(tag.getList("Crew", Tag.TAG_COMPOUND).size() == 2, "не взяли второго");
			tag.putBoolean("COUNT", true);
			tag.putString("Event", "COUNT");
			tag.putInt("People", 0);
			tag.putLong("Until", level.getGameTime() + 1800);
			w = NightWatch.load(tag, level.registryAccess());
			CompoundTag view = new CompoundTag();
			w.view(level, own, b, view);
			test.assertTrue(view.getInt("Claim") == 1 && w.goal(level, a).getBoolean("Timer"), "нет лишнего или таймера");
			w.act(b, other, StoryNet.COUNT, "0");
			w.act(a, own, StoryNet.COUNT, "-1");
			test.assertTrue(w.goal(level, b) != null, "принят чужой или неверный пакет");
			w.act(b, own, StoryNet.COUNT, "0");
			w.act(a, own, StoryNet.COUNT, "0");
			test.assertTrue(saved(w, level).getInt("Done") == 1 && w.goal(level, a) == null, "ответ засчитан не один раз");
			tag = saved(w, level);
			tag.putBoolean("CALL", true);
			tag.putString("Event", "CALL");
			tag.putInt("Who", 2);
			tag.putBoolean("Fake", true);
			tag.putLong("Until", level.getGameTime() + 1800);
			w = NightWatch.load(tag, level.registryAccess());
			w.act(a, own, StoryNet.REFUSE, "");
			test.assertTrue(saved(w, level).getInt("Done") == 2, "не распознали чужого");
			tag = saved(w, level);
			tag.putLong("LastHere", level.getGameTime() - 1801);
			tag.putLong("Rail", a.blockPosition().asLong());
			tag.putInt("Ice", 6);
			w = NightWatch.load(tag, level.registryAccess());
			test.assertTrue(w.iced(1) && !w.iced(2), "лёд не на той вышке");
			w.tick(level);
			w.act(b, other, StoryNet.WATCH, "");
			test.assertTrue(!w.iced(1) && !saved(w, level).contains("Tower"), "после ухода остался лёд или началась вторая смена");
			level.setDayTime(39000);
			w.act(b, other, StoryNet.WATCH, "");
			test.assertTrue(saved(w, level).getInt("Tower") == 2, "на следующую ночь нельзя заступить");
		} finally {
			level.setDayTime(time);
			level.getServer().getPlayerList().remove(a);
			level.getServer().getPlayerList().remove(b);
		}
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void railAndCrank(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		long time = level.getDayTime();
		ServerPlayer p = player(test);
		BlockPos cabin = test.absolutePos(new BlockPos(2, 2, 2));
		BlockPos rail = cabin.east();
		try {
			level.setDayTime(16000);
			p.moveTo(cabin.getX() + .5, cabin.getY(), cabin.getZ() + .5);
			level.setBlock(rail, Blocks.SPRUCE_TRAPDOOR.defaultBlockState(), 3);
			Towers.Tower own = tower(3, cabin);
			NightWatch watch = new NightWatch();
			watch.act(p, own, StoryNet.WATCH, "");
			CompoundTag tag = saved(watch, level);
			tag.putLong("Rail", rail.asLong());
			tag.putInt("Ice", 6);
			tag.putBoolean("ICE", true);
			tag.putString("Event", "ICE");
			tag.putLong("Until", level.getGameTime() + 1800);
			watch = NightWatch.load(tag, level.registryAccess());
			test.assertTrue(!watch.hit(p, cabin), "попадание мимо перил");
			for (int i = 0; i < 5; i++) {
				test.assertTrue(watch.hit(p, rail) && watch.iced(3), "лёд сошёл раньше шестого удара");
			}
			watch = NightWatch.load(saved(watch, level), level.registryAccess());
			test.assertTrue(watch.hit(p, rail) && !watch.iced(3), "потеряли удары при загрузке");
			tag = saved(watch, level);
			tag.putBoolean("CHOKE", true);
			tag.putString("Event", "CHOKE");
			tag.putLong("Until", level.getGameTime() + 1800);
			watch = NightWatch.load(tag, level.registryAccess());
			watch.cranked(level, tower(4, cabin));
			test.assertTrue(watch.goal(level, p) != null, "засчитали соседний генератор");
			watch.cranked(level, own);
			test.assertTrue(saved(watch, level).getInt("Done") == 2, "не засчитали ремонт");
		} finally {
			level.setDayTime(time);
			level.getServer().getPlayerList().remove(p);
		}
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void fireAndBarrel(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos at = test.absolutePos(new BlockPos(2, 3, 2));
		level.setBlock(at.below(), Blocks.STONE.defaultBlockState(), 3);
		level.setBlock(at, Blocks.CAMPFIRE.defaultBlockState(), 3);
		CompoundTag tag = new CompoundTag();
		tag.putLong("Fire", at.asLong());
		tag.putInt("Snow", 3);
		WatchGround g = new WatchGround();
		g.load(tag);
		g.extinguish(level);
		test.assertTrue(level.getBlockState(at).is(Blocks.SNOW) && level.getBlockState(at).getValue(SnowLayerBlock.LAYERS) == 3, "не вернули снег");
		g.load(tag);
		level.setBlock(at, Blocks.STONE.defaultBlockState(), 3);
		g.extinguish(level);
		test.assertTrue(level.getBlockState(at).is(Blocks.STONE), "уборка стёрла постройку");
		level.setBlock(at.east().below(), Blocks.STONE.defaultBlockState(), 3);
		g.reward(level, at, 3);
		int barrels = 0, carrots = 0, batteries = 0;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, -2, -2), at.offset(2, 2, 2))) {
			if (level.getBlockState(p).is(Blocks.BARREL) && level.getBlockEntity(p) instanceof RandomizableContainerBlockEntity box) {
				barrels++;
				for (int slot = 0; slot < box.getContainerSize(); slot++) {
					var stack = box.getItem(slot);
					if (stack.is(Things.BATTERY)) {
						batteries += stack.getCount();
					} else if (stack.is(Items.GOLDEN_CARROT)) {
						carrots += stack.getCount();
					}
				}
			}
		}
		test.assertTrue(barrels == 1 && carrots >= 6 && batteries > 0, "не выдали бочку с прибавкой");
		test.succeed();
	}
}
