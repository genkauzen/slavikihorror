package ru.slaviki.horror.fest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Нить лампочек: первый щелчок запоминает конец, второй протягивает провод между двумя точками. */
public class LightStringItem extends Item {
	public static final int MAX = 24;
	private final int color;

	public LightStringItem(Properties properties, int color) {
		super(properties);
		this.color = color;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		Player player = context.getPlayer();
		if (player == null) {
			return InteractionResult.PASS;
		}
		BlockPos pos = new BlockPlaceContext(context).getClickedPos();
		ItemStack stack = context.getItemInHand();
		if (!level.getBlockState(pos).canBeReplaced() || !player.mayUseItemAt(pos, context.getClickedFace(), stack)) {
			return InteractionResult.FAIL;
		}
		if (level.isClientSide) {
			return InteractionResult.SUCCESS;
		}
		BlockPos first = first(stack);
		if (first == null || player.isShiftKeyDown()) {
			remember(stack, pos);
			player.displayClientMessage(Component.translatable("message.slaviki_fest.string_first"), true);
			level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, .6f, 1.4f);
			return InteractionResult.CONSUME;
		}
		if (first.equals(pos) || first.distSqr(pos) > MAX * MAX) {
			player.displayClientMessage(Component.translatable("message.slaviki_fest.string_far", MAX), true);
			return InteractionResult.CONSUME;
		}
		if (!level.isLoaded(first) || !level.getBlockState(first).canBeReplaced()) {
			forget(stack);
			player.displayClientMessage(Component.translatable("message.slaviki_fest.string_lost"), true);
			return InteractionResult.CONSUME;
		}
		BlockState hook = FestInit.HOOK.defaultBlockState().setValue(LightHookBlock.COLOR, color);
		level.setBlockAndUpdate(first, hook);
		level.setBlockAndUpdate(pos, hook);
		if (level.getBlockEntity(first) instanceof LightHookEntity a && level.getBlockEntity(pos) instanceof LightHookEntity b) {
			a.link(pos, true);
			b.link(first, false);
		}
		forget(stack);
		level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, .7f, 1.1f);
		stack.consume(1, player);
		return InteractionResult.CONSUME;
	}

	private static BlockPos first(ItemStack stack) {
		CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
		return tag.contains("From") ? BlockPos.of(tag.getLong("From")) : null;
	}

	private static void remember(ItemStack stack, BlockPos pos) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putLong("From", pos.asLong()));
	}

	private static void forget(ItemStack stack) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove("From"));
	}
}
