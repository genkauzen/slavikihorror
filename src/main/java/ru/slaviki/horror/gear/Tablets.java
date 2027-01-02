package ru.slaviki.horror.gear;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

/** Чей планшет и какие к нему привязаны камеры */
public final class Tablets {
	public enum Access { OK, LOCKED, EMPTY }

	/** Общий лимит для всех планшетов игрока */
	public static final int MAX_CAMERAS = 15;

	private Tablets() {
	}

	private static long now(ServerPlayer player) {
		return player.server.overworld().getGameTime();
	}

	/** Данные планшета. Номер предмет получает при первом обращении. */
	public static GearState.Tablet of(ServerPlayer player, ItemStack stack) {
		UUID id = stack.get(Things.TABLET_ID);
		if (id == null) {
			id = UUID.randomUUID();
			stack.set(Things.TABLET_ID, id);
		}
		return GearState.of(player.server).tablet(id, now(player));
	}

	/** Включить: ничей планшет становится твоим, чужой остаётся закрыт */
	public static Access turnOn(ServerPlayer player, ItemStack stack) {
		if (!Battery.works(stack)) {
			return Access.EMPTY;
		}
		GearState.Tablet tablet = of(player, stack);
		if (tablet.owner == null) {
			tablet.owner = player.getUUID();
			tablet.ownerName = player.getGameProfile().getName();
		}
		if (!tablet.owner.equals(player.getUUID())) {
			return Access.LOCKED;
		}
		tablet.unlockAt = 0;    // хозяин ожил и вернул свой планшет
		GearState.of(player.server).setDirty();
		return Access.OK;
	}

	/** ПКМ планшетом по камере, своей или чужой: добавить в список, ещё раз - убрать из него. У друзей она остаётся. Возвращает, что сказать игроку. */
	public static Component link(ServerPlayer player, ItemStack stack, TripodEntity camera) {
		Access access = turnOn(player, stack);
		if (access == Access.EMPTY) {      // севший планшет номера не получает
			denied(player);
			return Component.translatable("message.slaviki_gear.tablet_empty");
		}
		GearState state = GearState.of(player.server);
		GearState.Tablet tablet = of(player, stack);
		if (access != Access.OK) {
			denied(player);
			return Component.translatable("message.slaviki_gear.locked", tablet.ownerName);
		}
		if (tablet.index(camera.where()) >= 0) {
			drop(player, tablet, camera);
			settle(state, camera);
			sound(player, camera);
			return Component.translatable("message.slaviki_gear.unlinked");
		}
		// свой второй планшет и планшет без хозяина камеру отдают, живой друг - делится
		List<GearState.Tablet> giving = new ArrayList<>();
		String friend = null;
		for (GearState.Tablet other : state.holders(camera.where())) {
			UUID owner = state.tablet(other.id, now(player)).owner;
			if (owner == null || owner.equals(player.getUUID())) {
				giving.add(other);
			} else if (friend == null || other == state.home(camera.where())) {
				friend = other.ownerName;
			}
		}
		int owned = 0;
		for (GearState.Tablet mine : state.tablets()) {
			owned += player.getUUID().equals(mine.owner) ? mine.cams.size() - (giving.contains(mine) ? 1 : 0) : 0;
		}
		if (owned >= MAX_CAMERAS) {
			denied(player);
			return Component.translatable("message.slaviki_gear.too_many", MAX_CAMERAS);
		}
		giving.forEach(other -> drop(player, other, camera));
		GearState.Cam cam = new GearState.Cam(camera.where());
		cam.guest = friend != null;
		for (GearState.Tablet other : state.holders(camera.where())) {
			cam.name = other.cams.get(other.index(camera.where())).name;      // у друга она уже как-то зовётся
		}
		tablet.cams.add(cam);
		settle(state, camera);
		CamSpot.name(camera);
		sound(player, camera);
		return friend == null ? Component.translatable("message.slaviki_gear.linked", tablet.cams.size())
				: Component.translatable("message.slaviki_gear.shared", friend, tablet.cams.size());
	}

	/** Убрать камеру только с этого планшета */
	private static void drop(ServerPlayer player, GearState.Tablet tablet, TripodEntity camera) {
		tablet.cams.remove(tablet.index(camera.where()));
		GearState.of(player.server).setDirty();
		renumber(player, tablet);
	}

	/** Записать на камеру, чья она теперь и под каким номером. Поворот и заряд при этом уходят на все планшеты, где она есть. */
	static void settle(GearState state, TripodEntity camera) {
		GearState.Tablet home = state.home(camera.where());
		camera.link(home == null ? null : home.id, home == null ? 0 : home.index(camera.where()) + 1);
	}

	/** Под каким номером камеру знает этот человек: сначала по его планшету, иначе - что написано на ней самой */
	static int number(ServerPlayer player, TripodEntity camera) {
		for (GearState.Tablet tablet : GearState.of(player.server).holders(camera.where())) {
			if (player.getUUID().equals(tablet.owner)) {
				return tablet.index(camera.where()) + 1;
			}
		}
		return camera.number();
	}

	/** После отвязки номера сдвигаются. Камеры в выгруженных чанках узнают свой номер, когда загрузятся, см. Alarms.look. */
	private static void renumber(ServerPlayer player, GearState.Tablet tablet) {
		for (int i = 0; i < tablet.cams.size(); i++) {
			if (tablet.cams.get(i).guest) {
				continue;      // на чужой камере написан чужой номер
			}
			var pos = tablet.cams.get(i).pos;
			var level = player.server.getLevel(pos.dimension());
			if (level != null && ru.slaviki.horror.park.Atlas.live(level, pos.pos()) && level.getBlockEntity(pos.pos()) instanceof TripodEntity camera) {
				camera.link(tablet.id, i + 1);
			}
		}
	}

	private static void sound(ServerPlayer player, TripodEntity camera) {
		player.serverLevel().playSound(null, camera.getBlockPos(), Things.CAMERA_LINK, SoundSource.BLOCKS, .6f, 1);
	}

	static void denied(ServerPlayer player) {
		player.playNotifySound(Things.TABLET_DENIED, SoundSource.PLAYERS, .5f, 1);
	}

	/** Хозяин умер: через игровой день планшет станет ничьим */
	static void died(ServerPlayer player) {
		GearState state = GearState.of(player.server);
		for (GearState.Tablet tablet : state.tablets()) {
			if (player.getUUID().equals(tablet.owner) && tablet.unlockAt == 0) {
				tablet.unlockAt = now(player) + Things.DAY;
				state.setDirty();
			}
		}
	}

	/** Планшет с этим номером среди вещей игрока, null - нет */
	public static ItemStack find(ServerPlayer player, UUID id) {
		ItemStack[] found = {null};
		Battery.each(player, stack -> {
			if (stack.is(Things.TABLET) && id.equals(stack.get(Things.TABLET_ID))) {
				found[0] = stack;
			}
		});
		return found[0];
	}
}
