package ru.slaviki.horror.ride.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.util.Mth;
import ru.slaviki.horror.ride.Vehicle;
import ru.slaviki.horror.ride.Vehicles.Kind;

/** Кубы и развёртка лежат в assets/slaviki_ride/geo: их вместе с текстурами пишет blender/ride_art.py. Вперёд +Z, вверх +Y. */
final class RideModel extends EntityModel<Vehicle> {
	private record Piece(String name, ModelPart part, float radius) {}

	final ModelPart root;
	private final Kind kind;
	private final List<Piece> wheels = new ArrayList<>(), shoes = new ArrayList<>();
	private float partial;

	RideModel(ModelPart root, Kind kind) {
		this.root = root;
		this.kind = kind;
		for (String line : lines(kind)) {
			if (!line.startsWith("p ")) continue;
			String[] a = line.split(" ");
			float radius = Float.parseFloat(a[6]);
			if (radius > 0) wheels.add(new Piece(a[1], root.getChild(a[1]), radius));
			else if (a[1].startsWith("shoe")) shoes.add(new Piece(a[1], root.getChild(a[1]), 0));
		}
	}

	private static String[] lines(Kind k) {
		try (InputStream in = RideModel.class.getResourceAsStream("/assets/slaviki_ride/geo/" + k.id + ".txt")) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n");
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static float num(String[] a, int i) {
		return Float.parseFloat(a[i]);
	}

	static LayerDefinition layer(Kind k) {
		var mesh = new MeshDefinition();
		int size = 256;
		String name = null;
		PartPose pose = null;
		CubeListBuilder cubes = null;
		for (String line : lines(k)) {
			String[] a = line.split(" ");
			if (a[0].equals("t")) size = Integer.parseInt(a[1]);
			else if (a[0].equals("p")) {
				if (name != null) mesh.getRoot().addOrReplaceChild(name, cubes, pose);
				name = a[1];
				pose = PartPose.offsetAndRotation(num(a, 2), num(a, 3), num(a, 4), num(a, 5), 0, 0);
				cubes = CubeListBuilder.create();
			} else if (a[0].equals("c")) {
				cubes.texOffs(Integer.parseInt(a[1]), Integer.parseInt(a[2]))
						.addBox(num(a, 3), num(a, 4), num(a, 5), num(a, 6), num(a, 7), num(a, 8));
			}
		}
		mesh.getRoot().addOrReplaceChild(name, cubes, pose);
		return LayerDefinition.create(mesh, size, size);
	}

	void partial(float value) {
		partial = value;
	}

	@Override
	public void setupAnim(Vehicle v, float limb, float amount, float age, float head, float pitch) {
		if (kind == Kind.SLED) {
			root.getChild("tree").visible = v.load() < 0;
			for (int i = 0; i < 8; i++) root.getChild("load" + i).visible = i < v.load();
			return;
		}
		for (int i = 0; i < 3; i++) root.getChild("part" + i).visible = !v.missing(i);
		root.getChild("shield").visible = !v.missing(4);
		if (kind.cab()) {
			root.getChild("rod").visible = !v.missing(5);
			for (int i = 0; i < kind.seats; i++)
				root.getChild("door" + i).yRot = (i % 2 == 0 ? 1 : -1) * v.door(i, partial);
		} else root.getChild("ski1").visible = !v.missing(5);
		// у кабины капот на петлях у лобового стекла, у снегохода - у фары: ремень остаётся на моторе
		float lid = v.lid(partial);
		root.getChild("hood").xRot = lid * (kind.cab() ? -1.15f : 1.9f);
		if (!kind.cab()) root.getChild("part2").y = root.getChild("part2").getInitialPose().y - 1.9f * Math.min(1, lid * 3);
		float power = v.ignition() ? 1 : 0;
		// стрелки идут слева направо для того, кто сидит за рулём
		root.getChild("dial0").zRot = -2.2f + power * v.kmh * .047f;
		root.getChild("dial1").zRot = -1.6f + power * v.fuel() * .08f;
		var bar = root.getChild("bar");
		float travel = Mth.lerp(partial, v.oDistance, v.distance) * 16;
		if (kind.cab()) {
			bar.zRot = v.steer * 1.25f;
			for (int s : new int[]{-1, 1}) root.getChild("wiper" + s).zRot = v.engine() ? Mth.sin(age * .22f) * .75f : .9f;
		} else {
			bar.yRot = -v.steer * .46f;
			for (int s : new int[]{-1, 1}) root.getChild("ski" + s).yRot = bar.yRot;
		}
		if (kind == Kind.PLOW) {
			root.getChild("blade").y = Mth.lerp(partial, v.oBlade, v.blade);
			root.getChild("beacon").yRot = v.engine() ? age * .5f : 0;
		}
		for (var shoe : shoes) shoe.part.z = shoe.part.getInitialPose().z + Mth.positiveModulo(-travel, 4);
		for (var wheel : wheels) wheel.part.xRot = travel / wheel.radius;
	}

	@Override
	public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int color) {
		root.render(pose, buffer, light, overlay, color);
	}
}
