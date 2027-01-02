package ru.slaviki.horror.ride.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import ru.slaviki.horror.ride.RideInit;

/** «Найден чертёж» с картинкой того, что теперь можно собрать */
final class BlueprintToast implements Toast {
	private static final ResourceLocation BACK = ResourceLocation.withDefaultNamespace("toast/recipe");
	private final ItemStack item;

	BlueprintToast(String name) {
		item = new ItemStack(RideInit.ITEMS.getOrDefault(name, RideInit.ITEMS.get("buran")));
	}

	@Override
	public Visibility render(GuiGraphics g, ToastComponent toasts, long time) {
		var font = toasts.getMinecraft().font;
		g.blitSprite(BACK, 0, 0, width(), height());
		g.renderFakeItem(item, 8, 8);
		g.drawString(font, Component.translatable("ride.blueprint"), 30, 7, 0xff500050, false);
		g.drawString(font, font.plainSubstrByWidth(item.getHoverName().getString(), width() - 34), 30, 18, 0xff000000, false);
		return time < 5000 * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.SHOW : Visibility.HIDE;
	}
}
