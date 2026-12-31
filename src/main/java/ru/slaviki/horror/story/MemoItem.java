package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.story.build.PlacePiece;

/** Памятка из бочки на вышке: на каком канале говорят посты этой группы, где они стоят и что включать. Заполняется в руках у нашедшего. */
public class MemoItem extends Item {
	public MemoItem(Properties properties) {
		super(properties);
	}

	/** Канал, потом парами сторона света и расстояние. Пусто - вышки рядом нет, остаётся одна инструкция. */
	public static List<Integer> post(ServerLevel level, BlockPos at) {
		List<PlacePiece> group = Sites.group(level, at, Sites.TOWERS);
		Towers.Tower tower = Towers.of(level).near(at, 24);
		List<Integer> post = new ArrayList<>();
		if (!group.isEmpty()) {
			post.add(RadioBlock.wave(group.getFirst().variant));
		} else if (tower != null && !tower.radios.isEmpty()) {
			BlockState radio = level.getBlockState(tower.radios.iterator().next());
			post.add(radio.getBlock() instanceof RadioBlock ? radio.getValue(RadioBlock.CHANNEL) : 1);
		}
		PlacePiece own = group.stream().min(java.util.Comparator.comparingDouble(piece -> piece.origin.distSqr(at))).orElse(null);
		for (PlacePiece piece : group) {
			if (piece != own) {
				post.add(Sites.way(own.origin, piece.origin));
				post.add((int) Math.round(Math.hypot(piece.origin.getX() - own.origin.getX(), piece.origin.getZ() - own.origin.getZ())));
			}
		}
		return List.copyOf(post);
	}

	private static List<Integer> resolve(ServerLevel level, Player player, ItemStack stack) {
		if (!stack.has(StoryInit.POST)) {
			stack.set(StoryInit.POST, post(level, player.blockPosition()));
		}
		return stack.get(StoryInit.POST);
	}

	@Override
	public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean held) {
		if (level instanceof ServerLevel server && entity instanceof ServerPlayer player) {
			resolve(server, player, stack);
		}
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (level instanceof ServerLevel server && player instanceof ServerPlayer reader) {
			Story.of(server).shift().read();
			Story.of(server).setDirty();
			StoryNet.send(reader, new StoryNet.OpenMemo(resolve(server, reader, stack)));
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
	}
}
