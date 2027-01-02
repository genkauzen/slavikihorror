package ru.slaviki.horror.story.zip;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.story.StoryInit;

/** Моток троса: нажал на одну опору, потом на другую. Какая выше, решает сам. */
public class ZipRopeItem extends Item {
	public ZipRopeItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		BlockState state = level.getBlockState(context.getClickedPos());
		Player player = context.getPlayer();
		if (!(state.getBlock() instanceof ZipPostBlock) || player == null) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide) {
			return InteractionResult.SUCCESS;
		}
		ItemStack stack = context.getItemInHand();
		BlockPos here = ZipPostBlock.top(state, context.getClickedPos()), first = stack.get(StoryInit.ZIP_FROM);
		// начало могли сломать, или оно осталось в другом измерении: тогда это снова первое нажатие
		if (first == null || first.equals(here) || !ru.slaviki.horror.park.Atlas.live(level, first) || !(level.getBlockEntity(first) instanceof ZipPost)) {
			stack.set(StoryInit.ZIP_FROM, here);
			level.playSound(null, here, SoundEvents.LEASH_KNOT_PLACE, SoundSource.BLOCKS, 1, 1);
			say(player, "first");
			return InteractionResult.CONSUME;
		}
		BlockPos high = first.getY() >= here.getY() ? first : here, low = high == first ? here : first;
		if (Math.sqrt(first.distSqr(here)) > Rope.MOST) {
			say(player, "far");
		} else if (!Rope.steep(high, low)) {
			say(player, "flat");
		} else if (level.getBlockEntity(high) instanceof ZipPost post) {
			if (post.to() != null) {
				Block.popResource(level, high, new ItemStack(StoryInit.ZIP_ROPE));     // прежний трос отдаём
			}
			post.tie(low);
			stack.remove(StoryInit.ZIP_FROM);
			stack.consume(1, player);
			level.playSound(null, here, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1, .8f);
			say(player, "done");
			if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
				ru.slaviki.horror.story.Story story = ru.slaviki.horror.story.Story.of(serverLevel);
				story.board().zipRigged(serverLevel, story);
			}
		}
		return InteractionResult.CONSUME;
	}

	private static void say(Player player, String what) {
		player.displayClientMessage(Component.translatable("message.slaviki_story.zip." + what), true);
	}

	@Override
	public boolean isFoil(ItemStack stack) {
		return stack.has(StoryInit.ZIP_FROM) || super.isFoil(stack);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
		lines.add(Component.translatable("item.slaviki_story.zip_rope.tip").withStyle(ChatFormatting.GRAY));
	}
}
