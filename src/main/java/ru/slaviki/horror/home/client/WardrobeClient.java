package ru.slaviki.horror.home.client;

import java.util.HashSet;
import java.util.Set;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientBlockEntityEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.HomeNet;
import ru.slaviki.horror.home.WardrobeBlock;
import ru.slaviki.horror.home.WardrobeEntity;
import ru.slaviki.horror.home.WardrobeSpace;

/** Свой игрок берётся за створку и тянет её мышью; клиент только просит, угол решает сервер */
public final class WardrobeClient {
	/** Камера, пока держишь дверцу */
	private static final double LOOK = .35;
	/** Столько градусов мыши - весь ход створки */
	private static final double SWEEP = 60;
	/** Короче и почти без движения - щелчок */
	private static final int CLICK_TICKS = 10;
	private static final double CLICK_MOVE = .10;

	private static final Set<WardrobeEntity> LOADED = new HashSet<>();
	private static WardrobeEntity held;
	private static int side;
	private static double want;
	private static double moved;
	private static int ticks;
	/** Уже тянули: отпускание - не щелчок, а просьба отпустить */
	private static boolean dragged;

	private WardrobeClient() {
	}

	static void init() {
		ClientBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof WardrobeEntity wardrobe) {
				LOADED.add(wardrobe);
			}
		});
		ClientBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity, level) -> LOADED.remove(entity));
	}

	static void clear() {
		LOADED.clear();
		held = null;
		dragged = false;
	}

	/** Список шкафов чинит себя сам: выбрасывает выгруженные и чужого мира, добавляет тот, на который смотришь */
	private static void heal(Minecraft mc) {
		if (mc.level == null) {
			LOADED.clear();
			return;
		}
		LOADED.removeIf(w -> w.isRemoved() || w.getLevel() != mc.level);
		if (mc.hitResult instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK) {
			remember(mc, block.getBlockPos());
		}
	}

	/** Шкаф, которому принадлежит эта клетка, если она шкаф. Попутно попадает в LOADED */
	private static WardrobeEntity remember(Minecraft mc, BlockPos pos) {
		BlockState state = mc.level.getBlockState(pos);
		if (!(state.getBlock() instanceof WardrobeBlock)
				|| !(mc.level.getBlockEntity(WardrobeBlock.controller(pos, state)) instanceof WardrobeEntity wardrobe)) {
			return null;
		}
		LOADED.add(wardrobe);
		return wardrobe;
	}

	/** Правая кнопка: true - взялись за створку (или уже держим), игре это нажатие не отдавать */
	public static boolean press() {
		if (held != null) {
			return true;
		}
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || player.isSpectator() || HomeClient.kind() != HomeNet.NONE) {
			return false;
		}
		// Внутри шкафа ПКМ с вещью принадлежит самой вещи. Дверцы берутся пустой рукой или с Shift.
		if (!player.isShiftKeyDown() && (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty())) {
			BlockPos feet = player.blockPosition();
			for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, -1, -1), feet.offset(1, 1, 1))) {
				WardrobeEntity wardrobe = remember(mc, pos);
				if (wardrobe != null && !WardrobeSpace.doorInput(
						WardrobeSpace.inside(wardrobe.getBlockPos(), wardrobe.facing(), player.position()), false, player.isShiftKeyDown())) {
					return false;
				}
			}
		}
		heal(mc);
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1);
		double best = player.blockInteractionRange();
		WardrobeEntity found = null;
		int which = 0;
		for (WardrobeEntity wardrobe : LOADED) {
			for (int s = 0; s < 2; s++) {
				double t = WardrobeSpace.hit(wardrobe.getBlockPos(), wardrobe.facing(), s, wardrobe.open(s), eye, look, best);
				if (t < best) {
					best = t;
					found = wardrobe;
					which = s;
				}
			}
		}
		if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
			var storage = remember(mc, hit.getBlockPos());
			boolean quick = player.isShiftKeyDown() && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty();
			boolean openLeaf = found != null && found.open(which) >= WardrobeSpace.SOLID
					&& best < hit.getLocation().distanceTo(eye) - .05;
			if (storage != null && (quick || !openLeaf) && storage.storage(player, hit)) return false;
		}
		if (found == null) {
			// створку лучом не задели, но смотришь на сам шкаф: рама, стенка, пустой проём - берётся дверца этой колонки
			if (mc.hitResult instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK) {
				BlockState state = mc.level.getBlockState(block.getBlockPos());
				WardrobeEntity wardrobe = remember(mc, block.getBlockPos());
				if (wardrobe != null) {
					return take(wardrobe, state.getValue(WardrobeBlock.X));
				}
			}
			return inside(mc, player, eye, look);
		}
		// перед створкой что-то чужое: стена, блок, игрок. Распахнутая стоит вплотную к стене, ей запас больше
		HitResult hit = mc.hitResult;
		double margin = found.open(which) > .2f ? .25 : .15;
		if (hit != null && hit.getType() != HitResult.Type.MISS && hit.getLocation().distanceTo(eye) < best - margin) {
			if (!(hit instanceof BlockHitResult block) || !(mc.level.getBlockState(block.getBlockPos()).getBlock() instanceof WardrobeBlock)
					|| !WardrobeBlock.controller(block.getBlockPos(), mc.level.getBlockState(block.getBlockPos())).equals(found.getBlockPos())) {
				return false;
			}
		}
		return take(found, which);
	}

	/** Изнутри распахнутую створку закрывает боковая стенка, взглядом её не достать: берём ту, в чью половину проёма смотришь */
	private static boolean inside(Minecraft mc, LocalPlayer player, Vec3 eye, Vec3 look) {
		BlockPos feet = player.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, -1, -1), feet.offset(1, 1, 1))) {
			remember(mc, pos);
		}
		for (WardrobeEntity wardrobe : LOADED) {
			if (!WardrobeSpace.nearInside(wardrobe.getBlockPos(), wardrobe.facing(), player.position())) {
				continue;
			}
			int s = WardrobeSpace.half(wardrobe.getBlockPos(), wardrobe.facing(), eye, look);
			if (s < 0) {
				// смотришь чуть мимо проёма: берётся открытая
				s = wardrobe.open(0) > 0 ? 0 : wardrobe.open(1) > 0 ? 1 : -1;
			}
			return s >= 0 && wardrobe.open(s) > 0 && take(wardrobe, s);
		}
		return false;
	}

	private static boolean take(WardrobeEntity wardrobe, int which) {
		held = wardrobe;
		side = which;
		want = wardrobe.open(which);
		moved = 0;
		ticks = 0;
		dragged = false;
		return true;
	}

	/** Мышь: часть уходит в створку, камере достаётся меньше */
	public static double turn(double delta, boolean pitch) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (held == null || player == null) {
			return delta;
		}
		Vec3 motion = WardrobeSpace.opening(held.getBlockPos(), held.facing(), side, (float) want);
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		// вправо и вперёд относительно игрока; мышь на себя тянет створку к себе
		Vec3 axis = pitch ? new Vec3(Mth.sin(yaw), 0, -Mth.cos(yaw)) : new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		double step = delta * .15 / SWEEP * motion.dot(axis);
		moved += Math.abs(step);
		want = Mth.clamp(want + step, 0, 1);
		return delta * LOOK;
	}

	static void tick(Minecraft mc) {
		if (mc.isPaused()) {
			return;
		}
		heal(mc);
		Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
		for (WardrobeEntity wardrobe : LOADED) {
			wardrobe.fade(wardrobe.hides() && WardrobeSpace.inside(wardrobe.getBlockPos(), wardrobe.facing(), eye));
		}
		if (held == null) {
			return;
		}
		boolean gone = held.isRemoved() || held.getLevel() != mc.level || mc.player == null || !mc.player.isAlive();
		if (gone || mc.screen != null || !mc.options.keyUse.isDown()) {
			if (!gone) {
				// короткий щелчок - настежь или до конца; тянул - створка свободна сразу, а не через LOST
				ClientPlayNetworking.send(dragged ? new HomeNet.Door(held.getBlockPos(), side, Float.NaN, false)
						: new HomeNet.Door(held.getBlockPos(), side, 0, true));
			}
			held = null;
			dragged = false;
			return;
		}
		if (++ticks >= CLICK_TICKS || moved >= CLICK_MOVE) {
			dragged = true;
			ClientPlayNetworking.send(new HomeNet.Door(held.getBlockPos(), side, (float) want, false));
		}
	}
}
