package ru.slaviki.horror.home;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.story.Towers;
import ru.slaviki.horror.wear.Wear;
import ru.slaviki.horror.wear.WearInit;
import net.minecraft.world.item.ItemStack;

/** Возвращение вместо экрана смерти: сервер сам возрождает, держит на месте и неуязвимым, пока идёт сцена */
public final class Comeback {
	public static final ResourceKey<DamageType> INTRUDER = ResourceKey.create(Registries.DAMAGE_TYPE,
			ResourceLocation.fromNamespaceAndPath("slavikihorror", "intruder"));
	public static final int LONG = 250;
	public static final int SHORT = 100;

	private static final class Scene {
		ServerPlayer player;
		Vec3 at;
		int age;
		int length;
		boolean canSkip;
	}

	/** Умер и ещё не возродился: был ли это Intruder и сколько тиков прошло */
	private static final class Dead {
		boolean intruder;
		int age;
	}

	private static final Map<UUID, Dead> DEAD = new HashMap<>();
	private static final Map<UUID, Scene> SCENES = new HashMap<>();

	private Comeback() {
	}

	/** Кто уже видел сцену: им можно пропускать */
	private static final class Watched extends SavedData {
		private final ListTag ids = new ListTag();

		boolean add(UUID id) {
			Tag tag = NbtUtils.createUUID(id);
			if (ids.contains(tag)) {
				return true;
			}
			ids.add(tag);
			setDirty();
			return false;
		}

		@Override
		public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
			tag.put("Seen", ids.copy());
			return tag;
		}

