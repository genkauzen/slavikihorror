package ru.slaviki.horror.two;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** /two start | next | goto ДЕЛО [ШАГ] | status | leaves | reset */
final class TwoCommand {
	private TwoCommand() {
	}

	private static int say(CommandSourceStack source, String text) {
		source.sendSuccess(() -> Component.literal("[two] " + text), false);
		return 1;
	}

	static void init() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
			var step = argument("step", StringArgumentType.word()).suggests((context, builder) -> {
				Mission mission = Missions.get(StringArgumentType.getString(context, "case"));
				return SharedSuggestionProvider.suggest(mission == null ? java.util.List.of() : mission.steps, builder);
			}).executes(context -> jump(context.getSource(), StringArgumentType.getString(context, "case"), StringArgumentType.getString(context, "step")));
			dispatcher.register(literal("two").requires(source -> source.hasPermission(2))
					.then(literal("start").executes(context -> {
						Chapter chapter = Chapter.of(context.getSource().getServer());
						return say(context.getSource(), chapter.begun() ? "уже идёт: " + chapter.status() : chapter.skip(level(context.getSource())));
					}))
					.then(literal("next").executes(context -> say(context.getSource(), Chapter.of(context.getSource().getServer()).skip(level(context.getSource())))))
					.then(literal("status").executes(context -> say(context.getSource(), Chapter.of(context.getSource().getServer()).status())))
					.then(literal("reset").executes(context -> {
						Chapter.of(context.getSource().getServer()).reset(level(context.getSource()));
						return say(context.getSource(), "глава стёрта");
					}))
					.then(literal("leaves").executes(context -> {
						Leaf.ALL.forEach(leaf -> Chapter.of(context.getSource().getServer()).leaf(context.getSource().getPlayer(), leaf.id()));
						return say(context.getSource(), "листов: " + Leaf.ALL.size());
					}))
					.then(literal("use").executes(context -> say(context.getSource(), Chapter.of(context.getSource().getServer()).poke(context.getSource().getPlayerOrException(), "")))
							.then(argument("spot", StringArgumentType.word()).executes(context -> say(context.getSource(), Chapter.of(context.getSource().getServer())
									.poke(context.getSource().getPlayerOrException(), StringArgumentType.getString(context, "spot"))))))
					.then(literal("goto").then(argument("case", StringArgumentType.word())
							.suggests((context, builder) -> SharedSuggestionProvider.suggest(Missions.all().stream().map(mission -> mission.id), builder))
							.executes(context -> jump(context.getSource(), StringArgumentType.getString(context, "case"), ""))
							.then(step))));
		});
	}

	private static ServerLevel level(CommandSourceStack source) {
		MinecraftServer server = source.getServer();
		return server.overworld();
	}

	private static int jump(CommandSourceStack source, String mission, String step) {
		return say(source, Chapter.of(source.getServer()).jump(level(source), mission, step));
	}
}
