package ru.slaviki.horror.ride.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** «Найден чертёж» с картинкой того, что теперь можно собрать */
final class BlueprintToast implements Toast {
	private static final ResourceLocation BACK = ResourceLocation.withDefaultNamespace("toast/recipe");
	private final ItemStack item;
	private final boolean vehicle;

	BlueprintToast(String name) {
		vehicle = ru.slaviki.horror.ride.Unlocks.machine(name);
		item = new ItemStack(ru.slaviki.horror.ride.Unlocks.item(name));
	}

	@Override
	public Visibility render(GuiGraphics g, ToastComponent toasts, long time) {
		var font = toasts.getMinecraft().font;
		g.blitSprite(BACK, 0, 0, width(), height());
		g.renderFakeItem(item, 8, 8);
		g.drawString(font, Component.translatable(vehicle ? "ride.yours" : "ride.blueprint"), 30, 7, 0xff500050, false);
		// длинное название пишется мельче, а не обрывается
		Component line = vehicle ? Component.translatable("ride.in_lock") : item.getHoverName();
		float fit = Math.min(1, (width() - 36f) / Math.max(1, font.width(line)));
		g.pose().pushPose();
		g.pose().translate(30, 18 + (1 - fit) * 4, 0);
		g.pose().scale(fit, fit, 1);
		g.drawString(font, line, 0, 0, 0xff000000, false);
		g.pose().popPose();
		return time < 5000 * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.SHOW : Visibility.HIDE;
	}
}
