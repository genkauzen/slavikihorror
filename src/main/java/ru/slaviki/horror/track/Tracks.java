package ru.slaviki.horror.track;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.intruder.Budget;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.night.Storm;
import ru.slaviki.horror.story.cases.Cases;
import ru.slaviki.horror.story.cases.Gift;

/**
 * Следы на снегу. По длине шага видно, кто прошёл: человек, он сам или он в чужом облике.
 * Заметает их погода: в ясную ночь живут двенадцать минут, в метель сорок секунд.
 */
public final class Tracks extends SavedData {
	/** BLOOD - капли, SMEAR - кровь волоком */
	public enum Shape { BOOT, BARE, DRAG, BLOOD, SMEAR }

	/** Длина шага: человека, его самого, его же под чужим лицом */
	public static final double HUMAN = 1.3, HIS = 2.4, MASKED = 1.75;
	private static final double DRAGS = .55;
	/** Сколько тиков след живёт при разной погоде */
	static final int CLEAR = 20 * 60 * 12, SNOWFALL = 20 * 60 * 4, BLIZZARD = 20 * 40;
	private static final int PEOPLE = 900, ONE = 600, SAVED = 400;
	private static final double SHOWN = 48, HIDDEN = 72;
	private static final int BATCH = 160;

	/** owner знает только сервер: клиенту уходит одна форма */
	record Track(int id, Vec3 at, float yaw, Shape shape, boolean left, UUID owner, long born, double stamp) {
	}

	/** Идущий: сколько прошёл с последнего следа */
	private static final class Walker {
		Vec3 last;
		double gone, drops;
		boolean left;
	}

