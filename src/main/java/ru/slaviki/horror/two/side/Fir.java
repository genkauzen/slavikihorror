package ru.slaviki.horror.two.side;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.Spots;
import ru.slaviki.horror.two.TwoInit;

/**
 * Ёлка для Кедровки. Выбрать одну ель из трёх (две с подвохом), срубить вдвоём или в одиночку, привезти на санях или донести на плечах
 * и нарядить на площади. Деревня отвечает огнями, а на ветке появляется шестой шар, которого никто не вешал.
 */
final class Fir extends Side {
	/** Где растут кандидаты: сдвиг от середины посёлка. Годится только второй */
	private static final int[][] CHOICE = {{-150, -90}, {140, 80}, {-70, 170}};
	private static final int GOOD = 1, DECOR = 5;
	private static final int[][] AROUND = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 2}};

	Fir() {
		super("fir", Place.KEDROVKA, "pick", "cut", "haul", "dress");
	}

	private static BlockPos candidate(Scene s, int i) {
		return floor(s, "tree" + i, Place.KEDROVKA.x + CHOICE[i][0], Place.KEDROVKA.z + CHOICE[i][1]);
	}

	private static BlockPos square() {
		return Spots.mark(Place.KEDROVKA, "ked_square", "tree");
	}

	/** Простая ёлка из настоящих блоков: ствол и конус хвои */
	private static void plant(Scene s, BlockPos at, int height) {
		BlockState leaves = Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
		for (int y = 0; y < height; y++) {
			s.level.setBlock(at.above(y), Blocks.SPRUCE_LOG.defaultBlockState(), 2);
		}
		for (int y = 1; y <= height; y++) {
			int r = Math.max(0, Math.min(2, (height - y + 1) / 2));
			for (int x = -r; x <= r; x++) {
				for (int z = -r; z <= r; z++) {
					BlockPos pos = at.offset(x, y, z);
					if (Math.abs(x) + Math.abs(z) <= r + (y % 2) && s.level.getBlockState(pos).canBeReplaced()) {
						s.level.setBlock(pos, leaves, 2);
					}
				}
			}
		}
	}

	private static void fell(Scene s, BlockPos at) {
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-2, 0, -2), at.offset(2, 7, 2))) {
			BlockState state = s.level.getBlockState(pos);
			if (state.is(Blocks.SPRUCE_LOG) || state.is(Blocks.SPRUCE_LEAVES)) {
				s.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
			}
		}
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		switch (step) {
			case "pick" -> {
				for (int i = 0; i < CHOICE.length; i++) {
					all.put("look" + i, candidate(s, i));
				}
			}
			case "cut" -> all.put("axe", candidate(s, GOOD));
			case "haul" -> all.put("log", candidate(s, GOOD));
			default -> {
				BlockPos tree = square();
				for (int i = 0; i < DECOR; i++) {
					if (!s.here().getBoolean("hung" + i)) {
						all.put("hang" + i, tree.offset(AROUND[i][0], 1, AROUND[i][1]));
					}
				}
			}
		}
		return all;
	}

	@Override
	protected void tick(Scene s, String step) {
		if (step.equals("pick") && s.every(40)) {
			for (int i = 0; i < CHOICE.length; i++) {
				BlockPos pos = candidate(s, i);
				if (s.loaded(pos) && s.data().contains("tree" + i) && !s.data().getBoolean("grown" + i)) {
					plant(s, pos, i == 0 ? 5 : i == 1 ? 7 : 6);
					s.data().putBoolean("grown" + i, true);
				}
			}
		}
		if (step.equals("haul")) {
			haul(s);
		}
		// ёлка на площади ставится, когда площадь загружена: иначе вешать было бы не на что
		if (step.equals("dress") && s.loaded(square()) && s.once("plant")) {
			plant(s, square(), 8);
			s.sound(square(), TwoInit.HOUSE, 1.5f, .8f);
		}
	}

	private void haul(Scene s) {
		BlockPos tree = square();
		Entity sled = s.car("sled", "sled", candidate(s, GOOD).offset(3, 0, 0), 0, false, 0);
		if (sled != null && Scene.flat(sled, tree) < 8) {
			s.next();
			return;
		}
		if (!s.here().hasUUID("carrier")) {
			return;
		}
		ServerPlayer carrier = s.crew.stream().filter(p -> p.getUUID().equals(s.here().getUUID("carrier"))).findFirst().orElse(null);
		if (carrier == null) {
			s.here().remove("carrier");
			return;
		}
		if (s.every(20)) {
			carrier.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 2, false, false));
			puff(s, ParticleTypes.SNOWFLAKE, carrier.blockPosition().above(2), 6, .4);
		}
		if (Scene.flat(carrier, tree) < 8) {
			carrier.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
			s.next();
		}
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		if (spot.startsWith("look")) {
			if (s.hold(player, id + spot, 20)) {
				int i = spot.charAt(4) - '0';
				s.clue(pos, "fir.look" + i);
				if (i == GOOD) {
					s.next();
				}
			}
		} else if (spot.equals("axe")) {
			if (s.tap(player, id + "chop")) {
				s.sound(pos, SoundEvents.AXE_STRIP, 1, .8f);
			}
			if (s.hold(player, id + spot, 40)) {
				puff(s, ParticleTypes.SNOWFLAKE, pos.above(3), 30, 1);
				s.sound(pos, SoundEvents.WOOD_BREAK, 1.5f, .6f);
				if (s.add("chops") >= 3) {
					fell(s, pos);
					s.sound(pos, SoundEvents.ANVIL_LAND, .4f, .4f);
					s.haunt(player, false, "stare", "prowl");
					s.next();
				}
			}
		} else if (spot.equals("log")) {
			if (s.hold(player, id + spot, 20)) {
				s.here().putUUID("carrier", player.getUUID());
				s.tell(player, "fir.carry");
			}
		} else if (spot.startsWith("hang")) {
			if (s.hold(player, id + spot, 20)) {
				hang(s, spot.charAt(4) - '0', pos);
			}
		} else {
			return false;
		}
		return true;
	}

	private void hang(Scene s, int i, BlockPos pos) {
		s.here().putBoolean("hung" + i, true);
		s.sound(pos, SoundEvents.AMETHYST_BLOCK_CHIME, 1, .8f + i * .15f);
		puff(s, ParticleTypes.END_ROD, pos.above(2), 10, .6);
		if (s.add("hung") >= DECOR) {
			s.next();
		}
	}

	@Override
	protected int[] count(Scene s, String step) {
		return switch (step) {
			case "cut" -> new int[]{s.get("chops"), 3};
			case "dress" -> new int[]{s.get("hung"), DECOR};
			default -> null;
		};
	}

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return step.equals("haul") || step.equals("dress") ? square() : super.target(s, step, reader);
	}

	@Override
	protected void reward(Scene s) {
		long at = s.now;
		for (BlockPos lamp : Spots.all(Place.KEDROVKA, "lamp")) {
			s.chapter.light(s.level, lamp, at += 12);
		}
		s.clue(square(), "fir.sixth", String.join(", ", s.crew.stream().map(p -> p.getScoreboardName()).toList()));
		for (String bauble : new String[]{"red", "blue", "silver"}) {
			one(s, item("slaviki_fest:bauble_" + bauble, 6));
		}
		one(s, item("slaviki_fest:light_string_warm", 8));
		all(s, "slaviki_wear:garland");
		s.radio(80, "vera", "fir.end");
	}
}
