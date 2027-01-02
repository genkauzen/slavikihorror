package ru.slaviki.horror.client.intruder;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Pose;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.intruder.Intruder;

/** Чужое лицо: рисует вместо него настоящего игрока - скин, модель рук, имя над головой. Сходит оно, осыпаясь. */
public final class Masks {
	private static final ResourceLocation DISSOLVE = ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "textures/entity/dissolve.png");
	private static final Map<Intruder, State> STATES = new WeakHashMap<>();

	private static final class State {
		final Morph morph = new Morph();
		/** Остаётся и после того, как маска спала или игрок вышел: превращение надо доиграть */
		Mask mask;
		ResourceLocation skin;
		int ash;
	}

	private Masks() {
	}

	/** Сколько шагов в чужом теле он путает руки, и за сколько потом переучивается, в тиках ходьбы */
	private static final int CLUMSY = 55, LEARNS = 14;

	/** 1 - руки идут не с той ногой, 0 - как у людей. Сбивается заново каждый раз, как надел лицо */
	public static float wrong(net.minecraft.world.entity.LivingEntity who) {
		return who instanceof Mask mask ? Math.min(1, Math.max(0, (CLUMSY + LEARNS - mask.walked) / (float) LEARNS)) : 0;
	}

	/** Чьё лицо на нём видим мы: личное видение важнее общего, а прозревший видит его самого */
	private static UUID seen(Intruder body) {
		if (VeilsClient.has(ru.slaviki.horror.intruder.Veils.Kind.TRUE, body.getId())) {
			return null;
		}
		UUID ours = VeilsClient.mask(body.getId());
		return ours != null ? ours : body.mimic();
	}

	static Morph morph(Intruder body, float partial) {
		State state = STATES.computeIfAbsent(body, b -> new State());
		UUID id = seen(body);
		if (id != null && (state.mask == null || !state.mask.getUUID().equals(id))) {
			var connection = Minecraft.getInstance().getConnection();
			PlayerInfo info = connection == null ? null : connection.getPlayerInfo(id);
			if (info != null) {
				state.mask = new Mask((ClientLevel) body.level(), info.getProfile());
				state.skin = info.getSkin().texture();
			}
		}
		state.morph.update((body.tickCount + partial) / 20., id != null && state.mask != null);
		if (id == null && state.mask != null && !state.morph.active()) {
			state.mask.walked = 0;
		}
		if (state.morph.active() && state.ash != body.tickCount) {
			state.ash = body.tickCount;
			for (int i = 0; i < 5; i++) {
				var random = body.level().random;
				body.level().addParticle(i == 0 ? ParticleTypes.SMOKE : ParticleTypes.ASH, body.getX() + (random.nextDouble() - .5) * .9,
						body.getY() + random.nextDouble() * (1.8 + 1.8 * state.morph.growth()), body.getZ() + (random.nextDouble() - .5) * .9, 0, .01, 0);
			}
		}
		return state.morph;
	}

	/**
	 * Нарисовать поверхность, от которой осталась доля left. Два прохода, как у умирающего дракона:
	 * первый вырезает уцелевшее по шуму, второй красит только его. Работает и с шейдерпаком.
	 */
	static void dissolve(MultiBufferSource buffers, ResourceLocation texture, float left, float dark, Consumer<VertexConsumer> draw) {
		if (left <= .004f) {
			return;
		}
		draw.accept(new Tint(buffers.getBuffer(RenderType.dragonExplosionAlpha(DISSOLVE)), Math.min(254, (int) ((1 - left) * 255)), 0));
		draw.accept(new Tint(buffers.getBuffer(RenderType.entityDecal(texture)), 255, dark));
	}

	private static final Map<UUID, Long> SPEAKS = new java.util.HashMap<>();

	/** Голосовой чат спрашивает, горит ли значок над этим лицом: маска говорит не пакетами чата, сам он о ней не знает */
	public static boolean speaks(UUID face) {
		Long when = SPEAKS.get(face);
		return when != null && System.currentTimeMillis() - when < 200;
	}

	static void render(Intruder body, float yaw, float partial, PoseStack poses, MultiBufferSource buffers, int light) {
		State state = STATES.get(body);
		Mask mask = state.mask;
		if (mask == null) {
			return;
		}
		if (body.talking()) {
			SPEAKS.put(mask.getUUID(), System.currentTimeMillis());
		}
		mask.setId(body.getId());      // видения про него действуют и на маску
		mask.dress(body);
		mask.setPos(body.position());
		mask.xo = mask.xOld = body.xo;
		mask.yo = mask.yOld = body.yo;
		mask.zo = mask.zOld = body.zo;
		mask.setYRot(body.getYRot());
		mask.yRotO = body.yRotO;
		mask.setXRot(body.getXRot());
		mask.xRotO = body.xRotO;
		mask.yBodyRot = body.yBodyRot;
		mask.yBodyRotO = body.yBodyRotO;
		mask.yHeadRot = body.yHeadRot;
		mask.yHeadRotO = body.yHeadRotO;
		mask.attackAnim = body.attackAnim;
		mask.oAttackAnim = body.oAttackAnim;
		mask.tickCount = body.tickCount;
		mask.hurtTime = body.hurtTime;
		mask.hurtDuration = body.hurtDuration;
		mask.setOnGround(body.onGround());
		mask.setPose(body.isShiftKeyDown() ? Pose.CROUCHING : Pose.STANDING);
		mask.setShiftKeyDown(body.isShiftKeyDown());
		// ноги шагают так же, как у него самого
		mask.walkAnimation.setSpeed(body.walkAnimation.speed());
		if (mask.lastTick != body.tickCount) {
			mask.lastTick = body.tickCount;
			mask.walkAnimation.update(body.walkAnimation.speed(), 1);
			mask.walked += body.walkAnimation.speed() > .15f ? 1 : 0;
		}
		var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(mask);
		if (state.morph.masked()) {
			renderer.render(mask, yaw, partial, poses, buffers, light);
			return;
		}
		dissolve(buffers, state.skin, state.morph.skin(), state.morph.dark() * .75f, out -> {
			// первым рисуется само тело, остальное (имя, накидка) во время превращения не нужно
			boolean[] first = {true};
			renderer.render(mask, yaw, partial, poses, type -> {
				boolean skin = first[0];
				first[0] = false;
				return skin ? out : Tint.NOTHING;
			}, light);
		});
	}

	/** Подменяет прозрачность и затемняет цвет */
	private record Tint(VertexConsumer to, int alpha, float dark) implements VertexConsumer {
		static final VertexConsumer NOTHING = new Tint(null, 0, 0);

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			if (to != null) {
				to.addVertex(x, y, z);
			}
			return this;
		}

		@Override
		public VertexConsumer setColor(int r, int g, int b, int a) {
			if (to != null) {
				to.setColor((int) (r * (1 - dark)), (int) (g * (1 - dark)), (int) (b * (1 - dark)), alpha);
			}
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			if (to != null) {
				to.setUv(u, v);
			}
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			if (to != null) {
				to.setUv1(u, v);
			}
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			if (to != null) {
				to.setUv2(u, v);
			}
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			if (to != null) {
				to.setNormal(x, y, z);
			}
			return this;
		}
	}

	private static final class Mask extends RemotePlayer {
		private int lastTick, walked;

		Mask(ClientLevel level, GameProfile profile) {
			super(level, profile);
		}

		void dress(Intruder body) {
			entityData.set(DATA_PLAYER_MODE_CUSTOMISATION, (byte) (body.layers() & 0x7F));
			entityData.set(DATA_PLAYER_MAIN_HAND, (byte) (body.layers() < 0 ? 0 : 1));
			for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
				var item = body.getItemBySlot(slot);
				if (slot != net.minecraft.world.entity.EquipmentSlot.BODY && getItemBySlot(slot) != item) {
					setSilent(true);
					setItemSlot(slot, item);
				}
			}
			net.minecraft.world.entity.player.Player friend = body.level().getPlayerByUUID(getUUID());
			ru.slaviki.horror.wear.Wear.copyLook(this, friend == null ? body : friend);
		}
	}
}
