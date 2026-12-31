package ru.slaviki.horror.story.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.StoryNet;

/** Лента прежней смены: по листу на сообщение, старые можно перечитать и сравнить почерк */
class ShiftScreen extends PaperScreen {
	private static final int LEFT = 17;
	private static final int WIDE = 152;
	private static final int ANSWERS = 170;
	private static final int FOOT = 210;

	private final Screen from;
	private CompoundTag view;
	private int page;
	private int age;
	private boolean roster;

	ShiftScreen(CompoundTag view, Screen from) {
		super(Component.translatable("shift.slaviki_story.title"), "note", 186, 230, 0);
		this.view = view;
		this.from = from;
		page = log().size() - 1;
	}

	static void ask(int answer) {
		ClientPlayNetworking.send(new StoryNet.ShiftAct(answer));
	}

	void update(CompoundTag next) {
		boolean newest = page == log().size() - 1;
		view = next;
		page = newest ? log().size() - 1 : Math.min(page, log().size() - 1);
	}

	private ListTag log() {
		return view.getList("Log", Tag.TAG_COMPOUND);
	}

	@Override
	public void tick() {
		if (++age % 40 == 0) {
			ask(0);
		}
	}

	private static MutableComponent text(String key, Object... args) {
		return Component.translatable("shift.slaviki_story." + key, args);
	}

	private boolean answers() {
		return page == log().size() - 1 && view.getBoolean("Open");
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		if (roster) {
			int ry = hand(graphics, wrap(Component.translatable("memo.slaviki_story.shift"), WIDE), LEFT, 14, 9, INK, 5) + 4;
			hintBox(graphics, ry, FOOT - 3);
			link(graphics, text("back"), LEFT, FOOT, mouseX, mouseY, FADED);
			return;
		}
		if (page < 0) {
			return;
		}
		CompoundTag m = log().getCompound(page);
		int y = hand(graphics, wrap(text("day", m.getLong("Day")).withStyle(ChatFormatting.UNDERLINE), WIDE), LEFT, 14, 10, RED, page + 3) + 4;
		if (m.getBoolean("Secret")) {
			hand(graphics, wrap(text("secret", m.getString("Only")).withStyle(ChatFormatting.ITALIC), WIDE), LEFT, y, 10, FADED, page);
		} else {
			if (!m.getString("Only").isEmpty()) {
				y = hand(graphics, wrap(text("only", m.getString("Only")).withStyle(ChatFormatting.ITALIC), WIDE), LEFT, y, 10, RED, page + 5) + 3;
			}
			boolean echo = m.getString("Text").equals("echo");
			Component words = !echo ? text(m.getString("Text"), m.getString("Name")) : m.getString("Name").isEmpty() ? text("echo") : Component.literal(m.getString("Name"));
			y = hand(graphics, wrap(echo ? text("echo.who") : text("who." + m.getInt("Who")), WIDE), LEFT, y, 10, FADED, page + 7) + 2;
			y = hand(graphics, wrap(words, WIDE), LEFT, y, 10, INK, page + 11) + 6;
			int answer = m.getInt("Answer");
			if (answer != 0) {
				y = hand(graphics, wrap(text(answer == Shift.TOOK ? "took" : "refused").withStyle(ChatFormatting.ITALIC), WIDE), LEFT, y, 10, FADED, page + 13);
				if (m.contains("X")) {
					y = hand(graphics, wrap(text("place", m.getInt("X"), m.getInt("Z")).withStyle(ChatFormatting.BOLD), WIDE), LEFT, y, 10, INK, page + 17);
				}
				if (m.getBoolean("Known")) {
					y = hand(graphics, wrap(text(m.getBoolean("Fake") ? "was_him" : "was_true"), WIDE), LEFT, y + 3, 10, RED, page + 19);
				}
			}
			if (answers()) {
				hintBox(graphics, y + 2, ANSWERS - 3);
				if (view.getBoolean("Hears")) {
					link(graphics, text("take"), LEFT, ANSWERS, mouseX, mouseY, INK);
					link(graphics, text("refuse"), LEFT, ANSWERS + 14, mouseX, mouseY, INK);
				} else {
					hand(graphics, wrap(text("deaf").withStyle(ChatFormatting.ITALIC), WIDE), LEFT, ANSWERS, 10, FADED, 2);
				}
			} else {
				hintBox(graphics, y + 2, FOOT - 3);
			}
		}
		if (view.getBoolean("Roster")) {
			link(graphics, text("roster"), LEFT, FOOT, mouseX, mouseY, FADED);
		}
		String at = (page + 1) + "/" + log().size();
		graphics.drawString(font, "<", left + 124, top + FOOT, page > 0 ? INK : 0xFFA08A62, false);
		graphics.drawString(font, at, left + 146 - font.width(at) / 2, top + FOOT, FADED, false);
		graphics.drawString(font, ">", left + 163, top + FOOT, page < log().size() - 1 ? INK : 0xFFA08A62, false);
	}

	/** Короткая памятка проверки прямо на листе, если хватает места до нижних ссылок */
	private void hintBox(GuiGraphics graphics, int fromY, int maxY) {
		var body = wrap(text("hint"), WIDE - 6);
		int boxH = 10 + body.size() * 9 + 6;
		int boxY = Math.max(fromY, maxY - boxH);
		if (boxY < fromY || boxY + boxH > maxY) {
			return;
		}
		int x0 = left + LEFT - 2, y0 = top + boxY, x1 = x0 + WIDE + 4, y1 = y0 + boxH;
		graphics.fill(x0, y0, x1, y1, 0x226B5334);
		graphics.fill(x0, y0, x1, y0 + 1, 0x666B5334);
		graphics.fill(x0, y1 - 1, x1, y1, 0x666B5334);
		graphics.fill(x0, y0, x0 + 1, y1, 0x666B5334);
		graphics.fill(x1 - 1, y0, x1, y1, 0x666B5334);
		graphics.drawString(font, text("hint.title"), x0 + 4, y0 + 3, RED, false);
		int row = y0 + 13;
		for (var line : body) {
			graphics.drawString(font, line, x0 + 4, row, FADED, false);
			row += 9;
		}
	}

	private void link(GuiGraphics graphics, Component words, int x, int y, int mouseX, int mouseY, int color) {
		boolean hover = over(mouseX, mouseY, x, y - 2, font.width(words) + 4, 12);
		graphics.drawString(font, words.copy().withStyle(ChatFormatting.UNDERLINE), left + x, top + y, hover ? RED : color, false);
	}

	private boolean hit(double mouseX, double mouseY, String key, int y) {
		return over(mouseX, mouseY, LEFT, y - 2, font.width(text(key)) + 4, 12);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (roster || view.getBoolean("Roster") && hit(mouseX, mouseY, "roster", FOOT)) {
			roster = !roster;
			StoryClient.paper();
			return true;
		}
		if (answers() && view.getBoolean("Hears")) {
			int answer = hit(mouseX, mouseY, "take", ANSWERS) ? Shift.TOOK : hit(mouseX, mouseY, "refuse", ANSWERS + 14) ? Shift.REFUSED : 0;
			if (answer != 0) {
				ask(answer);
				return true;
			}
		}
		int next = over(mouseX, mouseY, 118, FOOT - 5, 18, 18) ? page - 1 : over(mouseX, mouseY, 156, FOOT - 5, 18, 18) ? page + 1 : page;
		if (next != page && next >= 0 && next < log().size()) {
			page = next;
			StoryClient.paper();
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public void onClose() {
		StoryClient.paper();
		minecraft.setScreen(from);
	}
}
