package ru.slaviki.horror.two.side;

import java.util.Map;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Blocks;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.track.Tracks.Shape;
import ru.slaviki.horror.two.Links;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.TwoInit;

/**
 * Ночной бензовоз. Колонка на Автобазе пустая, цистерна стоит рядом. Тянем шланг, держим клапан и смотрим на стрелку:
 * в зелёном льётся, в красном срывает. За колонкой кто-то ходит: на середине заливки он даёт о себе знать.
 * В конце счётчик показывает больше, чем влили.
 */
final class Fuel extends Side {
	private static final int NEED = 400, LOW = 40, HIGH = 80, BURST = 100;

	Fuel() {
		super("fuel", Place.AUTOBASE, "hose", "pour", "meter");
	}

	private BlockPos tank() {
		return local("site_fuel", 0, 1, 11);
	}

	private BlockPos pump() {
		return mark("site_fuel", "pump0");
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		return switch (step) {
			case "hose" -> s.here().getBoolean("taken") ? points("pump", pump()) : points("tank", tank());
			case "pour" -> points("valve", tank());
			default -> points("meter", pump());
		};
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		switch (spot) {
			case "tank" -> {
				if (s.hold(player, id + spot, 30)) {
					s.here().putBoolean("taken", true);
					s.sound(pos, TwoInit.CAR_DOOR, 1, .8f);
					s.tell(player, "fuel.hose");
				}
			}
			case "pump" -> {
				if (s.hold(player, id + spot, 30)) {
					s.sound(pos, SoundEvents.CHAIN_PLACE, 1.4f, .8f);
					s.next();
				}
			}
			case "valve" -> {
				s.tap(player, id + spot);
				if (s.every(20)) {
					s.sound(pos, TwoInit.VALVE, .6f, 1);
				}
			}
			case "meter" -> {
				if (s.hold(player, id + spot, 30)) {
					s.clue(pos, "fuel.extra");
					s.sound(pos, SoundEvents.NOTE_BLOCK_BELL.value(), 1, .6f);
					s.next();
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	/** Цистерна за островками: в чертеже этой клетки ничего нет, а по пустоте ПКМ не нажать */
	private void cistern(Scene s) {
		if (!s.every(10) || !s.loaded(tank()) || !s.level.getBlockState(tank()).isAir()) {
			return;
		}
		for (int x = -1; x <= 1; x++) {
			for (int y = 0; y <= 1; y++) {
				s.level.setBlockAndUpdate(local("site_fuel", x, y, 11), Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
			}
		}
	}

	@Override
	protected void tick(Scene s, String step) {
		cistern(s);
		if (!step.equals("pour") || !s.every(5)) {
			return;
		}
		boolean open = s.crew.stream().anyMatch(p -> s.holding(p, id + "valve"));
		int bar = Math.max(0, s.get("bar") + (open ? 5 : -6));
		if (bar >= BURST) {
			bar = 30;
			s.here().putInt("done", Math.max(0, s.get("done") - 80));
			s.sound(tank(), TwoInit.STEAM, 1.5f, .8f);
			puff(s, ParticleTypes.CLOUD, pump(), 20, .5);
			s.near(tank(), 12).forEach(p -> s.tell(p, "fuel.burst"));
		} else if (open && bar >= LOW && bar <= HIGH) {
			s.here().putInt("done", s.get("done") + 5);
			puff(s, ParticleTypes.DRIPPING_HONEY, pump(), 2, .15);
		}
		s.here().putInt("bar", bar);
		ChatFormatting color = bar < LOW ? ChatFormatting.GRAY : bar <= HIGH ? ChatFormatting.GREEN : ChatFormatting.RED;
		for (ServerPlayer player : s.near(tank(), 8)) {
			player.displayClientMessage(Component.translatable("two.see.fuel.gauge", Math.min(100, s.get("done") * 100 / NEED))
					.append(Component.literal("  " + "|".repeat(bar / 5)).withStyle(color))
					.append(Component.literal("|".repeat(20 - bar / 5)).withStyle(ChatFormatting.DARK_GRAY)), true);
		}
		if (s.get("done") >= NEED / 2 && s.once("walks")) {
			s.sound(pump(), SoundEvents.SNOW_STEP, 2, .5f);
			s.tracks(local("site_fuel", -14, 0, 9), pump(), Shape.BOOT, 2);
			s.near(tank(), 20).forEach(p -> s.tell(p, "fuel.steps"));
			if (s.dark()) {
				s.haunt(s.nearest(tank(), 20), false, "prowl", "stare");
			}
		}
		if (s.get("done") >= NEED) {
			s.next();
		}
	}

	@Override
	protected int[] count(Scene s, String step) {
		return step.equals("pour") ? new int[]{Math.min(100, s.get("done") * 100 / NEED), 100} : null;
	}

	@Override
	protected void reward(Scene s) {
		Links.pump(s.level, pump(), 400);
		one(s, Links.item("canister"));
		s.radio(60, "semyon", "fuel.end");
		if (s.dark()) {
			s.debt(Shift.Sign.VISIT);
		}
	}
}
