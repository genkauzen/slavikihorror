package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import ru.slaviki.horror.voice.Radios;

/**
 * Дела смены заповедника: не «добудь восемь угля», а место в мире, выбор и подвох.
 * Лыжник - вешки в снегу, след раздваивается. Костры - три огня до темноты, один ночью погасят. Перекличка - откликается лишний.
 */
public final class Duty {
	/** Шаг вешек: у человека и у того, кто ставил вешки вместо него */
	static final int HIS = 13, WRONG = 23;
	/** На какой вешке след раздваивается */
	private static final int FORK = 3;
	/** Костры не ближе стольких блоков друг к другу */
	static final int APART = 20;
	/** Перекличка: с этого часа ночи и сколько на неё есть */
	static final int CALL = 14500, CALL_ENDS = 20500;
	private static final int NEAR = 64;

	private final List<BlockPos> real = new ArrayList<>(), wrong = new ArrayList<>();
	/** Какие вешки уже стоят: сперва настоящие, потом ложные */
	private final Set<Integer> standing = new HashSet<>();
	private boolean sprung;

	private final List<BlockPos> fires = new ArrayList<>();
	private boolean doused;

	private boolean called;
	private final Places places = new Places();
	/** Мимо каких вешек уже прошли: круг короче, и стоять на месте не выйдет */
	private final Set<Integer> passed = new HashSet<>();
	/** Это дело уже было в этом месяце: второй раз с подвохом */
	private boolean again, fourth;
	private final Set<UUID> answered = new HashSet<>();
	/** Когда отзовётся лишний, игровое время. 0 - не ждём */
	private long extra;

	void clear() {
		real.clear();
		wrong.clear();
		standing.clear();
		fires.clear();
		answered.clear();
		places.clear();
		passed.clear();
		sprung = doused = called = broke = again = fourth = false;
		extra = 0;
	}

	void twist(boolean second) {
		again = second;
		places.twist(second);
	}

	public Places places() {
		return places;
	}

	/** Куда вести стрелку поручения дня: SKIER, PHOTO, LINE или места Places */
	BlockPos target(ServerLevel level, Errand errand, ServerPlayer reader) {
		if (errand == null) {
			return null;
		}
		BlockPos p = places.where();
		if (p != null) {
			return p;
		}
		if (errand == Errand.SKIER) {
			for (BlockPos pos : real) {
				if (reader.blockPosition().distSqr(pos) > 7 * 7 && (pos.getY() != 0 || !standing.isEmpty())) {
					return pos;
				}
			}
			return real.isEmpty() ? null : real.getLast();
		}
		if (errand == Errand.PHOTO) {
			return ru.slaviki.horror.story.trail.TrapBlock.known(level).stream()
					.min(java.util.Comparator.comparingDouble(pos -> pos.distSqr(reader.blockPosition()))).orElse(null);
		}
		if (errand == Errand.LINE) {
			return Towers.of(level).all().stream().filter(Towers.Tower::alive)
					.map(t -> t.at()).min(java.util.Comparator.comparingDouble(pos -> pos.distSqr(reader.blockPosition()))).orElse(null);
		}
		return null;
	}

	/** Раз в секунду */
	void tick(ServerLevel level, Story story) {
		Errand errand = story.errand();
		if (errand == null || !errand.duty) {
			return;
		}
		List<ServerPlayer> here = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList();
		if (here.isEmpty()) {
			return;
		}
		switch (errand) {
			case SKIER -> skier(level, story, here);
			case FIRES -> fires(level, story, here);
			case ROLL_CALL -> rollCall(level, story, here);
			case LINE -> line(level, story);
			default -> {
				if (Places.owns(errand)) {
					places.tick(level, story, errand, here);
				}
			}
		}
	}

	// ---------- лыжник ----------

	public List<BlockPos> trail(boolean his) {
		return his ? real : wrong;
	}

