package ru.slaviki.horror.intruder;

import java.util.function.ToDoubleFunction;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Voices;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.intruder.path.Reach;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.track.Tracks;
import ru.slaviki.horror.voice.Radios;
import ru.slaviki.horror.voice.Speech;

/**
 * Попутчик. Друг отошёл и пропал из виду, а потом вернулся первым и пошёл рядом. Настоящий всё это время жив и где-то ходит.
 * Держится как живой: по шагу, расстоянию и привычкам того, кого изображает. Понимает, что ему говорят, голосом или в чате.
 * Пришёл не просто так ({@link Ruse}): увести одного от остальных или туда, где темно, дождаться, пока поверят, и ударить в спину.
 */
public final class DoubleAct extends Act {
	public static final String ID = "double";
	/** Скорость человека: шаг и бег. Быстрее них под чужим лицом он не ходит, это его выдало бы */
	static final double PACE = .99, SPRINT = 1.13;
	/** Столько друга не видели, прежде чем его можно подменить */
	static final int LOST = 20 * 5;
	private static final int REST = 36000;

	private enum Part { COMES, WALKS, LEADS, WAITS, CREEPS, BACKS, MEETS, TURNS }
	private enum TowerStep { NONE, TO_FOOT, PAUSE_FOOT, CLIMB, AT_HATCH, DONE }
	private static final String[] TOWER_FOOT_INTENTS = {"hello", "me", "here"};
	private static final String[] TOWER_HATCH_INTENTS = {"me", "here", "tower"};
	/** Через столько тиков после общей остановки звучит лишний шаг. И сколько раз за сцену */
	private static final int LATE = 16, STEPS = 3;

	private final Tells tells = new Tells(this);
	/** Тесты подставляют свой замысел */
	Ruse ruse;
	private final ServerPlayer friend;
	private final List<Vec3> from;
	private final Vec3 near;
	private final BlockPos towerHatch;
	private final List<BlockPos> towerSteps;
	private Part part = Part.COMES;
	private TowerStep towerStep = TowerStep.NONE;
	private int towerWait, aloftPause = -1;
	private boolean hatchAjar, aloftPreSpoke, aloftHatchSpoke;
	private boolean chestRolled, chestOpened, chestDropped;
	private BlockPos chest;
	private Vec3 chestStand;
	private int chestTick;
	private ItemStack chestItem = ItemStack.EMPTY;
	private int away, astray, total, hits, still, strode, told, wary, coy, noticed, lost, legs, refusals, side = 1, answer = -1;
	/** Когда позовёт за собой */
	int leadsAt;
	private boolean crouched, moving, missed;
	/** В этот раз отвечает на приседание через три секунды: живой так не тормозит */
	private final boolean slow = random.nextInt(5) < 2;
	/** За ним не остаётся следов: тогда улика - одна цепочка на двоих, и лишнего шага нет */
	private boolean dry;
	private Vec3 goal, facing;
	/** Последнее место, откуда человека ещё было видно */
	private Vec3 post;

	private DoubleAct(Stage s, ServerPlayer friend, List<Vec3> from, Vec3 near, BlockPos towerHatch, List<BlockPos> towerSteps) {
		super(ID, s.level(), s.target());
		this.friend = friend;
		this.from = from;
		this.near = near;
		this.towerHatch = towerHatch;
		this.towerSteps = towerSteps;
		boolean attacks = Memory.of(level).phase(level) > 1 && !Memory.of(level).peaceful(level);
		int company = (int) level.players().stream().filter(p -> p != target && p != friend && Party.plays(p) && p.distanceTo(target) < 20).count();
		ruse = new Ruse(Ruse.choose(attacks, company, level.getMaxLocalRawBrightness(target.blockPosition().above()), s.inside()), s.person().sharp);
	}

/**
	 * Для сюжета: пойти сейчас за этим человеком в облике того, кого он потерял из виду, и не оставлять следов.
	 * true - вышел. false - некого изображать, негде выйти незаметно или он занят: спросить позже.
	 */
	public static boolean dry(ServerPlayer behind) {
		Director director = Director.current();
		if (director == null || behind.level() != director.level() || !Party.plays(behind) || !director.free()) {
			return false;
		}
		DoubleAct act = plan(Stage.of(director.level(), behind, director.home(behind), false));
		if (act == null) {
			return false;
		}
		act.dry = true;
		return director.start(act) == null;
	}

	/**
	 * Кого можно подменить: жив, недалеко, но цель его уже не видит и видеть отсюда не может.
	 * Из нескольких берёт замыкающего: он и должен показаться сзади, поэтому на него не оборачиваются.
	 */
	static ServerPlayer friend(Stage s) {
		ServerPlayer best = null;
		double most = Double.NEGATIVE_INFINITY;
		for (ServerPlayer player : s.friends(400)) {
			if (!Party.plays(player) || player.distanceTo(s.target()) < 14 || Sight.clear(s.level(), s.target().getEyePosition(), player.getEyePosition())) {
				continue;
			}
			if (s.force() || Habits.unseen(s.target(), player) >= LOST && Habits.known(s.level(), player)) {
				// из нескольких - замыкающий: он и должен показаться сзади
				double behind = s.target().position().subtract(player.position()).dot(s.person().heading(s.target()));
				if (behind > most) {
					most = behind;
					best = player;
				}
			}
		}
		return best;
	}

	static double weight(Stage s) {
		if (s.light() > .5f && !(s.underground() && !s.level().canSeeSky(s.target().blockPosition())) || s.inside() && !s.friends(12).isEmpty()) {
			return 0;
		}
		long ago = s.level().getGameTime() - s.person().shown.getOrDefault(ID, Long.MIN_VALUE / 2);
		return ago > REST && friend(s) != null ? s.inside() ? 1.2 : 1.6 : 0;
	}

