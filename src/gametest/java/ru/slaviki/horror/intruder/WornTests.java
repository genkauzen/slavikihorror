package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.gear.Harness;
import ru.slaviki.horror.gear.Snowshoes;
import ru.slaviki.horror.gear.Whistle;
import ru.slaviki.horror.track.Tracks;

/** Снегоступы, свисток, монтажный пояс */
public class WornTests implements FabricGameTest {
	private record Heard(ServerPlayer who, double loud) {
	}

	/** Что слышно в лесу. Слушатель один на все тесты: снять его нельзя */
	private static final List<Heard> HEARD = new ArrayList<>();

	static {
		Noise.listen((level, at, source, loud) -> {
			if (source instanceof ServerPlayer who) {
				HEARD.add(new Heard(who, loud));
			}
		});
	}

	private static double loudest(ServerPlayer who) {
		return HEARD.stream().filter(one -> one.who == who).mapToDouble(Heard::loud).max().orElse(0);
	}

	/** Пройти по снегу и сказать, ведут ли к нему следы */
	private static void walk(DoubleTests.Yard yard, int from, boolean run, java.util.function.Consumer<Boolean> then) {
		long since = yard.level.getGameTime();
		Tracks.of(yard.level).clear();
		HEARD.clear();
		yard.target.setSprinting(run);
		for (int i = 0; i < 40; i++) {
			double z = 4 + i * .25;
			yard.later(i + 1, () -> {
				yard.place(yard.target, 4, z, 0);
				yard.target.setOnGround(true);
			});
		}
		yard.later(44, () -> then.accept(Tracks.of(yard.level).trail(yard.at(4, 8), 8, yard.target.getUUID(), since - 1) != null));
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300, batch = "slaviki_worn1")
	public void snowshoesLeaveNoTracks(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		for (BlockPos pos : BlockPos.betweenClosed(yard.o.offset(2, 1, 2), yard.o.offset(6, 1, 18))) {
			yard.level.setBlock(pos, Blocks.SNOW.defaultBlockState(), 2);
		}
		yard.check(!PowderSnowBlock.canEntityWalkOnPowderSnow(yard.target), "рыхлый снег держит и без них");
		yard.later(2, () -> walk(yard, 0, false, bare -> {
			yard.check(bare, "и без снегоступов следов нет: проверка пустая");
			yard.target.setItemSlot(EquipmentSlot.FEET, new ItemStack(Snowshoes.ITEM));
			walk(yard, 0, false, left -> {
				yard.check(!left, "следы остались");
				yard.check(loudest(yard.target) > 13, "не скрипят: " + loudest(yard.target));
				yard.check(PowderSnowBlock.canEntityWalkOnPowderSnow(yard.target), "проваливается");
				// манекен сам свойства вещей не пересчитывает
				var speed = yard.target.getItemBySlot(EquipmentSlot.FEET).get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS);
				yard.check(speed != null && speed.compute(1, EquipmentSlot.FEET) < .95, "не замедляют");
				walk(yard, 0, true, ran -> {
					yard.check(ran, "бегом следов нет");
					yard.target.setSprinting(false);
					yard.target.setShiftKeyDown(true);
					walk(yard, 0, false, sneaked -> {
						yard.check(loudest(yard.target) == 0, "скрипят и крадучись");
						for (BlockPos pos : BlockPos.betweenClosed(yard.o.offset(2, 1, 2), yard.o.offset(6, 1, 18))) {
							yard.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
						}
						yard.end();
						test.succeed();
					});
				});
			});
		}));
	}

	/** Свисток: слышно далеко, слышит и он, сразу второй раз не свистнуть */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_worn2")
	public void whistleCarries(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		Director director = Director.of(yard.level.getServer());
		yard.later(3, () -> {
			director.quench();
			HEARD.clear();
			yard.target.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Whistle.ITEM));
			yard.target.gameMode.useItem(yard.target, yard.level, yard.target.getMainHandItem(), InteractionHand.MAIN_HAND);
			yard.check(loudest(yard.target) > 64, "тихо: " + loudest(yard.target));
			yard.check(director.wants(yard.target), "в лесу не услышали");
			yard.check(Whistle.SOUND.getRange(8) >= 128, "своим слышно только за " + Whistle.SOUND.getRange(8));
			yard.check(yard.target.getCooldowns().isOnCooldown(Whistle.ITEM), "свистит без передышки");
			HEARD.clear();
			yard.target.gameMode.useItem(yard.target, yard.level, yard.target.getMainHandItem(), InteractionHand.MAIN_HAND);
			yard.check(loudest(yard.target) == 0, "свистнул второй раз сразу");
			director.quench();
			yard.end();
			test.succeed();
		});
	}

	/** Падение с края так, как его считает клиент: тянет вниз по его тяжести, сервер узнаёт место */
	private static final class Fall {
		final DoubleTests.Yard yard;
		final double ground;
		double speed;
		int ticks, hung;
		boolean done;

		Fall(DoubleTests.Yard yard) {
			this.yard = yard;
			ground = yard.o.getY() + 1;
		}

		void tick() {
			ServerPlayer who = yard.target;
			if (done) {
				return;
			}
			ticks++;
			if (Harness.hangs(who) && hung++ == 0) {
				speed = 0;        // сервер прислал новую скорость
			}
			speed = (speed - who.getAttributeValue(Attributes.GRAVITY)) * .98;
			double y = Math.max(ground, who.getY() + speed), fell = y - who.getY();
			done = y == ground;
			who.setPos(who.getX(), y, who.getZ());
			who.setOnGround(done);
			who.doCheckFallDamage(0, fell, 0, done);
		}
	}

	private static List<Display.BlockDisplay> ropes(DoubleTests.Yard yard) {
		return yard.level.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(yard.o).inflate(60));
	}

	private static void drop(DoubleTests.Yard yard, java.util.function.Consumer<Fall> then) {
		BlockPos deck = yard.o.offset(10, 24, 40);
		yard.level.setBlock(deck, Blocks.STONE.defaultBlockState(), 2);
		Vec3 edge = Vec3.atBottomCenterOf(deck.above());
		yard.target.moveTo(edge.x, edge.y, edge.z);
		yard.target.setOnGround(true);
		yard.target.resetFallDistance();
		yard.later(5, () -> {
			yard.target.moveTo(edge.x + 1, edge.y, edge.z);
			Fall fall = new Fall(yard);
			yard.each(() -> {
				if (!fall.done) {
					fall.tick();
					if (fall.done) {
						yard.later(3, () -> then.accept(fall));
					} else if (fall.hung == 20) {
						yard.check(ropes(yard).size() == 1 && !ropes(yard).getFirst().shouldBeSaved(), "верёвки не видно или она осталась бы в мире");
					}
				}
			});
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 700, batch = "slaviki_worn3")
	public void harnessLowersYou(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		double usual = yard.target.getAttributeValue(Attributes.GRAVITY);
		yard.later(70, () -> {
			yard.target.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Harness.ITEM));
			HEARD.clear();
			drop(yard, fall -> {
				yard.check(fall.hung > 0, "верёвка не поймала");
				yard.check(yard.target.getHealth() == yard.target.getMaxHealth(), "ударился: " + yard.target.getHealth());
				yard.check(fall.ticks > 60 && fall.ticks < 200, "спускался " + fall.ticks + " тиков");
				yard.check(!Harness.hangs(yard.target) && ropes(yard).isEmpty(), "верёвка осталась");
				yard.check(yard.target.getAttributeValue(Attributes.GRAVITY) == usual, "остался лёгким");
				yard.check(loudest(yard.target) > 13, "щелчка не слышно");
				yard.target.setItemSlot(EquipmentSlot.LEGS, ItemStack.EMPTY);
				drop(yard, hard -> {
					yard.check(yard.target.getHealth() < yard.target.getMaxHealth() || !yard.target.isAlive(), "и без пояса не больно: проверка пустая");
					yard.level.setBlock(yard.o.offset(10, 24, 40), Blocks.AIR.defaultBlockState(), 2);
					yard.end();
					test.succeed();
				});
			});
		});
	}
}
