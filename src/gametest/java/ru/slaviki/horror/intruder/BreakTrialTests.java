package ru.slaviki.horror.intruder;

import java.util.List;
import java.util.Random;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import ru.slaviki.horror.badge.Badges;
import ru.slaviki.horror.night.Night;

/** «Спор», когда кто-то вышел или всё уже кончилось */
public class BreakTrialTests implements FabricGameTest {
	private static void begin(GameTestHelper test, int number, java.util.function.BiConsumer<DoubleTests.Yard, Trial> run) {
		// забытые другими тестами игроки встают в кольцо жетонов, и ручаться за друга некому
		Strangers.leave(test, 0);
		DoubleTests.Yard yard = new DoubleTests.Yard(test, number);
		yard.place(yard.friend, 13, 16, 90);
		yard.third = yard.person(11, 19, 180);
		List<ServerPlayer> everyone = List.of(yard.target, yard.friend, yard.third);
		everyone.forEach(p -> p.getInventory().add(new ItemStack(Badges.BADGE)));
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
			yard.later(45, () -> {
				yard.check(act.arguing(), "спора нет: " + act.state());
				run.accept(yard, act);
			});
		};
		yard.later(20, attempt[0]);
	}

	/** Спор кончился (двойник уходит) - удары по настоящему другу снова должны доходить */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_break_trial1")
	public void friendIsMortalAfterTrialEnds(GameTestHelper test) {
		begin(test, 200, (yard, act) -> {
			Badges.of(yard.level.getServer()).strip(yard.friend);
			yard.later(45, () -> {
				yard.check(act.leaves() && yard.body() != null, "спор не кончился: " + act.state());
				boolean passes = ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(yard.friend,
						yard.level.damageSources().playerAttack(yard.third), 4);
				yard.check(passes, "спор кончен, а настоящий друг всё ещё неуязвим для людей");
				yard.end();
				test.succeed();
			});
		});
	}

	/** Первый зритель вышел, оставшиеся подрались: продолжение не должно целиться в ушедшего */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_break_trial2")
	public void brawlAfterViewerQuitHuntsSomeoneStillHere(GameTestHelper test) {
		begin(test, 201, (yard, act) -> {
			yard.level.getServer().getPlayerList().remove(yard.target);
			yard.later(10, () -> {
				yard.check(act.arguing(), "спор умер: " + act.state());
				for (int i = 0; i < 3; i++) {
					ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(yard.friend, yard.level.damageSources().playerAttack(yard.third), 4);
				}
				yard.later(30, () -> {
					yard.check(yard.body() == null || yard.body().act() != act, "драка не сорвала спор: " + act.state());
					Act next = yard.body() == null ? null : yard.body().act();
					yard.check(next != null && !next.prey().isRemoved(),
							"после драки " + (next == null ? "никого" : next.id + " против вышедшего из игры") + ", охоты на оставшихся нет");
					yard.end();
					test.succeed();
				});
			});
		});
	}
}