	/** Проложить обе лыжни от человека. Биомы известны и там, где мир ещё не создан, поэтому море обходит заранее. */
	public void lay(ServerLevel level, BlockPos from) {
		real.clear();
		wrong.clear();
		standing.clear();
		sprung = false;
		double best = -1, angle = 0;
		for (int i = 0; i < 12; i++) {
			double turn = level.random.nextDouble() * Math.PI * 2, land = level.random.nextDouble() * .5;
			for (int far = 30; far < 180; far += 25) {
				land += dry(level, from.offset((int) (Math.cos(turn) * far), 0, (int) (Math.sin(turn) * far))) ? 1 : 0;
			}
			if (land > best) {
				best = land;
				angle = turn;
			}
		}
		double x = from.getX() + Math.cos(angle) * 28, z = from.getZ() + Math.sin(angle) * 28;
		double bend = (level.random.nextDouble() - .5) * .12;
		for (int i = 0; i < 9; i++) {
			real.add(new BlockPos((int) x, 0, (int) z));
			if (i == FORK) {
				double side = angle + (level.random.nextBoolean() ? .75 : -.75), wx = x, wz = z;
				for (int k = 0; k < 4; k++) {
					wx += Math.cos(side) * WRONG;
					wz += Math.sin(side) * WRONG;
					wrong.add(new BlockPos((int) wx, 0, (int) wz));
				}
				bend = side > angle ? -Math.abs(bend) : Math.abs(bend);      // настоящая уходит в другую сторону
			}
			angle += bend;
			x += Math.cos(angle) * HIS;
			z += Math.sin(angle) * HIS;
		}
		if (again) {
			// второй раз вешки делают круг и приводят к вам же: он шёл не от вас, а к вам
			wrong.clear();
			double side = level.random.nextBoolean() ? 1 : -1, start = Math.atan2(from.getZ() - real.getFirst().getZ(), from.getX() - real.getFirst().getX());
			double cx = (from.getX() + real.getFirst().getX()) / 2., cz = (from.getZ() + real.getFirst().getZ()) / 2., wide = Math.hypot(from.getX() - cx, from.getZ() - cz) + 8;
			for (int i = 1; i < real.size(); i++) {
				double turn = start + Math.PI - side * Math.PI * 1.05 * i / (real.size() - 1);
				real.set(i, new BlockPos((int) (cx + Math.cos(turn) * wide), 0, (int) (cz + Math.sin(turn) * wide)));
			}
		}
	}

