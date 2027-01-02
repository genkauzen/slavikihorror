package ru.slaviki.horror.gear;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Луч видно издалека. Выключи фонарик, и он тебя потеряет. */
public final class Flashlight extends PoweredItem {
	public static final int CAPACITY = 3 * Things.DAY;
	public static final DataComponentType<Boolean> ON = Things.component("on", Codec.BOOL, ByteBufCodecs.BOOL);
	public static final Item ITEM = Things.item("flashlight", new Flashlight(new Properties().component(ON, false)));

	private Flashlight(Properties properties) {
		super(CAPACITY, properties);
	}

	static void init() {
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> tab.accept(ITEM));
	}

	/** Горит ли этот предмет */
	public static boolean on(ItemStack stack) {
		return stack.is(ITEM) && stack.getOrDefault(ON, false) && Battery.works(stack);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		if (Battery.refillFromOtherHand(player, hand)) {
			return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
		}
		ItemStack stack = player.getItemInHand(hand);
		toggle(stack, player);
		return InteractionResultHolder.consume(stack);
	}

	public static void toggle(ItemStack stack, Player player) {
		Level level = player.level();
		if (!Battery.works(stack)) {
			if (!level.isClientSide) {
				empty(stack, player);
			}
			return;
		}
		if (!level.isClientSide) {
			boolean lit = !on(stack);
			stack.set(ON, lit);
			level.playSound(null, player, SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, .35f, lit ? 1.7f : 1.45f);
		}
	}

	@Override
	public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
		if (entity instanceof ServerPlayer player && level.getGameTime() % 20 == 0
				&& stack.getOrDefault(ON, false) && !player.hasInfiniteMaterials() && !Battery.drain(stack, 20)) {
			empty(stack, player);
		}
	}

	private static void empty(ItemStack stack, Player player) {
		stack.set(ON, false);
		player.level().playSound(null, player, SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, .35f, .7f);
		player.displayClientMessage(Component.translatable("message.slaviki_gear.flashlight_empty"), true);
	}

	/** Щёлкнул - рука не прячет и не достаёт его заново */
	@Override
	public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack before, ItemStack after) {
		return false;
	}
}
