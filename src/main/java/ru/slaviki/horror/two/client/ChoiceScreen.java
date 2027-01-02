package ru.slaviki.horror.two.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;
import ru.slaviki.horror.two.TwoInit;
import ru.slaviki.horror.two.TwoNet;

/**
 * Вопрос дела: рисунок, короткий текст и ответы. До шести ответов стоят строками, больше - щитком с бирками на крючках.
 * Рисунок textures/gui/ask/ИМЯ.png 512x192 по желанию.
 */
final class ChoiceScreen extends Screen {
	private static final int W = 268, PICTURE = 96, INK = 0xFF2A1D13, FADED = 0xFF6A5236, RED = 0xFF8A2418;
	private final String name;
	private final int count;
	private final Object[] args;
	private final ResourceLocation picture;
	/** Сколько места досталось рисунку вместе с отступом; 0 - рисунка нет */
	private int art;
	private int left, top, high, rows;
	private List<FormattedCharSequence> text = List.of();

	ChoiceScreen(CompoundTag view) {
		super(Component.translatable("two.ask." + view.getString("Name")));
		name = view.getString("Name");
		count = view.getInt("Count");
		args = view.getList("Args", Tag.TAG_STRING).stream().map(Tag::getAsString).toArray();
		picture = TwoInit.id("textures/gui/ask/" + name + ".png");
	}

	private boolean board() {
		return count > 6;
	}

	@Override
	protected void init() {
		text = font.split(Component.translatable("two.ask." + name + ".text", args), W - 32);
		rows = board() ? (count + 2) / 3 : count;
		int plain = 30 + text.size() * 10 + 8 + rows * (board() ? 30 : 17) + 10;
		// в мелком окне рисунок срезается, а ответы остаются на экране
		art = minecraft.getResourceManager().getResource(picture).isEmpty() ? 0 : Math.min(PICTURE + 6, height - 4 - plain);
		art = art < 38 ? 0 : art;
		high = plain + art;
		left = (width - W) / 2;
		top = Math.max(2, (height - high) / 2);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** x, y, ширина, высота ответа */
	private int[] box(int i) {
		int y = top + 30 + art + text.size() * 10 + 8;
		return board() ? new int[]{left + 14 + i % 3 * 81, y + i / 3 * 30, 78, 27} : new int[]{left + 14, y + i * 17, W - 28, 15};
	}

	private int at(double mouseX, double mouseY) {
		for (int i = 0; i < count; i++) {
			int[] box = box(i);
			if (mouseX >= box[0] && mouseX < box[0] + box[2] && mouseY >= box[1] && mouseY < box[1] + box[3]) {
				return i;
			}
		}
		return -1;
	}

	@Override
	public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float partial) {
		super.renderBackground(gui, mouseX, mouseY, partial);
		RenderSystem.enableBlend();
		gui.fill(left + 3, top + 4, left + W + 3, top + high + 4, 0x66000000);
		// бумага повторяется по высоте, края темнее
		for (int y = 0; y < high; y += 128) {
			gui.blit(TwoInit.id("textures/gui/sheet.png"), left, top + y, 0, 0, W, Math.min(128, high - y), W, 128);
		}
		gui.fill(left, top, left + W, top + 1, 0x88503A22);
		gui.fill(left, top + high - 1, left + W, top + high, 0xAA503A22);
		if (art > 0) {
			int tall = art - 6;
			gui.blit(picture, left + 6, top + 24, 256, tall, 0, PICTURE - tall, 512, tall * 2, 512, 192);
		}
	}

	@Override
	public void render(GuiGraphics gui, int mouseX, int mouseY, float partial) {
		super.render(gui, mouseX, mouseY, partial);
		gui.drawString(font, title, left + 14, top + 10, RED, false);
		int y = top + 30 + (art > 0 ? art - 4 : 0);
		for (FormattedCharSequence line : text) {
			gui.drawString(font, line, left + 14, y, INK, false);
			y += 10;
		}
		int over = at(mouseX, mouseY);
		for (int i = 0; i < count; i++) {
			int[] box = box(i);
			boolean here = i == over;
			if (board()) {
				// крючок и картонная бирка
				gui.fill(box[0] + 38, box[1], box[0] + 40, box[1] + 5, 0xFF4B4A48);
				gui.fill(box[0], box[1] + 4, box[0] + box[2], box[1] + box[3], here ? 0xFFEBDDB4 : 0xFFD9C696);
				gui.renderOutline(box[0], box[1] + 4, box[2], box[3] - 4, here ? RED : 0xFF8A6E48);
				List<FormattedCharSequence> tag = new ArrayList<>(font.split(Component.translatable("two.ask." + name + "." + i, args), box[2] - 6));
				int line = box[1] + (tag.size() > 1 ? 6 : 11);
				for (FormattedCharSequence part : tag.subList(0, Math.min(2, tag.size()))) {
					gui.drawString(font, part, box[0] + (box[2] - font.width(part)) / 2, line, here ? RED : INK, false);
					line += 9;
				}
			} else {
				gui.fill(box[0], box[1], box[0] + box[2], box[1] + box[3], here ? 0x446A5236 : 0x1E6A5236);
				gui.drawString(font, i + 1 + ".", box[0] + 4, box[1] + 4, FADED, false);
				Component answer = Component.translatable("two.ask." + name + "." + i, args);
				float fit = Math.min(1, (box[2] - 22f) / Math.max(1, font.width(answer)));
				gui.pose().pushPose();
				gui.pose().translate(box[0] + 17, box[1] + 4 + (1 - fit) * 4, 0);
				gui.pose().scale(fit, fit, 1);
				gui.drawString(font, answer, 0, 0, here ? RED : INK, false);
				gui.pose().popPose();
			}
		}
	}

	private void pick(int i) {
		if (i >= 0 && i < count) {
			TwoClient.act(TwoNet.ANSWER, i, "");
			TwoClient.paper();
			minecraft.setScreen(null);
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		int i = at(mouseX, mouseY);
		if (i < 0) {
			return super.mouseClicked(mouseX, mouseY, button);
		}
		pick(i);
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if (!board() && key >= GLFW.GLFW_KEY_1 && key < GLFW.GLFW_KEY_1 + count) {
			pick(key - GLFW.GLFW_KEY_1);
			return true;
		}
		if (super.keyPressed(key, scan, modifiers)) {
			return true;
		}
		if (minecraft.options.keyInventory.matches(key, scan)) {
			onClose();
			return true;
		}
		return false;
	}
}
