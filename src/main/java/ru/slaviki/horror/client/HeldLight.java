package ru.slaviki.horror.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockAndTintGetter;
import ru.slaviki.horror.client.atmos.Atmosphere;

/**
 * Свет от факела в руке, у себя и у друзей. Только картинка: сервер и спавн мобов его не видят.
 * Участки мира перерисовываются, когда источник сдвинулся, поэтому стоящий игрок ничего не стоит.
 */
public final class HeldLight {
	private static final float RADIUS = 9.5f;
	private static final float REDRAW_MARGIN = 1.5f;
	private static final double STEP = .4;
	/** Не чаще ~7 раз в секунду; при переходе в новую секцию пересобираем сразу */
	private static final int PAUSE = 3;
	private static int wait;
	private static SectionPos lastPlayerSection;

	private record Source(double x, double y, double z, int light) {
		boolean near(Source other) {
			double dx = x - other.x, dy = y - other.y, dz = z - other.z;
			return light == other.light && dx * dx + dy * dy + dz * dz < STEP * STEP;
		}
	}

	/** Читают потоки сборки мира, поэтому массив только заменяется целиком */
	private static volatile Source[] sources = {};
	private static final Map<UUID, Source> KNOWN = new HashMap<>();
	private static ClientLevel level;
	private static boolean wasUnderWater;

	private HeldLight() {
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(HeldLight::tick);
	}

	private static void tick(Minecraft mc) {
		if (mc.level != level) {
			level = mc.level;
			KNOWN.clear();
			sources = new Source[0];
			lastPlayerSection = null;
			wait = 0;
		}
		if (mc.level == null || mc.player == null) {
			return;
		}
		hiss(mc.player);
		SectionPos playerSection = SectionPos.of(mc.player.blockPosition());
		if (!playerSection.equals(lastPlayerSection)) {
			lastPlayerSection = playerSection;
			wait = 0;
		}
		if (wait > 0) {
			wait--;
			return;
		}
		Map<UUID, Source> next = new HashMap<>();
		List<Source> dirty = new ArrayList<>();
		List<net.minecraft.world.entity.LivingEntity> people = new ArrayList<>(mc.level.players());
		for (var entity : mc.level.entitiesForRendering()) {
			if (entity instanceof ru.slaviki.horror.intruder.Intruder body && body.mimic() != null) {
				people.add(body);      // факел в руке двойника светит, как у живого
			}
		}
		for (net.minecraft.world.entity.LivingEntity player : people) {
			int light = player.isSpectator() || player.isUnderWater() || player.distanceToSqr(mc.player) > 96 * 96 ? 0
					: Math.max(light(player.getMainHandItem()), light(player.getOffhandItem()));
			Source old = KNOWN.get(player.getUUID());
			if (light == 0) {
				continue;
			}
			Source now = new Source(player.getX(), player.getY() + player.getEyeHeight() * .8, player.getZ(), light);
			if (old != null && old.near(now)) {
				next.put(player.getUUID(), old);
				continue;
			}
			next.put(player.getUUID(), now);
			dirty.add(now);
			if (old != null) {
				dirty.add(old);
			}
		}
		KNOWN.forEach((id, old) -> {
			if (!next.containsKey(id)) {
				dirty.add(old);
			}
		});
		if (dirty.isEmpty()) {
			return;
		}
		wait = PAUSE - 1;
		KNOWN.clear();
		KNOWN.putAll(next);
		sources = next.values().toArray(Source[]::new);
		redraw(mc, dirty);
	}

	private static void redraw(Minecraft mc, List<Source> dirty) {
		var sections = new java.util.HashSet<SectionPos>();
		float span = RADIUS + REDRAW_MARGIN;
		for (Source s : dirty) {
			for (int x = section(s.x - span); x <= section(s.x + span); x++) {
				for (int y = section(s.y - span); y <= section(s.y + span); y++) {
					for (int z = section(s.z - span); z <= section(s.z + span); z++) {
						if (reaches(s, x, y, z) && filled(mc.level, x, y, z)) {
							sections.add(SectionPos.of(x, y, z));
						}
					}
				}
			}
		}
		sections.forEach(s -> mc.levelRenderer.setSectionDirty(s.x(), s.y(), s.z()));
	}

