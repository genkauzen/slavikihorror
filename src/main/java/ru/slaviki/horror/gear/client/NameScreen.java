package ru.slaviki.horror.gear.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import ru.slaviki.horror.gear.GearNet;
import ru.slaviki.horror.gear.MarkerEntity;

/** Подпись только что поставленной метки. Esc - оставить без имени. */
final class NameScreen extends Screen {
	private final BlockPos pos;
	private EditBox name;

	NameScreen(BlockPos pos) {
		super(Component.translatable("screen.slaviki_gear.name_marker"));
		this.pos = pos;
	}

	@Override
	protected void init() {
		String typed = name == null ? "" : name.getValue();
		name = new EditBox(font, width / 2 - 100, height / 2 - 12, 200, 20, title);
		name.setMaxLength(MarkerEntity.NAME);
		name.setValue(typed);
		addRenderableWidget(name);
		setInitialFocus(name);
		addRenderableWidget(Button.builder(Component.translatable("screen.slaviki_gear.done"), button -> done()).bounds(width / 2 - 50, height / 2 + 16, 100, 20).build());
	}

	private void done() {
		GearClient.send(new GearNet.GiveName(pos, name.getValue()));
		onClose();
	}

	@Override
	public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
		super.render(gui, mouseX, mouseY, partialTick);
		gui.drawCenteredString(font, title, width / 2, height / 2 - 30, 0xEAE0CC);
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
			done();
			return true;
		}
		return super.keyPressed(key, scan, modifiers);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
