package ru.slaviki.horror.gear.client;

import java.util.List;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.StringUtil;
import org.apache.commons.lang3.StringUtils;
import org.lwjgl.glfw.GLFW;
import ru.slaviki.horror.gear.CamPlan;
import ru.slaviki.horror.gear.GearNet;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.night.Night;

/** Планшет и настенный монитор (камеры, карта, архив VHS-записей со звуком и голосом). */
final class TabletScreen extends Screen {
	private static final ResourceLocation MAP = Things.id("map_screen");
	private static final double[] ZOOMS = {.5, 1, 2, 4, 8};
	/** Вкладка (0 камеры, 1 карта, 2 записи) и масштаб сохраняются */
	private static int activeTab;
	private static int zoom = 1;

	private GearNet.TabletState data;
	private int wanted = -1;
	/** Схема участка: какой ярус, сколько прокручен список, где середина чертежа. Ярус помнится между открытиями */
	private static int tier = CamPlan.ALL;
	private int listScroll;
	private double planX, planZ, planScale;
	private int naming = -1;
	private EditBox name;
	private int frame;
	private int spin;
	private boolean dismissed;

	private int tapeFilter;
	private int tapeScroll;
	private TapePlayback playback;

	private EditBox line;
	private boolean swallow;

	private DynamicTexture picture;
	private int[] pixels;
	private int pictureW, pictureH;
	private int drawnVersion = -1;
	private double drawnX, drawnZ, drawnYaw;
	private boolean stale = true;
	private boolean follow = true;
	private double centerX, centerZ;

	private TabletScreen(GearNet.TabletState data) {
		super(Component.translatable("screen.slaviki_gear.tablet"));
		this.data = data;
		if (!data.monitor() && activeTab > 1) {
			activeTab = 0;
		} else if (data.monitor() && data.cams().isEmpty() && !data.tapes().isEmpty()) {
			activeTab = 2;
		}
	}

	boolean isMonitor() {
		return data.monitor();
	}

	static void receive(GearNet.TabletState data) {
		Minecraft mc = Minecraft.getInstance();
		TabletScreen open = mc.screen instanceof TabletScreen screen ? screen : null;
		switch (data.kind()) {
			case GearNet.TabletState.OPEN, GearNet.TabletState.LOCKED -> {
				if (open != null) {
					open.dismissed = true;
				}
				TabletScreen next = new TabletScreen(data);
				if (data.monitor()) {
					NightEye.sync(data.nightMode());
				}
				mc.setScreen(next);
				if (MapStore.current() != null) {
					MapStore.current().refresh();
				}
			}
			case GearNet.TabletState.UPDATE -> {
				if (open != null) {
					open.data = data;
					if (open.naming >= data.cams().size()) {
						open.unname();
					}
					open.stale = true;
					if (data.monitor()) {
						NightEye.sync(data.nightMode());
					}
				}
			}
			default -> {
				if (open != null) {
					open.dismissed = true;
					mc.setScreen(null);
				}
			}
		}
	}

	void openTape(GearNet.PlayTape tape) {
		stopPlayback();
		wanted = -1;
		CameraView.stop();
		activeTab = 2;
		playback = new TapePlayback(minecraft, tape);
	}

	void receiveTapeFrames(GearNet.TapeFrames part) {
		if (playback != null) {
			playback.receiveFrames(part);
		}
	}

	void receiveTapeSounds(GearNet.TapeSounds part) {
		if (playback != null) {
			playback.receiveSounds(part);
		}
	}

	void receiveTapeVoice(GearNet.TapeVoice part) {
		if (playback != null) {
			playback.receiveVoice(part);
		}
	}

	private void stopPlayback() {
		if (playback != null) {
			playback.close();
			playback = null;
		}
	}

	private static final int SNOWS = 30;
	private int lostAt = -SNOWS;

	static void lost() {
		if (Minecraft.getInstance().screen instanceof TabletScreen screen && CameraView.active() && screen.wanted == CameraView.index()) {
			screen.wanted = -1;
			screen.lostAt = screen.frame;
		}
	}

