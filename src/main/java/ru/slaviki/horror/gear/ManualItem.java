package ru.slaviki.horror.gear;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Инструкция к оборудованию. Свой экран, потому что подписанная книга не переводится. */
public class ManualItem extends Item {
	/** Открыть экран. Ставит клиент, на сервере экранов нет */
	public static Runnable open = () -> {
	};

	public ManualItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		if (level.isClientSide) {
			open.run();
		}
		return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
	}
}
