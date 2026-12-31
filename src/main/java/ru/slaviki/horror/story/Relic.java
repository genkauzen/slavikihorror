package ru.slaviki.horror.story;

import java.util.Locale;

import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** Три вещи, которые его держат */
public enum Relic {
	/** книга регистрации из сторожки */
	LEDGER,
	/** колокольчик с парадной двери замка */
	BELL,
	/** горсть земли из саркофага на поляне */
	SOIL;

	/** Лежит ли вещь в углублении плиты */
	public final BooleanProperty property = BooleanProperty.create(name().toLowerCase(Locale.ROOT));

	public Item item() {
		return switch (this) {
			case LEDGER -> StoryInit.LEDGER;
			case BELL -> StoryInit.DOOR_BELL_ITEM;
			case SOIL -> StoryInit.SOIL;
		};
	}

	/** null - обычный предмет */
	public static Relic of(Item item) {
		for (Relic relic : values()) {
			if (relic.item() == item) {
				return relic;
			}
		}
		return null;
	}
}
