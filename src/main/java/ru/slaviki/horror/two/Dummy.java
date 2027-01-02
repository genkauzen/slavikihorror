package ru.slaviki.horror.two;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Rotations;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Тулуп. Сидит, стоит или едет, но внутри никого. Почти всегда. */
public final class Dummy {
	public static final String TAG = "slaviki_two";
	private static final int SHEEP = 0x6E5A41, TROUSERS = 0x3A3D42, FELT = 0x55524C;

	private Dummy() {
	}

	private static ItemStack dyed(Item item, int color) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.DYED_COLOR, new DyedItemColor(color, false));
		return stack;
	}

	/** kind отличает тулупы друг от друга; at - ноги стоящего или сиденье сидящего */
	public static ArmorStand put(ServerLevel level, String kind, Vec3 at, float yaw, boolean sits) {
		ArmorStand stand = new ArmorStand(level, at.x, sits ? at.y - .72 : at.y, at.z);
		stand.setYRot(yaw);
		stand.setYBodyRot(yaw);
		stand.setNoGravity(true);
		stand.setNoBasePlate(true);
		stand.setShowArms(true);
		stand.setInvulnerable(true);
		stand.setSilent(true);
		stand.addTag(TAG);
		stand.addTag(TAG + "." + kind);
		stand.setItemSlot(EquipmentSlot.CHEST, dyed(Items.LEATHER_CHESTPLATE, SHEEP));
		stand.setItemSlot(EquipmentSlot.LEGS, dyed(Items.LEATHER_LEGGINGS, TROUSERS));
		stand.setItemSlot(EquipmentSlot.FEET, dyed(Items.LEATHER_BOOTS, FELT));
		// шапка сползла: головы под ней нет
		stand.setItemSlot(EquipmentSlot.HEAD, dyed(Items.LEATHER_HELMET, TROUSERS));
		stand.setHeadPose(new Rotations(sits ? 28 : 12, 0, 4));
		if (sits) {
			stand.setLeftLegPose(new Rotations(-88, -6, 0));
			stand.setRightLegPose(new Rotations(-86, 8, 0));
			stand.setLeftArmPose(new Rotations(-52, 12, 0));
			stand.setRightArmPose(new Rotations(-58, -10, 0));
		} else {
			stand.setLeftArmPose(new Rotations(-6, 0, -6));
			stand.setRightArmPose(new Rotations(-8, 0, 7));
		}
		level.addFreshEntity(stand);
		return stand;
	}

	public static List<ArmorStand> all(ServerLevel level, String kind, BlockPos near, double radius) {
		return level.getEntitiesOfClass(ArmorStand.class, new AABB(near).inflate(radius), stand -> stand.getTags().contains(TAG + "." + kind));
	}

	public static void remove(ServerLevel level, String kind, BlockPos near, double radius) {
		all(level, kind, near, radius).forEach(ArmorStand::discard);
	}
}
