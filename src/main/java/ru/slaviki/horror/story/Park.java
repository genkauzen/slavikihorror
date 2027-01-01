package ru.slaviki.horror.story;

import java.util.List;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.story.build.PlacePiece;
import ru.slaviki.horror.story.yule.GarlandBlock;
import ru.slaviki.horror.story.yule.TreeBlock;
import ru.slaviki.horror.story.cases.Cases;

/** Что в зимних местах делается руками: рубильники катка и ретранслятора, письмо под ёлку. */
public final class Park {
	private Park() {
	}

	static void init() {
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(world instanceof ServerLevel level) || !(player instanceof ServerPlayer server) || server.isSpectator()
					// с предметом и шифтом блок не трогают
					|| server.isSecondaryUseActive() && !(server.getMainHandItem().isEmpty() && server.getOffhandItem().isEmpty())) {
				return InteractionResult.PASS;
			}
			BlockPos pos = hit.getBlockPos();
			BlockState state = level.getBlockState(pos);
			if (state.getBlock() instanceof LeverBlock) {
				// сам рычаг щёлкнет после нас, поэтому новое положение - обратное нынешнему
				PlacePiece rink = Sites.piece(level, pos, Sites.RINK);
				if (rink != null) {
					rink(level, rink, !state.getValue(LeverBlock.POWERED));
				} else if (Sites.inside(level, pos, Sites.RELAY)) {
					relay(level);
					Cases.of(level.getServer()).relay(server);
				}
			} else if (state.getBlock() instanceof TreeBlock && letter(server.getMainHandItem())
					// ёлки катка и лагеря ничьи
					&& !Sites.inside(level, pos, Sites.RINK) && !Sites.inside(level, pos, Sites.CAMP) && lay(level, server)) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}

	private static List<BlockPos> garlands(PlacePiece rink) {
		return rink.plan().blocks.long2ObjectEntrySet().stream().filter(entry -> entry.getValue().getBlock() instanceof GarlandBlock)
				.map(entry -> BlockPos.of(entry.getLongKey()).offset(rink.origin)).toList();
	}

	/** Горят все уцелевшие гирлянды катка */
	static boolean lit(ServerLevel level, PlacePiece rink) {
		if (rink == null) {
			return false;
		}
		List<BlockState> left = garlands(rink).stream().map(level::getBlockState).filter(state -> state.getBlock() instanceof GarlandBlock).toList();
		return !left.isEmpty() && left.stream().allMatch(state -> state.getValue(GarlandBlock.LIT));
	}

	/** Рубильник катка: все гирлянды разом */
	public static void rink(ServerLevel level, PlacePiece rink, boolean on) {
		List<BlockPos> all = garlands(rink);
		for (BlockPos pos : all) {
			BlockState state = level.getBlockState(pos);
			if (state.getBlock() instanceof GarlandBlock) {
				level.setBlock(pos, state.setValue(GarlandBlock.LIT, on), 3);
			}
		}
		// рядом может оказаться сеть вышки: пусть не переключает обратно
		Towers.of(level).string(all, on);
		if (on) {
			level.playSound(null, rink.mark("lever"), StoryInit.SWITCH, SoundSource.BLOCKS, .8f, 1);
			Story story = Story.of(level);
			story.board().rinkLit(level, story);
		}
	}

	/** Рубильник ретранслятора: щелчок в любую сторону включает, если эфир ещё не чист */
	public static void relay(ServerLevel level) {
		if (Relay.on(level)) {
			return;
		}
		Relay.switchOn(level);
		level.getServer().getPlayerList().getPlayers().forEach(player -> player.displayClientMessage(Component.translatable("message.slaviki_story.relay_on"), false));
	}

	/** Письмо с почты; неразвёрнутое - ещё с отметкой места */
	private static boolean letter(ItemStack stack) {
		if (!stack.is(StoryInit.NOTE)) {
			return false;
		}
		Integer id = stack.get(StoryInit.NOTE_ID);
		return id != null ? id == Notes.LETTER : Sites.POST.equals(stack.get(StoryInit.NOTE_PLACE));
	}

	static boolean holdsLetter(ServerPlayer player) {
		return player.getInventory().contains(Park::letter);
	}

	/** Письмо из руки уходит под ёлку, если вылазка его ждёт */
	public static boolean lay(ServerLevel level, ServerPlayer player) {
		ItemStack stack = player.getMainHandItem();
		if (!letter(stack)) {
			return false;
		}
		Story story = Story.of(level);
		if (!story.board().letterLaid(level, story)) {
			return false;
		}
		stack.shrink(1);
		return true;
	}
}
