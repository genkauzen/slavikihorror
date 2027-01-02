package ru.slaviki.horror.wear.mixin.client;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.wear.*;

@Mixin(InventoryScreen.class)
abstract class InventoryMixin extends EffectRenderingInventoryScreen<InventoryMenu> {
	@Unique private static final ResourceLocation ICONS = WearInit.id("textures/gui/wardrobe.png");
	@Unique private boolean wear$open;
	@Unique private long wear$start;

	protected InventoryMixin() {
		super(null, null, null);
	}

	@Unique
	private boolean wear$inside(double x, double y) {
		return x >= leftPos + 176 && x < leftPos + 199
				&& y >= topPos && y < topPos + (wear$open ? 184 : 22);
	}

	@Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
	private void wear$outside(double x, double y, int left, int top, int button, CallbackInfoReturnable<Boolean> ci) {
		if (wear$inside(x, y)) ci.setReturnValue(false);
	}

	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void wear$click(double x, double y, int button, CallbackInfoReturnable<Boolean> ci) {
		if (!wear$inside(x, y)) return;
		int row = (int) y - topPos;
		if (row < 22) {
			wear$open = !wear$open;
			wear$start = Util.getMillis();
		} else if (row >= 167) {
			minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 0);
		} else if (button == 1 && row >= 131 && row < 149 && menu.getCarried().isEmpty()
				&& Wear.BACK.get(minecraft.player).getItem() instanceof Clothing bag && bag.slot == Wear.BACK) {
			minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 1);
		} else return;
		ci.setReturnValue(true);
	}

	@Inject(method = "renderBg", at = @At("TAIL"))
	private void wear$panel(GuiGraphics g, float partial, int mx, int my, CallbackInfo ci) {
		// справа: слева окно занимает книга рецептов
		int x = leftPos + 176, y = topPos;
		int slide = -Math.max(0, 23 - (int) Math.min(23, (Util.getMillis() - wear$start) / 5));
		for (var slot : menu.slots) {
			if (slot instanceof WearSlot cell) cell.visible = wear$open && slide == 0;
		}
		if (wear$open) {
			g.enableScissor(x, y, x + 23, y + 184);
			g.blit(ICONS, x + slide, y, 0, 0, 23, 184, 64, 184);
			for (var slot : menu.slots) {
				if (slot instanceof WearSlot cell && !cell.hasItem()) {
					g.blit(ICONS, x + slide + 4, y + cell.y, 24, cell.y, 16, 16, 64, 184);
				}
			}
			g.blit(ICONS, x + slide + 4, y + 167, WearInit.showArmor(minecraft.player) ? 40 : 24, 167, 16, 16, 64, 184);
			g.disableScissor();
		}
		g.blit(ICONS, x, y, 0, 0, 23, 22, 64, 184);
	}

	@Inject(method = "render", at = @At("TAIL"))
	private void wear$tip(GuiGraphics g, int x, int y, float partial, CallbackInfo ci) {
		if (!wear$inside(x, y) || !menu.getCarried().isEmpty()) return;
		String key = null;
		if (y < topPos + 22) key = "title";
		else if (y >= topPos + 167) key = "armor";
		else if (hoveredSlot instanceof WearSlot cell && !cell.hasItem()) key = cell.place.key();
		if (key != null) g.renderTooltip(font, Component.translatable("gui.slaviki_wear." + key), x, y);
	}
}
