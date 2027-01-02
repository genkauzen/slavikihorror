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
import ru.slaviki.horror.home.CoatHooks;
import ru.slaviki.horror.home.WardrobeBlock;
import ru.slaviki.horror.home.WardrobeEntity;
import ru.slaviki.horror.home.Wardrobes;
import ru.slaviki.horror.home.HomeInit;
import ru.slaviki.horror.home.Wood;
import ru.slaviki.horror.park.build.Decor;
import ru.slaviki.horror.gear.Flashlight;
import ru.slaviki.horror.voice.Radios;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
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

	@GameTest(template = EMPTY_STRUCTURE, batch = "wear")
	public void oldSevenSlotsGainBelt(GameTestHelper test) {
		var old = java.util.List.of(new ItemStack(item("ushanka")), new ItemStack(item("beard")), new ItemStack(Things.HEADCAM),
				new ItemStack(WearInit.WARM_SUIT), new ItemStack(item("mittens")), new ItemStack(item("felt_boots")), new ItemStack(WearInit.SACK));
		var migrated = Wear.slots(old);
		test.assertTrue(migrated.size() == 8 && ItemStack.listMatches(old, migrated.subList(0, 7)) && migrated.get(7).isEmpty(), "7 ячеек не дополнились поясом");
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "wear")
	public void bagSizes(GameTestHelper test) {
		var player = player(test);
		Wear.BACK.set(player, new ItemStack(WearInit.BACKPACK));
		Clothing.open(player);
		test.assertTrue(player.containerMenu.slots.size() == 18 + 36, "рюкзак не открыл 18 ячеек");
		player.closeContainer();
		Wear.BACK.set(player, new ItemStack(WearInit.RUCKSACK));
		Clothing.open(player);
		test.assertTrue(player.containerMenu.slots.size() == 27 + 36, "походный рюкзак не открыл 27 ячеек");
		player.server.getPlayerList().remove(player);
		test.succeed();
	}

	private static void dress(GameTestHelper test, ServerPlayer player) {
		var menu = player.inventoryMenu;
		test.assertTrue(menu.slots.size() == 54 && menu.getSlot(45).getContainerSlot() == 40, "сдвинулась левая рука");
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
			var rig = new ItemStack(WearInit.BELT_RIG);
			Belt.put(rig, new ItemStack(Radios.RADIO));
			Wear.BELT.set(victim, rig);
			var sack = Wear.BACK.get(victim);
			sack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(java.util.List.of(new ItemStack(Items.APPLE))));
			for (int i = 0; i <= 40; i++) victim.getInventory().setItem(i, new ItemStack(Items.STONE));
			var clothes = Wear.items(victim);
			victim.kill();
			var bodies = level.getEntitiesOfClass(Corpse.class, new AABB(test.absolutePos(AT)).inflate(5),
					body -> victim.getUUID().equals(body.owner()));
			test.assertTrue(bodies.size() == 1 && Wear.items(victim).stream().allMatch(ItemStack::isEmpty), "тёплое, мешок или пояс остались у погибшего");
			var body = bodies.getFirst();
			test.assertTrue(new CorpseMenu(1, friend.getInventory(), body).slots.size() == 90, "не хватает ряда");
			for (Wear place : Wear.values()) {
				ItemStack worn = clothes.get(place.ordinal());
				test.assertTrue(ItemStack.matches(body.items.getItem(45 + place.ordinal()), worn), "потеряно " + place);
			}
			friend.setShiftKeyDown(true);
			body.interact(friend, InteractionHand.MAIN_HAND);
			for (Wear place : Wear.values()) {
				ItemStack worn = clothes.get(place.ordinal());
				if (!worn.isEmpty()) test.assertTrue(ItemStack.matches(place.get(friend), worn), "не вернулась " + place);
			}
			// Украшения (шапка, борода, гирлянда) остаются на человеке, а ватник уходит в тело.
			var festive = player(test);
			Wear.HAT.set(festive, new ItemStack(item("santa_hat")));
			Wear.FACE.set(festive, new ItemStack(item("beard")));
			Wear.BODY.set(festive, new ItemStack(WearInit.OLD_JACKET));
			festive.kill();
			test.assertTrue(Wear.HAT.get(festive).is(item("santa_hat")) && Wear.FACE.get(festive).is(item("beard"))
					&& Wear.BODY.get(festive).isEmpty(), "украшения снялись или ватник остался");
			level.getServer().getPlayerList().remove(festive);
		} finally {
			keep.set(old, level.getServer());
			level.getServer().getPlayerList().remove(friend);
			level.getServer().getPlayerList().remove(victim);
		}
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "wear")
	public void pocketsAndNesting(GameTestHelper test) {
		var p = player(test);
		var menu = p.inventoryMenu;
		int index = Wear.FIRST + Wear.BELT.ordinal();
		Wear.BELT.set(p, new ItemStack(WearInit.BELT_RIG));
		for (Item item : new Item[]{Flashlight.ITEM, Radios.RADIO, Items.APPLE}) {
			menu.setCarried(new ItemStack(item));
			menu.clicked(index, 1, ClickType.PICKUP, p);
			test.assertTrue(menu.getCarried().isEmpty(), "не положили " + item);
		}
		test.assertTrue(!Belt.put(Wear.BELT.get(p), new ItemStack(Things.BATTERY)), "два предмета в кармане");
		menu.clickMenuButton(p, 2);
		test.assertTrue(Flashlight.on(Belt.lamp(p)), "фонарик не включился");
		menu.clicked(index, 1, ClickType.PICKUP, p);
		test.assertTrue(menu.getCarried().is(Items.APPLE), "нарушен порядок извлечения");
		menu.setCarried(ItemStack.EMPTY);
		for (var bag : new Item[]{WearInit.SACK, WearInit.BACKPACK, WearInit.RUCKSACK}) {
			Wear.BACK.set(p, new ItemStack(bag));
			Clothing.open(p);
			var slot = p.containerMenu.getSlot(0);
			for (var inner : new Item[]{WearInit.SACK, WearInit.BACKPACK, WearInit.RUCKSACK}) {
				test.assertTrue(!slot.mayPlace(new ItemStack(inner)), "вложенная сумка");
			}
			test.assertTrue(!slot.mayPlace(Wear.BELT.get(p)), "вложенный пояс с вещами");
			slot.set(new ItemStack(WearInit.BELT_RIG));
			p.containerMenu.setCarried(new ItemStack(Items.APPLE));
			p.containerMenu.clicked(0, 1, ClickType.PICKUP, p);
			test.assertTrue(!slot.getItem().has(DataComponents.CONTAINER) && p.containerMenu.getCarried().is(Items.APPLE), "заполнили пояс в сумке");
			p.closeContainer();
		}
		p.server.getPlayerList().remove(p);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "wear", timeoutTicks = 100)
	public void pocketPower(GameTestHelper test) {
		var p = player(test);
		Wear.BELT.set(p, new ItemStack(WearInit.BELT_RIG));
		var radio = new ItemStack(Radios.RADIO);
		radio.set(Things.CHARGE, 40);
		p.setShiftKeyDown(true);
		p.setItemInHand(InteractionHand.MAIN_HAND, radio);
		Belt.use(p, radio);
		test.assertTrue(p.getMainHandItem().isEmpty() && Radios.listens(p) && Radios.working(p) != null, "рация не на поясе");
		test.runAfterDelay(42, () -> {
			var dead = Belt.get(Wear.BELT.get(p), 0);
			test.assertTrue(!Battery.works(dead) && !dead.getOrDefault(Radios.ON, true) && !Radios.listens(p), "рация не села");
			var cell = new ItemStack(Things.BATTERY, 2);
			p.setShiftKeyDown(true);
			p.setItemInHand(InteractionHand.MAIN_HAND, cell);
			Belt.use(p, cell);
			var full = Belt.get(Wear.BELT.get(p), 0);
			test.assertTrue(cell.getCount() == 1 && Battery.charge(full) == Battery.capacity(full) && Radios.works(full), "замена батарейки");
			p.server.getPlayerList().remove(p);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "wear")
	public void borrowed(GameTestHelper test) {
		var p = player(test);
		var jacket = new ItemStack(WearInit.OLD_JACKET);
		jacket.set(WearInit.WORN, 23900);
		Wear.BODY.set(p, jacket);
		p.tickCount = 100;
		Clothing.age(p);
		var worn = Wear.BODY.get(p);
		test.assertTrue(Clothing.patched(worn) && worn.isBarVisible() && !worn.isDamageableItem(), "нет заплат или возможен ремонт");
		Wear.BODY.set(p, ItemStack.EMPTY);
		Clothing.age(p);
		test.assertTrue(worn.get(WearInit.WORN) == 24000, "снятая вещь изнашивается");
		worn.set(WearInit.WORN, 47900);
		Wear.BODY.set(p, worn);
		Clothing.age(p);
		test.assertTrue(Wear.BODY.get(p).isEmpty(), "ватник не распался");
		p.server.getPlayerList().remove(p);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "wear_hooks")
	public void hooks(GameTestHelper test) {
		var level = test.getLevel();
		long now = level.getDayTime();
		test.setBlock(AT, Decor.COAT);
		test.setBlock(AT.east(), Decor.COAT);
		var pos = test.absolutePos(AT);
		try {
			test.assertTrue(CoatHooks.take(level, pos).is(WearInit.WARM), "вешалка пустая");
			level.setDayTime(now + 71999);
			test.assertTrue(CoatHooks.take(level, pos).isEmpty() && !CoatHooks.take(level, pos.east()).isEmpty(), "срок или общая вешалка");
			level.setDayTime(now + 72000);
			test.assertTrue(!CoatHooks.take(level, pos).isEmpty(), "за три дня вещь не появилась");
		} finally {
			level.setDayTime(now);
		}
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "wear")
	public void wardrobeStorage(GameTestHelper test) {
		var level = test.getLevel();
		var block = (WardrobeBlock) HomeInit.WARDROBES.get(Wood.OAK);
		for (int x = 0; x < 2; x++) for (int y = 0; y < 2; y++)
			test.setBlock(AT.offset(x, y, 0), block.partState(Direction.NORTH, x, y));
		var pos = test.absolutePos(AT);
		var w = (WardrobeEntity) level.getBlockEntity(pos);
		var p = player(test);
		p.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() - 1);
		var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
		var shelfHit = new BlockHitResult(Vec3.atLowerCornerOf(pos).add(.5, 26.5 / 16, .5), Direction.NORTH, pos.above(), false);
		w.set(0, 1);
		test.assertTrue(w.storage(p, shelfHit) && p.containerMenu.slots.size() == 54, "полка не открылась по клику");
		p.closeContainer();
		p.setShiftKeyDown(true);
		test.assertTrue(w.storage(p, hit) && p.containerMenu.slots.size() == 54, "полка не открылась");
		p.containerMenu.getSlot(17).set(new ItemStack(Items.APPLE, 3));
		p.closeContainer();
		p.setShiftKeyDown(false);
		test.assertTrue(w.hanging(0).is(WearInit.WARM), "в шкафу дома нет одежды");
		for (int i = 1; i <= 4; i++) {
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WearInit.OLD_HAT));
			w.storage(p, hit);
			test.assertTrue(p.getMainHandItem().isEmpty() == (i < 4), "вместимость штанги");
		}
		var registry = level.registryAccess();
		var saved = w.saveWithFullMetadata(registry);
		w.loadWithComponents(saved, registry);
		test.assertTrue(w.hanging(3).is(WearInit.OLD_HAT), "пропала шапка");
		p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		p.setShiftKeyDown(true);
		w.storage(p, hit);
		test.assertTrue(p.containerMenu.getSlot(17).getItem().getCount() == 3, "полка пуста");
		p.closeContainer();
		p.setShiftKeyDown(false);
		w.storage(p, hit);
		test.assertTrue(p.getMainHandItem().is(WearInit.OLD_HAT) && w.hanging(3).isEmpty(), "шапка не снялась");
		p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		p.moveTo(pos.getX() + .5, pos.getY() + .04, pos.getZ() + .5);
		w.set(0, 0);
		test.assertTrue(w.pull(p, 0, 0) && Wardrobes.held(p), "створку не удержали");
		w.pull(p, 0, Float.NaN);
		test.assertTrue(!Wardrobes.held(p), "не отпустили");
		level.destroyBlock(pos.above(), false);
		var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(pos).inflate(2));
		test.assertTrue(drops.stream().anyMatch(e -> e.getItem().is(Items.APPLE))
				&& drops.stream().anyMatch(e -> e.getItem().is(WearInit.OLD_HAT)), "вещи не выпали");
		p.server.getPlayerList().remove(p);
		test.succeed();
	}
}