	private void noSignal(Canvas c) {
		int since = frame - lostAt;
		if (activeTab != 0 || wanted >= 0 || since >= SNOWS) {
			return;
		}
		int x = TabletArt.EDGE, y = TabletArt.EDGE + TabletArt.BAR, w = c.width() - 2 * x, h = c.height() - y - TabletArt.EDGE - 28;
		c.rect(x, y, w, h, 0xFF0A0D09);
		c.snow(x, y, w, h, since < 5 ? .85f : .32f, frame);
		String text = c.tr("screen.slaviki_gear.no_signal");
		int half = c.textWidth(text) + 8, middle = x + w / 2, row = y + h / 2 - 8;
		if (since >= 5) {
			c.rect(middle - half, row, half * 2, 24, 0xE0080B07);
			c.centered(text, middle, row + 5, 0xFFE2A548, 2);
		}
	}

	void show(int index) {
		wanted = index;
	}

	@Override
	protected void init() {
		this.stale = true;
		if (this.line != null) {
			this.write(this.line.getValue());
		}
		this.planScale = 0;
		this.unname();
	}

	private void write(String text) {
		if (this.minecraft.getChatStatus().isChatAllowed(this.minecraft.isLocalServer())) {
			this.clearWidgets();
			this.line = new EditBox(this.font, 24, this.height - 54, this.width - 32 - 16, 12, Component.translatable("chat.editBox"));
			this.line.setMaxLength(256);
			this.line.setBordered(false);
			this.line.setCanLoseFocus(false);
			this.line.setValue(text);
			this.addWidget(this.line);
			this.setFocused(this.line);
			this.spin = 0;
		}
	}

	private void send() {
		String text = StringUtil.trimChatMessage(StringUtils.normalizeSpace(this.line.getValue().trim()));
		this.hush();
		if (!text.isEmpty() && this.minecraft.player != null) {
			this.minecraft.gui.getChat().addRecentChat(text);
			if (text.startsWith("/")) {
				this.minecraft.player.connection.sendCommand(text.substring(1));
			} else {
				this.minecraft.player.connection.sendChat(text);
			}
		}
	}

	private void hush() {
		this.clearWidgets();
		this.setFocused(null);
		this.line = null;
	}

	private void chat(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
		gui.pose().pushPose();
		gui.pose().translate(16.0F, this.line == null ? -6.0F : -24.0F, 200.0F);
		this.minecraft.gui.getChat().render(gui, this.minecraft.gui.getGuiTicks(), mouseX, mouseY, this.line != null);
		gui.pose().popPose();
		if (this.line != null) {
			gui.pose().pushPose();
			gui.pose().translate(0.0F, 0.0F, 200.0F);
			gui.fill(20, this.height - 54 - 3, this.width - 16 - 4, this.height - 54 + 11, -1073741824);
			this.line.render(gui, mouseX, mouseY, partialTick);
			gui.pose().popPose();
		}
	}

	@Override
	public boolean charTyped(char letter, int modifiers) {
		if (this.swallow) {
			this.swallow = false;
			return true;
		} else {
			return super.charTyped(letter, modifiers);
		}
	}

	@Override
	public void tick() {
		this.frame++;
		this.swallow = false;
		if (this.spin != 0 && activeTab == 0) {
			CameraView.aim(this.spin * 6.5F, 0);
		}
		if (playback != null) {
			playback.tick();
		}
		if (this.minecraft.player != null && this.minecraft.player.hurtTime > 0) {
			this.onClose();
		}
	}