		static Watched of(MinecraftServer server) {
			return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Watched::new, (tag, registries) -> {
				Watched data = new Watched();
				data.ids.addAll(tag.getList("Seen", Tag.TAG_INT_ARRAY));
				return data;
			}, null), "slaviki_home_scenes");
		}
	}

	/** Возродились сами, раньше нас: к вышке их переносит ближайший тик */
	private static final java.util.Set<java.util.UUID> ROOFLESS = new java.util.HashSet<>();

	static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				boolean byIntruder = source.is(INTRUDER);
				DeathTrack.onDeath(player, byIntruder);
				if (!player.level().getLevelData().isHardcore()) {
					Dead dead = new Dead();
					dead.intruder = byIntruder;
					SCENES.remove(player.getUUID());
					DEAD.put(player.getUUID(), dead);
				}
			}
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((old, player, alive) -> {
			if (!alive && baseRespawn(player)) jacket(player);
			Dead dead = DEAD.remove(player.getUUID());
			if (dead != null && !alive) {
				ROOFLESS.add(player.getUUID());
				start(player, dead.intruder);
			} else if (!alive) {
				DeathTrack.announce(player);
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
				!(entity instanceof ServerPlayer player && playing(player) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> {
			DEAD.remove(handler.player.getUUID());
			SCENES.remove(handler.player.getUUID());
			ROOFLESS.remove(handler.player.getUUID());
		}));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DEAD.clear();
			SCENES.clear();
			ROOFLESS.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(Comeback::tick);
	}

	public static boolean playing(ServerPlayer player) {
		return SCENES.containsKey(player.getUUID());
	}

	private static boolean baseRespawn(ServerPlayer player) {
		BlockPos bed = player.getRespawnPosition();
		if (bed != null) {
			return player.getRespawnDimension() == player.level().dimension()
					&& player.level().getBlockState(bed).getBlock() instanceof BedBlock
					&& Towers.of(player.serverLevel()).near(bed, 16) != null;
		}
		return Towers.of(player.serverLevel()).near(player.blockPosition(), 16) != null;
	}

	static void jacket(ServerPlayer player) {
		if (Wear.items(player).stream().anyMatch(item -> item.is(WearInit.WARM))) return;
		var jacket = new ItemStack(WearInit.OLD_JACKET);
		if (Wear.BODY.get(player).isEmpty()) Wear.BODY.set(player, jacket);
		else player.getInventory().placeItemBackInInventory(jacket);
	}

	private static void start(ServerPlayer player, boolean intruder) {
		Scene scene = new Scene();
		scene.player = player;
		scene.at = player.position();
		scene.length = intruder ? LONG : SHORT;
		scene.canSkip = Watched.of(player.server).add(player.getUUID());
		SCENES.put(player.getUUID(), scene);
		HomeNet.send(player, new HomeNet.Scene(scene.length, scene.canSkip));

		BlockPos bed = player.getRespawnPosition();
		if (bed != null && player.getRespawnDimension() == player.level().dimension() && player.level().getBlockState(bed).getBlock() instanceof BedBlock) {
			trail(player.serverLevel(), bed);
		}
	}

	/** Кровати нет: приносят в кабину ближайшей живой вышки */
	private static void shelter(ServerPlayer player) {
		ServerLevel level = player.server.overworld();
		BlockPos from = player.getLastDeathLocation().filter(at -> at.dimension() == level.dimension()).map(GlobalPos::pos).orElse(player.blockPosition());
		Towers.Tower tower = Towers.of(level).all().stream().filter(Towers.Tower::alive)
				.min(Comparator.comparingDouble(each -> each.at().distSqr(from))).orElse(null);
		if (tower == null || Math.sqrt(tower.at().distSqr(from)) > 1500) {
			return;
		}
		level.getChunk(tower.at());
		for (BlockPos pos : BlockPos.withinManhattan(tower.at(), 3, 1, 3)) {
			if (Sight.standable(level, pos) && !level.canSeeSky(pos)) {
				player.teleportTo(level, pos.getX() + .5, pos.getY(), pos.getZ() + .5, player.getYRot(), 0);
				jacket(player);
				return;
			}
		}
	}

	/** Пропуск пробелом: только со второго раза */
	public static void skip(ServerPlayer player) {
		Scene scene = SCENES.get(player.getUUID());
		if (scene != null && scene.canSkip) {
			end(scene);
		}
	}

	private static void end(Scene scene) {
		if (scene.length == LONG && scene.player.isAlive()) {
			// ноги ещё не держат
			scene.player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 20 * 6, 0, false, false, false));
		}
		SCENES.remove(scene.player.getUUID());
		HomeNet.send(scene.player, new HomeNet.Scene(0, false));
		DeathTrack.announce(scene.player);
	}

	private static void tick(MinecraftServer server) {
		for (var it = DEAD.entrySet().iterator(); it.hasNext(); ) {
			var entry = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null) {
				it.remove();
			} else if (player.getHealth() <= 0 && ++entry.getValue().age >= 2) {
				respawn(server, player);
				break;      // respawn уже убрал запись из DEAD
			}
		}
		for (java.util.UUID id : new ArrayList<>(ROOFLESS)) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player != null && player.isAlive() && player.connection.player == player) {
				roof(player);
			}
		}
		for (Scene scene : new ArrayList<>(SCENES.values())) {
			tick(server, scene);
		}
	}

	/** То же, что делает сервер по кнопке «Возродиться» */
	private static void respawn(MinecraftServer server, ServerPlayer dead) {
		var connection = dead.connection;
		connection.player = server.getPlayerList().respawn(dead, false, Entity.RemovalReason.KILLED);
		connection.resetPosition();
		roof(connection.player);
	}

	/** Без кровати - на ближайшую живую вышку. Раньше нельзя: телепорт двигает того, кто записан в connection. */
	private static void roof(ServerPlayer player) {
		if (!ROOFLESS.remove(player.getUUID()) || player.getRespawnPosition() != null) {
			return;
		}
		shelter(player);
		Scene scene = SCENES.get(player.getUUID());
		if (scene != null) {
			scene.at = player.position();
		}
	}

	private static void tick(MinecraftServer server, Scene scene) {
		ServerPlayer player = scene.player;
		if (server.getPlayerList().getPlayer(player.getUUID()) != player || !player.isAlive()) {
			SCENES.remove(player.getUUID());
			return;
		}
		if (player.position().distanceToSqr(scene.at) > .1 * .1) {
			if (player.position().distanceToSqr(scene.at) > 8 * 8) {
				end(scene);     // утащили телепортом
				return;
			}
			player.connection.teleport(scene.at.x, scene.at.y, scene.at.z, player.getYRot(), player.getXRot());
		}
		scene.age++;
		sounds(scene);
		if (scene.age >= scene.length) {
			end(scene);
		}
	}

	/** Волокут, бьётся сердце, потом скрипят доски. Слышит только он сам. */
	private static void sounds(Scene scene) {
		int age = scene.age;
		if (scene.length == LONG) {
			if (age == 10 || age == 34 || age == 58 || age == 96 || age == 140 || age == 190) {
				scene.player.playNotifySound(net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, age < 90 ? .8f : .5f, .8f);
			}
			if (age == 5 || age == 26 || age == 47) {
				play(scene.player, HomeInit.DRAG);
			}
			if (age == 150 || age == 204) {
				play(scene.player, HomeInit.CREAK);
			}
		} else if (age == 12) {
			play(scene.player, HomeInit.CREAK);
		}
	}

	private static void play(ServerPlayer player, SoundEvent sound) {
		player.playNotifySound(sound, SoundSource.PLAYERS, 1, 1);
	}

	/** Грязь от ближайшей двери до кровати, дверь настежь. Двери нет - следов нет. */
	public static void trail(ServerLevel level, BlockPos bed) {
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		Map<BlockPos, BlockPos> from = new HashMap<>();
		BlockState state = level.getBlockState(bed);
		BlockPos other = bed.relative(BedBlock.getConnectedDirection(state));
		for (BlockPos part : List.of(bed, other)) {
			for (Direction dir : Direction.Plane.HORIZONTAL) {
				BlockPos next = part.relative(dir);
				if (floor(level, next) && from.putIfAbsent(next, next) == null) {
					queue.add(next);
				}
			}
		}
		while (!queue.isEmpty()) {
			BlockPos pos = queue.poll();
			for (Direction dir : Direction.Plane.HORIZONTAL) {
				BlockPos next = pos.relative(dir);
				BlockState there = level.getBlockState(next);
				if (there.getBlock() instanceof DoorBlock door) {
					BlockPos lower = there.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? next : next.below();
					door.setOpen(null, level, level.getBlockState(lower), lower, true);
					for (BlockPos step = pos; ; step = from.get(step)) {
						level.setBlock(step, HomeInit.MUD.defaultBlockState(), 3);
						if (step.equals(from.get(step))) {
							return;
						}
					}
				}
				if (next.distManhattan(bed) <= 14 && !from.containsKey(next) && floor(level, next)) {
					from.put(next, pos);
					queue.add(next);
				}
			}
		}
	}

	private static boolean floor(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return (state.isAir() || state.is(HomeInit.MUD)) && HomeInit.MUD.defaultBlockState().canSurvive(level, pos);
	}
}
