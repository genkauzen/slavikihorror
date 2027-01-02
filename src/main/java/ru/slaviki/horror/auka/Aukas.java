package ru.slaviki.horror.auka;

import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.api.Voices;
import ru.slaviki.horror.intruder.Budget;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.Memory;
import ru.slaviki.horror.intruder.Party;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.night.Night;

/**
 * Ауки: ночные наросты на стволах, которые запоминают шум и позже его повторяют. Сами безвредны, но всё, что слышат они, слышит и он.
 * Утром их нет.
 */
public final class Aukas extends SavedData {
	public static final Block BLOCK = Registry.register(BuiltInRegistries.BLOCK, id("auka"),
			new AukaBlock(BlockBehaviour.Properties.of().mapColor(net.minecraft.world.level.material.MapColor.PODZOL).strength(1.6f).sound(SoundType.WOOD).noOcclusion().noCollission()));
	public static final Item RESIN = Registry.register(BuiltInRegistries.ITEM, id("resin"), new Item(new Item.Properties()));

	/** Слышит на столько блоков, замолкает, когда человек ближе */
	static final double HEARS = 12, SHY = 5;
	/** Ошибка, с которой он узнаёт о вас от неё */
	private static final double RUMOR = 10;
	private static final int REMEMBERS = 6, REPEATS = 3;
	static final int SOONEST = 20 * 20, LATEST = 20 * 90;
	private static final double NEAR = 18, FAR = 40;

	/** Что и когда повторить. voice - чей голос, null - обычный звук. */
	private record Memo(Echo echo, UUID voice, long due) {
	}

	private static final class Auka {
		final ArrayDeque<Memo> memos = new ArrayDeque<>();
		long until;
		int repeated;
		/** Что звучит прямо сейчас: сколько ударов осталось и когда следующий */
		Echo now;
		int left;
		long next;

		Auka(long until) {
			this.until = until;
		}
	}

	private final Map<BlockPos, Auka> all = new LinkedHashMap<>();
	/** Кто этой ночью уже слышал сам себя */
	private final Set<UUID> spoken = new HashSet<>();
	private final Map<UUID, Vec3> feet = new HashMap<>();
	private long spokenOn = -1, nextAt;

