package ru.slaviki.horror.story.yule;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import ru.slaviki.horror.story.StoryInit;

/** Ёлочная игрушка. Какая именно, решается в руках у нашедшего: сперва те, которых группа ещё не видела. */
public class ToyItem extends Item {
	public ToyItem(Properties properties) {
		super(properties);
	}

	@Override
	public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean held) {
		if (level instanceof ServerLevel server && !stack.has(StoryInit.TOY_KIND)) {
			stack.set(StoryInit.TOY_KIND, Yule.of(server.getServer()).nextToy(server.random));
		}
	}

	@Override
	public Component getName(ItemStack stack) {
		Integer kind = stack.get(StoryInit.TOY_KIND);
		return kind == null ? super.getName(stack) : Component.translatable("toy.slaviki_story." + kind);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
		lines.add(Component.translatable("item.slaviki_story.toy.hint").withStyle(ChatFormatting.GRAY));
	}
}