	static DoubleAct plan(Stage s) {
		ServerPlayer friend = friend(s);
		if (friend == null) {
			return null;
		}
		ServerPlayer target = s.target();
		Vec3 lost = Habits.lost(target, friend);
		if (StairsAct.tower(s) || Stage.aloft(s.level(), target.blockPosition())) {
			StairsAct stairs = StairsAct.plan(s);
			if (stairs != null) {
				Vec3 foot = Vec3.atBottomCenterOf(stairs.steps().getFirst());
				boolean daytime = s.light() > .5f;
				Guise.Way way = Guise.way(s, foot);
				List<Vec3> doors = way == null ? List.of() : way.doors().stream().filter(d -> d.y <= stairs.hatch().getY() - 3).toList();
				if (doors.isEmpty()) {
					List<Vec3> around = new ArrayList<>();
					for (int i = 0; i < 4; i++) {
						Vec3 door = Stage.spot(s.level(), foot, 12, 26, p -> p.y > stairs.hatch().getY() - 3
								|| daytime && s.level().canSeeSky(BlockPos.containing(p))
								|| Sight.anyoneSees(s.level(), p)
								|| around.stream().anyMatch(other -> other.distanceTo(p) < 4) ? 0 : 1 + s.random().nextDouble());
						if (door != null) {
							around.add(door);
						}
					}
					doors = around;
				}
				if (!doors.isEmpty()) {
					return new DoubleAct(s, friend, doors, foot, stairs.hatch(), stairs.steps());
				}
			}
		}
		// выходит оттуда, куда ушёл настоящий: там его и ждут. И только оттуда, откуда правда можно дойти
		Guise.Way way = Guise.way(s, lost == null || lost.distanceTo(target.position()) < 6 ? friend.position() : lost);
		return way == null ? null : new DoubleAct(s, friend, way.doors(), way.near(), null, null);
	}

	/** Сейчас ведёт за собой */
	boolean calls() {
		return part == Part.LEADS || part == Part.WAITS;
	}

	/** Улика уже была: шаг, дверь, сундук или одна цепочка следов на двоих */
	private boolean gaveAway() {
		return told > 0 || tells.shutTwice() || tells.rummaged() || dry && Tracks.readable(level, me.blockPosition());
	}

	/** Сколько раз выдал себя лишним шагом */
	int told() {
		return told;
	}

	/** Для тестов */
	Tells tells() {
		return tells;
	}

	/** Для журнала и тестов: на какой он ступени */
	String state() {
		return part + " " + at + ", всего " + total + ", этапов " + legs + ", отказов " + refusals + ", зовёт в " + leadsAt + ", " + ruse + (leaves() ? ", уходит" : "") + (failed() ? ", сорвалось" : "");
	}

	@Override
	public Vec3 stage() {
		return near;
	}

	@Override
	public Vec3 entry() {
		return from.getFirst();
	}

