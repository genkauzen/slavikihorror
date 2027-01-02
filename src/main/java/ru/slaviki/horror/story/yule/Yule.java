package ru.slaviki.horror.story.yule;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.House;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.night.Sleigh;
import ru.slaviki.horror.story.Finale;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.track.Tracks;

/** Праздник в заповеднике: игрушки на общей ёлке, свёртки у двери под утро, салют после последней ночи */
public final class Yule extends SavedData {
	public static final int TOYS = 12;
	private static final String FACE = "slaviki_face";
	/** Где на ёлке висят лица: высота и вынос от ствола, блоки */
	private static final double[][] SPOTS = {{1.31, .89}, {.8, .98}, {1.8, .5}, {1.31, .89}};
	/** Ночи, под утро которых свёрток приносят и без упряжки: с 24 по 31 декабря, счёт с нуля */
	private static final int EVE = 23, LAST = 30;
	private static final float HIS = .25f;
	/** Свёртки кладут под утро: от этого тика ночи и ещё немного после рассвета, если проспали */
	private static final int FROM = 21500, TO = 25500;

	/** Какие виды уже нашли и какие висят */
	private int found, hung;
	private long brought = -1;
	private final Set<BlockPos> doors = new HashSet<>();
	/** Гостя у ёлки уже видели: он приходит один раз */
	private boolean met;
	/** Кого он убил и чьё лицо ещё не висит на ёлке: ник и голова */
	private final Map<String, ItemStack> taken = new LinkedHashMap<>();
	private int salute;
	private BlockPos tomb;

