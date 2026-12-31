package ru.slaviki.horror.signal;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** ПКМ под открытым небом - ракета уходит вверх. Под крышей не сработает и не потратится. */
public class FlareItem extends Item {
	public FlareItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!level.canSeeSky(BlockPos.containing(player.getEyePosition()))) {
			if (!level.isClientSide) {
				player.displayClientMessage(Component.translatable("hud.slavikihorror.flare.roof"), true);
			}
			return InteractionResultHolder.fail(stack);
		}
		if (level instanceof ServerLevel server && player instanceof ServerPlayer by) {
			Flares.launch(server, player.getEyePosition().add(player.getLookAngle().multiply(.6, 0, .6)), by);
			player.awardStat(Stats.ITEM_USED.get(this));
			stack.consume(1, player);
			player.getCooldowns().addCooldown(this, 60);
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
	}
}
