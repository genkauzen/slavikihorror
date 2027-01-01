package ru.slaviki.horror.story.client;

import java.util.stream.Collectors;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.lwjgl.glfw.GLFW;
import ru.slaviki.horror.story.StoryNet;
import ru.slaviki.horror.story.Terminal;

/** Терминал: сверху какие посты со светом и кто там, ниже общие сообщения и строка для своего */
public class TerminalScreen extends PaperScreen {
	private static final int GREEN = 0xFF9DF59A;
	private static final int DIM = 0xFF5FA069;
	private static final int AMBER = 0xFFE0A548;
	private static final int DEAD = 0xFF8A6B49;
	private static final int WIDE = 226;
	/** Строк на бумаге */
	private static final int LINES = 10;

	final BlockPos pos;
	private CompoundTag view;
	private EditBox line;
	private int age;

	public TerminalScreen(BlockPos pos, CompoundTag view) {
		super(Component.translatable("block.slaviki_story.terminal"), "terminal", 250, 210, 256);
		this.pos = pos;
		this.view = view;
	}

	void update(CompoundTag view) {
		if (view.getBoolean("Close")) {
			onClose();
			return;
		}
		this.view = view;
	}

	@Override
	protected void init() {
		super.init();
		String typed = line == null ? "" : line.getValue();
		line = new EditBox(font, left + 14, top + 192, 222, 10, text("line"));
		line.setBordered(false);
		line.setMaxLength(Terminal.LINE);
		line.setTextColor(AMBER);
		line.setHint(text("line").withColor(DEAD));
		line.setValue(typed);
		addRenderableWidget(line);
	}

	private void send(int action, String text) {
		ClientPlayNetworking.send(new StoryNet.TerminalAct(pos, action, text));
	}

