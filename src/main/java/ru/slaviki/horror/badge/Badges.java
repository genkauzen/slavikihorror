package ru.slaviki.horror.badge;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.Story;

/**
 * Жетоны смены. Каждый вечер на жетоне проступает новый знак. Хозяин своего знака не знает, его знает поручитель.
 * Поэтому проверить друга - значит спросить другого друга. Кто за кого ручается, помнит мир, вещь в руке права не даёт.
 */
public final class Badges extends SavedData {
	public static final Item BADGE = item("badge", new BadgeItem(new Item.Properties().stacksTo(1)));
	/** Лоскут чужого лица: остаётся на снегу от разоблачённого */
	public static final Item SCRAP = item("scrap", new Item(new Item.Properties().stacksTo(16)));
	/** С этой минуты дня действует новый знак */
	private static final int DUSK = 12000;
	/** Акт, с которого чужой жетон может попасть к нему */
	private static final int LEAKS = 4;

	/** Кольцо этого вечера: каждый ручается за следующего */
	private final List<UUID> ring = new ArrayList<>();
	private final Map<UUID, Integer> signs = new HashMap<>();
	/** С кого он снял жетон и в какой день: до рассвета проверить этого человека нечем */
	private final Map<UUID, Long> lost = new HashMap<>();
	private final Set<UUID> given = new HashSet<>();
	private UUID leaked;
	private long evening = -1;

