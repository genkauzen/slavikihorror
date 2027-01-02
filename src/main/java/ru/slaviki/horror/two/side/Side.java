package ru.slaviki.horror.two.side;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.two.Mission;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.Spots;

/**
 * Побочное дело: открывается, когда кто-то подошёл к его месту. Здесь всё общее, в самом деле только его сцена.
 * Листки - обычные книги с переводимым текстом: список листов главы живёт в ядре и побочным не нужен.
 */
abstract class Side extends Mission {
	final Place home;

	Side(String id, Place home, String... steps) {
		super(id, 0, steps);
		this.home = home;
	}

	@Override
	protected boolean offered(Scene s) {
		return !s.near(home, 60).isEmpty();
	}

	/** Стрелка ведёт на первую точку шага, а если их нет - в посёлок */
	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		Map<String, BlockPos> spots = spots(s, step);
		return spots.isEmpty() ? center() : spots.values().iterator().next();
	}

	@Override
	protected void tick(Scene s, String step) {
	}

	BlockPos center() {
		return new BlockPos(home.x, 64, home.z);
	}

	/** Имя и место парами */
	static Map<String, BlockPos> points(Object... pairs) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		for (int i = 0; i < pairs.length; i += 2) {
			all.put((String) pairs[i], (BlockPos) pairs[i + 1]);
		}
		return all;
	}

	BlockPos mark(String kind, String mark) {
		return Spots.mark(home, kind, mark);
	}

	BlockPos local(String kind, int x, int y, int z) {
		return Spots.local(home, kind, x, y, z);
	}

	/** Место на земле: запоминается при первой загрузке, до неё высота примерная */
	static BlockPos floor(Scene s, String key, int x, int z) {
		var data = s.data();
		if (data.contains(key)) {
			return NbtUtils.readBlockPos(data, key).orElseThrow();
		}
		BlockPos guess = new BlockPos(x, 72, z);
		if (!ru.slaviki.horror.park.Atlas.live(s.level, guess)) {
			return guess;
		}
		BlockPos pos = s.ground(x, z);
		data.put(key, NbtUtils.writeBlockPos(pos));
		return pos;
	}

	static ItemStack item(String id, int count) {
		return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)), count);
	}

	static ItemStack note(String key, Object... args) {
		ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
		stack.set(DataComponents.ITEM_NAME, Component.translatable("two.note." + key));
		stack.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("…"), "", 0,
				List.of(Filterable.passThrough((Component) Component.translatable("two.note." + key + ".text", args))), true));
		return stack;
	}

	/** Каждому: одежда и памятные вещи не делятся */
	static void all(Scene s, String... ids) {
		for (ServerPlayer player : s.crew) {
			for (String id : ids) {
				s.give(player, item(id, 1));
			}
		}
	}

	/** Одному из тех, кто здесь */
	static void one(Scene s, ItemStack stack) {
		if (!s.crew.isEmpty()) {
			s.give(s.crew.getFirst(), stack);
		}
	}

	static void puff(Scene s, ParticleOptions what, BlockPos pos, int count, double spread) {
		s.level.sendParticles(what, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, count, spread, spread, spread, .02);
	}
}
