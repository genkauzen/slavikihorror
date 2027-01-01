package ru.slaviki.horror;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import ru.slaviki.horror.crawl.Crawl;
import ru.slaviki.horror.intruder.IntruderInit;
import ru.slaviki.horror.torch.Torches;

public class SlavikiHorror implements ModInitializer {
	public static final String MOD_ID = "slavikihorror";

	@Override
	public void onInitialize() {
		ru.slaviki.horror.diary.Watch.init();      // первым: слышит ошибки остальных
		ru.slaviki.horror.update.Handshake.init();
		ru.slaviki.horror.consent.Consent.init();
		ru.slaviki.horror.world.Upgrade.init();
		ru.slaviki.horror.world.Sealed.init();
		Torches.init();
		Crawl.init();
		ru.slaviki.horror.badge.Badges.init();
		ru.slaviki.horror.auka.Aukas.init();
		IntruderInit.init();
		ru.slaviki.horror.track.Tracks.init();
		ru.slaviki.horror.night.Cold.init();
		ru.slaviki.horror.night.Frost.init();
		ru.slaviki.horror.night.Sleigh.init();
		ru.slaviki.horror.signal.Signals.init();
		ru.slaviki.horror.voice.Speech.init();
		// Тестовая команда /horror, у игроков её нет
		if (!Debug.ON) {
			return;
		}
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) ->
				dispatcher.register(Commands.literal("horror").executes(context -> {
					scare(context.getSource().getPlayerOrException());
					return 1;
				})));
	}

	// Поменяй числа, запусти ./reload.sh и снова введи /horror - без перезапуска игры
	private static void scare(ServerPlayer player) {
		player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 20 * 8));
		player.playNotifySound(SoundEvents.AMBIENT_CAVE.value(), SoundSource.AMBIENT, 1.0f, 0.6f);
	}
}
