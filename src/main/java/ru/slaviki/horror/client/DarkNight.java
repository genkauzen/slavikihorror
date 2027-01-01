package ru.slaviki.horror.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.client.atmos.Atmosphere;
import ru.slaviki.horror.night.Eyes;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.night.Storm;

/** Настоящая темнота в мирах с небом: ночью и в пещерах без света почти чёрный экран. Ползунок яркости её не отменяет. */
public final class DarkNight {
	/** Сколько видно ночью под открытым небом: только силуэты */
	private static final float OPEN_NIGHT = .11f;
	private static final float SKY = .24f;
	/** То же под тучами: снег чуть светится сам, но дальше нескольких шагов без фонаря не видно ничего */
	private static final float RAIN_NIGHT = .05f, RAIN_SKY = .15f;
	/**
	 * Снег отражает небо, но светлее ванильной ночи от этого не становится: под ногами синий полумрак, в десяти шагах силуэты, дальше чернота.
	 * При .34 полная картинка была ярче выключенной, и ночью в лесу было видно до опушки
	 */
	private static final float SNOW_NIGHT = .17f, SNOW_RAIN_NIGHT = .09f, SNOW_RAIN_SKY = .15f;

	/** Отсвет молнии: ванильная вспышка длится пару тиков, глаз не успевает понять, кто там стоит. Гаснет мерцая. */
	private static float flash;

	private DarkNight() {
	}

	public static void tick(ClientLevel level) {
		flash = level.getSkyFlashTime() > 0 ? 1 : flash < .05f ? 0 : flash * (level.getGameTime() % 5 < 2 ? .72f : .96f);
	}

	public static float flash() {
		return flash;
	}

	public static boolean applies(ClientLevel level) {
		return level != null && level.dimensionType().hasSkyLight() && !level.effects().forceBrightLightmap();
	}

	/** Насколько тучи закрыли небо: от простого дождя наполовину, от шторма совсем */
	public static float clouds(ClientLevel level) {
		return (1 - flash) * Math.max(level.getRainLevel(1) * .6f, Storm.force(level, 1));
	}

	/** Днём шторм только хмурит */
	private static float gloom(ClientLevel level) {
		return 1 - .35f * (1 - flash) * Storm.force(level, 1);
	}

	/** Сколько света даёт открытое ночное небо */
	private static float night(ClientLevel level) {
		float snow = Atmosphere.snow();
		float clouds = clouds(level);
		return Mth.lerp(clouds, Night.gleam(level.getGameTime()), 1) * Mth.lerp(clouds, Mth.lerp(snow, OPEN_NIGHT, SNOW_NIGHT), Mth.lerp(snow, RAIN_NIGHT, SNOW_RAIN_NIGHT));
	}

	private static float daylight(ClientLevel level) {
		return Math.max(flash * .7f, Night.daylight(level.getDayTime()));   // молния на миг показывает всё
	}

