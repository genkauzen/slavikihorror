package ru.slaviki.horror.dev;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import ru.slaviki.horror.night.Storm;

/** tools/look.sh: как выглядит зима в настоящей игре. Снимает снегопад, метель, ясную ночь и свет в руке. У игроков выключено. */
final class Look {
	/** Тиков между сменой сцены и снимком: погода набирает силу не сразу */
	private static final int SETTLE = 20 * 14;
	private static final String[] SHOTS = {"1_day", "2_snowfall", "3_blizzard", "4_blizzard_torch", "5_night", "6_night_torch", "7_after_storm", "8_after_storm_night"};
	private static int shot = -1, age;
	private static volatile String take;
	private static boolean asked;

	private Look() {
	}

	static void start() {
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (screen instanceof TitleScreen && !asked) {
				asked = true;
				mc.execute(() -> mc.createWorldOpenFlows().createFreshLevel("look", new LevelSettings("look", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
						new WorldOptions(1922, true, false), all -> all.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), mc.screen));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getPlayerList().getPlayers().isEmpty() || shot >= SHOTS.length) {
				return;
			}
			var player = server.getPlayerList().getPlayers().getFirst();
			var level = server.overworld();
			long day = 1;
			while (Storm.front(level.getSeed(), day) == null) {
				day++;
			}
			var front = Storm.front(level.getSeed(), day);
			if (shot < 0 || ++age > SETTLE) {
				if (shot >= 0) {
					take = SHOTS[shot];
				}
				age = 0;
				if (++shot >= SHOTS.length) {
					return;
				}
				long time = switch (shot) {
					case 0 -> 6000;
					case 1 -> day * 24000 + front.from() + 300;
					case 2, 3 -> day * 24000 + front.storm() + 800;
					default -> (day + 3) * 24000 + 18000;
				};
				while (shot >= 4 && Storm.at(level.getSeed(), time) != Storm.Sky.CLEAR) {
					time += 24000;
				}
				if (shot == 6) {
					time = time / 24000 * 24000 + 8000;
				}
				level.setDayTime(time);
				level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
				level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(shot == 6 ? 300 : 3, server);
				boolean torch = shot == 3 || shot == 5;
				player.getInventory().setItem(0, torch ? new ItemStack(Items.TORCH) : ItemStack.EMPTY);
				player.getInventory().selected = 0;
			}
			player.connection.teleport(player.getX(), player.getY(), player.getZ(), 30, 4);
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level == null) {
				return;
			}
			mc.options.hideGui = true;
			if (take != null) {
				String name = take;
				take = null;
				Screenshot.grab(mc.gameDirectory, "look_" + name + ".png", mc.getMainRenderTarget(), text -> System.out.println("[Look] снят " + name));
				if (name.equals(SHOTS[SHOTS.length - 1])) {
					mc.execute(mc::stop);
				}
			}
		});
	}
}
