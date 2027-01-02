package ru.slaviki.horror.wear;

import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.Tapes;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.home.Corpse;
import ru.slaviki.horror.home.CorpseMenu;

@SuppressWarnings("removal")
public class WearTests implements FabricGameTest {
	private static final BlockPos AT = new BlockPos(2, 2, 2);

	private static ServerPlayer player(GameTestHelper test) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.moveTo(test.absolutePos(AT), 0, 0);
		return player;
	}

	private static Item item(String path) {
		return BuiltInRegistries.ITEM.get(WearInit.id(path));
	}

	private static void dress(GameTestHelper test, ServerPlayer player) {
		var menu = player.inventoryMenu;
		test.assertTrue(menu.slots.size() == 53 && menu.getSlot(45).getContainerSlot() == 40, "сдвинулась левая рука");
		for (Item item : new Item[]{item("ushanka"), item("red_scarf"), Things.HEADCAM, WearInit.WARM_SUIT,
				item("mittens"), item("felt_boots"), WearInit.SACK}) {
			ItemStack stack = new ItemStack(item);
			var place = Wear.slot(stack);
			test.assertTrue(place != null, "нет ячейки для " + item);
			menu.getSlot(9).set(stack);
			menu.clicked(9, 0, ClickType.QUICK_MOVE, player);
			test.assertTrue(place.get(player).is(item) && !menu.getSlot(9).hasItem(), "Shift " + item);
		}
		test.assertTrue(Wear.insulation(player) == 2, "нет утепления");
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "wear")
	public void rejoinWithBag(GameTestHelper test) {
		var first = player(test);
		var second = player(test);
		var list = first.server.getPlayerList();
		dress(test, first);
		test.assertTrue(Wear.items(second).stream().allMatch(ItemStack::isEmpty), "чужие вещи");
		test.assertTrue(!WearInit.showArmor(first), "броня по умолчанию");
		first.inventoryMenu.clickMenuButton(first, 0);
		first.inventoryMenu.clickMenuButton(first, 1);
		test.assertTrue(first.containerMenu.slots.size() == 45, "нет девяти мест");
		test.assertTrue(!first.containerMenu.getSlot(0).mayPlace(new ItemStack(WearInit.SACK)), "мешок в мешке");
		first.containerMenu.getSlot(8).set(new ItemStack(Items.APPLE, 3));
		first.closeContainer();
		var before = Wear.items(first).stream().map(ItemStack::copy).toList();
		list.remove(first);
		var cookie = CommonListenerCookie.createInitial(first.getGameProfile(), false);
		var back = new ServerPlayer(first.server, test.getLevel(), first.getGameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		list.placeNewPlayer(connection, back, cookie);
		try {
			test.assertTrue(ItemStack.listMatches(before, Wear.items(back)), "после входа одежда изменилась");
			test.assertTrue(WearInit.showArmor(back) && !WearInit.showArmor(second), "видимость брони");
			var contents = Wear.BACK.get(back).getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
			test.assertTrue(contents.copyOne().is(Items.APPLE) || contents.stream().anyMatch(s -> s.is(Items.APPLE) && s.getCount() == 3), "мешок пуст");
			back.inventoryMenu.clicked(Wear.FIRST, 0, ClickType.QUICK_MOVE, back);
			test.assertTrue(Wear.HAT.get(back).isEmpty() && back.getInventory().countItem(item("ushanka")) == 1, "снятие шапки");
		} finally {
			list.remove(back);
			list.remove(second);
		}
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "wear", timeoutTicks = 150)
	public void camera(GameTestHelper test) {
		var actor = player(test);
		var camera = new ItemStack(Things.HEADCAM);
		actor.setItemSlot(EquipmentSlot.HEAD, camera);
		test.assertTrue(Worn.device(actor) == camera, "старая камера не видна");
		Wear.tick(actor);
		test.assertTrue(Wear.DEVICE.get(actor) == camera && actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "перенос камеры");
		actor.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
		actor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item("santa_hat")));
		actor.getMainHandItem().use(actor.level(), actor, InteractionHand.MAIN_HAND);
		test.assertTrue(Wear.HAT.get(actor).is(item("santa_hat")) && actor.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "шапка вытеснила шлем");
		test.assertTrue(Tapes.save(actor) && actor.getInventory().countItem(Things.TAPE_ITEM) == 1, "нет записи");
		int charge = Battery.charge(camera);
		test.runAfterDelay(101, () -> {
			test.assertTrue(Battery.charge(Worn.device(actor)) < charge, "заряд не тратится");
			actor.server.getPlayerList().remove(actor);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "wear_death")
	public void fullCorpse(GameTestHelper test) {
		var level = test.getLevel();
		var keep = level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
		boolean old = keep.get();
		keep.set(false, level.getServer());
		test.setBlock(AT.below(), Blocks.STONE);
		var victim = player(test);
		var friend = player(test);
		try {
			dress(test, victim);
			for (int i = 0; i <= 40; i++) victim.getInventory().setItem(i, new ItemStack(Items.STONE));
			var clothes = Wear.items(victim);
			victim.kill();
			var bodies = level.getEntitiesOfClass(Corpse.class, new AABB(test.absolutePos(AT)).inflate(5),
					body -> victim.getUUID().equals(body.owner()));
			test.assertTrue(bodies.size() == 1 && Wear.items(victim).stream().allMatch(ItemStack::isEmpty), "вещи остались у погибшего");
			var body = bodies.getFirst();
			test.assertTrue(new CorpseMenu(1, friend.getInventory(), body).slots.size() == 90, "не хватает ряда");
			for (Wear place : Wear.values()) {
				test.assertTrue(ItemStack.matches(body.items.getItem(45 + place.ordinal()), clothes.get(place.ordinal())), "потеряно " + place);
			}
			friend.setShiftKeyDown(true);
			body.interact(friend, InteractionHand.MAIN_HAND);
			test.assertTrue(ItemStack.listMatches(clothes, Wear.items(friend)), "не вернулись вещи");
		} finally {
			keep.set(old, level.getServer());
			level.getServer().getPlayerList().remove(friend);
			level.getServer().getPlayerList().remove(victim);
		}
		test.succeed();
	}
}
