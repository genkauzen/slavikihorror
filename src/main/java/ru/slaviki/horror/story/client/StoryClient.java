package ru.slaviki.horror.story.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.StoryNet;

/** Клиент только рисует присланное: записку, журнал, терминал и свет приборов */
public class StoryClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		BlockRenderLayerMap.INSTANCE.putBlock(ru.slaviki.horror.home.Tea.MUGS, RenderType.cutout());
		BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), StoryInit.TERMINAL, StoryInit.RADIO, StoryInit.GENERATOR, StoryInit.SARCOPHAGUS, StoryInit.DOOR_BELL,
				StoryInit.FUSE_BOX, StoryInit.LIGHT_SWITCH, StoryInit.CABLE, StoryInit.CAGE_LAMP,
				StoryInit.DESK, StoryInit.CHART, StoryInit.DESK_LAMP, StoryInit.TABLE, StoryInit.CABINET, StoryInit.FILES, StoryInit.CLOCK,
				StoryInit.GARLAND, StoryInit.TREE, StoryInit.GIFT, StoryInit.WAYMARK, StoryInit.TRAP, StoryInit.SNOWMAN, StoryInit.ZIP_POST, StoryInit.BOOTS, StoryInit.DEAD_RADIO);
		YuleLights.init();
		FarLights.init();
		WaymarkGlow.init();
		ZipRenderer.init();
		StatusHud.init();
		GoalHud.init();
		RadioBlock.hiss = RadioHiss::at;
		ClientPlayNetworking.registerGlobalReceiver(StoryNet.RadioView.TYPE, (payload, context) -> {
			boolean mine = context.client().screen instanceof RadioScreen screen && screen.pos.equals(payload.pos());
			if (payload.view().getBoolean("Close")) {
				if (mine) {
					context.client().setScreen(null);
				}
			} else if (mine) {
				((RadioScreen) context.client().screen).update(payload.view());
			} else if (payload.open()) {
				context.client().setScreen(new RadioScreen(payload.pos(), payload.view()));
			}
		});
		BlockEntityRenderers.register(StoryInit.DEVICE, DeviceRenderer::new);
		BlockEntityRenderers.register(StoryInit.REFLECTOR, WaymarkGlow::new);
		ClientPlayNetworking.registerGlobalReceiver(StoryNet.OpenNote.TYPE, (payload, context) -> {
			paper();
			context.client().setScreen(new NoteScreen(payload.id(), null));
		});
		ClientPlayNetworking.registerGlobalReceiver(StoryNet.OpenMemo.TYPE, (payload, context) -> {
			paper();
			context.client().setScreen(new MemoScreen(payload.post()));
		});
		ClientPlayNetworking.registerGlobalReceiver(ru.slaviki.horror.story.ParkMap.View.TYPE, (payload, context) -> {
			paper();
			context.client().setScreen(new MapScreen(payload));
		});
		ClientPlayNetworking.registerGlobalReceiver(ru.slaviki.horror.story.trail.TrapBlock.View.TYPE, (payload, context) -> context.client().setScreen(new PhotoScreen(payload.frames())));
		ClientPlayNetworking.registerGlobalReceiver(StoryNet.OpenJournal.TYPE, (payload, context) -> {
			paper();
			context.client().setScreen(new JournalScreen(payload.view()));
		});
		ClientPlayNetworking.registerGlobalReceiver(StoryNet.ShiftView.TYPE, (payload, context) -> {
			if (context.client().screen instanceof ShiftScreen screen) {
				screen.update(payload.view());
			} else if (context.client().screen instanceof PaperScreen from) {
				context.client().setScreen(new ShiftScreen(payload.view(), from));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(StoryNet.TerminalView.TYPE, (payload, context) -> {
			if (context.client().screen instanceof TerminalScreen screen && screen.pos.equals(payload.pos())) {
				screen.update(payload.view());
			} else if (payload.open()) {
				context.client().setScreen(new TerminalScreen(payload.pos(), payload.view()));
			}
		});
	}

	static void paper() {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(StoryInit.PAPER, 1));
	}
}
