package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.saveddata.SavedData;
import ru.slaviki.horror.home.MugsBlock;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.story.yule.SnowmanBlock;
import ru.slaviki.horror.story.yule.Yule;
import ru.slaviki.horror.story.cases.Cases;

/**
 * Пять мест, куда страшно идти: холм с вашим именем, накрытый стол, снеговики, книга жильцов на пне, музыка в лесу.
 * В каждом одно решение на месте, и от него зависит ночь. Правило каждого - одна фраза в самом поручении.
 * Второй раз за месяц то же место приходит с подвохом: again.
 */
public final class Places {
	private static final int BUILDS = 60, CLOSE = 6;
	/** С этого часа ночь решает за вас */
	private static final int DARK = 13500, PLAYS = 11000, FALLS_SILENT = 18500;

	private BlockPos at;
	private boolean built, again, came;
	/** 0 - ничего не решили, 1 - решили */
	private int state;
	private String name = "";
	private UUID who;
	/** Снеговики: первый - лишний */
	private final List<BlockPos> parts = new ArrayList<>();
	private int people = 1;

	static boolean owns(Errand errand) {
		return errand == Errand.GRAVE || errand == Errand.SUPPER || errand == Errand.SNOWMEN || errand == Errand.BOOK || errand == Errand.MUSIC;
	}

	static void init() {
		// Выбор у вешки, стола или книги.
		UseBlockCallback.EVENT.register((player, any, hand, hit) -> {
			if (!player.isShiftKeyDown() || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			if (any instanceof ServerLevel level && player instanceof ServerPlayer one && level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
				if (Cases.of(level.getServer()).use(one, hit.getBlockPos())) {
					return InteractionResult.SUCCESS;
				}
				if (!any.getBlockState(hit.getBlockPos()).is(Blocks.LECTERN)) {
					return InteractionResult.PASS;
				}
				Story story = Story.of(level);
				if (story.errand() == Errand.BOOK && story.duty().places().cross(level, story, hit.getBlockPos(), one)) {
					return InteractionResult.SUCCESS;
				}
			}
			return InteractionResult.PASS;
		});
	}

	void clear() {
		at = null;
		built = came = again = false;
		state = 0;
		name = "";
		who = null;
		parts.clear();
	}

	void twist(boolean second) {
		again = second;
	}

	/** Для тестов: место прямо здесь */
	void here(BlockPos pos) {
		at = built ? at : pos;
	}

	public boolean ready() {
		return built;
	}

	/** Куда идти; null - ещё не выбрано или уже решено */
	public BlockPos where() {
		return state == 0 ? at : null;
	}

	// ---------- раз в секунду ----------

	void tick(ServerLevel level, Story story, Errand errand, List<ServerPlayer> here) {
		ServerPlayer near = prepare(level, story, errand, here);
		if (near == null) {
			return;
		}
		double far = flat(near, at);
		int time = (int) Math.floorMod(level.getDayTime(), 24000L);
		if (!came && far < CLOSE && Math.abs(near.getY() - at.getY()) < 8 && (errand != Errand.MUSIC || time > PLAYS)) {
			came = true;
			story.setDirty();
			tell(here, near, errand.id() + (again ? "_again" : ""), name);
			if (errand != Errand.BOOK) {
				story.count(level, 1);
			}
		}
		if (state == 0) {
			decide(level, story, errand, here, near, time);
		}
	}

	/** Для долгого дела строим то же место, без решения по часам. */
	public ServerPlayer prepare(ServerLevel level, SavedData owner, Errand errand, List<ServerPlayer> here) {
		if (at == null) {
			choose(level, errand, here);
			owner.setDirty();
		}
		ServerPlayer near = here.stream().min(Comparator.comparingDouble(p -> flat(p, at))).orElseThrow();
		double far = flat(near, at);
		if (!built) {
			if (far >= BUILDS || !ru.slaviki.horror.park.Atlas.live(level, at)) {
				return null;
			}
			Vec3 feet = Vec3.atBottomCenterOf(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at));
			if (far < 5 || !Sight.anyoneSees(level, feet)) {
				build(level, errand, near);
				owner.setDirty();
			} else if (far < 14) {
				// идут прямо сюда и не отводят глаз: на виду ничего не появляется, место отступает глубже в лес
				double k = 30 / Math.max(1, far);
				at = at.offset((int) ((at.getX() - near.getX()) * k), 0, (int) ((at.getZ() - near.getZ()) * k));
				owner.setDirty();
			}
			return null;
		}
		if (!ru.slaviki.horror.park.Atlas.live(level, at)) {
			return null;
		}
		return near;
	}

