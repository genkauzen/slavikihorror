package ru.slaviki.horror.intruder;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Hiding;
import ru.slaviki.horror.home.Comeback;

/**
 * Прогон: Intruder и боты в обычном мире, сервер тикает без пауз. Ловит то, чего не видят короткие тесты: застрял, исчез на глазах, не уходит, не приходит.
 * tricks - каждый трюк по очереди в подходящей обстановке, nights - режиссёр сам играет несколько ночей.
 */
public class Soak implements ModInitializer {
	private static final String MODE = System.getProperty("slaviki.soak.mode", "nights");
	private static final int DAY = Integer.getInteger("slaviki.soak.day", 22), NIGHTS = Integer.getInteger("slaviki.soak.nights", 3), BOTS = Integer.getInteger("slaviki.soak.bots", 3);
	private static final String ONLY = System.getProperty("slaviki.soak.only");
	/** Половина дома от центра до стены */
	private static final int HALF = 5;
	private static final int DEEP = 22;

	private enum Doing { HOME, WALK, MINE, HIDE, STAY }

	private static final class Bot {
		UUID id;
		String name;
		Doing doing = Doing.HOME;
		int until, still, reacts;
		/** Как отвечает на встречу: 0 бежит, 1 смотрит, 2 идёт на него */
		int nerve;
		/** Как отвечает другу, который ведёт себя странно: до 5 верит и идёт, до 8 занят своим, дальше пятится и не сводит глаз */
		int trust;
		Act met;
		int rest;
		boolean lamp = true;
		Vec3 goal;
		float yaw;
		int scenes, deaths;
		String why = "";
		boolean dead;
	}

	private static final class Tally {
		int runs, failed, killed, seenEnd, seenStart;
		/** Сцены, в которых хоть один бот правда на него смотрел: страх сцена начисляет себе и без зрителя */
		int eyed, blind;
		int longest;
		long sum;
		float fear;
	}

	private MinecraftServer server;
	private ServerLevel level;
	private Director director;
	private final RandomSource random = RandomSource.create(5);
	private final List<Bot> bots = new ArrayList<>();
	private BlockPos home;
	private int tick, began;
	private long wall;

	private Intruder body;
	private Act act;
	private Vec3 last = Vec3.ZERO, anchor = Vec3.ZERO;
	private int anchored, walled, lived, eyed, empty;
	private boolean broke;
	private String born = "";
	private final Map<String, Tally> tallies = new TreeMap<>();
	private final Map<String, Integer> troubles = new TreeMap<>();
	private final List<Integer> gaps = new ArrayList<>();
	private int lastEnd, sceneDay;
	/** Чем кончались сцены: трюк и итог */
	private final Map<String, Integer> endings = new TreeMap<>();
	private String before = "", second = "";
	private int twice, thrice;
	private final Map<Long, Integer> perNight = new TreeMap<>();
	private final double[] cost = new double[3];
	private int costs;

	@Override
	public void onInitialize() {
		if (System.getProperty("slaviki.soak") == null) {
			return;
		}
		ServerLifecycleEvents.SERVER_STARTED.register(this::start);
		ServerTickEvents.END_SERVER_TICK.register(s -> {
			try {
				tick();
			} catch (Throwable e) {
				e.printStackTrace(System.out);
				say("БРАК прогон упал: " + e);
				stop(1);
			}
		});
	}

	private static void say(String text) {
		System.out.println("[Soak] " + text);
	}

	private static void stop(int code) {
		System.out.flush();
		Runtime.getRuntime().halt(code);
	}

	private void trouble(String what, String more) {
		int n = troubles.merge(what, 1, Integer::sum);
		if (n <= 6) {
			say("! " + what + ": " + more);
		}
	}

	// ---------- мир ----------

	/** Одно зерно и одна ночь - одни и те же случайности, что бы ни случилось вчера: иначе «до» и «после» не сравнить */
	private void seeds() {
		long seed = Long.parseLong(System.getProperty("slaviki.soak")) * 1000003L + sceneDay;
		random.setSeed(seed);
		level.random.setSeed(seed + 1);
		if (Director.of(server) != null) {
			Director.of(server).seed(seed + 2);
		}
		for (ServerPlayer player : level.players()) {
			player.getRandom().setSeed(seed + 3 + player.getScoreboardName().hashCode());
		}
	}

