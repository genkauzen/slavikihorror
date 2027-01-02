package ru.slaviki.horror.night;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.frost.Climate;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.park.Land;

/**
 * Погода по дням вместо случайной: через день ясно, часто идёт снег, раз в несколько дней к вечеру приходит шторм.
 * Перед штормом минута простого снегопада, чтобы успеть домой. Зимой вместо любого дождя валит густой снег, вместо грозы метель.
 * Выводится из зерна мира и номера дня, поэтому ничего не хранит. Клиенту хватает ванильных уровней дождя и грозы.
 */
public final class Storm {
	public enum Sky { CLEAR, RAIN, STORM }

	/** Дождь, а с тика storm - шторм. Время в тиках от начала дня, конец может уйти в следующие сутки. */
	public record Front(int from, int storm, int to) {
	}

	private static final int CALM = 1200;
	private static final float STORMS = .38f, SNOWS = .34f;
	/** Сколько слоёв снега наметает: за снегопад и за метель. Следы видны на любом */
	private static final int FALLEN = 2, DRIFTED = 4;
	private static Sky last;
	private static boolean lastBlizzard;

	private Storm() {
	}

	public static void init() {
		PayloadTypeRegistry.playS2C().register(Turn.TYPE, Turn.CODEC);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			last = null;
			lastBlizzard = false;
			forced = null;
			soon = -1;
			strikeAt = 0;
			lit = Long.MIN_VALUE / 2;
			Weather.clear();
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> tell(handler.player, server.overworld()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = server.overworld();
			boolean blizzard = Atlas.on() && Climate.storm(level);
			if (blizzard && level.getGameTime() % 5 == 0) accumulate(level);
			special(level);
			if (level.getGameTime() % 20 != 3 || !level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE)) {
				return;
			}
			Sky now = sky(level, blizzard);
			// только на смене: команда /weather и сон внутри одного окна остаются в силе
			if (now != last || blizzard != lastBlizzard) {
				last = now;
				lastBlizzard = blizzard;
				boolean wet = now != Sky.CLEAR;
				level.getGameRules().getRule(GameRules.RULE_SNOW_ACCUMULATION_HEIGHT).set(now == Sky.STORM ? DRIFTED : FALLEN, level.getServer());
				level.setWeatherParameters(wet ? 0 : 1_000_000, wet ? 1_000_000 : 0, wet, now == Sky.STORM && !blizzard);
			}
		});
	}

	private static Sky sky(ServerLevel level, boolean blizzard) {
		if (!Atlas.on()) return at(level.getSeed(), level.getDayTime());
		if (blizzard) return Sky.RAIN;
		return switch (Climate.kind(level)) {
			case THAW, STORM -> Sky.RAIN;
			case COLD, DEADLY -> Sky.CLEAR;
			case NORMAL -> Math.floorMod(level.getDayTime() + (level.getSeed() & 4095L), 4800L) < 2800L ? Sky.RAIN : Sky.CLEAR;
		};
	}

	/** Немедленно пересчитать небо и особую погоду после команды */
	public static void sync(ServerLevel level) {
		forced = null;
		last = null;
		soon = -1;
	}

	/** Клиенту: какая сейчас особая погода, какая придёт и через сколько тиков */
	public record Turn(byte now, byte next, int left) implements CustomPacketPayload {
		public static final Type<Turn> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ru.slaviki.horror.SlavikiHorror.MOD_ID, "weather"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Turn> CODEC = StreamCodec.composite(ByteBufCodecs.BYTE, Turn::now, ByteBufCodecs.BYTE, Turn::next, ByteBufCodecs.VAR_INT, Turn::left, Turn::new);

		@Override
		public Type<Turn> type() {
			return TYPE;
		}
	}

	private static Weather.Kind forced;
	private static long forcedTo;

	/** Посмотреть любую погоду сразу: пять минут, потом снова по календарю */
	public static void show(ServerLevel level, Weather.Kind kind) {
		forced = kind;
		forcedTo = level.getDayTime() + 6000;
		boolean storm = kind == Weather.Kind.THUNDER, wet = storm || kind == Weather.Kind.THAW;
		level.setWeatherParameters(wet ? 0 : 1_000_000, wet ? 1_000_000 : 0, wet, storm);
	}

	private static Weather.Kind kind(ServerLevel level, long dayTime) {
		long seed = level.getSeed();
		if (forced != null && dayTime < forcedTo) {
			return forced;
		}
		if (Atlas.on()) {
			if (Climate.storm(level)) return Weather.Kind.PLAIN;
			return switch (Climate.kind(level)) {
				case THAW -> Weather.Kind.THAW;
				case COLD -> Weather.Kind.CRUST;
				case NORMAL, DEADLY, STORM -> Weather.Kind.PLAIN;
			};
		}
		Weather.Kind kind = Weather.at(seed, dayTime, day -> {
			Front front = front(seed, day);
			return front == null || front.storm >= front.to ? null : new int[]{front.storm, front.to};
		});
		if (Winter.now() < .5f && (kind == Weather.Kind.THAW || kind == Weather.Kind.CRUST)) {
			return Weather.Kind.PLAIN;      // оттепель и наст бывают только зимой
		}
		// пошёл новый снег или дождь - на насте снова остаются следы, а тишина и сухой туман кончились
		return (kind == Weather.Kind.CRUST || kind == Weather.Kind.LULL || kind == Weather.Kind.FOG) && at(seed, dayTime) != Sky.CLEAR ? Weather.Kind.PLAIN : kind;
	}

	/** Для прогноза на вышке */
	public static boolean thunder(long seed, long day) {
		return Weather.thunder(seed, day);
	}

	public static boolean thaw(long seed, long day) {
		return Weather.thaw(seed, day) && Winter.now() >= .5f;
	}

	private static int soon = -1;

	private static void special(ServerLevel level) {
		long now = level.getGameTime();
		if (now % 20 == 5) {
			long seed = level.getSeed(), time = level.getDayTime();
			if (forced != null && (time >= forcedTo || time < forcedTo - 6000)) {
				forced = null;      // показ кончился: погода снова по календарю
				last = null;
			}
			Weather.Kind kind = kind(level, time), next = kind;
			int left = 0;
			while (left < Weather.OMEN && next == kind) {
				left += 200;
				next = kind(level, time + left);
			}
			// предупреждает один раз на смену: клиент сам досчитает
			int mark = kind.ordinal() * 16 + (next == kind ? 15 : next.ordinal());
			if (kind != Weather.now() || mark != soon) {
				soon = mark;
				Weather.set(kind, now, next, next == kind ? Long.MAX_VALUE : now + left);
				level.players().forEach(player -> tell(player, level));
			}
		}
		if (Weather.now() == Weather.Kind.THUNDER && force(level, 1) > .5f) {
			lightning(level, now);
		} else if (Weather.now() == Weather.Kind.THAW && now % 4 == 0) {
			melt(level);
		}
	}

	private static void tell(ServerPlayer player, ServerLevel level) {
		if (ServerPlayNetworking.canSend(player, Turn.TYPE)) {
			long time = level.getGameTime();
			Weather.Kind now = Weather.now(), next = Weather.coming(time);
			int left = next == now ? 0 : Math.max(0, Weather.left(time));
			ServerPlayNetworking.send(player, new Turn((byte) now.ordinal(), (byte) next.ordinal(), left));
		}
	}

	private static long strikeAt, lit = Long.MIN_VALUE / 2;

	/** Молния внутри снегопада или летней грозы: далеко, ничего не поджигает. На мгновение видно весь лес, и вас тоже */
	private static void lightning(ServerLevel level, long now) {
		if (now < strikeAt || level.players().isEmpty()) {
			return;
		}
		RandomSource random = level.random;
		ServerPlayer near = level.players().get(random.nextInt(level.players().size()));
		double angle = random.nextDouble() * Math.PI * 2, far = 40 + random.nextDouble() * 44;
		int x = Mth.floor(near.getX() + Math.cos(angle) * far), z = Mth.floor(near.getZ() + Math.sin(angle) * far);
		BlockPos at = new BlockPos(x, near.getBlockY(), z);
		if (!level.isPositionEntityTicking(at)) {
			double closer = 28 + random.nextDouble() * 12;
			x = Mth.floor(near.getX() + Math.cos(angle) * closer);
			z = Mth.floor(near.getZ() + Math.sin(angle) * closer);
			at = new BlockPos(x, near.getBlockY(), z);
		}
		LightningBolt bolt = level.isPositionEntityTicking(at) ? EntityType.LIGHTNING_BOLT.create(level) : null;
		if (bolt != null) {
			boolean again = random.nextInt(4) == 0;       // иногда две подряд
			strikeAt = now + (again ? 18 : 20 * (14 + random.nextInt(34)));
			bolt.moveTo(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z), z);
			bolt.setVisualOnly(true);
			level.addFreshEntity(bolt);
			lit = now;
		} else {
			strikeAt = now + 40;
		}
	}

	/** Только что сверкнуло: в этот миг всех видно, как днём */
	public static boolean lit(Level level) {
		return level.getGameTime() - lit < 12;
	}

	/** Снег оседает до одного слоя: сугробы утром не вернутся, пока не выпадет новый */
	private static void melt(ServerLevel level) {
		for (ServerPlayer player : level.players()) {
			for (int i = 0; i < 3; i++) {
				int x = player.getBlockX() + level.random.nextInt(97) - 48, z = player.getBlockZ() + level.random.nextInt(97) - 48;
				BlockPos at = new BlockPos(x, player.getBlockY(), z);
				if (!ru.slaviki.horror.park.Atlas.live(level, at)) {
					continue;
				}
				at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
				for (BlockPos one : new BlockPos[]{at, at.below()}) {
					var state = level.getBlockState(one);
					if (state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) > 1) {
						level.setBlock(one, state.setValue(SnowLayerBlock.LAYERS, state.getValue(SnowLayerBlock.LAYERS) - 1), 2);
						break;
					}
				}
			}
		}
	}

	private static void accumulate(ServerLevel level) {
		if (level.players().isEmpty()) return;
		for (int i = 0; i < 40; i++) {
			ServerPlayer player = level.players().get(level.random.nextInt(level.players().size()));
			if (player.isSpectator()) continue;
			int x = player.getBlockX() + level.random.nextInt(65) - 32;
			int z = player.getBlockZ() + level.random.nextInt(65) - 32;
			BlockPos column = new BlockPos(x, level.getMinBuildHeight(), z);
			if (!Atlas.live(level, column) || Atlas.way(x, z) == null) continue;
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			BlockPos snow = top, support = top.below();
			BlockState existing = level.getBlockState(snow);
			if (existing.is(Blocks.SNOW)) {
				support = snow.below();
			} else if (level.getBlockState(support).is(Blocks.SNOW)) {
				snow = support;
				support = snow.below();
				existing = level.getBlockState(snow);
			}
			if (!existing.is(Blocks.SNOW) && !existing.isAir()) continue;
			if (!level.canSeeSky(snow)) continue;
			int layers = existing.is(Blocks.SNOW) ? existing.getValue(SnowLayerBlock.LAYERS) : 0;
			String namespace = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(support).getBlock()).getNamespace();
			boolean story = level.getBlockEntity(snow) != null || level.getBlockEntity(support) != null || namespace.startsWith("slaviki");
			if (!snowSpot(x, z, true, true, story, layers)) continue;
			if (layers == 0 && !level.getBlockState(support).isFaceSturdy(level, support, net.minecraft.core.Direction.UP)) continue;
			BlockState next = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, Math.min(5, layers + 1));
			level.setBlock(snow, next, 3);
		}
	}

	public static boolean snowSpot(int x, int z, boolean road, boolean sky, boolean story, int layers) {
		boolean base = x >= Land.X0 && x <= Land.X1 && z >= Land.Z0 && z <= Land.Z1;
		return road && sky && !story && !base && layers < 5;
	}

	/** Сила шторма от 0 до 1, на обеих сторонах */
	public static float force(Level level, float partial) {
		return Math.max(level.getThunderLevel(partial), Climate.storm(level) ? 1 : 0);
	}

	public static Sky at(long seed, long dayTime) {
		long day = Math.floorDiv(dayTime, 24000L);
		for (long d = day; d >= day - 1; d--) {
			Front front = front(seed, d);
			long t = dayTime - d * 24000;
			if (front != null && t >= front.from && t < front.to) {
				return t >= front.storm ? Sky.STORM : Sky.RAIN;
			}
		}
		return Sky.CLEAR;
	}

	/** null - день ясный. Первые сутки (0) ясные всегда, два шторма подряд не бывает. */
	public static Front front(long seed, long day) {
		if (day < 1) {
			return null;
		}
		if (Weather.thaw(seed, day)) {
			return new Front(Weather.THAWS, Weather.FREEZES, Weather.FREEZES);      // оттепель: мелкий холодный дождь до самой темноты
		}
		RandomSource random = random(seed, day);
		float roll = random.nextFloat();
		if (roll < STORMS) {
			if (day > 1 && !Weather.thaw(seed, day - 1) && random(seed, day - 1).nextFloat() < STORMS) {
				return null;      // после шторма ясный день
			}
			int from = 10000 + random.nextInt(3000);
			return new Front(from, from + CALM, from + CALM + 5000 + random.nextInt(4000));
		}
		if (roll < STORMS + SNOWS) {
			int from = 2000 + random.nextInt(14000), to = from + 4000 + random.nextInt(5000);
			return new Front(from, to, to);
		}
		return null;
	}

	/** Во сколько раз дальше или ближе видно и слышно на улице. Действует на обе стороны: плохо видно вам - плохо и ему. */
	public record Air(float sight, float hearing, boolean crisp) {
		static final Air STILL = new Air(1, 1, false), FROST = new Air(1.15f, 1, true), SNOW = new Air(.8f, .85f, false),
				RAIN = new Air(.8f, .7f, false), BLIZZARD = new Air(.45f, .5f, false),
				THUNDER = new Air(.6f, .6f, false), LIT = new Air(1.3f, .6f, false), LULL = new Air(1.1f, 1.6f, true),
				CRUST = new Air(1.05f, 1.15f, true), FOG = new Air(.52f, .92f, false);
	}

	/** Снегопад, метель или плотный туман под открытым небом */
	public static boolean snowyOrFoggy(Level level, BlockPos at) {
		if (!level.canSeeSky(at)) {
			return false;
		}
		Weather.Kind kind = Weather.now();
		if (kind == Weather.Kind.FOG) {
			return true;
		}
		if (force(level, 1) > .5f) {
			return kind != Weather.Kind.THUNDER;
		}
		return level.isRaining() && Cold.bitter(level, at) && kind != Weather.Kind.THAW;
	}

	/** Воздух в этой точке. crisp - ясный мороз: снег под ногой скрипит громче. Под крышей погоды нет. */
	public static Air air(Level level, net.minecraft.core.BlockPos at) {
		if (!level.canSeeSky(at)) {
			return Air.STILL;
		}
		Weather.Kind kind = Weather.now();
		if (force(level, 1) > .5f) {
			return kind != Weather.Kind.THUNDER ? Air.BLIZZARD : lit(level) ? Air.LIT : Air.THUNDER;
		}
		boolean cold = Cold.bitter(level, at);
		if (level.isRaining()) {
			return cold && kind != Weather.Kind.THAW ? Air.SNOW : Air.RAIN;
		}
		if (kind == Weather.Kind.FOG) {
			return Air.FOG;
		}
		if (kind == Weather.Kind.LULL || kind == Weather.Kind.CRUST) {
			return kind == Weather.Kind.LULL ? Air.LULL : Air.CRUST;
		}
		// дымка прячет вас от него так же, как его от вас: густая отнимает почти четверть взгляда
		float murk = Haze.at(level.getDayTime(), 0, 0, 0).murk(), veil = 1 - .24f * net.minecraft.util.Mth.clamp((murk - .38f) / .62f, 0, 1);
		Air air = cold && Night.daylight(level.getDayTime()) < .5f ? Air.FROST : Air.STILL;
		return veil > .995f ? air : new Air(air.sight() * veil, air.hearing(), air.crisp());
	}

	/** Насколько сейчас страшно по обстановке. Общая для волны и её громкости. */
	public static float mood(float daylight, float storm, float indoors) {
		float outside = 1 - indoors;
		return Mth.clamp((1 - daylight) * (.15f + .45f * outside) + storm * (.25f + .35f * outside), 0, 1);
	}

	/** Пауза между волнами: тихой ночью минуты, в шторм меньше минуты */
	public static int pause(float mood, float random) {
		return (int) (20 * Mth.lerp(mood, 260, 25) * (.7f + .6f * random));
	}

	private static RandomSource random(long seed, long day) {
		RandomSource random = RandomSource.create(seed * 31 + day * 0x9E3779B97F4A7C15L);
		random.nextInt();       // первое число у соседних зёрен похоже
		return random;
	}
}
