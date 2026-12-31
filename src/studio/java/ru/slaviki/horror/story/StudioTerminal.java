package ru.slaviki.horror.story;

import net.minecraft.server.level.ServerPlayer;

/** Для съёмки: открыть терминал ближайшей вышки, не нажимая на блок */
public final class StudioTerminal {
	private StudioTerminal() {
	}

	public static void open(ServerPlayer player) {
		Towers.Tower tower = Towers.of(player.serverLevel()).near(player.blockPosition(), 60);
		if (tower != null) {
			StoryNet.send(player, new StoryNet.TerminalView(player.blockPosition(), true, Terminal.view(player.serverLevel(), tower, player)));
		}
	}
}
