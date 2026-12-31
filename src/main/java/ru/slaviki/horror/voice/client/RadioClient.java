package ru.slaviki.horror.voice.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.renderer.item.ItemProperties;
import ru.slaviki.horror.voice.RadioNet;
import ru.slaviki.horror.voice.Radios;

public final class RadioClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		RadioKey.init();
		ClientPlayNetworking.registerGlobalReceiver(RadioNet.Sound.TYPE, (sound, context) -> AirSound.play(context.client(), sound));
		ClientPlayNetworking.registerGlobalReceiver(RadioNet.OnAir.TYPE, (state, context) -> RadioKey.air(state.left()));
		// 0 - выключена, 0.5 - включена, 1 - в эфире
		ItemProperties.register(Radios.RADIO, Radios.id("lamp"),
				(stack, level, entity, seed) -> !Radios.works(stack) ? 0 : stack.getOrDefault(Radios.LIVE, false) ? 1 : .5f);
		ModelLoadingPlugin.register(plugin -> plugin.modifyModelAfterBake().register((model, context) ->
				model != null && context.resourceId() != null && context.resourceId().getNamespace().equals(Radios.ID) ? new LampModel(model) : model));
	}
}
