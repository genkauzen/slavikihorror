package ru.slaviki.horror.diary;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.consent.Consent;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.Towers;
import ru.slaviki.horror.voice.Voice;

/** Что записывать в дневник: сводка мира и людей раз в полминуты, рывки сервера, входы, смерти, метки /bug. */
public final class Watch {
	private static final int EVERY = 20 * 30, BODY = 20 * 5;
	/** Такой тик человек замечает */
	private static final long LONG = 400;
	private static final int PER_REPORT = 4000;

	/** Сводка с компьютера игрока. Только текст в файл, на игру не влияет. */
	public record Report(String text) implements CustomPacketPayload {
		/** Длиннее клиент не шлёт, а чужое сервер не примет */
		public static final int MAX = PER_REPORT;
		public static final Type<Report> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "report"));
		public static final StreamCodec<ByteBuf, Report> CODEC = ByteBufCodecs.stringUtf8(MAX).map(Report::new, Report::text);

		@Override
		public Type<Report> type() {
			return TYPE;
		}
	}

	private static final Map<UUID, Long> REPORTED = new HashMap<>();
	private static long since, spent, worst;
	private static int ticks, slow;

	private Watch() {
	}

	public static void init() {
		Diary.listen();
		PayloadTypeRegistry.playC2S().register(Report.TYPE, Report.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Report.TYPE, (report, context) -> take(context.player(), report.text()));
		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			REPORTED.clear();
			ticks = slow = 0;
			spent = worst = 0;
			Diary.open();
		});
		ServerLifecycleEvents.SERVER_STARTED.register(server -> Diary.line("мир", server.getWorldData().getLevelName() + ", " + (server.isDedicatedServer() ? "отдельный сервер" : "у игрока")
				+ ", сложность " + server.getWorldData().getDifficulty().getKey() + ", дальность " + server.getPlayerList().getViewDistance() + ", день " + Night.day(server.overworld().getDayTime())));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> Diary.close());
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Diary.line("вошёл", handler.player.getScoreboardName() + ", игроков " + (server.getPlayerCount() + 1)));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> {
			REPORTED.remove(handler.player.getUUID());
			Diary.line("вышел", handler.player.getScoreboardName() + " " + place(handler.player));
		}));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				Diary.line("смерть", player.getScoreboardName() + ": " + source.getMsgId() + (source.getEntity() == null ? "" : " от " + source.getEntity().getType().toShortString()) + ", " + place(player));
			}
		});
		ServerTickEvents.START_SERVER_TICK.register(server -> since = System.nanoTime());
		ServerTickEvents.END_SERVER_TICK.register(Watch::tick);
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
			dispatcher.register(mark("bug"));
			dispatcher.register(mark("баг"));
		});
	}

	private static void tick(MinecraftServer server) {
		long took = (System.nanoTime() - since) / 1000;
		ticks++;
		spent += took;
		worst = Math.max(worst, took);
		if (took > 50_000) {
			slow++;
		}
		if (took > LONG * 1000) {
			Diary.line("рывок сервера", took / 1000 + " мс" + (server.getTickCount() < 200 ? ", мир только открылся" : ""));
		}
		if (server.getPlayerCount() == 0) {
			return;
		}
		if (server.getTickCount() % BODY == 0) {
			String body = Director.trace();
			if (body != null) {
				Diary.line("тело", body);
			}
		}
		if (server.getTickCount() % EVERY == 0) {
			summary(server);
		}
	}

	private static void summary(MinecraftServer server) {
		Runtime java = Runtime.getRuntime();
		Diary.line("сервер", String.format(Locale.ROOT, "тик %.1f мс, худший %d мс, медленных %d из %d, память %d из %d МБ", spent / 1000. / Math.max(1, ticks), worst / 1000, slow, ticks,
				java.totalMemory() - java.freeMemory() >> 20, java.maxMemory() >> 20));
		ticks = slow = 0;
		spent = worst = 0;
		ServerLevel level = server.overworld();
		Story story = Story.of(level);
		Diary.line("мир", String.format("день %d %s, акт %d, вышек с током %d%s%s", Night.day(level.getDayTime()), clock(level), story.act(), Towers.of(level).living(),
				level.isThundering() ? ", гроза" : level.isRaining() ? ", снегопад или дождь" : "", story.won() ? ", история пройдена" : ""));
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Diary.line("игрок", describe(player));
		}
	}

	static String clock(ServerLevel level) {
		long time = level.getDayTime() % 24000;
		return String.format("%02d:%02d", (time / 1000 + 6) % 24, time % 1000 * 60 / 1000);
	}

	private static String place(ServerPlayer player) {
		return player.level().dimension().location().getPath() + " " + player.blockPosition().toShortString();
	}

	private static String describe(ServerPlayer player) {
		Voice voice = Voice.current();
		return String.format(Locale.ROOT, "%s: %s, здоровье %.0f, еда %d, свет %d, пинг %d%s%s | %s | %s", player.getScoreboardName(), place(player), player.getHealth(), player.getFoodData().getFoodLevel(),
				player.level().getMaxLocalRawBrightness(player.blockPosition()), player.connection == null ? -1 : player.connection.latency(),
				player.isSpectator() ? ", наблюдатель" : player.isCreative() ? ", творческий" : "", player.isAlive() ? "" : ", мёртв",
				Director.about(player), voice == null ? "голоса нет" : voice.status(player));
	}

	/** Чаще раза в пять секунд не слушаем: файл общий */
	static boolean take(ServerPlayer from, String text) {
		if (!Consent.given(from.getUUID(), Consent.Kind.REPORT) && !from.server.isSingleplayerOwner(from.getGameProfile())) {
			return false;
		}
		long now = System.nanoTime() / 1_000_000;
		Long last = REPORTED.get(from.getUUID());
		if (last != null && now - last < 5000) {
			return false;
		}
		REPORTED.put(from.getUUID(), now);
		Diary.line("компьютер " + from.getScoreboardName(), text.strip());
		return true;
	}

	/** Игрок увидел странное: /bug дверь открылась сама. В дневник ложится всё, что было в эту секунду. */
	private static LiteralArgumentBuilder<CommandSourceStack> mark(String name) {
		return Commands.literal(name).executes(context -> mark(context.getSource(), ""))
				.then(Commands.argument("что", StringArgumentType.greedyString()).executes(context -> mark(context.getSource(), StringArgumentType.getString(context, "что"))));
	}

	private static int mark(CommandSourceStack source, String text) {
		Diary.line("МЕТКА", source.getTextName() + ": " + (text.isBlank() ? "что-то не так" : text));
		summary(source.getServer());
		String body = Director.trace();
		Diary.line("МЕТКА", "тело: " + (body == null ? "его нет" : body));
		if (source.getPlayer() != null && Director.of(source.getServer()) != null) {
			Diary.line("МЕТКА", "режиссёр: " + Director.of(source.getServer()).report(source.getPlayer()));
		}
		source.sendSuccess(() -> Component.translatable("message.slavikihorror.marked"), false);
		return 1;
	}
}
