package ru.slaviki.horror.home.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import ru.slaviki.horror.home.CorpseMenu;
import ru.slaviki.horror.home.HomeNet;

/** Окно тела: кнопка «Забрать всё» и подсказки на слотах брони/второй руки. */
final class CorpseScreen extends AbstractContainerScreen<CorpseMenu> {
	private static final ResourceLocation CONTAINER_BG = ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");
	private static final int ROWS = 5;
	private static final String[] SLOT_BADGES = {"B", "L", "C", "H", "OH"};

	CorpseScreen(CorpseMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title);
		this.imageHeight = 114 + ROWS * 18;
		this.inventoryLabelY = this.imageHeight - 94;
	}

	@Override
	protected void init() {
		super.init();
		int bw = 88, bh = 20;
		int bx = leftPos + imageWidth + 4;
		int by = topPos + 16;
		if (bx + bw > width - 2) {
			bx = leftPos + imageWidth - bw - 6;
			by = topPos + 4;
			bh = 14;
		}
		addRenderableWidget(Button.builder(Component.translatable("gui.slaviki_home.corpse.take_all"),
				btn -> ClientPlayNetworking.send(new HomeNet.LootCorpse(menu.containerId)))
				.bounds(bx, by, bw, bh).build());
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
		this.renderTooltip(g, mouseX, mouseY);
	}

	@Override
	protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
		int x = (this.width - this.imageWidth) / 2;
		int y = (this.height - this.imageHeight) / 2;
		g.blit(CONTAINER_BG, x, y, 0, 0, this.imageWidth, ROWS * 18 + 17);
		g.blit(CONTAINER_BG, x, y + ROWS * 18 + 17, 0, 126, this.imageWidth, 96);

		// помечаем 5-й ряд: 36..39 броня (ботинки, поножи, нагрудник, шлем), 40 левая рука, 41..44 не используются
		for (int i = 0; i < 9; i++) {
			int slotIdx = 36 + i;
			int sx = leftPos + menu.getSlot(slotIdx).x;
			int sy = topPos + menu.getSlot(slotIdx).y;
			if (i < 5) {
				if (!menu.getSlot(slotIdx).hasItem()) {
					String badge = SLOT_BADGES[i];
					int tw = font.width(badge);
					g.drawString(font, badge, sx + (16 - tw) / 2, sy + 4, 0x995B4A38, false);
				}
			} else {
				g.fill(sx, sy, sx + 16, sy + 16, 0x44000000);
			}
		}
	}
}
