package ru.slaviki.horror.dev;

import java.util.ArrayList;
import java.util.List;

import com.mojang.logging.LogUtils;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;
import ru.drist.cam.impl.CameraMixer;
import ru.slaviki.horror.crawl.Crawl;
import ru.slaviki.horror.torch.Torches;

/** Только для ./dev.sh atmo: сам проходит по ночи, свету, ползанию и окнам, снимает run/screenshots/atmo_*.png и закрывает игру */
public class AtmoCheck implements ClientModInitializer {
	static final boolean ON = Boolean.getBoolean("slaviki.atmo");
	private static final Logger LOG = LogUtils.getLogger();
	private static final List<Step> STEPS = new ArrayList<>();
	private static int ticks;
	private static BlockPos base;

	private record Step(int at, Runnable run) {
	}

	private interface OnServer {
		void run(ServerLevel level, ServerPlayer player);
	}

	@Override
	public void onInitializeClient() {
		if (!ON) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.level == null || client.player == null || client.getOverlay() != null) {
				return;
			}
			client.options.pauseOnLostFocus = false;
			ticks++;
			// человек у экрана не должен портить замер: мышь отпущена, клавиши и взгляд задаёт сценарий
			client.mouseHandler.releaseMouse();
			KeyMapping.releaseAll();
			client.options.keyUp.setDown(ticks >= 325 && ticks < 400 || ticks >= 575 && ticks < 660);
			client.options.keyRight.setDown(ticks >= 262 && ticks < 285);
			client.player.setYRot(ticks < 470 ? 0 : 180);
			client.player.setXRot(8);
			STEPS.stream().filter(step -> step.at == ticks).forEach(step -> step.run.run());
		});
		server(40, (level, player) -> {
			level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
			level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
			level.setWeatherParameters(100000, 0, false, false);
			level.setDayTime(6000);
			player.setGameMode(GameType.SURVIVAL);
			BlockPos spawn = level.getSharedSpawnPos();
			base = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn);
			build(level);
			player.teleportTo(level, base.getX() + .5, base.getY(), base.getZ() + .5, 0, 8);
			player.setHealth(13);
			player.getFoodData().setFoodLevel(13);
			player.giveExperiencePoints(60);
			var bag = player.getInventory();
			bag.setItem(1, new ItemStack(Items.IRON_SWORD));
			bag.setItem(2, new ItemStack(Items.COAL, 12));
			bag.setItem(3, new ItemStack(Items.TORCH, 20));
			bag.setItem(4, new ItemStack(Items.FLINT_AND_STEEL));
			bag.setItem(12, new ItemStack(Items.OAK_LOG, 33));
			bag.setItem(38, new ItemStack(Items.IRON_CHESTPLATE));
			bag.selected = 0;
		});
		at(45, () -> mc.setScreen(null));
		shot(160, "1_day");
		time(165, 12400);
		shot(200, "2_dusk");
		time(205, 18000);
		shot(240, "3_night");
		server(245, (level, player) -> player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TORCH, 5)));
		at(278, () -> LOG.info("[AtmoCheck] strafe roll {} pitch {}", CameraMixer.current().roll, CameraMixer.current().pitch));
		shot(290, "4_night_torch");
		server(295, (level, player) -> player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY));
		server(296, (level, player) -> {
			level.setDayTime(30000);
			player.teleportTo(level, base.getX() + .5, base.getY(), base.getZ() + .5, 0, 8);
		});
		shot(330 - 1, "4_new_day");
		at(300, () -> Crawl.set(mc.player, true));
		at(320, () -> LOG.info("[AtmoCheck] pose client {} height {}", mc.player.getPose(), mc.player.getBbHeight()));
		server(322, (level, player) -> LOG.info("[AtmoCheck] pose server {}", player.getPose()));
		shot(365, "5_tunnel");
		at(400, () -> {
			LOG.info("[AtmoCheck] crawled {} blocks", mc.player.getZ() - base.getZ());
		});
		at(405, () -> Crawl.set(mc.player, false));
		at(420, () -> LOG.info("[AtmoCheck] after key off in tunnel {}", mc.player.getPose()));
		at(425, () -> mc.setScreen(new InventoryScreen(mc.player)));
		shot(440, "6_inventory");
		at(445, () -> mc.setScreen(null));
		server(446, (level, player) -> {
			if (level.getBlockEntity(base.offset(2, 0, 0)) instanceof ChestBlockEntity chest) {
				player.openMenu(chest);
			}
		});
		shot(465, "7_chest");
		at(466, () -> mc.player.closeContainer());
		server(470, (level, player) -> {
			player.teleportTo(level, base.getX() + .5, base.getY(), base.getZ() - 1.5, 180, 8);
			level.setBlockAndUpdate(base.offset(-1, 0, -4), Blocks.TORCH.defaultBlockState());
			level.setBlockAndUpdate(base.offset(0, 0, -4), Torches.UNLIT.defaultBlockState());
			level.setBlockAndUpdate(base.offset(1, 0, -5), Blocks.OAK_PLANKS.defaultBlockState());
			level.setBlockAndUpdate(base.offset(1, 0, -4), Torches.UNLIT_WALL.defaultBlockState());
		});
		shot(500, "8_torches");
		time(505, 23500);
		shot(530, "9_dawn");
		server(535, (level, player) -> {
			level.setDayTime(6000);
			for (BlockPos pos : BlockPos.betweenClosed(base.offset(-2, 0, -5), base.offset(2, 2, -3))) {
				level.setBlockAndUpdate(pos, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
			}
			player.teleportTo(level, base.getX() + .5, base.getY(), base.getZ() + 3.5, 180, 8);
			for (int z = 2; z <= 7; z++) {
				level.setBlockAndUpdate(base.offset(0, 1, z), Blocks.AIR.defaultBlockState());
			}
		});
		shot(570, "a_leaves");
		shot(618, "b_inside");
		at(660, () -> LOG.info("[AtmoCheck] through leaves: z {} (leaves -3..-5)", mc.player.getZ() - base.getZ()));
		at(665, () -> {
			LOG.info("[AtmoCheck] fps {}", mc.getFps());
			LOG.info("[AtmoCheck] done");
			mc.stop();
		});
	}

	/** Туннель высотой в блок прямо перед игроком */
	private static void build(ServerLevel level) {
		for (BlockPos pos : BlockPos.betweenClosed(base.offset(-4, 0, -7), base.offset(4, 5, 9))) {
			level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		}
		for (BlockPos pos : BlockPos.betweenClosed(base.offset(-4, -1, -7), base.offset(4, -1, 9))) {
			level.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
		}
		for (int z = 2; z <= 7; z++) {
			level.setBlockAndUpdate(base.offset(0, 1, z), Blocks.STONE_BRICKS.defaultBlockState());
			level.setBlockAndUpdate(base.offset(1, 0, z), Blocks.STONE_BRICKS.defaultBlockState());
			level.setBlockAndUpdate(base.offset(-1, 0, z), Blocks.STONE_BRICKS.defaultBlockState());
		}
		level.setBlockAndUpdate(base.offset(2, 0, 0), Blocks.CHEST.defaultBlockState());
	}

	private static void at(int tick, Runnable run) {
		STEPS.add(new Step(tick, run));
	}

	private static void server(int tick, OnServer run) {
		at(tick, () -> {
			var server = Minecraft.getInstance().getSingleplayerServer();
			server.execute(() -> run.run(server.overworld(), server.getPlayerList().getPlayers().getFirst()));
		});
	}

	private static void time(int tick, long time) {
		server(tick, (level, player) -> level.setDayTime(time));
	}

	private static void shot(int tick, String name) {
		at(tick, () -> {
			Minecraft mc = Minecraft.getInstance();
			Screenshot.grab(mc.gameDirectory, "atmo_" + name + ".png", mc.getMainRenderTarget(), message -> { });
		});
	}
}
