package ru.slaviki.tests.story;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import ru.slaviki.horror.story.Notes;
import ru.slaviki.horror.story.Outing;
import ru.slaviki.horror.story.Park;
import ru.slaviki.horror.story.Relay;
import ru.slaviki.horror.story.Sites;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.StoryTestAccess;
import ru.slaviki.horror.story.build.Nooks;
import ru.slaviki.horror.story.build.OldLand;
import ru.slaviki.horror.story.yule.GarlandBlock;

/** Каток, вахтовка, ретранслятор и почта: стоят, всё достижимо, вылазки засчитываются и переживают перезагрузку */
public final class WinterChecks {
	private static final int FAR = 20000;
	private static final long SEED = -6406519336707966299L;

	private WinterChecks() {
	}

	private static BlockPos plot(int x, int z) {
		return new BlockPos(FAR + x * 112, 80, FAR + z * 112);
	}

	private static Site.Slope slope(int kind) {
		return switch (kind) {
			case 0 -> (x, z) -> 0;
			case 1 -> (x, z) -> Math.floorDiv(x, 9);
			default -> (x, z) -> (int) Math.round(Math.sin(x * .16) * 1.4 + Math.cos(z * .13) * 1.4);
		};
	}

	public static void places(GameTestHelper test) {
		List<String> bad = new ArrayList<>();
		String[] kinds = {Sites.RINK, Sites.BUS, Sites.RELAY, Sites.POST};
		for (int k = 0; k < kinds.length; k++) {
			for (int i = 0; i < 3; i++) {
				Site site = new Site(test.getLevel(), kinds[k], 0, 0, plot(k, i), Rotation.values()[(i + k) % 4], 51 + k * 3 + i, 24, slope(i));
				boolean lever = kinds[k].equals(Sites.RINK) || kinds[k].equals(Sites.RELAY);
				bad.addAll(BuildChecks.check(site, kinds[k] + "_" + i, lever ? new String[]{"chest", "lever"}
						: kinds[k].equals(Sites.POST) ? new String[]{"chest", "mailbox"} : new String[]{"chest"}));
			}
		}
		BuildChecks.end(test, bad);
	}

	/** Расстановка с новыми наборами и без них: кольцо, его вышка и отрог на своих местах */
	public static void olderStay(GameTestHelper test) {
		Set<String> before = older(state(test.getLevel(), false)), after = older(state(test.getLevel(), true));
		test.assertTrue(before.equals(after) && before.size() > 10, "прежние места сдвинулись: " + before.size() + " и " + after.size());
		test.assertTrue(OldLand.blank("minecraft:structure_starts") && !OldLand.blank("minecraft:structure_references") && !OldLand.blank("minecraft:full") && !OldLand.blank(""),
				"заготовкой считается не то");
		test.succeed();
	}