	private void watch(int index) {
		if (index < 0 || index >= data.cams().size()) {
			return;
		}
		stopPlayback();
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(Things.TABLET_SWITCH, 1, .5f));
		lostAt = -SNOWS;
		boolean off = wanted == index;
		wanted = off ? -1 : index;
		unname();
		stale = true;
		spin = 0;
		CameraView.stop();
		GearClient.send(new GearNet.TabletAction(off ? GearNet.TabletAction.UNWATCH : index));
	}

	private void night() {
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(Things.TABLET_SWITCH, 1.2f, .4f));
		if (data.monitor()) {
			GearClient.send(new GearNet.TabletAction(GearNet.TabletAction.TOGGLE_NIGHT));
		} else {
			NightEye.toggle();
		}
	}

	private void soundToggle() {
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(Things.TABLET_SWITCH, 1.0f, .4f));
		GearClient.send(new GearNet.TabletAction(GearNet.TabletAction.TOGGLE_SOUND));
	}

	private void powerToggle() {
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(Things.TABLET_SWITCH, 0.85f, .4f));
		if (data.monitorOn()) {
			wanted = -1;
			CameraView.stop();
		}
		GearClient.send(new GearNet.TabletAction(GearNet.TabletAction.TOGGLE_POWER));
	}

	private void tab(int next) {
		int max = data.monitor() ? 2 : 1;
		next = Mth.clamp(next, 0, max);
		if (activeTab != next) {
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(Things.TABLET_SWITCH, 1, .5f));
			activeTab = next;
			unname();
			stale = true;
			if (next != 2) {
				stopPlayback();
			}
			if (next != 0) {
				wanted = -1;
				CameraView.stop();
				GearClient.send(new GearNet.TabletAction(GearNet.TabletAction.UNWATCH));
			}
		}
	}

	private TabletArt.State state(int mouseX, int mouseY) {
		long time = this.minecraft.level == null ? 0L : this.minecraft.level.getDayTime();
		boolean live = CameraView.active() && CameraView.index() == this.wanted && CameraView.ready();
		TabletArt.View view = null;
		if (activeTab == 1 && MapStore.current() != null && this.picture != null) {
			view = new TabletArt.View(MAP, this.centerX, this.centerZ, ZOOMS[zoom]);
		}
		TabletArt.View scheme = onScheme() && MapStore.current() != null && this.picture != null && planScale > 0 ? new TabletArt.View(MAP, planX, planZ, planScale) : null;
		TvArt.State tapeState = playback == null ? null : playback.state();
		return new TabletArt.State(
				activeTab, this.data, this.wanted, live, CameraView.noise() * 0.75F, time, time + CameraView.glitch().lie(), Night.day(time), CameraView.yaw(),
				NightEye.on(), CameraView.wheel(), view, tapeFilter, tapeScroll, tapeState, mouseX, mouseY, this.frame,
				new SchemeArt.Scheme(tier, listScroll, scheme, naming), CameraView.zoom(), wanted >= 0 && wanted < data.cams().size() && data.cams().get(wanted).light()
		);
	}

	@Override
	public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
		if (activeTab == 1) {
			this.paintMap();
		} else if (onScheme()) {
			this.paintScheme();
		}
		if (playback != null) {
			playback.advance();
		}
		GuiCanvas canvas = new GuiCanvas(gui, this.font);
		TabletArt.draw(canvas, this.state(mouseX, mouseY));
		this.noSignal(canvas);
		if (this.name != null) {
			int[] box = SchemeArt.nameBox(canvas, this.state(mouseX, mouseY), naming);
			if (box == null) {
				this.unname();
			} else {
				gui.fill(box[0] - 2, box[1] - 2, box[0] + box[2], box[1] + 9, 0xFF050705);
				this.name.setX(box[0]);
				this.name.setY(box[1]);
				this.name.setWidth(box[2] - 2);
				this.name.render(gui, mouseX, mouseY, partialTick);
			}
		}
		if (this.data.kind() != 2 && !(activeTab == 2 && playback != null)) {
			this.chat(gui, mouseX, mouseY, partialTick);
		}
	}

	private void paintMap() {
		MapStore land = MapStore.current();
		int w = width - 2 * TabletArt.EDGE, h = height - 2 * TabletArt.EDGE - TabletArt.BAR;
		if (land == null || minecraft.player == null || w <= 0 || h <= 0) {
			return;
		}
		var player = minecraft.player;
		if (follow) {
			centerX = player.getX();
			centerZ = player.getZ();
		}
		canvasOf(w, h);
		if (!stale && drawnVersion == land.version() && Math.abs(drawnX - player.getX()) + Math.abs(drawnZ - player.getZ()) < .5 && Math.abs(drawnYaw - player.getYRot()) < 3) {
			return;
		}
		stale = false;
		drawnVersion = land.version();
		drawnX = player.getX();
		drawnZ = player.getZ();
		drawnYaw = player.getYRot();
		MapPaint.paint(pixels, w, h, centerX, centerZ, ZOOMS[zoom], land);
		MapPaint.marks(pixels, w, h, centerX, centerZ, ZOOMS[zoom], data, player.getX(), player.getZ(), player.getYRot());
		upload(w, h);
	}

	private void canvasOf(int w, int h) {
		if (picture == null || pictureW != w || pictureH != h) {
			release();
			pictureW = w;
			pictureH = h;
			pixels = new int[w * h];
			picture = new DynamicTexture(w, h, false);
			minecraft.getTextureManager().register(MAP, picture);
			stale = true;
		}
	}

	private void upload(int w, int h) {
		NativeImage image = picture.getPixels();
		if (image == null) {
			return;
		}
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				image.setPixelRGBA(x, y, abgr(pixels[y * w + x]));
			}
		}
		picture.upload();
	}

	private boolean onScheme() {
		return activeTab == 0 && (wanted < 0 || wanted >= data.cams().size()) && !data.cams().isEmpty() && data.kind() != GearNet.TabletState.LOCKED;
	}

	private void paintScheme() {
		MapStore land = MapStore.current();
		int[] plan = SchemeArt.plan(width, height);
		int w = plan[2], h = plan[3];
		if (land == null || w <= 0 || h <= 0) {
			return;
		}
		if (planScale <= 0) {
			fit(data.cams(), w, h);
		}
		canvasOf(w, h);
		if (!stale && drawnVersion == land.version()) {
			return;
		}
		stale = false;
		drawnVersion = land.version();
		MapPaint.plan(pixels, w, h, planX, planZ, planScale, land, data.cams(), tier);
		upload(w, h);
	}

	/** Все эти камеры на чертеже, с полями. Слишком далёкие не сжимают его в точку: они встанут у края */
	private void fit(List<GearNet.CamInfo> cams, int w, int h) {
		double x0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, z0 = Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
		for (GearNet.CamInfo cam : cams) {
			if (cam.here()) {
				x0 = Math.min(x0, cam.pos().getX());
				x1 = Math.max(x1, cam.pos().getX());
				z0 = Math.min(z0, cam.pos().getZ());
				z1 = Math.max(z1, cam.pos().getZ());
			}
		}
		if (x0 > x1) {
			x0 = x1 = minecraft.player.getX();
			z0 = z1 = minecraft.player.getZ();
		}
		planX = (x0 + x1) / 2;
		planZ = (z0 + z1) / 2;
		planScale = Mth.clamp(Math.max((x1 - x0) / Math.max(1, w - 50), (z1 - z0) / Math.max(1, h - 70)), .25, 4);
		stale = true;
	}

	private void rename(int index) {
		unname();
		if (index < 0 || index >= data.cams().size() || this.line != null) {
			return;
		}
		naming = index;
		name = new EditBox(font, 0, 0, 80, 12, Component.translatable("screen.slaviki_gear.rename"));
		name.setMaxLength(GearNet.NameCam.LENGTH);
		name.setBordered(false);
		name.setValue(data.cams().get(index).name());
		name.setFocused(true);
		setFocused(name);
		swallow = true;
	}

	private void unname() {
		if (name != null) {
			name = null;
			setFocused(null);
		}
		naming = -1;
	}

	static int abgr(int argb) {
		return argb & 0xFF00FF00 | (argb & 255) << 16 | argb >> 16 & 255;
	}

	@Override
	public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		if (data.kind() == GearNet.TabletState.LOCKED) {
			return true;
		}
		GuiCanvas probe = new GuiCanvas(new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource()), font);
		TabletArt.State st = state((int) x, (int) y);
		int hit = TabletArt.hit(probe, st);
		if (name != null && hit != SchemeArt.RENAME + naming) {
			unname();
		}
		switch (hit) {
			case TabletArt.TAB_CAMERAS -> tab(0);
			case TabletArt.TAB_MAP -> tab(1);
			case TabletArt.TAB_TAPES -> tab(2);
			case TabletArt.NIGHT -> night();
			case TabletArt.CAM_PREV, TabletArt.CAM_NEXT -> watch(TabletArt.neighbor(st, hit));
			case TabletArt.SCHEME -> watch(wanted);
			case TabletArt.CAM_ZOOM -> CameraView.cycleZoom();
			case TabletArt.CAM_LIGHT -> GearClient.send(new GearNet.TabletAction(GearNet.TabletAction.TOGGLE_LIGHT));
			case TabletArt.CAM_PING -> GearClient.send(new GearNet.TabletAction(GearNet.TabletAction.CAM_PING));
			case TabletArt.PTZ_LEFT, TabletArt.PTZ_RIGHT -> {
				spin = hit == TabletArt.PTZ_LEFT ? -1 : 1;
				CameraView.aim(spin * 6.5f, 0);
			}
			case TabletArt.PTZ_UP, TabletArt.PTZ_DOWN -> CameraView.aim(0, hit == TabletArt.PTZ_UP ? -1 : 1);
			case TabletArt.SOUND -> soundToggle();
			case TabletArt.POWER -> powerToggle();
			case TabletArt.FILTER_ALL -> {
				tapeFilter = 0;
				tapeScroll = 0;
			}
			case TabletArt.FILTER_DEATH -> {
				tapeFilter = 1;
				tapeScroll = 0;
			}
			case TabletArt.FILTER_SAVED -> {
				tapeFilter = 2;
				tapeScroll = 0;
			}
			case TabletArt.TAPE_BACK -> stopPlayback();
			case TabletArt.TAPE_PLAY -> {
				if (playback != null) {
					playback.togglePlay();
				}
			}
			case TabletArt.TAPE_RESTART -> {
				if (playback != null) {
					playback.restart();
				}
			}
			case TabletArt.TAPE_MUTE -> {
				if (playback != null) {
					playback.toggleMute();
				}
			}
			case TabletArt.TAPE_SEEK -> {
				if (playback != null) {
					float frac = TabletArt.hitTapeSeek(probe, st);
					if (frac >= 0f) {
						playback.seekToFraction(frac);
					}
				}
			}
			default -> {
				if (hit >= TabletArt.PLAY_ROW_BASE) {
					List<GearNet.TapeInfo> list = TabletArt.filteredTapes(data, tapeFilter);
					int idx = hit - TabletArt.PLAY_ROW_BASE;
					if (idx >= 0 && idx < list.size()) {
						minecraft.getSoundManager().play(SimpleSoundInstance.forUI(Things.TAPE_INSERT, 1, .45f));
						GearClient.send(new GearNet.WatchTape(list.get(idx).id()));
					}
				} else if (hit >= SchemeArt.PLACE) {
					var place = CamPlan.places(data.cams()).get(hit - SchemeArt.PLACE);
					int[] plan = SchemeArt.plan(width, height);
					fit(place.cams().stream().map(data.cams()::get).toList(), plan[2], plan[3]);
				} else if (hit >= SchemeArt.RENAME) {
					rename(hit - SchemeArt.RENAME);
				} else if (hit >= 0) {
					watch(hit);
				} else if (hit >= SchemeArt.TIERS && hit < SchemeArt.TIERS + 4) {
					tier = SchemeArt.tier(hit);
					listScroll = 0;
					stale = true;
				}
			}
		}
		return true;
	}

	@Override
	public boolean mouseReleased(double x, double y, int button) {
		spin = 0;
		return super.mouseReleased(x, y, button);
	}

	@Override
	public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
		if (activeTab == 1) {
			follow = false;
			centerX -= dx * ZOOMS[zoom];
			centerZ -= dy * ZOOMS[zoom];
			stale = true;
		} else if (onScheme()) {
			if (x < width - TabletArt.EDGE - SchemeArt.listWidth(new GuiCanvas(new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource()), font))) {
				planX -= dx * planScale;
				planZ -= dy * planScale;
				stale = true;
			}
		} else if (activeTab == 0) {
			CameraView.drag(dx, dy);
		}
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
		if (activeTab == 0) {
			int dir = (int) Math.signum(vertical);
			if (onScheme()) {
				int[] plan = SchemeArt.plan(width, height);
				if (x >= plan[0] + plan[2]) {
					GuiCanvas probe = new GuiCanvas(new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource()), font);
					listScroll = Mth.clamp(listScroll - dir * 13, 0, SchemeArt.overflow(probe, state((int) x, (int) y)));
				} else {      // под курсором остаётся то же место
					double next = Mth.clamp(planScale * (dir > 0 ? .75 : 1 / .75), .2, 8);
					planX += (x - plan[0] - plan[2] / 2.0) * (planScale - next);
					planZ += (y - plan[1] - plan[3] / 2.0) * (planScale - next);
					planScale = next;
					stale = true;
				}
			} else if (CameraView.active()) {
				CameraView.zoomBy(dir);
			}
			return true;
		}
		if (activeTab == 2 && playback == null) {
			List<GearNet.TapeInfo> list = TabletArt.filteredTapes(data, tapeFilter);
			tapeScroll = Mth.clamp(tapeScroll - (int) Math.signum(vertical), 0, Math.max(0, list.size() - 3));
			return true;
		}
		int next = Mth.clamp(zoom - (int) Math.signum(vertical), 0, ZOOMS.length - 1);
		if (activeTab == 1 && next != zoom) {
			if (!follow) {
				double px = x - width / 2.0, py = y - (height + TabletArt.BAR) / 2.0;
				centerX += px * (ZOOMS[zoom] - ZOOMS[next]);
				centerZ += py * (ZOOMS[zoom] - ZOOMS[next]);
			}
			zoom = next;
			stale = true;
		}
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if (this.line != null) {
			if (key == GLFW.GLFW_KEY_ESCAPE) {
				this.hush();
			} else if (key != GLFW.GLFW_KEY_ENTER && key != GLFW.GLFW_KEY_KP_ENTER) {
				this.line.keyPressed(key, scan, modifiers);
			} else {
				this.send();
			}
			return true;
		}
		if (this.name != null) {
			if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
				GearClient.send(new GearNet.NameCam(naming, name.getValue()));
				unname();
			} else if (key == GLFW.GLFW_KEY_ESCAPE) {
				unname();
			} else {
				name.keyPressed(key, scan, modifiers);
			}
			return true;
		}
		if (this.data.kind() != 2) {
			if (activeTab == 2 && playback != null) {
				if (key == GLFW.GLFW_KEY_ESCAPE) {
					stopPlayback();
					return true;
				}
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
				return super.keyPressed(key, scan, modifiers);
			}

			boolean command = this.minecraft.options.keyCommand.matches(key, scan);
			if (command || this.minecraft.options.keyChat.matches(key, scan) || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
				this.write(command ? "/" : "");
				this.swallow = true;
				return true;
			}

			if (data.monitor()) {
				if (key == GLFW.GLFW_KEY_M) {
					this.soundToggle();
					return true;
				}
				if (key == GLFW.GLFW_KEY_P) {
					this.powerToggle();
					return true;
				}
			}

			if (key >= GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_9) {
				tab(0);
				watch(key == GLFW.GLFW_KEY_0 ? 9 : key - GLFW.GLFW_KEY_1);
				return true;
			}
			boolean prev = key == GLFW.GLFW_KEY_Q || key == GLFW.GLFW_KEY_LEFT_BRACKET;
			if ((prev || key == GLFW.GLFW_KEY_E || key == GLFW.GLFW_KEY_RIGHT_BRACKET) && !data.cams().isEmpty()) {
				tab(0);
				// по порядку списка: сначала всё в этом месте, потом следующее
				List<Integer> order = CamPlan.places(data.cams()).stream().flatMap(place -> place.cams().stream()).toList();
				int at = order.indexOf(wanted), next = order.get(Math.floorMod((at < 0 && prev ? 0 : at) + (prev ? -1 : 1), order.size()));
				if (next != wanted) {
					watch(next);
				}
				return true;
			}

			if (activeTab == 0 && CameraView.active() && cameraKey(key, scan)) {
				return true;
			}

			if (key == GLFW.GLFW_KEY_TAB) {
				int max = data.monitor() ? 3 : 2;
				tab((activeTab + 1) % max);
				return true;
			}
			if (activeTab == 0 && key == GLFW.GLFW_KEY_SPACE) {
				if (onScheme()) {
					planScale = 0;
				} else {
					watch(wanted);
				}
				return true;
			}
			if (key == GLFW.GLFW_KEY_R && onScheme()) {
				GuiCanvas probe = new GuiCanvas(new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource()), font);
				int hit = TabletArt.hit(probe, state((int) (minecraft.mouseHandler.xpos() * width / minecraft.getWindow().getScreenWidth()),
						(int) (minecraft.mouseHandler.ypos() * height / minecraft.getWindow().getScreenHeight())));
				int cam = hit >= SchemeArt.RENAME && hit < SchemeArt.PLACE ? hit - SchemeArt.RENAME : hit;
				if (cam >= 0 && cam < data.cams().size()) {
					rename(cam);
					return true;
				}
			}
			if (key == GLFW.GLFW_KEY_SPACE && activeTab == 1) {
				follow = true;
				stale = true;
				return true;
			}
		}
		if (minecraft.options.keyInventory.matches(key, scan)) {
			onClose();
			return true;
		}
		return super.keyPressed(key, scan, modifiers);
	}

	private boolean cameraKey(int key, int scan) {
		switch (key) {
			case GLFW.GLFW_KEY_N -> night();
			case GLFW.GLFW_KEY_F -> GearClient.send(new GearNet.TabletAction(GearNet.TabletAction.TOGGLE_LIGHT));
			case GLFW.GLFW_KEY_G -> GearClient.send(new GearNet.TabletAction(GearNet.TabletAction.CAM_PING));
			case GLFW.GLFW_KEY_Z -> CameraView.cycleZoom();
			case GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_KP_ADD -> CameraView.zoomBy(1);
			case GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_KP_SUBTRACT -> CameraView.zoomBy(-1);
			default -> { return aimKey(key, scan); }
		}
		return true;
	}

	private boolean aimKey(int key, int scan) {
		int side = this.side(key, scan);
		boolean up = key == GLFW.GLFW_KEY_UP || this.minecraft.options.keyUp.matches(key, scan);
		if (side != 0) {
			this.spin = side;
			return true;
		}
		if (up || key == GLFW.GLFW_KEY_DOWN || this.minecraft.options.keyDown.matches(key, scan)) {
			CameraView.aim(0.0F, up ? -1 : 1);
			return true;
		}
		return false;
	}

	private int side(int key, int scan) {
		return key == GLFW.GLFW_KEY_LEFT || minecraft.options.keyLeft.matches(key, scan) ? -1
				: key == GLFW.GLFW_KEY_RIGHT || minecraft.options.keyRight.matches(key, scan) ? 1 : 0;
	}

	@Override
	public boolean keyReleased(int key, int scan, int modifiers) {
		if (spin != 0 && side(key, scan) == spin) {
			spin = 0;
		}
		return super.keyReleased(key, scan, modifiers);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Монитор, перед которым человек стоит: сервер открывает пульт только с него */
	private net.minecraft.core.BlockPos wall() {
		return minecraft.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit && minecraft.level != null
				&& minecraft.level.getBlockEntity(hit.getBlockPos()) instanceof ru.slaviki.horror.gear.MonitorEntity ? hit.getBlockPos() : null;
	}

	private void release() {
		if (picture != null) {
			minecraft.getTextureManager().release(MAP);
			picture = null;
		}
	}

	@Override
	public void removed() {
		if (playback != null && data.monitor() && playback.playing() && !playback.over() && wall() != null) {
			WallTapes.hang(wall(), playback);      // отошёл от пульта, а кассета на стене крутится дальше
			playback = null;
		}
		stopPlayback();
		CameraView.stop();
		release();
		if (!dismissed && data.kind() != GearNet.TabletState.LOCKED) {
			GearClient.send(new GearNet.TabletAction(GearNet.TabletAction.CLOSE));
		}
	}
}
