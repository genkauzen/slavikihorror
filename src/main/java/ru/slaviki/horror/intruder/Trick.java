package ru.slaviki.horror.intruder;

import java.util.List;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

import ru.slaviki.horror.api.Voices;

/**
 * Все трюки. weight - насколько уместен сейчас (0 - нельзя), plan - придумать сцену (null - места не нашлось).
 * Сильные трюки открываются позже: фаза 1 - намёки, 2 - показывается, 3 - охотится.
 */
public record Trick(String id, int phase, ToDoubleFunction<Stage> weight, Function<Stage, Act> plan) {
	public static final List<Trick> ALL = List.of(
			// ---------- дом ----------
			new Trick(ProwlAct.ID, 0, s -> s.inside() && s.night() ? (s.phase() > 0 ? 1 : .12) * s.drawn() : 0,
					s -> s.house() == null ? null : ProwlAct.plan(s.level(), s.target(), s.house(), s.bold() && s.random().nextInt(3) == 0)),
			new Trick(KnockAct.ID, 1, s -> s.inside() && s.night() ? .9 * s.drawn() : 0,
					s -> s.house() == null ? null : KnockAct.plan(s.level(), s.target(), s.house(), s.bold(), s.force())),
			new Trick(StareAct.ID, 2, s -> s.inside() && s.night() && s.friends(12).isEmpty() ? .55 * s.drawn() : 0,
					s -> s.house() == null ? null : StareAct.plan(s)),
			new Trick(RoofAct.ID, 1, s -> s.inside() && s.night() ? .5 * s.drawn() : 0, s -> s.house() == null ? null : RoofAct.plan(s)),
			new Trick(StairsAct.ID, 1, s -> s.inside() && s.night() && StairsAct.tower(s) ? 1.2 * s.drawn() : 0, StairsAct::plan),
			new Trick(FootAct.ID, 1, FootAct::weight, FootAct::plan),
			new Trick(GalleryAct.ID, 1, s -> s.inside() && s.night() && StairsAct.tower(s) ? 1.3 * s.drawn() : 0, GalleryAct::plan),
			// тёмная вышка: тихих навещает реже, прятаться без света всё же разумно
			new Trick(LurkAct.ID, 1, s -> s.inside() && s.night() && StairsAct.tower(s) && s.house().glow(s.level()) == 0 ? s.drawn() > .2 ? 1.2 : .4 : 0, LurkAct::plan),
			new Trick(PowerAct.ID, 1, s -> s.inside() && s.night() && PowerAct.powered(s) != null ? 1.1 * Math.max(.5, s.drawn()) : 0, PowerAct::plan),
			new Trick(SmashAct.ID, 1, SmashAct::weight, SmashAct::plan),
			new Trick(BurstAct.ID, 2, s -> s.inside() && s.night() && s.friends(12).isEmpty() ? .12 * s.drawn() : 0, BurstAct::plan),
			new Trick(DoorAct.ID, 1, DoorAct::weight, DoorAct::plan),
			// за стеклом
			new Trick(RimeAct.ID, 1, RimeAct::weight, RimeAct::plan),
			new Trick(GarlandAct.ID, 1, GarlandAct::weight, GarlandAct::plan),
			new Trick(GuestAct.ID, 1, GuestAct::weight, GuestAct::plan),
			new Trick(TallyAct.ID, 2, TallyAct::weight, TallyAct::plan),
			new Trick(EchoAct.ID, 2, EchoAct::weight, EchoAct::plan),
			new Trick(MirrorAct.ID, 2, MirrorAct::weight, MirrorAct::plan),
			new Trick(ClosetAct.ID, 1, ClosetAct::weight, ClosetAct::plan),
			// ---------- лес и дорога ----------
			new Trick(ChoreAct.ID, 0, ChoreAct::weight, ChoreAct::plan),
			new Trick(FollowAct.ID, 1, s -> s.outside() && (s.light() < .6 || s.phase() > 3) ? (.8 + s.person().paranoia) * (s.light() < .6 ? 1 : .35) : 0, FollowAct::plan),
			new Trick(TrailAct.ID, 2, TrailAct::weight, TrailAct::plan),
			new Trick(SnowAct.ID, 1, SnowAct::weight, SnowAct::plan),
			new Trick(SantaAct.ID, 0, SantaAct::weight, SantaAct::plan),
			new Trick(DashAct.ID, 1, s -> s.outside() && s.light() < .7 ? .6 : 0, DashAct::plan),
			new Trick(PeekAct.ID, 0, s -> s.outside() && s.light() < .6 ? s.bold() ? 1.1 : s.phase() > 0 ? .7 : .35 : 0, s -> PeekAct.plan(s.level(), s.target(), s.bold())),
			new Trick(ScarecrowAct.ID, 1, s -> s.outside() && s.light() > .35 ? .5 : 0, ScarecrowAct::plan),
			new Trick(InspectAct.ID, 1, InspectAct::weight, InspectAct::plan),
			new Trick(LureAct.ID, 1, s -> s.outside() && s.light() < .6 && s.friends(16).isEmpty() ? (.7 + s.person().curiosity) * (voice(s) ? 1 : .35) : 0, LureAct::plan),
			new Trick(FlashAct.ID, 1, s -> !s.underground() && FlashAct.weather(s) ? 2.4 : 0, FlashAct::plan),
			new Trick(DropAct.ID, 3, s -> s.outside() && s.night() && s.friends(10).isEmpty() ? .7 : 0, DropAct::plan),
			new Trick(SnuffAct.ID, 1, SnuffAct::weight, SnuffAct::plan),
			// ---------- вдвоём ----------
			new Trick(FourthAct.ID, 1, FourthAct::weight, FourthAct::plan),
			new Trick(BehindAct.ID, 2, s -> s.outside() && s.light() < .5 && s.friends(9).size() == 1 ? 1.3 + s.person().paranoia : 0, BehindAct::plan),
			new Trick(MimicAct.ID, 1, s -> s.light() < .7 && MimicAct.absent(s) != null && s.depth() < 14 ? 1.1 : 0, MimicAct::plan),
			new Trick(BetweenAct.ID, 1, BetweenAct::weight, BetweenAct::plan),
			new Trick(CampAct.ID, 2, CampAct::weight, CampAct::plan),
			new Trick(DoubleAct.ID, 1, s -> DoubleAct.weight(s), DoubleAct::plan),
			new Trick(Trial.ID, 3, Trial::weight, Trial::plan),
			// приходит вместо охоты, сам по себе не выпадает: Director
			new Trick(DecoyAct.ID, 3, s -> 0, DecoyAct::plan),
			// его собственная вышка: приходит, когда там захлопнулась ловушка, см. Director.hosts
			new Trick(HostAct.ID, 0, s -> 0, HostAct::plan),
			// сюжет «Место за столом»: зовёт только story/Vigil
			new Trick(SecondClickAct.ID, 0, s -> 0, SecondClickAct::plan),
			new Trick(OutcastAct.ID, 0, s -> 0, OutcastAct::plan),
			// ---------- шахта: только по делу, на голос, и только ногами через вход, см. Director.mouths ----------
			new Trick(MineAct.ID, 0, s -> !s.underground() ? 0 : s.level().getGameTime() - s.person().loudAt < 20 * 120 || !Director.homely(s.level(), s.target()) ? .8 : .18, MineAct::plan),
			// ---------- вторая глава: дороги, машины и посёлки парка, см. Roadbook.opens ----------
			new Trick(HitchAct.ID, 1, HitchAct::weight, HitchAct::plan),
			new Trick(PassengerAct.ID, 2, PassengerAct::weight, PassengerAct::plan),
			new Trick(KeyAct.ID, 1, KeyAct::weight, KeyAct::plan),
			new Trick(BlockadeAct.ID, 1, BlockadeAct::weight, BlockadeAct::plan),
			new Trick(TrackAct.ID, 1, TrackAct::weight, TrackAct::plan),
			new Trick(DriftAct.ID, 1, DriftAct::weight, DriftAct::plan),
			new Trick(WindowsAct.ID, 1, WindowsAct::weight, WindowsAct::plan),
			new Trick(SpeakerAct.ID, 1, SpeakerAct::weight, SpeakerAct::plan),
			new Trick(CarolAct.ID, 1, CarolAct::weight, CarolAct::plan),
			new Trick(ChalkAct.ID, 1, ChalkAct::weight, ChalkAct::plan),
			new Trick(WarmAct.ID, 0, WarmAct::weight, WarmAct::plan),
			LocalAct.Scene.TRAIN.trick(),
			LocalAct.Scene.FLATS.trick(),
			LocalAct.Scene.CLASS.trick(),
			LocalAct.Scene.CHIMNEY.trick(),
			LocalAct.Scene.GARAGE.trick(),
			LocalAct.Scene.AISLE.trick(),
			LocalAct.Scene.HANDLES.trick(),
			LocalAct.Scene.WHITEOUT.trick(),
			LocalAct.Scene.SQUELCH.trick(),
			// ---------- охота ----------
			new Trick(HuntAct.ID, 3, s -> s.night() && s.friends(12).size() <= Party.company(Party.size(s.level()), s.phase()) ? .8 * s.drawn() : 0, HuntAct::plan));