	@Override
	public java.util.List<Vec3> entries() {
		return from;
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	public void begin(Intruder body) {
		super.begin(body);
		me.disguise(friend);
		me.steps(Intruder.Steps.PLAYER);
		// встаёт с той стороны, с которой обычно держится настоящий
		side = Math.abs(manner().flank) > .12f ? manner().flank > 0 ? 1 : -1 : random.nextBoolean() ? 1 : -1;
		missed = Habits.unseen(target, friend) > 20 * 40;
		leadsAt = 20 * (15 + random.nextInt(16)) + ruse.patience();
		me.traceless = dry;
		if (towerSteps != null && towerHatch != null && me.getY() <= towerHatch.getY() - 3) {
			towerStep = TowerStep.TO_FOOT;
		}
	}

	@Override
	protected void undo() {
		closeChest();
		if (hatchAjar && towerHatch != null) {
			HatchBlock.setAjar(level, towerHatch, false);
			hatchAjar = false;
		}
	}

	@Override
	protected void run() {
		total++;
		if (part == Part.TURNS) {
			turns();
			return;
		}
		ServerPlayer real = level.getServer().getPlayerList().getPlayer(friend.getUUID());      // после смерти это уже другой объект
		if (part == Part.MEETS) {
			met(real);
			return;
		}
		if (total % 5 == 0 && meets(real)) {
			meeting(real);
			return;
		}
		if (total > 20 * 240 || Night.daylight(level.getDayTime()) > .6f && level.canSeeSky(me.blockPosition())
				&& (total > 20 * 10 || !Sight.anyoneSees(level, me.position()))) {
			ends(total > 20 * 240 ? "вышло время" : "дневной свет");
			slip();
			return;
		}
		Senses.Trace trace = me.senses().of(target);
		Vec3 known = trace.where;
		if (part == Part.BACKS) {
			backs(known);
			return;
		}
		if (doubted(trace.visible)) {
			caught("попятились");
			return;
		}
		if (part == Part.CREEPS) {
			creeps(trace.visible);
			return;
		}
		judges(trace.visible);
		if (ruse.blown()) {
			// не ссорится и не сбрасывает лицо: пятится, как обиженный, и пропадает
			foiled("не поверили словам");
			Memory.of(level).person(target).sharper();
			scared(.3f);
			part = Part.BACKS;
			next();
			return;
		}
		oneMore(trace.visible);
		if (calls() && known != null && level.getGameTime() - trace.when > 20 * 5) {
			// позвал, а человек ушёл своей дорогой: догоняет, как догнал бы друг, и только потом отстаёт
			if (++refusals > 2) {
				ends("не пошли");
				slip();
				return;
			}
			part = Part.WALKS;
			leadsAt = total + 20 * 10;
			next();
			trace.when = level.getGameTime() - 20 * 5;
		}
		boolean onTower = towerStep != TowerStep.NONE && towerStep != TowerStep.DONE;
		if (known == null && !onTower || !onTower && level.getGameTime() - trace.when > 20 * 18
				|| onTower && target.position().distanceTo(Vec3.atCenterOf(towerHatch)) > 28) {
			ends("потерял человека" + (refusals > 0 ? ", когда звал" : part == Part.COMES ? " по дороге" : ""));
			slip();      // потерял человека: по координатам за ним не пойдёт
			return;
		}
		if (part == Part.COMES && onTower) {
			towerApproach(known != null ? known : Vec3.atCenterOf(towerHatch).add(0, 1.2, 0));
			return;
		}
		if ((part == Part.WALKS || part == Part.COMES && me.position().distanceTo(known) < 14) && tells.tick()) {
			return;       // привычка сильнее роли
		}
		if (part == Part.COMES || part == Part.WALKS) {
			// стоит в паре шагов спиной к месту: пока не взглянул туда, не решает, что человек ушёл
			boolean unchecked = !trace.visible && me.position().distanceTo(known) < 3.5
					&& me.gaze().dot(known.add(0, 1, 0).subtract(me.eyes()).normalize()) <= .8;
			known = unchecked ? known : trail(trace);
		}
		if (!onTower && (part == Part.WALKS || calls()) && converses(known)) {
			return;
		}
		if ((part == Part.WALKS || part == Part.WAITS) && rummageTick(known)) {
			return;
		}
		switch (part) {
			case COMES -> {
				if (aloftPreTick(known)) {
					return;
				}
				if (arriveSoft(known, me.position().distanceTo(known) > 9 ? SPRINT : PACE, gap() + 1)) {
					part = Part.WALKS;
					next();
					if (missed) {
						// его давно не видели: окликает, подойдя. Больше сам не заговаривает, только отвечает
						Voices.Bank.get().play(level, friend.getUUID(), EnumSet.of(Voices.Mood.CALL), me.eyes(), target, .8f);
					}
				} else if (at > 20 * 40) {
					fail();
				}
				if (me.position().distanceTo(known) < 12) {
					me.look(known.add(0, 1.5, 0), 14);      // подходит и смотрит на того, к кому идёт
				}
				hop();
			}
			case WALKS -> {
				if (strikesNow(trace.visible)) {
					part = Part.CREEPS;
					next();
					return;
				}
				walks(known, trace.visible);
			}
			case LEADS -> leads(known);
			default -> waits(known);
		}
	}

	/** Если цель на вышке и есть лестница с люком: сначала подаёт голос снизу, ждёт 2.5–4 с, потом поднимается к люку */
	private void towerApproach(Vec3 known) {
		Vec3 foot = Vec3.atBottomCenterOf(towerSteps.getFirst());
		Vec3 top = Vec3.atBottomCenterOf(towerSteps.getLast());
		Vec3 hatchCenter = Vec3.atCenterOf(towerHatch);
		switch (towerStep) {
			case TO_FOOT -> {
				if (arriveSoft(foot, me.position().distanceTo(foot) > 10 ? SPRINT : PACE, 1.4)) {
					me.getNavigation().stop();
					towerWait = 50 + random.nextInt(31);
					speakTowerFoot();
					missed = false;
					towerStep = TowerStep.PAUSE_FOOT;
					next();
				} else if (at > 20 * 40) {
					towerStep = TowerStep.DONE;
					fail();
				}
				if (me.position().distanceTo(foot) < 12) {
					me.look(hatchCenter, 14);
				}
				hop();
			}
			case PAUSE_FOOT -> {
				me.getNavigation().stop();
				me.turnTo(hatchCenter, 12);
				me.look(hatchCenter, 14);
				if (at >= towerWait) {
					level.playSound(null, towerHatch, StoryInit.MAST, SoundSource.BLOCKS, .55f, .95f + random.nextFloat() * .1f);
					towerStep = TowerStep.CLIMB;
					next();
				}
			}
			case CLIMB -> {
				if (StairsAct.walk(me, towerSteps, true, PACE, at)) {
					towerStep = TowerStep.AT_HATCH;
					next();
				} else if (at > 600) {
					towerStep = TowerStep.DONE;
					fail();
				}
			}
			case AT_HATCH -> {
				hold(top);
				me.turnTo(hatchCenter, 14);
				me.look(hatchCenter, 16);
				if (at == 1) {
					String intent = TOWER_HATCH_INTENTS[random.nextInt(TOWER_HATCH_INTENTS.length)];
					Voices.Bank.get().playIntent(level, friend.getUUID(), target, me.eyes(), .95f, false, intent);
				} else if (at == 18) {
					me.swing(InteractionHand.MAIN_HAND);
					sound(IntruderSounds.KNOCK_WOOD, hatchCenter, .9f, .95f);
				} else if (at == 30) {
					HatchBlock.setAjar(level, towerHatch, true);
					hatchAjar = true;
				} else if (at == 52 && level.getBlockState(towerHatch).getBlock() instanceof HatchBlock
						&& level.getBlockState(towerHatch).getValue(HatchBlock.OPEN)) {
					HatchBlock.setAjar(level, towerHatch, false);
					hatchAjar = false;
					towerStep = TowerStep.DONE;
					part = Part.WALKS;
					next();
				} else if (at >= 85) {
					HatchBlock.setAjar(level, towerHatch, false);
					hatchAjar = false;
					towerStep = TowerStep.DONE;
					post = top;
					part = Part.WAITS;
					next();
				}
			}
			default -> towerStep = TowerStep.DONE;
		}
	}

	/** Цель на вышке, но лестница/дом не отсканированы: всё равно окликает снизу и выдерживает паузу перед подъёмом */
	private boolean aloftPreTick(Vec3 known) {
		if (!aloftPreSpoke && Stage.aloft(level, target.blockPosition()) && target.getY() - me.getY() > 5 && me.position().distanceTo(known) < 22) {
			aloftPreSpoke = true;
			aloftPause = 50 + random.nextInt(31);
			missed = false;
			me.getNavigation().stop();
			speakTowerFoot();
			return true;
		}
		if (aloftPause > 0) {
			aloftPause--;
			me.getNavigation().stop();
			me.turnTo(known, 12);
			me.look(known.add(0, 1.5, 0), 14);
			return true;
		}
		if (aloftPreSpoke && !aloftHatchSpoke && Math.abs(target.getY() - me.getY()) <= 4 && me.position().distanceTo(known) < 8) {
			aloftHatchSpoke = true;
			String intent = TOWER_HATCH_INTENTS[random.nextInt(TOWER_HATCH_INTENTS.length)];
			Voices.Bank.get().playIntent(level, friend.getUUID(), target, me.eyes(), .95f, false, intent);
		}
		return false;
	}

	private void speakTowerFoot() {
		String intent = TOWER_FOOT_INTENTS[random.nextInt(TOWER_FOOT_INTENTS.length)];
		boolean farUp = target.getY() - me.getY() > 6 || me.distanceTo(target) > 14;
		if (farUp && Radios.listens(target)) {
			int len = Voices.Bank.get().playIntent(level, friend.getUUID(), target, me.eyes(), .85f, true, intent);
			if (len > 0) {
				return;
			}
		}
		Voices.Bank.get().playIntent(level, friend.getUUID(), target, me.eyes(), .95f, false, intent);
	}

	/** Раз за сцену (~35%) подходит к сундуку/бочке рядом, открывает, слишком долго смотрит внутрь и иногда оставляет мелочь */
	private boolean rummageTick(Vec3 known) {
		if (chest == null) {
			if (!chestRolled && total > 20 * 4 && total % 40 == 0) {
				BlockPos box = Bait.findContainer(level, me.blockPosition(), 6, 2);
				if (box != null) {
					chestRolled = true;
					Vec3 stand = Bait.beside(level, box, me.position());
					if (stand != null && random.nextFloat() < .35f) {
						chest = box;
						chestStand = stand;
						chestTick = 0;
						chestOpened = false;
						chestDropped = false;
						chestItem = ItemStack.EMPTY;
					}
				}
			}
			return false;
		}
		if (!Bait.isContainer(level, chest) || chestTick > 160) {
			closeChest();
			return false;
		}
		Vec3 box = Vec3.atCenterOf(chest);
		chestTick++;
		if (!chestOpened) {
			if (arriveSoft(chestStand, PACE, 1.1) || chestTick > 40 && me.position().distanceTo(box) < 2.2) {
				me.getNavigation().stop();
				Bait.lid(level, chest, true);
				chestOpened = true;
				chestTick = 0;
			}
			me.look(box, 12);
			return true;
		}
		me.getNavigation().stop();
		me.turnTo(box, 10);
		me.look(box, 8);
		me.bend(.35f);
		if (chestTick == 20) {
			chestItem = level.getBlockEntity(chest) instanceof Container c ? Bait.sampleBait(c, random) : Bait.fallbackBait(random);
			me.setItemInHand(InteractionHand.MAIN_HAND, chestItem.copyWithCount(1));
			me.swing(InteractionHand.MAIN_HAND);
			Tells.rummage(me, chest);
		} else if (chestTick == 42) {
			tells.markRummaged();
			if (random.nextFloat() < .6f) {
				Bait.dropBait(level, me.position().add(0, .6, 0), chestItem, known);
				me.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				chestDropped = true;
			}
		} else if (chestTick >= 56) {
			closeChest();
			if (random.nextBoolean()) {
				slip();
			} else {
				lead(known);
			}
		}
		return true;
	}

	private void closeChest() {
		if (chest != null) {
			if (!chestDropped && !chestItem.isEmpty()) {
				Bait.dropBait(level, Vec3.atCenterOf(chest).add(0, .5, 0), chestItem, target.position());
			}
			if (chestOpened) {
				Bait.lid(level, chest, false);
			}
		}
		if (chestOpened || !chestItem.isEmpty()) {
			me.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			me.bend(0);
		}
		chest = null;
		chestStand = null;
		chestOpened = false;
		chestDropped = false;
		chestItem = ItemStack.EMPTY;
		chestTick = 0;
	}

	private double gap() {
		return Math.clamp(manner().gap, 2.6f, 4.6f) + (total < closerTo ? -.6 : ruse.shy());
	}

	private Habits.Manner manner() {
		return Memory.of(level).person(friend).manner;
	}

	private boolean chance(float perMinute) {
		return random.nextFloat() * 1200 < perMinute;
	}

	/** Идёт рядом, чуть сзади и сбоку. Человек встал - встаёт и он. */
	private void walks(Vec3 known, boolean sees) {
		Vec3 pace = sees ? target.getKnownMovement().multiply(1, 0, 1) : Vec3.ZERO;
		boolean goes = pace.lengthSqr() > .0025;
		double far = me.position().distanceTo(known);
		if (goes) {
			Vec3 way = pace.normalize();
			goal = known.add(way.scale(1.2)).add(new Vec3(-way.z, 0, way.x).scale(side * gap() * .75)).subtract(way.scale(gap() * .6));
		} else if (far > gap() + 2.2 || goal == null || !me.senses().sees(target)) {
			goal = known;
		}
		moving = goes ? me.position().distanceTo(goal) > .8 : far > gap() + (moving ? 0 : 2.2);
		boolean blind = !sees && level.getGameTime() - me.senses().of(target).when > 20;
		if (blind) {
			// не видит - подходит вплотную к месту, где тот был: стоять в шести шагах и озираться друг бы не стал
			goal = known;
			moving = far > 1.6;
		}
		if (!moving && !roofed(me.blockPosition()) && roofed(BlockPos.containing(known))) {
			// друг под крышей, а он на улице: на пороге не топчется, заходит
			goal = known;
			moving = true;
		}
		if (total > leadsAt && ruse.waits() && delays < 3) {
			delays++;
			leadsAt = total + 20 * 8;      // только что усомнились вслух: сейчас звать - выдать себя
		}
		if (total > leadsAt && sees) {
			// пора звать, а человек на него не смотрит: обгоняет и встаёт перед глазами, как сделал бы любой
			goal = known.add(target.getViewVector(1).multiply(1, 0, 1).normalize().scale(goes ? 5 : 3.4));
			moving = me.position().distanceTo(goal) > 1.2;
		}
		if (astray > 0) {
			astray--;
			moving = false;
		}
		if (moving) {
			// под рукой ровной клетки может не быть: тогда просто к человеку
			double speed = far > gap() + 4 || target.isSprinting() || far > gap() + 1.5 && manner().runs > .5f ? SPRINT : PACE;
			if (at % 8 == 0 && me.onGround() && !me.go(goal, speed) && !me.go(known, speed) && !me.approach(known, speed)) {
				astray = 12;      // послышалось там, куда не пройти: осматривается, но не замирает столбом
			}
			hop();
			if (at % 60 < 14 || blind) {
				me.look(known.add(0, 1.5, 0), 11);
			} else {
				me.look(null, 11);
			}
		} else {
			me.getNavigation().stop();
			idles(known);
		}
		copies(sees);
		if (total > leadsAt && me.senses().sees(target)) {
			noticed = Sight.looks(target, me.position().add(0, 1.4, 0), 40) ? noticed + 1 : 0;
			if (noticed == 4) {
				me.swing(InteractionHand.MAIN_HAND);      // «пошли»
			}
			if (noticed > 16 || total > leadsAt + 20 * 15) {
				noticed = 0;
				lead(known);
			}
		}
	}

	/** Над головой что-то твёрдое; ветки не крыша */
	private boolean roofed(BlockPos pos) {
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) > pos.getY() + 1;
	}

