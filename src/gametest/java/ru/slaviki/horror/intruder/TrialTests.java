package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Rotation;
import ru.slaviki.horror.badge.Badges;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.Story;

/** «Спор»: каждый исход вдвоём, втроём и впятером, и уход любого участника */
public class TrialTests implements FabricGameTest {
	private static final int[] SIZES = { 2, 3, 5 };

	private record Scene(DoubleTests.Yard yard, Trial act, List<ServerPlayer> judges) {
		ServerPlayer friend() {
			return yard.friend;
		}

		Intruder body() {
			return yard.body();
		}

		void done() {
			Accusation.reset();
			for (ServerPlayer player : yard.level.players()) {
				Memory.Person person = Memory.of(yard.level).person(player);
				person.crossed = person.erred = -1;
			}
			yard.end();
			yard.test.succeed();
		}

		/** Обвиняют столько, сколько нужно */
		void accuse(net.minecraft.world.entity.LivingEntity who) {
			for (int i = 0; i < Party.votes(judges.size()); i++) {
				Accusation.accuse(judges.get(i), who);
			}
		}
	}

	private static int place = 20;

	@GameTestGenerator
	public Collection<TestFunction> outcomes() {
		List<TestFunction> all = new ArrayList<>();
		// repeat.txt рядом с миром тестов: сколько раз прогнать каждый исход, см. DoubleTests.repeats
		int times = 1;
		try {
			times = Math.max(1, Integer.parseInt(java.nio.file.Files.readString(java.nio.file.Path.of("repeat.txt")).trim()) / 3);
		} catch (java.io.IOException | NumberFormatException e) {
			// обычный прогон
		}
		for (int i = 0; i < SIZES.length * times; i++) {
			int size = SIZES[i % SIZES.length];
			add(all, "blink", size, TrialTests::blink);
			add(all, "right", size, TrialTests::right);
			add(all, "wrong", size, TrialTests::wrong);
			add(all, "silence", size, TrialTests::silence);
			add(all, "snatch", size, TrialTests::snatch);
			add(all, "brawl", size, TrialTests::brawl);
			add(all, "friendquits", size, TrialTests::friendQuits);
			add(all, "nobadge", size, TrialTests::noBadge);
			if (size > 2) {
				add(all, "viewerquits", size, TrialTests::viewerQuits);
			}
			if (size > 3) {
				add(all, "witnessquits", size, TrialTests::witnessQuits);
				add(all, "fewvotes", size, TrialTests::fewVotes);
			}
		}
		return all;
	}

	private static void add(List<TestFunction> all, String name, int size, Consumer<Scene> run) {
		int number = place++;
		all.add(new TestFunction("slaviki_trial_" + number, "trialtests." + name + size + "." + number, EMPTY_STRUCTURE, Rotation.NONE, 900, 0, true, test -> begin(test, number, size, run)));
	}

	private static void begin(GameTestHelper test, int number, int size, Consumer<Scene> run) {
		// манекены упавших тестов остаются в игре, вечером встают в кольцо жетонов, и поручителем оказывается кто-то за тысячу блоков
		var online = test.getLevel().getServer().getPlayerList();
		List.copyOf(online.getPlayers()).forEach(online::remove);
		DoubleTests.Yard yard = new DoubleTests.Yard(test, number);
		yard.place(yard.friend, 13, 16, 90);
		List<ServerPlayer> judges = new ArrayList<>(List.of(yard.target));
		for (int i = 2; i < size; i++) {
			ServerPlayer more = yard.person(9 + i, 19, 180);
			yard.others.add(more);
			judges.add(more);
		}
		List<ServerPlayer> everyone = new ArrayList<>(judges);
		everyone.add(yard.friend);
		everyone.forEach(p -> {
			p.getInventory().add(new ItemStack(Badges.BADGE));
			p.setInvulnerable(false);
		});
		// погибшие в чужих тестах возрождаются новым игроком и остаются на сервере: такой встал бы в кольцо поручителей за тысячи блоков отсюда
		var list = yard.level.getServer().getPlayerList();
		for (ServerPlayer stranger : List.copyOf(list.getPlayers())) {
			if (!everyone.contains(stranger)) {
				System.out.println("[тест] остался чужой игрок " + stranger.blockPosition() + ", убран");
				list.remove(stranger);
			}
		}
		int[] tries = {0};
		Runnable[] attempt = {null};
		attempt[0] = () -> {
			Badges.of(yard.level.getServer()).deal(everyone.stream().map(ServerPlayer::getUUID).toList(), Night.day(yard.level.getDayTime()), new Random(number));
			Trial act = Trial.plan(Stage.of(yard.level, yard.target, null, true));
			String problem = act == null ? "места нет" : Director.of(yard.level.getServer()).enter(act, act.entry(), true);
			if (problem != null) {
				yard.check(++tries[0] < 12, "спор не начался: " + problem);
				yard.later(10, attempt[0]);
				return;
			}
			Scene scene = new Scene(yard, act, judges);
			yard.later(45, () -> {
				yard.check(act.arguing(), "спора нет: " + act.state());
				run.accept(scene);
			});
		};
		yard.later(20, attempt[0]);
	}

