package ru.slaviki.horror.intruder;

import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.phys.Vec3;

/** Ручных зверей он не обманет: собака ворчит на него сквозь стену и на чужое лицо тоже, кошка шипит и уходит, лошадь встаёт на дыбы. Сами не нападают. */
final class Pets {
	private static final double SMELLS = 14;
	private static final int EVERY = 20 * 3, REARS = 20 * 7;

	private Pets() {
	}

	static List<TamableAnimal> near(ServerLevel level, Intruder me) {
		return level.getEntitiesOfClass(TamableAnimal.class, me.getBoundingBox().inflate(SMELLS),
				pet -> pet.isTame() && (pet instanceof Wolf || pet instanceof Cat) && pet.isAlive() && pet.distanceToSqr(me) < SMELLS * SMELLS);
	}

	/** Ручная лошадь чует дальше собаки, а в метель ещё дальше: ветер несёт запах, и видеть ей не надо */
	static List<AbstractHorse> horses(ServerLevel level, Intruder me) {
		double far = level.isThundering() ? 40 : 22;
		return level.getEntitiesOfClass(AbstractHorse.class, me.getBoundingBox().inflate(far), horse -> horse.isTamed() && horse.isAlive() && horse.distanceToSqr(me) < far * far);
	}

	static void tick(ServerLevel level, Intruder me) {
		if (level.getGameTime() % 5 != 0) {
			return;
		}
		for (AbstractHorse horse : horses(level, me)) {
			horse.getLookControl().setLookAt(me, 40, 40);
			if (Math.floorMod(level.getGameTime() + horse.getId() * 5L, REARS) == 0) {
				horse.makeMad();
			}
		}
		for (TamableAnimal pet : near(level, me)) {
			pet.getLookControl().setLookAt(me, 60, 60);
			if (pet.getTarget() == me) {
				pet.setTarget(null);
			}
			if (Math.floorMod(level.getGameTime() + pet.getId() * 5L, EVERY) != 0) {
				continue;
			}
			level.playSound(null, pet, pet instanceof Wolf ? SoundEvents.WOLF_GROWL : SoundEvents.CAT_HISS, SoundSource.NEUTRAL, .9f, 1);
			if (!pet.isOrderedToSit() && pet.distanceToSqr(me) < 9 * 9) {
				Vec3 away = pet.position().add(pet.position().subtract(me.position()).multiply(1, 0, 1).normalize().scale(6));
				pet.getNavigation().moveTo(away.x, away.y, away.z, 1.1);
			}
		}
	}
}
