package ru.slaviki.horror.story;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import ru.slaviki.horror.story.cases.Cases;

/** Записка. Пока лежит в сундуке - просто сложенный лист; какая это записка, решается в руках у нашедшего, чтобы шли по порядку. */
public class NoteItem extends Item {
	public NoteItem(Properties properties) {
		super(properties);
	}

	@Override
	public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean held) {
		if (level instanceof ServerLevel server && entity instanceof ServerPlayer player && !stack.has(StoryInit.NOTE_ID)) {
			resolve(server, player, stack);
		}
	}

	private static void resolve(ServerLevel level, ServerPlayer player, ItemStack stack) {
		stack.set(StoryInit.NOTE_ID, Story.of(level).nextNote(player, stack.getOrDefault(StoryInit.NOTE_PLACE, "")));
		stack.remove(StoryInit.NOTE_PLACE);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (level instanceof ServerLevel server && player instanceof ServerPlayer reader) {
			if (!stack.has(StoryInit.NOTE_ID)) {
				resolve(server, reader, stack);
			}
			int id = stack.getOrDefault(StoryInit.NOTE_ID, 0);
			Cases.of(server.getServer()).note(reader, id);
			StoryNet.send(reader, new StoryNet.OpenNote(id));
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
		Integer id = stack.get(StoryInit.NOTE_ID);
		if (id != null) {
			lines.add(Component.translatable("note.slaviki_story." + id + ".title").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		}
	}
}