	/** Мелочи, по которым живого узнают: прыгает на ходу так часто, как прыгает тот */
	private void hop() {
		if (me.onGround() && me.getNavigation().isInProgress() && chance(manner().hops)) {
			me.getJumpControl().jump();
		}
	}

	private void idles(Vec3 known) {
		Habits.Manner manner = manner();
		if (!me.senses().sees(target) && level.getGameTime() - me.senses().of(target).when > 24 && me.position().distanceTo(known) < 2.5) {
			// пришёл туда, где слышал, а человека нет: оглядывается по кругу, а не смотрит в пустое место
			if (at % 14 == 0) {
				facing = me.eyes().add(Vec3.directionFromRotation(0, me.getYRot() + 105).scale(6));
				me.look(facing, 20);
			}
		} else if (!me.senses().sees(target) && level.getGameTime() - me.senses().of(target).when > 24 && me.position().distanceTo(known) < 3.5) {
			away = 0;
			facing = known;
			me.look(known.add(0, 1.5, 0), 14);
		} else if (away > 0) {
			away--;
		} else if (at % 10 == 0) {
			// отвёл глаза на секунду-две и снова на друга: так стоят рядом живые
			boolean aside = me.senses().sees(target) && random.nextFloat() * 120 < Math.max(6, manner.turns);
			away = aside ? 14 + random.nextInt(34) : 0;
			facing = aside ? me.eyes().add(random.nextGaussian() * 6, random.nextGaussian() * 1.4, random.nextGaussian() * 6) : known;
			// такой двойник и в глаза смотрит чуть мимо, градусов на семнадцать
			me.look(aside ? facing : known.add(0, 1.5, 0).add(slow ? known.subtract(me.position()).multiply(1, 0, 1).yRot((float) Math.PI / 2).scale(.3) : Vec3.ZERO), 9 + random.nextInt(14));
		}
		if (facing != null) {
			me.turnTo(facing, 9);
		}
		if (chance(manner.ducks)) {
			answer = total + 1;
		}
		if (chance(manner.swings)) {
			me.swing(InteractionHand.MAIN_HAND);
		}
	}