	private void start(MinecraftServer server) {
		this.server = server;
		level = server.overworld();
		ru.slaviki.horror.intruder.path.Search.steady = true;
		level.random.setSeed(Long.parseLong(System.getProperty("slaviki.soak")));
		var rules = level.getGameRules();
		rules.getRule(GameRules.RULE_DAYLIGHT).set(true, server);
		rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(true, server);
		rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
		rules.getRule(GameRules.RULE_DO_IMMEDIATE_RESPAWN).set(true, server);
		// вокруг ботов живёт только свой участок: край мира, который грузится как успеет, тратил бы общие случайности по-разному
		server.getPlayerList().setViewDistance(3);
		server.getPlayerList().setSimulationDistance(3);
		home = place();
		// время бежит быстрее, чем грузятся чанки, поэтому весь участок живёт всегда
		for (int x = -8; x <= 8; x++) {
			for (int z = -8; z <= 8; z++) {
				level.setChunkForced((home.getX() >> 4) + x, (home.getZ() >> 4) + z, true);
			}
		}
		build();
		level.setDayTime(24000L * (DAY - 1) + (MODE.equals("tricks") ? 18000 : 9000));
		for (int i = 0; i < BOTS; i++) {
			Bot bot = new Bot();
			bot.name = "Bot" + (i + 1);
			join(bot);
			bots.add(bot);
		}
		seeds();
		wall = System.nanoTime();
		say("режим " + MODE + ", дом " + home.toShortString() + ", биом " + level.getBiome(home).unwrapKey().map(k -> k.location().toString()).orElse("?") + ", фаза " + Memory.of(level).phase(level));
	}

