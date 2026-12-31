package ru.slaviki.horror.story;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/** Плита саркофага: в замке на неё кладут три вещи, на поляне из неё берут землю */
public final class Tomb {
	private Tomb() {
	}

	private static void say(ServerPlayer player, String key) {
		player.displayClientMessage(Component.translatable("message.slaviki_story." + key), true);
	}

	public static void lay(ServerPlayer player, BlockPos pos, ItemStack stack) {
		ServerLevel level = player.serverLevel();
		BlockState state = level.getBlockState(pos);
		Relic relic = Relic.of(stack.getItem());
		Story story = Story.of(level);
		if (state.getValue(relic.property) || story.finale().active()) {
			return;
		}
		if (!story.isTomb(level, pos)) {
			say(player, "wrong_tomb");
			return;
		}
		if (story.act() < 4) {
			player.displayClientMessage(Component.translatable("message.slaviki_story.too_early_day", Task.firstDay(4)), true);
			return;
		}
		if (story.won()) {
			say(player, "tomb_empty");
			return;
		}
		if (Story.day(level) < story.finale().retryDay()) {
			say(player, "tomb_cold");
			return;
		}
		if (!Finale.dark(level)) {
			say(player, "not_night");
			return;
		}
		level.setBlock(pos, state.setValue(relic.property, true), 3);
		stack.consume(1, player);
		level.playSound(null, pos, StoryInit.STONE, SoundSource.BLOCKS, 1, .6f);
		story.laid(level, player, relic, pos);
	}

	/** Пустой рукой: забрать вещь назад. На чужих могилах земля - просто земля, если нужную уже нашли. */
	public static void take(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.serverLevel();
		BlockState state = level.getBlockState(pos);
		Story story = Story.of(level);
		if (story.finale().active()) {
			say(player, "hold_on");
			return;
		}
		if (story.won() && story.isTomb(level, pos)) {
			story.give(player, 68);
			story.finish(level, Task.OWN_NAMES);
			level.playSound(null, pos, StoryInit.PAPER, SoundSource.BLOCKS, .8f, .9f);
			return;
		}
		for (Relic relic : Relic.values()) {
			if (state.getValue(relic.property)) {
				boolean own = story.taken(level, relic, pos);
				Item item = own || !story.relics().contains(relic) ? relic.item() : Items.DIRT;
				level.setBlock(pos, state.setValue(relic.property, false), 3);
				level.playSound(null, pos, StoryInit.STONE, SoundSource.BLOCKS, .8f, .8f);
				ItemStack got = new ItemStack(item);
				if (!player.addItem(got)) {
					player.drop(got, false);
				}
				return;
			}
		}
		Relic lost = story.isTomb(level, pos) && story.act() >= 4 && !story.won() ? story.lost(level.getGameTime()) : null;
		if (lost != null) {
			// иначе потерянная вещь навсегда закрыла бы последнюю ночь
			ItemStack back = new ItemStack(lost.item());
			story.returned(lost, level);
			if (!player.addItem(back)) {
				player.drop(back, false);
			}
			level.playSound(null, pos, StoryInit.STONE, SoundSource.BLOCKS, .8f, .6f);
			say(player, "relic_back");
			return;
		}
		say(player, story.isTomb(level, pos) ? "tomb_hint" : "tomb_empty");
	}
}
