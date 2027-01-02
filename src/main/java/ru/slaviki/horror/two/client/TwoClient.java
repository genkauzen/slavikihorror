package ru.slaviki.horror.two.client;

import java.util.List;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.two.TwoInit;
import ru.slaviki.horror.two.TwoNet;

public final class TwoClient implements ClientModInitializer {
	/** Точки, которые сейчас можно трогать */
	private static List<BlockPos> hot = List.of();
	private static int listen;

	/** Сверху плашка дела или мороза: строка цели пережидает её */
	public static boolean plaque() {
		return Plaque.up() || ru.slaviki.horror.frost.client.FrostClient.warns();
	}

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(TwoNet.Hot.TYPE, (payload, context) -> hot = payload.all());
		ClientPlayNetworking.registerGlobalReceiver(TwoNet.Road.TYPE, (payload, context) -> Way.set(payload.dots()));
		ClientPlayNetworking.registerGlobalReceiver(TwoNet.Murk.TYPE, (payload, context) -> Mist.set(payload.far(), payload.ticks()));
		ClientPlayNetworking.registerGlobalReceiver(TwoNet.Banner.TYPE, (payload, context) -> Plaque.add(payload));
		ClientPlayNetworking.registerGlobalReceiver(TwoNet.View.TYPE, (payload, context) -> CityPages.take(payload.view()));
		ClientPlayNetworking.registerGlobalReceiver(TwoNet.Ask.TYPE, (payload, context) -> context.client().setScreen(new ChoiceScreen(payload.view())));
		ClientPlayNetworking.registerGlobalReceiver(TwoNet.Open.TYPE, (payload, context) -> {
			paper();
			context.client().setScreen(new LeafScreen(payload.leaf(), null));
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> ParkPaint.warm());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			hot = List.of();
			Way.set(List.of());
			Mist.clear();
			Plaque.clear();
			CityPages.take(null);
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level == null || mc.isPaused()) {
				return;
			}
			Mist.tick();
			Plaque.tick(mc);
			shimmer(mc);
		});
		HudRenderCallback.EVENT.register((gui, delta) -> Plaque.render(gui, delta.getGameTimeDeltaPartialTick(false)));
		// иначе рычаг дёрнется сам, пока сервер думает
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> level.isClientSide && hand == InteractionHand.MAIN_HAND && !player.isSpectator()
				&& hot.stream().anyMatch(pos -> pos.distSqr(hit.getBlockPos()) <= 2.56) ? InteractionResult.SUCCESS : InteractionResult.PASS);
	}

	/** Едва заметное мерцание воздуха и редкий тихий звон: видно шагов с десяти, издалека ничего не светится */
	private static void shimmer(Minecraft mc) {
		if (hot.isEmpty() || mc.player == null) {
			return;
		}
		RandomSource random = mc.level.random;
		if (listen > 0) {
			listen--;
		}
		for (BlockPos pos : hot) {
			double far = pos.distToCenterSqr(mc.player.position());
			if (far > 15 * 15) {
				continue;
			}
			if (random.nextInt(far < 36 ? 7 : 12) == 0) {
				mc.level.addParticle(ParticleTypes.END_ROD, pos.getX() + .5 + (random.nextDouble() - .5) * .9, pos.getY() + .4 + random.nextDouble() * .8,
						pos.getZ() + .5 + (random.nextDouble() - .5) * .9, 0, .006, 0);
			}
			if (listen == 0 && far < 49 && random.nextInt(40) == 0) {
				listen = 130;
				mc.level.playLocalSound(pos, TwoInit.SHIMMER, SoundSource.AMBIENT, .22f, .9f + random.nextFloat() * .2f, false);
			}
		}
	}

	static void act(int op, int arg, String text) {
		if (ClientPlayNetworking.canSend(TwoNet.Act.TYPE)) {
			ClientPlayNetworking.send(new TwoNet.Act(op, arg, text));
		}
	}

	static void paper() {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(StoryInit.PAPER, 1));
	}
}