	private static ChunkGeneratorStructureState state(ServerLevel level, boolean winter) {
		var access = level.registryAccess();
		var generator = (NoiseBasedChunkGenerator) access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).overworld().orElseThrow().generator();
		RandomState random = RandomState.create(generator.generatorSettings().value(), access.lookupOrThrow(Registries.NOISE), SEED);
		return ChunkGeneratorStructureState.createForNormal(random, SEED, generator.getBiomeSource(),
				access.lookupOrThrow(Registries.STRUCTURE_SET).filterElements((StructureSet set) -> winter || !(set.placement() instanceof Nooks)
						|| set.structures().stream().noneMatch(each -> Sites.WINTER.contains(each.structure().unwrapKey().orElseThrow().location().getPath()))));
	}

	private static Set<String> older(ChunkGeneratorStructureState state) {
		Set<String> found = new TreeSet<>();
		for (var set : state.possibleStructureSets()) {
			String name = set.getRegisteredName().substring(set.getRegisteredName().indexOf(':') + 1);
			if (!(set.value().placement() instanceof Nooks nooks) || Sites.WINTER.contains(name)) {
				continue;
			}
			for (int x = -200; x <= 200; x += nooks.spacing()) {
				for (int z = -200; z <= 200; z += nooks.spacing()) {
					ChunkPos one = nooks.getPotentialStructureChunk(SEED, x, z);
					if (nooks.isStructureChunk(state, one.x, one.z)) {
						found.add(name + " " + one);
					}
				}
			}
		}
		return found;
	}

	@SuppressWarnings("removal")
	public static void outings(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		level.setDayTime(1000);
		level.getDataStorage().set("slaviki_story", new Story());
		StoryTestAccess.reloadWinter(level);
		Site rink = new Site(level, Sites.RINK, 0, 0, plot(6, 0), Rotation.NONE, 7, 24, slope(0));
		ServerPlayer first = test.makeMockServerPlayerInLevel(), second = test.makeMockServerPlayerInLevel();
		BlockPos at = rink.mark("chest");
		first.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
		second.teleportTo(at.getX() + .5, at.getY(), at.getZ() + 1.5);
		StoryTestAccess.boardTick(level);

		// каток: рубильник зажигает все нитки, вылазка переживает перезагрузку до щелчка
		StoryTestAccess.setSlot(level, true, Outing.RINK_LIGHTS);
		StoryTestAccess.reloadWinter(level);
		test.assertTrue(Story.of(level).board().far() != null, "вылазка катка не пережила перезагрузку");
		List<BlockPos> garlands = rink.built.stream().filter(pos -> level.getBlockState(pos).getBlock() instanceof GarlandBlock).toList();
		test.assertTrue(garlands.size() >= 12 && garlands.stream().noneMatch(pos -> level.getBlockState(pos).getValue(GarlandBlock.LIT)), "гирлянды не погашены: " + garlands.size());
		Park.rink(level, rink.piece, true);
		test.assertTrue(garlands.stream().allMatch(pos -> level.getBlockState(pos).getValue(GarlandBlock.LIT)), "горят не все");
		test.assertTrue(done(level) == 1, "каток не засчитан");

		// вахтовка: лист прочитан
		StoryTestAccess.setSlot(level, true, Outing.BUS_SHEET);
		StoryTestAccess.giveNote(level, Notes.BUS_SHEET);
		StoryTestAccess.boardTick(level);
		test.assertTrue(done(level) == 2, "путевой лист не засчитан");

		// ретранслятор: держится до рассвета
		test.assertTrue(!Relay.on(level), "ретранслятор включён сам");
		StoryTestAccess.setSlot(level, true, Outing.RELAY_ON);
		Park.relay(level);
		StoryTestAccess.reloadWinter(level);
		test.assertTrue(Relay.on(level), "ретранслятор не пережил перезагрузку");
		StoryTestAccess.boardTick(level);
		test.assertTrue(done(level) == 3, "ретранслятор не засчитан");
		level.setDayTime(23999);
		test.assertTrue(Relay.on(level), "выключился до рассвета");
		level.setDayTime(24000);
		test.assertTrue(!Relay.on(level), "не выключился на рассвете");
		level.setDayTime(1000);

		// почта: письмо из руки, чужой лист не годится; тот, кто умер, не мешает второму
		ItemStack other = new ItemStack(StoryInit.NOTE), letter = new ItemStack(StoryInit.NOTE);
		other.set(StoryInit.NOTE_ID, 1);
		letter.set(StoryInit.NOTE_ID, Notes.LETTER);
		second.setItemInHand(InteractionHand.MAIN_HAND, letter);
		test.assertTrue(!Park.lay(level, second), "письмо приняли без вылазки");
		StoryTestAccess.setSlot(level, true, Outing.POST_LETTER);
		StoryTestAccess.reloadWinter(level);
		first.kill();
		second.setItemInHand(InteractionHand.MAIN_HAND, other);
		test.assertTrue(!Park.lay(level, second), "под ёлку ушёл чужой лист");
		second.setItemInHand(InteractionHand.MAIN_HAND, letter);
		test.assertTrue(Park.lay(level, second) && second.getMainHandItem().isEmpty(), "письмо не принято");
		test.assertTrue(done(level) == 4, "почта не засчитана");

		// пропавшая бумага находится сама, если постоять на месте
		level.setDayTime(24000 + 1000);
		StoryTestAccess.boardTick(level);
		level.getDataStorage().set("slaviki_story", new Story());
		StoryTestAccess.boardTick(level);
		StoryTestAccess.setSlot(level, true, Outing.BUS_SHEET);
		CompoundTag board = StoryTestAccess.saveBoard(level);
		board.getCompound("Far").putLong("At", second.blockPosition().asLong());
		StoryTestAccess.loadBoard(level, board);
		for (int i = 0; i < 91; i++) {
			StoryTestAccess.boardTick(level);
		}
		test.assertTrue(Story.of(level).notes().contains(Notes.BUS_SHEET), "пропавший лист не вернулся");

		level.getServer().getPlayerList().remove(first);
		level.getServer().getPlayerList().remove(second);
		level.getDataStorage().set("slaviki_story", new Story());
		level.setDayTime(1000);
		test.succeed();
	}

	private static long done(ServerLevel level) {
		return Story.of(level).board().doneToday(Story.day(level));
	}
}