	/** Достаёт ли свет (включая соседние выборки AO) до угла этого куска */
	private static boolean reaches(Source s, int x, int y, int z) {
		float span = RADIUS + REDRAW_MARGIN;
		double dx = s.x - Math.clamp(s.x, x * 16, x * 16 + 16), dy = s.y - Math.clamp(s.y, y * 16, y * 16 + 16), dz = s.z - Math.clamp(s.z, z * 16, z * 16 + 16);
		return dx * dx + dy * dy + dz * dz < span * span;
	}

	private static boolean filled(ClientLevel level, int x, int y, int z) {
		if (y < level.getMinSection() || y >= level.getMaxSection()) {
			return false;
		}
		var chunk = level.getChunkSource().getChunkNow(x, z);
		return chunk != null && !chunk.getSection(chunk.getSectionIndexFromSectionY(y)).hasOnlyAir();
	}

	private static int section(double block) {
		return SectionPos.blockToSectionCoord(block);
	}

	private static int light(ItemStack stack) {
		if (stack.is(Items.LAVA_BUCKET)) {
			return 13;
		}
		if (ru.slaviki.horror.gear.Flashlight.on(stack)) {
			return Atmosphere.customSky() ? 0 : 12;      // без нашей картинки луча нет: светит вокруг, как факел
		}
		if (stack.is(net.minecraft.tags.ItemTags.CANDLES)) {
			return 9;      // в руке она нарисована горящей, значит, и светит
		}
		return stack.getItem() instanceof BlockItem item ? item.getBlock().defaultBlockState().getLightEmission() : 0;
	}

	/** Факел в руке зашипел, уйдя под воду */
	private static void hiss(Player player) {
		boolean under = player.isUnderWater();
		if (under && !wasUnderWater && (player.getMainHandItem().is(Items.TORCH) || player.getOffhandItem().is(Items.TORCH))) {
			player.level().playLocalSound(player, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, .3f, 1.3f);
		}
		wasUnderWater = under;
	}

	/** До восьми ближайших огней в руках для тумана: место относительно камеры и сила */
	public static float[] lamps(net.minecraft.world.phys.Vec3 eye) {
		Source[] now = sources.clone();
		java.util.Arrays.sort(now, java.util.Comparator.comparingDouble(s -> eye.distanceToSqr(s.x, s.y, s.z)));
		float[] result = new float[Math.min(8, now.length) * 4];
		for (int i = 0; i < result.length / 4; i++) {
			result[i * 4] = (float) (now[i].x - eye.x);
			result[i * 4 + 1] = (float) (now[i].y - eye.y);
			result[i * 4 + 2] = (float) (now[i].z - eye.z);
			result[i * 4 + 3] = now[i].light / 15f * .55f;
		}
		return result;
	}

	/** Добавить свет из рук к упакованному свету точки */
	public static int brighten(int packed, double x, double y, double z) {
		Source[] now = sources;
		if (now.length == 0) {
			return packed;
		}
		float best = 0;
		for (Source s : now) {
			double dx = x - s.x, dy = y - s.y, dz = z - s.z;
			double d2 = dx * dx + dy * dy + dz * dz;
			if (d2 < RADIUS * RADIUS) {
				best = Math.max(best, s.light * (1 - (float) Math.sqrt(d2) / RADIUS));
			}
		}
		int block = (int) (best * 16);
		return block > (packed & 0xFFFF) ? packed & 0xFFFF0000 | block : packed;
	}

	public static int brighten(int packed, BlockAndTintGetter world, BlockPos pos) {
		if (sources.length == 0 || world.getBlockState(pos).isSolidRender(world, pos)) {
			return packed;
		}
		return brighten(packed, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
	}
}
