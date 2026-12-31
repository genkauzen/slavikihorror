package ru.slaviki.horror.dev;

import com.mojang.logging.LogUtils;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.House;
import ru.slaviki.horror.intruder.Intruder;

/**
 * Только для разработки, обычный мир, настоящая деревня и лес.
 * ./dev.sh intruder - сам играет трюки, камера летит за ним, снимки в run/screenshots/intruder_*.png. Управление отключено.
 * ./dev.sh play - ставит человека в дом вечером и отдаёт управление, трюки командой /intruder peek|knock|prowl.
 */
public class IntruderCheck implements ClientModInitializer {
	static final boolean ON = Boolean.getBoolean("slaviki.intruder");
	static final boolean PLAY = Boolean.getBoolean("slaviki.play");
	private static final Logger LOG = LogUtils.getLogger();

	/** трюк, время суток, снимать глазами игрока */
	private record Scene(String trick, long time, boolean eyes) {
	}

	private static final Scene[] ALL = {new Scene("knock", 6000, false), new Scene("prowl", 6000, false), new Scene("knock", 18000, true),
			new Scene("peek", 6000, true), new Scene("peek", 12300, false)};
	/** INTRUDER_SCENES=2,3 ./dev.sh intruder - только эти сцены */
	private static final Scene[] SCENES = System.getenv("INTRUDER_SCENES") == null ? ALL
			: java.util.Arrays.stream(System.getenv("INTRUDER_SCENES").split(",")).map(i -> ALL[Integer.parseInt(i)]).toArray(Scene[]::new);
	private static volatile BlockPos bed;
	private static volatile BlockPos forest;
	private static volatile boolean busy;
	private static volatile boolean started;
	private static volatile String state = "";
	private static int ticks;
	private static int scene = -1;
	private static int age;
	private static int shots;
	private static boolean seen;
	private static ArmorStand camera;
	private static Vec3 lens;
	private static volatile Vec3 window;

	@Override
	public void onInitializeClient() {
		if (ON || PLAY) {
			ClientTickEvents.END_CLIENT_TICK.register(IntruderCheck::tick);
		}
		if (ON) {
			HudRenderCallback.EVENT.register((graphics, delta) -> graphics.drawCenteredString(Minecraft.getInstance().font,
					"Автопроверка, управление отключено. Закроется сама.", graphics.guiWidth() / 2, 6, 0xFFB9B9B9));
		}
	}