	/** Ему присели в знак привета - и он приседает в ответ, через человеческую паузу */
	private void copies(boolean sees) {
		boolean crouches = sees && target.isShiftKeyDown();
		if (crouches && !crouched && answer < total) {
			answer = total + (slow ? 48 + random.nextInt(22) : 7 + random.nextInt(12));
		}
		crouched = crouches;
		int since = total - answer;
		me.setShiftKeyDown(answer >= 0 && since >= 0 && since < 14 && since % 7 < 4);
	}

	/**
	 * Единственная улика, которой не нужны ни дом, ни приборы: все уже встали, а звучит ещё один шаг, хотя сам он стоит.
	 * Бывает и до того, как он позвал, и пока ждёт. Если его выдала дверь или за ним нет следов, шага не будет: улика за сцену одна.
	 */
	private void oneMore(boolean sees) {
		if (me.getDeltaMovement().horizontalDistanceSqr() > .001 || me.getNavigation().isInProgress()) {
			strode++;
			still = 0;
			return;
		}
		boolean stands = sees && target.getKnownMovement().horizontalDistanceSqr() < .0025;
		still = stands ? still + 1 : 0;
		if (still != LATE || strode < 20 || told >= STEPS || dry && Tracks.readable(level, me.blockPosition()) || tells.shutTwice() || tells.rummaged() || me.distanceTo(target) > 12) {
			return;
		}
		strode = 0;
		told++;
		Tells.step(me);
	}

