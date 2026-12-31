package ru.slaviki.horror.story.client;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import ru.slaviki.horror.story.ParkMap;
import ru.slaviki.horror.story.Sites;

/** Карта со стены вышки: север сверху, вы в середине, стрелка - куда вы смотрите. Ниже те же места словами. */
class MapScreen extends PaperScreen {
	private static final int CX = 93;
	private final ParkMap.View view;
	private final int cy;
	private final int radius;
	/** Блоков до края круга (с нелинейным сжатием для дальних меток) */
	private final int reach;
	private final boolean compressed;

	MapScreen(ParkMap.View view) {
		super(Component.translatable("map.slaviki_story.title"), "note", 186, 230, 0);
		this.view = view;
		boolean many = view.marks().size() > 5;
		cy = many ? 72 : 84;
		radius = many ? 46 : 54;
		double most = view.marks().stream().mapToDouble(this::far).max().orElse(250);
		compressed = most > 1000;
		reach = compressed ? (int) Math.ceil(most / 250) * 250 : Math.max(250, (int) Math.ceil(most / 250) * 250);
	}

	private double far(ParkMap.Mark mark) {
		return Math.hypot(mark.x() - view.here().getX(), mark.z() - view.here().getZ());
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		hand(graphics, wrap(title.copy().withStyle(ChatFormatting.UNDERLINE), 152), 17, 12, 10, FADED, 31);
		ring(graphics, radius, 0xFF8A6E48, 1);
		ring(graphics, radius / 2, 0x998A6E48, 3);
		for (int i = 0; i < 4; i++) {
			double angle = i * Math.PI / 2;
			Component letter = Component.translatable("map.slaviki_story.side." + i);
			graphics.drawString(font, letter, left + CX + (int) Math.round(Math.sin(angle) * (radius + 7)) - font.width(letter) / 2, top + cy - (int) Math.round(Math.cos(angle) * (radius + 7)) - 4, i == 0 ? RED : FADED, false);
		}
		arrow(graphics);
		int step = view.marks().size() > 6 ? 8 : 9;
		int y = cy + radius + 14;
		if (view.marks().isEmpty()) {
			hand(graphics, wrap(Component.translatable("map.slaviki_story.empty"), 152), 17, y, 10, INK, 5);
		}
		for (int i = 0; i < view.marks().size(); i++) {
			ParkMap.Mark mark = view.marks().get(i);
			double dx = mark.x() - view.here().getX(), dz = mark.z() - view.here().getZ();
			double dist = Math.hypot(dx, dz);
			double plot = dist <= 1 ? 0 : compressed ? Math.sqrt(dist / reach) * radius : dist * radius / reach;
			plot = Math.min(radius, plot);
			int x = left + CX + (int) Math.round(dist <= 1 ? 0 : dx / dist * plot);
			int z = top + cy + (int) Math.round(dist <= 1 ? 0 : dz / dist * plot);
			for (int d = -2; d <= 2; d++) {
				graphics.fill(x + d, z + d, x + d + 1, z + d + 1, RED);
				graphics.fill(x + d, z - d, x + d + 1, z - d + 1, RED);
			}
			graphics.drawString(font, String.valueOf(i + 1), x + 4, z - 7, INK, false);
			if ((view.scratched() & 1 << i) != 0) {
				scratch(graphics, x, z);
			}
			// на местности никто не мерил до шага
			int about = (int) Math.round(dist / 25) * 25;
			Component way = Component.translatable("way.slaviki_story." + Sites.way(view.here(), new net.minecraft.core.BlockPos(mark.x(), view.here().getY(), mark.z())));
			y = hand(graphics, List.of(Component.translatable("map.slaviki_story.line", i + 1, Component.translatable(mark.name()), about, way).getVisualOrderText()), 14, y, step, INK, 40 + i);
		}
	}

	/** Четыре рваные борозды до самой доски, как ногтями сверху вниз наискось */
	private void scratch(GuiGraphics graphics, int x, int y) {
		for (int claw = 0; claw < 4; claw++) {
			int from = -11 + claw % 2 * 3, to = 9 - (claw + 1) % 3 * 3;
			for (int d = from; d <= to; d++) {
				int at = x - 8 + claw * 5 + (d + 11) / 4 + ((d * 7 + claw * 3 & 7) == 0 ? 1 : 0);
				boolean thin = d < from + 3 || d > to - 4;
				graphics.fill(at, y + d, at + (thin ? 1 : 2), y + d + 1, 0xFF3A2A1C);
				if (!thin) {
					graphics.fill(at + 2, y + d, at + 3, y + d + 1, 0x88E8D8B0);
				}
			}
		}
	}

	private void ring(GuiGraphics graphics, int radius, int color, int gap) {
		for (int i = 0; i < 360; i += gap) {
			int x = left + CX + (int) Math.round(Math.cos(Math.toRadians(i)) * radius), y = top + cy + (int) Math.round(Math.sin(Math.toRadians(i)) * radius);
			graphics.fill(x, y, x + 1, y + 1, color);
		}
	}

	private void arrow(GuiGraphics graphics) {
		graphics.pose().pushPose();
		graphics.pose().translate(left + CX + .5f, top + cy + .5f, 0);
		graphics.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(minecraft.player.getYRot() + 180));
		for (int i = 0; i < 6; i++) {
			graphics.fill(-i / 2, -6 + i, i / 2 + 1, -5 + i, INK);
		}
		graphics.fill(0, 0, 1, 5, INK);
		graphics.pose().popPose();
	}

	@Override
	public void onClose() {
		StoryClient.paper();
		super.onClose();
	}
}