	private static ResourceLocation id(String name) {
		return ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, name);
	}

	public static void init() {
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.INGREDIENTS).register(tab -> tab.addAfter(Items.HONEYCOMB, RESIN));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.tickRateManager().runsNormally()) {
				long since = System.nanoTime();
				of(server.overworld()).tick(server.overworld());
				Budget.spent(Budget.Part.SIGNS, server.getTickCount(), since);
			}
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (level instanceof ServerLevel server && !state.is(BLOCK)) {
				of(server).heard(server, pos.getCenter(), player, Echo.broken(state));
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level instanceof ServerLevel server && !player.isSpectator()) {
				Echo echo = Echo.used(level.getBlockState(hit.getBlockPos()));
				if (echo == null && player.getItemInHand(hand).is(Items.TORCH)) {
					echo = Echo.TORCH;
				}
				of(server).heard(server, hit.getLocation(), player, echo);
			}
			return InteractionResult.PASS;
		});
		// голос рядом: вернётся своим же голосом, если он уже записан
		Noise.listen((level, at, source, loudness) -> {
			if (level == level.getServer().overworld() && source instanceof ServerPlayer player && loudness >= 6 && Voices.Bank.get() != Voices.NONE) {
				of(level).spoke(level, at, player);
			}
		});
	}

	public static Aukas of(ServerLevel level) {
		return level.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Aukas::new, Aukas::load, null), "slavikihorror_aukas");
	}

	private static boolean dark(ServerLevel level) {
		return Night.daylight(level.getDayTime()) < .25f;
	}

	void tick(ServerLevel level) {
		long now = level.getGameTime();
		if (all.isEmpty() && now % 100 != 0) {
			return;
		}
		if (now % 10 == 0 && !all.isEmpty()) {
			steps(level);
		}
		boolean night = dark(level);
		for (Iterator<Map.Entry<BlockPos, Auka>> each = all.entrySet().iterator(); each.hasNext(); ) {
			var entry = each.next();
			BlockPos pos = entry.getKey();
			Auka auka = entry.getValue();
			if (auka.now == null && now % 10 != 0 || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) {
				continue;      // участок спит: разберётся, когда проснётся
			}
			BlockState state = level.getBlockState(pos);
			if (!state.is(BLOCK)) {
				each.remove();
				setDirty();
				continue;
			}
			boolean gone = !night || now > auka.until;
			// утром убирается всегда, а ночью - пока на неё никто не смотрит
			if (gone && (!night || !Sight.anyoneSees(level, pos.getCenter()))) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
				each.remove();
				setDirty();
				continue;
			}
			speak(level, pos, state, auka, now);
		}
		if (night && now % 100 == 0 && now >= nextAt) {
			nextAt = now + 20 * (40 + level.random.nextInt(80));
			grow(level);
		}
	}

	private void speak(ServerLevel level, BlockPos pos, BlockState state, Auka auka, long now) {
		boolean shy = hushed(level, pos);
		if (auka.now != null) {
			if (shy || auka.left <= 0 && now >= auka.next) {
				auka.now = null;
				level.setBlock(pos, state.setValue(AukaBlock.OPEN, false), 2);
			} else if (now >= auka.next && auka.left > 0) {
				auka.left--;
				auka.next = now + (auka.left > 0 ? auka.now.every + level.random.nextInt(3) : 14);
				level.playSound(null, pos, auka.now.sound, SoundSource.BLOCKS, auka.now.volume, .92f + level.random.nextFloat() * .1f);
			}
			return;
		}
		Memo memo = auka.memos.peekFirst();
		if (memo == null || now < memo.due || shy) {
			return;
		}
		if (level.getNearestPlayer(pos.getX(), pos.getY(), pos.getZ(), 48, false) == null) {
			return;       // повторять некому
		}
		auka.memos.removeFirst();
		if (auka.repeated++ >= REPEATS) {
			auka.repeated = 0;
			auka.memos.clear();
			return;
		}
		if (memo.voice != null) {
			// говорит голосом хозяина только остальным. Сам он слышит лишь стук по дереву с той же стороны
			ServerPlayer near = level.players().stream().filter(p -> !p.isSpectator() && !p.getUUID().equals(memo.voice) && p.position().closerThan(pos.getCenter(), 48))
					.min(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(pos.getCenter()))).orElse(null);
			int length = near == null ? 0 : Voices.Bank.get().play(level, memo.voice, EnumSet.of(Voices.Mood.CALL, Voices.Mood.COME, Voices.Mood.CALM), pos.getCenter(), near, .7f);
			ServerPlayer owner = level.getServer().getPlayerList().getPlayer(memo.voice);
			if (owner != null && owner.level() == level && owner.position().closerThan(pos.getCenter(), 48)) {
				owner.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(Echo.WOOD.sound), SoundSource.BLOCKS,
						pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, .8f, .9f, level.random.nextLong()));
			}
			if (length == 0) {
				return;
			}
			auka.left = 0;
			auka.next = now + length;
			auka.now = Echo.DOOR;      // только держит рот открытым
		} else {
			auka.now = memo.echo;
			auka.left = memo.echo.times;
			auka.next = now;
		}
		level.setBlock(pos, state.setValue(AukaBlock.OPEN, true), 2);
	}

	/** Молчит, пока рядом человек или огонь */
	private static boolean hushed(ServerLevel level, BlockPos pos) {
		return level.getBrightness(LightLayer.BLOCK, pos) >= 11 || level.getNearestPlayer(pos.getX() + .5, pos.getY(), pos.getZ() + .5, SHY, false) != null;
	}

	/** Рядом с ней шумнули. null - такого звука она не знает, но ему всё равно передаст. */
	void heard(ServerLevel level, Vec3 at, Player who, Echo echo) {
		if (all.isEmpty() || level != level.getServer().overworld() || who.isSpectator()) {
			return;
		}
		all.forEach((pos, auka) -> {
			if (!at.closerThan(pos.getCenter(), HEARS) || hushed(level, pos) && level.getBrightness(LightLayer.BLOCK, pos) >= 11) {
				return;
			}
			auka.until = Math.max(auka.until, life(level));
			if (echo != null && auka.memos.size() < REMEMBERS && (auka.memos.isEmpty() || auka.memos.peekLast().echo != echo)) {
				auka.memos.addLast(new Memo(echo, null, due(level, auka)));
			}
			rumor(level, at, who);
		});
	}

	private void spoke(ServerLevel level, Vec3 at, ServerPlayer who) {
		if (all.isEmpty()) {
			return;
		}
		long day = Night.day(level.getDayTime());
		if (day != spokenOn) {
			spokenOn = day;
			spoken.clear();
		}
		all.forEach((pos, auka) -> {
			if (at.closerThan(pos.getCenter(), HEARS)) {
				rumor(level, at, who);
				if (spoken.add(who.getUUID())) {
					auka.memos.addFirst(new Memo(null, who.getUUID(), due(level, auka)));
				}
			}
		});
	}

	private static long due(ServerLevel level, Auka auka) {
		long now = level.getGameTime();
		return now + SOONEST + level.random.nextInt(LATEST - SOONEST);
	}

	private static long life(ServerLevel level) {
		return level.getGameTime() + 20 * (120 + level.random.nextInt(180));
	}

	private static void rumor(ServerLevel level, Vec3 at, Player who) {
		Director director = Director.of(level.getServer());
		if (director != null && who instanceof ServerPlayer player) {
			director.rumor(player, at, RUMOR);
		}
	}

	/** Шаги по снегу: игра о них никому не скажет, поэтому смотрим сами, и только рядом с наростом */
	private void steps(ServerLevel level) {
		for (ServerPlayer player : level.players()) {
			Vec3 at = player.position(), was = feet.put(player.getUUID(), at);
			if (was == null || player.isShiftKeyDown() || !player.onGround() || was.distanceToSqr(at) < .5 || was.distanceToSqr(at) > 100) {
				continue;
			}
			if (player.getInBlockState().is(Blocks.SNOW) || player.getBlockStateOn().is(BlockTags.SNOW)) {
				heard(level, at, player, Echo.SNOW);
			}
		}
	}

	/** Сорвали: смола достаётся, но треск слышно далеко */
	void torn(ServerLevel level, BlockPos pos, Player player) {
		all.remove(pos);
		setDirty();
		Noise.make(level, pos.getCenter(), player, 24);
	}

	private void grow(ServerLevel level) {
		List<ServerPlayer> people = Party.active(level);
		if (people.isEmpty() || Memory.of(level).phase(level) < 1 || all.keySet().stream().filter(level::isLoaded).count() >= Party.aukas(people.size())) {
			return;
		}
		ServerPlayer player = people.get(level.random.nextInt(people.size()));
		for (int i = 0; i < 60; i++) {
			double angle = level.random.nextDouble() * Math.PI * 2, far = NEAR + level.random.nextDouble() * (FAR - NEAR);
			BlockPos column = BlockPos.containing(player.getX() + Math.cos(angle) * far, 0, player.getZ() + Math.sin(angle) * far);
			if (level.isPositionEntityTicking(column.atY(player.getBlockY())) && plant(level, column)) {
				return;
			}
		}
	}

	/** Вырастить на стволе в этой колонке. false - дерева нет или его видят */
	private boolean plant(ServerLevel level, BlockPos column) {
		BlockPos.MutableBlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below().mutable();
		if (!level.getBlockState(at).is(BlockTags.LOGS)) {
			return false;
		}
		while (level.getBlockState(at).is(BlockTags.LOGS)) {
			at.move(Direction.DOWN);
		}
		BlockPos trunk = at.above(2);
		if (!level.getBlockState(trunk).is(BlockTags.LOGS)) {
			return false;
		}
		Direction face = Direction.Plane.HORIZONTAL.getRandomDirection(level.random);
		return !Sight.anyoneSees(level, trunk.relative(face).getBottomCenter()) && place(level, trunk.relative(face), face);
	}

	/** Посадить на боковую грань. Для роста, команды и тестов. */
	public boolean place(ServerLevel level, BlockPos pos, Direction face) {
		BlockState state = BLOCK.defaultBlockState().setValue(AukaBlock.FACING, face);
		if (!level.getBlockState(pos).isAir() || !state.canSurvive(level, pos)) {
			return false;
		}
		level.setBlock(pos, state, 3);
		all.put(pos.immutable(), new Auka(life(level)));
		setDirty();
		return true;
	}

	/** Есть ли нарост не дальше radius: рядом с ним двойник и приманка охотнее играют */
	public boolean near(Vec3 at, double radius) {
		return all.keySet().stream().anyMatch(pos -> at.closerThan(pos.getCenter(), radius));
	}

	/** Для тестов: через сколько тиков отзовётся, -1 - нечем */
	long waits(ServerLevel level, BlockPos pos) {
		Auka auka = all.get(pos);
		return auka == null || auka.memos.isEmpty() ? -1 : auka.memos.peekFirst().due - level.getGameTime();
	}

	/** Для тестов и съёмки: всё, что помнит, повторить сейчас */
	public void hurry(ServerLevel level) {
		all.values().forEach(auka -> {
			List<Memo> memos = List.copyOf(auka.memos);
			auka.memos.clear();
			memos.forEach(m -> auka.memos.add(new Memo(m.echo, m.voice, level.getGameTime())));
		});
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putLongArray("at", all.keySet().stream().mapToLong(BlockPos::asLong).toArray());
		return tag;
	}

	static Aukas load(CompoundTag tag, HolderLookup.Provider registries) {
		Aukas aukas = new Aukas();
		for (long at : tag.getLongArray("at")) {
			aukas.all.put(BlockPos.of(at), new Auka(0));      // после перезапуска доживают, пока на них не перестанут смотреть
		}
		return aukas;
	}
}
