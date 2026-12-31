package ru.slaviki.horror.story.client;

import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import ru.slaviki.horror.gear.client.Fit;
import ru.slaviki.horror.gear.client.GuiCanvas;
import ru.slaviki.horror.gear.client.Paper;

/** Папка следователя: вкладки щелчком, цифрами 1-5 или колесом. Всё прислал сервер, рисует {@link JournalArt}. */
public class JournalScreen extends PaperScreen {
	/** Помнит вкладку до выхода из игры */
	private static int tab;

	private final CompoundTag view;
	private int page;
	private List<Paper.Spot> spots = List.of();

	public JournalScreen(CompoundTag view) {
		super(Component.translatable("item.slaviki_story.journal"), "note", 0, 0, 0);
		this.view = view;
	}

	private Fit fit() {
		return Fit.of(minecraft.getWindow(), Paper.W, Paper.H);
	}

	@Override
	void sheet(GuiGraphics graphics) {
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		Fit fit = fit();
		fit.draw(graphics, () -> spots = JournalArt.draw(new GuiCanvas(graphics, font), new JournalArt.State(view, tab, page, fit.x(mouseX), fit.y(mouseY))).spots());
	}

	private boolean open(int next, int nextPage) {
		if (next < 0 || next >= JournalArt.TABS || next == tab && nextPage == page) {
			return false;
		}
		tab = next;
		page = nextPage;
		StoryClient.paper();
		return true;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		Fit fit = fit();
		Paper.Spot spot = Paper.at(spots, fit.x(mouseX), fit.y(mouseY));
		if (spot == null) {
			return super.mouseClicked(mouseX, mouseY, button);
		}
		switch (spot.act()) {
			case "tab" -> open(spot.arg(), 0);
			case "page" -> open(tab, spot.arg());
			case "shift" -> ShiftScreen.ask(0);
			case "note" -> {
				StoryClient.paper();
				minecraft.setScreen(new NoteScreen(spot.arg(), this));
			}
			default -> {
			}
		}
		return true;
	}

	/** Дальше - следующий разворот вкладки, а за последним - следующая вкладка */
	private boolean turn(int by) {
		boolean more = spots.stream().anyMatch(spot -> spot.act().equals("page") && spot.arg() == page + by);
		return more ? open(tab, page + by) : open(tab + by, 0);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		return vertical != 0 && turn((int) -Math.signum(vertical));
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if (key >= GLFW.GLFW_KEY_1 && key < GLFW.GLFW_KEY_1 + JournalArt.TABS) {
			return open(key - GLFW.GLFW_KEY_1, 0);
		}
		if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_LEFT) {
			return turn(key == GLFW.GLFW_KEY_RIGHT ? 1 : -1);
		}
		return super.keyPressed(key, scan, modifiers);
	}
}