	private static Item item(String name, Item item) {
		return Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, name), item);
	}

	public static void init() {
		PayloadTypeRegistry.playS2C().register(Look.TYPE, Look.CODEC);
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> {
			tab.accept(BADGE);
			tab.accept(SCRAP);
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) {
				of(server).tick(server);
			}
		});
	}

	public static Badges of(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Badges::new, Badges::load, null), "slavikihorror_badges");
	}

	void tick(MinecraftServer server) {
		List<ServerPlayer> online = server.getPlayerList().getPlayers();
		if (online.isEmpty()) {
			return;
		}
		for (ServerPlayer player : online) {
			if (given.add(player.getUUID())) {
				ItemStack badge = new ItemStack(BADGE);
				if (!player.getInventory().add(badge)) {
					player.drop(badge, false);
				}
				setDirty();
			}
		}
		long time = server.overworld().getDayTime(), day = Night.day(time);
		if (evening < 0 || day != evening && Math.floorMod(time, 24000L) >= DUSK || day > evening + 1) {
			deal(online.stream().map(ServerPlayer::getUUID).toList(), day, new Random());
			if (Story.act(server.overworld()) >= LEAKS && ring.size() > 1 && server.overworld().random.nextBoolean()) {
				leaked = ring.get(server.overworld().random.nextInt(ring.size()));
				ServerPlayer whose = server.getPlayerList().getPlayer(leaked);
				server.getPlayerList().broadcastSystemMessage(Component.translatable("hud.slavikihorror.badge.found", whose.getDisplayName()).withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC), false);
			}
			for (ServerPlayer player : online) {
				if (online.size() > 1 && has(player)) {
					player.displayClientMessage(Component.translatable("hud.slavikihorror.badge.new"), true);
				}
			}
		}
		for (ServerPlayer player : online) {
			if (!signs.containsKey(player.getUUID())) {
				join(player.getUUID(), new Random());
			}
		}
	}

	/** Новый вечер: новое кольцо и новые знаки, все рисунки разные */
	public void deal(List<UUID> people, long day, Random random) {
		ring.clear();
		signs.clear();
		leaked = null;
		evening = day;
		lost.values().removeIf(when -> when < day);
		List<UUID> order = new ArrayList<>(people);
		Collections.shuffle(order, random);
		order.forEach(id -> join(id, random));
		setDirty();
	}

	/** Пришёл посреди вечера: встаёт в конец кольца */
	private void join(UUID who, Random random) {
		List<Integer> free = new ArrayList<>();
		for (int i = 0; i < Sign.PICTURES; i++) {
			int picture = i;
			if (signs.values().stream().noneMatch(code -> Sign.of(code).picture() == picture)) {
				free.add(i);
			}
		}
		int picture = free.isEmpty() ? random.nextInt(Sign.PICTURES) : free.get(random.nextInt(free.size()));
		ring.add(who);
		signs.put(who, new Sign(picture, random.nextInt(Sign.NOTCHES) + 1).code());
		setDirty();
	}

	/** За кого этот человек ручается сегодня. Кто вышел из игры, того кольцо пропускает. null - не за кого */
	public ServerPlayer ward(ServerPlayer player) {
		return step(player, 1);
	}

	/** Кто знает верный знак этого человека */
	public ServerPlayer guarantor(ServerPlayer player) {
		return step(player, -1);
	}

	private ServerPlayer step(ServerPlayer from, int by) {
		int at = ring.indexOf(from.getUUID());
		for (int i = 1; at >= 0 && i < ring.size(); i++) {
			ServerPlayer next = from.server.getPlayerList().getPlayer(ring.get(Math.floorMod(at + by * i, ring.size())));
			if (next != null) {
				return next;
			}
		}
		return null;
	}

	/** Жетон на нём и сегодня его не снимали */
	public boolean wears(ServerPlayer player) {
		return has(player) && !stripped(player);
	}

	public boolean stripped(ServerPlayer player) {
		return lost.getOrDefault(player.getUUID(), -1L) == today(player);
	}

	private static long today(ServerPlayer player) {
		return Night.day(player.server.overworld().getDayTime());
	}

	static boolean has(ServerPlayer player) {
		return player.getInventory().contains(stack -> stack.is(BADGE)) || player.getOffhandItem().is(BADGE);
	}

	/** Поймал или убил: жетон остался у него. Новый до рассвета ничего не докажет. */
	public void strip(ServerPlayer player) {
		lost.put(player.getUUID(), today(player));
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (player.getInventory().getItem(i).is(BADGE)) {
				player.getInventory().setItem(i, ItemStack.EMPTY);
				break;
			}
		}
		setDirty();
	}

	/** Жетоном сейчас правда можно доказать, кто есть кто: знак на месте, не раскрыт, и рядом есть тот, кто его знает */
	public boolean proves(ServerPlayer player) {
		ServerPlayer knows = guarantor(player);
		return wears(player) && !player.getUUID().equals(leaked) && knows != null && knows.isAlive() && !knows.isSpectator() && has(knows)
				&& knows.level() == player.level() && knows.distanceTo(player) < 48;
	}

	/** Посмотрел на свой жетон: своя сторона в инее, на другой - знак того, за кого ручается */
	public Look own(ServerPlayer viewer) {
		ServerPlayer ward = ward(viewer);
		return ward == null ? new Look(true, "", Look.NONE) : new Look(true, ward.getScoreboardName(), signs.get(ward.getUUID()));
	}

	/** Посмотрел на жетон другого. У двойника знак чужой, если только он не добыл настоящий. */
	public Look check(ServerPlayer viewer, LivingEntity suspect) {
		UUID face = face(suspect);
		ServerPlayer real = face == null ? null : viewer.server.getPlayerList().getPlayer(face);
		if (real == null) {
			return new Look(false, "", Look.NONE);
		}
		String name = real.getScoreboardName();
		if (!wears(real) || !signs.containsKey(face)) {
			return new Look(false, name, Look.NONE);
		}
		Sign right = Sign.of(signs.get(face));
		// своего знака человек не узнает, даже проверив собственного двойника
		if (suspect != real && (!face.equals(leaked) || viewer == real)) {
			return new Look(false, name, right.wrong(new Random(face.getMostSignificantBits() ^ evening * 31 + suspect.getId())).code());
		}
		return new Look(false, name, right.code());
	}

	/** Чьё лицо у этого существа, null - ничьё */
	public static UUID face(LivingEntity entity) {
		return entity instanceof ServerPlayer player ? player.getUUID() : entity instanceof Intruder body ? body.mimic() : null;
	}

	static void send(ServerPlayer to, Look look) {
		if (ServerPlayNetworking.canSend(to, Look.TYPE)) {
			ServerPlayNetworking.send(to, look);
		}
	}

	Integer sign(UUID who) {
		return signs.get(who);
	}

	void leak(UUID who) {
		leaked = who;
		setDirty();
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putLong("evening", evening);
		ListTag people = new ListTag();
		for (UUID id : ring) {
			CompoundTag one = new CompoundTag();
			one.putUUID("id", id);
			one.putInt("sign", signs.get(id));
			people.add(one);
		}
		tag.put("ring", people);
		ListTag gone = new ListTag();
		lost.forEach((id, day) -> {
			CompoundTag one = new CompoundTag();
			one.putUUID("id", id);
			one.putLong("day", day);
			gone.add(one);
		});
		tag.put("lost", gone);
		ListTag had = new ListTag();
		given.forEach(id -> had.add(NbtUtils.createUUID(id)));
		tag.put("given", had);
		if (leaked != null) {
			tag.putUUID("leaked", leaked);
		}
		return tag;
	}

	static Badges load(CompoundTag tag, HolderLookup.Provider registries) {
		Badges badges = new Badges();
		badges.evening = tag.getLong("evening");
		for (Tag each : tag.getList("ring", Tag.TAG_COMPOUND)) {
			CompoundTag one = (CompoundTag) each;
			badges.ring.add(one.getUUID("id"));
			badges.signs.put(one.getUUID("id"), one.getInt("sign"));
		}
		for (Tag each : tag.getList("lost", Tag.TAG_COMPOUND)) {
			CompoundTag one = (CompoundTag) each;
			badges.lost.put(one.getUUID("id"), one.getLong("day"));
		}
		for (Tag each : tag.getList("given", Tag.TAG_INT_ARRAY)) {
			badges.given.add(NbtUtils.loadUUID(each));
		}
		badges.leaked = tag.hasUUID("leaked") ? tag.getUUID("leaked") : null;
		return badges;
	}
}
