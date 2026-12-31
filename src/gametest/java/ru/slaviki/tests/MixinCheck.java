package ru.slaviki.tests;

import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Клиентские миксины без окна: ./gradlew --offline runMixincheck. Загружает классы, в которые они вмешиваются, и выходит
 * до запуска самой игры. Ошибка в миксине роняет загрузку класса.
 */
public class MixinCheck implements PreLaunchEntrypoint {
	private static final String[] TARGETS = {
			"net.minecraft.client.multiplayer.ClientChunkCache", "net.minecraft.client.renderer.LevelRenderer", "net.minecraft.client.renderer.GameRenderer",
			"net.minecraft.client.sounds.SoundEngine", "net.minecraft.client.renderer.LightTexture", "net.minecraft.client.renderer.FogRenderer",
			"net.minecraft.client.multiplayer.ClientLevel", "net.minecraft.client.renderer.entity.EntityRenderer", "net.minecraft.client.gui.Gui", "net.minecraft.client.Camera",
			"net.minecraft.client.Minecraft", "net.minecraft.world.entity.Entity", "net.minecraft.client.renderer.entity.LivingEntityRenderer",
			"net.minecraft.client.renderer.entity.player.PlayerRenderer"};

	@Override
	public void onPreLaunch() {
		if (!Boolean.getBoolean("slaviki.mixincheck")) {
			return;
		}
		int bad = 0;
		java.util.List<String> names = new java.util.ArrayList<>(java.util.List.of(TARGETS));
		// голосовой чат кладут в build/mixincheck/mods только на время проверки; микрофон открывается лишь в мире, сюда дело не доходит
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("voicechat")) {
			names.add("de.maxhenkel.voicechat.voice.client.MicrophoneProcessor");
			names.add("de.maxhenkel.voicechat.voice.client.speaker.ALSpeakerBase");
			names.add("de.maxhenkel.voicechat.integration.freecam.FreecamUtil");
		}
		for (String name : names) {
			try {
				Class.forName(name, false, MixinCheck.class.getClassLoader());
				System.out.println("[MixinCheck] ок " + name);
			} catch (Throwable e) {
				bad++;
				System.out.println("[MixinCheck] БРАК " + name);
				e.printStackTrace(System.out);
			}
		}
		System.out.flush();
		Runtime.getRuntime().halt(bad == 0 ? 0 : 1);
	}
}
