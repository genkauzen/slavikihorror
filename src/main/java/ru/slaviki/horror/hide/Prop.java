package ru.slaviki.horror.hide;

import com.mojang.math.Transformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Декорация исчезает и при выгрузке чанка. */
public final class Prop extends Display.BlockDisplay {
	public Prop(ServerLevel level, BlockState state, Vec3 pos, float x, float y, float z) {
		super(EntityType.BLOCK_DISPLAY, level);
		setBlockState(state);
		setTransformation(new Transformation(null, null, new Vector3f(x, y, z), null));
		setPos(pos);
		level.addFreshEntity(this);
	}

	@Override public boolean shouldBeSaved() { return false; }
}
