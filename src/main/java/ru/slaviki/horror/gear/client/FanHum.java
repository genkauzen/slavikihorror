package ru.slaviki.horror.gear.client;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import ru.slaviki.horror.gear.FanEntity;
import ru.slaviki.horror.gear.Things;

/** Гул вентилятора: набирает ход и стихает вместе с лопастями */
final class FanHum extends AbstractTickableSoundInstance {
	private static final Map<BlockPos, FanHum> PLAYING = new HashMap<>();
	private static final double HEARS = 9;
	private final Level level;
	private final BlockPos pos;

	private FanHum(Level level, BlockPos pos, float speed) {
		super(Things.FAN_LOOP, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
		this.level = level;
		this.pos = pos.immutable();
		x = pos.getX() + .5;
		y = pos.getY() + .5;
		z = pos.getZ() + .5;
		looping = true;
		runs(speed);
	}

	private void runs(float speed) {
		volume = .85f * speed;
		pitch = .6f + .45f * speed;
	}

	/** Каждый тик клиента от самого вентилятора */
	static void at(FanEntity fan) {
		Minecraft mc = Minecraft.getInstance();
		BlockPos pos = fan.getBlockPos();
		if (fan.speed() < .05f || mc.player == null || mc.player.distanceToSqr(pos.getCenter()) > HEARS * HEARS) {
			return;
		}
		FanHum old = PLAYING.get(pos);
		if (old == null || old.level != fan.getLevel() || old.isStopped() || !mc.getSoundManager().isActive(old)) {
			FanHum next = new FanHum(fan.getLevel(), pos, fan.speed());
			PLAYING.put(next.pos, next);
			mc.getSoundManager().play(next);
		}
	}

	@Override
	public void tick() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != level || mc.player == null || mc.player.distanceToSqr(pos.getCenter()) > (HEARS + 2) * (HEARS + 2)
				|| !(level.getBlockEntity(pos) instanceof FanEntity fan) || fan.speed() < .04f) {
			stop();
			PLAYING.remove(pos, this);
			return;
		}
		runs(fan.speed());
	}
}
