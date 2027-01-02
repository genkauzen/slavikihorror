package ru.slaviki.horror.two;

import java.util.List;

import com.mojang.math.Transformation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Вещи сцены, которые нельзя ни взять, ни сломать. В мир не сохраняются: после перезапуска дело расставляет их заново */
public final class Props {
	private Props() {
	}

	/** Блок любого размера: угол и размер в блоках от точки at */
	public static Display.BlockDisplay block(ServerLevel level, String kind, BlockState state, Vec3 at, Vector3f corner, Vector3f size, boolean bright) {
		Display.BlockDisplay prop = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, level) {
			@Override
			public boolean shouldBeSaved() {
				return false;
			}
		};
		prop.setBlockState(state);
		ready(prop, kind, at, new Transformation(corner, null, size, null), bright);
		level.addFreshEntity(prop);
		return prop;
	}

	/** Предмет на стене: yaw - куда он смотрит */
	public static Display.ItemDisplay item(ServerLevel level, String kind, ItemStack stack, Vec3 at, float yaw, float size) {
		Display.ItemDisplay prop = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level) {
			@Override
			public boolean shouldBeSaved() {
				return false;
			}
		};
		prop.setItemStack(stack);
		prop.setItemTransform(ItemDisplayContext.FIXED);
		ready(prop, kind, at, new Transformation(new Vector3f(), new Quaternionf().rotationY((float) Math.toRadians(180 - yaw)), new Vector3f(size), null), false);
		level.addFreshEntity(prop);
		return prop;
	}

	private static void ready(Display prop, String kind, Vec3 at, Transformation look, boolean bright) {
		prop.setPos(at);
		prop.setTransformation(look);
		prop.addTag(Dummy.TAG + "." + kind);
		if (bright) {
			prop.setBrightnessOverride(new Brightness(15, 15));
		}
	}

	public static List<Display> all(ServerLevel level, String kind, BlockPos near, double radius) {
		return level.getEntitiesOfClass(Display.class, new AABB(near).inflate(radius), prop -> prop.getTags().contains(Dummy.TAG + "." + kind));
	}

	public static void remove(ServerLevel level, String kind, BlockPos near, double radius) {
		all(level, kind, near, radius).forEach(Display::discard);
	}
}
