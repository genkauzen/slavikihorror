package ru.slaviki.horror.story.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import ru.slaviki.horror.client.intruder.GrabView;
import ru.slaviki.horror.gear.client.CameraView;
import ru.slaviki.horror.home.client.HomeClient;
import ru.slaviki.horror.story.StoryNet;
import ru.slaviki.horror.two.client.HudPlace;
import ru.slaviki.horror.two.client.TwoClient;
import ru.slaviki.horror.two.client.Way;

/**
 * Строка цели слева сверху, под меткой дня: что делать и куда, ниже недолго - как. Что показывать, решает сервер (Goals),
 * клиент только поворачивает стрелку и считает шаги. Клавиша H: главное - дело рядом - скрыть.
 */
final class GoalHud {
	private enum Mode { MAIN, SIDE, HIDE }

	private static final Logger LOG = LogUtils.getLogger();
	private static final Path SAVED = FabricLoader.getInstance().getConfigDir().resolve("slaviki-goal.txt");
	private static final int BONE = 0xCCB896, GREY = 0xA8A29A, GREEN = 0x9FB27A, BACK = 0x90100D0D;
	/** Сколько видно «как» и сколько стоит зачёркнутая старая цель, тиков */
	private static final int HOW = 240, DONE = 40;
	private static final int TOP = 19, ROW = 10, ROWS = 3, ARROW = 14;

	private static Mode mode = Mode.MAIN;
	private static CompoundTag view = new CompoundTag();
	/** Что сейчас на строке и по какому счётчику дел оно пришло */
	private static CompoundTag shown;
	private static int counted;
	private static CompoundTag struck;
	private static int strike, how;
	private static boolean journal;
	private static float angle;
	private static boolean aimed;

	private GoalHud() {
	}

	static void init() {
		load();
		KeyMapping key = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.slaviki_story.goal", InputConstants.KEY_H, "key.categories.misc"));
		ClientPlayNetworking.registerGlobalReceiver(StoryNet.Goal.TYPE, (payload, context) -> {
			view = payload.view();
			take(true);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			view = new CompoundTag();
			shown = struck = null;
			strike = how = 0;
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (key.consumeClick()) {
				if (net.minecraft.client.gui.screens.Screen.hasShiftDown()) {
					HudPlace.flip();
					how = HOW;
					continue;
				}
				mode = Mode.values()[(mode.ordinal() + 1) % Mode.values().length];
				save();
				take(false);
				how = HOW;
				boolean none = mode == Mode.SIDE && shown == null;
				mc.gui.setOverlayMessage(Component.translatable("hud.slaviki_story.goal." + (none ? "none" : mode.name().toLowerCase(Locale.ROOT))), false);
			}
			boolean open = mc.screen instanceof JournalScreen;
			if (journal && !open) {
				how = HOW;
			}
			journal = open;
			if (mc.screen != null || mc.isPaused() || mc.player == null || TwoClient.plaque()) {
				return;
			}
			if (strike > 0) {
				strike--;
			} else if (how > 0) {
				how--;
			}
		});
		HudRenderCallback.EVENT.register(GoalHud::render);
	}

	/** Взять из присланного то, что показывает выбранный режим. news - пришло с сервера: тут бывает «сделано» */
	private static void take(boolean news) {
		boolean watch = "watch".equals(view.getCompound("Side").getString("Kind"));
		String part = mode == Mode.SIDE || watch ? "Side" : "Main";
		CompoundTag next = mode == Mode.HIDE || !view.contains(part) ? null : view.getCompound(part);
		int count = view.getInt(mode == Mode.SIDE ? "SideDone" : "Done");
		if (news && !watch && shown != null && !"watch".equals(shown.getString("Kind")) && count > counted && (next == null || !same(shown, next))) {
			struck = shown;
			strike = DONE;
			how = HOW;
		} else if (next != null && (shown == null || !same(shown, next))) {
			how = HOW;
			aimed = false;
		}
		if (!news) {
			strike = 0;
		}
		shown = next;
		counted = count;
	}

	private static boolean same(CompoundTag a, CompoundTag b) {
		return a.getString("Kind").equals(b.getString("Kind")) && a.getString("Id").equals(b.getString("Id")) && a.getInt("Arg") == b.getInt("Arg");
	}