	// ---------- разговор и замысел ----------

	private int closerTo, frozenTo, sharesTo, nodsTo, shakesTo, delays, heard, answerAt = -1, tried, strikeAt = 20 * 14;
	private boolean flees;
	private Speech.Sense said;
	/** Дальше его слов он бы не разобрал и сам */
	private static final double EARSHOT = 14;

	/** Раз в четверть секунды прикидывает, верят ли ему */
	private void judges(boolean sees) {
		if (total % 5 != 0) {
			return;
		}
		double gap = me.distanceTo(target);
		boolean looks = Sight.looks(target, me.position().add(0, 1.4, 0), 25);
		Vec3 pace = target.getKnownMovement().multiply(1, 0, 1), to = me.position().subtract(target.position()).multiply(1, 0, 1);
		boolean back = to.lengthSqr() > .01 && target.getViewVector(1).multiply(1, 0, 1).normalize().dot(to.normalize()) < -.2;
		boolean follows = calls() && pace.lengthSqr() > .0025 && pace.normalize().dot(to.normalize()) > .5;
		var item = target.getMainHandItem().getItem();
		ruse.see(new Ruse.View(gap, sees, looks, back && sees, follows, item instanceof net.minecraft.world.item.SwordItem || item instanceof net.minecraft.world.item.AxeItem));
	}

	/** Услышал - понял - через человеческую паузу ответил делом. true - сейчас занят ответом */
	private boolean converses(Vec3 known) {
		for (ServerPlayer who : level.players()) {
			Speech.Said last = who.getUUID().equals(friend.getUUID()) || who.distanceTo(me) > EARSHOT ? null : Speech.of(who);
			// остальных слушает, только когда говорят, что он не настоящий
			if (last != null && last.number() > heard && (who == target || last.sense() == Speech.Sense.ACCUSES)) {
				heard = last.number();
				said = last.sense();
				answerAt = total + 7 + random.nextInt(9);
			}
		}
		if (said != null && total >= answerAt) {
			Speech.Sense sense = said;
			said = null;
			if (responds(sense, known)) {
				return true;
			}
		}
		if (total < nodsTo || total < shakesTo) {
			// кивает или качает головой: небыстро, как живой
			boolean yes = total < nodsTo;
			double swing = Math.sin(total * .55);
			Vec3 aside = known.subtract(me.position()).multiply(1, 0, 1).yRot((float) Math.PI / 2).normalize().scale(yes ? 0 : swing * 1.1);
			me.getNavigation().stop();
			me.turnTo(known, 12);
			me.look(known.add(aside).add(0, 1.5 + (yes ? swing * .8 - .3 : 0), 0), 16);
			return true;
		}
		if (total < frozenTo) {
			me.getNavigation().stop();
			idles(known);
			return true;
		}
		if (total < sharesTo && me.senses().sees(target)) {
			// «смотри»: смотрит туда же, куда и человек
			me.getNavigation().stop();
			Vec3 there = target.getEyePosition().add(target.getViewVector(1).scale(14));
			me.turnTo(there, 10);
			me.look(there, 12);
			return true;
		}
		return false;
	}

	/** true - бросил прежнее дело ради ответа */
	private boolean responds(Speech.Sense sense, Vec3 known) {
		switch (sense) {
			case DANGER -> {
				// «беги!» - и он бежит. Только не к дому, а туда, куда хотел увести
				ruse.word(.05f);
				if (!calls()) {
					flees = true;
					lead(known);
					return true;
				}
				flees = true;
			}
			case ACCUSES -> {
				ruse.word(-.34f);
				shakesTo = total + 34;
			}
			case DOUBTS -> {
				ruse.word(-.12f);
				answer = total + 16;      // «это я»: кивает и приседает, как делают все
				nodsTo = total + 14;
			}
			case REFUSES -> {
				ruse.word(-.08f);
				if (calls()) {
					// уговаривать дважды друг бы не стал
					if (++refusals > 1) {
						foiled("не поверили");
						scared(.2f);
						part = Part.BACKS;
						next();
						return true;
					}
					rejoins(20 * 14);
				} else {
					leadsAt = Math.max(leadsAt, total + 20 * 14);
				}
			}
			case STOP -> {
				ruse.word(.06f);
				frozenTo = total + 20 * (4 + random.nextInt(4));
			}
			case HOME, COME, HELP -> {
				// идёт за человеком сам: так верят быстрее, а увести можно и потом
				ruse.word(.1f);
				closerTo = total + 20 * 8;
				if (calls()) {
					rejoins(20 * 10);
				}
			}
			case LOOK -> {
				ruse.word(.06f);
				sharesTo = total + 50;
			}
			case SEEKS, GREETS -> {
				ruse.word(.05f);
				me.swing(InteractionHand.MAIN_HAND);
				answer = total + 5;
			}
			case AGREES -> {
				ruse.word(.1f);
				if (part == Part.WAITS) {
					nodsTo = total + 12;
					next();      // «иду» - значит, подождёт ещё
				}
			}
		}
		return false;
	}

	private void rejoins(int later) {
		flees = false;
		part = Part.WALKS;
		leadsAt = total + later;
		next();
	}

