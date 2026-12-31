package ru.slaviki.horror.gear;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** Кассета. Запись лежит в папке мира, на предмете только её номер и наклейка. */
public class TapeItem extends Item {
	public TapeItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		Tape.Label label = stack.get(Things.TAPE);
		if (label == null) {
			return InteractionResultHolder.pass(stack);
		}
		if (player instanceof ServerPlayer server) {
			Tapes.play(server, label);
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
		Tape.Label label = stack.get(Things.TAPE);
		if (label != null) {
			lines.add(Component.translatable("tooltip.slaviki_gear.tape", label.who(), label.day(), Clock.text(label.clock())).withStyle(ChatFormatting.GRAY));
		}
	}
}