	public static void lightmap(NativeImage pixels, float partialTick) {
		Minecraft mc = Minecraft.getInstance();
		if (!applies(mc.level) || mc.player == null) {
			return;
		}
		float vision = mc.player.hasEffect(MobEffects.NIGHT_VISION) ? net.minecraft.client.renderer.GameRenderer.getNightVisionScale(mc.player, partialTick)
				: mc.player.hasEffect(MobEffects.CONDUIT_POWER) ? mc.player.getWaterVision() : 0;
		float flare = FlareLight.light();
		if (vision >= 1) {
			return;
		}
		float open = open(mc.level), day = daylight(mc.level) * gloom(mc.level);
		boolean own = Atmosphere.customSky();      // ваниль по F7 и шейдерпак остаются с прежним светом
		for (int sky = 0; sky < 16; sky++) {
			float fromSky = curve(sky / 9f) * open;
			for (int block = 0; block < 16; block++) {
				float lamp = Eyes.lamp(block);
				int c = pixels.getPixelRGBA(block, sky);
				float game = Math.max(c & 255, Math.max(c >> 8 & 255, c >> 16 & 255)) / 255f;
				float keep, corner = fromSky;
				if (own) {
					// Таблица игры сама уже темнеет от лампы к стене. Умноженная на нашу кривую, она гасила свет дважды: в трёх шагах от факела
					// оставалась половина задуманного, в шести - четверть. Поэтому силу лампы берём свою, а игре оставляем только небо
					corner = Math.max(fromSky * game, Eyes.lamp(sky) * .85f * day);      // и дневной свет в углах комнаты тоже
					keep = game > 0 ? Math.max(lamp, corner) / game : 0;
				} else {
					// В VANILLA / под шейдерпаком Iris двойное затемнение от факела в руке обрывало стены в абсолютный #000000
					corner = fromSky * game;
					keep = game > 0 ? Math.max(lamp, corner) / game : Math.max(lamp, corner);
				}
				keep = Math.max(keep, Math.min(1, keep + (1 - keep) * vision));
				// янтарь там, где лампа сильнее неба; чем дальше от неё, тем свет бурее
				float warm = own && lamp > 0 ? lamp / (lamp + corner) * (1 - vision) : 0;
				float green = keep * (1 - warm * Mth.lerp(lamp, .26f, .08f)), blue = keep * (1 - warm * Mth.lerp(lamp, .54f, .24f));
				int red = mul(c, keep), greens = mul(c >> 8, green), blues = mul(c >> 16, blue);
				if (own) {      // холодный остаток вместо нуля, см. Eyes.NEAR
					red = Math.max(red, (int) (228 * Eyes.NEAR));
					greens = Math.max(greens, (int) (258 * Eyes.NEAR));
					blues = Math.max(blues, (int) (295 * Eyes.NEAR));
				} else if (vision <= 0) {
					// мягкий минимум для VANILLA / Iris, чтобы за радиусом факела не было плоской чёрной дыры
					red = Math.max(red, 14);
					greens = Math.max(greens, 16);
					blues = Math.max(blues, 20);
				}
				pixels.setPixelRGBA(block, sky, 0xFF000000 | blues << 16 | greens << 8 | red);
				if (flare > 0) {
					// ракета светит только тому, над чем открыто небо: в доме остаётся темно
					float glow = curve(sky / 13f) * flare;
					c = pixels.getPixelRGBA(block, sky);
					pixels.setPixelRGBA(block, sky, 0xFF000000 | Math.max(c >> 16 & 255, (int) (52 * glow)) << 16 | Math.max(c >> 8 & 255, (int) (66 * glow)) << 8 | Math.max(c & 255, (int) (205 * glow)));
				}
			}
		}
	}

	/** Сколько света сейчас под открытым небом, 0..1 */
	public static float open(ClientLevel level) {
		return Mth.lerp(daylight(level), night(level), gloom(level));
	}

	/** Сколько света в точке на самом деле, 0..1: лампы, свет в руках и небо. Вспышка молнии не в счёт, к ней не привыкают. */
	public static float at(ClientLevel level, Vec3 point) {
		BlockPos pos = BlockPos.containing(point);
		int block = HeldLight.brighten(level.getBrightness(LightLayer.BLOCK, pos) << 4, point.x, point.y, point.z) & 0xFFFF;
		float open = Mth.lerp(Night.daylight(level.getDayTime()), night(level), gloom(level));
		return Math.max(Eyes.lamp(block / 16f), curve(level.getBrightness(LightLayer.SKY, pos) / 9f) * open);
	}

	private static float curve(float x) {
		return x >= 1 ? 1 : x * x * (3 - 2 * x);
	}

	private static int mul(int channel, float by) {
		return Math.min(255, (int) ((channel & 255) * by));
	}

	/** Насколько приглушить небо, облака и туман */
	public static float sky(ClientLevel level) {
		return applies(level) ? Mth.lerp(daylight(level), Mth.lerp(clouds(level), SKY, Mth.lerp(Atmosphere.snow(), RAIN_SKY, SNOW_RAIN_SKY)), gloom(level)) : 1;
	}

	public static Vec3 dim(ClientLevel level, Vec3 color) {
		float by = sky(level);
		float red = applies(level) ? FlareLight.light() : 0;
		// зимнее небо молочное: синева видна только в ясный мороз
		double grey = (color.x * .3 + color.y * .55 + color.z * .15) * 1.04, pale = Atmosphere.pale() * daylight(level);
		color = new Vec3(Mth.lerp(pale, color.x, grey * .98), Mth.lerp(pale, color.y, grey), Mth.lerp(pale, color.z, grey * 1.05));
		return (by >= 1 ? color : color.scale(by)).add(.16 * red, .03 * red, .025 * red);
	}
}
