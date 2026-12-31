package ru.slaviki.horror.voice;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.PoweredItem;
import ru.slaviki.horror.gear.Things;

/** ПКМ - включить и выключить */
final class RadioItem extends PoweredItem {
	public static final int CAPACITY = 4 * Things.DAY;

	RadioItem(Properties properties) {
		super(CAPACITY, properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack radio = player.getItemInHand(hand);
		ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
		// промах факелом не должен выключать рацию во второй руке
		if (hand == InteractionHand.OFF_HAND && !other.isEmpty() && !Battery.isBattery(other)) {
			return InteractionResultHolder.pass(radio);
		}
		if (Battery.refillFromOtherHand(player, hand)) {
			return InteractionResultHolder.sidedSuccess(radio, level.isClientSide);
		}
		toggle(radio, player, true);
		return InteractionResultHolder.sidedSuccess(radio, level.isClientSide);
	}

	private static void toggle(ItemStack radio, Player player, boolean announce) {
		if (!Battery.works(radio)) {
			dead(radio, player);
			return;
		}
		boolean on = !radio.getOrDefault(Radios.ON, true);
		radio.set(Radios.ON, on);
		sound(player, on ? Radios.SWITCH_ON : Radios.SWITCH_OFF);
		if (announce) {
			player.displayClientMessage(Component.translatable(on ? "message.slaviki_radio.on" : "message.slaviki_radio.off"), true);
		}
	}

	private static void dead(ItemStack radio, Player player) {
		radio.set(Radios.ON, false);
		radio.set(Radios.LIVE, null);
		if (!player.level().isClientSide) {
			player.level().playSound(null, player, Radios.SWITCH_OFF, SoundSource.PLAYERS, .6f, 1);
		}
		player.displayClientMessage(Component.translatable("message.slaviki_radio.dead"), true);
	}

	@Override
	public void inventoryTick(ItemStack radio, Level level, Entity entity, int slot, boolean selected) {
		if (entity instanceof ServerPlayer player && level.getGameTime() % 40 == 0
				&& Radios.works(radio) && !player.hasInfiniteMaterials()) {
			int cost = radio.getOrDefault(Radios.LIVE, false) ? 120 : 40;
			if (!Battery.drain(radio, cost)) {
				dead(radio, player);
			}
		}
	}

	/** ПКМ пустым курсором по рации в инвентаре - питание */
	@Override
	public boolean overrideOtherStackedOnMe(ItemStack radio, ItemStack cursor, Slot slot, ClickAction click, Player player, SlotAccess access) {
		if (super.overrideOtherStackedOnMe(radio, cursor, slot, click, player, access)) {
			return true;
		}
		if (click != ClickAction.SECONDARY || !cursor.isEmpty() || !slot.allowModification(player)) {
			return false;
		}
		toggle(radio, player, false);
		return true;
	}

	private static void sound(Player player, SoundEvent sound) {
		player.level().playSound(player, player, sound, SoundSource.PLAYERS, .6f, 1);
	}

	@Override
	public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack before, ItemStack after) {
		return false;       // лампочка меняется постоянно, рука дёргаться не должна
	}

	@Override
	public boolean allowContinuingBlockBreaking(Player player, ItemStack before, ItemStack after) {
		return true;
	}

	@Override
	public void appendHoverText(ItemStack radio, TooltipContext context, List<Component> lines, TooltipFlag flag) {
		super.appendHoverText(radio, context, lines, flag);
		boolean on = radio.getOrDefault(Radios.ON, true);
		lines.add(Component.translatable(on ? "tooltip.slaviki_radio.on" : "tooltip.slaviki_radio.off").withStyle(on ? ChatFormatting.GREEN : ChatFormatting.RED));
		lines.add(Component.translatable("tooltip.slaviki_radio.talk", Component.keybind("key.slaviki_radio.talk")).withStyle(ChatFormatting.DARK_GRAY));
		lines.add(Component.translatable("tooltip.slaviki_radio.use").withStyle(ChatFormatting.DARK_GRAY));
		lines.add(Component.translatable("tooltip.slaviki_radio.pack").withStyle(ChatFormatting.DARK_GRAY));
	}
}
