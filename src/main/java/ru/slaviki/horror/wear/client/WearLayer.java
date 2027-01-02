package ru.slaviki.horror.wear.client;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import ru.slaviki.horror.gear.HeadCamItem;
import ru.slaviki.horror.gear.Flashlight;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.voice.Radios;
import ru.slaviki.horror.gear.client.TapeBody;
import ru.slaviki.horror.night.Cold;
import ru.slaviki.horror.wear.*;

public final class WearLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
	private enum Bone { HEAD, BODY, LEFT, RIGHT, LEG_L, LEG_R, POM, TAIL, EAR_L, EAR_R }
	private record Piece(Bone bone, ModelPart.Cube cube, int color, boolean lit) {}
	private static final RenderType WOOL = RenderType.entityCutoutNoCull(WearInit.id("textures/entity/wool.png"));
	private static final Map<String, List<Piece>> MODELS = new HashMap<>();

	WearLayer(PlayerRenderer renderer) {
		super(renderer);
	}

	private static List<Piece> model(ItemStack stack) {
		String name = stack.getItem() instanceof Clothing item ? item.name : stack.getItem() instanceof HeadCamItem ? "camera" : "";
		return pattern(name);
	}

	private static List<Piece> pattern(String name) {
		return MODELS.computeIfAbsent(name, key -> new Pattern().sew(key));
	}

	@Override
	public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
			float step, float speed, float partial, float age, float yaw, float pitch) {
		if (player.isInvisible() || player.isSpectator()) return;
		var m = getParentModel();
		for (ItemStack stack : Wear.items(player)) {
			if (stack.isEmpty()) continue;
			if (stack.is(WearInit.BELT_RIG)) {
				var radio = Belt.get(stack, 0);
				if (radio.is(Radios.RADIO)) {
					extra("radio", m.body, pose, buffers, light, player);
					boolean live = radio.getOrDefault(Radios.LIVE, false);
					if (Radios.works(radio) && (!live || player.tickCount % 8 < 4))
						extra(live ? "live" : "on", m.body, pose, buffers, light, player);
				}
				var tool = Belt.get(stack, 1);
				if (!tool.isEmpty()) extra(tool.is(Flashlight.ITEM) ? Flashlight.on(tool) ? "lit" : "lamp" : "whistle", m.body, pose, buffers, light, player);
				var spare = Belt.get(stack, 2);
				if (!spare.isEmpty()) extra(Battery.isBattery(spare) ? "battery" : spare.has(net.minecraft.core.component.DataComponents.FOOD)
						? "food" : "thermos", m.body, pose, buffers, light, player);
			}
			if (Clothing.patched(stack)) {
				if (stack.is(WearInit.OLD_BOOTS)) {
					extra("boot_patch", m.leftLeg, pose, buffers, light, player);
					extra("boot_patch_r", m.rightLeg, pose, buffers, light, player);
				}
				if (stack.is(WearInit.OLD_HAT) && !TapeBody.drawing()) extra("hat_patch", m.head, pose, buffers, light, player);
				if (stack.is(WearInit.OLD_JACKET)) extra("coat_patch", m.body, pose, buffers, light, player);
			}
			for (Piece part : model(stack)) {
				ModelPart bone = switch (part.bone) {
					case LEFT -> m.leftArm;
					case RIGHT -> m.rightArm;
					case LEG_L -> m.leftLeg;
					case LEG_R -> m.rightLeg;
					case BODY, TAIL -> m.body;
					default -> m.head;
				};
				if (!bone.visible || (bone == m.head && TapeBody.drawing())) continue;
				draw(pose, buffers, light, player, part, bone, age, Mth.sin(step * .67f) * speed);
			}
		}
	}

	private static void extra(String name, ModelPart bone, PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player) {
		if (bone.visible) for (var part : pattern(name)) draw(pose, buffers, light, player, part, bone, 0, 0);
	}

	public static void hand(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, ModelPart arm, boolean left) {
		if (player.isInvisible() || player.isSpectator()) return;
		for (ItemStack stack : Wear.items(player)) {
			if (stack.isEmpty()) continue;
			for (Piece part : model(stack)) {
				if (part.bone == (left ? Bone.LEFT : Bone.RIGHT)) draw(pose, buffers, light, player, part, arm, 0, 0);
			}
		}
	}

	private static void draw(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
			Piece part, ModelPart bone, float age, float swing) {
		pose.pushPose();
		bone.translateAndRotate(pose);
		switch (part.bone) {
			case POM -> {
				pose.translate(.29, -.65, .04);
				pose.mulPose(Axis.ZP.rotation(swing * .65f));
			}
			case TAIL -> {
				pose.translate(.12, .04, .18);
				pose.mulPose(Axis.XP.rotation(.35f + .19f * Mth.sin(age * .17f) + Math.abs(swing) * .72f));
				pose.mulPose(Axis.ZP.rotation(.14f + swing * .3f));
			}
			case EAR_L, EAR_R -> {
				int side = part.bone == Bone.EAR_L ? 1 : -1;
				pose.translate(side * .31, -.29, 0);
				if (!Cold.bitter(player.level(), player.blockPosition())) pose.mulPose(Axis.ZP.rotation(-side * 3.02f));
			}
			case LEFT, RIGHT -> {
				if (player.getSkin().model() == PlayerSkin.Model.SLIM) pose.scale(.82f, 1, 1);
				pose.translate((part.bone == Bone.LEFT ? 1 : -1) / 16f, 0, 0);
			}
			default -> {}
		}
		part.cube.compile(pose.last(), buffers.getBuffer(WOOL), part.lit ? LightTexture.FULL_BRIGHT : light,
				OverlayTexture.NO_OVERLAY, part.color);
		pose.popPose();
	}

	private static final class Pattern {
		private static final int SNOW = 0xfff7ec, RED = 0xbc3040, BLUE = 0x73bad7, DARK = 0x342e31,
				GOLD = 0xf6c16c, LEATHER = 0x764e3a, FUR = 0xdcc6a3, GREY = 0x797980, PINE = 0x506651;
		private final List<Piece> pieces = new ArrayList<>();
		private Bone bone = Bone.HEAD;

		// Координаты от середины кости, в пикселях скина.
		private void box(int color, float x, float y, float z, float w, float h, float d) {
			pieces.add(new Piece(bone, new ModelPart.Cube(0, 0, x - w / 2, y, z - d / 2, w, h, d,
					0, 0, 0, false, 64, 64, EnumSet.allOf(Direction.class)), color | 0xff000000, color < 0));
		}

		private void lamp(int color, float x, float y, float z) {
			box(0xff000000 | color, x, y, z, 1, 1.3f, 1);
		}

		private List<Piece> sew(String name) {
			int dye = switch (name.substring(0, Math.max(0, name.indexOf('_')))) {
				case "green" -> 0x47826c;
				case "blue" -> 0x5275a3;
				case "white" -> SNOW;
				case "yellow" -> 0xe3a647;
				case "purple" -> 0x946c99;
				default -> RED;
			};
			switch (name) {
				case "camera" -> {
					box(DARK, 0,-6,0, 10.6f,1.3f,10.6f);
					box(0x47494b, 0,-7,-5.9f, 4,2.8f,2);
					box(DARK, .5f,-6.8f,-7, 2,2,1);
					box(0x6298ac, .5f,-6.3f,-7.6f, 1,1,.3f);
					box(RED, -1.4f,-6.3f,-7, .65f,.65f,.5f);
				}
				case "santa_hat" -> {
					box(SNOW, 0,-8,0, 10,2,10);
					box(RED, 0,-10,0, 9.5f,2,9.5f);
					box(RED, 1,-11.5f,.4f, 7,1.5f,7);
					box(RED, 3,-12,.5f, 5,2,4);
					bone = Bone.POM;
					box(RED, .7f,-1,0, 2,2.5f,2);
					box(SNOW, 1.2f,1,0, 3,3,3);
				}
				case "kokoshnik" -> {
					box(SNOW, 0,-7.6f,0, 9.8f,1.6f,9.8f);
					for (int i = -5; i <= 5; i++) {
						float top = -13 + .16f * i * i;
						box(BLUE, i,top,-2, 1,-7-top,2);
						box(SNOW, i,top,-3, 1,1,.6f);
						if (i % 2 == 0) box(GOLD, i,top+1.6f,-3, .75f,.8f,.6f);
					}
				}
				case "ushanka" -> {
					box(0x68564a, 0,-9.5f,0, 9.6f,4.5f,9.6f);
					box(FUR, 0,-8.5f,-5, 8,3,1.5f);
					box(RED, 0,-8,-5.9f, 1.6f,1.6f,.5f);
					for (int s : new int[]{-1,1}) {
						bone = s < 0 ? Bone.EAR_R : Bone.EAR_L;
						box(LEATHER, 0,-.5f,0, 1.6f,4.5f,5);
						box(FUR, 0,3,0, 1.7f,1,5.1f);
						box(DARK, 0,4,0, .35f,2,.4f);
					}
				}
				case "antlers" -> {
					box(LEATHER, 0,-8.9f,0, 9,1,2);
					for (int s : new int[]{-1,1}) {
						box(LEATHER, s*4,-12,0, 1,4,1);
						box(LEATHER, s*5,-12,0, 5,1,1);
						box(LEATHER, s*7,-15,0, 1,3,1);
						box(LEATHER, s*3,-14,0, 1,2,1);
						lamp(0xf65448, s*7,-15.7f,0);
						lamp(0x64ebbb, s*3,-14.7f,0);
						lamp(GOLD, s*5,-12,-.7f);
					}
				}
				case "beard" -> {
					box(SNOW, 0,-2,-4.9f, 8,3,1.5f);
					box(0xddd7cc, 0,1,-4.6f, 6,2,1.6f);
					box(SNOW, 0,2,-4.8f, 4,2,1.6f);
					for (int s : new int[]{-1,1}) box(SNOW, s*2,-2.7f,-5.8f, 3,1.5f,1);
				}
				case "aviators", "ski_mask", "wolf_mask", "hare_mask" -> face(name);
				case "santa_coat", "snow_coat", "sheepskin", "warm_suit", "old_jacket" -> coat(name);
				case "santa_mittens", "mittens" -> {
					for (int s : new int[]{-1,1}) {
						bone = s < 0 ? Bone.RIGHT : Bone.LEFT;
						int wool = name.equals("mittens") ? 0x397784 : RED;
						box(wool, 0,6,0, 5,4.7f,5);
						box(wool, -s*2.4f,7,-1, 1,2,2);
						box(SNOW, 0,5.5f,0, 5.4f,1.5f,5.4f);
						box(SNOW, s*2.55f,8,0, .3f,1,1);
						if (name.equals("mittens")) box(RED, 0,-1, -2.7f, .4f,7,.4f);
					}
					bone = Bone.BODY;
					if (name.equals("mittens")) box(RED, 0,1,2.7f, 12,.4f,.4f);
				}
				case "felt_boots", "old_boots" -> {
					for (int s : new int[]{-1,1}) {
						bone = s < 0 ? Bone.LEG_R : Bone.LEG_L;
						box(0x998776, s*.25f,5,0, 4.8f,7,5);
						box(FUR, s*.25f,5,0, 5,1.3f,5.3f);
						box(0x998776, s*.25f,9,-2, 4.9f,3,4);
						box(DARK, s*.25f,11.6f,-.75f, 5,.7f,6.6f);
					}
				}
				case "backpack", "rucksack", "sack" -> bag(name.equals("sack"), name.equals("rucksack"));
				case "old_hat" -> {
					box(0x59493f, 0,-9.5f,0, 9.6f,4.5f,9.6f);
					box(0x83766a, 0,-8.5f,-5, 8,3,1.5f);
					for (int s : new int[]{-1,1}) box(0x59493f, s*4,-7,0, 1,2,6);
				}
				case "belt_rig" -> {
					bone = Bone.BODY;
					box(LEATHER, 0,8,0, 10,1.5f,6);
					box(GOLD, 0,8,-3.2f, 1.6f,1.5f,.5f);
				}
				case "radio" -> {
					box(DARK, 3.4f,6.4f,-3.5f, 2.5f,4.5f,1.6f);
					box(DARK, 4,3.8f,-3.5f, .45f,3,.5f);
					for (int i = 0; i < 3; i++) box(GREY,3.4f,8+i*.55f,-4.34f,1.7f,.2f,.14f);
				}
				case "on", "live" -> box(name.equals("on") ? 0xff83ef83 : 0xffff532f, 2.9f,6.8f,-4.36f,.7f,.65f,.22f);
				case "lamp", "lit" -> {
					box(DARK,-3.5f,6,-3.6f,1.4f,4.5f,1.4f);
					box(GREY,-3.5f,6,-3.6f,2,1.5f,2);
					box(name.equals("lit") ? 0xffffedb1 : 0x8fb1b6,-3.5f,5.7f,-3.6f,1.6f,.3f,1.6f);
				}
				case "whistle" -> box(GOLD,-3.5f,8,-3.6f,1.5f,1.8f,1);
				case "food" -> box(0x926443,-1.7f,8,-3.5f,1.6f,2.6f,1.2f);
				case "battery" -> box(GOLD,-1.7f,8,-3.5f,.9f,2,.9f);
				case "thermos" -> {
					box(PINE,-1.7f,7,-3.5f,1.4f,4,1.5f);
					box(GREY,-1.7f,6,-3.5f,1.4f,1,1.5f);
				}
				case "boot_patch" -> box(LEATHER,0,7,-2.6f,2,1.7f,.35f);
				case "boot_patch_r" -> box(LEATHER,-.4f,8.2f,-2.6f,1.8f,1.5f,.35f);
				case "hat_patch" -> box(LEATHER,2,-8,-5.8f,2,1.8f,.35f);
				case "coat_patch" -> {
					box(PINE,-2.6f,4,-2.8f,2.5f,2.6f,.35f);
					for (int i = 0; i < 3; i++) box(FUR,-3.5f+i,4.1f,-3,.28f,.5f,.1f);
				}
				case "garland" -> {
					bone = Bone.BODY;
					box(PINE, 0,0,0, 9,.5f,5.6f);
					int[] bulbs = {RED,GOLD,BLUE,0x60ec89};
					for (int i = -4; i <= 4; i++) {
						float y = 3.4f - .2f * i * i;
						box(PINE, i,y,-2.8f, 1.3f,.7f,.5f);
						if (i % 2 == 0) lamp(bulbs[(i+4)/2%4], i,y+.4f,-3);
					}
				}
				case "epaulette" -> {
					bone = Bone.LEFT;
					box(RED, 0,-2.8f,0, 3.7f,.6f,4.8f);
					for (int z = -1; z <= 1; z++) box(GOLD, 0,-3,z, 2,.3f,.5f);
				}
				default -> {
					if (name.endsWith("_hat")) {
						box(dye, 0,-10,0, 9.5f,4,9.5f);
						box(dye, 0,-11,0, 7,1,7);
						box(dye, 0,-7.5f,0, 10,1.8f,10);
						box(FUR, -2,-7.4f,-5, 1.5f,1.5f,.4f);
					} else if (name.endsWith("_scarf")) {
						bone = Bone.BODY;
						box(dye, 0,-1,0, 10,2.6f,6);
						box(dye, 2,1,-3, 2.7f,6,1);
						box(FUR, 2,5,-3, 2.8f,1,1.1f);
						bone = Bone.TAIL;
						box(dye, 0,0,0, 3,10,1);
						box(FUR, 0,8,0, 3.1f,1,1.1f);
						for (int i=-1; i<=1; i++) box(dye, i,10,0, .5f,1,.6f);
					}
				}
			}
			return pieces;
		}

		private void face(String name) {
			boolean ski = name.equals("ski_mask"), glasses = name.equals("aviators"), hare = name.equals("hare_mask");
			int color = hare ? SNOW : GREY;
			if (ski) {
				box(DARK, 0,-8.7f,0, 9.5f,4.7f,9.5f);
				box(DARK, 0,-2,0, 9.5f,2.6f,9.5f);
				box(DARK, 0,-4,-4.6f, 1,2,1);
			} else if (glasses) {
				box(GOLD, 0,-3.7f,-4.8f, 8,.45f,.45f);
			} else {
				box(color, 0,-6,-4.9f, 8,5,1.2f);
				box(SNOW, 0,-2.7f,-5.6f, 5,2.3f,1.4f);
				box(hare ? 0xe08c85 : DARK, 0,-2.8f,-6.5f, 1.6f,1,1);
				if (hare) box(SNOW, 0,-1.6f,-6.4f, 1.2f,1.7f,.5f);
			}
			for (int s : new int[]{-1,1}) {
				if (ski) box(DARK, s*4,-4,-.1f, 1.5f,2,9.3f);
				else if (glasses) {
					box(GOLD, s*4,-3.7f,-2, .4f,.4f,6);
					box(GOLD, s*2,-4,-4.9f, 3.4f,2.7f,.4f);
					box(0x314758, s*2,-3.8f,-5.2f, 3,2.2f,.45f);
					box(BLUE, s*2-.5f,-3.7f,-5.5f, 1,.5f,.2f);
				} else {
					box(color, s*2.8f,hare ? -12 : -8,-4.7f, 2.3f,hare ? 6 : 2,1);
					box(hare ? 0xe79c98 : DARK, s*2.8f,hare ? -11 : -7,-5.3f, 1,hare ? 4 : 1,.4f);
					box(DARK, s*2,-4.4f,-5.6f, 2,1.5f,.4f);
					box(SNOW, s*2-.4f,-4.2f,-5.9f, .5f,.5f,.2f);
					for (int i=0; i<2; i++) box(hare ? 0xdd9c94 : GREY, s*3,-2.5f+i,-5.9f, 2,.5f,.5f);
				}
			}
		}

		private void coat(String name) {
			boolean suit = name.equals("warm_suit");
			int wool = switch (name) {
				case "santa_coat" -> RED;
				case "snow_coat" -> BLUE;
				case "sheepskin" -> 0x925d3f;
				case "old_jacket" -> 0x75634e;
				default -> 0xcf6b39;
			};
			int trim = suit ? 0x3b5058 : name.equals("sheepskin") ? FUR : SNOW;
			bone = Bone.BODY;
			box(wool, 0,-.4f,0, 9.3f,13,5.4f);
			box(trim, 0,-.7f,0, 9.6f,2,5.8f);
			box(trim, 0,1,-2.8f, 1.4f,11.5f,.4f);
			box(LEATHER, 0,8,0, 9.7f,1.4f,5.8f);
			for (int y = 2; y <= 8; y += 3) box(GOLD, 0,y,-3, 1,1,.5f);
			for (int s : new int[]{-1,1}) {
				bone = s < 0 ? Bone.RIGHT : Bone.LEFT;
				box(wool, 0,-2.5f,0, 4.9f,9,4.9f);
				box(trim, 0,4.4f,0, 5.1f,1.4f,5.1f);
				if (suit) box(SNOW, 0,.8f,0, 5,1,5);
				bone = s < 0 ? Bone.LEG_R : Bone.LEG_L;
				box(wool, s*.25f,0,0, 4.55f,suit ? 11 : 5,5.35f);
				box(trim, s*.25f,suit ? 9 : 4,0, 4.65f,1.5f,5.55f);
				if (!suit) box(SNOW, s*.4f,2,-2.7f, 1,1,.4f);
			}
		}

		private void bag(boolean sack, boolean rucksack) {
			bone = Bone.BODY;
			for (int s : new int[]{-1,1}) {
				box(LEATHER, s*3,0,-2.8f, 1,10,.6f);
				box(LEATHER, s*3,-.6f,0, 1,1,6);
				box(GOLD, s*3,6,-3.1f, 1,1,.5f);
			}
			if (sack) {
				box(RED, 0,3,5.6f, 10,9,6);
				box(RED, 0,1,5.6f, 8,2,5);
				box(GOLD, 0,0,5.6f, 4,1,4);
				box(RED, 0,-2,5.6f, 6,2,4);
				box(SNOW, 0,5,8.7f, 1,5,.5f);
				box(SNOW, 0,7,8.7f, 5,1,.5f);
			} else {
				int pack = rucksack ? 0x65715d : PINE;
				box(pack, 0,0,5.1f, rucksack ? 9 : 8,11,5);
				box(0x76855f, 0,0,6, 8.5f,3,5);
				box(LEATHER, 0,5,8, 6,4,2);
				if (rucksack) {
					for (int s : new int[]{-1,1}) {
						box(GREY, s*3.8f,-1,7.6f,.7f,12,.7f);
						box(LEATHER,s*3,-3,5.6f,1,3.5f,4.5f);
					}
					box(0x827565, 0,-2.8f,5.6f, 11,3,4);
					box(GREY, 0,6,9.5f, 4,3,3);
					box(0xbec0b6,0,5.6f,9.5f,4.4f,.55f,3.3f);
					box(DARK,0,5,9.5f,1.4f,.65f,.7f);
					box(0x514b43, 0,8,7.6f, 7,2.5f,1.8f);
					box(0xa17c4e, 0,8,8.6f, 1,2,.3f);
				} else box(FUR, 0,-2,5, 11,3,3);
				for (int s : new int[]{-1,1}) box(LEATHER, s*3,-2.2f,5, 1,3.4f,3.4f);
			}
		}
	}
}
