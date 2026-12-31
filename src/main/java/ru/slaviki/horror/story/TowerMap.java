package ru.slaviki.horror.story;

import java.util.List;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.story.build.PlacePiece;

/** Обычная ванильная карта, но из бочки на вышке: на ней уже намечена местность и отмечены все вышки группы. Дальше рисуется сама, пока её несут. */
public final class TowerMap extends LootItemConditionalFunction {
	public static final MapCodec<TowerMap> CODEC = RecordCodecBuilder.mapCodec(i -> commonFields(i).apply(i, TowerMap::new));
	/** 512 на 512 блоков, а если группа шире - вдвое больше */
	private static final byte SCALE = 2;
	private static final int FITS = 240;

	private TowerMap(List<LootItemCondition> conditions) {
		super(conditions);
	}

	@Override
	public LootItemFunctionType<TowerMap> getType() {
		return StoryInit.TOWER_MAP;
	}

	@Override
	protected ItemStack run(ItemStack stack, LootContext context) {
		Vec3 at = context.getParamOrNull(LootContextParams.ORIGIN);
		return at == null ? stack : draw(context.getLevel(), Sites.group(context.getLevel(), BlockPos.containing(at), Sites.TOWERS).stream().map(TowerMap::origin).toList(), stack);
	}

	private static BlockPos origin(PlacePiece piece) {
		return piece.origin;
	}

	/** Нет вышек - остаётся то, что лежало в таблице: чистая карта */
	public static ItemStack draw(ServerLevel level, List<BlockPos> towers, ItemStack blank) {
		if (towers.isEmpty()) {
			return blank;
		}
		int x = (int) towers.stream().mapToInt(BlockPos::getX).average().orElse(0), z = (int) towers.stream().mapToInt(BlockPos::getZ).average().orElse(0);
		int reach = towers.stream().mapToInt(at -> Math.max(Math.abs(at.getX() - x), Math.abs(at.getZ() - z))).max().orElse(0);
		byte scale = (byte) (reach > FITS ? SCALE + 1 : SCALE);
		ItemStack map = MapItem.create(level, x, z, scale, true, true);
		// карты в игре лежат по сетке, а эта - вокруг вышек: иначе одна из них окажется за краем
		level.setMapData(map.get(DataComponents.MAP_ID), exact(level, x, z, scale));
		MapItem.renderBiomePreviewMap(level, map);
		Holder<MapDecorationType> mark = StoryInit.TOWER_MARK;
		for (int i = 0; i < towers.size(); i++) {
			MapItemSavedData.addTargetDecoration(map, towers.get(i), "tower" + i, mark);
		}
		map.set(DataComponents.ITEM_NAME, Component.translatable("item.slaviki_story.tower_map"));
		return map;
	}

	private static MapItemSavedData exact(ServerLevel level, int x, int z, byte scale) {
		CompoundTag tag = new CompoundTag();
		tag.putString("dimension", level.dimension().location().toString());
		tag.putInt("xCenter", x);
		tag.putInt("zCenter", z);
		tag.putByte("scale", scale);
		tag.putBoolean("trackingPosition", true);
		tag.putBoolean("unlimitedTracking", true);
		return MapItemSavedData.load(tag, level.registryAccess());
	}
}
