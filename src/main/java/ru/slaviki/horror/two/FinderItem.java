package ru.slaviki.horror.two;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.story.StoryInit;

/** Пеленгатор: ПКМ - слушать. Слышит его за 160 блоков, но врёт на четверть круга, а щелчок слышит и он сам. */
public final class FinderItem extends Item {
	private static final double FAR = 160, CLOSE = 14;

	FinderItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (level instanceof ServerLevel server && player instanceof ServerPlayer reader) {
			player.getCooldowns().addCooldown(this, 50);
			Director director = Director.of(server.getServer());
			var body = director == null ? null : director.body();
			double far = body == null || body.level() != level ? FAR : Math.hypot(body.getX() - player.getX(), body.getZ() - player.getZ());
			Noise.make(server, player.position(), player, 8);
			if (far >= FAR) {
				reader.playNotifySound(StoryInit.HISS, SoundSource.PLAYERS, .6f, 1);
				reader.displayClientMessage(Component.translatable("two.finder.none"), true);
			} else {
				reader.playNotifySound(StoryInit.FAR_MORSE, SoundSource.PLAYERS, .9f, (float) (1.5 - far / FAR * .8));
				double angle = Math.toDegrees(Math.atan2(body.getX() - player.getX(), player.getZ() - body.getZ())) + (level.random.nextDouble() - .5) * 50;
				reader.displayClientMessage(far < CLOSE ? Component.translatable("two.finder.here")
						: Component.translatable(far < 60 ? "two.finder.near" : "two.finder.far", Component.translatable("two.side." + Math.floorMod(Math.round(angle / 45), 8))), true);
			}
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
		lines.add(Component.translatable("item.slaviki_two.finder.tip").withStyle(ChatFormatting.GRAY));
	}
}