	/** Сцены у дорог и машин: ими он охотнее занят на знакомой дороге */
	static final java.util.Set<String> ROADS = java.util.Set.of(HitchAct.ID, PassengerAct.ID, KeyAct.ID, BlockadeAct.ID, TrackAct.ID, DriftAct.ID);
	private static final java.util.Set<String> LOCAL = java.util.Arrays.stream(LocalAct.Scene.values()).map(LocalAct.Scene::id).collect(java.util.stream.Collectors.toSet());
	private static final java.util.Set<String> TOWNS = java.util.Set.of(WindowsAct.ID, SpeakerAct.ID, CarolAct.ID, ChalkAct.ID, WarmAct.ID);

	/** Сцена второй главы: только в парке вне базы и не чаще двух за ночь */
	static boolean chapter(String id) {
		return ROADS.contains(id) || TOWNS.contains(id) || LOCAL.contains(id);
	}

	public static Trick of(String id) {
		return ALL.stream().filter(t -> t.id.equals(id)).findFirst().orElse(null);
	}

	static boolean voice(Stage s) {
		return s.level().players().stream().anyMatch(p -> p != s.target()
				&& Voices.Bank.get().has(p.getUUID(), java.util.EnumSet.of(Voices.Mood.CALL, Voices.Mood.COME), s.target().getUUID()));
	}
}
