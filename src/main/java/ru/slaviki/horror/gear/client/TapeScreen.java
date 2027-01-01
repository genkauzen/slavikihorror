package ru.slaviki.horror.gear.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import ru.slaviki.horror.gear.GearNet;

/** Кассета на старом телевизоре. Кадры, звуки и голос приходят, пока идёт показ. */
final class TapeScreen extends Screen {
	private final GearNet.PlayTape tape;
	private TapePlayback playback;

	TapeScreen(GearNet.PlayTape tape) {
		super(Component.translatable("screen.slaviki_gear.tape"));
		this.tape = tape;
	}

	static void receive(GearNet.TapeFrames part) {
		WallTapes.each(show -> show.receiveFrames(part));
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen instanceof TapeScreen screen && screen.playback != null) {
			screen.playback.receiveFrames(part);
		} else if (mc.screen instanceof TabletScreen screen) {
			screen.receiveTapeFrames(part);
		}
	}

	static void receiveSounds(GearNet.TapeSounds part) {
		WallTapes.each(show -> show.receiveSounds(part));
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen instanceof TapeScreen screen && screen.playback != null) {
			screen.playback.receiveSounds(part);
		} else if (mc.screen instanceof TabletScreen screen) {
			screen.receiveTapeSounds(part);
		}
	}

	static void receiveVoice(GearNet.TapeVoice part) {
		WallTapes.each(show -> show.receiveVoice(part));
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen instanceof TapeScreen screen && screen.playback != null) {
			screen.playback.receiveVoice(part);
		} else if (mc.screen instanceof TabletScreen screen) {
			screen.receiveTapeVoice(part);
		}
	}

	@Override
	protected void init() {
		if (playback == null) {
			playback = new TapePlayback(minecraft, tape);
		}
	}

	@Override
	public void tick() {
		if (playback != null) {
			playback.tick();
		}
	}

	@Override
	public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
		if (playback != null) {
			playback.advance();
			TvArt.draw(new GuiCanvas(gui, font), playback.state());
		}
	}

	@Override
	public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		if (playback != null && button == 0) {
			float frac = TvArt.hitProgress(width, height, (int) x, (int) y);
			if (frac >= 0f) {
				playback.seekToFraction(frac);
				return true;
			}
		}
		return super.mouseClicked(x, y, button);
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if (playback != null) {
			if (key == GLFW.GLFW_KEY_SPACE) {
				playback.togglePlay();
				return true;
			}
			if (key == GLFW.GLFW_KEY_R) {
				playback.restart();
				return true;
			}
			if (key == GLFW.GLFW_KEY_M) {
				playback.toggleMute();
				return true;
			}
		}
		if (minecraft.options.keyInventory.matches(key, scan)) {
			onClose();
			return true;
		}
		return super.keyPressed(key, scan, modifiers);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void removed() {
		if (playback != null) {
			playback.close();
			playback = null;
		}
	}
}