	/** Сухое и довольно ровное место у спавна, лучше в лесу */
	private BlockPos place() {
		BlockPos spawn = level.getChunkSource().randomState().sampler().findSpawnPosition(), best = null;
		double top = -1e9;
		for (int i = 0; i < 60; i++) {
			BlockPos at = spawn.offset(random.nextInt(320) - 160, 0, random.nextInt(320) - 160);
			level.getChunk(at);
			BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
			double score = level.getBiome(feet).is(net.minecraft.tags.BiomeTags.IS_FOREST) || level.getBiome(feet).is(net.minecraft.tags.BiomeTags.IS_TAIGA) ? 12 : 0;
			for (int a = 0; a < 16; a++) {
				BlockPos side = feet.offset((int) (Math.cos(a * Math.PI / 4) * (a < 8 ? 12 : 30)), 0, (int) (Math.sin(a * Math.PI / 4) * (a < 8 ? 12 : 30)));
				level.getChunk(side);
				BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, side);
				score -= Math.abs(ground.getY() - feet.getY()) + (level.getFluidState(ground.below()).isEmpty() ? 0 : 8);
			}
			if (level.getFluidState(feet.below()).isEmpty() && score > top) {
				top = score;
				best = feet;
			}
		}
		return best == null ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn) : best;
	}

	private void set(int x, int y, int z, BlockState state) {
		level.setBlock(home.offset(x, y, z), state, 2);
	}

	private void build() {
		int yard = HALF + 3;
		for (int x = -yard; x <= yard; x++) {
			for (int z = -yard; z <= yard; z++) {
				for (int y = 0; y < 14; y++) {
					set(x, y, z, Blocks.AIR.defaultBlockState());
				}
				for (int y = -4; y < 0; y++) {
					set(x, y, z, Blocks.DIRT.defaultBlockState());
				}
			}
		}
		for (int x = -HALF; x <= HALF; x++) {
			for (int z = -HALF; z <= HALF; z++) {
				boolean wall = Math.abs(x) == HALF || Math.abs(z) == HALF;
				set(x, -1, z, Blocks.SPRUCE_PLANKS.defaultBlockState());
				set(x, 4, z, Blocks.SPRUCE_PLANKS.defaultBlockState());
				for (int y = 0; wall && y < 4; y++) {
					set(x, y, z, Blocks.SPRUCE_LOG.defaultBlockState());
				}
			}
		}
		for (int i : new int[]{-2, 2}) {
			for (int y = 1; y < 3; y++) {
				set(i, y, -HALF, Blocks.GLASS.defaultBlockState());
				set(-HALF, y, i, Blocks.GLASS.defaultBlockState());
				set(HALF, y, i, Blocks.GLASS.defaultBlockState());
			}
		}
		door();
		set(0, 3, 0, Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
		for (int i = 0; i < BOTS; i++) {
			set(-4 + i * 2, 0, -4, Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH).setValue(BedBlock.PART, BedPart.HEAD));
			set(-4 + i * 2, 0, -3, Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH).setValue(BedBlock.PART, BedPart.FOOT));
		}
		// шахта под домом: решётка ходов 3x3
		for (int x = -36; x <= 36; x++) {
			for (int z = -36; z <= 36; z++) {
				boolean hall = Math.floorMod(x, 12) < 3 || Math.floorMod(z, 12) < 3;
				for (int y = -1; y < 4; y++) {
					set(x, y - DEEP, z, hall && y >= 0 && y < 3 ? Blocks.AIR.defaultBlockState() : Blocks.STONE.defaultBlockState());
				}
			}
		}
		for (int x = -30; x <= 30; x += 12) {
			set(x, -DEEP, 0, Blocks.TORCH.defaultBlockState());
		}
	}

	private void door() {
		BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
		if (!(level.getBlockState(home.offset(0, 0, HALF)).getBlock() instanceof DoorBlock)) {
			set(0, 0, HALF, door);
			set(0, 1, HALF, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
			set(0, 2, HALF, Blocks.SPRUCE_LOG.defaultBlockState());
		}
	}

	private void join(Bot bot) {
		bot.id = UUID.nameUUIDFromBytes(bot.name.getBytes());
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(bot.id, bot.name), false);
		ServerPlayer player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		EmbeddedChannel channel = new EmbeddedChannel(connection);
		// пакеты никому не нужны, а копились бы вечно
		channel.pipeline().addLast("drop", new ChannelOutboundHandlerAdapter() {
			@Override
			public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) {
				ReferenceCountUtil.release(message);
				promise.setSuccess();
			}
		});
		server.getPlayerList().placeNewPlayer(connection, player, cookie);
		player.setGameMode(GameType.SURVIVAL);
		player.setRespawnPosition(level.dimension(), home.offset(-4 + 2 * bots.size(), 0, -4), 0, true, false);
		put(player, indoors());
	}

	private Vec3 indoors() {
		return Vec3.atBottomCenterOf(home.offset(random.nextInt(7) - 3, 0, random.nextInt(6) - 1));
	}

	private static void put(ServerPlayer player, Vec3 at) {
		player.teleportTo(at.x, at.y, at.z);
		player.setDeltaMovement(Vec3.ZERO);
		player.fallDistance = 0;
	}

	private Vec3 ground(double x, double z) {
		BlockPos column = BlockPos.containing(x, 0, z);
		return Vec3.atBottomCenterOf(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column));
	}

	private Vec3 woods(double far) {
		double angle = random.nextDouble() * Math.PI * 2;
		return ground(home.getX() + Math.cos(angle) * far, home.getZ() + Math.sin(angle) * far);
	}

	private ServerPlayer player(Bot bot) {
		return server.getPlayerList().getPlayer(bot.id);
	}

	// ---------- боты ----------

	private void assign(Bot bot, Doing doing, int ticks) {
		ServerPlayer player = player(bot);
		Hiding.leave(player);
		bot.doing = doing;
		bot.until = tick + ticks;
		bot.goal = null;
		bot.still = 0;
		switch (doing) {
			case HOME -> put(player, indoors());
			case WALK -> put(player, woods(14 + random.nextInt(8)));
			case MINE -> put(player, Vec3.atBottomCenterOf(home.offset(1 + 12 * (random.nextInt(3) - 1), -DEEP, 5)));
			case STAY -> {
			}
			case HIDE -> {
				put(player, indoors());
				BlockPos nook = home.offset(4, 0, 3);
				Hiding.enter(player, new Hiding.Spot(nook, Vec3.atBottomCenterOf(nook.west()), .5f, who -> put(who, Vec3.atBottomCenterOf(nook.west()))));
			}
		}
	}

	private void drive(Bot bot) {
		ServerPlayer player = player(bot);
		player.doTick();
		if (!player.isAlive()) {
			if (!bot.dead) {
				bot.deaths++;
				var source = player.getLastDamageSource();
				trouble("смерть: " + (source == null ? "?" : source.getMsgId()), bot.name + " " + bot.doing + " у дома " + player.blockPosition().subtract(home).toShortString() + " " + level.getBlockState(player.blockPosition()).getBlock());
			}
			bot.dead = true;
			return;
		}
		if (bot.dead) {
			bot.dead = false;
			bot.doing = Doing.HOME;
			bot.until = tick + 20 * 60;
		}
		if (Comeback.playing(player) || ru.slaviki.horror.fall.Down.lies(player)) {
			player.setKnownMovement(Vec3.ZERO);
			return;
		}
		player.getFoodData().setFoodLevel(20);
		if (MODE.equals("nights") && tick >= bot.until) {
			int roll = random.nextInt(20);
			assign(bot, roll < 8 ? Doing.HOME : roll < 17 ? Doing.WALK : roll < 19 ? Doing.MINE : Doing.HIDE, 20 * (60 + random.nextInt(180)));
			return;
		}
		if (bot.doing == Doing.HIDE) {
			player.setKnownMovement(Vec3.ZERO);
			return;
		}
		Intruder seen = director.body();
		boolean sees = seen != null && seen.distanceTo(player) < 26 && Sight.looks(player, seen.eyes(), 60) && Sight.clear(level, player.getEyePosition(), seen.eyes());
		boolean masked = seen != null && seen.mimic() != null;
		if (masked && bot.met != seen.act()) {
			bot.met = seen.act();
			bot.trust = random.nextInt(10);
		}
		if (masked) {
			bot.reacts = 0;       // для человека это друг, от друга не бегут
		}
		if (sees && bot.reacts <= 0 && !masked) {
			bot.nerve = random.nextInt(10) < 5 ? 0 : random.nextInt(3) < 2 ? 1 : 2;
			bot.reacts = 60 + random.nextInt(120);
		}
		// в темноте люди ходят со светом: фонарь то горит, то погашен
		boolean dark = level.getMaxLocalRawBrightness(player.blockPosition().above()) < 7;
		if (tick % 200 == 0) {
			bot.lamp = random.nextInt(10) < 7;
		}
		net.minecraft.world.item.Item hand = dark && bot.lamp && bot.doing != Doing.HOME ? net.minecraft.world.item.Items.TORCH : net.minecraft.world.item.Items.AIR;
		if (!player.getMainHandItem().is(hand) && !(hand == net.minecraft.world.item.Items.AIR && player.getMainHandItem().isEmpty())) {
			player.setItemInHand(InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(hand));
		}
		bot.reacts--;
		double speed = .2;
		if (bot.reacts > 0 && seen != null) {
			Vec3 away = player.position().subtract(seen.position()).multiply(1, 0, 1).normalize();
			if (bot.nerve == 0) {
				speed = .28;
				bot.goal = player.position().add(away.scale(8));
			} else if (bot.nerve == 1) {
				bot.goal = null;
				face(player, seen.eyes(), 20);
			} else {
				bot.goal = seen.position();
			}
		} else if (masked && sees && seen.act() instanceof DoubleAct twin && twin.calls() && twin.target() == player && (bot.trust < 5 || bot.trust > 7)) {
			Vec3 to = seen.position().subtract(player.position()).multiply(1, 0, 1);
			face(player, seen.eyes(), 20);
			bot.goal = bot.trust < 5 ? to.length() > 3 ? seen.position() : null : player.position().subtract(to.normalize().scale(4));
			speed = bot.trust < 5 ? .2 : .1;
		} else if (masked && sees && seen.act() instanceof MimicAct && seen.act().target() == player && bot.trust < 5) {
			bot.goal = seen.position();
		} else if (bot.rest > 0) {
			bot.rest--;       // живые то и дело встают
			bot.goal = null;
		} else if (bot.goal != null && bot.doing == Doing.WALK && player.position().subtract(bot.goal).horizontalDistance() < 1 && random.nextInt(5) < 2) {
			bot.rest = 40 + random.nextInt(80);
		} else if (bot.goal == null || player.position().subtract(bot.goal).horizontalDistance() < 1 || bot.still > 40) {
			bot.goal = switch (bot.doing) {
				case STAY -> null;
				case HOME -> random.nextInt(120) == 0 || bot.still > 40 ? indoors() : null;
				case MINE -> random.nextInt(60) == 0 || bot.still > 40 ? player.position().add(random.nextInt(25) - 12, 0, random.nextInt(25) - 12) : null;
				default -> woods(12 + random.nextInt(34));
			};
			bot.still = 0;
		}
		player.setSprinting(speed > .25);
		if (bot.doing == Doing.MINE && tick % 9 == 0 && tick / 100 % 3 != 0) {
			player.swing(InteractionHand.MAIN_HAND);
		}
		Vec3 old = player.position(), step = Vec3.ZERO;
		if (bot.goal != null) {
			Vec3 way = bot.goal.subtract(old).multiply(1, 0, 1);
			step = way.length() < speed ? way : way.normalize().scale(speed);
			if ((bot.reacts <= 0 || bot.nerve != 1) && !(masked && bot.trust > 7)) {
				face(player, old.add(way.normalize().scale(5)).add(0, 1.6, 0), 14);
			}
		}
		if (bot.reacts <= 0 && random.nextInt(90) == 0) {
			bot.yaw = random.nextInt(3) == 0 ? 180 : random.nextInt(120) - 60;       // озирается
			player.setYRot(player.getYRot() + bot.yaw);
			player.setYHeadRot(player.getYRot());
		}
		player.getAttribute(Attributes.STEP_HEIGHT).setBaseValue(1.1);
		boolean wet = player.isInWater();
		Vec3 push = player.getDeltaMovement().multiply(1, 0, 1);
		player.move(MoverType.SELF, step.add(push).add(0, wet ? .12 : -.5, 0));
		player.setDeltaMovement(push.scale(.6));
		Vec3 made = player.position().subtract(old);
		if (step.length() > .1 && made.horizontalDistance() < speed * .4) {
			player.move(MoverType.SELF, new Vec3(step.z, 0, -step.x).scale(1.5));      // обходит ствол
			bot.still++;
		}
		player.setKnownMovement(player.position().subtract(old));
		level.getChunkSource().move(player);
	}

	private static void face(ServerPlayer player, Vec3 to, float turn) {
		Vec3 way = to.subtract(player.getEyePosition());
		player.setYRot(Mth.approachDegrees(player.getYRot(), (float) Math.toDegrees(Math.atan2(way.z, way.x)) - 90, turn));
		player.setYHeadRot(player.getYRot());
		player.setXRot(Mth.approachDegrees(player.getXRot(), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())), turn));
	}

	// ---------- наблюдение ----------

	private boolean ready;
	private int quiet, loaded, readyTicks;

	private boolean ticking(int radius) {
		for (int x = -radius; x <= radius; x++) {
			for (int z = -radius; z <= radius; z++) {
				if (!level.isPositionEntityTicking(home.offset(x * 16, 0, z * 16))) {
					return false;
				}
			}
		}
		return true;
	}

	/** Участок ожил целиком, звери с генерации убраны: отсюда и считается прогон */
	private boolean ready() {
		readyTicks++;
		boolean inner6 = ticking(6);
		boolean inner4 = inner6 || ticking(4);
		int now = level.getChunkSource().getLoadedChunksCount();
		quiet = inner6 && now == loaded ? quiet + 1 : 0;
		loaded = now;
		if (!(inner6 && quiet >= 60) && !(inner4 && readyTicks >= 300)) {
			return false;       // чанки вокруг ещё грузятся или выгружаются
		}
		say("готов за " + readyTicks + " тиков, чанков " + now);
		List<net.minecraft.world.entity.Entity> beasts = new ArrayList<>();
		level.getAllEntities().forEach(e -> {
			if (!(e instanceof ServerPlayer)) {
				beasts.add(e);
			}
		});
		beasts.forEach(net.minecraft.world.entity.Entity::discard);
		level.setDayTime(24000L * (DAY - 1) + (MODE.equals("tricks") ? 18000 : 9000));
		((net.minecraft.world.level.storage.ServerLevelData) level.getLevelData()).setGameTime(1000);      // сроки считаются от него, а чанки грузятся то дольше, то быстрее
		seeds();
		Director.of(server).pause(20 * 150);
		return true;
	}

	private void tick() {
		if (bots.isEmpty() || !ready && !(ready = ready())) {
			return;
		}
		tick++;
		director = Director.of(server);
		if (tick >= 100) {
			watch();      // раньше ботов: увидеть его должны те глаза, при которых он решал
		}
		for (Bot bot : bots) {
			drive(bot);
		}
		if (tick < 100) {
			return;       // чанки вокруг оживают
		}
		if (tick % 200 == 0) {
			cost[0] += Budget.average(Budget.Part.WHOLE);
			cost[1] += Budget.average(Budget.Part.PATH);
			cost[2] = Math.max(cost[2], Budget.worst(Budget.Part.WHOLE));
			costs++;
		}
		if (MODE.equals("tricks")) {
			tricks();
		} else {
			nights();
		}
	}

	private String where() {
		ServerPlayer near = level.players().stream().min(Comparator.comparingDouble(p -> p.distanceToSqr(last))).orElse(null);
		return String.format(Locale.ROOT, "%s тик сцены %d, %s, у дома %s, до человека %.0f, %s", act == null ? "?" : act.id, tick - began, act == null ? "" : inside(act),
				BlockPos.containing(last).subtract(home).toShortString(), near == null ? -1 : Math.sqrt(near.distanceToSqr(last)), body == null ? "" : "поза " + body.getPose() + (body.climbs() ? " лезет" : "") + (body.isInWater() ? " в воде" : ""));
	}

	/** Рельеф вокруг него: на сколько выше или ниже его ног ближайший пол, ~ вода */
	private String around() {
		StringBuilder text = new StringBuilder(body.onGround() ? "на земле" : "в воздухе").append(body.isInWater() ? ", в воде" : "").append(String.format(Locale.ROOT, " %.2f %.2f %.2f, вышел из %s", last.x - Math.floor(last.x), last.y - Math.floor(last.y), last.z - Math.floor(last.z), born));
		for (int z = -2; z <= 2; z++) {
			text.append(z == -2 ? " [" : " | ");
			for (int x = -2; x <= 2; x++) {
				BlockPos.MutableBlockPos pos = body.blockPosition().offset(x, 4, z).mutable();
				while (pos.getY() > body.getBlockY() - 6 && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getFluidState(pos).isEmpty()) {
					pos.move(0, -1, 0);
				}
				text.append(level.getFluidState(pos).isEmpty() ? "" : "~").append(pos.getY() + 1 - body.getBlockY()).append(' ');
			}
		}
		return text + "]";
	}

	private static String inside(Act act) {
		StringBuilder text = new StringBuilder();
		for (String name : List.of("at", "leaving", "pit", "jams", "charging", "chased")) {
			try {
				Field field = Act.class.getDeclaredField(name);
				field.setAccessible(true);
				text.append(name).append('=').append(field.get(act)).append(' ');
			} catch (ReflectiveOperationException e) {
				text.append(name).append("=? ");
			}
		}
		return text.toString().trim();
	}

	private void watch() {
		long bodies = 0;
		for (var entity : level.getAllEntities()) {
			bodies += entity instanceof Intruder ? 1 : 0;
		}
		if (bodies > 1) {
			trouble("тел больше одного", bodies + " " + where());
		}
		Intruder now = director.body();
		if (now != body) {
			if (body != null) {
				end();
			}
			body = now;
			if (now != null) {
				begin();
			}
		}
		if (body == null) {
			return;
		}
		if (body.act() != null && body.act() != act) {
			Act next = body.act();
			count(false);
			act = next;
			began = tick;
		}
		if (act.failed() && !broke) {
			broke = true;
			trouble("сорвалось: " + act.id, where() + ", шёл к " + BlockPos.containing(act.stage()).subtract(home).toShortString() + ", путь " + (body.getNavigation().getPath() == null ? "нет" : body.getNavigation().getPath().canReach() + " до "
					+ body.getNavigation().getPath().getTarget().subtract(home).toShortString()) + ", " + around());
		}
		Vec3 at = body.position();
		if (at.distanceTo(last) > 3 && Sight.anyoneSees(level, at) && Sight.anyoneSees(level, last)) {
			trouble("скачок на глазах", String.format(Locale.ROOT, "%.1f блока, ", at.distanceTo(last)) + where());
		}
		last = at;
		eyed += level.players().stream().anyMatch(p -> p.distanceTo(body) < 48 && Sight.looks(p, body.eyes(), 38)) ? 1 : 0;
		if (at.distanceTo(anchor) > 1.5) {
			anchor = at;
			anchored = tick;
		} else if (tick - anchored == 20 * 60) {
			trouble("минуту на одном месте: " + act.id, where());
		}
		BlockPos eyes = BlockPos.containing(body.eyes());
		walled = level.getBlockState(eyes).isSuffocating(level, eyes) ? walled + 1 : 0;
		if (walled == 10) {
			trouble("голова в стене: " + act.id, level.getBlockState(eyes) + " " + where());
		}
		if (tick - lived == 20 * 60 * 5) {
			trouble("на сцене дольше 5 минут", where());
		}
	}

	private void begin() {
		act = body.act();
		began = lived = anchored = tick;
		last = anchor = body.position();
		walled = 0;
		born = body.blockPosition().subtract(home).toShortString();
		if (Sight.anyoneSees(level, last)) {
			tallies.computeIfAbsent(act.id, k -> new Tally()).seenStart++;
			trouble("появился на глазах: " + act.id, where());
		}
		if (lastEnd > 0) {
			gaps.add((tick - lastEnd) / 20);
		}
		for (Bot bot : bots) {
			bot.why += act.target().getUUID().equals(bot.id) ? act.id + (Memory.of(level).scheme.on(bot.id) ? "* " : " ") : "";
			bot.scenes += act.target().getUUID().equals(bot.id) ? 1 : 0;
		}
		perNight.merge((level.getDayTime() + 12000) / 24000, 1, Integer::sum);
	}

	private void end() {
		boolean seen = Sight.anyoneSees(level, last) && level.isPositionEntityTicking(BlockPos.containing(last));
		if (seen) {
			trouble("исчез на глазах: " + act.id, where());
		}
		count(seen);
		lastEnd = tick;
	}

	private void count(boolean seen) {
		broke = false;
		boolean seenHim = eyed >= 6;
		empty += !seenHim && act.fear() == 0 && !act.id.equals("away") ? 1 : 0;
		eyed = 0;
		Tally tally = tallies.computeIfAbsent(act.id, k -> new Tally());
		tally.runs++;
		tally.failed += act.failed() ? 1 : 0;
		tally.killed += act.killed() ? 1 : 0;
		tally.seenEnd += seen ? 1 : 0;
		tally.longest = Math.max(tally.longest, (tick - began) / 20);
		tally.sum += (tick - began) / 20;
		tally.fear += act.fear();
		String how = act.killed() ? "убил" : act.failed() ? "сорвалось" : act.ending().isEmpty() ? act.fear() > 0 ? "отыграл" : "впустую" : act.ending();
		endings.merge(act.id + ": " + how, 1, Integer::sum);
		if (!act.id.equals("away")) {
			twice += act.id.equals(before) ? 1 : 0;
			thrice += act.id.equals(before) || act.id.equals(second) ? 1 : 0;
			second = before;
			before = act.id;
		}
		tally.eyed += seenHim ? 1 : 0;
		tally.blind += !seenHim && act.fear() > 0 ? 1 : 0;
	}

	private void report() {
		say(String.format(Locale.ROOT, "%-10s %5s %7s %6s %8s %8s %6s %7s %11s", "сцена", "раз", "сорвано", "убил", "ср., с", "макс., с", "страх", "видели", "страх слепо"));
		tallies.forEach((id, t) -> say(String.format(Locale.ROOT, "%-10s %5d %7d %6d %8.0f %8d %6.2f %7d %11d", id, t.runs, t.failed, t.killed, t.sum / (double) Math.max(1, t.runs), t.longest, t.fear / Math.max(1, t.runs), t.eyed, t.blind)));
		for (Bot bot : bots) {
			say(bot.name + ": сцен " + bot.scenes + ", смертей " + bot.deaths + ": " + bot.why);
		}
		gaps.sort(null);
		if (!gaps.isEmpty()) {
			say("паузы между сценами, с: меньшая " + gaps.get(0) + ", середина " + gaps.get(gaps.size() / 2) + ", большая " + gaps.get(gaps.size() - 1));
		}
		say("паузы по порядку величины: " + gaps);
		say("сцен по ночам: " + perNight);
		int runs = tallies.entrySet().stream().filter(e -> !e.getKey().equals("away")).mapToInt(e -> e.getValue().runs).sum(), eyes = tallies.values().stream().mapToInt(t -> t.eyed).sum(), failed = tallies.values().stream().mapToInt(t -> t.failed).sum();
		say("ИТОГ сцен " + runs + ", видели " + eyes + ", слышали не видя " + tallies.values().stream().mapToInt(t -> t.blind).sum() + ", пустых " + empty + ", недостижимых " + failed + ", повтор подряд " + twice + ", повтор в трёх " + thrice
				+ ", пауза середина " + (gaps.isEmpty() ? 0 : gaps.get(gaps.size() / 2)) + " худшая " + (gaps.isEmpty() ? 0 : gaps.getLast()));
		say("развязки: " + endings);
		say(String.format(Locale.ROOT, "цена, мс на тик: весь %.2f, путь %.2f, худший тик %.1f", cost[0] / Math.max(1, costs), cost[1] / Math.max(1, costs), cost[2]));
		System.gc();
		Runtime java = Runtime.getRuntime();
		say("память " + (java.totalMemory() - java.freeMemory() >> 20) + " МБ, тиков " + tick + " за " + (System.nanoTime() - wall) / 1000000000 + " с");
		say(troubles.isEmpty() ? "ок, замечаний нет" : "ЗАМЕЧАНИЯ " + troubles);
	}

	// ---------- ночи ----------

	private void nights() {
		long time = Math.floorMod(level.getDayTime(), 24000L);
		if (time == 3000) {
			level.setDayTime(level.getDayTime() + 5500);       // середина дня пустая
			memory();
			if (++sceneDay >= NIGHTS) {
				report();
				stop(0);
			}
			seeds();
			say("утро " + today() + ", " + director.report(player(bots.get(0))));
		}
	}

	private long today() {
		return ru.slaviki.horror.night.Night.day(level.getDayTime());
	}

	/** Память переживает запись: сохранить, прочитать, сохранить ещё раз и сравнить */
	private void memory() {
		CompoundTag one = Memory.of(level).save(new CompoundTag(), level.registryAccess());
		CompoundTag two = Memory.load(one.copy(), level.registryAccess()).save(new CompoundTag(), level.registryAccess());
		differ("", one, two);
	}

	private static String sorted(net.minecraft.nbt.Tag tag) {
		return java.util.Arrays.stream(String.valueOf(tag).split("[^-0-9]+")).sorted().toList().toString();
	}

	private void differ(String where, CompoundTag one, CompoundTag two) {
		java.util.Set<String> keys = new java.util.TreeSet<>(one.getAllKeys());
		keys.addAll(two.getAllKeys());
		for (String key : keys) {
			var a = one.get(key);
			var b = two.get(key);
			if (key.equals("at") || key.equals("n") || key.equals("paths")) {
				// порядок участков в записи любой, важны сами участки и счётчики
				if (sorted(a).equals(sorted(b))) {
					continue;
				}
			}
			if (a instanceof CompoundTag x && b instanceof CompoundTag y) {
				differ(where + "/" + (key.length() == 36 ? "*" : key), x, y);
			} else if (a instanceof net.minecraft.nbt.ListTag x && b instanceof net.minecraft.nbt.ListTag y ? !new java.util.HashSet<>(x).equals(new java.util.HashSet<>(y)) : !java.util.Objects.equals(a, b)) {
				trouble("память меняется при записи: " + where + "/" + key, (a + " -> " + b).substring(0, Math.min(160, (a + " -> " + b).length())));
			}
		}
	}

	// ---------- трюки ----------

	private enum Place { HOME_NIGHT, HOME_PAIR, WOODS_NIGHT, WOODS_PAIR, WOODS_DAY, MINE }

	private static final int TRIES = 3;
	private int trick, place, attempt, restAt;
	private boolean waiting;
	private final Map<String, List<String>> refused = new TreeMap<>();

	private void tricks() {
		if (body != null || tick < restAt) {
			return;
		}
		if (waiting) {
			waiting = false;
			restAt = tick + 40;
			return;
		}
		if (attempt >= TRIES) {
			attempt = 0;
			place++;
		}
		if (place >= Place.values().length) {
			place = 0;
			trick++;
		}
		while (trick < Trick.ALL.size() && ONLY != null && !List.of(ONLY.split(",")).contains(Trick.ALL.get(trick).id())) {
			trick++;
		}
		if (trick >= Trick.ALL.size()) {
			report();
			for (Trick each : Trick.ALL) {
				Tally tally = tallies.get(each.id());
				if ((ONLY == null || List.of(ONLY.split(",")).contains(each.id())) && (tally == null || tally.runs == 0)) {
					say("НИ РАЗУ " + each.id() + ": " + new java.util.TreeSet<>(refused.getOrDefault(each.id(), List.of())));
				}
			}
			stop(0);
		}
		Place where = Place.values()[place];
		dress(where);
		attempt++;
		restAt = tick + 10;
		Trick next = Trick.ALL.get(trick);
		ServerPlayer target = player(bots.get(0));
		if (!target.isAlive() || Comeback.playing(target)) {
			attempt--;
			return;
		}
		Stage stage = Stage.of(level, target, director.look(target), true);
		String no = !next.id().equals(DecoyAct.ID) && next.weight().applyAsDouble(stage) <= 0 ? "не к месту" : director.play(next.id(), target, true);
		if (no == null) {
			waiting = true;
		} else {
			refused.computeIfAbsent(next.id(), k -> new ArrayList<>()).add(where + " " + no);
		}
	}

	/** Вещи, без которых трюк не играется */
	private void props(Place where, ServerPlayer target) {
		level.getEntitiesOfClass(net.minecraft.world.entity.decoration.ArmorStand.class, target.getBoundingBox().inflate(150)).forEach(net.minecraft.world.entity.Entity::discard);
		if (where == Place.HOME_NIGHT || where == Place.HOME_PAIR || where == Place.MINE) {
			return;
		}
		String id = Trick.ALL.get(trick).id();
		BlockPos by = BlockPos.containing(ground(target.getX() + 4, target.getZ()));
		if (id.equals(DoorAct.ID)) {
			BlockPos door = home.offset(0, 0, HALF);
			((DoorBlock) level.getBlockState(door).getBlock()).setOpen(null, level, level.getBlockState(door), door, true);
		} else if (id.equals(CampAct.ID)) {
			level.setBlock(by, Blocks.CAMPFIRE.defaultBlockState(), 3);
			bots.get(0).doing = bots.get(1).doing = Doing.STAY;
		} else if (id.equals(DecoyAct.ID)) {
			var stand = new net.minecraft.world.entity.decoration.ArmorStand(level, by.getX() + 8.5, ground(by.getX() + 8, by.getZ()).y, by.getZ() + .5);
			stand.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));
			stand.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_CHESTPLATE));
			ru.slaviki.horror.signal.Decoy.tie(stand, new net.minecraft.world.item.ItemStack(ru.slaviki.horror.badge.Badges.SCRAP));
			level.addFreshEntity(stand);
		} else if (id.equals(SmashAct.ID)) {
			Memory.of(level).smashAt = 0;
			BlockPos at = BlockPos.containing(ground(target.getX() + 20, target.getZ()));
			level.setBlockAndUpdate(at, ru.slaviki.horror.gear.Things.TRIPOD.defaultBlockState());
			var camera = (ru.slaviki.horror.gear.TripodEntity) level.getBlockEntity(at);
			camera.setCharge(ru.slaviki.horror.gear.TripodEntity.CAPACITY);
			target.setItemInHand(InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(ru.slaviki.horror.gear.Things.TABLET));
			ru.slaviki.horror.gear.Tablets.turnOn(target, target.getMainHandItem());
			ru.slaviki.horror.gear.Tablets.link(target, target.getMainHandItem(), camera);
		}
	}

	private void dress(Place where) {
		level.setDayTime(24000L * (DAY - 1) + (where == Place.WOODS_DAY ? 6000 : 18000));
		door();
		boolean pair = where == Place.HOME_PAIR || where == Place.WOODS_PAIR;
		for (int i = 0; i < bots.size(); i++) {
			Bot bot = bots.get(i);
			if (!player(bot).isAlive()) {
				continue;
			}
			boolean with = i == 0 || pair && i == 1;
			assign(bot, !with ? where == Place.MINE ? Doing.HOME : Doing.MINE : switch (where) {
				case HOME_NIGHT, HOME_PAIR -> Doing.HOME;
				case MINE -> Doing.MINE;
				default -> Doing.WALK;
			}, 1 << 28);
			if (pair && i == 1) {
				Vec3 near = player(bots.get(0)).position().add(3, 0, 0);
				put(player(bot), where == Place.HOME_PAIR ? indoors() : ground(near.x, near.z));
			}
		}
		props(where, player(bots.get(0)));
	}
}
