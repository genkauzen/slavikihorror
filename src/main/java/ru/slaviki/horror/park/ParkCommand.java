package ru.slaviki.horror.park;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.Heightmap;
import ru.slaviki.horror.frost.Climate;
import ru.slaviki.horror.frost.Frosts;
import ru.slaviki.horror.night.Night;

/** Проверка второй главы: /park go <место> - перенестись на главную улицу, /park frost - смертельный мороз этой ночью, /park calm - отменить */
final class ParkCommand {
	private ParkCommand() {
	}

	static void init() {
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("park").requires(source -> source.hasPermission(2))
				.then(Commands.literal("go").then(Commands.argument("place", StringArgumentType.word())
						.suggests((context, builder) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(Place.values()).map(Place::id), builder))
						.executes(context -> go(context.getSource(), StringArgumentType.getString(context, "place")))))
				.then(Commands.literal("frost").executes(context -> {
					Frosts.order(context.getSource().getServer(), Night.day(context.getSource().getLevel().getDayTime()));
					return 1;
				}))
				.then(Commands.literal("calm").executes(context -> {
					Frosts.cancel(context.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("weather").then(Commands.argument("kind", StringArgumentType.word())
						.suggests((context, builder) -> SharedSuggestionProvider.suggest(java.util.List.of("thaw", "normal", "cold", "deadly", "storm", "auto"), builder))
						.executes(context -> weather(context.getSource(), StringArgumentType.getString(context, "kind")))))));
	}

	private static int weather(CommandSourceStack source, String name) {
		if (name.equals("auto")) {
			Frosts.cancel(source.getServer());
			return 1;
		}
		Climate.Kind kind = switch (name) {
			case "thaw" -> Climate.Kind.THAW;
			case "normal" -> Climate.Kind.NORMAL;
			case "cold" -> Climate.Kind.COLD;
			case "deadly" -> Climate.Kind.DEADLY;
			case "storm" -> Climate.Kind.STORM;
			default -> null;
		};
		if (kind == null) return 0;
		Frosts.force(source.getLevel(), kind);
		return 1;
	}

	private static int go(CommandSourceStack source, String name) {
		if (!Atlas.on()) {
			source.sendFailure(Component.translatable("park.slaviki_park.off"));
			return 0;
		}
		for (Place place : Place.values()) {
			if (place.id().equals(name) && source.getEntity() != null) {
				var streets = Atlas.streets(place);
				int x = place.x + (streets.isEmpty() ? 0 : (streets.getFirst().x1() + streets.getFirst().x2()) / 2), z = place.z + (streets.isEmpty() ? 0 : (streets.getFirst().z1() + streets.getFirst().z2()) / 2);
				var level = source.getServer().overworld();
				level.getChunk(x >> 4, z >> 4);
				BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(x, 0, z));
				source.getEntity().teleportTo(level, x + .5, at.getY() + .2, z + .5, java.util.Set.of(), source.getEntity().getYRot(), 0);
				return 1;
			}
		}
		source.sendFailure(Component.translatable("park.slaviki_park.unknown"));
		return 0;
	}
}
