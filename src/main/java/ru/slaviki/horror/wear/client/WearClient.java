package ru.slaviki.horror.wear.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.KeyMapping;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import org.lwjgl.glfw.GLFW;

public final class WearClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		var bag = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.slaviki_wear.bag", GLFW.GLFW_KEY_B, KeyMapping.CATEGORY_INVENTORY));
		var lamp = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.slaviki_wear.lamp", GLFW.GLFW_KEY_U, KeyMapping.CATEGORY_GAMEPLAY));
		// В старых options.txt за рацией могла сохраниться B.
		ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
			if (!bag.isDefault()) return;
			for (var key : mc.options.keyMappings) {
				if (key.getName().equals("key.slaviki_radio.talk") && key.same(bag)) {
					key.setKey(key.getDefaultKey());
					KeyMapping.resetMapping();
					mc.options.save();
				}
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			boolean open = false, toggle = false;
			while (bag.consumeClick()) open = true;
			while (lamp.consumeClick()) toggle = true;
			if (mc.screen != null || mc.player == null || mc.gameMode == null || mc.player.containerMenu != mc.player.inventoryMenu) return;
			if (toggle) mc.gameMode.handleInventoryButtonClick(mc.player.inventoryMenu.containerId, 2);
			if (open) mc.gameMode.handleInventoryButtonClick(mc.player.inventoryMenu.containerId, 1);
		});
		LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof PlayerRenderer player) helper.register(new WearLayer(player));
		});
	}
}
