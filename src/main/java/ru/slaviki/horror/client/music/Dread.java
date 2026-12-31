package ru.slaviki.horror.client.music;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.client.atmos.Shelter;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.night.Storm;

/**
 * Жуткий фон вместо музыки. Гул приходит волнами и уходит: постоянный перестают замечать. В шторм чаще, снаружи громче, дома почти не слышен.
 * Главное правило: когда Intruder совсем рядом, гул не нарастает, а обрывается. Внезапная тишина и есть он.
 */
public final class Dread {
	private static final SoundEvent DRONE = event("dread.drone"), GROAN = event("dread.groan");
	private static final RandomSource RANDOM = RandomSource.create();
	private static final int RISE = 20 * 5;
	private static Hum hum;
	private static int rest = 20 * 60;
	private static long groaned;
	private static final int GROANS = 20 * 70;

	private Dread() {
	}

	private static SoundEvent event(String name) {
		return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, name));
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level == null || mc.player == null) {
				hum = null;
				rest = 20 * 60;
			} else if (!mc.isPaused() && !mc.player.isCreative() && !mc.player.isSpectator()) {
				tick(mc);
			}
		});
	}

	private static float mood(Minecraft mc) {
		return mc.level.dimensionType().hasSkyLight() ? Storm.mood(Night.daylight(mc.level.getDayTime()), Storm.force(mc.level, 1), Shelter.indoors()) : 0;
	}

	private static void tick(Minecraft mc) {
		float mood = mood(mc);
		if (hum != null && hum.isStopped()) {
			hum = null;
			rest = Storm.pause(mood, RANDOM.nextFloat());
		}
		if (hum == null && mood > .12f && Shelter.hush() < .2f && --rest <= 0) {
			hum = new Hum();
			mc.getSoundManager().play(hum);
		}
		// где-то в шторме стонет железо
		long now = mc.level.getGameTime(), part = now / GROANS;
		// время и сторона из часов мира: двое рядом слышат один и тот же стон
		RandomSource same = RandomSource.create(part * 6151 + 5);
		if (part != groaned && now % GROANS >= same.nextInt(GROANS - 400) && Storm.force(mc.level, 1) > .5f && Shelter.hush() < .2f) {
			groaned = part;
			double angle = same.nextDouble() * Math.PI * 2;
			Vec3 at = mc.player.position().add(Math.cos(angle) * 18, 7, Math.sin(angle) * 18);
			mc.getSoundManager().play(new SimpleSoundInstance(GROAN, SoundSource.AMBIENT, Mth.lerp(Shelter.indoors(), .8f, .3f), .55f + same.nextFloat() * .2f, RANDOM, at.x, at.y, at.z));
		}
	}

	private static final class Hum extends AbstractTickableSoundInstance {
		private int age;
		private float level;

		Hum() {
			super(DRONE, SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
			relative = true;
			attenuation = Attenuation.NONE;
			pitch = .62f + RANDOM.nextFloat() * .16f;
			volume = .001f;
		}

		@Override
		public void tick() {
			Minecraft mc = Minecraft.getInstance();
			if (mc.player == null || mc.level == null) {
				stop();
				return;
			}
			age++;
			boolean near = Shelter.hush() > .4f;
			level += near ? -1f / 12 : 1f / RISE;        // обрывается за полсекунды
			level = Mth.clamp(level, 0, 1);
			if (near && level == 0 || age > 20 && !mc.getSoundManager().isActive(this)) {
				stop();
				return;
			}
			volume = Math.max(.001f, level * level * mood(mc));
		}
	}
}
