package ru.slaviki.horror.home;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;

/** Посидеть с друзьями: пустой рукой по ступеньке. Ничего не даёт, просто можно. */
final class Sit {
	private static final String TAG = "slaviki_seat";
	private static final List<Entity> SEATS = new ArrayList<>();

	private Sit() {
	}

	static void init() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			BlockPos pos = hit.getBlockPos();
			if (hand != InteractionHand.MAIN_HAND || !free(player, level, pos)) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel server) {
				Entity seat = EntityType.ITEM_DISPLAY.create(server);
				if (seat == null) {
					return InteractionResult.PASS;
				}
				seat.moveTo(pos.getX() + .5, pos.getY() + .62, pos.getZ() + .5, player.getYRot(), 0);
				seat.addTag(TAG);
				server.addFreshEntity(seat);
				player.startRiding(seat);
			}
			return InteractionResult.SUCCESS;
		});
		// сиденье из сохранённого мира тоже под присмотром
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Display && entity.getTags().contains(TAG) && !SEATS.contains(entity)) {
				SEATS.add(entity);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!SEATS.isEmpty() && server.getTickCount() % 10 == 4) {
				SEATS.removeIf(seat -> {
					if (seat.isRemoved()) {
						return true;
					}
					boolean gone = seat.tickCount > 10 && (!seat.isVehicle() || !(seat.level().getBlockState(seat.blockPosition()).getBlock() instanceof StairBlock));
					if (gone) {
						seat.ejectPassengers();
						seat.discard();
					}
					return gone;
				});
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SEATS.clear());
	}

	private static boolean free(Player player, Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof StairBlock && state.getValue(StairBlock.HALF) == Half.BOTTOM && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty() && !player.isShiftKeyDown()
				&& !player.isPassenger() && !player.isSpectator() && player.onGround() && pos.closerToCenterThan(player.position(), 3) && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
				&& level.getEntitiesOfClass(Player.class, new AABB(pos).inflate(-.1, .4, -.1), Entity::isPassenger).isEmpty();
	}
}
