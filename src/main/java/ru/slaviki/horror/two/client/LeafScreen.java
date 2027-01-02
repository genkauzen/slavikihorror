package ru.slaviki.horror.two.client;

import java.util.List;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import ru.slaviki.horror.two.Leaf;
import ru.slaviki.horror.two.TwoInit;

/** Лист второй главы. У каждого своя бумага: дневник в линейку, путевой лист, вкладыш кассеты, журнал станции, список, объявление. */
public final class LeafScreen extends Screen {
	static final int W = 190, H = 232;

	/** Где на этой бумаге текст: x, y, ширина, высота, цвет; прямо ли стоят строки */
	private record Sheet(int x, int y, int w, int h, int ink, boolean typed) {
		static Sheet of(String paper) {
			return switch (paper) {
				case "waybill" -> new Sheet(18, 44, 154, 164, 0xFF26324E, false);
				case "tape" -> new Sheet(26, 40, 142, 160, 0xFF2C2A3A, false);
				case "ledger" -> new Sheet(30, 30, 142, 180, 0xFF1F2A24, false);
				case "list" -> new Sheet(20, 36, 150, 176, 0xFF26221D, true);
				case "poster" -> new Sheet(24, 40, 142, 164, 0xFF3A1F18, true);
				default -> new Sheet(32, 26, 140, 188, 0xFF2E2014, false);
			};
		}
	}

	private final Screen parent;
	private final Leaf leaf;

	public LeafScreen(String id, Screen parent) {
		super(Component.translatable("leaf.slaviki_two." + id));
		this.parent = parent;
		Leaf known = Leaf.get(id);
		leaf = known == null ? Leaf.ALL.getFirst() : known;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float partial) {
		super.renderBackground(gui, mouseX, mouseY, partial);
		RenderSystem.enableBlend();
		gui.blit(TwoInit.id("textures/gui/paper/" + leaf.paper() + ".png"), (width - W) / 2, Math.max(2, (height - H) / 2), W, H, 0, 0, W * 2, H * 2, W * 2, H * 2);
	}

	@Override
	public void render(GuiGraphics gui, int mouseX, int mouseY, float partial) {
		super.render(gui, mouseX, mouseY, partial);
		Sheet sheet = Sheet.of(leaf.paper());
		int left = (width - W) / 2 + sheet.x, top = Math.max(2, (height - H) / 2) + sheet.y;
		MutableComponent text = Component.translatable("leaf.slaviki_two." + leaf.id() + ".text");
		List<FormattedCharSequence> head = font.split(title.copy().withStyle(ChatFormatting.UNDERLINE), sheet.w);
		if (!sheet.typed) {
			text.withStyle(ChatFormatting.ITALIC);
		}
		int y = top;
		for (FormattedCharSequence line : head) {
			gui.drawString(font, line, left, y, sheet.ink, false);
			y += 10;
		}
		y += 5;
		int room = top + sheet.h - y;
		// длинный лист пишут мельче, а не мимо бумаги
		float small = 1;
		List<FormattedCharSequence> lines = font.split(text, sheet.w);
		while (lines.size() * 8 * small > room && small > .6f) {
			small -= .05f;
			lines = font.split(text, (int) (sheet.w / small));
		}
		int step = Math.clamp((int) (room / small) / Math.max(1, lines.size()), 8, 11);
		gui.pose().pushPose();
		gui.pose().translate(left, y, 0);
		gui.pose().scale(small, small, 1);
		y = 0;
		int n = 0;
		for (FormattedCharSequence line : lines) {
			int shift = sheet.typed ? 0 : (n * 31 + leaf.id().hashCode() >>> 2 & 1);
			gui.drawString(font, line, shift, y, sheet.ink, false);
			y += step;
			n++;
		}
		gui.pose().popPose();
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if (super.keyPressed(key, scan, modifiers)) {
			return true;
		}
		if (minecraft.options.keyInventory.matches(key, scan)) {
			onClose();
			return true;
		}
		return false;
	}

	@Override
	public void onClose() {
		TwoClient.paper();
		minecraft.setScreen(parent);
	}
}
