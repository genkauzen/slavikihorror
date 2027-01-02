package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Последняя ночь. Три вещи на плите - и до первого света должен дожить хотя бы один в пределах ZONE блоков от неё.
 * Умерший этой ночью больше не считается, даже если вернулся. Свечи вокруг плиты гаснут одна за другой - это часы.
 */
public final class Finale {
	public static final int ZONE = 60;
	/** Столько тиков у плиты может никого не быть: перезаход, вылет игры, короткая вылазка */
	public static final int GRACE = 20 * 60;
	public static final int RETRY = 3;
	/** Начать можно с темнотой и до полуночи, иначе хватило бы одной минуты перед рассветом */
	private static final int DUSK = 12500;
	private static final int MIDNIGHT = 18000;
	/** Тот же миг, когда у Night начинает светать */
	private static final int LIGHT = 22700;

	public interface Moment {
		void happened(ServerLevel level, BlockPos tomb);
	}

	private static Event<Moment> event() {
		return EventFactory.createArrayBacked(Moment.class, all -> (level, tomb) -> {
			for (Moment each : all) {
				each.happened(level, tomb);
			}
		});
	}

	/** Вещи легли на плиту, ночь началась */
	public static final Event<Moment> BEGIN = event();
	/** Дожили: он изгнан */
	public static final Event<Moment> DAWN = event();
	/** Не дожил никто */
	public static final Event<Moment> FAIL = event();

	private boolean active;
	private long started;
	private long until;
	private int empty;
	private long retryDay;
	private int candles;
	private final Set<UUID> fallen = new HashSet<>();

	public static boolean dark(ServerLevel level) {
		long time = Math.floorMod(level.getDayTime(), 24000L);
		return time >= DUSK && time <= MIDNIGHT;
	}

	/** Начать последнюю ночь. false - уже идёт, уже выиграно, не ночь или неизвестно, где плита. */
	public static boolean start(ServerLevel level) {
		return Story.of(level).begin(level);
	}

	public static boolean active(ServerLevel level) {
		return Story.of(level).finale().active;
	}

	public boolean active() {
		return active;
	}

	/** День, с которого можно пробовать снова */
	public long retryDay() {
		return retryDay;
	}

	void begin(ServerLevel level, BlockPos tomb) {
		active = true;
		empty = 0;
		candles = 0;
		fallen.clear();
		started = level.getDayTime();
		until = Math.floorDiv(started, 24000L) * 24000L + LIGHT;
		List<BlockPos> all = candles(level, tomb);
		all.forEach(pos -> light(level, pos, true));
		level.playSound(null, tomb, StoryInit.STONE, SoundSource.BLOCKS, 2, .4f);
		tell(level, tomb, "finale_begin");
		BEGIN.invoker().happened(level, tomb);
	}

	void died(ServerLevel level, ServerPlayer player, BlockPos tomb) {
		if (active) {
			fallen.add(player.getUUID());
			player.displayClientMessage(Component.translatable("message.slaviki_story.finale_fallen"), false);
		}
	}

	/** Погибший этой ночью плиту уже не держит */
	public boolean counts(ServerPlayer player) {
		return !fallen.contains(player.getUUID());
	}

	private boolean stands(ServerLevel level, ServerPlayer player, BlockPos tomb) {
		return player.isAlive() && !player.isSpectator() && player.level() == level && !fallen.contains(player.getUUID())
				&& player.position().distanceToSqr(tomb.getCenter()) <= ZONE * ZONE;
	}

	/** Раз в секунду, пока идёт ночь */
	void tick(ServerLevel level, Story story, BlockPos tomb, int step) {
		if (!active) {
			return;
		}
		boolean anyone = level.getServer().getPlayerList().getPlayers().stream().anyMatch(player -> stands(level, player, tomb));
		if (level.getDayTime() >= until) {
			end(level, story, tomb, anyone);
			return;
		}
		empty = anyone ? 0 : empty + step;
		if (empty >= GRACE) {
			end(level, story, tomb, false);
			return;
		}
		clock(level, tomb);
	}

	private void end(ServerLevel level, Story story, BlockPos tomb, boolean won) {
		active = false;
		if (ru.slaviki.horror.park.Atlas.live(level, tomb)) {
			candles(level, tomb).forEach(pos -> light(level, pos, won));
		}
		if (won) {
			tell(level, tomb, "finale_dawn");
			story.finished(level, true);
			DAWN.invoker().happened(level, tomb);
		} else {
			retryDay = Story.day(level) + RETRY;
			tell(level, tomb, "finale_fail");
			story.finished(level, false);
			FAIL.invoker().happened(level, tomb);
		}
	}

	/** Гасит свечи по одной: сколько горит, столько осталось ночи */
	private void clock(ServerLevel level, BlockPos tomb) {
		if (!ru.slaviki.horror.park.Atlas.live(level, tomb)) {
			return;
		}
		List<BlockPos> all = candles(level, tomb);
		int out = (int) (all.size() * (level.getDayTime() - started) / Math.max(1, until - started));
		if (out == candles) {
			return;
		}
		candles = out;
		for (int i = 0; i < out && i < all.size(); i++) {
			if (level.getBlockState(all.get(i)).getValue(CandleBlock.LIT)) {
				light(level, all.get(i), false);
				level.playSound(null, all.get(i), StoryInit.CANDLE, SoundSource.BLOCKS, .8f, .7f);
			}
		}
	}

	/** Свечи вокруг плиты по кругу */
	private static List<BlockPos> candles(ServerLevel level, BlockPos tomb) {
		List<BlockPos> all = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(tomb.offset(-5, -1, -5), tomb.offset(5, 3, 5))) {
			if (ru.slaviki.horror.park.Atlas.live(level, pos) && level.getBlockState(pos).getBlock() instanceof CandleBlock) {
				all.add(pos.immutable());
			}
		}
		all.sort(Comparator.comparingDouble((BlockPos pos) -> Math.atan2(pos.getZ() - tomb.getZ(), pos.getX() - tomb.getX())).thenComparing(BlockPos::getY));
		return all;
	}

	private static void light(ServerLevel level, BlockPos pos, boolean on) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof CandleBlock && state.getValue(CandleBlock.LIT) != on) {
			level.setBlock(pos, state.setValue(CandleBlock.LIT, on), 3);
		}
	}

	private static void tell(ServerLevel level, BlockPos tomb, String key) {
		for (ServerPlayer player : level.players()) {
			if (player.position().distanceToSqr(tomb.getCenter()) <= ZONE * ZONE * 4) {
				player.displayClientMessage(Component.translatable("message.slaviki_story." + key), true);
			}
		}
	}

	CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putBoolean("Active", active);
		tag.putLong("Started", started);
		tag.putLong("Until", until);
		tag.putInt("Empty", empty);
		tag.putLong("Retry", retryDay);
		tag.putInt("Candles", candles);
		ListTag list = new ListTag();
		fallen.forEach(id -> list.add(NbtUtils.createUUID(id)));
		tag.put("Fallen", list);
		return tag;
	}

	void load(CompoundTag tag) {
		active = tag.getBoolean("Active");
		started = tag.getLong("Started");
		until = tag.getLong("Until");
		empty = tag.getInt("Empty");
		retryDay = tag.getLong("Retry");
		candles = tag.getInt("Candles");
		tag.getList("Fallen", Tag.TAG_INT_ARRAY).forEach(id -> fallen.add(NbtUtils.loadUUID(id)));
	}
}
