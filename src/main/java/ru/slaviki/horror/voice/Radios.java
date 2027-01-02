package ru.slaviki.horror.voice;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Рация как вещь: питание. Канал один на всех. Из рук и хотбара говорит и слышит, из рюкзака только глухо слышит. */
public final class Radios {
	public static final String ID = "slaviki_radio";
	private static final int CHANNELS = 8;

	/** Каналов больше нет, все на одном. Поле осталось, чтобы рации из старых миров читались; на связь оно не влияет. */
	public static final DataComponentType<Integer> CHANNEL = component("channel", DataComponentType.<Integer>builder()
			.persistent(Codec.intRange(1, CHANNELS)).networkSynchronized(ByteBufCodecs.VAR_INT));
	public static final DataComponentType<Boolean> ON = component("on", DataComponentType.<Boolean>builder().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));
	/** Старое поле заряда оставлено для загрузки прежних миров. */
	private static final DataComponentType<Integer> OLD_CHARGE = component("charge", DataComponentType.<Integer>builder()
			.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
	/** Идёт передача. В мир не сохраняется. */
	public static final DataComponentType<Boolean> LIVE = component("live", DataComponentType.<Boolean>builder().networkSynchronized(ByteBufCodecs.BOOL));

	public static final Item RADIO = Registry.register(BuiltInRegistries.ITEM, id("radio"),
			new RadioItem(new Item.Properties().component(CHANNEL, 1).component(ON, true)));

	public static final SoundEvent SWITCH_ON = sound("radio.on"), SWITCH_OFF = sound("radio.off"), KNOB = sound("radio.channel"),
			KEY_DOWN = sound("radio.key_down"), KEY_UP = sound("radio.key_up");

	private Radios() {
	}

	static void init() {
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(entries -> entries.accept(RADIO));
	}

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, path);
	}

	private static <T> DataComponentType<T> component(String name, DataComponentType.Builder<T> builder) {
		return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id(name), builder.build());
	}

	private static SoundEvent sound(String name) {
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id(name), SoundEvent.createVariableRangeEvent(id(name)));
	}

	public static boolean works(ItemStack radio) {
		return radio.is(RADIO) && radio.getOrDefault(ON, true) && ru.slaviki.horror.gear.Battery.works(radio);
	}

	/** Все рации под рукой: вторая рука, основная, остальной хотбар */
	public static List<ItemStack> belt(Player player) {
		List<ItemStack> out = new ArrayList<>();
		ItemStack worn = ru.slaviki.horror.wear.Belt.radio(player);
		add(out, worn);
		Inventory inventory = player.getInventory();
		add(out, player.getOffhandItem());
		add(out, inventory.getSelected());
		for (int i = 0; i < Inventory.getSelectionSize(); i++) {
			if (i != inventory.selected) {
				add(out, inventory.getItem(i));
			}
		}
		if (ru.slaviki.horror.two.CarRadio.on(player)) {
			out.add(new ItemStack(RADIO));      // рация машины: своя, если есть, остаётся первой
		}
		return out;
	}

	/** Рации в рюкзаке, вне хотбара */
	public static List<ItemStack> pack(Player player) {
		List<ItemStack> out = new ArrayList<>();
		Inventory inventory = player.getInventory();
		for (int i = Inventory.getSelectionSize(); i < inventory.items.size(); i++) {
			add(out, inventory.items.get(i));
		}
		return out;
	}

	private static void add(List<ItemStack> out, ItemStack stack) {
		if (stack.is(RADIO)) {
			out.add(stack);
		}
	}

	/** Рация, в которую человек будет говорить. null - нет рабочей. */
	public static ItemStack working(Player player) {
		return belt(player).stream().filter(Radios::works).findFirst().orElse(null);
	}

	public static boolean listens(Player player) {
		return on(belt(player)) || on(pack(player));
	}

	/** Рация под рукой, а не в рюкзаке */
	static boolean works(Player player) {
		return on(belt(player));
	}

	/** Слышит только из рюкзака, сквозь ткань */
	public static boolean muffled(Player player) {
		return !on(belt(player)) && on(pack(player));
	}

	private static boolean on(List<ItemStack> radios) {
		return radios.stream().anyMatch(Radios::works);
	}
}
