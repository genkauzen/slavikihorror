package ru.slaviki.horror.gear;

import java.util.Map;
import java.util.WeakHashMap;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.tags.BlockTags;
import ru.slaviki.horror.api.Noise;

/** Снегоступы: шагом следов на снегу нет, и по ним не придут. Цена - медленнее и слышнее. Бегом следы остаются. */
public final class Snowshoes {
	private static final double SLOWER = -.12, LOUD = 19, STRIDE = 1.5;
	public static final Item ITEM = Things.item("snowshoes", new WornItem(EquipmentSlot.FEET, new Item.Properties().attributes(ItemAttributeModifiers.builder()
			.add(Attributes.MOVEMENT_SPEED, new AttributeModifier(Things.id("snowshoes"), SLOWER, AttributeModifier.Operation.ADD_MULTIPLIED_BASE), EquipmentSlotGroup.FEET).build())));

	private static final class Walk {
		Vec3 last;
		double gone;
	}

	private static final Map<ServerPlayer, Walk> WALKS = new WeakHashMap<>();

	private Snowshoes() {
	}

	static void init() {
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> tab.accept(ITEM));
	}

	public static boolean on(LivingEntity who) {
		return who.getItemBySlot(EquipmentSlot.FEET).is(ITEM);
	}

	/** Идёт, не оставляя следов */
	public static boolean traceless(LivingEntity who) {
		return on(who) && !who.isSprinting();
	}

	/** Скрип ремней по снегу. Крадучись его нет */
	static void tick(ServerPlayer player) {
		if (!on(player)) {
			WALKS.remove(player);
			return;
		}
		Walk walk = WALKS.computeIfAbsent(player, p -> new Walk());
		Vec3 at = player.position(), from = walk.last;
		walk.last = at;
		if (from == null || !player.onGround() || player.isShiftKeyDown() || player.isSpectator() || !snow(player)) {
			return;
		}
		double step = at.subtract(from).horizontalDistance();
		walk.gone += step > 3 ? 0 : step;
		if (walk.gone > STRIDE) {
			walk.gone = 0;
			player.level().playSound(null, player, SoundEvents.SNOW_STEP, SoundSource.PLAYERS, .45f, .55f + player.getRandom().nextFloat() * .1f);
			Noise.make(player.serverLevel(), at, player, LOUD);
		}
	}

	private static boolean snow(ServerPlayer player) {
		BlockState here = player.getBlockStateOn(), feet = player.getInBlockState();
		return here.is(BlockTags.SNOW) || feet.is(BlockTags.SNOW);
	}
}
