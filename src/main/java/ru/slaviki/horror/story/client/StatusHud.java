package ru.slaviki.horror.story.client;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import ru.slaviki.horror.story.Status;

/** Подпись под прицелом. Сама ничего не решает: спрашивает сервер о приборе, на который смотрят, и рисует ответ. */
final class StatusHud {
	private static final int ASK = 10, WIDE = 190, ROW = 10;

	private static BlockPos target;
	private static List<Component> lines = List.of();
	private static int wait;

	private StatusHud() {
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(StatusHud::tick);
		HudRenderCallback.EVENT.register(StatusHud::render);
		ClientPlayNetworking.registerGlobalReceiver(Status.View.TYPE, (payload, context) -> {
			if (payload.pos().equals(target)) {
				lines = payload.lines();
			}
		});
	}

	private static void tick(Minecraft mc) {
		BlockPos now = looking(mc);
		if (now == null || !now.equals(target)) {
			target = now;
			lines = List.of();
			wait = 0;
		}
		if (target != null && --wait < 0) {
			wait = ASK - 1;
			ClientPlayNetworking.send(new Status.Ask(target));
		}
	}

	/** Прибор под прицелом, о котором стоит спросить */
	private static BlockPos looking(Minecraft mc) {
		if (mc.level == null || mc.player == null || mc.screen != null || mc.options.hideGui || !ClientPlayNetworking.canSend(Status.Ask.TYPE)
				|| !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK || !Status.about(mc.level.getBlockState(hit.getBlockPos()))) {
			return null;
		}
		return hit.getBlockPos().immutable();
	}

	private static void render(GuiGraphics gui, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (target == null || lines.isEmpty() || mc.screen != null || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson()) {
			return;
		}
		List<FormattedCharSequence> rows = new ArrayList<>();
		lines.forEach(line -> rows.addAll(mc.font.split(line, WIDE)));
		int wide = rows.stream().mapToInt(mc.font::width).max().orElse(0);
		// ниже полоски удара, которая появляется под прицелом
		int x = gui.guiWidth() / 2, y = gui.guiHeight() / 2 + 20;
		gui.fill(x - wide / 2 - 4, y - 3, x + wide / 2 + 4, y + rows.size() * ROW + 1, 0x90100D0D);
		for (FormattedCharSequence row : rows) {
			gui.drawString(mc.font, row, x - mc.font.width(row) / 2, y, 0xFFFFFFFF, false);
			y += ROW;
		}
	}
}
