package ru.slaviki.horror.intruder;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import ru.slaviki.horror.badge.Badges;
import ru.slaviki.horror.night.Night;

/**
 * «Это не он». Обвинить можно любого и когда угодно, и ошибка всегда стоит одинаково: иначе обвинение само стало бы проверкой.
 * Кто голосует, сколько нужно голосов и против кого, решается в первый миг и потом не меняется.
 */
public final class Accusation {
	/** Столько ждут остальных */
	static final int WAIT = 20 * 20;
	private static final double NEAR = 24;
	private static Accusation current;

	private final ServerLevel level;
	private final LivingEntity suspect;
	private final UUID face;
	private final Component name;
	private final Set<UUID> witnesses;
	private final Set<UUID> ballots = new HashSet<>();
	private final int needed;
	private final long until;

	private Accusation(ServerLevel level, LivingEntity suspect, UUID face, Component name, Set<UUID> witnesses) {
		this.level = level;
		this.suspect = suspect;
		this.face = face;
		this.name = name;
		this.witnesses = witnesses;
		needed = Party.votes(witnesses.size());
		until = level.getGameTime() + WAIT;
	}

	static boolean running() {
		return current != null;
	}

	/** Человек показал жетоном: это не он */
	public static void accuse(ServerPlayer accuser, LivingEntity suspect) {
		UUID face = Badges.face(suspect);
		ServerPlayer real = face == null ? null : accuser.server.getPlayerList().getPlayer(face);
		// тот, о ком спор, сам не голосует: своё слово за себя ничего не стоит
		if (real == null || real == accuser || !Party.plays(accuser)) {
			return;
		}
		if (Crossed.erred(accuser)) {
			tell(accuser, "erred");
			return;
		}
		if (current == null) {
			ServerLevel level = accuser.serverLevel();
			Set<UUID> witnesses = level.players().stream().filter(p -> p != real && Party.plays(p) && p.distanceTo(suspect) < NEAR).map(ServerPlayer::getUUID).collect(Collectors.toSet());
			witnesses.add(accuser.getUUID());
			current = new Accusation(level, suspect, face, real.getDisplayName(), witnesses);
		} else if (current.suspect != suspect) {
			tell(accuser, "busy");
			return;
		} else if (!current.witnesses.contains(accuser.getUUID())) {
			tell(accuser, "late");
			return;
		}
		current.vote(accuser);
	}

	private void vote(ServerPlayer accuser) {
		if (!ballots.add(accuser.getUUID())) {
			return;
		}
		if (ballots.size() >= needed) {
			current = null;
			verdict();
			return;
		}
		int left = (int) (until - level.getGameTime());
		for (ServerPlayer player : heard()) {
			// красное имя видят все, кто рядом: понятно, о ком из двоих речь
			Veils.show(player, Veils.Kind.ACCUSED, suspect, left);
			player.displayClientMessage((player == suspect ? Component.translatable("hud.slavikihorror.accuse.you", accuser.getDisplayName(), ballots.size(), needed)
					: Component.translatable("hud.slavikihorror.accuse.vote", accuser.getDisplayName(), name, ballots.size(), needed)).withStyle(ChatFormatting.RED), true);
		}
	}

	/** Все, кто слышит спор: свидетели и тот, о ком он */
	private java.util.List<ServerPlayer> heard() {
		return level.players().stream().filter(p -> witnesses.contains(p.getUUID()) || p.getUUID().equals(face)).toList();
	}

	private void verdict() {
		quiet();
		if (suspect instanceof Intruder body) {
			if (body.act() != null) {
				body.act().unveiled();
			}
			ServerPlayer real = level.getServer().getPlayerList().getPlayer(face);
			heard().forEach(p -> tell(p, p == real ? "right.you" : "right"));
			return;
		}
		ServerPlayer real = (ServerPlayer) suspect;
		Crossed.mark(level, real, ballots);
		for (ServerPlayer player : heard()) {
			player.displayClientMessage(Component.translatable("hud.slavikihorror.accuse." + (player == real ? Crossed.sees(level, real) ? "wrong.you" : "wrong.again" : "wrong"), name).withStyle(ChatFormatting.GRAY), true);
		}
		Intruder body = Director.current() == null ? null : Director.current().body();
		if (body != null && body.act() instanceof Trial trial && face.equals(body.mimic())) {
			trial.fooled();
		}
	}

	private void quiet() {
		heard().forEach(p -> Veils.lift(p, Veils.Kind.ACCUSED, suspect));
	}

	private void drop(String why) {
		current = null;
		quiet();
		heard().forEach(p -> tell(p, why));
	}

	static void tick(MinecraftServer server) {
		Accusation vote = current;
		if (vote == null) {
			return;
		}
		// ушёл любой свидетель или сам подозреваемый: спор не засчитан, никому ничего не будет
		if (vote.suspect.isRemoved() || !vote.suspect.isAlive() || Badges.face(vote.suspect) == null || vote.suspect.level() != vote.level) {
			vote.drop("off");
			return;
		}
		for (UUID id : vote.witnesses) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null || !player.isAlive() || player.level() != vote.level) {
				vote.drop("off");
				return;
			}
		}
		if (vote.level.getGameTime() >= vote.until) {
			vote.drop("few");
		}
	}

	static void reset() {
		current = null;
	}

	private static void tell(ServerPlayer player, String key) {
		player.displayClientMessage(Component.translatable("hud.slavikihorror.accuse." + key).withStyle(ChatFormatting.GRAY), true);
	}
}
