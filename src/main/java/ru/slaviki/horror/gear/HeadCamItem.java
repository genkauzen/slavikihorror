package ru.slaviki.horror.gear;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import ru.slaviki.horror.wear.Worn;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** VHS-камера на лоб. Пишет, пока надета. */
public class HeadCamItem extends PoweredItem {
	public static final int CAPACITY = Battery.EVENING;

	public HeadCamItem(Properties properties) {
		super(CAPACITY, properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		if (Battery.refillFromOtherHand(player, hand)) {
			return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
		}
		return ru.slaviki.horror.wear.Wear.equip(player, hand);
	}

	@Override
	public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
		if (entity instanceof ServerPlayer player && level.getGameTime() % TabletItem.STEP == 0 && Worn.device(player) == stack && ru.slaviki.horror.wear.Wear.DEVICE.get(player) == stack
				&& Battery.works(stack) && !player.hasInfiniteMaterials()) {
			Battery.drain(stack, TabletItem.STEP);
		}
	}
}
