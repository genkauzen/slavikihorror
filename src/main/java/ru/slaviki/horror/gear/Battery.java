package ru.slaviki.horror.gear;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import ru.slaviki.horror.SlavikiHorror;

/** Заряд приборов. Хранится в тиках работы: сколько ещё прибор проживёт. */
public final class Battery {
	/** Прибор на батарейке: capacity - на сколько тиков хватает новой */
	public interface Device {
		int capacity();
	}

	/** Одной батарейки хватает на весь вечер игры: 12 игровых дней, четыре часа. Это шесть полных баков генератора. */
	public static final int EVENING = 12 * Things.DAY;

	public static final TagKey<Item> BATTERIES = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "batteries"));

	private Battery() {
	}

	public static int capacity(ItemStack stack) {
		return stack.getItem() instanceof Device device ? device.capacity() : 0;
	}

	public static int charge(ItemStack stack) {
		return Math.min(stack.getOrDefault(Things.CHARGE, 0), capacity(stack));
	}

	public static boolean works(ItemStack stack) {
		return charge(stack) > 0;
	}

	/** 0..1 */
	public static float part(ItemStack stack) {
		int capacity = capacity(stack);
		return capacity == 0 ? 0 : (float) charge(stack) / capacity;
	}

	/** Прибор поработал столько тиков. true - ещё жив */
	public static boolean drain(ItemStack stack, int ticks) {
		int left = Math.max(0, charge(stack) - ticks);
		stack.set(Things.CHARGE, left);
		return left > 0;
	}

	public static boolean isBattery(ItemStack stack) {
		return stack.is(BATTERIES);
	}

	/** Вставить новую батарейку, старая выбрасывается. false - прибор полон или это не батарейка */
	public static boolean refill(ItemStack device, ItemStack battery, Player player) {
		if (!isBattery(battery) || device.getCount() != 1 || charge(device) >= capacity(device)) {
			return false;
		}
		battery.consume(1, player);
		device.set(Things.CHARGE, capacity(device));
		player.playSound(Things.BATTERY_INSERT, .7f, 1);
		return true;
	}

	/** ПКМ прибором, батарейка в другой руке */
	public static boolean refillFromOtherHand(Player player, InteractionHand hand) {
		InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		return refill(player.getItemInHand(hand), player.getItemInHand(other), player);
	}

	/** В инвентаре: прибор на курсоре, щёлкнули по батарейке */
	public static boolean clickedOnBattery(ItemStack device, Slot slot, Player player) {
		if (!slot.allowModification(player) || !refill(device, slot.getItem(), player)) {
			return false;
		}
		slot.setChanged();
		return true;
	}

	/** Наоборот: батарейка на курсоре, щёлкнули по прибору */
	public static boolean clickedWithBattery(ItemStack device, ItemStack battery, Slot slot, Player player) {
		if (!slot.allowModification(player) || !refill(device, battery, player)) {
			return false;
		}
		slot.setChanged();
		return true;
	}

	public static boolean barVisible(ItemStack stack) {
		return charge(stack) < capacity(stack);
	}

	/** Полоска пустая только у севшего прибора */
	public static int barWidth(ItemStack stack) {
		return works(stack) ? Math.max(1, Math.round(13 * part(stack))) : 0;
	}

	public static int barColor(ItemStack stack) {
		float part = part(stack);
		return part > .5f ? 0x9FB27A : part > .2f ? 0xD0A24A : 0xB5402E;
	}

	public static void tooltip(ItemStack stack, List<Component> lines) {
		lines.add(works(stack)
				? Component.translatable("tooltip.slaviki_gear.charge", percent(part(stack))).withStyle(ChatFormatting.GRAY)
				: Component.translatable("tooltip.slaviki_gear.empty").withStyle(ChatFormatting.RED));
	}

	/** Живой прибор никогда не показывает ноль */
	public static int percent(float part) {
		return part <= 0 ? 0 : Mth.clamp(Math.round(part * 100), 1, 100);
	}

	/** Работает ли чужой или свой прибор: у севшего полоска на иконке пустая. Так рация другого модуля не обязана знать про нас. */
	public static boolean looksAlive(ItemStack stack) {
		return stack.getItem() instanceof Device ? works(stack) : !stack.isBarVisible() || stack.getBarWidth() > 0;
	}

	/** Все вещи игрока, включая надетое и вторую руку */
	static void each(Player player, Consumer<ItemStack> action) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (!stack.isEmpty()) {
				action.accept(stack);
			}
		}
	}
}