	private static String key(CompoundTag goal) {
		return goal.getString("Kind") + ".slaviki_story." + goal.getString("Id");
	}

	private static Component title(CompoundTag goal) {
		var text = goal.contains("Arg") ? Component.translatable(key(goal), goal.getInt("Arg")) : Component.translatable(key(goal));
		int have = goal.getInt("Have"), want = goal.getInt("Goal");
		if ("watch".equals(goal.getString("Kind"))) {
			return Component.translatable("watch.slaviki_story.timer", want - have).append(" ").append(text);
		}
		if (goal.getBoolean("Timer")) {
			if (have > 0) {
				text.append(", ").append(Component.translatable("journal.slaviki_story.left", want - have));
			}
		} else if (want > 1) {
			text.append(", ").append(Component.translatable("journal.slaviki_story.progress", have, want));
		}
		return text;
	}

	private static Component step(CompoundTag goal) {
		var text = goal.contains("Arg") ? Component.translatable(key(goal) + ".step", goal.getInt("Arg")) : Component.translatable(key(goal) + ".step");
		// у тайника пополам без числа дело не сделать
		if (goal.getBoolean("HalfBoth")) {
			text.append(" X " + goal.getInt("X") + ", Z " + goal.getInt("Z"));
		} else if (goal.contains("Half")) {
			text.append(" ").append(Component.translatable("journal.slaviki_story.half." + goal.getString("Half"), goal.getInt("Val")));
		} else if (goal.getBoolean("NearEar")) {
			text.append(" ").append(Component.translatable("journal.slaviki_story.near.ear"));
		}
		return text;
	}

	private static boolean hidden(Minecraft mc) {
		return mc.level == null || mc.player == null || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen() || mc.screen != null
				|| mc.getCameraEntity() != mc.player || CameraView.active() || GrabView.force(0) > 0 || GrabView.black(0) > 0 || HomeClient.scene()
				|| !mc.player.isAlive();
	}

	private static String cut(Font font, Component text, int wide) {
		if (font.width(text) <= wide) {
			return text.getString();
		}
		return font.substrByWidth(text, Math.max(0, wide - font.width("..."))).getString().stripTrailing() + "...";
	}

	/** Текст не больше чем в most строк; что не поместилось, кончается многоточием */
	private static List<String> rows(Font font, Component text, int wide, int most) {
		List<String> rows = new ArrayList<>();
		for (FormattedText row : font.getSplitter().splitLines(text, wide, net.minecraft.network.chat.Style.EMPTY)) {
			rows.add(row.getString());
		}
		if (rows.size() > most) {
			rows = new ArrayList<>(rows.subList(0, most));
			rows.set(most - 1, cut(font, Component.literal(rows.get(most - 1) + "..."), wide));
		}
		return rows;
	}

	/** Насколько строка сдвинута вправо: 0 - слева сверху, иначе стоит по центру */
	private static int shift;

	private static void middle(GuiGraphics gui, int wide) {
		shift = HudPlace.middle() ? Math.max(0, (gui.guiWidth() - wide) / 2 - 8) : 0;
	}

	private static void line(GuiGraphics gui, Font font, int y, String text, int color, int extra) {
		gui.pose().pushPose();
		gui.pose().translate(shift, 0, 0);
		gui.fill(8, y, 14 + font.width(text) + extra, y + 11, BACK);
		gui.fill(6, y, 8, y + 11, 0xFF000000 | BONE);
		gui.drawString(font, text, 11, y + 2, color, false);
		gui.pose().popPose();
	}

