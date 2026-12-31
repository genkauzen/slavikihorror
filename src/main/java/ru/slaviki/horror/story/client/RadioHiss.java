package ru.slaviki.horror.story.client;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.story.StoryInit;

/** Тихая петля эфира у включённой станции. Дальность 6 блоков задана в sounds.json. */
final class RadioHiss extends AbstractTickableSoundInstance {
	private static final Map<BlockPos, RadioHiss> PLAYING = new HashMap<>();
	private final Level level;
	private final BlockPos pos;

	private RadioHiss(Level level, BlockPos pos) {
		super(StoryInit.HISS, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
		this.level = level;
		this.pos = pos.immutable();
		x = pos.getX() + .5;
		y = pos.getY() + .5;
		z = pos.getZ() + .5;
		looping = true;
		volume = .5f;
	}

	/** Каждый тик клиента от блока станции */
	static void at(Level level, BlockPos pos) {
		Minecraft mc = Minecraft.getInstance();
		if (!RadioBlock.hears(level.getBlockState(pos)) || mc.player == null || mc.player.distanceToSqr(pos.getCenter()) > 8 * 8) {
			return;
		}
		RadioHiss old = PLAYING.get(pos);
		if (old == null || old.level != level || old.isStopped() || !mc.getSoundManager().isActive(old)) {
			RadioHiss next = new RadioHiss(level, pos);
			PLAYING.put(next.pos, next);
			mc.getSoundManager().play(next);
		}
	}

	@Override
	public void tick() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != level || !RadioBlock.hears(level.getBlockState(pos)) || mc.player == null || mc.player.distanceToSqr(pos.getCenter()) > 10 * 10) {
			stop();
			PLAYING.remove(pos, this);
		}
	}
}
