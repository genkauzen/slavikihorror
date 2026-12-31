package ru.slaviki.horror.story.client;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

/** Памятка поста: канал группы, соседние вышки и что включать по порядку */
class MemoScreen extends PaperScreen {
	private static final int WIDE = 152;
	private static final int ROOM = 126;

	private final List<Integer> post;
	/** На обороте - прежняя смена */
	private boolean back;

	MemoScreen(List<Integer> post) {
		super(Component.translatable("item.slaviki_story.memo"), "note", 186, 230, 0);
		this.post = post;
	}

	private static MutableComponent text(String key, Object... args) {
		return Component.translatable("memo.slaviki_story." + key, args);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		boolean hover = over(mouseX, mouseY, 17, 208, WIDE, 12);
		hand(graphics, wrap(text(back ? "front" : "back").withStyle(ChatFormatting.ITALIC), WIDE), 17, 210, 10, hover ? RED : FADED, 2);
		if (back) {
			hand(graphics, wrap(text("shift"), WIDE), 17, 14, 10, INK, 5);
			return;
		}
		int y = hand(graphics, wrap(title.copy().withStyle(ChatFormatting.UNDERLINE), WIDE), 17, 14, 10, FADED, 7) + 3;
		if (!post.isEmpty()) {
			if (post.size() < 3) {
				y = hand(graphics, wrap(text("alone"), WIDE), 17, y, 10, INK, 9);
			}
			for (int i = 1; i + 1 < post.size(); i += 2) {
				y = hand(graphics, wrap(text("post", Component.translatable("way.slaviki_story." + post.get(i)), post.get(i + 1)), WIDE), 17, y, 10, INK, i + 10);
			}
			y += 4;
		}
		List<FormattedCharSequence> steps = wrap(text("steps"), WIDE);
		hand(graphics, steps, 17, y, Math.clamp((ROOM + 72 - y) / Math.max(1, steps.size()), 8, 10), INK, 3);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (over(mouseX, mouseY, 17, 208, WIDE, 12)) {
			back = !back;
			StoryClient.paper();
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public void onClose() {
		StoryClient.paper();
		super.onClose();
	}
}