	private static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null || mc.getOverlay() != null) {
			return;
		}
		if (++ticks == 20) {
			mc.setScreen(null);
			server(IntruderCheck::find);
		}
		if (bed == null) {
			if (ticks > 40 && ticks % 20 == 0) {
				server(IntruderCheck::findBed);
			}
			return;
		}
		if (PLAY) {
			if (!started && !busy) {
				busy = true;
				server((level, player) -> {
					level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true, level.getServer());
					home(level, player, 12200);
					LOG.info("[IntruderCheck] play");
					player.sendSystemMessage(Component.literal("Играешь ты. Команды: /intruder knock, /intruder prowl, /intruder peek (в лесу), /intruder off. Лес: /tp " + forest.getX() + " " + (forest.getY() + 1) + " " + forest.getZ()));
					started = true;
				});
			}
			return;
		}
		mc.options.pauseOnLostFocus = false;
		mc.mouseHandler.releaseMouse();
		KeyMapping.releaseAll();
		if (scene < 0 || started && age > 60 && !seen && state.isEmpty() || age > 1500 || !started && age > 500) {
			LOG.info("[IntruderCheck] scene {} over after {} ticks, started {}", scene, age, started);
			server((level, player) -> Director.of(level.getServer()).dismiss());
			scene++;
			age = 0;
			shots = 0;
			started = false;
			state = "";
			if (scene >= SCENES.length) {
				LOG.info("[IntruderCheck] fps {} done", mc.getFps());
				mc.stop();
				return;
			}
			mc.setCameraEntity(mc.player);
			Scene next = SCENES[scene];
			server((level, player) -> {
				level.getServer().tickRateManager().setTickRate(60);
				level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
				level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
				level.setWeatherParameters(100000, 0, false, false);
				if (next.trick.equals("peek")) {
					level.setDayTime(next.time);
					BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, forest);
					player.teleportTo(level, top.getX() + .5, top.getY(), top.getZ() + .5, 0, 0);
					player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TORCH));
				} else {
					home(level, player, next.time);
				}
			});
		}
		Scene now = SCENES[scene];
		age++;
		if (!started && age > 60 && age % 20 == 0) {
			server((level, player) -> {
				if (now.trick.equals("peek") && age > 70) {
					// в этой чаще не вышло - стать рядом
					BlockPos near = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, forest.offset(level.random.nextInt(81) - 40, 0, level.random.nextInt(81) - 40));
					if (level.getFluidState(near.below()).isEmpty()) {
						player.teleportTo(level, near.getX() + .5, near.getY(), near.getZ() + .5, level.random.nextInt(360), 0);
					}
				}
				String problem = Director.of(level.getServer()).play(now.trick, player, true);
				LOG.info("[IntruderCheck] scene {} {}: {}", scene, now.trick, problem == null ? "ok" : problem);
				if (problem == null) {
					started = true;
					state = "go";
				}
			});
		}
		if (!started) {
			return;
		}
		server((level, player) -> {
			Intruder body = Director.of(level.getServer()).body();
			state = body == null ? "" : body.act().id + (body.act().leaves() ? " leaves" : "") + " peek " + body.peek() + " bend " + body.bend()
					+ " knock " + body.knockY() + " fear " + body.act().fear();
			if (body != null && age % 40 == 0) {
				LOG.info("[IntruderCheck] {} {} at {} speed {}", age, state, body.blockPosition().toShortString(), String.format("%.3f", body.getDeltaMovement().horizontalDistance()));
			}
		});
		Intruder body = null;
		for (var entity : mc.level.entitiesForRendering()) {
			if (entity instanceof Intruder found) {
				body = found;
			}
		}
		seen = body != null;
		if (body == null) {
			return;
		}
		boolean near = body.distanceTo(mc.player) < 26;
		if (now.eyes) {
			mc.setCameraEntity(mc.player);
			if (near && (body.hides() || body.jaw() > .1f || now.trick.equals("knock"))) {
				aim(mc.player, now.trick.equals("knock") && window != null ? window : body.position().add(0, 2.6, 0));
			}
			mc.options.fov().set(now.trick.equals("peek") && body.hides() ? 34 : 70);
		} else {
			mc.options.fov().set(70);
			follow(mc, body);
		}
		if (near && shots < 70 && age % (now.eyes ? 7 : 14) == 0) {
			String name = String.format("intruder_%d_%s_%02d.png", scene, now.trick, shots++);
			Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> { });
		}
	}

	/** Голова игрока поворачивается плавно, как мышью */
	private static void aim(net.minecraft.client.player.LocalPlayer player, Vec3 at) {
		Vec3 to = at.subtract(player.getEyePosition());
		float yaw = (float) Math.toDegrees(Mth.atan2(to.z, to.x)) - 90;
		float pitch = (float) -Math.toDegrees(Mth.atan2(to.y, to.horizontalDistance()));
		player.setYRot(player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()) * .12f);
		player.setXRot(player.getXRot() + (pitch - player.getXRot()) * .12f);
	}

	/** Камера плывёт рядом с ним и не лезет в стены */
	private static void follow(Minecraft mc, Intruder body) {
		boolean first = camera == null || camera.level() != mc.level || camera.distanceTo(body) > 16;
		if (camera == null || camera.level() != mc.level) {
			camera = new ArmorStand(mc.level, 0, 0, 0);
		}
		Vec3 chest = body.position().add(0, 2.1, 0);
		Vec3 forward = Vec3.directionFromRotation(0, body.yBodyRot);
		Vec3 best = null;
		for (float turn : new float[]{1.0f, -1.0f, 1.9f, -1.9f, 2.7f}) {
			Vec3 want = chest.add(forward.yRot(turn).scale(4.6)).add(0, .5, 0);
			Vec3 hit = mc.level.clip(new ClipContext(chest, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, body)).getLocation();
			if (best == null || hit.distanceTo(chest) > best.distanceTo(chest) + 1) {
				best = hit;
			}
		}
		best = chest.add(best.subtract(chest).scale(.9));
		Vec3 old = camera.position();
		lens = first || lens == null ? best : lens.lerp(best, .08);
		Vec3 at = lens;
		Vec3 to = chest.add(0, -.2, 0).subtract(at);
		float yaw = (float) Math.toDegrees(Mth.atan2(to.z, to.x)) - 90;
		float pitch = (float) -Math.toDegrees(Mth.atan2(to.y, to.horizontalDistance()));
		camera.setPos(at.x, at.y - camera.getEyeHeight(), at.z);
		camera.xo = camera.xOld = first ? camera.getX() : old.x;
		camera.yo = camera.yOld = first ? camera.getY() : old.y;
		camera.zo = camera.zOld = first ? camera.getZ() : old.z;
		camera.yRotO = camera.yHeadRotO = first ? yaw : camera.getYRot();
		camera.xRotO = first ? pitch : camera.getXRot();
		yaw = camera.yRotO + Mth.wrapDegrees(yaw - camera.yRotO);
		camera.setYRot(yaw);
		camera.setYHeadRot(yaw);
		camera.setXRot(pitch);
		mc.setCameraEntity(camera);
	}

	/** Поставить в дом у кровати */
	private static void home(ServerLevel level, ServerPlayer player, long time) {
		level.setDayTime(time);
		player.setGameMode(GameType.SURVIVAL);
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		player.teleportTo(level, bed.getX() + .5, bed.getY() + .6, bed.getZ() + .5, 0, 0);
		player.setRespawnPosition(Level.OVERWORLD, bed, 0, true, false);
		// встать в паре шагов от окна и смотреть в него
		House house = Director.of(level.getServer()).look(player);
		for (House.Opening opening : house == null ? java.util.List.<House.Opening>of() : house.openings) {
			for (int back = 3; back > 1 && opening.kind() == House.Kind.WINDOW; back--) {
				BlockPos in = opening.pos().relative(opening.out(), -back).below();
				if (house.contains(in) && house.contains(in.above())) {
					player.teleportTo(level, in.getX() + .5, in.getY(), in.getZ() + .5, opening.out().toYRot(), 0);
					window = opening.center();
					return;
				}
			}
		}
	}

	private static void find(ServerLevel level, ServerPlayer player) {
		BlockPos spawn = level.getSharedSpawnPos();
		BlockPos village = level.findNearestMapStructure(StructureTags.VILLAGE, spawn, 100, false);
		var trees = level.findClosestBiome3d(biome -> biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_TAIGA), village == null ? spawn : village, 3000, 32, 64);
		forest = trees == null ? spawn : trees.getFirst();
		LOG.info("[IntruderCheck] village {} forest {}", village, forest);
		player.setGameMode(GameType.CREATIVE);
		BlockPos at = village == null ? spawn : village;
		player.teleportTo(level, at.getX(), 140, at.getZ(), 0, 90);
		player.getAbilities().flying = true;
		player.onUpdateAbilities();
	}

	/** Кровать в доме, который он признаёт домом: с окнами и дверью */
	private static void findBed(ServerLevel level, ServerPlayer player) {
		if (bed != null || !level.isPositionEntityTicking(player.blockPosition().offset(40, 0, 40))) {
			return;
		}
		BlockPos best = null;
		int most = 0;
		for (BlockPos pos : level.getPoiManager().findAll(type -> type.is(PoiTypes.HOME), pos -> level.getBlockState(pos).is(BlockTags.BEDS),
				player.blockPosition().atY(level.getSeaLevel()), 80, PoiManager.Occupancy.ANY).toList()) {
			House.Scan scan = new House.Scan(level, pos);
			while (!scan.tick(1000)) {
				// до конца
			}
			int size = scan.result() == null ? 0 : scan.result().openings.size();
			LOG.info("[IntruderCheck] bed {} openings {}", pos.toShortString(), size);
			if (size > most) {
				most = size;
				best = pos.immutable();
			}
		}
		bed = best;
	}

	private interface OnServer {
		void run(ServerLevel level, ServerPlayer player);
	}

	private static void server(OnServer run) {
		var server = Minecraft.getInstance().getSingleplayerServer();
		server.execute(() -> run.run(server.overworld(), server.getPlayerList().getPlayers().getFirst()));
	}
}
