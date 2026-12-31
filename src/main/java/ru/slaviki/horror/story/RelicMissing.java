package ru.slaviki.horror.story;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;

/** Эту вещь ещё никто не нашёл: иначе вторая сторожка дала бы вторую книгу */
public record RelicMissing(String relic) implements LootItemCondition {
	public static final MapCodec<RelicMissing> CODEC = Codec.STRING.fieldOf("relic").xmap(RelicMissing::new, RelicMissing::relic);

	@Override
	public LootItemConditionType getType() {
		return StoryInit.RELIC;
	}

	@Override
	public boolean test(LootContext context) {
		return Story.of(context.getLevel()).relics().stream().noneMatch(found -> found.property.getName().equals(relic));
	}
}
