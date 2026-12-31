package ru.slaviki.horror.home.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import ru.slaviki.horror.home.HomeInit;

/** Фон после смерти: звучит у самого игрока, стихает, когда он встаёт или пропустил сцену. */
final class AfterSound extends AbstractTickableSoundInstance {
	private static final float GETS_UP = .8f;
	private static final int FADE = 40;
	private static AfterSound playing;

	private AfterSound() {
		super(HomeInit.AFTER, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
		relative = true;
		attenuation = Attenuation.NONE;
	}

	static void start() {
		if (playing != null) {
			playing.stop();
		}
		playing = new AfterSound();
		Minecraft.getInstance().getSoundManager().play(playing);
	}

	@Override
	public void tick() {
		if (HomeClient.progress(0) < GETS_UP) {
			return;
		}
		volume -= 1f / FADE;
		if (volume <= 0) {
			stop();
		}
	}
}