	/** Верят, рядом никого, человек отвернулся, и улика уже была: тот, кто слушал шаги, мог успеть понять */
	private boolean strikesNow(boolean sees) {
		return total > strikeAt && tried < 3 && sees && gaveAway() && ruse.sure() && me.onGround() && me.distanceTo(target) < 6.5
				&& ruse.strikes(alone(), level.getMaxLocalRawBrightness(target.blockPosition().above())) && !Sight.looks(target, me.position().add(0, 1.4, 0), 75);
	}

	/**
	 * Шаги друга за спиной стихли, а он не отстал. Это последний честный знак: обернулся вовремя - он стоит как ни в чём не бывало.
	 * Не обернулся - руки уже на голове.
	 */
	private void creeps(boolean sees) {
		boolean noticed = Sight.looks(target, me.position().add(0, 1.4, 0), 55);
		if (noticed || !sees || at > 20 * 7 || !alone()) {
			tried++;
			strikeAt = total + 20 * (8 + random.nextInt(8));
			me.steps(Intruder.Steps.PLAYER);
			me.getNavigation().stop();
			if (noticed) {
				scared(.15f);
				ruse.word(-.1f);
				away = 26;
				facing = me.eyes().add(Vec3.directionFromRotation(0, me.getYRot() + (random.nextBoolean() ? 70 : -70)).scale(6));
				me.look(facing, 12);
			}
			part = Part.WALKS;
			next();
			return;
		}
		me.setShiftKeyDown(false);
		me.steps(Intruder.Steps.SILENT);
		me.look(target.getEyePosition(), 12);
		if (at > 16 && me.distanceTo(target) < 2.1 && !target.getAbilities().invulnerable) {
			ends("ударил в спину");
			unmask();
			catchIfClose(target);
			return;
		}
		if (at % 4 == 1) {
			me.go(target.position(), target.getKnownMovement().horizontalDistanceSqr() > .0025 ? SPRINT : PACE);
		}
	}

	/** После улики человек пятится и не сводит с него глаз: слов тут не нужно, он всё понял */
	private boolean doubted(boolean sees) {
		Vec3 back = target.getKnownMovement().multiply(1, 0, 1);
		boolean retreats = (gaveAway() || part == Part.WAITS) && sees && back.lengthSqr() > .0016 && Sight.looks(target, me.position().add(0, 1.4, 0), 40)
				&& back.normalize().dot(target.position().subtract(me.position()).multiply(1, 0, 1).normalize()) > .6;
		wary = retreats ? wary + 1 : Math.max(0, wary - 2);
		return wary > 24;
	}

	/** Раскусили: лицо сходит сразу, и он бежит. Не нападает, даже если уже охотится: за внимание полагается награда */
	private void caught(String how) {
		closeChest();
		foiled(how);
		Memory.of(level).person(target).sharper();
		settled();
		scared(.6f);
		sound(IntruderSounds.LUNGE, me.eyes(), 1.4f, .85f);
		sheds();
	}

	/** Ему не поверили дважды: пятится в темноту лицом к человеку, и только потом пропадает */
	private void backs(Vec3 known) {
		Vec3 from = known == null ? target.position() : known;
		me.getNavigation().stop();
		me.look(from.add(0, 1.5, 0), 20);
		me.turnTo(from, 20);
		me.shuffle(me.position().add(me.position().subtract(from).multiply(1, 0, 1).normalize()), .11);
		if (at > 34 || at > 10 && me.horizontalCollision) {
			slip();
		}
	}

	/** Туда, где темно и куда не ходят остальные */
	private void lead(Vec3 known) {
		java.util.function.ToDoubleFunction<Vec3> dark = p -> {
			double others = 40;
			for (ServerPlayer player : level.players()) {
				// кто идёт вместе с целью, не помеха: уведёт обоих
				if (player != target && !player.isSpectator() && player.distanceTo(target) > 10) {
					others = Math.min(others, player.position().distanceTo(p));
				}
			}
			return others < 14 ? 0 : 16 - level.getMaxLocalRawBrightness(BlockPos.containing(p).above()) + others * .25 + random.nextDouble() * 3;
		};
		boolean deep = Stage.under(level, me.blockPosition());
		goal = deep ? null : Stage.spot(level, known, 9, 17, dark);
		if (goal == null || !me.go(goal, PACE)) {
			// в шахте на любой высоте, в доме и на уступе - только туда, куда правда можно дойти
			goal = reached(known, dark);
		}
		if (goal == null || !me.go(goal, PACE)) {
			part = Part.WALKS;
			leadsAt = total + 160;
			if (++lost > 3) {
				ends("вести некуда");
				slip();
			}
			return;
		}
		part = Part.LEADS;
		post = null;
		me.setShiftKeyDown(false);
		me.look(null, 11);
		next();
	}

	private Vec3 reached(Vec3 known, ToDoubleFunction<Vec3> dark) {
		Vec3 best = null;
		double top = 0;
		for (Reach.Spot spot : Reach.around(level, me.blockPosition(), 26)) {
			double far = spot.at().distanceTo(known);
			double worth = spot.steps() < 8 || far < 8 || far > 20 || !level.isPositionEntityTicking(BlockPos.containing(spot.at())) ? 0 : dark.applyAsDouble(spot.at());
			if (worth > top) {
				top = worth;
				best = spot.at();
			}
		}
		return best;
	}

	private void leads(Vec3 known) {
		hop();
		// ведёт, как живой: то и дело оборачивается, идут ли за ним, и далеко не отрывается: из виду его терять рано
		me.look(at % 46 > 30 ? known.add(0, 1.5, 0) : null, 16);
		boolean open = Sight.clear(level, me.eyes(), known.add(0, 1.5, 0));
		if (open) {
			post = me.position();
		}
		// за угол и за дверь без человека не уходит: встаёт там, где его ещё видно, и ждёт
		if (!open && post != null && me.position().distanceTo(known) > 4 || arriveSoft(goal, flees ? SPRINT : PACE, 1.6) || me.position().distanceTo(known) > 8.5 || at > 20 * 15) {
			me.getNavigation().stop();
			part = Part.WAITS;
			next();
		}
	}

