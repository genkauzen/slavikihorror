package ru.slaviki.horror.rail.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import ru.slaviki.horror.rail.CarKind;
import ru.slaviki.horror.rail.RailInit;

/** Читатель geo-моделей вагонов из assets/slaviki_rail/geo/*.txt (тот же формат, что у RideModel). */
public final class RailModel {
	public final ModelPart root;
	private final Map<String, ModelPart> parts = new HashMap<>();

	public RailModel(ModelPart root, CarKind kind) {
		this.root = root;
		for (String line : lines(kind)) {
			if (!line.startsWith("p ")) {
				continue;
			}
			String name = line.split(" ")[1];
			parts.put(name, root.getChild(name));
		}
	}

	public static ModelLayerLocation layerId(CarKind kind) {
		return new ModelLayerLocation(RailInit.id(kind.id), "main");
	}

	private static String[] lines(CarKind kind) {
		String path = "/assets/slaviki_rail/geo/" + kind.id + ".txt";
		try (InputStream in = RailModel.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new IllegalStateException("Нет модели " + path);
			}
			return new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n");
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static float num(String[] a, int i) {
		return Float.parseFloat(a[i]);
	}

	public static LayerDefinition layer(CarKind kind) {
		MeshDefinition mesh = new MeshDefinition();
		int size = 512;
		String name = null;
		PartPose pose = null;
		CubeListBuilder cubes = null;
		for (String raw : lines(kind)) {
			String line = raw.trim();
			if (line.isEmpty()) {
				continue;
			}
			String[] a = line.split(" ");
			if (a[0].equals("t")) {
				size = Integer.parseInt(a[1]);
			} else if (a[0].equals("p")) {
				if (name != null) {
					mesh.getRoot().addOrReplaceChild(name, cubes, pose);
				}
				name = a[1];
				pose = PartPose.offsetAndRotation(num(a, 2), num(a, 3), num(a, 4), num(a, 5), 0, 0);
				cubes = CubeListBuilder.create();
			} else if (a[0].equals("c") && cubes != null) {
				cubes.texOffs(Integer.parseInt(a[1]), Integer.parseInt(a[2]))
						.addBox(num(a, 3), num(a, 4), num(a, 5), num(a, 6), num(a, 7), num(a, 8));
			}
		}
		if (name != null) {
			mesh.getRoot().addOrReplaceChild(name, cubes, pose);
		}
		return LayerDefinition.create(mesh, size, size);
	}

	public ModelPart part(String name) {
		return parts.get(name);
	}

	public void resetPose() {
		for (ModelPart part : parts.values()) {
			part.resetPose();
			part.visible = true;
		}
	}

	public void render(PoseStack pose, VertexConsumer buffer, int light, int overlay) {
		root.render(pose, buffer, light, overlay);
	}
}
