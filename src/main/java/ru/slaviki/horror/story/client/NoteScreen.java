package ru.slaviki.horror.story.client;

import java.util.List;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import ru.slaviki.horror.story.StoryInit;

/** Лист бумаги с текстом записки. Длинный перевод сжимает строки, а не вылезает за край.
 * У некоторых листов есть рисунок (tools/notes): под коротким текстом он виден сразу и открывается крупно по щелчку, под длинным - на обороте. */
public class NoteScreen extends PaperScreen {
	private static final int WIDE = 150;
	private static final int ROOM = 184;
	private static final int FOOT = 212;
	private static final int BOTTOM = 222;
	/** Меньше этого под текстом - рисунок остаётся на обороте */
	private static final int SPACE = 70;
	private static final int TALLEST = 130;

	private final int id;
	private final Screen parent;
	private final ResourceLocation drawing;
	private final boolean drawn;
	private boolean over;
	/** x, y, ширина, высота рисунка под текстом от угла листа; null - его там нет */
	private int[] small;

	public NoteScreen(int id, Screen parent) {
		super(Component.translatable("note.slaviki_story." + id + ".title"), "note", 186, 230, 0);
		this.id = id;
		this.parent = parent;
		drawing = StoryInit.id("textures/gui/draw/" + id + ".png");
		drawn = Minecraft.getInstance().getResourceManager().getResource(drawing).isPresent();
	}

	/** Шаг строк. link - внизу нужна строчка «На обороте». */
	static int step(int lines, boolean link) {
		return Math.clamp((link ? ROOM - 14 : ROOM) / Math.max(1, lines), 8, 11);
	}

	/** Где встанет рисунок под текстом, который кончился на textEnd. Этим же меряет tools/papers. */
	static int[] under(int textEnd) {
		int space = BOTTOM - textEnd;
		if (space < SPACE) {
			return null;
		}
		int tall = Math.min(space - 2, TALLEST);
		int wide = tall * 450 / 570;
		return new int[]{(186 - wide) / 2, textEnd + 2, wide, tall};
	}

	@Override
	protected void init() {
		super.init();
		if (drawn) {
			// уменьшенный штрих без сглаживания рассыпается в крошку
			minecraft.getTextureManager().getTexture(drawing).setFilter(true, false);
		}
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		if (over) {
			picture(graphics, 18, 16, 150, 190);
		} else {
			int y = hand(graphics, wrap(title.copy().withStyle(ChatFormatting.UNDERLINE), WIDE), 17, 15, 10, FADED, id + 100) + 6;
			Component text = Component.translatable("note.slaviki_story." + id + ".text").withStyle(ChatFormatting.ITALIC);
			List<FormattedCharSequence> lines = wrap(text, WIDE);
			small = drawn ? under(y + lines.size() * step(lines.size(), false)) : null;
			int step = step(lines.size(), drawn && small == null);
			y = hand(graphics, lines, 17, y, step, INK, id);
			if (small != null) {
				picture(graphics, small[0], small[1], small[2], small[3]);
			}
		}
		if (linked()) {
			Component turn = turn();
			graphics.drawString(font, turn, left + 169 - font.width(turn), top + FOOT, onTurn(mouseX, mouseY) ? RED : FADED, false);
		}
	}

	private void picture(GuiGraphics graphics, int x, int y, int wide, int tall) {
		RenderSystem.enableBlend();
		graphics.blit(drawing, left + x, top + y, wide, tall, 0, 0, 450, 570, 450, 570);
	}

	private boolean linked() {
		return drawn && (over || small == null);
	}

	private Component turn() {
		return Component.translatable("note.slaviki_story." + (over ? "front" : "back")).withStyle(ChatFormatting.UNDERLINE);
	}

	private boolean onTurn(double mouseX, double mouseY) {
		int wide = font.width(turn());
		return linked() && over(mouseX, mouseY, 167 - wide, FOOT - 3, wide + 4, 14);
	}

	/** Крупный рисунок закрывается щелчком по нему же */
	private boolean onPicture(double mouseX, double mouseY) {
		if (over) {
			return over(mouseX, mouseY, 18, 16, 150, 190);
		}
		return small != null && over(mouseX, mouseY, small[0], small[1], small[2], small[3]);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (onTurn(mouseX, mouseY) || onPicture(mouseX, mouseY)) {
			over = !over;
			StoryClient.paper();
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public void onClose() {
		StoryClient.paper();
		minecraft.setScreen(parent);
	}
}