	/** Обернулся и ждёт: идёшь или нет */
	private void waits(Vec3 known) {
		me.turnTo(known, 14);
		me.look(known.add(0, 1.5, 0), 14);
		if (at == 22 || at == 28 || at == 190) {
			me.swing(InteractionHand.MAIN_HAND);
		}
		if (at == 40) {
			Voices.Bank.get().play(level, friend.getUUID(), EnumSet.of(Voices.Mood.COME), me.eyes(), target, .9f);      // «иди сюда» или ничего
		}
		double far = me.position().distanceTo(known);
		if (post != null && far > 5 && me.position().distanceTo(post) > 1 && at < 60) {
			arriveSoft(post, PACE, .8);
		} else if (at < 62) {
			me.getNavigation().stop();
		}
		if (far < 5) {
			if (!gaveAway() && ++coy < 80) {
				return;       // сначала улика, потом беда: стоит, пока не прозвучит лишний шаг
			}
			if (++legs > 2 || legs > 1 && random.nextBoolean()) {
				if (alone()) {
					ends("заманил");
					part = Part.TURNS;
					next();
					return;
				}
				if (legs > 3) {
					// увёл двоих от света, а при свидетеле лица не покажет: цепочка следов просто кончается
					ends("увёл и пропал");
					scared(.3f);
					me.traceless = true;
					slip();
					return;
				}
			}
			leadsAt = total + 60;
			part = Part.WALKS;
			next();
			lead(known);
		} else if (at > 20 * 20) {
			if (++refusals > 1) {
				foiled("не поверили");
				scared(.2f);
				part = Part.BACKS;
				next();
				return;
			}
			leadsAt = total + 20 * 12;
			part = Part.WALKS;
			next();
		}
	}

	/** Остальные дальше двадцати блоков, настоящий друг тоже */
	private boolean alone() {
		return level.players().stream().noneMatch(p -> p != target && !p.isSpectator() && p.isAlive() && p.distanceTo(target) < 20);
	}

	/** Постоял лицом к лицу, и лицо поехало */
	private void turns() {
		me.getNavigation().stop();
		me.turnTo(target.position(), 14);
		me.look(target.getEyePosition(), 9);
		if (at == 26) {
			scared(.8f);
			unmask();
			peak();
		} else if (at > 40) {
			if (Memory.of(level).phase(level) > 2 && !Memory.of(level).peaceful(level)) {
				follow(HuntAct.ID);
			} else {
				if (me.distanceTo(target) < 6 && fresh(target)) {
					jumpscare(target, 0);
				}
				leave(Intruder.RUN);
			}
		}
	}

	/** Настоящий вернулся: его видит цель, или он сам смотрит на своего двойника */
	private boolean meets(ServerPlayer real) {
		if (real == target || !real.isAlive() || real.level() != level || real.distanceTo(me) > 40) {
			return false;
		}
		return real.distanceTo(target) < 24 && Sight.looks(target, real.position().add(0, 1.2, 0), 60) || Sight.looks(real, me.position().add(0, 1.2, 0), 35);
	}

	private void meeting(ServerPlayer real) {
		ends("хозяин вернулся");
		scared(.5f);
		if (Memory.of(level).phase(level) > 2 && Trial.ready(level, target, real)) {
			follow(Trial.ID);      // теперь их двое, и решать людям
			return;
		}
		part = Part.MEETS;
		next();
		me.setShiftKeyDown(false);
	}

	/** Секунду их двое, и оба видны. Он замер на полушаге, посмотрел на настоящего, потом на человека - и бежит, не сняв лица */
	private void met(ServerPlayer real) {
		me.getNavigation().stop();
		Vec3 to = at < 12 && real != null ? real.getEyePosition() : target.getEyePosition();
		me.look(to, 26);
		me.turnTo(to, at < 12 ? 6 : 16);
		if (at > 26) {
			leave(SPRINT);
			me.steps(Intruder.Steps.PLAYER);
		}
	}

	/** Уходит как человек, который отстал: шагом, в чужом лице, и пропадает, когда никто не смотрит */
	private void slip() {
		closeChest();
		leave(PACE);
		me.steps(Intruder.Steps.PLAYER);
	}

	/** Ударили: вздрагивает, как живой. Один удар ничего не доказывает, третий он уже не терпит */
	@Override
	protected void touched() {
		if (me.mimic() == null) {
			super.touched();
			return;
		}
		if (part == Part.TURNS || leaves()) {
			return;
		}
		flinch(me);
		if (++hits > 2) {
			caught("побили");
		}
	}

	/** Покраснел, ойкнул и отступил на полшага - ровно как игрок от удара */
	static void flinch(net.minecraft.world.entity.LivingEntity me) {
		me.level().getServer().getPlayerList().broadcast(null, me.getX(), me.getY(), me.getZ(), 48, me.level().dimension(), new ClientboundHurtAnimationPacket(me.getId(), me.getYRot()));
		me.level().playSound(null, me.getX(), me.getY(), me.getZ(), SoundEvents.PLAYER_HURT, net.minecraft.sounds.SoundSource.PLAYERS, 1, .95f + me.getRandom().nextFloat() * .1f);
		Vec3 back = Vec3.directionFromRotation(0, me.getYRot()).scale(-.22);
		me.setDeltaMovement(back.x, .24, back.z);
		me.hasImpulse = true;
	}
}