	private void decide(ServerLevel level, Story story, Errand errand, List<ServerPlayer> here, ServerPlayer near, int time) {
		switch (errand) {
			case GRAVE -> {
				if (!again && dug(level)) {
					// раскопали: вещи ваши, а он узнал, что вы видели
					settle(story);
					tell(here, near, "grave_dug", name);
					sign(level, Shift.Sign.VISIT, who == null ? near.getUUID() : who);
				} else if (again && came) {
					settle(story);
					sign(level, Shift.Sign.HUNT, null);
				}
			}
			case SUPPER -> {
				BlockState state = level.getBlockState(at);
				int hot = MugsBlock.hot(state);
				int count = state.getBlock() instanceof MugsBlock ? state.getValue(MugsBlock.COUNT) : 0;
				if (came && !again && hot <= people) {
					settle(story);
					tell(here, near, "supper_out", "");
					sign(level, Shift.Sign.CALM, null);
				} else if (came && again && (count == 0 || count >= Math.max(2, people))) {
					settle(story);
					tell(here, near, "supper_out", "");
					sign(level, Shift.Sign.CALM, null);
				} else if (time > DARK && time < 23000) {
					settle(story);
					sign(level, Shift.Sign.VISIT, here.get(level.random.nextInt(here.size())).getUUID());
				}
			}
			case SNOWMEN -> {
				int gone = -1;
				for (int i = 0; i < parts.size(); i++) {
					if (!(level.getBlockState(parts.get(i)).getBlock() instanceof SnowmanBlock)) {
						gone = i;
						break;
					}
				}
				if (gone == 0) {
					settle(story);
					tell(here, near, "snowmen_right", "");
					ItemStack toy = new ItemStack(StoryInit.TOY);
					toy.set(StoryInit.TOY_KIND, Yule.of(level.getServer()).nextToy(level.random));
					Block.popResource(level, parts.getFirst(), toy);
					sign(level, Shift.Sign.CALM, null);
				} else if (gone > 0) {
					// сломали не того: остальные уже смотрят на вас
					settle(story);
					for (BlockPos one : parts) {
						face(level, one, near.blockPosition());
					}
					level.playSound(null, at, SoundEvents.SNOW_STEP, SoundSource.BLOCKS, 1.2f, .5f);
					sign(level, Shift.Sign.HUNT, null);
				} else if (time > DARK && time < 23000) {
					settle(story);
					sign(level, Shift.Sign.VISIT, near.getUUID());
				}
			}
			case BOOK -> {
				if (time > DARK && time < 23000) {
					settle(story);
					ServerPlayer marked = again ? here.stream().filter(p -> p.getUUID().equals(who)).findFirst().orElse(near) : here.get(level.random.nextInt(here.size()));
					sign(level, Shift.Sign.VISIT, marked.getUUID());
				}
			}
			case MUSIC -> {
				if (!(level.getBlockEntity(at) instanceof JukeboxBlockEntity box) || box.getTheItem().isEmpty()) {
					if (came || time > PLAYS) {
						// пластинка ваша, но слушал её он
						settle(story);
						story.count(level, 1);
						tell(here, near, "music_off", "");
						sign(level, again ? Shift.Sign.AMBUSH : Shift.Sign.HUNT, near.getUUID());
					}
					return;
				}
				if (time > FALLS_SILENT && time < 23000) {
					settle(story);
					box.getSongPlayer().stop(level, level.getBlockState(at));
					sign(level, Shift.Sign.CALM, null);
				} else if (time > PLAYS && time < 23000 && !box.getSongPlayer().isPlaying()) {
					box.setTheItem(box.getTheItem().copy());       // доиграла - ставит сначала
				}
			}
			default -> {
			}
		}
	}

	public boolean dug(ServerLevel level) {
		return !level.getBlockState(at).is(Blocks.COARSE_DIRT);
	}

	private void settle(Story story) {
		state = 1;
		story.setDirty();
	}

	/** Вычеркнутого сегодня не тронут. Один раз на всех; во второй раз чужое имя меняют на своё */
	private boolean cross(ServerLevel level, Story story, BlockPos book, ServerPlayer player) {
		if (!book.equals(at) || state != 0) {
			return false;
		}
		settle(story);
		story.count(level, 1);
		crossOut(level, player, "message.slaviki_story.book_" + (again ? "swap" : "crossed"));
		List<ServerPlayer> others = level.players().stream().filter(p -> p != player && p.isAlive() && !p.isSpectator()).toList();
		if (again) {
			sign(level, Shift.Sign.VISIT, player.getUUID());       // взял на себя
		} else if (others.isEmpty()) {
			sign(level, Shift.Sign.CALM, null);
		} else {
			sign(level, Shift.Sign.VISIT, others.get(level.random.nextInt(others.size())).getUUID());
		}
		return true;
	}

