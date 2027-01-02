package ru.slaviki.horror.intruder;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import ru.slaviki.horror.SlavikiHorror;

/** Одобренное на слух - живые записи (sound/sources.tsv), остальное пока ссылки на звуки самой игры в sounds.json. */
public final class IntruderSounds {
	/** Тяжёлый шаг: подошва и её же низ */
	public static final float STEP_RANGE = 24;
	public static final SoundEvent STEP_GROUND = sound("intruder.step.ground", STEP_RANGE);
	public static final SoundEvent STEP_FLOOR = sound("intruder.step.floor", STEP_RANGE);
	/** Встал за плечом: один последний шаг или короткий бег, который оборвался */
	public static final SoundEvent BEHIND_STEP = sound("intruder.behind.step");
	public static final SoundEvent BEHIND_RUN = sound("intruder.behind.run");
	/** Три стука в дверцу шкафа на 12, 20 и 39 тике */
	public static final SoundEvent KNOCK_WARDROBE = sound("intruder.knock.wardrobe");
	/** Издалека: хрустнуло, тишина, шаг */
	public static final SoundEvent FAR = sound("intruder.far");
	public static final SoundEvent KNOCK_GLASS = sound("intruder.knock.glass");
	public static final SoundEvent KNOCK_WOOD = sound("intruder.knock.wood");
	public static final SoundEvent KNOCK_IRON = sound("intruder.knock.iron");
	public static final SoundEvent HANDLE = sound("intruder.handle");
	/** Рывок: резкий выдох и ткань */
	public static final SoundEvent RUSH = sound("intruder.rush");
	/** Спрыгнул с высоты, больше нигде: так решил человек */
	public static final SoundEvent SLAM = sound("intruder.slam");
	/** Прыгнул в лицо после тишины */
	public static final SoundEvent LUNGE = sound("intruder.lunge");
	/** Человек вдруг увидел его: слышит только он сам */
	public static final SoundEvent SEEN = sound("intruder.seen");
	/** Схватил */
	public static final SoundEvent GRAB = sound("intruder.grab");
	/** Только в уши тому, кто смотрит ему в лицо */
	public static final SoundEvent TAPE_SCREAM = sound("intruder.tape_scream");
	public static final SoundEvent SCREAMER = sound("intruder.screamer");

	/** Ладони на голове: одна, следом вторая */
	public static final SoundEvent CATCH = sound("intruder.catch");
	/** Втягивает воздух перед криком */
	/** Ест человека: укус, жуёт, проглотил */
	private static final float MEAL_RANGE = 28;
	public static final SoundEvent BITE = sound("intruder.bite", MEAL_RANGE);
	public static final SoundEvent CHEW = sound("intruder.chew", MEAL_RANGE);
	/** Рвётся ткань и трещит под ней */
	public static final SoundEvent RIP = sound("intruder.rip", MEAL_RANGE);
	public static final SoundEvent DEVOUR = sound("intruder.devour", MEAL_RANGE);

	/** Поёт под дверью в маске зайца: один куплет, мужской голос вполголоса */
	public static final SoundEvent CAROL = sound("intruder.carol", 32);
	public static final SoundEvent SEAT = sound("intruder.seat", 32);
	public static final SoundEvent SIPHON = sound("intruder.siphon", 32);
	public static final SoundEvent KNUCKLES = sound("intruder.knuckles", 32);

	private IntruderSounds() {
	}

	static void init() {
	}

	/**
	 * Слышно на столько блоков при любой громкости. То же число стоит в sounds.json (attenuation_distance): сервер решает по событию, кому послать,
	 * а клиент по json, насколько тихо. Разойдутся - звук оборвётся на полуслове.
	 */
	private static SoundEvent sound(String name, float range) {
		ResourceLocation id = ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createFixedRangeEvent(id, range));
	}

	private static SoundEvent sound(String name) {
		ResourceLocation id = ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}
}
