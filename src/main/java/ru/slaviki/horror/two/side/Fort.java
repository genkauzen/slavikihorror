package ru.slaviki.horror.two.side;

import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.TwoInit;

/**
 * Снежная крепость в «Ёлочке». Снеговики идут к флагу, только пока на них никто не смотрит. Попали снежком - снеговик отлетает на старт.
 * Дошёл до флага - все на места, счёт пополам.
 */
final class Fort extends Side {
	private static final String TAG = "slaviki_side.fort";
	private static final int NEED = 10, COUNT = 4;
	private static final int[][] STARTS = {{14, 0}, {-14, 3}, {2, 15}, {-3, -15}};

	Fort() {
		super("fort", Place.YOLOCHKA, "arm", "fight");
	}

	private BlockPos flag() {
		return local("camp_flag", 0, 1, 0);
	}

	private BlockPos pile() {
		return local("camp_flag", 3, 0, 3);
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		return points("pile", pile());
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		if (s.hold(player, id + spot, 15)) {
			s.give(player, item("minecraft:snowball", 16));
			s.sound(pos, SoundEvents.SNOW_PLACE, 1, 1);
			if (step.equals("arm")) {
				s.next();
			}
		}
		return true;
	}

	private List<SnowGolem> golems(Scene s) {
		return s.level.getEntitiesOfClass(SnowGolem.class, new AABB(flag()).inflate(30, 12, 30), g -> g.getTags().contains(TAG));
	}

	private Vec3 start(Scene s, int i) {
		BlockPos flag = flag();
		return s.ground(flag.getX() + STARTS[i][0], flag.getZ() + STARTS[i][1]).getBottomCenter();
	}

	private void muster(Scene s, List<SnowGolem> there) {
		for (int i = 0; i < COUNT; i++) {
			int n = i;
			if (there.stream().anyMatch(g -> g.getTags().contains(TAG + n))) {
				continue;
			}
			SnowGolem golem = EntityType.SNOW_GOLEM.create(s.level);
			if (golem == null) {
				continue;
			}
			golem.moveTo(start(s, i));
			golem.setNoAi(true);
			golem.setPersistenceRequired();
			golem.addTag(TAG);
			golem.addTag(TAG + i);
			s.level.addFreshEntity(golem);
		}
	}

	@Override
	protected void tick(Scene s, String step) {
		if (!step.equals("fight") || !s.loaded(flag()) || s.near(flag(), 40).isEmpty()) {
			return;
		}
		List<SnowGolem> golems = golems(s);
		if (s.every(20)) {
			muster(s, golems);
		}
		for (SnowGolem golem : golems) {
			int i = golem.getTags().stream().filter(t -> t.length() == TAG.length() + 1 && t.startsWith(TAG)).mapToInt(t -> t.charAt(TAG.length()) - '0').findFirst().orElse(0);
			if (golem.hurtTime > 0 || !golem.isAlive()) {
				golem.hurtTime = 0;
				golem.setHealth(golem.getMaxHealth());
				puff(s, ParticleTypes.SNOWFLAKE, golem.blockPosition().above(), 20, .4);
				s.sound(golem.blockPosition(), SoundEvents.SNOW_GOLEM_HURT, 1, 1.2f);
				golem.moveTo(start(s, i));
				if (s.add("hits") >= NEED) {
					s.next();
					return;
				}
				continue;
			}
			if (watched(s, golem)) {
				continue;
			}
			Vec3 to = flag().getBottomCenter(), way = to.subtract(golem.position()).multiply(1, 0, 1);
			if (way.length() < 2) {
				lose(s, golems);
				return;
			}
			Vec3 step3 = golem.position().add(way.normalize().scale(.22));
			BlockPos ground = s.ground((int) Math.floor(step3.x), (int) Math.floor(step3.z));
			float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z));
			golem.moveTo(step3.x, ground.getY(), step3.z, yaw, 0);
			golem.setYHeadRot(yaw);
			golem.setYBodyRot(yaw);
		}
	}

	private static boolean watched(Scene s, SnowGolem golem) {
		Vec3 at = golem.position().add(0, 1.4, 0);
		for (ServerPlayer player : s.crew) {
			Vec3 to = at.subtract(player.getEyePosition());
			if (to.length() < 40 && to.normalize().dot(player.getLookAngle()) > .6 && player.hasLineOfSight(golem)) {
				return true;
			}
		}
		return false;
	}

	private void lose(Scene s, List<SnowGolem> golems) {
		s.here().putInt("hits", s.get("hits") / 2);
		s.sound(flag(), TwoInit.HANDLE, 1.5f, .6f);
		s.near(flag(), 30).forEach(p -> s.tell(p, "fort.lost"));
		golems.forEach(golem -> golem.discard());
		muster(s, List.of());
	}

	@Override
	protected int[] count(Scene s, String step) {
		return step.equals("fight") ? new int[]{s.get("hits"), NEED} : null;
	}

	@Override
	protected void reward(Scene s) {
		all(s, "slaviki_wear:red_hat");
		all(s, "slaviki_wear:green_scarf");
		one(s, item("minecraft:cookie", 16));
		s.radio(40, "vera", "fort.end");
	}

	@Override
	protected void clean(Scene s) {
		golems(s).forEach(golem -> golem.discard());
	}
}