	public static Yule of(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Yule::new, Yule::load, null), "slaviki_yule");
	}

	public static void init() {
		Finale.DAWN.register((level, tomb) -> of(level.getServer()).celebrate(tomb));
	}

	// ---------- ёлка ----------

	public int hung() {
		return Integer.bitCount(hung);
	}

	/** false - такая уже висит */
	public boolean hang(int kind) {
		int bit = 1 << Math.floorMod(kind, TOYS);
		if ((hung & bit) != 0) {
			return false;
		}
		hung |= bit;
		found |= bit;
		setDirty();
		return true;
	}

	/** Сначала те, которых ещё не находили, потом те, что потеряли по дороге */
	public int nextToy(RandomSource random) {
		int free = ~found & (1 << TOYS) - 1;
		if (free == 0) {
			free = ~hung & (1 << TOYS) - 1;
		}
		if (free == 0) {
			return random.nextInt(TOYS);
		}
		int skip = random.nextInt(Integer.bitCount(free));
		for (int kind = 0; ; kind++) {
			if ((free & 1 << kind) != 0 && skip-- == 0) {
				found |= 1 << kind;
				setDirty();
				return kind;
			}
		}
	}

	/** Кто какую повесил. Пустое имя - никто из вас */
	private final Map<Integer, String> by = new java.util.TreeMap<>();
	private int told;

	public void signed(int kind, String name) {
		by.put(Math.floorMod(kind, TOYS), name);
		setDirty();
	}

	/** Такого имени у игрока не бывает: игрушка с биркой Климова */
	private static final String KLIMOV = "@klimov";

	/** К лишнему свёртку - лишняя игрушка, уже подписанная. Нет места - не повесит */
	void klimov(ServerLevel level) {
		if (hung() >= TOYS - 1 || hung() % 3 == 2 || by.containsValue(KLIMOV)) {
			return;       // не съедает ваш свёрток
		}
		int kind = nextToy(level.random);
		if (hang(kind)) {
			by.put(kind, KLIMOV);
			told = new java.util.ArrayList<>(by.keySet()).indexOf(kind);      // первой о ней и скажет
		}
	}

	/** Следующая игрушка по кругу и кто её повесил; null - ещё ни одной */
	public Component whose() {
		List<Integer> all = new java.util.ArrayList<>(by.keySet());
		if (all.isEmpty()) {
			return null;
		}
		int kind = all.get(Math.floorMod(told++, all.size()));
		String name = by.get(kind);
		return name.isEmpty() ? Component.translatable("message.slaviki_story.toy_nobody", Component.translatable("toy.slaviki_story." + kind))
				: Component.translatable("message.slaviki_story.toy_by", Component.translatable("toy.slaviki_story." + kind),
						name.equals(KLIMOV) ? Component.translatable("message.slaviki_story.klimov") : Component.literal(name));
	}

	/** Один раз ночью на ёлке прибавляется игрушка, которую никто не вешал. false - пока нельзя */
	public boolean stranger(ServerLevel level) {
		if (hung() < 2 || hung() >= TOYS - 1 || hung() % 3 == 2) {
			return false;      // не съедает ваш свёрток
		}
		for (ServerPlayer player : level.players()) {
			BlockPos tree = player.isSpectator() ? null : TreeBlock.near(level, player.blockPosition(), 48);
			if (tree != null && !Sight.anyoneSees(level, tree.getCenter()) && Sight.nearest(level, tree.getCenter()) > 4) {
				int kind = nextToy(level.random);
				if (hang(kind)) {
					by.put(kind, "");
					told = new java.util.ArrayList<>(by.keySet()).indexOf(kind);      // первой о ней и скажет
					return true;
				}
				return false;
			}
		}
		return false;
	}

	public boolean met() {
		return met;
	}

	public void meet(boolean seen) {
		met = seen;
		setDirty();
	}

	// ---------- лица ----------

	/** Он забрал человека: к утру на ближайшей к людям ёлке прибавится игрушка с его лицом */
	public void took(ServerPlayer player) {
		ItemStack head = new ItemStack(Items.PLAYER_HEAD);
		head.set(DataComponents.PROFILE, new ResolvableProfile(player.getGameProfile()));
		taken.put(player.getScoreboardName(), head);
		setDirty();
	}

	/** Вешает под утро и только без глаз */
	private void faces(ServerLevel level) {
		long t = Math.floorMod(level.getDayTime(), 24000L);
		if (taken.isEmpty() || t > 9000 && t < FROM) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			BlockPos tree = player.isSpectator() ? null : TreeBlock.near(level, player.blockPosition(), 48);
			if (tree == null || Sight.anyoneSees(level, tree.getCenter()) || Sight.anyoneSees(level, tree.above().getCenter()) || Sight.nearest(level, tree.getCenter()) < 5) {
				continue;
			}
			var next = taken.entrySet().iterator().next();
			if (face(level, tree, next.getValue())) {
				taken.remove(next.getKey());
				setDirty();
			}
			return;
		}
	}

	private static List<Display.ItemDisplay> faces(ServerLevel level, BlockPos tree) {
		return level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(tree).expandTowards(0, 1, 0).inflate(.6), each -> each.getTags().contains(FACE));
	}

	/** false - на ёлке уже нет места */
	private static boolean face(ServerLevel level, BlockPos tree, ItemStack head) {
		int busy = faces(level, tree).size();
		if (busy >= SPOTS.length) {
			return false;
		}
		// первое висит на уровне глаз, со стороны людей; остальным свои сторона и высота. Место - под кончиком лапы, как в tools/yule/art.py
		ServerPlayer near = level.getNearestPlayer(TargetingConditions.forNonCombat().ignoreLineOfSight().range(64), tree.getX(), tree.getY(), tree.getZ()) instanceof ServerPlayer one ? one : null;
		Direction side = near == null ? Direction.SOUTH : Direction.getNearest(near.getX() - tree.getX() - .5, 0, near.getZ() - tree.getZ() - .5);
		for (int i = 0; i < busy; i++) {
			side = side.getClockWise();
		}
		float yaw = side.toYRot();
		Vec3 at = Vec3.atBottomCenterOf(tree).add(side.getStepX() * SPOTS[busy][1], SPOTS[busy][0], side.getStepZ() * SPOTS[busy][1]);
		CompoundTag tag = new CompoundTag();
		tag.put("item", head.save(level.registryAccess()));
		CompoundTag shape = new CompoundTag();
		shape.put("translation", floats(0, 0, 0));
		shape.put("scale", floats(.55f, .55f, .55f));
		shape.put("left_rotation", floats(0, 0, 0, 1));
		shape.put("right_rotation", floats(0, 0, 0, 1));
		tag.put("transformation", shape);
		Display.ItemDisplay display = EntityType.ITEM_DISPLAY.create(level);
		if (display == null) {
			return false;
		}
		display.load(tag);
		display.moveTo(at.x, at.y, at.z, yaw + 180, 0);     // модель головы смотрит назад
		display.addTag(FACE);
		return level.addFreshEntity(display);
	}

	private static ListTag floats(float... all) {
		ListTag list = new ListTag();
		for (float each : all) {
			list.add(FloatTag.valueOf(each));
		}
		return list;
	}

	/** Снять одно лицо с ёлки. null - лиц нет */
	public static ItemStack takeFace(ServerLevel level, BlockPos tree) {
		for (Display.ItemDisplay each : faces(level, tree)) {
			ItemStack head = each.getSlot(0).get().copy();
			each.discard();
			return head;
		}
		return null;
	}

	// ---------- свёртки ----------

	/** Что лежит у двери после этой ночи: null - ничего, true - его свёрток */
	public static Boolean verdict(long seed, long night) {
		Sleigh.Flight flight = Sleigh.flight(seed, night);
		if (flight != null) {
			return flight.broken();
		}
		RandomSource random = RandomSource.create(seed * 13 + night * 0x2545F4914F6CDD1DL);
		random.nextInt();
		return night < EVE || night > LAST ? null : random.nextFloat() < HIS;
	}

	public void tick(ServerLevel level) {
		if (salute > 0) {
			rocket(level);
		}
		if (level.getGameTime() % 20 != 11 || level.players().isEmpty()) {
			return;
		}
		faces(level);
		long night = Math.floorDiv(level.getDayTime() - 12000, 24000L), t = level.getDayTime() - night * 24000;
		if (brought == night || t < FROM) {
			return;
		}
		Boolean his = verdict(level.getSeed(), night);
		if (his == null || t > TO) {
			done(night);
			return;
		}
		Director director = Director.of(level.getServer());
		if (director == null || bring(level, director, his)) {
			done(night);
		}
	}

	private void done(long night) {
		brought = night;
		doors.clear();
		setDirty();
	}

	/** По свёртку на дом. true - все дома обошли */
	private boolean bring(ServerLevel level, Director director, boolean his) {
		boolean all = true;
		for (ServerPlayer player : List.copyOf(level.players())) {
			House house = player.isSpectator() ? null : director.home(player);
			if (house == null || doors.stream().anyMatch(door -> door.closerThan(BlockPos.containing(house.bounds.getCenter()), 24))) {
				continue;
			}
			BlockPos at = house.openings.stream().filter(o -> o.kind() == House.Kind.DOOR)
					.map(o -> porch(level, o)).filter(java.util.Objects::nonNull).findFirst().orElse(null);
			if (at == null) {
				continue;
			}
			Vec3 feet = Vec3.atBottomCenterOf(at);
			if (Sight.anyoneSees(level, feet) || level.players().stream().anyMatch(p -> !p.isSleeping() && !p.isSpectator() && p.position().closerThan(feet, 3))) {
				all = false;      // при людях не кладут, ждём
				continue;
			}
			put(level, at, his);
			steps(level, at, house.bounds.getCenter(), his);
			doors.add(BlockPos.containing(house.bounds.getCenter()));
			setDirty();
		}
		return all;
	}

	/** Сбоку от двери, чтобы не стоял на дороге */
	static BlockPos porch(ServerLevel level, House.Opening door) {
		Vec3 side = door.beside(level, .5);
		List<Vec3> all = new ArrayList<>();
		if (side != null) {
			all.add(side);
		}
		all.add(door.stand(1.5));
		all.add(door.stand(.5));
		for (Vec3 each : all) {
			BlockPos at = BlockPos.containing(each);
			if (free(level, at)) {
				return at;
			}
		}
		return null;
	}

	static boolean free(ServerLevel level, BlockPos at) {
		BlockState here = level.getBlockState(at);
		return (here.isAir() || here.canBeReplaced() && here.getFluidState().isEmpty()) && StoryInit.GIFT.defaultBlockState().canSurvive(level, at);
	}

	static void put(ServerLevel level, BlockPos at, boolean his) {
		level.setBlock(at, StoryInit.GIFT.defaultBlockState().setValue(GiftBlock.WRAP, his ? GiftBlock.HIS : level.random.nextInt(GiftBlock.HIS))
				.setValue(GiftBlock.FACING, Direction.from2DDataValue(level.random.nextInt(4))), 3);
	}

	/** Кто приносил, видно по снегу: человек шагает коротко, он - нет */
	static void steps(ServerLevel level, BlockPos at, Vec3 house, boolean his) {
		if (Math.abs(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) - at.getY()) > 1) {
			return;      // мостик или крыльцо под крышей: снега там нет
		}
		Vec3 from = Vec3.atBottomCenterOf(at), away = from.subtract(house).multiply(1, 0, 1).normalize();
		Tracks.of(level).lay(level, from.add(away.scale(.8)), from.add(away.scale(16)), his ? Tracks.Shape.BARE : Tracks.Shape.BOOT, his ? Tracks.HIS : Tracks.HUMAN);
	}

	/** Положить свёрток рядом с этим местом. false - некуда */
	public static boolean leave(ServerLevel level, BlockPos near, boolean his) {
		for (BlockPos at : BlockPos.withinManhattan(near, 2, 1, 2)) {
			if (free(level, at) && at.distManhattan(near) > 1) {
				put(level, at.immutable(), his);
				return true;
			}
		}
		return false;
	}

	// ---------- салют ----------

	private static final int[] COLORS = {0xC8382E, 0xE0A23A, 0xF0E2B8, 0x4E8F5A, 0x5A7FC0};

	public void celebrate(BlockPos at) {
		salute = 20 * 45;
		tomb = at;
	}

	/** Погасить салют сразу: нужно тестам */
	public void hush() {
		salute = 0;
	}

	private void rocket(ServerLevel level) {
		salute--;
		setDirty();
		// сначала редкие одиночные, к концу гуще
		if (level.random.nextInt(salute > 600 ? 14 : salute > 160 ? 6 : 2) > 0) {
			return;
		}
		List<Vec3> around = new ArrayList<>(level.players().stream().map(ServerPlayer::position).toList());
		if (tomb != null) {
			around.add(tomb.getCenter());
		}
		RandomSource random = level.random;
		Vec3 from = around.get(random.nextInt(around.size()));
		double angle = random.nextDouble() * Math.PI * 2, far = 12 + random.nextDouble() * 16;
		int x = Mth.floor(from.x + Math.cos(angle) * far), z = Mth.floor(from.z + Math.sin(angle) * far);
		if (!ru.slaviki.horror.park.Atlas.live(level, new BlockPos(x, 64, z))) {
			return;
		}
		ItemStack stack = new ItemStack(Items.FIREWORK_ROCKET);
		List<FireworkExplosion> bursts = new ArrayList<>();
		for (int i = 0, n = 2 + random.nextInt(2); i < n; i++) {
			bursts.add(new FireworkExplosion(i == 0 || random.nextInt(3) > 0 ? FireworkExplosion.Shape.LARGE_BALL : FireworkExplosion.Shape.BURST,
					IntList.of(COLORS[random.nextInt(COLORS.length)], COLORS[random.nextInt(COLORS.length)]), IntList.of(0xF0E2B8), random.nextInt(3) > 0, random.nextInt(3) > 0));
		}
		stack.set(DataComponents.FIREWORKS, new Fireworks(1 + random.nextInt(2), bursts));
		level.addFreshEntity(new FireworkRocketEntity(level, x + .5, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1, z + .5, stack));
	}

	// ---------- сохранение ----------

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putInt("Found", found);
		tag.putInt("Hung", hung);
		CompoundTag names = new CompoundTag();
		by.forEach((kind, name) -> names.putString(String.valueOf(kind), name));
		tag.put("By", names);
		tag.putLong("Brought", brought);
		tag.putBoolean("Met", met);
		tag.putLongArray("Doors", doors.stream().mapToLong(BlockPos::asLong).toArray());
		if (salute > 0) {
			tag.putInt("Salute", salute);
			if (tomb != null) {
				tag.putLong("Tomb", tomb.asLong());
			}
		}
		CompoundTag heads = new CompoundTag();
		taken.forEach((name, head) -> heads.put(name, head.save(registries)));
		tag.put("Taken", heads);
		return tag;
	}

	/** Как после перезагрузки мира */
	public static Yule copy(Yule yule, HolderLookup.Provider registries) {
		return load(yule.save(new CompoundTag(), registries), registries);
	}

	private static Yule load(CompoundTag tag, HolderLookup.Provider registries) {
		Yule yule = new Yule();
		yule.found = tag.getInt("Found");
		yule.hung = tag.getInt("Hung");
		CompoundTag names = tag.getCompound("By");
		names.getAllKeys().forEach(kind -> yule.by.put(Integer.parseInt(kind), names.getString(kind)));
		yule.brought = tag.getLong("Brought");
		yule.met = tag.getBoolean("Met");
		for (long at : tag.getLongArray("Doors")) {
			yule.doors.add(BlockPos.of(at));
		}
		yule.salute = tag.getInt("Salute");
		yule.tomb = tag.contains("Tomb") ? BlockPos.of(tag.getLong("Tomb")) : null;
		CompoundTag heads = tag.getCompound("Taken");
		for (String name : heads.getAllKeys()) {
			ItemStack.parse(registries, heads.getCompound(name)).ifPresent(head -> yule.taken.put(name, head));
		}
		return yule;
	}
}
