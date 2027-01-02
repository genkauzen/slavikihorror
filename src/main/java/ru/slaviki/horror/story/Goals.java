package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import ru.slaviki.horror.story.cases.Cases;
import ru.slaviki.horror.two.Chapter;

/**
 * Одно главное и одно рядом. Главное - {@link Lead}, рядом - ровно одно побочное дело из тех, что идут.
 * Остальные дела живут и засчитываются как раньше, их просто не показывают. Кроме памяти о последнем выборе, ничего не меняет.
 */
final class Goals {
	/** Дела со счётчиком секунд: показываем не «сколько из», а сколько осталось */
	private static final List<Outing> TIMERS = List.of(Outing.CAMP_FIRE, Outing.HUT_NIGHT, Outing.MONITOR);
	private static final UUID NOBODY = new UUID(0, 0);
	/** Как часто проверять, не сменилось ли что-то */
	private static final int STEP = 40;

	private Goals() {
	}

	private record Choice(String id, int rank, double far, Board.Slot slot) {
	}

	static void init() {
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Story.of(server).sent.remove(handler.player.getUUID()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Story.of(server).sent.remove(handler.player.getUUID()));
	}

	static CompoundTag main(ServerLevel level, Story story, ServerPlayer reader) {
		CompoundTag two = Chapter.of(level.getServer()).goal(level, reader);
		if (two != null) {
			return here(level, reader, two);
		}
		CompoundTag tag = Lead.of(level, story, reader);
		tag.putString("Kind", "lead");
		return here(level, reader, tag);
	}

	/** null - побочных дел сейчас нет */
	static CompoundTag side(ServerLevel level, Story story, ServerPlayer reader) {
		CompoundTag watch = ru.slaviki.horror.story.watch.NightWatch.of(level.getServer()).goal(level, reader);
		if (watch != null) {
			return watch;
		}
		CompoundTag two = Chapter.of(level.getServer()).side(level, reader);
		if (two != null) {
			return here(level, reader, two);
		}
		CompoundTag current = Cases.of(level.getServer()).goal(level, reader);
		if (current != null) {
			current.putString("Kind", "case");
			return here(level, reader, current);
		}
		UUID who = reader == null ? NOBODY : reader.getUUID();
		BlockPos here = reader == null || reader.level() != level ? level.getSharedSpawnPos() : reader.blockPosition();
		List<Choice> choices = new ArrayList<>();
		Errand errand = story.errand();
		if (errand != null && errand.duty && !story.errandDone()) {
			choices.add(new Choice("e:" + errand.name() + ":" + story.errandDay(), 0, 0, null));
		}
		Board board = story.board();
		if (board.doneToday(Story.day(level)) < Board.CAP) {
			for (Board.Slot slot : new Board.Slot[]{board.far(), board.near()}) {
				if (slot != null) {
					double far = slot.at == null ? Double.MAX_VALUE : Math.hypot(slot.at.getX() - here.getX(), slot.at.getZ() - here.getZ());
					choices.add(new Choice(id(slot), slot.came ? 1 : 2, far, slot));
				}
			}
		}
		if (choices.isEmpty()) {
			story.shown.remove(who);
			return null;
		}
		int rank = choices.stream().mapToInt(Choice::rank).min().orElseThrow();
		String last = story.shown.get(who);
		// пока показанное дело идёт и важнее ничего не появилось, оно не меняется, как бы человек ни ходил
		Choice pick = choices.stream().filter(c -> c.rank() == rank && c.id().equals(last)).findFirst()
				.orElseGet(() -> choices.stream().filter(c -> c.rank() == rank).min(java.util.Comparator.comparingDouble(Choice::far)).orElseThrow());
		story.shown.put(who, pick.id());
		CompoundTag tag;
		if (pick.slot() == null) {
			tag = new CompoundTag();
			tag.putString("Kind", "errand");
			tag.putString("Id", errand.id());
			tag.putInt("Have", story.progressToday());
			tag.putInt("Goal", errand.goal);
			BlockPos to = reader == null || reader.level() != level ? null : story.duty().target(level, errand, reader);
			if (to != null) {
				tag.putInt("Way", Sites.way(here, to));
				tag.putInt("Far", Math.max(5, (int) Math.round(Math.hypot(reader.getX() - to.getX(), reader.getZ() - to.getZ()) / 5) * 5));
				tag.putInt("X", to.getX());
				tag.putInt("Z", to.getZ());
			}
		} else {
			tag = Board.slotView(level, pick.slot(), reader);
			tag.putString("Kind", "outing");
			if (TIMERS.contains(pick.slot().outing)) {
				tag.putBoolean("Timer", true);
			}
		}
		return here(level, reader, tag);
	}

	static String id(Board.Slot slot) {
		return "o:" + slot.outing.name() + ":" + slot.since;
	}

	/** В другом измерении координаты надземного мира никуда не ведут */
	private static CompoundTag here(ServerLevel level, ServerPlayer reader, CompoundTag tag) {
		if (reader != null && reader.level() != level) {
			for (String key : new String[]{"Way", "Far", "X", "Z", "Half", "Val", "HalfBoth", "NearEar"}) {
				tag.remove(key);
			}
		}
		return tag;
	}

	/** То, что видно строкой на экране. Расстояние и стрелку клиент считает сам, поэтому их тут нет и на ходу пакет не меняется */
	static CompoundTag packet(ServerLevel level, Story story, ServerPlayer reader) {
		CompoundTag tag = new CompoundTag();
		CompoundTag main = main(level, story, reader), side = side(level, story, reader);
		main.remove("Way");
		main.remove("Far");
		tag.put("Main", main);
		if (side != null) {
			side.remove("Way");
			side.remove("Far");
			tag.put("Side", side);
		}
		// растут только от настоящего дела: по ним клиент отличает «сделано» от простой смены цели
		int done = story.relics().size();
		for (Task task : Task.values()) {
			done += story.done(task) ? 1 : 0;
		}
		for (Relic relic : Relic.values()) {
			done += story.placed(relic) ? 1 : 0;
		}
		tag.putInt("Done", done + Chapter.of(level.getServer()).done());
		tag.putInt("SideDone", story.board().doneToday(Story.day(level)) + (story.errand() != null && story.errand().duty && story.errandDone() ? 1 : 0) + Cases.of(level.getServer()).count());
		return tag;
	}

	/** Что послать этому игроку; null - он это уже видел */
	static CompoundTag fresh(ServerLevel level, Story story, ServerPlayer player) {
		CompoundTag now = packet(level, story, player);
		return now.equals(story.sent.put(player.getUUID(), now)) ? null : now;
	}

	static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		Story story = Story.of(server);
		boolean due = server.getTickCount() % STEP == 0;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			// вошедшему - сразу, остальным раз в две секунды
			if (!due && story.sent.containsKey(player.getUUID()) || !ServerPlayNetworking.canSend(player, StoryNet.Goal.TYPE)) {
				continue;
			}
			CompoundTag now = fresh(level, story, player);
			if (now != null) {
				StoryNet.send(player, new StoryNet.Goal(now));
			}
		}
	}
}
