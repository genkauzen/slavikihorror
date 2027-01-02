package ru.slaviki.horror.ride;

import java.util.ArrayDeque;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.track.Tracks;

public interface FuelTrail {
	record Spot(Vec3 at, UUID driver, long time) {}
	ArrayDeque<Spot> ride$spots();

	static void mark(ServerLevel level, BlockPos pos, Player driver) {
		var spots = ((FuelTrail)(Object)Tracks.of(level)).ride$spots();
		if (spots.size() >= 512) spots.removeFirst();
		spots.addLast(new Spot(pos.getCenter(), driver.getUUID(), level.getGameTime()));
	}
}
