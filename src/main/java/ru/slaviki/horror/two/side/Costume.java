package ru.slaviki.horror.two.side;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.ItemStack;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.Spots;
import ru.slaviki.horror.two.TwoInit;
import ru.slaviki.horror.wear.Wear;

/**
 * Костюм Деда Мороза. Каждую часть отдают за маленькую услугу: шубу за гирлянду, бороду за часы, шапку за стол, накрытый ровно на своих.
 * В конце кто-то один одевается и выходит на площадь.
 */
final class Costume extends Side {
	/** Какую лампу гирлянды трогать по очереди */
	private static final int[] ORDER = {1, 0, 2};

	Costume() {
		super("costume", Place.KEDROVKA, "coat", "beard", "hat", "dress");
	}

	private static BlockPos square() {
		return Spots.mark(Place.KEDROVKA, "ked_square", "tree");
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		switch (step) {
			case "coat" -> {
				for (int i = 0; i < 3; i++) {
					all.put("bulb" + i, local("ked_tailor", i * 2, 1, 8));
				}
			}
			case "beard" -> all.put("clock", local("ked_teacher", -2, 1, -2));
			case "hat" -> all.put("table", local("ked_veranda", 3, 1, 0));
			// у самой земли: без наряженной ёлки в воздухе нажимать не по чему
			default -> all.put("stage", square().offset(0, 0, 3));
		}
		return all;
	}

	@Override
	protected void tick(Scene s, String step) {
		if (step.equals("coat") && s.every(10)) {
			posts(s);
		}
		if (step.equals("coat") && s.every(30)) {
			// гирлянда подсказывает: мигает тем, что трогать
			BlockPos bulb = local("ked_tailor", ORDER[s.get("done")] * 2, 1, 8);
			puff(s, ParticleTypes.END_ROD, bulb.above(), 6, .15);
			s.sound(bulb, SoundEvents.NOTE_BLOCK_CHIME.value(), .6f, 1 + ORDER[s.get("done")] * .25f);
		}
	}

	/** Три лампы гирлянды на столбиках: в чертеже двора на их местах пусто */
	private void posts(Scene s) {
		for (int i = 0; i < 3; i++) {
			BlockPos lamp = local("ked_tailor", i * 2, 1, 8);
			if (s.loaded(lamp) && s.level.getBlockState(lamp).isAir()) {
				s.level.setBlockAndUpdate(lamp.below(), Blocks.SPRUCE_FENCE.defaultBlockState());
				s.level.setBlockAndUpdate(lamp, Blocks.REDSTONE_LAMP.defaultBlockState());
			}
		}
	}

	/** Части костюма не крафтятся: чего нет ни у кого в игре (друг ушёл в шубе, борода сгорела), находится у сцены */
	private static boolean spares(Scene s, ServerPlayer player) {
		boolean found = false;
		for (String name : new String[]{"santa_hat", "santa_coat", "beard"}) {
			ItemStack wanted = item("slaviki_wear:" + name, 1);
			if (!s.held(wanted) && s.level.getServer().getPlayerList().getPlayers().stream().noneMatch(p -> Wear.items(p).stream().anyMatch(stack -> stack.is(wanted.getItem())))) {
				s.give(player, wanted);
				found = true;
			}
		}
		return found;
	}

	private static int hour(Scene s) {
		return (s.clock() / 1000 + 6) % 24;
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		if (!s.hold(player, id + spot, 20)) {
			return true;
		}
		switch (step) {
			case "coat" -> {
				if (spot.charAt(4) - '0' == ORDER[s.get("done")]) {
					s.sound(pos, SoundEvents.AMETHYST_BLOCK_CHIME, 1, 1.2f);
					if (s.add("done") >= ORDER.length) {
						s.give(player, item("slaviki_wear:santa_coat", 1));
						s.clue(pos, "costume.coat");
						s.next();
					}
				} else {
					s.here().putInt("done", 0);
					s.tell(player, "costume.garland");
					s.sound(pos, TwoInit.HOUSE, 1, .6f);
				}
			}
			case "beard" -> {
				int hour = hour(s), shift = s.level.random.nextInt(3);
				int[] options = new int[3];
				for (int i = 0; i < 3; i++) {
					options[i] = (hour + (i - shift) * 3 + 24) % 24;
				}
				s.here().putInt("correct", shift);
				s.ask(player, "costume_clock", 3, player.blockPosition(), options[0], options[1], options[2]);
			}
			case "hat" -> s.ask(player, "costume_table", 5, player.blockPosition());
			default -> {
				if (dressed(player)) {
					finale(s, pos);
				} else {
					s.tell(player, spares(s, player) ? "costume.spare" : "costume.naked");
				}
			}
		}
		return true;
	}

	private static boolean dressed(ServerPlayer player) {
		return has(player, "santa_hat") && has(player, "santa_coat") && has(player, "beard");
	}

	private static boolean has(ServerPlayer player, String name) {
		var wanted = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("slaviki_wear", name));
		return Wear.items(player).stream().anyMatch(stack -> stack.is(wanted)) || player.getInventory().armor.stream().anyMatch(stack -> stack.is(wanted));
	}

	private void finale(Scene s, BlockPos pos) {
		for (int i = 0; i < 5; i++) {
			puff(s, ParticleTypes.FIREWORK, pos.above(3 + i), 20, 1.2);
		}
		s.sound(pos, SoundEvents.FIREWORK_ROCKET_TWINKLE, 3, 1);
		s.clue(pos, "costume.santa");
		s.next();
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		if (step.equals("beard")) {
			if (choice == s.get("correct")) {
				s.sound(player.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(), 1, 1);
				s.give(player, item("slaviki_wear:beard", 1));
				s.clue(player.blockPosition(), "costume.beard");
				s.next();
			} else {
				s.tell(player, "costume.clock");
			}
		} else if (step.equals("hat")) {
			if (choice + 1 == Math.min(5, s.crew.size())) {
				s.give(player, item("slaviki_wear:santa_hat", 1));
				s.clue(player.blockPosition(), "costume.hat");
				s.next();
			} else {
				s.tell(player, "costume.table");
			}
		}
	}

	@Override
	protected int[] count(Scene s, String step) {
		return step.equals("coat") ? new int[]{s.get("done"), ORDER.length} : null;
	}

	@Override
	protected void reward(Scene s) {
		all(s, "slaviki_wear:santa_mittens");
		all(s, "slaviki_wear:felt_boots");
		all(s, "slaviki_wear:sack");
		s.radio(60, "vera", "costume.end");
	}
}
