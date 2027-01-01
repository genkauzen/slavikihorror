package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Containers;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import ru.slaviki.horror.api.Noise;

/** Что можно сделать с генератором: вставить деталь, засыпать уголь, провернуть ручку */
public final class Generator {
	/** Три угля - полный бак, два игровых дня */
	public static final int COAL = 16000;

	private Generator() {
	}

	private static BooleanProperty slot(ItemStack stack) {
		return stack.is(StoryInit.COIL) ? GeneratorBlock.COIL : stack.is(StoryInit.LAMP) ? GeneratorBlock.LAMP : stack.is(StoryInit.FUSE) ? GeneratorBlock.FUSE : null;
	}

	static boolean accepts(ItemStack stack) {
		return slot(stack) != null || worth(stack) > 0;
	}

	private static int worth(ItemStack stack) {
		return stack.is(ItemTags.COALS) ? COAL : stack.is(Items.COAL_BLOCK) ? COAL * 9 : 0;
	}

	public static void insert(ServerPlayer player, BlockPos pos, ItemStack stack) {
		ServerLevel level = player.serverLevel();
		BlockState state = level.getBlockState(pos);
		BooleanProperty slot = slot(stack);
		if (slot != null) {
			if (state.getValue(slot)) {
				say(player, "part_there");
				return;
			}
			level.setBlock(pos, state.setValue(slot, true), 3);
			stack.consume(1, player);
			level.playSound(null, pos, StoryInit.PART, SoundSource.BLOCKS, .8f, 1);
			report(player, pos);
			return;
		}
		Towers towers = Towers.of(level);
		Towers.Tower tower = towers.byDevice(pos);
		int worth = worth(stack);
		if (tower == null || worth == 0) {
			return;
		}
		int room = Towers.FULL - tower.fuel;
		// последний кусок можно досыпать, если влезает хотя бы половина: иначе бак никогда не был бы полон
		int count = Math.min(stack.getCount(), (room + worth / 2) / worth);
		boolean block = stack.is(Items.COAL_BLOCK);
		if (count == 0 && block && room >= COAL / 2) {
			count = 1;
		}
		if (count == 0) {
			say(player, "tank_full");
			return;
		}
		tower.fuel = Math.min(Towers.FULL, tower.fuel + worth * count);
		towers.setDirty();
		towers.show(level, tower);
		stack.consume(count, player);
		// блок больше бака: что не влезло, возвращается углём
		int rest = block && !player.hasInfiniteMaterials() ? (worth * count - room) / COAL : 0;
		if (rest > 0) {
			player.getInventory().placeItemBackInInventory(new ItemStack(Items.COAL, rest));
		}
		level.playSound(null, pos, StoryInit.COAL, SoundSource.BLOCKS, .9f, .8f);
		player.displayClientMessage(Component.translatable("message.slaviki_story.fuel", tower.charge()), true);
		Story.of(level).refuelled(player);
	}

	/** Shift и пустая рука: заглушить */
	public static void stop(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.serverLevel();
		Towers towers = Towers.of(level);
		Towers.Tower tower = towers.byDevice(pos);
		if (tower == null || !tower.running) {
			report(player, pos);
			return;
		}
		towers.stop(level, tower);
		level.playSound(null, pos, StoryInit.STOP, SoundSource.BLOCKS, 1, .7f);
		say(player, "stopped");
	}

	/** Ручка: завести */
	public static void crank(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.serverLevel();
		Towers towers = Towers.of(level);
		Towers.Tower tower = towers.byDevice(pos);
		if (tower == null) {
			return;
		}
		if (tower.engine()) {
			player.displayClientMessage(Component.translatable("message.slaviki_story.working", tower.charge()), true);
			return;
		}
		level.playSound(null, pos, StoryInit.CRANK, SoundSource.BLOCKS, 1, .8f);
		Noise.make(level, pos.getCenter(), player, 28);
		if (!missing(level.getBlockState(pos)).isEmpty() || tower.fuel <= 0) {
			report(player, pos);
			return;
		}
		towers.start(level, tower);
		ru.slaviki.horror.story.watch.NightWatch.of(level.getServer()).cranked(level, tower);
		level.playSound(null, pos, StoryInit.START, SoundSource.BLOCKS, 1.2f, .9f);
		say(player, "started");
		Story.of(level).started(player, tower);
	}

	/** Каких деталей не хватает */
	public static List<Item> missing(BlockState state) {
		List<Item> items = new ArrayList<>();
		if (state.getBlock() instanceof GeneratorBlock) {
			if (!state.getValue(GeneratorBlock.COIL)) {
				items.add(StoryInit.COIL);
			}
			if (!state.getValue(GeneratorBlock.LAMP)) {
				items.add(StoryInit.LAMP);
			}
			if (!state.getValue(GeneratorBlock.FUSE)) {
				items.add(StoryInit.FUSE);
			}
		}
		return items;
	}

	static Component needs(List<Item> missing) {
		MutableComponent list = Component.empty();
		for (int i = 0; i < missing.size(); i++) {
			list.append(i == 0 ? "" : ", ").append(missing.get(i).getDescription());
		}
		return Component.translatable("message.slaviki_story.missing", list);
	}

	/** Одной строкой: чего не хватает, чтобы завести */
	private static void report(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.serverLevel();
		Towers.Tower tower = Towers.of(level).byDevice(pos);
		List<Item> missing = missing(level.getBlockState(pos));
		boolean dry = tower == null || tower.fuel <= 0;
		Component text;
		if (missing.isEmpty()) {
			text = Component.translatable("message.slaviki_story." + (dry ? "no_fuel" : "ready"));
		} else {
			text = dry ? needs(missing).copy().append(". ").append(Component.translatable("message.slaviki_story.no_fuel")) : needs(missing);
		}
		player.displayClientMessage(text, true);
	}

	/** Генератор сломали: детали не пропадают */
	static void spill(ServerLevel level, BlockPos pos, BlockState state) {
		for (Item item : List.of(StoryInit.COIL, StoryInit.LAMP, StoryInit.FUSE)) {
			if (state.getValue(slot(new ItemStack(item)))) {
				Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, new ItemStack(item));
			}
		}
	}

	private static void say(ServerPlayer player, String key) {
		player.displayClientMessage(Component.translatable("message.slaviki_story." + key), true);
	}
}
