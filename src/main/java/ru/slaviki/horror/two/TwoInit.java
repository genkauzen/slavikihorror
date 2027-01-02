package ru.slaviki.horror.two;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import ru.slaviki.horror.api.Locks;
import ru.slaviki.horror.frost.HeatSources;
import ru.slaviki.horror.two.cases.Bearing;
import ru.slaviki.horror.two.cases.Buran;
import ru.slaviki.horror.two.cases.Convoy;
import ru.slaviki.horror.two.cases.Heat;

public final class TwoInit implements ModInitializer {
	public static final String ID = "slaviki_two";

	public static final Item FINDER = Registry.register(BuiltInRegistries.ITEM, id("finder"), new FinderItem(new Item.Properties().stacksTo(1)));

	/** Звуки временные, из ванильных: см. sounds.json и список в отчёте */
	public static final SoundEvent CHIME = sound("chime"), PLAQUE = sound("plaque"), SHIMMER = sound("shimmer"), GUST = sound("gust"), DISH = sound("dish"),
			WIPERS = sound("wipers"), ROPE = sound("rope"), METAL_KNOCK = sound("metal_knock"), CAR_DOOR = sound("car_door"), VALVE = sound("valve"),
			STEAM = sound("steam"), WHISTLE = sound("whistle"), HOUSE = sound("house"), SHOVEL = sound("shovel"), HANDLE = sound("handle"), GLASSES = sound("glasses");

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, path);
	}

	private static SoundEvent sound(String name) {
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id(name), SoundEvent.createVariableRangeEvent(id(name)));
	}

	@Override
	public void onInitialize() {
		Missions.add(new Buran());
		Missions.add(new Bearing());
		Missions.add(new Convoy());
		Missions.add(new Heat());
		ru.slaviki.horror.two.side.TwoSides.init();
		TwoNet.init();
		TwoCommand.init();
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> tab.accept(FINDER));
		ServerTickEvents.END_SERVER_TICK.register(server -> Chapter.of(server).tick(server));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> Holds.clear());
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Chapter.of(server).left(handler.player));
		ServerMessageEvents.CHAT_MESSAGE.register((message, sender, bound) -> Chapter.of(sender.server).chat(sender, message.signedContent()));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer user
				&& Chapter.of(user.server).use(user, hit.getBlockPos(), Chapter.REACH) ? InteractionResult.SUCCESS : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> touch(player, hand, entity));
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> touch(player, hand, entity));
		// тёплый дом: двери Кедровки для него заперты, внутри не мёрзнут
		Locks.register((level, door) -> Chapter.haven(level, door) || Heat.holds(level, door));
		HeatSources.register(player -> !player.serverLevel().canSeeSky(BlockPos.containing(player.getEyePosition())) 
				&& (Chapter.haven(player.serverLevel(), player.blockPosition()) || Heat.holds(player.serverLevel(), player.blockPosition())) ? 1 : 0);
	}

	/** Тулуп нельзя ни раздеть, ни сломать: любое касание - это касание точки, на которой он сидит */
	private static InteractionResult touch(Player player, InteractionHand hand, Entity entity) {
		if (!entity.getTags().contains(Dummy.TAG)) {
			return InteractionResult.PASS;
		}
		if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer user) {
			Chapter.of(user.server).use(user, entity.blockPosition().above(), 2.5);
		}
		return InteractionResult.SUCCESS;
	}
}
