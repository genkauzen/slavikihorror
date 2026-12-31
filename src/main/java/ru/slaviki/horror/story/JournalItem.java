package ru.slaviki.horror.story;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Журнал смотрителя: дела, поручение на сегодня и все найденные записки. Записи общие, книга у каждого своя. */
public class JournalItem extends Item {
	public JournalItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer reader) {
			StoryNet.send(reader, new StoryNet.OpenJournal(Story.of(reader.serverLevel()).view(reader.serverLevel(), reader)));
		}
		return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
	}
}
