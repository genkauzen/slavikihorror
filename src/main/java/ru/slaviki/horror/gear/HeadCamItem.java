package ru.slaviki.horror.gear;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** VHS-камера на лоб. Пишет, пока надета. */
public class HeadCamItem extends PoweredItem implements Equipable {
	public static final int CAPACITY = Battery.EVENING;

	public HeadCamItem(Properties properties) {
		super(CAPACITY, properties);
	}

	@Override
	public EquipmentSlot getEquipmentSlot() {
		return EquipmentSlot.HEAD;
	}

	@Override
	public Holder<SoundEvent> getEquipSound() {
		return SoundEvents.ARMOR_EQUIP_LEATHER;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		if (Battery.refillFromOtherHand(player, hand)) {
			return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
		}
		return swapWithEquipmentSlot(this, level, player, hand);
	}

	@Override
	public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
		if (entity instanceof ServerPlayer player && level.getGameTime() % TabletItem.STEP == 0 && player.getItemBySlot(EquipmentSlot.HEAD) == stack
				&& Battery.works(stack) && !player.hasInfiniteMaterials()) {
			Battery.drain(stack, TabletItem.STEP);
		}
	}
}
