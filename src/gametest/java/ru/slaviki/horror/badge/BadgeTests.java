package ru.slaviki.horror.badge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.IntruderInit;
import ru.slaviki.horror.night.Night;

/** Жетоны: кольцо на любое число людей, тайна своего знака, чужой знак у двойника */
public class BadgeTests implements FabricGameTest {
	@SuppressWarnings("removal")
	private static List<ServerPlayer> people(GameTestHelper test, int count) {
		List<ServerPlayer> all = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			ServerPlayer player = test.makeMockServerPlayerInLevel();
			player.setGameMode(GameType.SURVIVAL);
			player.getInventory().add(new ItemStack(Badges.BADGE));
			all.add(player);
		}
		return all;
	}

	private static void leave(List<ServerPlayer> all) {
		all.forEach(p -> p.server.getPlayerList().remove(p));
	}

	private static Badges dealt(GameTestHelper test, List<ServerPlayer> all, int seed) {
		Badges badges = new Badges();
		badges.deal(all.stream().map(ServerPlayer::getUUID).toList(), Night.day(test.getLevel().getDayTime()), new Random(seed));
		return badges;
	}

	private static Intruder twin(GameTestHelper test, ServerPlayer of) {
		Intruder body = IntruderInit.TYPE.create(test.getLevel());
		body.disguise(of);
		return body;
	}

	/** От одного до пяти: каждый ручается ровно за одного, за каждого ручается ровно один, за себя никто */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_badge1")
	public void ringHoldsEveryone(GameTestHelper test) {
		for (int size = 1; size <= 5; size++) {
			List<ServerPlayer> all = people(test, size);
			for (int seed = 0; seed < 20; seed++) {
				Badges badges = dealt(test, all, seed);
				Set<UUID> wards = new HashSet<>();
				Set<Integer> pictures = new HashSet<>();
				for (ServerPlayer player : all) {
					ServerPlayer ward = badges.ward(player);
					test.assertTrue(size > 1 ? ward != null && ward != player && badges.guarantor(ward) == player : ward == null, "кольцо из " + size + " порвано");
					if (ward != null) {
						wards.add(ward.getUUID());
					}
					pictures.add(Sign.of(badges.sign(player.getUUID())).picture());
				}
				test.assertTrue(wards.size() == (size > 1 ? size : 0) && pictures.size() == size, "знаки или подопечные повторились");
			}
			leave(all);
		}
		test.succeed();
	}

	/** Что бы человек ни проверил, своего настоящего знака он не получит */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_badge2")
	public void ownSignStaysSecret(GameTestHelper test) {
		for (int size = 2; size <= 5; size++) {
			List<ServerPlayer> all = people(test, size);
			for (int seed = 0; seed < 40; seed++) {
				Badges badges = dealt(test, all, seed);
				if (seed % 2 == 0) {
					badges.leak(all.get(seed % size).getUUID());
				}
				for (ServerPlayer viewer : all) {
					String me = viewer.getScoreboardName();
					int secret = badges.sign(viewer.getUUID());
					Look own = badges.own(viewer);
					test.assertTrue(own.sign() == badges.sign(badges.ward(viewer).getUUID()) && own.sign() != secret, "на своём жетоне не тот знак");
					// своего двойника тоже можно проверить: и он не должен проговориться
					Look twin = badges.check(viewer, twin(test, viewer));
					test.assertTrue(twin.name().equals(me) && twin.sign() != secret, "двойник показал хозяину его знак");
				}
			}
			leave(all);
		}
		test.succeed();
	}

	/** У настоящего знак верный, у двойника нет. Раскрытый жетон ничего не доказывает. */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_badge3")
	public void doubleShowsWrongSign(GameTestHelper test) {
		List<ServerPlayer> all = people(test, 3);
		int near = 0;
		for (int seed = 0; seed < 60; seed++) {
			Badges badges = dealt(test, all, seed);
			ServerPlayer friend = all.get(seed % 3), viewer = badges.guarantor(friend);
			int right = badges.sign(friend.getUUID());
			Intruder twin = twin(test, friend);
			Look shown = badges.check(viewer, twin);
			test.assertTrue(badges.check(viewer, friend).sign() == right, "у настоящего чужой знак");
			test.assertTrue(shown.sign() != right && shown.sign() != Look.NONE, "двойник показал верный знак");
			test.assertTrue(badges.check(viewer, twin).equals(shown), "двойник путается в показаниях");
			near += Sign.of(shown.sign()).picture() == Sign.of(right).picture() ? 1 : 0;
			badges.leak(friend.getUUID());
			test.assertTrue(badges.check(viewer, twin).sign() == right && !badges.proves(friend), "раскрытый жетон всё ещё доказывает");
		}
		test.assertTrue(near > 12 && near < 45, "зарубками сбивает слишком редко или часто: " + near);
		leave(all);
		test.succeed();
	}

	/** Пойманный остался без жетона, и новый до рассвета ничего не доказывает. Вышедшего кольцо пропускает, мир всё помнит. */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_badge4")
	public void strippedAndGone(GameTestHelper test) {
		List<ServerPlayer> all = people(test, 3);
		all.forEach(p -> p.moveTo(all.getFirst().position()));
		Badges badges = dealt(test, all, 5);
		ServerPlayer caught = all.get(1), knows = badges.guarantor(caught);
		test.assertTrue(badges.proves(caught), "целый жетон не доказывает");
		badges.strip(caught);
		test.assertTrue(!Badges.has(caught), "жетон остался в сумке");
		caught.getInventory().add(new ItemStack(Badges.BADGE));
		test.assertTrue(badges.check(knows, caught).sign() == Look.NONE && badges.check(knows, twin(test, caught)).sign() == Look.NONE && !badges.proves(caught), "запасной жетон вернул право");
		Badges again = Badges.load(badges.save(new CompoundTag(), test.getLevel().registryAccess()), test.getLevel().registryAccess());
		for (ServerPlayer player : all) {
			test.assertTrue(again.sign(player.getUUID()).equals(badges.sign(player.getUUID())) && again.ward(player) == badges.ward(player) && again.stripped(player) == badges.stripped(player), "после перезапуска всё иначе");
		}
		ServerPlayer gone = badges.ward(caught), last = badges.guarantor(caught);
		test.getLevel().getServer().getPlayerList().remove(gone);
		test.assertTrue(badges.ward(caught) == last && badges.guarantor(last) == caught, "кольцо не сомкнулось за вышедшим");
		leave(List.of(caught, last));
		test.succeed();
	}
}
