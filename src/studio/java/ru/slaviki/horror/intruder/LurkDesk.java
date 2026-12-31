package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.TrapDoorBlock;
import ru.slaviki.horror.home.HatchBlock;

/** Для съёмки: где ему ждать на тёмной вышке, сколько и открыт ли люк */
public final class LurkDesk {
	public static void direct(MinecraftServer server, String what, int wait) {
		if (!(Director.of(server).body().act() instanceof LurkAct act)) {
			throw new IllegalStateException("засады нет");
		}
		if (what.equals("open") || what.equals("shut")) {
			var level = server.overworld();
			for (BlockPos pos : BlockPos.betweenClosed(act.hatch().offset(-1, 0, -3), act.hatch().offset(1, 0, 3))) {
				if (level.getBlockState(pos).getBlock() instanceof HatchBlock) {
					level.setBlock(pos, level.getBlockState(pos).setValue(TrapDoorBlock.OPEN, what.equals("open")).setValue(HatchBlock.AJAR, false), 3);
				}
			}
		} else {
			act.choose(LurkAct.Spot.valueOf(what.toUpperCase(java.util.Locale.ROOT)));
			act.patience(wait);
		}
	}

	/** Почему вышка не подходит */
	public static String why(MinecraftServer server, net.minecraft.server.level.ServerPlayer who) {
		var level = server.overworld();
		House.Scan scan = new House.Scan(level, who.blockPosition());
		while (!scan.tick(1000)) {
			// до конца
		}
		House house = scan.result();
		if (house == null) {
			return "дома нет вокруг " + who.blockPosition();
		}
		Stage s = new Stage(level, who, house, 1, 0, true, Memory.of(level).person(who));
		StringBuilder out = new StringBuilder("дом " + house.bounds + ", земля " + StairsAct.ground(s) + ", вышка " + StairsAct.tower(s) + ", лестница " + (StairsAct.plan(s) != null) + ", засада " + (LurkAct.plan(s) != null) + ", люки");
		var b = house.bounds;
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(b.minX - 8, b.minY - 4, b.minZ - 8), BlockPos.containing(b.maxX + 8, b.maxY, b.maxZ + 8))) {
			if (level.getBlockState(pos).getBlock() instanceof HatchBlock) {
				out.append(' ').append(pos.toShortString()).append(level.getBlockState(pos));
			}
		}
		return out.toString();
	}

	/** Шаг сцены, пока он в засаде */
	public static String step(MinecraftServer server) {
		Intruder me = Director.of(server).body();
		return me != null && me.act() instanceof LurkAct act ? act.now().name().toLowerCase(java.util.Locale.ROOT) : "none";
	}
}