	/** Пока глаза закрыты, встал рядом с настоящим; у зрителей был снег; улику видит ровно один */
	private static void blink(Scene s) {
		double far = s.body().distanceTo(s.friend());
		s.yard.check(far > 1 && far < 5, "после снега стоит далеко от настоящего: " + far);
		s.yard.check(s.friend().getUUID().equals(s.body().mimic()), "лицо не то");
		int[] most = {0};
		s.yard.each(() -> {
			int see = 0;
			for (ServerPlayer judge : s.judges) {
				judge.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, s.friend().getEyePosition());
				see += Veils.has(judge, Veils.Kind.NAMELESS, s.friend()) || Veils.has(judge, Veils.Kind.PALE, s.friend()) ? 1 : 0;
			}
			most[0] = Math.max(most[0], see);
		});
		s.yard.later(700, () -> {
			s.yard.check(s.act.clues() > 0 && s.act.clues() <= 2 && most[0] == 1, "улик " + s.act.clues() + ", видели сразу " + most[0]);
			s.yard.check(Veils.count(s.friend()) == 0, "настоящему что-то показали");
			s.done();
		});
	}

	private static void right(Scene s) {
		s.accuse(s.body());
		s.yard.check(s.body().mimic() == null && s.act.leaves(), "верно обвинили, а он в лице: " + s.act.state());
		s.yard.check(!Crossed.is(s.friend()), "вычеркнули невиновного");
		s.yard.later(3, () -> {
			s.yard.check(!s.yard.level.getEntitiesOfClass(ItemEntity.class, s.yard.target.getBoundingBox().inflate(12), e -> e.getItem().is(Badges.SCRAP)).isEmpty(), "нет лоскута");
			s.yard.check(Memory.of(s.yard.level).evening(s.yard.level) == Evening.WATCH, "после разоблачения не притих");
			s.done();
		});
	}

	private static void wrong(Scene s) {
		Memory.of(s.yard.level).person(s.friend()).truth = -10;
		s.accuse(s.friend());
		s.yard.check(Crossed.is(s.friend()) && Crossed.sees(s.yard.level, s.friend()), "не вычеркнут");
		s.yard.check(s.act.leaves() && s.friend().getUUID().equals(s.body().mimic()), "двойник не ушёл в лице");
		for (ServerPlayer judge : s.judges) {
			s.yard.check(Veils.has(judge, Veils.Kind.NAMELESS, s.friend()), "имя видно");
		}
		s.yard.check(Veils.has(s.friend(), Veils.Kind.TRUE, s.body()), "вычеркнутый не видит правды");
		s.yard.check(Crossed.erred(s.judges.getFirst()), "ошибка ничего не стоила");
		// еда чужого не считается, еда обвинителя возвращает имя
		s.yard.check(!Crossed.feed(s.judges.getFirst(), s.friend(), new ItemStack(Items.STONE)), "накормили камнем");
		s.yard.check(Crossed.feed(s.judges.getFirst(), s.friend(), new ItemStack(Items.BREAD)) && !Crossed.is(s.friend()), "еда не вернула имя");
		s.yard.check(!Veils.has(s.judges.getFirst(), Veils.Kind.NAMELESS, s.friend()), "имя не вернулось");
		s.done();
	}

	private static void silence(Scene s) {
		s.act.limit = 40;
		s.yard.later(80, () -> {
			s.yard.check(s.act.leaves() && s.body() != null && s.body().mimic() != null, "время вышло, а он тут: " + s.act.state());
			s.yard.level.setDayTime(18000 + 24000);
			s.yard.check(Story.of(s.yard.level).view(s.yard.level).getBoolean("Extra"), "в журнале пусто");
			s.done();
		});
	}

	/** Все ушли с настоящим, один остался с чужим */
	private static void snatch(Scene s) {
		boolean[] seen = {false};
		ServerPlayer left = s.yard.target;
		left.setHealth(20);
		s.yard.each(() -> {
			s.yard.place(s.friend(), 10, 44, 0);
			for (int i = 1; i < s.judges.size(); i++) {
				s.yard.place(s.judges.get(i), 8 + i, 44, 0);
			}
			seen[0] |= s.body() != null && s.body().mimic() == null;
		});
		s.yard.later(260, () -> {
			s.yard.check(seen[0], "остались вдвоём, а он всё стоит: " + s.act.state());
			s.done();
		});
	}

	private static void brawl(Scene s) {
		ServerPlayer who = s.judges.getFirst();
		var blow = s.yard.level.damageSources().playerAttack(who);
		s.body().hurt(blow, 4);
		s.yard.check(!hits(s, blow), "друга ранили");
		s.yard.later(15, () -> {
			s.yard.check(s.act.arguing() && s.body().mimic() != null, "сорвалось с двух ударов");
			hits(s, blow);
			s.yard.later(14, () -> {
				s.yard.check(s.body() == null || s.body().mimic() == null, "третий удар стерпел: " + s.act.state());
				s.yard.check(Memory.of(s.yard.level).evening(s.yard.level) == Evening.HUNT, "после драки не охотится");
				s.done();
			});
		});
	}

	/** Манекен ещё под защитой появления, поэтому спрашиваем само событие урона: false - удар прошёл мимо здоровья */
	private static boolean hits(Scene s, net.minecraft.world.damagesource.DamageSource blow) {
		return net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(s.friend(), blow, 4);
	}

	private static void friendQuits(Scene s) {
		s.yard.level.getServer().getPlayerList().remove(s.friend());
		s.yard.later(4, () -> {
			s.yard.check(s.act.leaves(), "изображает того, кто вышел");
			s.judges.forEach(p -> s.yard.check(Veils.count(p) == 0, "остались видения"));
			s.done();
		});
	}

	/** Проверить больше нечем - не тянет, а ошибается и уходит */
	private static void noBadge(Scene s) {
		Badges.of(s.yard.level.getServer()).strip(s.friend());
		s.yard.later(45, () -> {
			s.yard.check(s.act.leaves(), "спор без проверок продолжается");
			s.done();
		});
	}

	private static void viewerQuits(Scene s) {
		s.yard.level.getServer().getPlayerList().remove(s.yard.target);
		s.yard.later(30, () -> {
			// кольцо сомкнулось, знак теперь знает другой: спор идёт дальше
			s.yard.check(s.act.arguing(), "без первого зрителя спор умер: " + s.act.state());
			s.done();
		});
	}

	private static void witnessQuits(Scene s) {
		Accusation.accuse(s.judges.get(0), s.friend());
		s.yard.check(Accusation.running() && !Crossed.is(s.friend()), "голосование не началось");
		s.yard.check(Veils.has(s.judges.get(1), Veils.Kind.ACCUSED, s.friend()), "не видно, кого обвиняют");
		s.yard.level.getServer().getPlayerList().remove(s.judges.get(2));
		s.yard.later(3, () -> {
			s.yard.check(!Accusation.running() && !Crossed.is(s.friend()) && !Crossed.erred(s.judges.get(0)), "голосование пережило уход свидетеля");
			s.done();
		});
	}

	private static void fewVotes(Scene s) {
		Accusation.accuse(s.judges.get(0), s.body());
		Accusation.accuse(s.judges.get(0), s.body());
		Accusation.accuse(s.friend(), s.body());
		s.yard.check(Accusation.running() && s.body().mimic() != null, "хватило одного голоса");
		s.yard.later(Accusation.WAIT + 5, () -> {
			s.yard.check(!Accusation.running() && !Crossed.erred(s.judges.get(0)), "голосование не кончилось");
			s.yard.check(s.act.arguing(), "спор не продолжился");
			s.done();
		});
	}
}
