package ru.slaviki.horror.frost.client;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.LightLayer;
import ru.slaviki.horror.frost.FrostInit;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import ru.slaviki.horror.story.CageLampBlock;

final class Pillars {
	private static final List<BlockPos> lamps = new ArrayList<>();
	private static float strength;

	static void clear() {
		lamps.clear();
		strength = 0;
	}

	static void tick(Minecraft mc, boolean dawn) {
		var world = mc.level;
		var random = world.random;
		BlockPos center = mc.player.blockPosition();
		int t = Math.floorMod(world.getDayTime(), 24000);
		strength = Mth.clamp(Math.min(t - 12000, 24000 - t) / 900f, 0, 1);
		if (random.nextFloat() < strength) {
			var at = center.offset(random.nextInt(17) - 8, random.nextInt(8), random.nextInt(17) - 8);
			if (world.canSeeSky(at)) world.addParticle(ParticleTypes.END_ROD, at.getX() + random.nextDouble(), at.getY(), at.getZ() + random.nextDouble(), 0, -.013, 0);
		}
		// За секунду обходим двадцать узких полос вокруг игрока.
		int x = Math.floorMod(world.getGameTime(), 20) - 10;
		lamps.removeIf(pos -> !pos.closerThan(center, 16) || world.getBlockState(pos).getLightEmission() == 0);
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(x, -3, -10), center.offset(x, 9, 9))) {
			var state = world.getBlockState(pos);
			if (!dawn && state.is(BlockTags.LOGS) && random.nextInt(3500) == 0 && world.getBrightness(LightLayer.SKY, pos.east()) >= 9) {
				world.playLocalSound(pos, FrostInit.WOOD_CRACK, SoundSource.AMBIENT, .55f, .65f, false);
			}
			if (state.getLightEmission() > 0 && (state.getBlock() instanceof LanternBlock || state.getBlock() instanceof CageLampBlock
					|| state.is(Blocks.REDSTONE_LAMP) || state.is(Blocks.SEA_LANTERN)) && world.canSeeSky(pos.above(2))
					&& lamps.size() < 48 && !lamps.contains(pos)) lamps.add(pos.immutable());
		}
	}

	static void render(WorldRenderContext context) {
		if (lamps.isEmpty() || context.consumers() == null) return;
		var eye = context.camera().getPosition();
		var pose = context.matrixStack().last();
		var out = context.consumers().getBuffer(RenderType.lightning());
		for (var lamp : lamps) {
			var p = lamp.getCenter().subtract(eye);
			float x = (float) p.x, y = (float) p.y, z = (float) p.z;
			float dist = Mth.sqrt(x * x + z * z);
			if (dist < .1f) continue;
			for (int layer = 1; layer <= 5; layer++) {
				float dx = -z / dist * .07f * layer, dz = x / dist * .07f * layer;
				float top = y + 22 - 2 * layer;
				int a = (int) (strength * 35 / layer);
				out.addVertex(pose, x - dx, y, z - dz).setColor(255, 213, 148, a);
				out.addVertex(pose, x + dx, y, z + dz).setColor(255, 213, 148, a);
				out.addVertex(pose, x + dx, top, z + dz).setColor(242, 235, 211, 0);
				out.addVertex(pose, x - dx, top, z - dz).setColor(242, 235, 211, 0);
			}
		}
	}
}