	public void crossOut(ServerLevel level, ServerPlayer player, String key) {
		level.playSound(null, at, StoryInit.PENCIL, SoundSource.BLOCKS, 1, .8f);
		List<ServerPlayer> all = level.getServer().getPlayerList().getPlayers();
		all.forEach(p -> p.displayClientMessage(Component.translatable(key, player.getScoreboardName()), false));
	}

	private static void sign(ServerLevel level, Shift.Sign sign, UUID about) {
		Shift.SIGN.invoker().heard(level, sign, about);
	}

	private static void tell(List<ServerPlayer> here, ServerPlayer near, String key, String name) {
		here.stream().filter(p -> p.distanceTo(near) < 24).forEach(p -> p.displayClientMessage(Component.translatable("message.slaviki_story." + key, name), false));
	}

	private static double flat(ServerPlayer player, BlockPos at) {
		return Math.hypot(player.getX() - at.getX() - .5, player.getZ() - at.getZ() - .5);
	}

	// ---------- место ----------

	private void choose(ServerLevel level, Errand errand, List<ServerPlayer> here) {
		BlockPos from = here.get(level.random.nextInt(here.size())).blockPosition();
		ServerPlayer named = here.get(level.random.nextInt(here.size()));
		who = named.getUUID();
		name = named.getScoreboardName();
		people = here.size();
		double close = errand == Errand.SNOWMEN ? again ? 9 : 18 : 75, wide = errand == Errand.SNOWMEN ? 8 : 50, best = -1;
		for (int i = 0; i < 24; i++) {
			double turn = level.random.nextDouble() * Math.PI * 2, far = close + level.random.nextDouble() * wide, dry = level.random.nextDouble() * .5;
			BlockPos spot = from.offset((int) (Math.cos(turn) * far), 0, (int) (Math.sin(turn) * far));
			dry += Duty.dry(level, spot) ? 2 : 0;
			dry += Duty.dry(level, from.offset((int) (Math.cos(turn) * far / 2), 0, (int) (Math.sin(turn) * far / 2))) ? 1 : 0;
			if (dry > best) {
				best = dry;
				at = spot;
			}
		}
	}

	private void build(ServerLevel level, Errand errand, ServerPlayer near) {
		BlockPos feet = Duty.ground(level, at);
		if (feet == null) {
			at = null;      // вода или чужая постройка: место выберется другое
			return;
		}
		at = feet;
		built = true;
		Direction out = Direction.getNearest(near.getX() - feet.getX(), 0, near.getZ() - feet.getZ());
		switch (errand) {
			case GRAVE -> grave(level, feet, out);
			case SUPPER -> supper(level, feet, out);
			case SNOWMEN -> snowmen(level, feet, near);
			case BOOK -> book(level, feet, out);
			case MUSIC -> {
				level.setBlock(feet, Blocks.JUKEBOX.defaultBlockState(), 3);
				put(level, feet.relative(out, 2), chair(out));
				if (level.getBlockEntity(feet) instanceof JukeboxBlockEntity box) {
					box.setTheItem(new ItemStack(Items.MUSIC_DISC_STAL));
					box.getSongPlayer().stop(level, level.getBlockState(feet));
				}
			}
			default -> {
			}
		}
	}

