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

/** Лист бумаги с текстом записки. Длинный перевод сжимает строки, а не вылезает за край. На обороте некоторых листов рисунок (tools/notes). */
public class NoteScreen extends PaperScreen {
	private static final int WIDE = 150;
	private static final int ROOM = 184;
	private static final int FOOT = 212;

	private final int id;
	private final Screen parent;
	private final ResourceLocation drawing;
	private final boolean drawn;
	private boolean over;

	public NoteScreen(int id, Screen parent) {
		super(Component.translatable("note.slaviki_story." + id + ".title"), "note", 186, 230, 0);
		this.id = id;
		this.parent = parent;
		drawing = StoryInit.id("textures/gui/draw/" + id + ".png");
		drawn = Minecraft.getInstance().getResourceManager().getResource(drawing).isPresent();
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		if (drawn) {
			Component turn = turn();
			graphics.drawString(font, turn, left + 169 - font.width(turn), top + FOOT, onTurn(mouseX, mouseY) ? RED : FADED, false);
		}
		if (over) {
			RenderSystem.enableBlend();
			graphics.blit(drawing, left + 18, top + 16, 150, 190, 0, 0, 450, 570, 450, 570);
			return;
		}
		int y = hand(graphics, wrap(title.copy().withStyle(ChatFormatting.UNDERLINE), WIDE), 17, 15, 10, FADED, id + 100);
		Component text = Component.translatable("note.slaviki_story." + id + ".text").withStyle(ChatFormatting.ITALIC);
		List<FormattedCharSequence> lines = wrap(text, WIDE);
		int step = Math.clamp((drawn ? ROOM - 14 : ROOM) / Math.max(1, lines.size()), 8, 11);
		hand(graphics, lines, 17, y + 6, step, INK, id);
	}

	private Component turn() {
		return Component.translatable("note.slaviki_story." + (over ? "front" : "back")).withStyle(ChatFormatting.UNDERLINE);
	}

	private boolean onTurn(double mouseX, double mouseY) {
		int wide = font.width(turn());
		return drawn && over(mouseX, mouseY, 167 - wide, FOOT - 3, wide + 4, 14);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (onTurn(mouseX, mouseY)) {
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
