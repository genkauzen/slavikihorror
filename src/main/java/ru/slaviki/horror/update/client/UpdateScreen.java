package ru.slaviki.horror.update.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import ru.slaviki.horror.update.Updates;

/** Обновление сборки: что нового, сколько качать, чего не тронет. Меняет файлы только после явного «Закрыть игру и обновить» */
final class UpdateScreen extends Screen {
	private static final String KEY = "screen.slavikihorror.update.";
	private static final int LINE = 11;

	private record Text(FormattedCharSequence line, int color, int indent) {
	}

	private final Screen parent;
	private final Updates updates = UpdateGuard.updates();
	/** pinned стоит над кнопками и не прокручивается: сколько качать и чего не тронет */
	private final List<Text> lines = new ArrayList<>(), pinned = new ArrayList<>();
	private Updates.State shown;
	/** Спросили про возврат прошлой версии, ждём ответа */
	private boolean undoing;
	private String trouble = UpdateMenu.failed();
	private int left, wide, top, bottom, scroll;
	private float bar;

	UpdateScreen(Screen parent) {
		super(Component.translatable(KEY + "title"));
		this.parent = parent;
		UpdateMenu.forget();
		if (trouble == null && (updates.state() == Updates.State.IDLE || updates.state() == Updates.State.FAILED || updates.state() == Updates.State.LATEST)) {
			UpdateMenu.run(updates::check);
		}
	}

	@Override
	protected void init() {
		wide = Math.min(360, width - 40);
		left = (width - wide) / 2;
		top = Mth.clamp(height / 2 - 78, 42, 80);
		bottom = height - 62;
		shown = updates.state();
		lines.clear();
		pinned.clear();
		scroll = 0;
		List<Row> row = new ArrayList<>();
		if (undoing) {
			say(KEY + "undo.ask", Row.TEXT);
			row.add(button("undo.yes", Row.Kind.MAIN, this::undo));
			row.add(button("back", Row.Kind.PLAIN, () -> undoing(false)));
		} else if (trouble != null) {
			say(KEY + "broke", Row.AMBER);
			say(Component.literal(trouble), Row.DIM, 0);
			row.add(button("again", Row.Kind.MAIN, this::again));
			row.add(button("back", Row.Kind.PLAIN, this::onClose));
		} else {
			switch (shown) {
				case IDLE, CHECKING -> say(KEY + "checking", Row.TEXT);
				case LATEST -> {
					say(Component.translatable(KEY + "latest", UpdateGuard.version("slavikihorror")), Row.TEXT, 0);
					if (updates.canUndo()) {
						row.add(button("undo", Row.Kind.PLAIN, () -> undoing(true)));
					}
				}
				case FOUND -> {
					found();
					row.add(button("load", Row.Kind.MAIN, () -> UpdateMenu.run(updates::load)));
				}
				case LOADING -> {
					say(KEY + "loading", Row.TEXT);
					row.add(button("stop", Row.Kind.PLAIN, updates::cancel));
				}
				case READY -> {
					say(KEY + "ready", Row.TEXT);
					row.add(button("swap", Row.Kind.MAIN, this::swap));
				}
				case FAILED -> {
					say(Component.literal(updates.trouble()), Row.AMBER, 0);
					say(KEY + "nothing", Row.DIM);
					row.add(button("again", Row.Kind.MAIN, this::again));
				}
			}
			if (shown != Updates.State.LOADING) {
				row.add(button(shown == Updates.State.FOUND || shown == Updates.State.READY ? "later" : "back", Row.Kind.PLAIN, this::onClose));
			}
		}
		if (!pinned.isEmpty()) {
			bottom -= pinned.size() * LINE - 4;
		}
		int x = left;
		for (Row one : row) {
			one.setX(x);
			addRenderableWidget(one);
			x += one.getWidth() + 8;
		}
	}

	private void found() {
		for (String note : updates.next().notes()) {
			say(Component.literal(note), Row.TEXT, 10);
		}
		List<Text> notes = List.copyOf(lines);
		lines.clear();
		var plan = updates.plan();
		say(Component.translatable(KEY + "size", size(plan.bytes()), plan.get().size()), Row.BRIGHT, 0);
		say(KEY + "safe", Row.DIM);
		if (!plan.kept().isEmpty()) {
			say(Component.translatable(KEY + "kept", String.join(", ", plan.kept())), Row.DIM, 0);
		}
		if (!plan.hand().isEmpty()) {
			say(Component.translatable(KEY + "hand", String.join(", ", plan.hand())), Row.AMBER, 0);
		}
		// длинный список оставленного не должен вытеснить новости
		pinned.addAll(lines.subList(0, Math.min(lines.size(), 6)));
		lines.clear();
		lines.addAll(notes);
	}