	private static void render(GuiGraphics gui, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mode == Mode.HIDE || hidden(mc) || TwoClient.plaque()) {
			return;
		}
		Font font = mc.font;
		int wide = Math.max(120, (int) (gui.guiWidth() * .45f) - 14);
		if (strike > 0 && struck != null) {
			String old = cut(font, title(struck), wide);
			middle(gui, font.width(old) + 6);
			line(gui, font, TOP, old, 0xFF000000 | GREEN, 0);
			int across = (int) (font.width(old) * Mth.clamp((DONE - strike + delta.getGameTimeDeltaPartialTick(false)) / 10, 0, 1));
			gui.fill(shift + 11, TOP + 5, shift + 11 + across, TOP + 6, 0xFF000000 | GREEN);
			line(gui, font, TOP + 12, cut(font, Component.translatable("hud.slaviki_story.goal.done"), wide), 0xFF000000 | GREEN, 0);
			return;
		}
		if (shown == null) {
			return;
		}
		boolean way = shown.contains("X") && shown.contains("Z") && !shown.getBoolean("HalfBoth") && mc.level.dimension() == Level.OVERWORLD;
		String steps = "";
		// по дороге, а не напрямик: см. two/client/Way
		double[] aim = way ? Way.aim(mc.player.getX(), mc.player.getZ(), shown.getInt("X") + .5, shown.getInt("Z") + .5) : null;
		if (way) {
			double far = aim[2];
			steps = Component.translatable("journal.slaviki_story.far", Math.max(5, (int) Math.round(far / 5) * 5)).getString();
		}
		int tail = way ? ARROW + font.width(steps) + 4 : 0;
		// длинная цель переходит на вторую строку, стрелка стоит за последним словом
		List<String> names = rows(font, title(shown), wide - tail, 2);
		int top = TOP;
		for (int i = 0; i < names.size(); i++) {
			boolean last = i == names.size() - 1;
			String name = names.get(i);
			middle(gui, font.width(name) + 6 + (last ? tail : 0));
			line(gui, font, top, name, 0xFF000000 | BONE, last ? tail : 0);
			if (way && last) {
				int x = shift + 11 + font.width(name) + ARROW / 2 + 2;
				arrow(gui, mc, x, top + 5, delta, aim);
				gui.drawString(font, steps, x + ARROW / 2 + 1, top + 2, 0xFF000000 | BONE, false);
			}
			top += last ? 0 : 11;
		}
		float alpha = Mth.clamp(how / 20f, 0, 1);
		if ((int) (alpha * 255) < 8) {     // почти прозрачный текст игра рисует сплошным
			return;
		}
		List<String> rows = rows(font, step(shown), wide, ROWS);
		int y = top + 13, most = rows.stream().mapToInt(font::width).max().orElse(0);
		middle(gui, most + 6);
		gui.fill(shift + 8, y - 2, shift + 14 + most, y + rows.size() * ROW, (int) (alpha * 0x90) << 24 | 0x100D0D);
		for (String row : rows) {
			gui.drawString(font, row, shift + 11, y, (int) (alpha * 255) << 24 | GREY, false);
			y += ROW;
		}
	}

	/** Стрелка смотрит туда, куда идти, относительно взгляда: вверх - прямо */
	private static void arrow(GuiGraphics gui, Minecraft mc, int x, int y, DeltaTracker delta, double[] aim) {
		float partial = delta.getGameTimeDeltaPartialTick(false);
		var from = mc.player.getPosition(partial);
		float to = (float) Math.toDegrees(Math.atan2(aim[1] - from.z, aim[0] - from.x)) - 90;
		float want = Mth.wrapDegrees(to - mc.player.getViewYRot(partial));
		angle = aimed ? angle + Mth.wrapDegrees(want - angle) * Math.min(1, delta.getRealtimeDeltaTicks() * .5f) : want;
		aimed = true;
		gui.pose().pushPose();
		gui.pose().translate(x, y, 0);
		gui.pose().mulPose(Axis.ZP.rotationDegrees(angle));
		int color = 0xFF000000 | BONE;
		for (int row = 0; row < 4; row++) {
			gui.fill(-row - 1, row - 4, row + 1, row - 3, color);
		}
		gui.fill(-1, 0, 1, 4, color);
		gui.pose().popPose();
	}

	private static void load() {
		try {
			if (Files.exists(SAVED)) {
				mode = Mode.valueOf(Files.readString(SAVED).trim());
			}
		} catch (IOException | IllegalArgumentException e) {
			LOG.warn("Не прочитан {}", SAVED, e);
		}
	}

	private static void save() {
		try {
			Files.writeString(SAVED, mode.name());
		} catch (IOException e) {
			LOG.warn("Не записан {}", SAVED, e);
		}
	}
}
