package ru.slaviki.horror.two.side;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.Spots;
import ru.slaviki.horror.two.TwoInit;

/**
 * Письма Деду Морозу. В почте Резиденции шесть писем с рисунками домов, имён на них нет - только приметы.
 * В Кедровке девять дворов, три из них лишние. Подарок кладут под окно нужного дома.
 * Седьмое письмо приходит последним: на нём имя того, кто его открыл, и декабрь 1986 года.
 */
final class Letters extends Side {
	/** Двор и окно в координатах его чертежа */
	private record House(String kind, int x, int z) {
	}

	private static final House[] RIGHT = {new House("ked_baker", 3, 5), new House("ked_watch", -2, 5), new House("ked_twins", 6, 5),
			new House("ked_teacher", 4, 5), new House("ked_driver", -4, 4), new House("ked_mezzanine", 3, 5)};
	private static final House[] WRONG = {new House("ked_veranda", -4, 4), new House("ked_tailor", -4, 4), new House("ked_postman", -2, 5)};

	Letters() {
		super("letters", Place.REZIDENCIYA, "mail", "deliver", "own");
	}

	private static BlockPos window(House house) {
		return Spots.local(Place.KEDROVKA, house.kind, house.x, 1, house.z);
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		switch (step) {
			case "mail" -> {
				for (int i = 0; i < 6; i++) {
					if (!s.here().getBoolean("read" + i)) {
						all.put("letter" + i, mark("frost_mail", "letter" + i));
					}
				}
			}
			case "deliver" -> {
				for (House house : RIGHT) {
					if (!s.here().getBoolean("got." + house.kind)) {
						all.put(house.kind, window(house));
					}
				}
				for (House house : WRONG) {
					all.put(house.kind, window(house));
				}
			}
			default -> all.put("tree", local("frost_mail", 5, 1, 3));
		}
		return all;
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		if (!s.hold(player, id + spot, 24)) {
			return true;
		}
		switch (step) {
			case "mail" -> {
				int i = spot.charAt(6) - '0';
				s.here().putBoolean("read" + i, true);
				s.give(player, note("letters." + i));
				s.sound(pos, SoundEvents.BOOK_PAGE_TURN, 1, 1);
				if (s.add("read") >= 6) {
					s.next();
				}
			}
			case "deliver" -> deliver(s, player, spot, pos);
			default -> {
				s.sound(pos, TwoInit.CHIME, 1, .8f);
				s.give(player, note("letters.6", player.getName()));
				s.clue(pos, "letters.mine", player.getName());
				s.next();
			}
		}
		return true;
	}

	private void deliver(Scene s, ServerPlayer player, String spot, BlockPos pos) {
		boolean right = false;
		for (House house : RIGHT) {
			right |= house.kind.equals(spot);
		}
		if (!right) {
			s.tell(player, "letters.wrong");
			if (s.once("mistake")) {
				s.debt(Shift.Sign.VISIT);
				s.haunt(player, false, "knock", "stare");
			}
			return;
		}
		s.here().putBoolean("got." + spot, true);
		var globe = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("slaviki_fest:snow_globe")).defaultBlockState();
		if (ru.slaviki.horror.park.Atlas.live(s.level, pos) && s.level.getBlockState(pos).canBeReplaced()) {
			s.level.setBlockAndUpdate(pos, globe);
		}
		s.sound(pos, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f, 1.1f);
		puff(s, ParticleTypes.HAPPY_VILLAGER, pos, 12, .4);
		s.tell(player, "letters.put");
		if (s.add("given") >= RIGHT.length) {
			s.next();
		}
	}

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return step.equals("deliver") ? new BlockPos(Place.KEDROVKA.x, 64, Place.KEDROVKA.z) : super.target(s, step, reader);
	}

	@Override
	protected int[] count(Scene s, String step) {
		return switch (step) {
			case "mail" -> new int[]{s.get("read"), 6};
			case "deliver" -> new int[]{s.get("given"), RIGHT.length};
			default -> null;
		};
	}

	@Override
	protected void reward(Scene s) {
		all(s, "slaviki_wear:santa_hat");
		one(s, item("slaviki_fest:bauble_gold", 8));
		one(s, item("slaviki_fest:fir_sapling", 2));
		s.radio(60, "vera", "letters.end");
	}
}
