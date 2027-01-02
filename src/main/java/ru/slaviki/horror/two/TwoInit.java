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
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import ru.slaviki.horror.api.Locks;
import ru.slaviki.horror.frost.HeatSources;
import ru.slaviki.horror.two.cases.Bearing;
import ru.slaviki.horror.two.cases.Buran;
import ru.slaviki.horror.two.cases.Census;
import ru.slaviki.horror.two.cases.Convoy;
import ru.slaviki.horror.two.cases.Heat;
import ru.slaviki.horror.two.cases.Midnight;
import ru.slaviki.horror.two.cases.Roll;
import ru.slaviki.horror.two.cases.Train;
import ru.slaviki.horror.two.cases.Voice;

public final class TwoInit implements ModInitializer {
	public static final String ID = "slaviki_two";

	public static final Item FINDER = Registry.register(BuiltInRegistries.ITEM, id("finder"), new FinderItem(new Item.Properties().stacksTo(1)));

	/** Вещи в квартирах седьмого дела: их видно на стене и на умывальнике, в руки они не попадают */
	public static final Item BRUSH = prop("brush"), COAT = prop("coat"), COAT_CHILD = prop("coat_child"), COAT_NEW = prop("coat_new");

	private static Item prop(String name) {
		return Registry.register(BuiltInRegistries.ITEM, id(name), new Item(new Item.Properties()));
	}

	/** Звуки временные, из ванильных: см. sounds.json и список в отчёте */
	public static final SoundEvent CHIME = sound("chime"), PLAQUE = sound("plaque"), SHIMMER = sound("shimmer"), GUST = sound("gust"), DISH = sound("dish"),
			WIPERS = sound("wipers"), ROPE = sound("rope"), METAL_KNOCK = sound("metal_knock"), CAR_DOOR = sound("car_door"), VALVE = sound("valve"),
			STEAM = sound("steam"), WHISTLE = sound("whistle"), HOUSE = sound("house"), SHOVEL = sound("shovel"), HANDLE = sound("handle"), GLASSES = sound("glasses"),
			CHILD = sound("child"), MIC = sound("mic"), ICE = sound("ice"), LURE = sound("lure"), LEVER = sound("lever"), PHONE = sound("phone"), TRAIN = sound("train"), TRAIN_HORN = sound("train_horn"), CHIMES = sound("chimes"), CROWD = sound("crowd"), PENCIL = sound("pencil"), TAPE_END = sound("tape_end");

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
		Missions.add(new Roll());
		Missions.add(new Train());
		Missions.add(new Census());
		Missions.add(new Voice());
		Missions.add(new Midnight());
		ru.slaviki.horror.two.side.TwoSides.init();
		TwoNet.init();
		LureSpeaker.init();
		CarRadio.init();
		TwoCommand.init();
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> {
			tab.accept(FINDER);
			tab.accept(LureSpeaker.ITEM);
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> Chapter.of(server).tick(server));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			Holds.clear();
			LureSpeaker.clear();
			Train.stop();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Chapter.of(server).left(handler.player));
		ServerMessageEvents.CHAT_MESSAGE.register((message, sender, bound) -> Chapter.of(sender.server).chat(sender, message.signedContent()));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer user
				&& Chapter.of(user.server).use(user, hit.getBlockPos(), Chapter.REACH) ? InteractionResult.SUCCESS : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> touch(player, hand, entity));
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> touch(player, hand, entity));
		// тёплый дом: двери Кедровки для него заперты, внутри не мёрзнут
		Locks.register((level, door) -> Chapter.safe(level, door));
		HeatSources.register(player -> !player.serverLevel().canSeeSky(BlockPos.containing(player.getEyePosition())) 
				&& (Chapter.haven(player.serverLevel(), player.blockPosition()) || Heat.holds(player.serverLevel(), player.blockPosition())) ? 1 : 0);
	}

	/** Тулуп нельзя ни раздеть, ни сломать: любое касание - это касание точки, на которой он сидит */
	private static InteractionResult touch(Player player, InteractionHand hand, Entity entity) {
		if (!entity.getTags().contains(Dummy.TAG)) {
			// машина стоит прямо на точке дела и закрывает её собой: нажатие по машине - это нажатие по точке
			return hand == InteractionHand.MAIN_HAND && Links.car(entity) && player instanceof ServerPlayer user
					&& Chapter.of(user.server).use(user, entity.blockPosition(), Chapter.REACH) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		}
		if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer user) {
			if (!Chapter.of(user.server).use(user, entity.blockPosition().above(), 2.5) && entity.getTags().contains(Dummy.TAG + ".keeper")) {
				user.displayClientMessage(Component.translatable("two.see.keeper." + player.level().random.nextInt(6), user.getDisplayName()), false);
			}
		}
		return InteractionResult.SUCCESS;
	}
}
