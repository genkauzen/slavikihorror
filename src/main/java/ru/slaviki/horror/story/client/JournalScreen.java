package ru.slaviki.horror.story.client;

import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import ru.slaviki.horror.gear.client.Fit;
import ru.slaviki.horror.gear.client.GuiCanvas;
import ru.slaviki.horror.gear.client.Paper;
import ru.slaviki.horror.two.client.CityPages;

/** Папка следователя: вкладки щелчком, цифрами 1-5 или колесом. Всё прислал сервер, рисует {@link JournalArt}. */
public class JournalScreen extends PaperScreen {
	/** Помнит вкладку до выхода из игры */
	private static int tab;
	/** Открыта ли вторая глава (two/client/CityPages) и какой её лист */
	private static boolean city;
	private static int sheet;

	private final CompoundTag view;
	private int page;
	private List<Paper.Spot> spots = List.of();

	public JournalScreen(CompoundTag view) {
		super(Component.translatable("item.slaviki_story.journal"), "note", 0, 0, 0);
		this.view = view;
		CityPages.ask();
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
		fit.draw(graphics, () -> {
			GuiCanvas canvas = new GuiCanvas(graphics, font);
			boolean open = city && CityPages.on();
			Paper paper = open ? CityPages.draw(canvas, sheet, fit.x(mouseX), fit.y(mouseY)) : JournalArt.draw(canvas, new JournalArt.State(view, tab, page, fit.x(mouseX), fit.y(mouseY)));
			if (CityPages.on()) {
				CityPages.ribbon(paper, open);
			}
			spots = paper.spots();
		});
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
		if (spot.act().equals("city")) {
			city = !city;
			StoryClient.paper();
			return true;
		}
		if (city && CityPages.on()) {
			sheet = CityPages.click(spot, sheet, this);
			return true;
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
		if (city && CityPages.on()) {
			int next = sheet + by;
			if (next < 0 || next >= CityPages.PAGES) {
				return false;
			}
			sheet = CityPages.click(new Paper.Spot(0, 0, 0, 0, "sheet", next), sheet, this);
			return true;
		}
		boolean more = spots.stream().anyMatch(spot -> spot.act().equals("page") && spot.arg() == page + by);
		return more ? open(tab, page + by) : open(tab + by, 0);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		return vertical != 0 && turn((int) -Math.signum(vertical));
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if (key == GLFW.GLFW_KEY_6 && CityPages.on()) {
			city = true;
			StoryClient.paper();
			return true;
		}
		if (key >= GLFW.GLFW_KEY_1 && key < GLFW.GLFW_KEY_1 + JournalArt.TABS) {
			if (city) {
				city = false;
				tab = -1;
			}
			return open(key - GLFW.GLFW_KEY_1, 0);
		}
		if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_LEFT) {
			return turn(key == GLFW.GLFW_KEY_RIGHT ? 1 : -1);
		}
		return super.keyPressed(key, scan, modifiers);
	}
}
