package ru.slaviki.horror.intruder;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/** tools/net.sh: к настоящему серверу по сети подключается настоящая игра, и Intruder по очереди показывает ей трюки. Ищем то, чего не видно в одиночном мире. */
public class Net implements ModInitializer {
	private static final String[] TRICKS = {DashAct.ID, PeekAct.ID, FollowAct.ID, DropAct.ID, SantaAct.ID, HuntAct.ID};
	private static final int EACH = 20 * 20;
	private int age, waited;

	@Override
	public void onInitialize() {
		if (System.getProperty("slaviki.net") != null) {
			ServerTickEvents.END_SERVER_TICK.register(this::tick);
		}
	}

	private static void say(String text) {
		System.out.println("[Net] " + text);
	}

	private void tick(MinecraftServer server) {
		Director director = Director.of(server);
		if (server.getPlayerList().getPlayers().isEmpty()) {
			if (age > 0 || ++waited > 20 * 90) {
				say(age > 0 ? "ПЛОХО: игрок отвалился на " + age / 20 + "-й секунде" : "ПЛОХО: никто не пришёл");
				server.halt(false);
			}
			return;
		}
		ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
		if (age++ == 0) {
			say("вошёл " + player.getScoreboardName());
			server.overworld().setDayTime(24000L * 20 + 15000);
			director.pause(20 * 600);
			// точка появления бывает на берегу, где ему негде выйти: уводим в ближайший лес
			var wood = server.overworld().findClosestBiome3d(biome -> biome.is(net.minecraft.tags.BiomeTags.IS_FOREST) || biome.is(net.minecraft.tags.BiomeTags.IS_TAIGA), player.blockPosition(), 3000, 32, 64);
			if (wood != null) {
				var at = wood.getFirst().offset(24, 0, 24);
				server.overworld().getChunk(at);
				at = server.overworld().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
				player.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
				say("лес " + at.toShortString() + " " + wood.getSecond().unwrapKey().map(key -> key.location().toString()).orElse(""));
			}
			player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 20 * 600, 4, false, false));
		}
		int step = (age - 200) / EACH;
		if (age < 200 || (age - 200) % EACH != 0) {
			return;
		}
		if (director.body() != null) {
			say("было: " + Director.trace());
			director.dismiss();
		}
		if (step < TRICKS.length) {
			server.tell(new net.minecraft.server.TickTask(server.getTickCount() + 2, () -> {
				String problem = director.play(TRICKS[step], player, true);
				say(TRICKS[step] + ": " + (problem == null ? "вышел" : problem));
			}));
		} else {
			say("ок, продержался " + age / 20 + " с");
			server.halt(false);
		}
	}
}
