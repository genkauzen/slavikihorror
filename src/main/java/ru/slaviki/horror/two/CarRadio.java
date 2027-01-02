package ru.slaviki.horror.two;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import ru.slaviki.horror.ride.Vehicle;

/** Рация в машине, подарок второго дела: пока человек сидит в технике, он слышит эфир и говорит без своей рации */
public final class CarRadio {
	private static final AttachmentType<Boolean> SEAT = AttachmentRegistry.create(TwoInit.id("car_radio"), b -> b.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	private CarRadio() {
	}

	static void init() {
	}

	/** Раз в полсекунды: сел или вышел */
	static void check(Chapter chapter, ServerPlayer player) {
		boolean now = chapter.has("car_radio") && player.getVehicle() instanceof Vehicle car && !car.broken();
		if (now != player.hasAttached(SEAT)) {
			if (now) {
				player.setAttached(SEAT, true);
			} else {
				player.removeAttached(SEAT);
			}
		}
	}

	public static boolean on(Player player) {
		return player.hasAttached(SEAT) && player.getVehicle() instanceof Vehicle;
	}
}