	private Row button(String key, Row.Kind kind, Runnable press) {
		Component text = Component.translatable(KEY + key);
		return Row.of(0, height - 46, Math.max(90, font.width(text) + 28), kind, text, press);
	}

	private void say(String key, int color) {
		say(Component.translatable(key), color, 0);
	}

	private void say(Component text, int color, int indent) {
		for (FormattedCharSequence line : font.split(text, wide - indent - 8)) {
			lines.add(new Text(line, color, indent));
			if (indent > 0) {
				indent = -Math.abs(indent);      // точка только у первой строки пункта
			}
		}
	}

	private static String size(long bytes) {
		return bytes < 1 << 20 ? String.format(Locale.ROOT, "%.1f", Math.max(0.1, bytes / 1048576.0)) : Long.toString(Math.round(bytes / 1048576.0));
	}

	private void undoing(boolean on) {
		undoing = on;
		rebuildWidgets();
	}

	private void again() {
		trouble = null;
		updates.reset();
		UpdateMenu.run(updates::check);
		rebuildWidgets();
	}

	private void swap() {
		try {
			updates.swap();
			minecraft.stop();
		} catch (IOException broken) {
			broke(broken);
		}
	}

	private void undo() {
		try {
			updates.undo();
			minecraft.stop();
		} catch (IOException broken) {
			undoing = false;
			broke(broken);
		}
	}

	private void broke(IOException broken) {
		trouble = broken.getClass().getSimpleName() + ": " + broken.getMessage();
		rebuildWidgets();
	}

	@Override
	public void tick() {
		if (shown != updates.state()) {
			rebuildWidgets();
		}
	}

	@Override
	public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
		super.render(gui, mouseX, mouseY, partialTick);
		gui.pose().pushPose();
		gui.pose().translate(left, top - 30, 0);
		gui.pose().scale(1.5F, 1.5F, 1);
		gui.drawString(font, title, 0, 0, Row.BRIGHT, true);
		gui.pose().popPose();
		if (shown == Updates.State.FOUND || shown == Updates.State.LOADING || shown == Updates.State.READY) {
			Component versions = Component.translatable(KEY + "versions", UpdateGuard.version("slavikihorror"), updates.next().version());
			gui.drawString(font, versions, left + wide - font.width(versions), top - 26, Row.AMBER, true);
		}
		gui.fill(left, top - 11, left + wide, top - 10, 0xFF40362F);
		int view = bottom - top, all = lines.size() * LINE;
		scroll = Mth.clamp(scroll, 0, Math.max(0, all - view));
		gui.enableScissor(left, top - 2, left + wide, bottom);
		int y = top - scroll;
		for (Text text : lines) {
			if (text.indent > 0) {
				gui.fill(left + 1, y + 3, left + 4, y + 5, Row.AMBER);
			}
			gui.drawString(font, text.line, left + Math.abs(text.indent), y, text.color, true);
			y += LINE;
		}
		gui.disableScissor();
		for (int i = 0; i < pinned.size(); i++) {
			gui.drawString(font, pinned.get(i).line, left, bottom + 6 + i * LINE, pinned.get(i).color, true);
		}
		if (all > view) {
			int knob = Math.max(12, view * view / all);
			int at = top + (view - knob) * scroll / (all - view);
			gui.fill(left + wide - 2, top, left + wide, bottom, 0x60000000);
			gui.fill(left + wide - 2, at, left + wide, at + knob, Row.DIM);
		}
		if (shown == Updates.State.LOADING) {
			bar += (updates.progress() - bar) * Math.min(1, minecraft.getTimer().getRealtimeDeltaTicks() * 0.3F);
			int line = top + all + 12;
			gui.fill(left, line, left + wide, line + 2, 0xFF40362F);
			gui.fill(left, line, left + Math.round(wide * bar), line + 2, 0xFFD9C9AE);
			gui.drawString(font, Component.translatable(KEY + "loaded", size(updates.loaded()), size(updates.plan().bytes())), left, line + 8, Row.DIM, true);
		} else if (shown == Updates.State.CHECKING) {
			int step = (int) (Util.getMillis() / 6 % (wide + 60)) - 60, line = top + all + 12;
			gui.fill(left, line, left + wide, line + 2, 0xFF40362F);
			gui.fill(left + Math.max(0, step), line, left + Math.min(wide, step + 60), line + 2, 0xFFD9C9AE);
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scroll -= (int) Math.round(scrollY * LINE * 2);
		return true;
	}

	/** Загрузка идёт дальше и без экрана */
	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}
}
