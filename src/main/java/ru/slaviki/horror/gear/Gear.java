package ru.slaviki.horror.gear;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;

/** Снаряжение: батарейки, камеры, планшет с картой, метки, VHS-камера, инструкция */
public class Gear implements ModInitializer {
	public static final String ID = "slaviki_gear";

	@Override
	public void onInitialize() {
		Things.init();
		Flashlight.init();
		Snowshoes.init();
		Whistle.init();
		Harness.init();
		GearNet.init();
		TripodBlock.init();
		SensorEntity.init();
		SearchlightBlock.init();

		ServerLifecycleEvents.SERVER_STARTED.register(server -> Tapes.start());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			Tapes.shutdown(server);
			TapeMic.clear();
			Watch.clear();
			SensorEntity.clear();
			Things.WARM.forget(false);
			Things.BEAMS.forget(false);
			Navigator.clear();
			Harness.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			Watch.tick(server);
			Navigator.tick(server);
			Tapes.tick(server);
			TapeMic.tick(server);
			server.getPlayerList().getPlayers().forEach(Snowshoes::tick);
			Harness.tick(server);
		});

		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.player;
			GearNet.send(player, new GearNet.World(GearState.of(server).world()));
			// рецепты всех модулей видны в книге сразу: иначе о радиолампе и генераторе не узнать
			player.awardRecipes(server.getRecipeManager().getRecipes().stream().filter(recipe -> recipe.id().getNamespace().startsWith("slaviki")).toList());
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			// при обрыве связи событие приходит из сетевого потока
			Runnable leave = () -> {
				Watch.close(handler.player);
				Tapes.left(handler.player);
			};
			if (server.isSameThread()) {
				leave.run();
			} else if (server.isRunning()) {
				server.execute(leave);
			}
		});

		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && taken > 0) {
				Watch.interrupt(player);
			}
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer player) {
				Tapes.dying(player);
			}
			return true;
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				Watch.interrupt(player);
				Tablets.died(player);
				Tapes.died(player);
			}
		});
		ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) -> Watch.interrupt(player));
	}
}