	@Override
	public void tick() {
		if (++age % 20 == 0) {
			send(StoryNet.REFRESH, "");
		}
		if (minecraft.player == null || !minecraft.player.canInteractWithBlock(pos, 2)) {
			onClose();
		}
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if (line.isFocused() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
			if (!line.getValue().isBlank()) {
				boolean count = view.contains("Claim") && line.getValue().strip().matches("[0-9]{1,6}");
				send(count ? StoryNet.COUNT : StoryNet.WRITE, count ? line.getValue().strip() : line.getValue());
				line.setValue("");
			}
			return true;
		}
		return super.keyPressed(key, scan, modifiers);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (view.getBoolean("Shift") && over(mouseX, mouseY, 12, 85, WIDE, 10)) {
			ShiftScreen.ask(0);
			return true;
		}
		int y = view.getBoolean("Shift") ? 96 : 87;
		if (button == 0 && view.getBoolean("WatchJoin") && over(mouseX, mouseY, 12, y, WIDE, 9)) {
			send(StoryNet.WATCH, "");
			return true;
		}
		if (button == 0 && view.contains("Caller") && over(mouseX, mouseY, 12, y + 18, WIDE, 9)) {
			send(mouseX < left + 12 + WIDE / 2 ? StoryNet.ADMIT : StoryNet.REFUSE, "");
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	private static MutableComponent text(String key, Object... args) {
		return Component.translatable("terminal.slaviki_story." + key, args);
	}

	static Component name(CompoundTag tower) {
		MutableComponent name = Component.translatable("tower.slaviki_story." + tower.getInt("Name"));
		return tower.getInt("Series") > 0 ? name.append("-" + (tower.getInt("Series") + 1)) : name;
	}

	private void small(GuiGraphics graphics, Component text, int x, int y, int color, int wide) {
		String line = text.getString();
		if (font.width(line) > wide) {
			line = font.plainSubstrByWidth(line, wide - 6) + "...";
		}
		graphics.drawString(font, line, left + x, top + y, color, false);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		small(graphics, text("posts"), 14, 13, DIM, 120);
		int sky = view.getInt("Sky");
		Component day = text("day", view.getLong("Day"), view.getInt("Hour")).append(", ").append(text("sky." + (sky == 0 ? "clear" : (view.getBoolean("Snow") ? "snow" : "rain") + sky)));
		small(graphics, day, 236 - font.width(day), 13, sky > 1 ? AMBER : DIM, 170);
		ListTag towers = view.getList("Towers", Tag.TAG_COMPOUND);
		for (int i = 0; i < Math.min(4, towers.size()); i++) {
			CompoundTag tower = towers.getCompound(i);
			boolean live = tower.getBoolean("Live"), own = tower.getBoolean("Own");
			int y = 26 + i * 11, charge = tower.getInt("Charge"), reserve = tower.getInt("Reserve");
			small(graphics, own ? text("own", name(tower)) : name(tower), 14, y, live ? own ? AMBER : GREEN : DEAD, 90);
			small(graphics, !live ? text("silent") : reserve > 0 ? text("reserve", reserve) : text("coal", charge), 108, y, !live ? DEAD : reserve > 0 ? AMBER : charge < 20 ? 0xFFD0543A : GREEN, 60);
			if (live) {
				String who = tower.getList("Inside", Tag.TAG_STRING).stream().map(Tag::getAsString).collect(Collectors.joining(", "));
				small(graphics, who.isEmpty() ? text("nobody") : Component.literal(who), 172, y, who.isEmpty() ? DIM : AMBER, 64);
			}
		}

		int row = 0;
		if (view.getBoolean("Shift")) {
			boolean fresh = view.getBoolean("ShiftNew");
			small(graphics, text(fresh ? "shift_new" : "shift"), 12, 87, fresh ? RED : over(mouseX, mouseY, 12, 85, WIDE, 10) ? INK : FADED, WIDE);
			row++;
		}
		int y = 87 + row * 9;
		if (view.getBoolean("WatchJoin")) {
			small(graphics, text("watch"), 12, y, over(mouseX, mouseY, 12, y, WIDE, 9) ? RED : INK, WIDE);
			row++;
		} else if (view.contains("Caller")) {
			small(graphics, Component.translatable("shift.slaviki_story.who." + view.getInt("Who")), 12, y, FADED, WIDE);
			small(graphics, Component.translatable(view.getString("Caller")), 12, y + 9, INK, WIDE);
			for (int i = 0; i < 2; i++) {
				int x = 12 + i * WIDE / 2;
				small(graphics, text(i == 0 ? "admit" : "refuse"), x, y + 18, over(mouseX, mouseY, x, y + 18, WIDE / 2, 9) ? RED : INK, WIDE / 2);
			}
			row += 3;
		} else if (view.contains("Claim")) {
			small(graphics, Component.translatable("watch.slaviki_story.claim", view.getInt("Claim")), 12, y, RED, WIDE);
			small(graphics, text("count"), 12, y + 9, INK, WIDE);
			row += 2;
		} else if (view.getBoolean("Watch")) {
			small(graphics, text("aboard"), 12, y, FADED, WIDE);
			row++;
		}
		ListTag marks = view.getList("Marks", Tag.TAG_COMPOUND);
		for (int i = 0; i < marks.size(); i++) {
			CompoundTag mark = marks.getCompound(i);
			small(graphics, text("place", Component.translatable("mark.slaviki_story." + mark.getString("Kind")), Component.translatable("way.slaviki_story." + mark.getInt("Way")),
					mark.getInt("Far"), mark.getInt("X"), mark.getInt("Z")), 12, 87 + row++ * 9, 0xFF7A2417, WIDE);
		}
		ListTag tape = view.getList("Tape", Tag.TAG_COMPOUND);
		for (int i = Math.max(0, tape.size() - LINES + row); i < tape.size(); i++) {
			CompoundTag each = tape.getCompound(i);
			String words = each.getString("Text");
			boolean service = words.startsWith("#");
			Component said = service ? service(words.substring(1), each.getString("Author")) : Component.literal(each.getString("Author") + ": " + words);
			small(graphics, text("said", each.getLong("Day"), said), 12, 87 + row++ * 9, service ? FADED : words.startsWith("!") ? RED : INK, WIDE);
		}
		if (row == 0) {
			small(graphics, text("empty"), 12, 87, FADED, WIDE);
		}
	}

	/** Служебная строка: слово и, если есть, число после пробела */
	private Component service(String line, String author) {
		int gap = line.indexOf(' ');
		String key = gap < 0 ? line : line.substring(0, gap);
		String arg = gap < 0 ? author : line.substring(gap + 1);
		if (key.equals("shift_end") || key.equals("shift_open")) {
			return text("tape." + key, arg.isEmpty() ? "?" : arg);
		}
		return gap < 0 ? text("tape." + line, author) : text("tape." + key, arg);
	}
}
