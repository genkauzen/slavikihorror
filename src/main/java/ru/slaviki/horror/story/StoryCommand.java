package ru.slaviki.horror.story;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import ru.slaviki.horror.story.build.PlacePiece;

/**
 * /story для проверки, у игроков команды нет:
 * where - ближайшая вышка и замок, остальные сюжетные места; щелчок по строке подставляет /tp;
 * note N - записка; act N - перейти к акту; vigil - ступень истории о месте за столом, сроки не ждёт; relics - три вещи; place - поставить постройку рядом.
 */
final class StoryCommand {
	private StoryCommand() {
	}

	static void init() {
		if (!ru.slaviki.horror.Debug.ON) {
			return;
		}
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("story")
				.requires(source -> source.hasPermission(2))
				.then(Commands.literal("where").executes(context -> where(context.getSource())))
				.then(Commands.literal("note").then(Commands.argument("number", IntegerArgumentType.integer(1, Notes.COUNT)).executes(context ->
						note(context.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(context, "number") - 1))))
				.then(Commands.literal("act").then(Commands.argument("act", IntegerArgumentType.integer(1, Task.ACTS)).executes(context -> {
					ServerLevel level = context.getSource().getServer().overworld();
					Story.of(level).setAct(level, IntegerArgumentType.getInteger(context, "act"));
					return 1;
				})))
				// завести всё в округе: проверить свет, не бегая за деталями
				.then(Commands.literal("power").executes(context -> power(context.getSource())))
				// оборвать линию у ближней живой вышки с тропой
				.then(Commands.literal("line").executes(context -> Story.of(context.getSource().getServer().overworld()).duty()
						.snap(context.getSource().getServer().overworld(), Story.of(context.getSource().getServer().overworld())) ? 1 : 0))
				// салют, не доживая до 1 января
				.then(Commands.literal("salute").executes(context -> {
					ru.slaviki.horror.story.yule.Yule.of(context.getSource().getServer()).celebrate(net.minecraft.core.BlockPos.containing(context.getSource().getPosition()));
					return 1;
				}))
				// праздник прямо сейчас: снеговик пойдёт к окну, свёртки под ближней ёлкой, мешок у двери
				.then(Commands.literal("yule").then(Commands.literal("snowman").executes(context -> yule(context.getSource(), 0)))
						.then(Commands.literal("gifts").executes(context -> yule(context.getSource(), 1)))
						.then(Commands.literal("sack").executes(context -> yule(context.getSource(), 2))))
				// место за столом: ступень прямо сейчас, сроки не ждёт
				.then(Commands.literal("vigil").then(Commands.argument("step", StringArgumentType.word())
						.suggests((context, builder) -> SharedSuggestionProvider.suggest(java.util.List.of("click", "dry", "count", "seated"), builder)).executes(context -> {
							ServerLevel level = context.getSource().getServer().overworld();
							return Vigil.of(level.getServer()).force(level, StringArgumentType.getString(context, "step").toUpperCase(java.util.Locale.ROOT)) ? 1 : 0;
						})))
				// сообщение прежней смены прямо сейчас: кто 0-4, 0/1 - правда или подделка
				.then(Commands.literal("shift").then(Commands.literal("go").executes(context -> {
					ServerPlayer player = context.getSource().getPlayerOrException();
					ServerLevel level = context.getSource().getServer().overworld();
					net.minecraft.core.BlockPos cache = Story.of(level).shift().cache();
					if (cache == null) {
						return 0;
					}
					level.getChunk(cache);
					int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cache.getX(), cache.getZ() - 16);
					player.teleportTo(level, cache.getX() + .5, y, cache.getZ() - 15.5, 0, 5);
					return 1;
				})).then(Commands.argument("kind", StringArgumentType.word())
						.suggests((context, builder) -> SharedSuggestionProvider.suggest(java.util.List.of("cache", "warn", "calm", "count"), builder))
						.then(Commands.argument("who", IntegerArgumentType.integer(0, Shift.KLIMOV)).then(Commands.argument("fake", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(context -> {
							String kind = StringArgumentType.getString(context, "kind");
							Shift.Kind known = kind.equals("warn") ? Shift.Kind.WARN : kind.equals("calm") ? Shift.Kind.CALM : kind.equals("year") ? Shift.Kind.YEAR : kind.equals("count") ? Shift.Kind.COUNT : Shift.Kind.CACHE;
							ServerLevel level = context.getSource().getServer().overworld();
							Story.of(level).shift().force(level, known, IntegerArgumentType.getInteger(context, "who"), com.mojang.brigadier.arguments.BoolArgumentType.getBool(context, "fake"));
							return 1;
						})))))
				.then(Commands.literal("relics").executes(context -> relics(context.getSource())))
				.then(Commands.literal("place").then(Commands.argument("kind", StringArgumentType.word())
						.suggests((context, builder) -> SharedSuggestionProvider.suggest(all(), builder))
						.executes(context -> place(context.getSource(), StringArgumentType.getString(context, "kind"), 0))
						.then(Commands.argument("variant", IntegerArgumentType.integer(0, 2)).executes(context ->
								place(context.getSource(), StringArgumentType.getString(context, "kind"), IntegerArgumentType.getInteger(context, "variant"))))))));
	}

	private static java.util.List<String> all() {
		return java.util.stream.Stream.concat(Sites.ALL.stream(), Sites.NOOKS.stream()).toList();
	}

	private static int note(ServerPlayer player, int id) {
		ItemStack note = new ItemStack(StoryInit.NOTE);
		note.set(StoryInit.NOTE_ID, id);
		if (!player.addItem(note)) {
			player.drop(note, false);
		}
		return 1;
	}

	private static int yule(CommandSourceStack source, int what) throws CommandSyntaxException {
		ServerLevel level = source.getServer().overworld();
		ServerPlayer player = source.getPlayerOrException();
		ru.slaviki.horror.story.yule.Feast feast = ru.slaviki.horror.story.yule.Feast.of(source.getServer());
		if (ru.slaviki.horror.intruder.Director.of(source.getServer()) != null) {
			ru.slaviki.horror.intruder.Director.of(source.getServer()).look(player);
		}
		BlockPos tree = what == 1 ? ru.slaviki.horror.story.yule.TreeBlock.near(level, player.blockPosition(), 48) : null;
		return (what == 0 ? feast.frosty.begin(level) : what == 1 ? tree != null && feast.presents.lay(level, tree) : feast.knocks.come(level)) ? 1 : 0;
	}

	private static int power(CommandSourceStack source) {
		ServerLevel level = source.getLevel();
		Towers towers = Towers.of(level);
		int count = 0;
		for (Towers.Tower tower : towers.all()) {
			BlockPos at = tower.generator;
			if (at == null || !ru.slaviki.horror.park.Atlas.live(level, at) || at.distToCenterSqr(source.getPosition()) > 200 * 200) {
				continue;
			}
			level.setBlock(at, level.getBlockState(at).setValue(GeneratorBlock.COIL, true).setValue(GeneratorBlock.LAMP, true).setValue(GeneratorBlock.FUSE, true), 3);
			tower.fuel = Towers.FULL;
			tower.breaker = true;
			tower.blown = false;
			towers.start(level, tower);
			count++;
		}
		return count;
	}

	private static int relics(CommandSourceStack source) throws CommandSyntaxException {
		for (Relic relic : Relic.values()) {
			source.getPlayerOrException().addItem(new ItemStack(relic.item()));
		}
		return 1;
	}

	private static int where(CommandSourceStack source) {
		ServerLevel level = source.getServer().overworld();
		BlockPos from = BlockPos.containing(source.getPosition());
		for (String kind : all()) {
			PlacePiece piece = Sites.nearest(level, from, kind);
			if (piece == null) {
				source.sendSuccess(() -> Component.translatable("command.slaviki_story.none", kind), false);
				continue;
			}
			BlockPos mark = piece.mark(kind.equals(Sites.TOWERS) ? "deck" : kind.equals(Sites.CASTLE) ? "bell" : "start");
			BlockPos at = mark == null ? piece.origin : mark;
			source.sendSuccess(() -> Component.translatable("command.slaviki_story.site", kind, at.getX(), at.getY(), at.getZ()).withStyle(style ->
					style.withColor(ChatFormatting.GOLD).withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/tp @s " + at.getX() + " " + at.getY() + " " + at.getZ()))), false);
		}
		return 1;
	}

	private static int place(CommandSourceStack source, String kind, int variant) {
		if (!all().contains(kind)) {
			source.sendFailure(Component.literal(String.join(", ", all())));
			return 0;
		}
		ServerLevel level = source.getLevel();
		BlockPos at = BlockPos.containing(source.getPosition());
		at = at.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()));
		PlacePiece piece = new PlacePiece(kind, variant, 24, at, Rotation.NONE, level.random.nextLong(),
				(x, z) -> level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
		piece.plan().place(level, at, null, level.random);
		return 1;
	}
}
