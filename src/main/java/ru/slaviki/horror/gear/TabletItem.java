package ru.slaviki.horror.gear;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** Планшет: камеры и карта. Чей он, решает сервер, см. Tablets. */
public class TabletItem extends PoweredItem {
	public static final int CAPACITY = Battery.EVENING;
	/** Заряд списываем раз в 5 секунд, чтобы не гонять предмет по сети каждый тик */
	static final int STEP = 100;

	public TabletItem(Properties properties) {
		super(CAPACITY, properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!Battery.refillFromOtherHand(player, hand) && player instanceof ServerPlayer server) {
			Watch.open(server, stack);
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
		super.appendHoverText(stack, context, lines, flag);
		for (String hint : new String[]{"hint", "hint.friend", "hint.view"}) {
			lines.add(Component.translatable("item.slaviki_gear.tablet." + hint).withStyle(ChatFormatting.GRAY));
		}
	}

	/** Включённый планшет ждёт сигнала камер и понемногу садится. Ни разу не включённый лежит полным. */
	@Override
	public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
		if (entity instanceof ServerPlayer player && level.getGameTime() % STEP == 0 && stack.has(Things.TABLET_ID)
				&& Battery.works(stack) && !player.hasInfiniteMaterials()) {
			Battery.drain(stack, STEP);
		}
	}
}