	/** Новые следы и те, что пропали из виду. wear - насколько след уже замело, 0..1; rate - сколько заметает за тик. */
	public record Payload(float rate, List<Print> fresh, List<Integer> gone) implements CustomPacketPayload {
		public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "tracks"));
		public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Payload::rate,
				Print.CODEC.apply(ByteBufCodecs.list(BATCH)), Payload::fresh, ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Payload::gone, Payload::new);

		@Override
		public Type<Payload> type() {
			return TYPE;
		}
	}

	private static final int LASTING = 64;

	public record Print(int id, float x, float y, float z, byte yaw, byte look, float wear) {
		static final StreamCodec<ByteBuf, Print> CODEC = StreamCodec.of((buf, p) -> {
			ByteBufCodecs.VAR_INT.encode(buf, p.id);
			buf.writeFloat(p.x).writeFloat(p.y).writeFloat(p.z).writeByte(p.yaw).writeByte(p.look).writeFloat(p.wear);
		}, buf -> new Print(ByteBufCodecs.VAR_INT.decode(buf), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readByte(), buf.readByte(), buf.readFloat()));

		public Shape shape() {
			return Shape.values()[Math.floorMod((look & ~LASTING) >> 1, Shape.values().length)];
		}

		public int lifetime() {
			return (look & LASTING) == 0 ? 1 : 2;
		}

		public boolean left() {
			return (look & 1) != 0;
		}
	}

	private final ArrayDeque<Track> people = new ArrayDeque<>(), his = new ArrayDeque<>();
	private final Map<UUID, IntOpenHashSet> sent = new HashMap<>();
	private final Map<LivingEntity, Walker> walkers = new WeakHashMap<>();
	/** Сколько всего намело с начала: возраст следа - разница с этим числом */
	private double wear;
	private boolean lasting;
	private int next;

	public static void init() {
		PayloadTypeRegistry.playS2C().register(Payload.TYPE, Payload.CODEC);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> of(server.overworld()).sent.remove(handler.player.getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.tickRateManager().runsNormally()) {
				long since = System.nanoTime();
				of(server.overworld()).tick(server.overworld());
				Budget.spent(Budget.Part.SIGNS, server.getTickCount(), since);
			}
		});
	}

	public static Tracks of(ServerLevel level) {
		return level.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Tracks::new, Tracks::load, null), "slavikihorror_tracks");
	}

	/** Доля следа, которую заметает за тик */
	static double rate(ServerLevel level) {
		return 1. / (Storm.force(level, 1) > .5f && ru.slaviki.horror.night.Weather.now() != ru.slaviki.horror.night.Weather.Kind.THUNDER ? BLIZZARD : ru.slaviki.horror.night.Weather.now() == ru.slaviki.horror.night.Weather.Kind.THAW ? BLIZZARD * 2 : level.isRaining() ? SNOWFALL : CLEAR);
	}

	void tick(ServerLevel level) {
		wear += rate(level);
		for (ServerPlayer player : level.players()) {
			if (player.isAlive() && !player.isSpectator()) {
				walk(level, player, HUMAN, Shape.BOOT);
			}
		}
		Intruder body = Director.of(level.getServer()) == null ? null : Director.of(level.getServer()).body();
		if (body != null && body.level() == level) {
			step(level, body);
		}
		if (level.getGameTime() % 20 == 5) {
			if (!lasting && Cases.of(level.getServer()).has(Gift.TRACKS)) {
				lasting = true;
				// Уже видимым отпечаткам тоже меняем срок.
				sent.values().forEach(ids -> his.forEach(t -> ids.remove(t.id)));
			}
			trim(people, PEOPLE, 1);
			trim(his, ONE, lasting ? 2 : 1);
			if (lasting && level.getGameTime() % 1200 == 5) {
				highlight(level);
			}
			// утром видно, где он ходил: его следы под утро как свежие и доживают до полудня
			if (!lasting && Math.floorMod(level.getDayTime(), 24000L) / 20 == 22700 / 20) {
				List<Track> last = new ArrayList<>(his);
				his.clear();
				last.subList(Math.max(0, last.size() - 200), last.size()).forEach(t -> his.add(new Track(next++, t.at, t.yaw, t.shape, t.left, t.owner, t.born, wear)));
			}
			level.players().forEach(this::send);
			if (!people.isEmpty() || !his.isEmpty()) {
				setDirty();
			}
		}
	}

	void step(ServerLevel level, Intruder body) {
		if (body.traceless) {
			return;
		}
		if (body.isVehicle()) {
			walk(level, body, DRAGS, Shape.DRAG);
		} else {
			walk(level, body, body.mimic() == null ? HIS : MASKED, body.mimic() == null && !body.shod() ? Shape.BARE : Shape.BOOT);
		}
	}

	private void highlight(ServerLevel level) {
		for (ServerPlayer player : level.players()) {
			if (!player.isShiftKeyDown() || !player.isAlive() || player.isSpectator()) {
				continue;
			}
			for (Track t : his) {
				if (t.at.distanceToSqr(player.position()) <= 24 * 24) {
					level.sendParticles(ParticleTypes.SNOWFLAKE, t.at.x, t.at.y + .2, t.at.z, 2, .05, .1, .05, .01);
				}
			}
		}
	}

	private void trim(ArrayDeque<Track> all, int most, int lifetime) {
		while (!all.isEmpty() && (all.size() > most || wear - all.peekFirst().stamp >= lifetime)) {
			all.removeFirst();
		}
	}

	private void walk(ServerLevel level, LivingEntity who, double stride, Shape shape) {
		Walker walker = walkers.computeIfAbsent(who, w -> new Walker());
		Vec3 at = who.position(), from = walker.last;
		walker.last = at;
		if (from == null || !who.onGround() || !ru.slaviki.horror.night.Weather.prints()) {
			return;       // по насту следов нет
		}
		double step = at.subtract(from).horizontalDistance();
		if (step > 3) {
			walker.gone = 0;      // перенёсся, а не прошёл
			return;
		}
		if (who instanceof ServerPlayer player && ru.slaviki.horror.intruder.Memory.of(level).bleeds(player) && (walker.drops += step) > DROPS) {
			walker.drops = level.random.nextDouble() * .8;
			double angle = level.random.nextDouble() * Math.PI * 2;
			stain(level, at.add(Math.cos(angle) * .2, 0, Math.sin(angle) * .2), at.subtract(from), Shape.BLOOD, people, who.getUUID());
		}
		walker.gone += step;
		if (walker.gone < stride) {
			return;
		}
		walker.gone -= stride;
		walker.left = !walker.left;
		Vec3 way = at.subtract(from).multiply(1, 0, 1).normalize();
		double wide = shape == Shape.DRAG ? 0 : shape == Shape.BARE ? .2 : .14;
		Vec3 foot = at.add(new Vec3(way.z, 0, -way.x).scale(walker.left ? wide : -wide));
		double top = top(level, foot);
		if (!Double.isNaN(top) && !ru.slaviki.horror.gear.Snowshoes.traceless(who)) {      // в снегоступах шагом снег не продавить
			// человек может пятиться: носок смотрит туда же, куда он сам, а не туда, куда идёт
			boolean back = who instanceof ServerPlayer && Vec3.directionFromRotation(0, who.getYRot()).dot(way) < -.5;
			float yaw = (float) Math.toDegrees(Math.atan2(back ? way.x : -way.x, back ? -way.z : way.z)) + 0f;      // без минус нуля: след после записи тот же
			(who instanceof Intruder ? his : people).add(new Track(next++, new Vec3(foot.x, top, foot.z), yaw, shape, walker.left, who.getUUID(), level.getGameTime(), wear));
		}
	}

	/** Цепочка его босых следов по этим точкам, хотя самого его тут уже нет. Возвращает, сколько отпечаталось */
	public int lay(ServerLevel level, List<Vec3> path) {
		int laid = 0;
		for (int i = 0; i < path.size(); i++) {
			Vec3 at = path.get(i), way = (i + 1 < path.size() ? path.get(i + 1).subtract(at) : at.subtract(path.get(i - 1))).multiply(1, 0, 1).normalize();
			boolean left = i % 2 == 0;
			Vec3 foot = at.add(new Vec3(way.z, 0, -way.x).scale(left ? .2 : -.2));
			double top = Double.NaN;
			for (double dy = 0; dy < 1 && Double.isNaN(top); dy += .25) {
				top = top(level, foot.add(0, dy, 0));
			}
			if (!Double.isNaN(top)) {
				his.add(new Track(next++, new Vec3(foot.x, top, foot.z), (float) Math.toDegrees(Math.atan2(-way.x, way.z)) + 0f, Shape.BARE, left, net.minecraft.Util.NIL_UUID, level.getGameTime(), wear));
				laid++;
			}
		}
		return laid;
	}

	/**
	 * Цепочка этого человека посреди пути становится чужой: дальше шаг длиннее, а нога босая. Меняет только то, чего сейчас никто не видит
	 * и что успело остыть. Возвращает, сколько отпечатков подменил
	 */
	public int turns(ServerLevel level, ServerPlayer who, java.util.function.Predicate<Vec3> unseen) {
		List<Track> chain = new ArrayList<>();
		for (Iterator<Track> each = people.descendingIterator(); each.hasNext() && chain.size() < 40; ) {
			Track track = each.next();
			long age = level.getGameTime() - track.born;
			if (!track.owner.equals(who.getUUID()) || track.shape != Shape.BOOT || age < 20 * 12 || wear - track.stamp > .8) {
				continue;
			}
			if (!chain.isEmpty() && chain.getLast().at.distanceTo(track.at) > 2.2 || !unseen.test(track.at)) {
				if (chain.size() >= 16) {
					break;
				}
				chain.clear();
				continue;
			}
			chain.add(track);
		}
		if (chain.size() < 16) {
			return 0;
		}
		java.util.Collections.reverse(chain);      // от старых к новым: как шёл
		List<Track> gone = chain.subList(chain.size() * 2 / 5, chain.size());
		List<Vec3> path = new ArrayList<>();
		for (Track track : gone) {
			if (path.isEmpty() || path.getLast().distanceTo(track.at) >= HIS * .9) {
				path.add(track.at);
			}
		}
		if (path.size() < 4) {
			return 0;
		}
		java.util.Set<Track> old = new java.util.HashSet<>(gone);
		people.removeIf(old::contains);
		return lay(level, path);
	}

	/** Раненый роняет каплю через столько блоков */
	private static final double DROPS = 2.1;

	private void stain(ServerLevel level, Vec3 at, Vec3 way, Shape shape, ArrayDeque<Track> where, UUID owner) {
		double top = top(level, at);
		if (!Double.isNaN(top)) {
			where.add(new Track(next++, new Vec3(at.x, top, at.z), (float) Math.toDegrees(Math.atan2(-way.x, way.z)) + 0f, shape, level.random.nextBoolean(), owner, level.getGameTime(), wear));
		}
	}

	/** Кровь вокруг места. Ничья: по ней никуда не придёшь */
	public void pool(ServerLevel level, Vec3 at, double radius, int drops) {
		for (int i = 0; i < drops; i++) {
			double angle = level.random.nextDouble() * Math.PI * 2, far = Math.sqrt(level.random.nextDouble()) * radius;
			stain(level, at.add(Math.cos(angle) * far, 0, Math.sin(angle) * far), new Vec3(Math.cos(angle * 3), 0, Math.sin(angle * 3)), Shape.BLOOD, his, net.minecraft.Util.NIL_UUID);
		}
	}

	/** Полоса от того, кого волокут в сторону to */
	public void smear(ServerLevel level, Vec3 at, Vec3 to) {
		stain(level, at, to.subtract(at), Shape.SMEAR, his, net.minecraft.Util.NIL_UUID);
	}

	/** Высота снега под ногой. NaN - следа здесь не остаётся: голая земля, лёд, тропа или крыша над головой. */
	static double top(ServerLevel level, Vec3 foot) {
		BlockPos pos = BlockPos.containing(foot.x, foot.y + .05, foot.z);
		double top = snow(level, pos);
		if (Double.isNaN(top)) {
			top = snow(level, pos.below());
		}
		return Double.isNaN(top) || Math.abs(top - foot.y) > .4 || !level.canSeeSky(pos.above()) ? Double.NaN : top;
	}

	private static double snow(BlockGetter level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.is(Blocks.SNOW_BLOCK)) {
			return pos.getY() + 1;
		}
		return state.is(Blocks.SNOW) ? pos.getY() + state.getValue(SnowLayerBlock.LAYERS) / 8. : Double.NaN;
	}

	/** Можно ли здесь читать следы: вокруг снег, и его не несёт ветром */
	public static boolean readable(ServerLevel level, BlockPos at) {
		if (Storm.force(level, 1) > .5f || !ru.slaviki.horror.night.Weather.prints() || ru.slaviki.horror.night.Weather.now() == ru.slaviki.horror.night.Weather.Kind.THAW) {
			return false;
		}
		int white = 0, all = 0;
		for (int x = -6; x <= 6; x += 3) {
			for (int z = -6; z <= 6; z += 3) {
				BlockPos top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, at.offset(x, 0, z));
				all++;
				if (Math.abs(top.getY() - at.getY()) < 4 && (!Double.isNaN(snow(level, top)) || !Double.isNaN(snow(level, top.below())))) {
					white++;
				}
			}
		}
		return white * 2 > all;
	}

	/**
	 * Куда ведёт цепочка этого человека: он смотрит на ближайший отпечаток и идёт туда, куда повёрнут носок.
	 * Поэтому, если пятиться, след уводит его в обратную сторону. null - идти не по чему.
	 */
	public Vec3 trail(Vec3 near, double radius, UUID who, long since) {
		List<Track> mine = new ArrayList<>();
		Track first = null;
		for (Iterator<Track> each = people.descendingIterator(); each.hasNext(); ) {
			Track track = each.next();
			if (track.born <= since) {
				break;
			}
			if (track.owner.equals(who) && track.at.distanceTo(near) < radius && wear - track.stamp < 1) {
				mine.add(track);
				if (first == null || track.at.distanceToSqr(near) < first.at.distanceToSqr(near)) {
					first = track;
				}
			}
		}
		if (first == null) {
			return null;
		}
		Vec3 toe = Vec3.directionFromRotation(0, first.yaw);
		Track best = null;
		double far = .6;
		for (Track track : mine) {
			double ahead = track.at.subtract(first.at).dot(toe);
			if (ahead > far) {
				far = ahead;
				best = track;
			}
		}
		// на повороте впереди пусто, а сам отпечаток ещё не под ногами: сначала к нему
		return best != null ? best.at : first.at.distanceTo(near) > 1.5 ? first.at : null;
	}

	private void send(ServerPlayer player) {
		if (!ServerPlayNetworking.canSend(player, Payload.TYPE)) {
			return;
		}
		IntOpenHashSet known = sent.computeIfAbsent(player.getUUID(), id -> new IntOpenHashSet());
		List<Print> fresh = new ArrayList<>();
		IntOpenHashSet alive = new IntOpenHashSet();
		for (ArrayDeque<Track> all : List.of(his, people)) {
			for (Iterator<Track> each = all.descendingIterator(); each.hasNext(); ) {
				Track track = each.next();
				double far = track.at.distanceToSqr(player.position());
				if (known.contains(track.id)) {
					if (far < HIDDEN * HIDDEN) {
						alive.add(track.id);
					}
				} else if (far < SHOWN * SHOWN && fresh.size() < BATCH) {
					fresh.add(print(track, lasting && all == his));
				}
			}
		}
		List<Integer> gone = known.intStream().filter(id -> !alive.contains(id)).boxed().toList();
		known.clear();
		known.addAll(alive);
		fresh.forEach(p -> known.add(p.id));
		if (!fresh.isEmpty() || !gone.isEmpty() || !known.isEmpty()) {
			ServerPlayNetworking.send(player, new Payload((float) rate(player.serverLevel().getServer().overworld()), fresh, gone));
		}
	}

	private Print print(Track t, boolean longer) {
		return new Print(t.id, (float) t.at.x, (float) t.at.y, (float) t.at.z, (byte) Mth.floor(t.yaw * 256 / 360), (byte) (t.shape.ordinal() << 1 | (t.left ? 1 : 0) | (longer ? LASTING : 0)), (float) (wear - t.stamp));
	}

	/** Проложить цепочку следов по прямой, для съёмки */
	public void lay(ServerLevel level, Vec3 from, Vec3 to, Shape shape, double stride) {
		Vec3 way = to.subtract(from).multiply(1, 0, 1);
		double all = way.length(), wide = shape == Shape.DRAG ? 0 : shape == Shape.BARE ? .2 : .14;
		way = way.normalize();
		boolean left = false;
		for (double gone = 0; gone < all; gone += stride, left = !left) {
			Vec3 foot = from.add(way.scale(gone)).add(new Vec3(way.z, 0, -way.x).scale(left ? wide : -wide));
			int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(foot.x), Mth.floor(foot.z));
			for (int down = 0; down < 2; down++) {
				double top = snow(level, BlockPos.containing(foot.x, y - down, foot.z));
				if (!Double.isNaN(top)) {
					his.add(new Track(next++, new Vec3(foot.x, top, foot.z), (float) Math.toDegrees(Math.atan2(-way.x, way.z)), shape, left, new UUID(0, 0), level.getGameTime(), wear));
					break;
				}
			}
		}
	}

	/** Для тестов и съёмки */
	List<Track> all(boolean ofHim) {
		return List.copyOf(ofHim ? his : people);
	}

	public void clear() {
		people.clear();
		his.clear();
		walkers.clear();
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putDouble("wear", wear);
		tag.putInt("next", next);
		tag.put("people", list(people));
		tag.put("his", list(his));
		return tag;
	}

	private static ListTag list(ArrayDeque<Track> all) {
		ListTag list = new ListTag();
		all.stream().skip(Math.max(0, all.size() - SAVED / 2)).forEach(t -> {
			CompoundTag one = new CompoundTag();
			one.putInt("id", t.id);
			one.putDouble("x", t.at.x);
			one.putDouble("y", t.at.y);
			one.putDouble("z", t.at.z);
			one.putFloat("yaw", t.yaw);
			one.putByte("look", (byte) (t.shape.ordinal() << 1 | (t.left ? 1 : 0)));
			one.putUUID("owner", t.owner);
			one.putLong("born", t.born);
			one.putDouble("stamp", t.stamp);
			list.add(one);
		});
		return list;
	}

	static Tracks load(CompoundTag tag, HolderLookup.Provider registries) {
		Tracks tracks = new Tracks();
		tracks.wear = tag.getDouble("wear");
		tracks.next = tag.getInt("next");
		for (String name : new String[]{ "people", "his" }) {
			for (Tag each : tag.getList(name, Tag.TAG_COMPOUND)) {
				CompoundTag one = (CompoundTag) each;
				int look = one.getByte("look");
				(name.equals("his") ? tracks.his : tracks.people).add(new Track(one.getInt("id"), new Vec3(one.getDouble("x"), one.getDouble("y"), one.getDouble("z")), one.getFloat("yaw"),
						Shape.values()[Math.floorMod(look >> 1, Shape.values().length)], (look & 1) != 0, one.getUUID("owner"), one.getLong("born"), one.getDouble("stamp")));
			}
		}
		return tracks;
	}
}
