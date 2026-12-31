package ru.slaviki.horror.story.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import ru.slaviki.horror.story.RadioStation;
import ru.slaviki.horror.story.StoryNet;
import ru.slaviki.horror.voice.Air;
import ru.slaviki.horror.voice.client.RadioKey;

/** Рация на вышке: питание, кнопка эфира со временем и список соседних постов. Всё показанное пришло с сервера. */
class RadioScreen extends PaperScreen {
	private static final int LABEL = 0xFFCDB57C, BRIGHT = 0xFFF3DDA4, DEAD = 0xFF7C6847;
	private static final int GREEN = 0xFF3F7F38, LAMP = 0xFFFFB347;
	private static final int LEFT = 12, WIDE = 104, LIST = 128;

	final BlockPos pos;
	private CompoundTag view;
	private boolean pressed;

	RadioScreen(BlockPos pos, CompoundTag view) {
		super(text("title"), "radio", 246, 160, 256);
		this.pos = pos;
		this.view = view;
	}

	void update(CompoundTag view) {
		this.view = view;
	}

	private static Component text(String key, Object... args) {
		return Component.translatable("radio.slaviki_story." + key, args);
	}

	private void button(GuiGraphics g, int x, int y, int w, int h, boolean pressed, boolean hover) {
		int l = left + x, t = top + y;
		g.fill(l, t, l + w, t + h, 0xFF120C08);
		g.fill(l + 1, t + 1, l + w - 1, t + h - 1, pressed ? 0xFF2A1F17 : 0xFF6B5640);
		g.fill(l + 1, t + (pressed ? 2 : 1) + 1, l + w - 1, t + h - (pressed ? 1 : 3), pressed ? 0xFF3A2C20 : hover ? 0xFF574534 : 0xFF46382A);
	}

	private void center(GuiGraphics g, Component text, int x, int y, int color) {
		g.drawString(font, text, left + x - font.width(text) / 2, top + y, color, false);
	}

	private void small(GuiGraphics g, Component text, int x, int y, int wide, int color) {
		g.pose().pushPose();
		g.pose().translate(left + x, top + y, 0);
		float size = Math.min(1, wide / (float) Math.max(1, font.width(text)));
		g.pose().scale(size, size, 1);
		g.drawString(font, text, 0, 0, color, false);
		g.pose().popPose();
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
		boolean on = view.getBoolean("On");
		center(g, title, LEFT + WIDE / 2, 9, BRIGHT);

		button(g, LEFT, 22, WIDE, 20, on, over(mouseX, mouseY, LEFT, 22, WIDE, 20));
		g.fill(left + LEFT + 8, top + 29, left + LEFT + 14, top + 35, on ? LAMP : 0xFF2A1D14);
		small(g, text(on ? "on" : "off"), LEFT + 20, 28, WIDE - 26, on ? BRIGHT : LABEL);

		// в эфире вместо подписи табло: красная лампа, сколько осталось и полоска
		int left = view.getInt("Air");
		boolean live = on && left > 0;
		g.fill(this.left + LEFT, top + 50, this.left + LEFT + WIDE, top + 74, 0xFF120C08);
		g.fill(this.left + LEFT + 1, top + 51, this.left + LEFT + WIDE - 1, top + 73, live ? 0xFF4A1710 : 0xFF1E1611);
		if (live) {
			g.fill(this.left + LEFT + 6, top + 57, this.left + LEFT + 12, top + 63, left / 10 % 2 == 0 ? 0xFFFF5A3C : 0xFF8A2A1C);
			small(g, text("live"), LEFT + 17, 56, 50, BRIGHT);
			Component clock = Component.literal(RadioKey.clock(left));
			small(g, clock, LEFT + WIDE - 6 - font.width(clock), 56, 40, BRIGHT);
			g.fill(this.left + LEFT + 6, top + 68, this.left + LEFT + 6 + (WIDE - 12) * left / Air.ON_AIR, top + 70, LAMP);
		} else {
			center(g, text("silent"), LEFT + WIDE / 2, 58, DEAD);
		}

		button(g, LEFT, 80, WIDE, 40, live, on && over(mouseX, mouseY, LEFT, 80, WIDE, 40));
		center(g, text(live ? "end" : "talk"), LEFT + WIDE / 2, 90 + (live ? 1 : 0), !on ? DEAD : live ? LAMP : BRIGHT);
		center(g, text("press", RadioKey.name()), LEFT + WIDE / 2, 103 + (live ? 1 : 0), on ? LABEL : DEAD);

		String who = view.getString("Who");
		boolean mine = minecraft.player != null && who.equals(minecraft.player.getScoreboardName());
		String state = !on ? "state_off" : view.getFloat("Jam") > .35f ? "state_jam" : live ? mine ? "state_talk" : "state_other" : view.getFloat("Signal") > 0 ? "state_voice" : "state_quiet";
		small(g, text(state, who), LEFT, 134, WIDE, state.equals("state_jam") ? 0xFFE0603C : state.equals("state_quiet") || !on ? LABEL : LAMP);
		posts(g);
	}

	private void posts(GuiGraphics g) {
		small(g, text("posts"), LIST, 15, 104, FADED);
		ListTag towers = view.getList("Towers", Tag.TAG_COMPOUND);
		if (towers.isEmpty()) {
			hand(g, wrap(text("alone"), 100), LIST, 30, 10, FADED, 2);
		}
		for (int i = 0; i < Math.min(3, towers.size()); i++) {
			CompoundTag tower = towers.getCompound(i);
			int y = 29 + i * 39;
			String state = tower.getString("State");
			small(g, TerminalScreen.name(tower), LIST, y, 104, INK);
			small(g, text("where", Component.translatable("way.slaviki_story." + tower.getInt("Way")), tower.getInt("Far")), LIST, y + 10, 104, FADED);
			small(g, text("post." + state, tower.getString("Who")), LIST, y + 20, 104,
					state.equals("hears") ? GREEN : state.equals("empty") ? FADED : RED);
		}
	}

	// ---------- управление ----------

	private void send(int action, int value) {
		ClientPlayNetworking.send(new StoryNet.RadioAct(pos, action, value));
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		boolean on = view.getBoolean("On");
		if (over(x, y, LEFT, 22, WIDE, 20)) {
			view.putBoolean("On", !on);     // показываем сразу, сервер подтвердит
			send(RadioStation.POWER, on ? 0 : 1);
			return true;
		}
		if (on && over(x, y, LEFT, 80, WIDE, 40)) {
			send(RadioStation.TALK, 1);
			return true;
		}
		return super.mouseClicked(x, y, button);
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if (RadioKey.matches(key, scan)) {
			if (!pressed && view.getBoolean("On")) {      // удержание шлёт повторы, а эфир переключает только нажатие
				send(RadioStation.TALK, 1);
			}
			pressed = true;
			return true;
		}
		return super.keyPressed(key, scan, modifiers);
	}

	@Override
	public boolean keyReleased(int key, int scan, int modifiers) {
		if (RadioKey.matches(key, scan)) {
			pressed = false;
			return true;
		}
		return super.keyReleased(key, scan, modifiers);
	}

	@Override
	public void removed() {
		if (minecraft.getConnection() != null) {
			send(RadioStation.CLOSE, 0);
		}
	}
}
