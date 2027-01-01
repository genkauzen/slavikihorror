package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.Flashlight;

/**
 * Что он держит в руках под чужим лицом. Берёт только то, что и правда лежит у настоящего в быстрых слотах, и ведёт себя как живой:
 * в темноте достаёт свет, при мобах оружие, от скуки прокручивает слоты. Застывший в руке предмет выдавал его с первого взгляда.
 */
final class Hands {
	private static final int DARK = 6;

	private final Act act;
	private final ServerPlayer friend;
	private int wait = 60, scrolls;
	private boolean gave;

	Hands(Act act, ServerPlayer friend) {
		this.act = act;
		this.friend = friend;
	}

	private ServerPlayer real() {
		return act.level.getServer().getPlayerList().getPlayer(friend.getUUID());
	}

	/** Раз в тик, пока он ничем другим не занят */
	void tick() {
		Intruder me = act.me;
		ServerPlayer real = real();
		if (real == null || me.mimic() == null || me.isUsingItem() || me.getMainHandItem().is(ru.slaviki.horror.home.Tea.TEA)
				|| me.getMainHandItem().is(Flashlight.ITEM) && real.getMainHandItem().is(Flashlight.ITEM)) {
			// кружку держит до конца, а фонариком ещё отвечает на условный знак: обе эти улики важнее непоседливости
			return;
		}
		if (me.tickCount % 100 == 0 && !Sight.anyoneSees(act.level, me.position())) {
			wears(me, real);
		}
		if (--wait > 0) {
			return;
		}
		RandomSource random = act.random;
		if (scrolls > 0) {
			// крутит колесо: соседний слот, ещё один, и обратно к нужному
			scrolls--;
			wait = 3 + random.nextInt(5);
			holds(me, real.getInventory().getItem(random.nextInt(Inventory.getSelectionSize())));
			return;
		}
		ItemStack need = needs(act.level, me, real);
		if (need != null) {
			holds(me, need);
			wait = 60 + random.nextInt(80);
		} else if (random.nextInt(3) == 0) {
			scrolls = 1 + random.nextInt(4);
			wait = 2;
		} else {
			holds(me, real.getMainHandItem());      // то же, что у него сейчас: про него по рации так и скажут
			wait = 20 * (6 + random.nextInt(14));
		}
	}

	/** То, без чего живой сейчас не стоял бы. null - всё равно */
	static ItemStack needs(ServerLevel level, Intruder me, ServerPlayer real) {
		boolean danger = !level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, me.getBoundingBox().inflate(9), mob -> mob instanceof Enemy && mob != me && mob.isAlive()).isEmpty();
		if (danger) {
			ItemStack blade = find(real, stack -> stack.getItem() instanceof SwordItem);
			blade = blade == null ? find(real, stack -> stack.getItem() instanceof AxeItem) : blade;
			if (blade != null) {
				return blade;
			}
		}
		if (level.getMaxLocalRawBrightness(BlockPos.containing(me.eyes())) < DARK && !shines(me.getOffhandItem())) {
			ItemStack lamp = find(real, Hands::shines);
			if (lamp == null) {
				lamp = find(real, stack -> stack.is(Flashlight.ITEM) && Battery.works(stack));
				if (lamp != null) {
					lamp = lamp.copy();
					lamp.set(Flashlight.ON, true);
				}
			}
			return lamp;
		}
		return null;
	}

	static boolean shines(ItemStack stack) {
		return Flashlight.on(stack) || stack.getItem() instanceof BlockItem item && item.getBlock().defaultBlockState().getLightEmission() > 6;
	}

	private static ItemStack find(ServerPlayer real, java.util.function.Predicate<ItemStack> fit) {
		for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
			ItemStack stack = real.getInventory().getItem(slot);
			if (!stack.isEmpty() && fit.test(stack)) {
				return stack;
			}
		}
		return null;
	}

	private static void holds(Intruder me, ItemStack stack) {
		if (!ItemStack.matches(me.getMainHandItem(), stack)) {
			me.setItemInHand(InteractionHand.MAIN_HAND, stack.copy());
		}
	}

	/** Переоделся настоящий - переоделся и он, но только когда никто не видит */
	private static void wears(Intruder me, ServerPlayer real) {
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (slot != EquipmentSlot.BODY && slot != EquipmentSlot.MAINHAND && !ItemStack.isSameItem(me.getItemBySlot(slot), real.getItemBySlot(slot))) {
				boolean silent = me.isSilent();
				me.setSilent(true);
				me.setItemSlot(slot, real.getItemBySlot(slot).copy());
				me.setSilent(silent);
			}
		}
	}

	/**
	 * Поделился: человек без света в темноте или голодный - бросает ему факел или хлеб, как сделал бы друг. Один раз за встречу.
	 * Вещь обычная и остаётся человеку. true - сейчас бросил
	 */
	boolean shares(ServerPlayer target) {
		if (gave || act.me.distanceTo(target) > 5 || !act.me.onGround()) {
			return false;
		}
		boolean blind = act.level.getMaxLocalRawBrightness(target.blockPosition()) < DARK && !target.getInventory().contains(Hands::shines) && !target.getInventory().contains(stack -> stack.is(Flashlight.ITEM));
		ItemStack gift = blind ? new ItemStack(net.minecraft.world.item.Items.TORCH) : target.getFoodData().getFoodLevel() < 9 ? new ItemStack(net.minecraft.world.item.Items.BREAD) : ItemStack.EMPTY;
		if (gift.isEmpty()) {
			return false;
		}
		gave = true;
		act.me.swing(InteractionHand.MAIN_HAND);
		Bait.dropBait(act.level, act.me.position().add(0, 1.2, 0), gift, target.position());
		return true;
	}

	/** Приседает и отдаёт: для тестов */
	boolean gave() {
		return gave;
	}

	static Vec3 ahead(Vec3 from, Vec3 to) {
		Vec3 way = to.subtract(from).multiply(1, 0, 1);
		return way.lengthSqr() < 1 ? Vec3.ZERO : way.normalize();
	}
}
