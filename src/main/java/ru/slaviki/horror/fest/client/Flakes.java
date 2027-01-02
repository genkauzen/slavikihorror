package ru.slaviki.horror.fest.client;

import net.fabricmc.fabric.api.client.particle.v1.FabricSpriteProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/** Свои частицы: снегири с синицами и пар изо рта. */
final class Flakes {
	private Flakes() {
	}

	/** Сидит на снегу, подпрыгивает; человек рядом - вспархивает и улетает прочь. */
	static final class Bird extends TextureSheetParticle {
		private final SpriteSet sprites;
		private boolean flying;

		private Bird(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
			super(level, x, y, z);
			this.sprites = sprites;
			lifetime = 500 + random.nextInt(500);
			quadSize = .14f;
			gravity = 0;
			hasPhysics = false;
			xd = yd = zd = 0;
			setSprite(sprites.get(0, 1));
		}

		static ParticleProvider<SimpleParticleType> provider(FabricSpriteProvider sprites) {
			return (type, level, x, y, z, dx, dy, dz) -> new Bird(level, x, y, z, sprites);
		}

		@Override
		public void tick() {
			xo = x;
			yo = y;
			zo = z;
			if (++age >= lifetime) {
				remove();
				return;
			}
			if (!flying) {
				Player near = level.getNearestPlayer(x, y, z, 5, false);
				if (near != null) {
					flying = true;
					double a = Math.atan2(z - near.getZ(), x - near.getX()) + (random.nextDouble() - .5);
					xd = Math.cos(a) * .22;
					zd = Math.sin(a) * .22;
					yd = .16;
					lifetime = age + 70;
				} else if (random.nextInt(30) == 0) {
					// прыг-скок
					setPos(x + (random.nextDouble() - .5) * .25, y, z + (random.nextDouble() - .5) * .25);
				}
				return;
			}
			yd += Mth.sin(age * 1.1f) * .02 - .001;
			move(xd, yd, zd);
			alpha = Math.min(1, (lifetime - age) / 15f);
			setSprite(sprites.get(age / 2 % 2, 1));
		}

		@Override
		public ParticleRenderType getRenderType() {
			return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
		}
	}

	static final class Breath extends TextureSheetParticle {
		private Breath(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites) {
			super(level, x, y, z);
			xd = dx;
			yd = dy;
			zd = dz;
			lifetime = 22 + random.nextInt(8);
			quadSize = .05f;
			alpha = .3f;
			friction = .9f;
			gravity = -.01f;
			hasPhysics = false;
			pickSprite(sprites);
		}

		static ParticleProvider<SimpleParticleType> provider(FabricSpriteProvider sprites) {
			return (type, level, x, y, z, dx, dy, dz) -> new Breath(level, x, y, z, dx, dy, dz, sprites);
		}

		@Override
		public void tick() {
			super.tick();
			quadSize += .006f;
			alpha = .3f * (1 - age / (float) lifetime);
		}

		@Override
		public ParticleRenderType getRenderType() {
			return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
		}
	}
}
