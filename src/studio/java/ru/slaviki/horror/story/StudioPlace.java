package ru.slaviki.horror.story;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Для съёмки: место дня (могила, стол, снеговики, книга, музыка) в этой точке */
public final class StudioPlace {
	private StudioPlace() {
	}

	/** Место кольца или его вышка: ближнее к точке */
	public static ru.slaviki.horror.story.build.PlacePiece nook(ServerLevel level, BlockPos from, String kind) {
		return Sites.nearest(level, from, kind);
	}

	public static void here(ServerLevel level, ServerPlayer player, BlockPos at, String errand, boolean again) {
		Story story = Story.of(level);
		Errand one = Errand.valueOf(errand.toUpperCase(java.util.Locale.ROOT));
		story.set(one, Story.day(level));
		story.duty().twist(again);
		for (int i = 0; i < 40 && !story.duty().places().ready(); i++) {
			story.duty().places().here(at);
			story.duty().places().tick(level, story, one, List.of(player));
		}
	}
}
