package ru.slaviki.horror.signal;

import java.util.Comparator;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.badge.Badges;

/** Обманка: стойка в вашей одежде с Лоскутом в руке. Ночью охоты он приходит к ней, а не к вам, один раз. */
public final class Decoy {
	private static final double NEAR = 40;

	private Decoy() {
	}

	static void init() {
		// событие раньше самой стойки: иначе ПКМ снял бы с неё куртку
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			ItemStack held = player.getItemInHand(hand);
			if (!(entity instanceof ArmorStand stand) || !held.is(Badges.SCRAP) || player.isSpectator() || stand.isMarker() || is(stand)) {
				return InteractionResult.PASS;
			}
			if (!dressed(stand)) {
				if (!level.isClientSide) {
					player.displayClientMessage(Component.translatable("hud.slavikihorror.decoy.bare"), true);
				}
				return InteractionResult.sidedSuccess(level.isClientSide);
			}
			if (!level.isClientSide) {
				// что стойка уже держала, не пропадает
				stand.spawnAtLocation(stand.getItemBySlot(EquipmentSlot.MAINHAND).copy());
				tie(stand, held.copyWithCount(1));
				held.consume(1, player);
				level.playSound(null, stand.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1, .8f);
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		});
	}

	/** Дать стойке руки и Лоскут. Руки у ванильной стойки включаются только через сохранение. */
	public static void tie(ArmorStand stand, ItemStack scrap) {
		CompoundTag tag = new CompoundTag();
		stand.addAdditionalSaveData(tag);
		tag.putBoolean("ShowArms", true);
		stand.readAdditionalSaveData(tag);
		stand.setItemSlot(EquipmentSlot.MAINHAND, scrap);
	}

	private static boolean dressed(ArmorStand stand) {
		return stand.hasItemInSlot(EquipmentSlot.CHEST) || stand.hasItemInSlot(EquipmentSlot.HEAD);
	}

	public static boolean is(ArmorStand stand) {
		return stand.isAlive() && stand.getItemBySlot(EquipmentSlot.MAINHAND).is(Badges.SCRAP) && dressed(stand);
	}

	/** Ближайшая обманка, null - нет */
	public static ArmorStand near(ServerLevel level, Vec3 at) {
		return level.getEntitiesOfClass(ArmorStand.class, new AABB(at, at).inflate(NEAR, 12, NEAR), Decoy::is).stream()
				.min(Comparator.comparingDouble(stand -> stand.distanceToSqr(at))).orElse(null);
	}

	/** Рвёт: одежда и Лоскут пропадают, сама стойка падает на землю */
	public static void tear(ServerLevel level, ArmorStand stand) {
		Vec3 at = stand.position().add(0, 1.2, 0);
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			ItemStack worn = stand.getItemBySlot(slot);
			if (!worn.isEmpty()) {
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, worn.copy()), at.x, at.y, at.z, 14, .25, .4, .25, .12);
				stand.setItemSlot(slot, ItemStack.EMPTY);
			}
		}
		level.playSound(null, stand.blockPosition(), SoundEvents.WOOL_BREAK, SoundSource.HOSTILE, 1.6f, .6f);
		level.playSound(null, stand.blockPosition(), SoundEvents.ARMOR_STAND_BREAK, SoundSource.HOSTILE, 1.4f, .7f);
		stand.spawnAtLocation(Items.ARMOR_STAND);
		stand.discard();
	}
}
