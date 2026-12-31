package ru.slaviki.horror.client.atmos;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Threats;
import ru.slaviki.horror.night.Storm;
import ru.slaviki.horror.night.Weather;

/**
 * Дом - крепость: за закрытой дверью ветер, дождь и лес звучат глухо, снаружи в полную силу. Открыл дверь - слышно сразу.
 * И ещё одно правило леса: когда Intruder рядом, птицы, сверчки и совы замолкают.
 */
public final class Shelter {
	private static final int RAYS = 24;
	private static final double FAR = 14;
	private static float indoors, target;
	private static float hush;
	private static int hits, ray;

	private Shelter() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level == null || mc.player == null) {
				indoors = target = hush = 0;
				hits = ray = 0;
				omen = 60;
				rumbled = -1;
				return;
			}
			if (!mc.isPaused()) {
				tick(mc, mc.level);
			}
		});
	}

	private static void tick(Minecraft mc, ClientLevel level) {
		Vec3 eye = mc.player.getEyePosition();
		for (int i = 0; i < 3; i++) {       // по три луча за тик, полный круг за 8 тиков
			double up = 1 - 1.15 * (ray + .5) / RAYS, round = ray * 2.39996, flat = Math.sqrt(1 - up * up);
			Vec3 to = eye.add(new Vec3(Math.cos(round) * flat, up, Math.sin(round) * flat).scale(FAR));
			if (level.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player)).getType() != HitResult.Type.MISS) {
				hits++;
			}
			if (++ray == RAYS) {
				target = smooth((hits / (float) RAYS - .7f) / .28f);
				hits = ray = 0;
			}
		}
		indoors = Mth.lerp(.12f, indoors, target);
		if (level.getGameTime() % 5 == 0) {
			float near = Threats.interference(level, eye);
			hush = Mth.lerp(near > .05f ? .25f : .02f, hush, near > .05f ? 1 : 0);      // смолкают вдруг, возвращаются не сразу
		}
		blizzard(level, eye);
		omens(level, eye);
		powder(level, eye);
		boughs(level, eye);
		ru.slaviki.horror.client.DarkNight.tick(level);
	}

	private static int omen = 60;
	private static long rumbled = -1;

	/** Смену слышно за полторы минуты: перед грозой далеко ворчит, перед оттепелью каплет, перед настом потрескивает снег, в тумане тихо шелестит воздух. Штиль узнают по тишине */
	private static void omens(ClientLevel level, Vec3 eye) {
		Weather.Kind now = Weather.now(), next = Weather.coming(level.getGameTime());
		Weather.Kind sounds = next != now ? next : (now == Weather.Kind.THAW || now == Weather.Kind.THUNDER || now == Weather.Kind.FOG) ? now : Weather.Kind.PLAIN;
		if (sounds == Weather.Kind.THUNDER) {
			// дальний гром один на всех: время и сторона берутся из часов мира (когда молнии ещё не бьют с сервера)
			if (next != now || Storm.force(level, 1) <= .5f) {
				long part = level.getGameTime() / 260;
				RandomSource same = RandomSource.create(part * 7919 + 17);
				if (part != rumbled && level.getGameTime() % 260 >= same.nextInt(180)) {
					rumbled = part;
					double angle = same.nextDouble() * Math.PI * 2;
					float volume = (next != now ? 2.2f : 1.5f) * (1 - .7f * indoors);
					level.playLocalSound(eye.x + Math.cos(angle) * 28, eye.y + 20, eye.z + Math.sin(angle) * 28, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, volume, .45f + same.nextFloat() * .1f, false);
				}
			}
			return;
		}
		if (--omen > 0 || sounds == Weather.Kind.PLAIN || sounds == Weather.Kind.LULL) {
			return;
		}
		RandomSource random = level.random;
		Vec3 at = eye.add(random.nextGaussian() * 7, random.nextDouble() * 4 - 1, random.nextGaussian() * 7);
		float soft = 1 - .7f * indoors;
		switch (sounds) {
			case THAW -> {
				omen = 5 + random.nextInt(next != now ? 40 : 16);
				level.playLocalSound(at.x, at.y, at.z, SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, SoundSource.WEATHER, .55f * soft, .9f + random.nextFloat() * .3f, false);
			}
			case CRUST -> {
				omen = 30 + random.nextInt(70);
				level.playLocalSound(at.x, eye.y - 1, at.z, SoundEvents.SNOW_BREAK, SoundSource.WEATHER, .5f * soft, .5f + random.nextFloat() * .2f, false);
			}
			case FOG -> {
				omen = 90 + random.nextInt(140);
				level.playLocalSound(at.x, at.y, at.z, SoundEvents.SNOW_FALL, SoundSource.WEATHER, .2f * soft, .35f + random.nextFloat() * .1f, false);
			}
			case PLAIN, THUNDER, LULL -> {
			}
		}
	}

	/** Метель несёт снег почти горизонтально */
	private static void blizzard(ClientLevel level, Vec3 eye) {
		float force = Storm.force(level, 1) * (Weather.now() == Weather.Kind.THUNDER ? .25f : 1);      // в грозу снег падает отвесно
		BlockPos at = BlockPos.containing(eye);
		if (force < .2f || level.getBiome(at).value().getPrecipitationAt(at) != Biome.Precipitation.SNOW) {
			return;
		}
		RandomSource random = level.random;
		double angle = 1.1 + Math.sin(level.getGameTime() / 900.) * .5, x = Math.cos(angle), z = Math.sin(angle);
		for (int i = 0; i < 8 * force; i++) {
			Vec3 p = eye.add(random.nextDouble() * 26 - 13 - x * 5, random.nextDouble() * 9 - 2, random.nextDouble() * 26 - 13 - z * 5);
			BlockPos cell = BlockPos.containing(p);
			// вплотную к глазам ванильная снежинка - ком из пикселей
			if (p.distanceToSqr(eye) > 36 && cell.getY() >= level.getHeight(Heightmap.Types.MOTION_BLOCKING, cell.getX(), cell.getZ())) {
				double fast = .55 + random.nextDouble() * .4;
				level.addParticle(ParticleTypes.SNOWFLAKE, p.x, p.y, p.z, x * fast, -.06, z * fast);
			}
		}
	}

	/** Ясный мороз: ветер порывами гонит по насту снежную пыль */
	private static void powder(ClientLevel level, Vec3 eye) {
		double gust = Math.sin(level.getGameTime() / 97.) * Math.sin(level.getGameTime() / 41.);
		if (gust < .35 - .1 * Snow.wind() || level.isRaining()) {
			return;
		}
		RandomSource random = level.random;
		for (int i = 0; i < 3 + 3 * Snow.wind(); i++) {
			int x = Mth.floor(eye.x + random.nextDouble() * 24 - 12), z = Mth.floor(eye.z + random.nextDouble() * 24 - 12);
			BlockPos on = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
			if (on.distToCenterSqr(eye) > 36 && level.getBlockState(on).is(Blocks.SNOW) && Math.abs(on.getY() - eye.y) < 8) {
				level.addParticle(ParticleTypes.SNOWFLAKE, x + random.nextDouble(), on.getY() + .25, z + random.nextDouble(), (.16 * gust + .05 * Snow.wind()), .012, .10 * gust + .06 * Snow.wind());
			}
		}
	}

	private static int bough = 400;

	/** С ветки сорвался снег. Само собой - раз в минуту-две, а когда он идёт рядом под деревьями, то и дело: по этому его можно заметить. */
	private static void boughs(ClientLevel level, Vec3 eye) {
		float near = Threats.interference(level, eye);
		if ((bough -= near > .05f ? 5 : 1) > 0) {
			return;
		}
		RandomSource random = level.random;
		bough = 900 + random.nextInt(1500);
		for (int i = 0; i < 24; i++) {
			int x = Mth.floor(eye.x + random.nextDouble() * 32 - 16), z = Mth.floor(eye.z + random.nextDouble() * 32 - 16);
			BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
			if (!level.getBlockState(top).is(Blocks.SNOW) || !level.getBlockState(top.below()).is(BlockTags.LEAVES)) {
				continue;
			}
			int under = Snow.floor(level, x, z);
			if (top.getY() - under < 4 || eye.distanceTo(top.getCenter()) < 5) {
				continue;
			}
			BlockParticleOption snow = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState());
			for (int k = 0; k < 46; k++) {
				double y = Mth.lerp(random.nextDouble(), under + 1., top.getY() + .5);
				level.addParticle(k % 3 == 0 ? snow : ParticleTypes.SNOWFLAKE, x + random.nextDouble() * 1.6 - .3, y, z + random.nextDouble() * 1.6 - .3, 0, -.12, 0);
			}
			level.playLocalSound(x + .5, under + .5, z + .5, SoundEvents.SNOW_FALL, SoundSource.AMBIENT, 1.4f, .7f + random.nextFloat() * .2f, true);
			return;
		}
		bough = 60;      // рядом нет заснеженных крон, проверить позже
	}

	private static float smooth(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	/** 0 - под открытым небом, 1 - в закрытом доме или глубоко в пещере */
	public static float indoors() {
		return indoors;
	}

	/** Насколько лес затаился */
	public static float hush() {
		return hush;
	}

	/** Во сколько раз тише погода и природа */
	public static float weather() {
		return Mth.lerp(indoors, 1, .28f) * Fright.quiet();
	}

	public static float nature(String path) {
		boolean alive = path.contains("animals") || path.contains("bird") || path.contains("cricket") || path.contains("owl") || path.contains("cicada") || path.contains("frog")
				|| path.contains("crow") || path.contains("dove") || path.contains("wolf");
		return Mth.lerp(indoors, 1, .35f) * (alive ? 1 - hush : 1 - .55f * hush) * Fright.quiet();
	}
}