	private static void put(ServerLevel level, BlockPos pos, BlockState state) {
		for (BlockPos one : new BlockPos[]{pos, pos.above(), pos.below()}) {
			boolean snow = level.getBlockState(one.below()).is(Blocks.SNOW);
			BlockPos feet = snow ? one.below() : one;
			if (level.getBlockState(feet).canBeReplaced() && level.getBlockState(feet.above()).canBeReplaced() && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)) {
				level.setBlock(feet, state, 3);
				return;
			}
		}
	}

	/** Стул лицом к середине */
	private static BlockState chair(Direction side) {
		return Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, side);
	}

	private void grave(ServerLevel level, BlockPos feet, Direction out) {
		BlockPos head = feet.relative(out.getOpposite());
		if (!again) {
			// вровень со снегом: тёмный свежий прямоугольник, а под ним ящик
			BlockPos two = feet.relative(out);
			at = feet.below();
			level.setBlock(feet.below(2), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP), 3);
			if (level.getBlockEntity(feet.below(2)) instanceof RandomizableContainerBlockEntity box) {
				box.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, StoryInit.id("chests/shift_rich")), level.random.nextLong());
			}
			level.setBlock(feet, Blocks.AIR.defaultBlockState(), 3);
			level.setBlock(at, Blocks.COARSE_DIRT.defaultBlockState(), 3);
			if (level.getBlockState(two).canBeReplaced() && level.getBlockState(two.below()).isFaceSturdy(level, two.below(), Direction.UP)) {
				level.setBlock(two, Blocks.AIR.defaultBlockState(), 3);
				level.setBlock(two.below(), Blocks.COARSE_DIRT.defaultBlockState(), 3);
			}
		} else {
			// та же могила, только открытая и пустая
			for (BlockPos one : new BlockPos[]{feet, feet.relative(out)}) {
				for (int down = 0; down <= 2; down++) {
					if (down == 0 && !level.getBlockState(one).canBeReplaced()) {
						break;
					}
					level.setBlock(one.below(down), Blocks.AIR.defaultBlockState(), 3);
				}
			}
			put(level, feet.relative(out.getClockWise(), 2), Blocks.COARSE_DIRT.defaultBlockState());
		}
		put(level, head, Blocks.SPRUCE_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, Math.floorMod(Math.round(out.toYRot() / 22.5f), 16)));
		for (int y = -1; y <= 1; y++) {
			if (level.getBlockEntity(head.above(y)) instanceof SignBlockEntity sign) {
				sign.setText(sign.getFrontText().setMessage(1, Component.literal(name)).setMessage(2, Component.translatable("message.slaviki_story.grave_day", Story.day(level))), true);
			}
		}
	}

	private void supper(ServerLevel level, BlockPos feet, Direction out) {
		level.setBlock(feet, StoryInit.TABLE.defaultBlockState(), 3);
		at = feet.above();
		int mugs = Mth.clamp(again ? people - 1 : people + 1, 1, MugsBlock.MOST);
		level.setBlock(at, MugsBlock.of(mugs, again ? 0 : mugs), 3);
		int seats = 0;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (side != out && seats++ < 3) {
				put(level, feet.relative(side), chair(side));
			}
		}
		put(level, feet.relative(out, 3), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, !again));
	}

	private void snowmen(ServerLevel level, BlockPos feet, ServerPlayer near) {
		int count = again ? 1 : Mth.clamp(people + 3, 4, 7);
		for (int i = 0; i < count; i++) {
			double turn = Math.PI * 2 * i / count;
			BlockPos spot = i == 0 && again ? feet : Duty.ground(level, feet.offset((int) Math.round(Math.cos(turn) * 4), 0, (int) Math.round(Math.sin(turn) * 4)));
			if (spot == null || parts.contains(spot)) {
				continue;
			}
			level.setBlock(spot, StoryInit.SNOWMAN.defaultBlockState(), 3);
			parts.add(spot);
			// все смотрят в лес, один - на вас
			BlockPos me = near.blockPosition();
			face(level, spot, parts.size() == 1 ? me : spot.offset(spot.getX() - me.getX(), 0, spot.getZ() - me.getZ()));
		}
	}

	private static void face(ServerLevel level, BlockPos pos, BlockPos to) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof SnowmanBlock) {
			level.setBlock(pos, state.setValue(SnowmanBlock.TURN, SnowmanBlock.turn(pos.getCenter(), to.getCenter())), 2);
		}
	}

	private void book(ServerLevel level, BlockPos feet, Direction out) {
		BlockState stand = Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, out);
		level.setBlock(feet, stand, 3);
		put(level, feet.relative(out.getClockWise()), Blocks.LANTERN.defaultBlockState());
		var page = Component.translatable("message.slaviki_story.book_head").append("\n\n");
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			boolean out_ = again && !player.getUUID().equals(who);
			page.append(Component.literal(player.getScoreboardName()).withStyle(style -> style.withStrikethrough(out_))).append("\n");
		}
		page.append("\n").append(Component.translatable("message.slaviki_story.book_rule" + (again ? "_again" : "")));
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Орлок"), "М. Орлок", 0, List.of(Filterable.passThrough(page)), true));
		LecternBlock.tryPlaceBook(null, level, feet, level.getBlockState(feet), book);
	}

	// ---------- запись ----------

	CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		if (at != null) {
			tag.putLong("At", at.asLong());
		}
		tag.putBoolean("Built", built);
		tag.putBoolean("Again", again);
		tag.putBoolean("Came", came);
		tag.putInt("State", state);
		tag.putString("Name", name);
		tag.putInt("People", people);
		if (who != null) {
			tag.putUUID("Who", who);
		}
		tag.putLongArray("Parts", parts.stream().mapToLong(BlockPos::asLong).toArray());
		return tag;
	}

	void load(CompoundTag tag) {
		clear();
		at = tag.contains("At") ? BlockPos.of(tag.getLong("At")) : null;
		built = tag.getBoolean("Built");
		again = tag.getBoolean("Again");
		came = tag.getBoolean("Came");
		state = tag.getInt("State");
		name = tag.getString("Name");
		people = Math.max(1, tag.getInt("People"));
		who = tag.hasUUID("Who") ? tag.getUUID("Who") : null;
		for (long one : tag.getLongArray("Parts")) {
			parts.add(BlockPos.of(one));
		}
	}
}