	static boolean dry(ServerLevel level, BlockPos at) {
		var biome = level.getUncachedNoiseBiome(at.getX() >> 2, level.getSeaLevel() >> 2, at.getZ() >> 2);
		return !biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_RIVER);
	}

	/** До развилки ведёт стрелка, дальше надо сравнить шаг. */
	public BlockPos fork() {
		return real.size() > FORK ? real.get(FORK) : null;
	}

	public void skier(ServerLevel level, SavedData owner, List<ServerPlayer> here) {
		if (real.isEmpty()) {
			lay(level, here.get(level.random.nextInt(here.size())).blockPosition());
			owner.setDirty();
		}
		for (int i = 0; i < real.size() + wrong.size(); i++) {
			boolean his = i < real.size();
			List<BlockPos> line = his ? real : wrong;
			int k = his ? i : i - real.size();
			BlockPos at = line.get(k);
			ServerPlayer near = here.stream().filter(p -> flat(p, at) < NEAR).findFirst().orElse(null);
			if (near == null || !ru.slaviki.horror.park.Atlas.live(level, at)) {
				continue;
			}
			if (standing.add(i)) {
				line.set(k, k < line.size() - 1 ? pole(level, at) : his ? rest(level, at) : pole(level, at));
				owner.setDirty();
			}
			if (again && his && flat(near, at) < 9) {
				if (passed.add(k)) {
					owner.setDirty();
				}
			}
			if (owner instanceof Story story && k == line.size() - 1 && (!again || passed.size() > 6)) {
				ServerPlayer close = here.stream().filter(p -> flat(p, at) < 7).findFirst().orElse(null);
				if (close == null) {
					continue;
				}
				if (his) {
					if (!story.errandDone()) {
						close.displayClientMessage(Component.translatable("message.slaviki_story.skier" + (again ? "_again" : "")), false);
						story.count(level, 1);
					}
				} else if (!sprung) {
					sprung = true;
					owner.setDirty();
					Shift.SIGN.invoker().heard(level, Shift.Sign.AMBUSH, close.getUUID());
				}
			}
		}
	}

	private static double flat(Player player, BlockPos at) {
		return Math.hypot(player.getX() - at.getX() - .5, player.getZ() - at.getZ() - .5);
	}

	/** Ровное сухое место рядом. null - кругом вода или чужая постройка */
	static BlockPos ground(ServerLevel level, BlockPos at) {
		for (int i = 0; i < 24; i++) {
			int spread = i / 5;
			BlockPos column = at.offset(level.random.nextInt(spread * 2 + 1) - spread, 0, level.random.nextInt(spread * 2 + 1) - spread);
			if (!ru.slaviki.horror.park.Atlas.live(level, column)) {
				continue;
			}
			BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			// снежный слой - не препятствие, вешка встаёт на землю под ним
			if (level.getBlockState(feet.below()).is(Blocks.SNOW)) {
				feet = feet.below();
			}
			BlockState ground = level.getBlockState(feet.below());
			if (ground.isFaceSturdy(level, feet.below(), Direction.UP) && ground.getFluidState().isEmpty() && level.getBlockEntity(feet.below()) == null
					&& level.getBlockState(feet).canBeReplaced() && level.getBlockState(feet.above()).canBeReplaced() && level.getBlockState(feet.above(2)).canBeReplaced()
					&& (ground.is(net.minecraft.tags.BlockTags.DIRT) || ground.is(net.minecraft.tags.BlockTags.SNOW) || ground.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)
					|| ground.is(net.minecraft.tags.BlockTags.SAND) || ground.is(Blocks.GRAVEL))) {
				return feet;
			}
		}
		return null;
	}

	/** Вешка: жердь с красной тряпкой, видна над снегом издалека */
	private static BlockPos pole(ServerLevel level, BlockPos at) {
		BlockPos feet = ground(level, at);
		if (feet == null) {
			return at;
		}
		level.setBlock(feet, Blocks.SPRUCE_FENCE.defaultBlockState(), 3);
		level.setBlock(feet.above(), Blocks.SPRUCE_FENCE.defaultBlockState(), 3);
		level.setBlock(feet.above(2), Blocks.RED_CARPET.defaultBlockState(), 3);
		return feet;
	}

	/** Последний привал: потухший костёр, рюкзак и поднятый воротник снега вокруг */
	private static BlockPos rest(ServerLevel level, BlockPos at) {
		BlockPos feet = ground(level, at);
		if (feet == null) {
			return at;
		}
		level.setBlock(feet, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP), 3);
		if (level.getBlockEntity(feet) instanceof RandomizableContainerBlockEntity box) {
			box.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, StoryInit.id("chests/shift_rich")), level.random.nextLong());
		}
		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockPos fire = feet.relative(side, 2);
			if (level.getBlockState(fire).canBeReplaced() && level.getBlockState(fire.below()).isFaceSturdy(level, fire.below(), Direction.UP)) {
				level.setBlock(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false), 3);
				break;
			}
		}
		return feet;
	}

	// ---------- костры ----------

	private void fires(ServerLevel level, Story story, List<ServerPlayer> here) {
		int time = (int) Math.floorMod(level.getDayTime(), 24000L);
		if (!story.errandDone()) {
			for (ServerPlayer player : here) {
				for (BlockPos pos : BlockPos.betweenClosed(player.blockPosition().offset(-4, -2, -4), player.blockPosition().offset(4, 2, 4))) {
					if (burns(level, pos) && fires.stream().noneMatch(one -> one.distSqr(pos) < APART * APART)) {
						fires.add(pos.immutable());
						story.setDirty();
						story.count(level, 1);
					}
				}
			}
			return;
		}
		// второй раз ничего не гаснет: загорается лишний
		if (again) {
			if (!fourth && time > 13500 && time < 21000 && level.random.nextInt(30) == 0) {
				ServerPlayer one = here.get(level.random.nextInt(here.size()));
				double turn = level.random.nextDouble() * Math.PI * 2;
				BlockPos feet = ground(level, one.blockPosition().offset((int) (Math.cos(turn) * 34), 0, (int) (Math.sin(turn) * 34)));
				if (feet != null && !ru.slaviki.horror.intruder.Sight.anyoneSees(level, feet.getCenter())) {
					fourth = true;
					story.setDirty();
					level.setBlock(feet, Blocks.CAMPFIRE.defaultBlockState(), 3);
					here.forEach(p -> p.displayClientMessage(Component.translatable("message.slaviki_story.fire_fourth"), true));
					Shift.SIGN.invoker().heard(level, Shift.Sign.VISIT, one.getUUID());
				}
			}
			return;
		}
		// ночью один гаснет: идти и зажечь снова или остаться дома, решают сами
		if (!doused && time > 15000 && time < 21000 && level.random.nextInt(60) == 0) {
			for (BlockPos fire : fires) {
				if (ru.slaviki.horror.park.Atlas.live(level, fire) && burns(level, fire) && here.stream().allMatch(p -> flat(p, fire) > 12)) {
					doused = true;
					story.setDirty();
					level.setBlock(fire, level.getBlockState(fire).setValue(CampfireBlock.LIT, false), 3);
					level.playSound(null, fire, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.6f, .7f);
					here.forEach(p -> p.displayClientMessage(Component.translatable("message.slaviki_story.fire_out"), true));
					here.stream().min(java.util.Comparator.comparingDouble(p -> flat(p, fire)))
							.ifPresent(p -> Shift.SIGN.invoker().heard(level, Shift.Sign.VISIT, p.getUUID()));
					return;
				}
			}
		}
	}

	private static boolean burns(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof CampfireBlock && state.getValue(CampfireBlock.LIT);
	}

	// ---------- линия ----------

	/** Обрыв бывает в эти часы, если в вышке горит свет */
	static final int BREAKS = 12600, BROKE = 19500;
	private boolean broke;

	/** Столбики тропы по порядку от вышки */
	static List<BlockPos> span(ServerLevel level, Towers.Tower tower) {
		net.minecraft.world.phys.Vec3 at = tower.at().getCenter().multiply(1, 0, 1);
		BlockPos first = ru.slaviki.horror.story.trail.Trails.near(level, tower.at().getCenter(), 90).stream()
				.min(java.util.Comparator.comparingDouble(pos -> Math.hypot(pos.getX() - at.x, pos.getZ() - at.z))).orElse(null);
		if (first == null || Math.hypot(first.getX() - at.x, first.getZ() - at.z) > 36) {
			return List.of();
		}
		return ru.slaviki.horror.story.trail.Trails.chain(level, first.getCenter(), first.getCenter().subtract(at), 2, 7);
	}

	private void line(ServerLevel level, Story story) {
		int time = (int) Math.floorMod(level.getDayTime(), 24000L);
		if (broke || story.errandDone() || time < BREAKS || time > BROKE || level.random.nextInt(40) != 0) {
			return;
		}
		snap(level, story);
	}

	/** Порвать линию у вышки, где горит свет. false - негде */
	boolean snap(ServerLevel level, Story story) {
		return breakLine(level, story) != null;
	}

	public BlockPos breakLine(ServerLevel level, SavedData owner) {
		Towers towers = Towers.of(level);
		for (Towers.Tower tower : towers.all()) {
			List<BlockPos> span = tower.alive() ? span(level, tower) : List.of();
			if (span.size() < 4) {
				continue;
			}
			// не у крыльца и не на краю света
			int number = 3 + level.random.nextInt(span.size() - 3);
			towers.sever(level, tower, span.get(number - 1), number);
			broke = true;
			owner.setDirty();
			for (ServerPlayer player : level.players()) {
				if (player.blockPosition().closerThan(tower.at(), 60) || onAir(player)) {
					player.displayClientMessage(Component.translatable("message.slaviki_story.severed", number), false);
				}
			}
			return tower.severedAt;
		}
		return null;
	}

	// ---------- перекличка ----------

	private void rollCall(ServerLevel level, Story story, List<ServerPlayer> here) {
		int time = (int) Math.floorMod(level.getDayTime(), 24000L);
		if (extra > 0 && level.getGameTime() >= extra) {
			extra = 0;
			story.setDirty();
			ServerPlayer about = here.get(level.random.nextInt(here.size()));
			// все отозвались, но в эфире есть ещё один голос
			if (again) {
				// второй раз лишний называется вашим именем
				here.stream().filter(Duty::onAir).forEach(p -> {
					p.playNotifySound(StoryInit.SHIFT, SoundSource.VOICE, .9f, 1);
					p.displayClientMessage(Component.translatable("message.slaviki_story.roll_name", about.getScoreboardName()), false);
				});
			} else {
				say(here, "roll_extra", answered.size() + 1);
			}
			Shift.SIGN.invoker().heard(level, Shift.Sign.VISIT, about.getUUID());
		}
		if (story.errandDone() || time < CALL || time > CALL_ENDS) {
			return;
		}
		List<ServerPlayer> posts = here.stream().filter(Duty::onAir).toList();
		if (posts.isEmpty()) {
			return;
		}
		if (!called) {
			called = true;
			story.setDirty();
			say(here, "roll_call", posts.size());
		}
		for (ServerPlayer player : posts) {
			if (talks(player) && answered.add(player.getUUID())) {
				story.setDirty();
				say(here, "roll_post", answered.size());
			}
		}
		if (posts.stream().allMatch(p -> answered.contains(p.getUUID()))) {
			extra = level.getGameTime() + 20 * (5 + level.random.nextInt(5));
			story.count(level, 1);
		}
	}

	/** Говорит в рацию прямо сейчас или со стационарной рации вышки */
	private static boolean talks(Player player) {
		if (Radios.belt(player).stream().anyMatch(radio -> radio.getOrDefault(Radios.LIVE, false))) {
			return true;
		}
		ru.slaviki.horror.voice.Voice voice = ru.slaviki.horror.voice.Voice.current();
		return voice != null && voice.air.talking(player.getUUID());
	}

	public static boolean onAir(Player player) {
		if (Radios.working(player) != null) {
			return true;
		}
		if (player instanceof ServerPlayer sp) {
			Towers.Tower tower = Towers.of(sp.serverLevel()).near(sp.blockPosition(), 12);
			return tower != null && tower.talks();
		}
		return false;
	}

	private static void say(List<ServerPlayer> here, String key, int number) {
		for (ServerPlayer player : here) {
			if (onAir(player)) {
				player.playNotifySound(StoryInit.SHIFT, SoundSource.VOICE, .9f, 1);
				player.displayClientMessage(Component.translatable("message.slaviki_story." + key, number), false);
			}
		}
	}

	// ---------- запись ----------

	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putLongArray("Real", real.stream().mapToLong(BlockPos::asLong).toArray());
		tag.putLongArray("Wrong", wrong.stream().mapToLong(BlockPos::asLong).toArray());
		tag.putLongArray("Fires", fires.stream().mapToLong(BlockPos::asLong).toArray());
		tag.putIntArray("Standing", new ArrayList<>(standing));
		tag.put("Places", places.save());
		tag.putBoolean("Again", again);
		tag.putIntArray("Passed", new ArrayList<>(passed));
		tag.putBoolean("Fourth", fourth);
		tag.putBoolean("Broke", broke);
		tag.putBoolean("Sprung", sprung);
		tag.putBoolean("Doused", doused);
		tag.putBoolean("Called", called);
		tag.putLong("Extra", extra);
		CompoundTag who = new CompoundTag();
		answered.forEach(id -> who.putUUID(id.toString(), id));
		tag.put("Answered", who);
		return tag;
	}

	public void load(CompoundTag tag) {
		clear();
		for (long at : tag.getLongArray("Real")) {
			real.add(BlockPos.of(at));
		}
		for (long at : tag.getLongArray("Wrong")) {
			wrong.add(BlockPos.of(at));
		}
		for (long at : tag.getLongArray("Fires")) {
			fires.add(BlockPos.of(at));
		}
		for (int i : tag.getIntArray("Standing")) {
			standing.add(i);
		}
		places.load(tag.getCompound("Places"));
		again = tag.getBoolean("Again");
		for (int i : tag.getIntArray("Passed")) {
			passed.add(i);
		}
		fourth = tag.getBoolean("Fourth");
		broke = tag.getBoolean("Broke");
		sprung = tag.getBoolean("Sprung");
		doused = tag.getBoolean("Doused");
		called = tag.getBoolean("Called");
		extra = tag.getLong("Extra");
		CompoundTag who = tag.getCompound("Answered");
		for (String key : who.getAllKeys()) {
			answered.add(who.getUUID(key));
		}
	}
}
