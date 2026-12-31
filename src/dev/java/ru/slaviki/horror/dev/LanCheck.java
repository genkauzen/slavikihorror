package ru.slaviki.horror.dev;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.crawl.Crawl;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.Intruder;

/** tools/lan.sh: один играет в своём мире и открывает его для сети, второй заходит гостем. Проверяем то, что увидят друзья. У игроков выключено. */
public class LanCheck implements ClientModInitializer {
	private static final String ROLE = System.getProperty("slaviki.lan");
	private static final int PORT = 25598, SHOW = 20 * 7;
	private static final String[] OUT = {"dash", "peek", "follow", "behind", "scarecrow", "drop", "lure", "double", "mimic", "hunt"}, IN = {"knock", "roof", "door", "prowl", "stare", "burst"};

	private boolean asked, open, wasIn, over;
	private int age, tries, until, waited, rejoined, seen;
	private String now, last = "", shown = "";
	private Deque<String> plan;
	private BlockPos home;

	@Override
	public void onInitializeClient() {
		if (ROLE == null) {
			return;
		}
		if (ROLE.equals("look")) {
			Look.start();
			return;
		}
		if (ROLE.startsWith("old:")) {
			OldWorld.start(ROLE.substring(4));
			return;
		}
		if (ROLE.startsWith("quit")) {
			Quits.start(Integer.parseInt(ROLE.substring(4)));
			return;
		}
		if (ROLE.equals("host")) {
			ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
				if (screen instanceof TitleScreen && !asked) {
					asked = true;
					mc.execute(() -> mc.createWorldOpenFlows().createFreshLevel("lan", new LevelSettings("lan", GameType.SURVIVAL, false, Difficulty.NORMAL, false, new GameRules(), WorldDataConfiguration.DEFAULT),
							new WorldOptions(1922, true, false), all -> all.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), mc.screen));
				}
			});
			ServerTickEvents.END_SERVER_TICK.register(server -> {
				try {
					host(server);
				} catch (RuntimeException e) {
					say("ПЛОХО: " + e);
					e.printStackTrace();
					end(server);
				}
			});
		}
		ClientTickEvents.END_CLIENT_TICK.register(this::look);
	}

	private static void say(String text) {
		System.out.println("[Lan] " + text);
	}

	/** Обе игры: снимок, если Intruder рядом. Гость ещё ползёт и один раз переподключается. */
	private void look(Minecraft mc) {
		boolean guest = ROLE.equals("guest");
		if (mc.level == null || mc.player == null) {
			if (guest && wasIn && rejoined == 1 && ++waited == 60) {
				rejoined = 2;
				ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString("127.0.0.1:" + PORT), new ServerData("lan", "127.0.0.1:" + PORT, ServerData.Type.OTHER), false, null);
			}
			return;
		}
		wasIn = true;
		seen++;
		String screen = mc.screen == null ? "" : mc.screen.getClass().getSimpleName();
		if (!screen.equals(shown)) {
			shown = screen;
			say("экран: " + (screen.isEmpty() ? "игра" : screen) + (mc.isWindowActive() ? ", окно в фокусе" : ""));      // видно, если в тест вмешался человек
		}
		if (guest && seen == 100) {
			ClientPlayNetworking.send(new Crawl.Payload(true));
		} else if (guest && seen == 200) {
			ClientPlayNetworking.send(new Crawl.Payload(false));
		} else if (guest && seen == 400 && !Boolean.getBoolean("slaviki.lan.silent")) {
			mc.player.connection.sendUnsignedCommand("diary on");      // до этой минуты сводок гостя в дневнике быть не должно
		} else if (guest && seen == 900 && rejoined == 0) {
			rejoined = 1;
			mc.level.disconnect();
			mc.disconnect(new TitleScreen());
			return;
		}
		if (seen % 50 == 0) {
			for (var entity : mc.level.entitiesForRendering()) {
				if (entity instanceof Intruder body && body.distanceTo(mc.player) < 40) {
					Screenshot.grab(mc.gameDirectory, "lan_" + ROLE + "_" + String.format("%04d", seen) + ".png", mc.getMainRenderTarget(), text -> {
					});
					say("вижу его за " + (int) body.distanceTo(mc.player) + " бл.");
				}
			}
		}
	}

	private void host(MinecraftServer server) {
		if (over) {
			return;
		}
		if (!open) {
			if (server.getPlayerCount() > 0 && server.getTickCount() > 40) {
				open = true;
				boolean ok = server.publishServer(GameType.SURVIVAL, false, PORT);
				server.setUsesAuthentication(false);        // у второй тестовой игры нет аккаунта
				say(ok ? "открыт для сети" : "ПЛОХО: не открылся");
			}
			return;
		}
		List<ServerPlayer> all = server.getPlayerList().getPlayers();
		ServerPlayer me = all.stream().filter(p -> server.isSingleplayerOwner(p.getGameProfile())).findFirst().orElse(null);
		ServerPlayer friend = all.stream().filter(p -> p != me).findFirst().orElse(null);
		if (me == null || friend == null) {
			if (++until > 20 * 100) {
				say("ПЛОХО: гость не пришёл");
				end(server);
			}
			return;
		}
		ServerLevel level = server.overworld();
		Director director = Director.of(server);
		if (plan == null) {
			plan = new ArrayDeque<>(List.of(OUT));
			plan.addAll(List.of(IN));
			until = 0;
			level.setDayTime(24000L * 25 + 15000);
			say("гость вошёл: " + friend.getScoreboardName());
		}
		age++;
		director.pause(20 * 600);
		for (ServerPlayer player : all) {
			if (!player.hasEffect(MobEffects.DAMAGE_RESISTANCE)) {
				player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 20 * 600, 4, false, false));
			}
		}
		if (age == 150) {
			var seenByMe = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getPlayerByUUID(friend.getUUID());
			say("ползёт: на сервере " + (friend.getPose() == Pose.SWIMMING) + ", на экране хозяина " + (seenByMe != null && seenByMe.getPose() == Pose.SWIMMING));
		}
		if (age < 260) {
			return;
		}
		if (now != null) {
			if (director.body() != null && age % 10 == 0) {
				last = Director.trace();
				face(friend, director.body().getEyePosition());
				if (me.distanceTo(friend) < 12) {
					face(me, director.body().getEyePosition());
				}
			}
			if (age >= until) {
				say(now + ": сыграл, " + last);
				director.dismiss();
				now = null;
				tries = 0;
				until = age + 5;
			}
			return;
		}
		if (age < until) {
			return;
		}
		String next = plan.peek();
		if (next == null) {
			say("ок, все трюки пройдены");
			end(server);
			return;
		}
		boolean inside = List.of(IN).contains(next);
		if (inside) {
			if (home == null) {
				home = build(level, friend.blockPosition());
				until = age + 60;
				friend.teleportTo(home.getX() + .5, home.getY() + 1, home.getZ() + .5);
				me.teleportTo(level, home.getX() + 40.5, ground(level, home.offset(40, 0, 0)), home.getZ() + .5, 0, 0);
				return;
			}
			friend.teleportTo(home.getX() + .5, home.getY() + 1, home.getZ() + .5);
		} else {
			double turn = level.random.nextDouble() * 6.28;
			BlockPos to = BlockPos.containing(me.getX() + Math.cos(turn) * 24, 0, me.getZ() + Math.sin(turn) * 24);
			friend.teleportTo(level, to.getX() + .5, ground(level, to), to.getZ() + .5, 0, 0);
			int away = next.equals("mimic") || next.equals("drop") || next.equals("lure") ? 45 : 5;
			BlockPos mine = to.offset(away, 0, 0);
			me.teleportTo(level, mine.getX() + .5, ground(level, mine), mine.getZ() + .5, 0, 0);
		}
		String problem = director.play(next, friend, true);
		if (problem == null) {
			now = plan.poll();
			last = "";
			until = age + SHOW;
		} else if (++tries > 14) {
			say(next + ": не нашлось места (" + problem + ")");
			plan.poll();
			tries = 0;
		} else {
			until = age + 8;
		}
	}

	private static int ground(ServerLevel level, BlockPos at) {
		level.getChunk(at);
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
	}

	private static void face(ServerPlayer player, Vec3 to) {
		Vec3 way = to.subtract(player.getEyePosition());
		player.connection.teleport(player.getX(), player.getY(), player.getZ(), (float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
	}

	/** Дом с дверью, окнами и факелом, вокруг ровно */
	static BlockPos build(ServerLevel level, BlockPos near) {
		BlockPos floor = new BlockPos(near.getX(), ground(level, near) - 1, near.getZ());
		for (BlockPos p : BlockPos.betweenClosed(floor.offset(-9, 0, -9), floor.offset(9, 14, 9))) {
			level.setBlockAndUpdate(p, p.getY() == floor.getY() ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState());
		}
		for (BlockPos p : BlockPos.betweenClosed(floor.offset(-4, 0, -4), floor.offset(4, 4, 4))) {
			int x = Math.abs(p.getX() - floor.getX()), y = p.getY() - floor.getY(), z = Math.abs(p.getZ() - floor.getZ());
			if (y == 0 || y == 4 || x == 4 || z == 4) {
				level.setBlockAndUpdate(p, y == 2 && (x == 4 && z < 2 || z == 4 && x == 2) ? Blocks.GLASS.defaultBlockState() : Blocks.SPRUCE_PLANKS.defaultBlockState());
			}
		}
		var door = Blocks.SPRUCE_DOOR.defaultBlockState();
		level.setBlock(floor.offset(0, 1, -4), door, 2);
		level.setBlock(floor.offset(0, 2, -4), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
		level.setBlockAndUpdate(floor.offset(3, 1, 3), Blocks.TORCH.defaultBlockState());
		return floor;
	}

	private void end(MinecraftServer server) {
		over = true;
		server.getPlayerList().getPlayers().stream().filter(p -> !server.isSingleplayerOwner(p.getGameProfile())).toList()
				.forEach(p -> p.connection.disconnect(Component.literal("проверка окончена")));
		Minecraft.getInstance().execute(() -> Minecraft.getInstance().stop());
	}
}
