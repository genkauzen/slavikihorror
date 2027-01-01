package ru.slaviki.tests;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.api.Threats;
import ru.slaviki.horror.gear.Alarms;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.GearState;
import ru.slaviki.horror.gear.MarkerBlock;
import ru.slaviki.horror.gear.MarkerEntity;
import ru.slaviki.horror.gear.MonitorBlock;
import ru.slaviki.horror.gear.MonitorEntity;
import ru.slaviki.horror.gear.Navigator;
import ru.slaviki.horror.gear.SensorBlock;
import ru.slaviki.horror.gear.TabletItem;
import ru.slaviki.horror.gear.Tablets;
import ru.slaviki.horror.gear.Tape;
import ru.slaviki.horror.gear.Tapes;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.gear.TripodBlock;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.gear.Watch;

/** Снаряжение: батарейки, камеры, планшет, карта, метки, кассеты. Всегда вдвоём. */
public class GearTests implements FabricGameTest {
	private static final BlockPos AT = new BlockPos(4, 2, 4);

	static {
		// стойка для брони вместо монстра: стоит, где поставили
		Threats.register(EntityType.ARMOR_STAND, new Threats.Threat(28, true));
	}

	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper test, BlockPos at) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		Vec3 pos = test.absoluteVec(Vec3.atBottomCenterOf(at));
		player.moveTo(pos.x, pos.y, pos.z);
		return player;
	}

	private static void leave(GameTestHelper test, ServerPlayer... players) {
		for (ServerPlayer player : players) {
			Watch.close(player);
			test.getLevel().getServer().getPlayerList().remove(player);
		}
	}

	/** Настоящий выход из игры, со всеми событиями */
	private static void quit(ServerPlayer player) {
		connection(player).disconnect(new DisconnectionDetails(Component.literal("вышел")));
		connection(player).handleDisconnection();
	}

	private static ItemStack give(ServerPlayer player, net.minecraft.world.item.Item item) {
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
		return player.getMainHandItem();
	}

	/** Поставить камеру так, как это делает игрок: предметом из руки */
	private static TripodEntity camera(GameTestHelper test, ServerPlayer player, BlockPos at, float yaw) {
		return camera(test.getLevel(), player, test.absolutePos(at), yaw);
	}

	private static TripodEntity camera(ServerLevel level, ServerPlayer player, BlockPos pos, float yaw) {
		level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
		player.setYRot(yaw);
		ItemStack stack = new ItemStack(Things.CAMERA_ITEM);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		var hit = new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false);
		stack.useOn(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, hit));
		return (TripodEntity) level.getBlockEntity(pos);
	}

	private static Connection connection(ServerPlayer player) {
		try {
			var connection = ServerCommonPacketListenerImpl.class.getDeclaredField("connection");
			connection.setAccessible(true);
			return (Connection) connection.get(player.connection);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Всё, что сервер отправил этому игроку */
	private static List<Object> sent(ServerPlayer player) {
		try {
			var channel = Connection.class.getDeclaredField("channel");
			channel.setAccessible(true);
			EmbeddedChannel pipe = (EmbeddedChannel) channel.get(connection(player));
			pipe.runPendingTasks();
			List<Object> all = new ArrayList<>();
			for (Object packet; (packet = pipe.readOutbound()) != null; ) {
				if (packet instanceof ClientboundBundlePacket bundle) {
					bundle.subPackets().forEach(all::add);
				} else {
					all.add(packet);
				}
			}
			return all;
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static boolean heard(ServerPlayer player, net.minecraft.sounds.SoundEvent sound) {
		return sent(player).stream().anyMatch(p -> p instanceof ClientboundSoundPacket s && s.getSound().value() == sound);
	}

	// ---------- батарейки ----------

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300)
	public void batteriesDrainOnlyInUse(GameTestHelper test) {
		ServerPlayer first = player(test, AT);
		ServerPlayer second = player(test, AT.east());
		ItemStack on = give(first, Things.TABLET);
		ItemStack off = give(second, Things.TABLET);
		test.assertTrue(Battery.charge(on) == TabletItem.CAPACITY && !on.isBarVisible(), "новый прибор не полон");
		Tablets.turnOn(first, on);
		test.onEachTick(() -> {
			if (first.isAlive()) {
				first.doTick();
				second.doTick();
			}
		});
		test.runAfterDelay(201, () -> {
			int spent = TabletItem.CAPACITY - Battery.charge(on);
			// списывается шагами по общим часам мира: за 201 тик граница шага попадает два или три раза
			test.assertTrue(spent == 200 || spent == 300, "за 200 тиков потрачено " + spent);
			test.assertTrue(Battery.charge(off) == TabletItem.CAPACITY, "выключенный планшет соседа сел вместе с моим");
			leave(test, first, second);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void batterySwaps(GameTestHelper test) {
		ServerPlayer player = player(test, AT);
		ItemStack tablet = give(player, Things.TABLET);
		var chest = new SimpleContainer(new ItemStack(Things.BATTERY, 3));
		Slot slot = new Slot(chest, 0, 0, 0);
		test.assertTrue(!tablet.overrideStackedOnOther(slot, ClickAction.PRIMARY, player) && slot.getItem().getCount() == 3, "полный прибор съел батарейку");
		Battery.drain(tablet, TabletItem.CAPACITY + 50);
		test.assertTrue(Battery.charge(tablet) == 0 && !Battery.works(tablet) && tablet.getBarWidth() == 0, "заряд ушёл в минус");
		test.assertTrue(Tablets.turnOn(player, tablet) == Tablets.Access.EMPTY, "севший планшет включился");
		test.assertTrue(tablet.overrideStackedOnOther(slot, ClickAction.PRIMARY, player), "щелчок по батарейке не сработал");
		test.assertTrue(Battery.charge(tablet) == TabletItem.CAPACITY && slot.getItem().getCount() == 2, "батарейка не вставилась");
		Battery.drain(tablet, 1000);
		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Things.BATTERY));
		tablet.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
		test.assertTrue(player.getOffhandItem().isEmpty() && !tablet.isBarVisible(), "батарейка из другой руки не вставилась");
		test.assertTrue(!Watch.isOpen(player), "вместо замены батарейки открылся экран");
		leave(test, player);
		test.succeed();
	}

	/** Поставил, подождал, снял: заряд уходит с предметом */
	@GameTest(template = EMPTY_STRUCTURE)
	public void cameraCarriesItsCharge(GameTestHelper test) {
		ServerPlayer player = player(test, AT.north(2));
		TripodEntity camera = camera(test, player, AT, 0);
		test.assertTrue(camera.charge() == TripodEntity.CAPACITY, "поставилась с зарядом " + camera.charge());
		camera.setCharge(5000);
		BlockPos pos = camera.getBlockPos();
		CompoundTag saved = camera.saveWithFullMetadata(test.getLevel().registryAccess());
		TripodEntity copy = new TripodEntity(pos, camera.getBlockState());
		copy.setLevel(test.getLevel());
		copy.loadWithComponents(saved, test.getLevel().registryAccess());
		test.assertTrue(copy.charge() == 5000 && copy.yaw() == camera.yaw(), "после перезагрузки мира другие заряд или поворот");
		var drops = Block.getDrops(camera.getBlockState(), test.getLevel(), pos, camera);
		test.assertTrue(drops.size() == 1 && Battery.charge(drops.getFirst()) == 5000, "выпало " + drops);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Things.BATTERY, 2));
		player.gameMode.useItemOn(player, test.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
		test.assertTrue(camera.charge() == TripodEntity.CAPACITY && player.getMainHandItem().getCount() == 1, "батарейка в стоящую камеру не вставилась");
		leave(test, player);
		test.succeed();
	}

	// ---------- планшет и камеры ----------

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 120)
	public void cameraInteractiveLightPingAnd15Limit(GameTestHelper test) {
		test.assertTrue(Tablets.MAX_CAMERAS == 15, "лимит камер изменился");
		Shared s = new Shared(test, 1);
		TripodEntity camera = s.camera;
		camera.setCharge(200);
		BlockPos pos = camera.getBlockPos();
		test.assertTrue(camera.toggleLight() && camera.light() && test.getLevel().getBlockState(pos).getValue(TripodBlock.LIT), "свет не включился");
		test.assertTrue(!camera.toggleLight() && !camera.light() && !test.getLevel().getBlockState(pos).getValue(TripodBlock.LIT), "свет не выключился");
		Vec3 lens = camera.lens();
		int[] signals = {0};
		Noise.listen((level, at, source, loudness) -> {
			if (at.equals(lens) && source == null && loudness >= 20) {
				signals[0]++;
			}
		});
		test.assertTrue(camera.ping() && signals[0] == 1, "нет шума у объектива");
		test.assertTrue(!camera.ping() && signals[0] == 1, "повторный сигнал без задержки");
		camera.toggleLight();
		long before = camera.emptyAt();
		test.runAfterDelay(22, () -> {
			test.assertTrue(camera.emptyAt() <= before - 20, "свет не расходует дополнительный заряд");
			camera.setCharge(0);
			test.assertTrue(!camera.light() && !camera.toggleLight() && !camera.ping(), "камера работает без заряда");
			test.assertTrue(!test.getLevel().getBlockState(pos).getValue(TripodBlock.LIT), "разряженный штатив светится");
			s.end();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void fifteenCamerasPerPerson(GameTestHelper test) {
		ServerPlayer owner = player(test, new BlockPos(1, 2, 6));
		ServerPlayer friend = player(test, new BlockPos(2, 2, 6));
		TripodEntity[] cameras = new TripodEntity[16];
		for (int i = 0; i < cameras.length; i++) {
			cameras[i] = camera(test, owner, new BlockPos(1 + i % 4, 2, 2 + i / 4), 0);
		}
		ItemStack tablet = give(owner, Things.TABLET);
		for (TripodEntity camera : cameras) {
			Tablets.link(owner, tablet, camera);
		}
		var data = Tablets.of(owner, tablet);
		test.assertTrue(data.cams.size() == 15 && cameras[14].number() == 15 && cameras[15].tablet() == null, "привязалось " + data.cams.size());
		ItemStack spare = new ItemStack(Things.TABLET);
		Tablets.link(owner, spare, cameras[15]);
		test.assertTrue(Tablets.of(owner, spare).cams.isEmpty(), "второй планшет дал шестнадцатую камеру");

		test.assertTrue(Tablets.turnOn(friend, tablet) == Tablets.Access.LOCKED, "чужой планшет открылся");
		Tablets.link(friend, tablet, cameras[15]);
		test.assertTrue(cameras[15].tablet() == null, "чужим планшетом удалось привязать камеру");
		ItemStack own = give(friend, Things.TABLET);
		Tablets.link(friend, own, cameras[0]);
		test.assertTrue(data.cams.size() == 15 && cameras[0].tablet().equals(data.id), "друг увёл мою камеру");
		test.assertTrue(Tablets.of(friend, own).cams.size() == 1, "друг не добавил себе мою камеру");
		Tablets.link(friend, own, cameras[15]);
		test.assertTrue(Tablets.of(friend, own).cams.size() == 2, "свободная камера не привязалась к другу");

		test.getLevel().destroyBlock(cameras[0].getBlockPos(), false);
		test.assertTrue(data.cams.size() == 14 && Tablets.of(friend, own).cams.size() == 1, "сломанная камера осталась на планшете");
		Tablets.link(owner, tablet, cameras[1]);
		test.assertTrue(data.cams.size() == 13 && cameras[1].tablet() == null && cameras[2].number() == 1, "повторное касание не отвязало");
		leave(test, owner, friend);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void deathFreesTabletInADay(GameTestHelper test) {
		ServerPlayer owner = player(test, AT);
		ServerPlayer friend = player(test, AT.east());
		ItemStack tablet = give(owner, Things.TABLET);
		Tablets.turnOn(owner, tablet);
		var data = Tablets.of(owner, tablet);
		tablet.use(test.getLevel(), owner, InteractionHand.MAIN_HAND);
		test.assertTrue(Watch.isOpen(owner), "планшет не открылся");
		ItemStack looted = tablet.copy();
		owner.kill();
		test.assertTrue(!Watch.isOpen(owner), "мёртвый всё ещё смотрит в планшет");
		friend.setItemInHand(InteractionHand.MAIN_HAND, looted);
		long now = test.getLevel().getGameTime();
		test.assertTrue(data.unlockAt == now + Things.DAY, "срок снятия " + (data.unlockAt - now));
		test.assertTrue(Tablets.turnOn(friend, looted) == Tablets.Access.LOCKED, "планшет открылся сразу после смерти");
		// переживает перезагрузку мира
		var registries = test.getLevel().registryAccess();
		GearState reloaded = GearState.load(GearState.of(test.getLevel().getServer()).save(new CompoundTag(), registries), registries);
		test.assertTrue(owner.getUUID().equals(reloaded.tablet(data.id, now + Things.DAY - 1).owner), "привязка пропала раньше времени");
		test.assertTrue(reloaded.tablet(data.id, now + Things.DAY).owner == null, "через день привязка осталась");
		data.unlockAt = now;
		test.assertTrue(Tablets.turnOn(friend, looted) == Tablets.Access.OK && data.owner.equals(friend.getUUID()), "ничей планшет не достался другу");
		leave(test, owner, friend);
		test.succeed();
	}

	// ---------- датчик ----------

	private static Entity stand(GameTestHelper test, EntityType<?> type, Vec3 at) {
		Entity entity = type.create(test.getLevel());
		entity.setNoGravity(true);
		entity.moveTo(at.x, at.y, at.z);
		test.getLevel().addFreshEntity(entity);
		return entity;
	}

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true)
	public void sensorIsHonest(GameTestHelper test) {
		// цель в небе висит в соседнем чанке, а датчик честно не видит тех, кто стоит в незагруженном
		ServerLevel level = test.getLevel();
		BlockPos beyond = test.absolutePos(new BlockPos(4, 2, 12));
		var chunk = new net.minecraft.world.level.ChunkPos(beyond);
		// отпускать нельзя: рядом в этой же пачке может стоять тест, который ещё ждёт свой чанк. После пачки движок отпустит всё сам
		level.setChunkForced(chunk.x, chunk.z, true);
		test.startSequence()
				.thenWaitUntil(() -> test.assertTrue(level.isPositionEntityTicking(beyond) && level.isPositionEntityTicking(test.absolutePos(new BlockPos(4, 2, 9))), "соседний чанк не загрузился"))
				.thenExecute(() -> sensor(test))
				.thenSucceed();
	}

	private static void sensor(GameTestHelper test) {
		ServerPlayer player = player(test, new BlockPos(1, 2, 1));
		ServerLevel level = test.getLevel();
		BlockPos at = new BlockPos(4, 2, 1);
		TripodEntity camera = camera(test, player, at, 0);     // смотрит на юг
		Vec3 front = test.absoluteVec(new Vec3(4.5, 2, 6.5));
		var cow = stand(test, EntityType.COW, front);
		var zombie = stand(test, EntityType.ZOMBIE, front);
		test.assertTrue(Alarms.sees(level, camera) == null, "датчик сработал на обычного моба или игрока");
		var intruder = Threats.of(ru.slaviki.horror.intruder.IntruderInit.TYPE.create(level));
		test.assertTrue(intruder != null && intruder.onCamera(), "Intruder камере безразличен");
		var threat = stand(test, EntityType.ARMOR_STAND, front);
		test.assertTrue(Alarms.sees(level, camera) == null, "датчик движения сработал на замершего");
		threat.xo = threat.getX() - .05;
		test.assertTrue(Alarms.sees(level, camera) == threat, "не видит угрозу перед собой");
		camera.turn(75);
		test.assertTrue(Alarms.sees(level, camera) == null, "видит за краем обзора");
		camera.turn(24);
		test.assertTrue(Alarms.sees(level, camera) == threat, "не видит у края кадра");
		camera.turn(180);
		test.assertTrue(Alarms.sees(level, camera) == null, "видит спиной");
		camera.turn(0);
		for (int x = 2; x < 7; x++) {
			for (int y = 2; y < 6; y++) {
				test.setBlock(new BlockPos(x, y, 4), Blocks.STONE);
			}
		}
		test.assertTrue(Alarms.sees(level, camera) == null, "видит сквозь стену");
		for (int x = 2; x < 7; x++) {
			for (int y = 2; y < 6; y++) {
				test.setBlock(new BlockPos(x, y, 4), Blocks.GLASS);
			}
		}
		test.assertTrue(Alarms.sees(level, camera) == threat, "не видит сквозь стекло");
		for (int x = 2; x < 7; x++) {
			for (int y = 2; y < 6; y++) {
				test.setBlock(new BlockPos(x, y, 4), Blocks.AIR);
			}
		}
		// дальность меряем вверх, в небо
		while (camera.pitch() != -30) {
			camera.nextTilt();
		}
		Vec3 sky = Vec3.directionFromRotation(-60, 0);
		Vec3 near = camera.lens().add(sky.scale(16)), far = camera.lens().add(sky.scale(20));
		threat.moveTo(near.x, near.y, near.z);
		threat.xo = threat.getX() - .05;
		test.assertTrue(Alarms.sees(level, camera) == threat, "не видит в 16 блоках: чанк готов " + level.isPositionEntityTicking(threat.blockPosition())
				+ ", луч чист " + ru.slaviki.horror.intruder.Sight.clear(level, camera.lens().add(sky), threat.getEyePosition()) + ", цель " + threat.position() + ", наклон " + camera.pitch());
		threat.moveTo(far.x, far.y, far.z);
		threat.xo = threat.getX() - .05;
		test.assertTrue(Alarms.sees(level, camera) == null, "видит дальше 18 блоков");
		cow.discard();
		zombie.discard();
		threat.discard();
		leave(test, player);
	}

	/** Настоящая цепочка: датчик, писк, номер камеры, пауза 20 секунд */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 700)
	public void tabletBeepsForOwnerAndNeighbours(GameTestHelper test) {
		ServerPlayer owner = player(test, new BlockPos(1, 2, 1));
		ServerPlayer friend = player(test, new BlockPos(2, 2, 1));
		TripodEntity camera = camera(test, owner, new BlockPos(4, 2, 1), 0);
		ItemStack tablet = give(owner, Things.TABLET);
		Tablets.link(owner, tablet, camera);
		var data = Tablets.of(owner, tablet);
		var threat = stand(test, EntityType.ARMOR_STAND, test.absoluteVec(new Vec3(4.5, 2, 6.5)));
		// ходит туда-сюда перед камерой: замершего датчик не видит
		for (int x = 1; x < 8; x++) {
			test.setBlock(new BlockPos(x, 1, 6), Blocks.STONE);
		}
		threat.setNoGravity(false);
		test.onEachTick(() -> threat.setDeltaMovement(test.getLevel().getGameTime() / 10 % 2 == 0 ? .1 : -.1, threat.getDeltaMovement().y, 0));
		sent(owner);
		sent(friend);
		long[] first = {0};
		test.runAfterDelay(15, () -> {
			first[0] = data.alarmAt;
			test.assertTrue(first[0] > 0 && data.cams.getFirst().alarmAt == first[0], "датчик молчит");
			test.assertTrue(heard(owner, Things.TABLET_ALARM), "хозяин не услышал писк");
			test.assertTrue(heard(friend, Things.TABLET_ALARM), "сосед не услышал писк");
		});
		test.runAfterDelay(390, () -> test.assertTrue(data.alarmAt == first[0], "пискнул раньше 20 секунд"));
		test.runAfterDelay(430, () -> {
			long pause = data.alarmAt - first[0];
			test.assertTrue(pause >= Alarms.PAUSE && pause <= Alarms.PAUSE + 20, "второй сигнал через " + pause);
			Battery.drain(tablet, TabletItem.CAPACITY);
		});
		test.runAfterDelay(690, () -> {
			threat.discard();
			leave(test, owner, friend);
			test.succeed();
		});
	}

	/** Зверь: только если идёт, только близко, и не чей-то питомец. Пищит планшет и датчик на стене, сам датчик замолкает. */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_sensor")
	public void movingAnimalRingsWallSensor(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		ServerPlayer owner = player(test, new BlockPos(1, 2, 1));
		TripodEntity camera = camera(test, owner, new BlockPos(4, 2, 1), 0);
		ItemStack tablet = give(owner, Things.TABLET);
		Tablets.link(owner, tablet, camera);
		var data = Tablets.of(owner, tablet);
		test.setBlock(new BlockPos(1, 3, 0), Blocks.STONE);
		BlockPos wall = new BlockPos(1, 3, 1);
		test.setBlock(wall, Things.SENSOR_BLOCK.defaultBlockState().setValue(SensorBlock.FACING, Direction.SOUTH));
		var pig = (net.minecraft.world.entity.animal.Pig) stand(test, EntityType.PIG, test.absoluteVec(new Vec3(4.5, 2, 5.5)));
		pig.setNoAi(true);
		sent(owner);
		for (int x = 1; x < 8; x++) {
			for (int z = 3; z < 8; z++) {
				test.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
		boolean[] walks = {false};
		test.onEachTick(() -> {
			if (walks[0] && pig.getNavigation().isDone()) {
				Vec3 to = test.absoluteVec(new Vec3(pig.getX() > test.absoluteVec(new Vec3(4.5, 0, 0)).x ? 2.5 : 6.5, 2, 5.5));
				pig.getNavigation().moveTo(to.x, to.y, to.z, 1);
			}
		});
		test.runAfterDelay(30, () -> {
			test.assertTrue(data.alarmAt == 0 && level.getBlockState(test.absolutePos(wall)).getValue(SensorBlock.BLINKS) == 0, "сигнал на стоящую свинью");
			double x = pig.getX();
			pig.xo = x - .05;
			test.assertTrue(Alarms.moves(level, camera) == pig, "не видит идущую свинью");
			pig.setCustomName(Component.literal("Хрю"));
			test.assertTrue(Alarms.moves(level, camera) == null, "сигнал на питомца с именем");
			pig.setCustomName(null);
			Vec3 at = pig.position();
			pig.setPos(at.x, at.y, at.z + 12);
			pig.xo = pig.getX() - .05;
			test.assertTrue(Alarms.moves(level, camera) == null, "видит зверя дальше 10 блоков");
			pig.setPos(at.x, at.y, at.z);
			pig.setNoAi(false);
			pig.setNoGravity(false);
			walks[0] = true;
		});
		test.runAfterDelay(80, () -> {
			test.assertTrue(data.alarmAt > 0, "камера не заметила зверя");
			test.assertTrue(heard(owner, Things.SENSOR), "датчик на стене молчит");
		});
		test.runAfterDelay(150, () -> {
			test.assertTrue(level.getBlockState(test.absolutePos(wall)).getValue(SensorBlock.BLINKS) == 0, "датчик залип");
			pig.discard();
			leave(test, owner);
			test.succeed();
		});
	}

	/** Крутит только свою включённую камеру, на полный круг, наклон не выходит за края */
	@GameTest(template = EMPTY_STRUCTURE)
	public void ownerTurnsCamera(GameTestHelper test) {
		ServerPlayer owner = player(test, AT), friend = player(test, AT.east());
		TripodEntity camera = camera(test, owner, new BlockPos(4, 2, 1), 0);
		ItemStack tablet = give(owner, Things.TABLET);
		Tablets.link(owner, tablet, camera);
		Watch.aim(owner, 90, 0);
		test.assertTrue(camera.yaw() == 0, "повернул закрытым планшетом");
		tablet.use(test.getLevel(), owner, InteractionHand.MAIN_HAND);
		Watch.watch(owner, 0);
		for (int yaw = 0; yaw <= 360; yaw += 45) {
			Watch.aim(owner, yaw, 0);
			test.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(camera.yaw() - yaw)) < .01, "поворот " + yaw + " дал " + camera.yaw());
		}
		Watch.aim(owner, 10, 99);
		test.assertTrue(camera.pitch() == 75, "наклон вниз " + camera.pitch());
		Watch.aim(owner, 10, -99);
		test.assertTrue(camera.pitch() == -60 && Tablets.of(owner, tablet).cams.getFirst().pitch == -60, "наклон вверх " + camera.pitch());
		Watch.aim(owner, Float.NaN, 0);
		Watch.aim(friend, 200, 0);
		test.assertTrue(camera.yaw() == 10, "камеру повернул посторонний или мусор из сети");
		leave(test, owner, friend);
		test.succeed();
	}

	// ---------- общие камеры ----------

	/** Всё, что нужно для проверок общих камер: хозяин, друзья и одна камера, которая есть у каждого под первым номером */
	private static final class Shared {
		final GameTestHelper test;
		final ServerPlayer[] who;
		final ItemStack[] tablets;
		final TripodEntity camera;

		Shared(GameTestHelper test, int people) {
			this.test = test;
			who = new ServerPlayer[people];
			tablets = new ItemStack[people];
			for (int i = 0; i < people; i++) {
				who[i] = player(test, new BlockPos(1 + i, 2, 6));
			}
			camera = GearTests.camera(test, who[0], new BlockPos(4, 2, 1), 0);
			for (int i = 0; i < people; i++) {
				tablets[i] = give(who[i], Things.TABLET);
				Tablets.link(who[i], tablets[i], camera);
			}
		}

		void watch(int i) {
			if (!Watch.isOpen(who[i])) {
				tablets[i].use(test.getLevel(), who[i], InteractionHand.MAIN_HAND);
			}
			test.assertTrue(Watch.watch(who[i], 0), "не включилась у " + i);
		}

		/** Первым за камеру берётся этот человек, и дальше сервер слушается его одного: это видят все смотрящие */
		void drives(int driver, String when) {
			for (int n = 0; n < who.length; n++) {
				int i = n == 0 ? driver : n <= driver ? n - 1 : n;
				ServerPlayer seen = Watch.driver(who[i]);
				test.assertTrue(seen == null || seen == who[driver], when + ": у " + i + " управляет не тот");
				float before = camera.yaw(), want = before + 20 + i;
				Watch.aim(who[i], want, 0);
				boolean turned = Math.abs(net.minecraft.util.Mth.wrapDegrees(camera.yaw() - want)) < .01;
				test.assertTrue(turned == (i == driver) && (turned || camera.yaw() == before), when + ": поворот от " + i + (turned ? " прошёл" : " не прошёл"));
			}
			test.assertTrue(Watch.driver(who[driver]) == who[driver], when + ": никто не управляет");
		}

		void end() {
			test.getLevel().destroyBlock(camera.getBlockPos(), false);
			leave(test, who);
			test.succeed();
		}
	}

	/** Камеру хозяина добавляет друг и убирает у себя. У хозяина ничего не меняется, а если убрал хозяин - она остаётся другу */
	@GameTest(template = EMPTY_STRUCTURE)
	public void anyoneSharesCamera(GameTestHelper test) {
		Shared s = new Shared(test, 2);
		TripodEntity own = camera(test, s.who[1], new BlockPos(6, 2, 1), 0);
		s.who[1].setItemInHand(InteractionHand.MAIN_HAND, s.tablets[1]);
		Tablets.link(s.who[1], s.tablets[1], own);
		var owner = Tablets.of(s.who[0], s.tablets[0]);
		var friend = Tablets.of(s.who[1], s.tablets[1]);
		test.assertTrue(owner.cams.size() == 1 && friend.cams.size() == 2 && s.camera.tablet().equals(owner.id) && s.camera.number() == 1 && own.number() == 2, "добавилась не так");
		s.camera.aim(33, 1);
		s.camera.setCharge(7000);
		for (var tablet : List.of(owner, friend)) {
			var cam = tablet.cams.getFirst();
			test.assertTrue(cam.yaw == 33 && cam.pitch == 15 && cam.emptyAt == s.camera.emptyAt(), "поворот и заряд дошли не до всех");
		}
		Tablets.link(s.who[1], s.tablets[1], s.camera);
		test.assertTrue(friend.cams.size() == 1 && owner.cams.size() == 1 && s.camera.tablet().equals(owner.id), "друг убрал у себя, а пропала у хозяина");
		test.assertTrue(own.number() == 1, "номер собственной камеры друга не сдвинулся");
		Tablets.link(s.who[1], s.tablets[1], s.camera);
		Tablets.link(s.who[0], s.tablets[0], s.camera);
		test.assertTrue(owner.cams.isEmpty() && friend.cams.size() == 2 && s.camera.tablet().equals(friend.id) && s.camera.number() == 2, "хозяин убрал, и друг остался без камеры");
		test.assertTrue(friend.cams.get(1).yaw == 33 && !friend.cams.get(1).guest, "перешла не целиком");
		Tablets.link(s.who[1], s.tablets[1], s.camera);
		test.assertTrue(friend.cams.size() == 1 && s.camera.tablet() == null && s.camera.number() == 0, "камера числится за тем, кто её убрал");
		// второй свой планшет камеру забирает, а не множит
		Tablets.link(s.who[0], s.tablets[0], s.camera);
		ItemStack spare = new ItemStack(Things.TABLET);
		Tablets.link(s.who[0], spare, s.camera);
		test.assertTrue(owner.cams.isEmpty() && Tablets.of(s.who[0], spare).cams.size() == 1, "у одного человека камера на двух планшетах");
		test.getLevel().destroyBlock(own.getBlockPos(), false);
		s.end();
	}

	/** Полный список: отказ, и ни у кого ничего не поменялось. Чужие камеры считаются вместе со своими */
	@GameTest(template = EMPTY_STRUCTURE)
	public void fullListRefusesFriendsCamera(GameTestHelper test) {
		Shared s = new Shared(test, 2);
		var friend = Tablets.of(s.who[1], s.tablets[1]);
		// Shared уже добавил одну камеру обоим игрокам.
		test.getLevel().destroyBlock(s.camera.getBlockPos(), false);
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				test.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
		TripodEntity[] more = new TripodEntity[Tablets.MAX_CAMERAS + 1];
		for (int i = 0; i < more.length; i++) {
			int owner = i < 4 ? 0 : 1;
			more[i] = camera(test, s.who[owner], new BlockPos(1 + i % 4, 2, 2 + i / 4), 0);
			Tablets.link(s.who[owner], s.tablets[owner], more[i]);
		}
		for (int i = 0; i < 3; i++) {
			Tablets.link(s.who[1], s.tablets[1], more[i]);
		}
		test.assertTrue(friend.cams.size() == Tablets.MAX_CAMERAS, "в списке " + friend.cams.size());
		sent(s.who[1]);
		Component said = Tablets.link(s.who[1], s.tablets[1], more[3]);
		test.assertTrue(said.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text && text.getKey().equals("message.slaviki_gear.too_many"), "ответ: " + said);
		test.assertTrue(heard(s.who[1], Things.TABLET_DENIED), "отказ не слышно");
		test.assertTrue(friend.cams.size() == Tablets.MAX_CAMERAS && friend.index(more[3].where()) < 0 && Tablets.of(s.who[0], s.tablets[0]).index(more[3].where()) == 3, "после отказа списки изменились");
		for (TripodEntity camera : more) {
			test.getLevel().destroyBlock(camera.getBlockPos(), false);
		}
		s.end();
	}

	/** Списки переживают перезапуск вместе с порядком, а сохранение 1.0 читается как было */
	@GameTest(template = EMPTY_STRUCTURE)
	public void sharedListSurvivesRestart(GameTestHelper test) {
		var registries = test.getLevel().registryAccess();
		Shared s = new Shared(test, 2);
		TripodEntity own = camera(test, s.who[1], new BlockPos(6, 2, 1), 70);
		Tablets.link(s.who[1], s.tablets[1], own);
		s.camera.aim(41, 2);
		var before = Tablets.of(s.who[1], s.tablets[1]);
		before.cams.getFirst().alarmAt = 77;
		GearState state = GearState.of(test.getLevel().getServer());
		CompoundTag saved = state.save(new CompoundTag(), registries);
		GearState loaded = GearState.load(saved, registries);
		var after = loaded.tablet(before.id, 0);
		test.assertTrue(after.cams.size() == 2 && after.cams.getFirst().pos.equals(s.camera.where()) && after.cams.getFirst().guest && after.cams.get(1).pos.equals(own.where()) && !after.cams.get(1).guest, "порядок или хозяин потерялись");
		var cam = after.cams.getFirst();
		test.assertTrue(cam.yaw == 41 && cam.pitch == 30 && cam.emptyAt == s.camera.emptyAt() && cam.alarmAt == 77, "потерялись данные общей камеры");
		test.assertTrue(loaded.home(s.camera.where()).id.equals(Tablets.of(s.who[0], s.tablets[0]).id), "хозяин сменился");
		test.assertTrue(loaded.save(new CompoundTag(), registries).equals(saved), "второе сохранение отличается от первого");
		// старый ключ держит только свои камеры: сборка 1.0 прочла бы его как раньше
		CompoundTag tablet = null;
		for (var one : saved.getList("tablets", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
			tablet = ((CompoundTag) one).getUUID("id").equals(before.id) ? (CompoundTag) one : tablet;
		}
		test.assertTrue(tablet.getList("cams", net.minecraft.nbt.Tag.TAG_COMPOUND).size() == 1 && tablet.getList("guests", net.minecraft.nbt.Tag.TAG_COMPOUND).size() == 1, "общая камера попала в старый ключ");

		// сохранение 1.0, собранное руками по её коду
		UUID id = UUID.randomUUID(), owner = UUID.randomUUID();
		CompoundTag old = new CompoundTag(), one = new CompoundTag();
		old.putUUID("world", UUID.randomUUID());
		one.putUUID("id", id);
		one.putUUID("owner", owner);
		one.putString("name", "Вася");
		one.putLong("unlock", 0);
		one.putLong("alarm", 5);
		var cams = new net.minecraft.nbt.ListTag();
		for (int i = 0; i < 3; i++) {
			CompoundTag tag = new CompoundTag();
			tag.putString("dim", "minecraft:overworld");
			tag.putLong("pos", new BlockPos(i, 64, -i).asLong());
			tag.putFloat("yaw", 10 * i);
			tag.putFloat("pitch", 15);
			tag.putLong("empty", 1000 + i);
			tag.putLong("alarm", i);
			cams.add(tag);
		}
		one.put("cams", cams);
		var list = new net.minecraft.nbt.ListTag();
		list.add(one);
		old.put("tablets", list);
		old.put("markers", new net.minecraft.nbt.ListTag());
		old.put("tapes", new net.minecraft.nbt.ListTag());
		GearState migrated = GearState.load(old, registries);
		var kept = migrated.tablet(id, 0);
		test.assertTrue(kept.owner.equals(owner) && kept.ownerName.equals("Вася") && kept.cams.size() == 3 && kept.cams.stream().noneMatch(c -> c.guest), "камеры 1.0 не на месте");
		test.assertTrue(kept.cams.get(2).pos.pos().equals(new BlockPos(2, 64, -2)) && kept.cams.get(2).yaw == 20 && kept.cams.get(2).emptyAt == 1002, "данные камеры 1.0 потерялись");
		test.assertTrue(migrated.save(new CompoundTag(), registries).equals(old), "сохранение 1.0 без общих камер записалось иначе");
		test.getLevel().destroyBlock(own.getBlockPos(), false);
		s.end();
	}

	/** Смотреть могут все, а управляет тот, кто первым повернул камеру, а не первым её открыл. Отпустил или вышел - камера свободна */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200)
	public void firstToTurnDrives(GameTestHelper test) {
		Shared s = new Shared(test, 3);
		s.watch(1);
		s.watch(0);
		s.watch(2);
		test.assertTrue(Watch.driver(s.who[1]) == null, "только открыл, а уже управляет");
		s.drives(2, "открыл последним, повернул первым");
		test.runAfterDelay(20, () -> {
			s.drives(2, "через секунду");
			Watch.unwatch(s.who[2]);
			test.assertTrue(Watch.driver(s.who[0]) == null, "вышел из камеры и держит её");
			s.drives(0, "первый выключил камеру");
			s.watch(2);
			s.drives(0, "первый вернулся, но камера уже занята");
			Watch.close(s.who[0]);
			s.drives(1, "второй закрыл планшет");
			s.watch(0);
			TripodEntity other = camera(test, s.who[1], new BlockPos(6, 2, 1), 0);
			s.who[1].setItemInHand(InteractionHand.MAIN_HAND, s.tablets[1]);
			Tablets.link(s.who[1], s.tablets[1], other);
			test.assertTrue(Watch.watch(s.who[1], 1), "вторая камера не включилась");
			test.assertTrue(Watch.driver(s.who[1]) == null && Watch.driver(s.who[0]) == null, "ушёл на другую камеру и держит прежнюю");
			test.getLevel().destroyBlock(other.getBlockPos(), false);
			s.end();
		});
	}

	/** Управляющий пропал любым способом - руль у следующего */
	private static void released(GameTestHelper test, String how, java.util.function.Consumer<Shared> lose) {
		Shared s = new Shared(test, 2);
		s.watch(0);
		s.watch(1);
		s.drives(0, "до");
		test.runAfterDelay(5, () -> lose.accept(s));
		test.runAfterDelay(9, () -> {
			s.drives(1, how);
			s.end();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void deathPassesTheWheel(GameTestHelper test) {
		released(test, "погиб", s -> s.who[0].kill());
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void quittingPassesTheWheel(GameTestHelper test) {
		released(test, "вышел из игры", s -> quit(s.who[0]));
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void deadTabletPassesTheWheel(GameTestHelper test) {
		released(test, "планшет сел", s -> Battery.drain(s.tablets[0], TabletItem.CAPACITY));
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void lostTabletPassesTheWheel(GameTestHelper test) {
		released(test, "планшет выпал из рук", s -> s.who[0].setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void otherWorldPassesTheWheel(GameTestHelper test) {
		// порталы с 1.0 закрыты, но моды и команды двигают игроков и мимо них: достаточно того, что мир у него другой
		ServerLevel nether = test.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER);
		released(test, "ушёл в другое измерение", s -> {
			s.who[0].setServerLevel(nether);
			test.runAfterDelay(3, () -> s.who[0].setServerLevel(test.getLevel()));
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void unlinkingPassesTheWheel(GameTestHelper test) {
		released(test, "убрал камеру у себя", s -> Tablets.link(s.who[0], s.tablets[0], s.camera));
	}

	/** Отпустил кнопки: пять секунд камера ещё его, потом её берёт любой, а прежний уже не мешает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300)
	public void lettingGoFreesTheWheel(GameTestHelper test) {
		Shared s = new Shared(test, 2);
		s.watch(0);
		s.watch(1);
		s.drives(0, "повернул первым");
		test.runAfterDelay(Watch.SILENT - 10, () -> test.assertTrue(Watch.driver(s.who[1]) == s.who[0], "камера отобрана раньше времени"));
		test.runAfterDelay(Watch.SILENT + 10, () -> {
			test.assertTrue(Watch.driver(s.who[1]) == null, "отпустил, а камера занята");
			s.drives(1, "взял свободную");
			s.end();
		});
	}

	/** Камеры не стало: у всех погасла, никто ничем не управляет, планшеты живы */
	private static void vanished(GameTestHelper test, String how, java.util.function.Consumer<Shared> lose) {
		Shared s = new Shared(test, 2);
		s.watch(0);
		s.watch(1);
		test.runAfterDelay(5, () -> lose.accept(s));
		test.runAfterDelay(20, () -> {
			for (int i = 0; i < 2; i++) {
				test.assertTrue(Watch.isOpen(s.who[i]) && Watch.camera(s.who[i]) == null && Watch.driver(s.who[i]) == null, how + ": у " + i + " картинка осталась");
				float yaw = s.camera.yaw();
				Watch.aim(s.who[i], yaw + 90, 0);
				test.assertTrue(s.camera.yaw() == yaw, how + ": камеры нет, а она крутится");
			}
			boolean listed = !Tablets.of(s.who[0], s.tablets[0]).cams.isEmpty() || !Tablets.of(s.who[1], s.tablets[1]).cams.isEmpty();
			test.assertTrue(listed == how.equals("села"), how + ": в списках не то");
			test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(s.camera.getBlockPos()).inflate(4)).forEach(Entity::discard);
			s.end();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void deadCameraFreesEveryone(GameTestHelper test) {
		vanished(test, "села", s -> s.camera.setCharge(0));
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void takenCameraFreesEveryone(GameTestHelper test) {
		vanished(test, "сняли", s -> test.getLevel().destroyBlock(s.camera.getBlockPos(), true));
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void smashedCameraFreesEveryone(GameTestHelper test) {
		vanished(test, "разбили", s -> {
			sent(s.who[1]);
			Alarms.smash(test.getLevel(), s.camera);
			test.runAfterDelay(2, () -> test.assertTrue(heard(s.who[1], Things.TABLET_OFF), "друг, у которого она в списке, не узнал"));
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void eatenCameraFreesEveryone(GameTestHelper test) {
		vanished(test, "съели", s -> {
			s.camera.grip(test.getLevel().getGameTime() + 2);
			for (int i = 0; i < 2; i++) {
				float yaw = s.camera.yaw();
				Watch.aim(s.who[i], yaw + 50, 0);
				test.assertTrue(s.camera.yaw() == yaw, "камеру держит он, а её повернули с планшета");
			}
			s.camera.behead();
			Alarms.bitten(test.getLevel(), s.camera);
		});
	}

	/** Камера увидела угрозу: пищат планшеты у обоих, и у каждого отмечена своя запись */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
	public void sharedCameraWarnsBoth(GameTestHelper test) {
		Shared s = new Shared(test, 2);
		var threat = stand(test, EntityType.ARMOR_STAND, test.absoluteVec(new Vec3(4.5, 2, 5.5)));
		for (int x = 1; x < 8; x++) {
			test.setBlock(new BlockPos(x, 1, 5), Blocks.STONE);
		}
		threat.setNoGravity(false);
		test.onEachTick(() -> threat.setDeltaMovement(test.getLevel().getGameTime() / 10 % 2 == 0 ? .1 : -.1, threat.getDeltaMovement().y, 0));
		test.runAfterDelay(30, () -> {
			for (int i = 0; i < 2; i++) {
				var tablet = Tablets.of(s.who[i], s.tablets[i]);
				test.assertTrue(tablet.alarmAt > 0 && tablet.cams.getFirst().alarmAt == tablet.alarmAt, "планшет " + i + " молчит");
			}
			threat.discard();
			s.end();
		});
	}

	/** Рывки картинки: чем он ближе, тем их больше, но никогда не чаще предела, и между ними всегда есть чистый кадр */
	@GameTest(template = EMPTY_STRUCTURE)
	public void glitchesGrowButNeverStrobe(GameTestHelper test) {
		int last = -1;
		for (double blocks : new double[]{29, 24, 12, 6, 3}) {
			var glitch = new ru.slaviki.horror.gear.client.Glitch(5);
			int starts = 0, began = glitch.began(), clean = 0, negatives = 0;
			boolean dark = false;
			for (int i = 0; i < 20 * 600; i++) {
				glitch.tick((float) (1 - blocks / 30));
				if (glitch.began() != began) {
					test.assertTrue(starts == 0 || glitch.began() - began >= ru.slaviki.horror.gear.client.Glitch.GAP, "рывки через " + (glitch.began() - began) + " тиков");
					began = glitch.began();
					starts++;
				}
				clean += glitch.tear() == 0 ? 1 : 0;
				negatives += glitch.negative() && !dark ? 1 : 0;
				dark = glitch.negative();
				test.assertTrue(glitch.ghost() < .5f && Math.abs(glitch.tear()) <= 1, "призрак плотнее живого кадра");
			}
			System.out.printf("[Glitch] %.0f блоков: рывков в минуту %.1f, чистых кадров %d%%, негативов в минуту %.1f%n", blocks, starts / 10f, clean / 120, negatives / 10f);
			test.assertTrue(starts > last && clean > 20 * 600 * .4, "на " + blocks + " блоках рывков " + starts + ", чистых тиков " + clean);
			last = starts;
		}
		test.succeed();
	}

	/** Разбитая камера: предмет с мёртвой батарейкой, щелчок слышит только хозяин */
	@GameTest(template = EMPTY_STRUCTURE)
	public void smashedCameraTellsOwnerOnly(GameTestHelper test) {
		ServerPlayer owner = player(test, AT), friend = player(test, AT.east());
		TripodEntity camera = camera(test, owner, new BlockPos(4, 2, 1), 0);
		ItemStack tablet = give(owner, Things.TABLET);
		Tablets.link(owner, tablet, camera);
		sent(owner);
		sent(friend);
		Alarms.smash(test.getLevel(), camera);
		test.assertTrue(Tablets.of(owner, tablet).cams.isEmpty(), "камера осталась на планшете");
		var own = sent(owner);
		test.assertTrue(own.stream().anyMatch(p -> p instanceof ClientboundSoundPacket s && s.getSound().value() == Things.TABLET_OFF), "хозяин не узнал");
		test.assertTrue(!heard(friend, Things.TABLET_OFF), "сосед услышал чужой планшет");
		var drops = test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(camera.getBlockPos()).inflate(3), e -> e.getItem().is(Things.CAMERA_ITEM));
		test.assertTrue(drops.size() == 1 && Battery.charge(drops.getFirst().getItem()) == 0, "выпало " + drops);
		drops.forEach(Entity::discard);
		leave(test, owner, friend);
		test.succeed();
	}

	// ---------- взгляд из камеры ----------

	/** Камера в 40 чанках: приходят её чанки, существа и звуки, свои чанки на месте, у соседа ничего не меняется */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "watch")
	public void farCameraLoadsItsPlace(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		ServerPlayer owner = player(test, AT);
		ServerPlayer friend = player(test, AT.east());
		BlockPos far = test.absolutePos(AT).offset(640, 40, 640);
		ChunkPos there = new ChunkPos(far);
		level.getChunk(far);
		TripodEntity camera = camera(level, owner, far, 0);
		ItemStack tablet = give(owner, Things.TABLET);
		Tablets.link(owner, tablet, camera);
		tablet.use(level, owner, InteractionHand.MAIN_HAND);
		test.assertTrue(!Watch.watch(owner, 1) && Watch.watch(owner, 0), "камера не включилась");
		test.assertTrue(!Watch.watch(friend, 0), "сосед включил чужую камеру");
		List<Object> got = new ArrayList<>();
		List<Object> friendGot = new ArrayList<>();
		Entity[] cow = {null};
		boolean[] watching = {true};
		ChunkPos home = owner.chunkPosition();
		test.onEachTick(() -> {
			got.addAll(sent(owner));
			friendGot.addAll(sent(friend));
			if (!owner.hasDisconnected()) {
				owner.connection.handleChunkBatchReceived(new ServerboundChunkBatchReceivedPacket(64));
				friend.connection.handleChunkBatchReceived(new ServerboundChunkBatchReceivedPacket(64));
			}
		});
		test.runAfterDelay(100, () -> {
			cow[0] = EntityType.COW.create(level);
			cow[0].setNoGravity(true);
			cow[0].moveTo(far.getX() + 3, far.getY(), far.getZ() + 6);
			level.addFreshEntity(cow[0]);
			level.playSound(null, far.south(3), SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1, 1);
		});
		test.runAfterDelay(200, () -> {
			test.assertTrue(owner.getChunkTrackingView().contains(there) && owner.getChunkTrackingView().contains(home), "сервер забыл чанк камеры или свой");
			long chunks = got.stream().filter(p -> p instanceof ClientboundLevelChunkWithLightPacket c && there.getChessboardDistance(new ChunkPos(c.getX(), c.getZ())) <= Watch.RADIUS).count();
			test.assertTrue(chunks >= 60, "чанков у камеры пришло " + chunks);
			test.assertTrue(got.stream().noneMatch(p -> p instanceof ClientboundLevelChunkWithLightPacket c && new ChunkPos(c.getX(), c.getZ()).getChessboardDistance(there) > Watch.RADIUS + 1
					&& new ChunkPos(c.getX(), c.getZ()).getChessboardDistance(home) > 34), "пришли лишние чанки");
			test.assertTrue(got.stream().anyMatch(p -> p instanceof ClientboundAddEntityPacket a && a.getId() == cow[0].getId()), "не видно, кто ходит у камеры");
			test.assertTrue(got.stream().anyMatch(p -> p instanceof ClientboundSoundPacket s && s.getSound().value() == SoundEvents.ANVIL_LAND), "не слышно, что у камеры");
			test.assertTrue(!friend.getChunkTrackingView().contains(there), "соседу тоже грузится чужая камера");
			test.assertTrue(friendGot.stream().noneMatch(p -> p instanceof ClientboundSoundPacket s && s.getSound().value() == SoundEvents.ANVIL_LAND), "сосед слышит чужую камеру");
			got.clear();
			owner.hurt(level.damageSources().generic(), 1);
			watching[0] = Watch.isOpen(owner);
		});
		test.runAfterDelay(205, () -> {
			test.assertTrue(!watching[0], "урон не закрыл планшет");
			test.assertTrue(!owner.getChunkTrackingView().contains(there) && owner.getChunkTrackingView().contains(home), "чанки не вернулись");
			test.assertTrue(got.stream().anyMatch(p -> p instanceof ClientboundForgetLevelChunkPacket f && f.pos().equals(there)), "клиенту не сказали забыть чанк");
			test.assertTrue(got.stream().noneMatch(p -> p instanceof ClientboundLevelChunkWithLightPacket c && c.getX() == home.x && c.getZ() == home.z), "свой чанк прислали заново");
			cow[0].discard();
		});
		test.runAfterDelay(500, () -> {
			test.assertTrue(!level.isLoaded(far), "чанк у камеры остался загружен");
			leave(test, owner, friend);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 600, batch = "watch")
	public void leavingMidWatchCleansUp(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		ServerPlayer owner = player(test, AT);
		BlockPos far = test.absolutePos(AT).offset(-640, 40, 0);
		level.getChunk(far);
		TripodEntity camera = camera(level, owner, far, 0);
		ItemStack tablet = give(owner, Things.TABLET);
		Tablets.link(owner, tablet, camera);
		tablet.use(level, owner, InteractionHand.MAIN_HAND);
		Watch.watch(owner, 0);
		var data = Tablets.of(owner, tablet);
		test.runAfterDelay(40, () -> {
			test.assertTrue(level.isLoaded(far), "чанк не загрузился");
			level.destroyBlock(far, false);
			test.assertTrue(data.cams.isEmpty(), "камера не пропала с планшета");
		});
		test.runAfterDelay(45, () -> {
			test.assertTrue(Watch.isOpen(owner) && Watch.center(owner) == null, "картинка со сломанной камеры");
			TripodEntity again = camera(level, owner, far, 0);
			owner.setItemInHand(InteractionHand.MAIN_HAND, tablet);
			Tablets.link(owner, tablet, again);
			Watch.watch(owner, 0);
			test.assertTrue(Watch.center(owner) != null, "не включилась заново");
			quit(owner);     // вышел, не закрыв планшет
		});
		test.runAfterDelay(500, () -> {
			test.assertTrue(!level.isLoaded(far), "после выхода игрока чанк остался загружен");
			test.assertTrue(!Watch.isOpen(owner), "планшет вышедшего остался открыт");
			test.succeed();
		});
	}

	// ---------- карта ----------

	private static Navigator.Friend circle(ServerPlayer viewer, ServerPlayer friend) {
		return Navigator.around(viewer).stream().filter(f -> f.id().equals(friend.getUUID())).findFirst().orElse(null);
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "map")
	public void friendsAreApproximate(GameTestHelper test) {
		var server = test.getLevel().getServer();
		ServerPlayer viewer = player(test, AT);
		ServerPlayer friend = player(test, AT.east(3));
		give(viewer, Things.TABLET);
		Navigator.update(server);
		test.assertTrue(circle(viewer, friend) == null, "видно друга без прибора");
		ItemStack tablet = give(friend, Things.TABLET);
		int exact = 0;
		for (int i = 0; i < 200; i++) {
			Navigator.update(server);
			var seen = circle(viewer, friend);
			test.assertTrue(seen != null && circle(viewer, viewer) == null, "видно " + Navigator.around(viewer));
			double off = Math.hypot(seen.x() - friend.getX(), seen.z() - friend.getZ());
			test.assertTrue(off < Navigator.RADIUS, "друг вне своего круга: " + off);
			exact += off < 3 ? 1 : 0;
		}
		test.assertTrue(exact < 20, "центр круга выдаёт точное место");
		Battery.drain(tablet, TabletItem.CAPACITY);
		Navigator.update(server);
		test.assertTrue(circle(viewer, friend) == null, "видно друга с севшим планшетом");
		leave(test, viewer, friend);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void markerNamesColoursAndDies(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		ServerPlayer player = player(test, AT.north(2));
		ServerPlayer friend = player(test, AT.north(1));
		test.setBlock(AT.below(), Blocks.STONE);
		BlockPos pos = test.absolutePos(AT);
		ItemStack stack = give(player, Things.MARKER_ITEM);
		stack.useOn(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false)));
		MarkerEntity marker = (MarkerEntity) level.getBlockEntity(pos);
		test.assertTrue(!marker.sign(friend, "моё"), "метку подписал чужой");
		test.assertTrue(marker.sign(player, "  Дом у реки, левый берег, старая мельница ") && marker.name().length() <= MarkerEntity.NAME, "имя: " + marker.name());
		test.assertTrue(!marker.sign(player, "ещё раз"), "имя поменялось второй раз");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.YELLOW_DYE));
		player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
		GearState state = GearState.of(level.getServer());
		var known = state.markers().stream().filter(m -> m.pos().equals(GlobalPos.of(level.dimension(), pos))).findFirst().orElseThrow();
		test.assertTrue(known.color() == MarkerBlock.Color.YELLOW.rgb && known.name().equals(marker.name()), "на карте " + known);
		test.assertTrue(known.emptyAt() - level.getGameTime() == MarkerEntity.CAPACITY, "живёт " + (known.emptyAt() - level.getGameTime()));
		var drops = Block.getDrops(level.getBlockState(pos), level, pos, marker);
		test.assertTrue(drops.getFirst().get(DataComponents.CUSTOM_NAME).getString().equals(marker.name()), "имя не ушло с предметом");
		level.destroyBlock(pos, false);
		test.assertTrue(state.markers().stream().noneMatch(m -> m.pos().pos().equals(pos)), "снятая метка осталась на карте");
		ItemStack named = give(player, Things.MARKER_ITEM);
		named.set(DataComponents.CUSTOM_NAME, Component.literal("Склеп"));
		named.useOn(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false)));
		test.assertTrue(((MarkerEntity) level.getBlockEntity(pos)).name().equals("Склеп"), "имя с наковальни потерялось");
		leave(test, player, friend);
		test.succeed();
	}

	// ---------- кассеты ----------

	private static Tape.Frame frame(int size) {
		byte[] jpeg = new byte[size];
		jpeg[0] = (byte) 0xFF;
		jpeg[1] = (byte) 0xD8;
		return new Tape.Frame(7, jpeg);
	}

	private static Tape.Label label(ServerPlayer player) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			var label = player.getInventory().getItem(i).get(Things.TAPE);
			if (label != null) {
				return label;
			}
		}
		return null;
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "tapes")
	public void savedTapeIsForAnyone(GameTestHelper test) {
		ServerPlayer actor = player(test, AT);
		ServerPlayer friend = player(test, AT.east());
		test.assertTrue(!Tapes.save(actor), "кассета без камеры");
		actor.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Things.HEADCAM));
		test.assertTrue(Tapes.save(actor), "не сохранилось");
		var label = label(actor);
		test.assertTrue(label != null && label.who().equals(actor.getGameProfile().getName()), "нет кассеты");
		test.assertTrue(!Tapes.save(actor), "вторая кассета сразу же");
		Tapes.receive(friend, label.id(), frame(500), 0);                      // чужой не подделает запись
		Tapes.receive(actor, UUID.randomUUID(), frame(500), 0);
		for (int i = 0; i < 30; i++) {
			Tapes.receive(actor, label.id(), i == 5 ? new Tape.Frame(0, new byte[500]) : frame(500 + i), 29 - i);
		}
		Tapes.play(friend, label);
		test.runAfterDelay(20, () -> {
			// после чтения всё уходит зрителю, поэтому смотрим на файл
			Tapes.play(friend, label);
		});
		test.succeedWhen(() -> {
			var path = test.getLevel().getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("slaviki_tapes").resolve(label.id() + ".tape");
			try (var in = new java.io.DataInputStream(java.nio.file.Files.newInputStream(path))) {
				var frames = Tape.read(in);
				test.assertTrue(frames.size() == 29 && frames.getFirst().noise() == 7 && frames.getFirst().jpeg().length == 500, "кадров " + frames.size());
			} catch (java.io.IOException e) {
				test.fail("файл кассеты: " + e);
			}
			test.assertTrue(GearState.of(test.getLevel().getServer()).tapes.contains(label.id()), "кассеты нет в списке мира");
			leave(test, actor, friend);
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "tapes", timeoutTicks = 200)
	public void deathLeavesTape(GameTestHelper test) {
		ServerPlayer actor = player(test, AT);
		ServerPlayer friend = player(test, AT.east());
		test.setBlock(AT.below(), Blocks.STONE);
		actor.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Things.HEADCAM));
		AABB around = new AABB(test.absolutePos(AT)).inflate(4);
		friend.kill();
		actor.kill();
		var tapes = test.getLevel().getEntitiesOfClass(ItemEntity.class, around, e -> e.getItem().is(Things.TAPE_ITEM));
		test.assertTrue(tapes.size() == 1, "кассет на месте смерти " + tapes.size());
		var label = tapes.getFirst().getItem().get(Things.TAPE);
		GearState state = GearState.of(test.getLevel().getServer());
		for (int i = 0; i < 12; i++) {
			Tapes.receive(actor, label.id(), frame(300), 149 - i);
		}
		quit(actor);      // вышел, не дослав: остаётся то, что дошло
		test.runAfterDelay(5, () -> {
			test.assertTrue(state.tapes.contains(label.id()), "недосланная запись пропала");
			for (int i = 0; i < 70; i++) {
				state.tapes.addFirst(UUID.randomUUID());
			}
			// модуль дома уже возродил его: это новый объект того же игрока
			ServerPlayer back = test.getLevel().getServer().getPlayerList().getPlayer(friend.getUUID());
			back.setHealth(20);
			back.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Things.HEADCAM));
			test.assertTrue(Tapes.save(back), "не сохранилось");
			var second = label(back);
			for (int i = 0; i < 50; i++) {
				Tapes.receive(back, second.id(), frame(300), 49 - i);
			}
			test.assertTrue(state.tapes.size() == Tapes.KEEP && state.tapes.getLast().equals(second.id()), "кассет в мире " + state.tapes.size());
			tapes.forEach(Entity::discard);
			leave(test, back);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void cheapRecipesWork(GameTestHelper test) {
		var manager = test.getLevel().getRecipeManager();
		for (String name : new String[]{"battery", "camera", "tablet", "marker", "headcam", "manual", "monitor"}) {
			var recipe = manager.byKey(Things.id(name));
			test.assertTrue(recipe.isPresent(), "нет рецепта " + name);
			ItemStack result = recipe.get().value().getResultItem(test.getLevel().registryAccess());
			test.assertTrue(!result.isEmpty() && (!name.equals("battery") || result.getCount() == 2), name + ": " + result);
			test.assertTrue(recipe.get().value().getIngredients().stream().allMatch(i -> i.isEmpty() || i.getItems().length > 0), name + ": пустой ингредиент");
		}
		test.assertTrue(new ItemStack(Things.TABLET).is(Things.TRACKABLE) && new ItemStack(Things.BATTERY).is(Battery.BATTERIES), "теги не загрузились");
		test.succeed();
	}

	// ---------- монитор ----------

	@GameTest(template = EMPTY_STRUCTURE)
	public void monitorLinksCyclesTogglesAndSyncs(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		ServerPlayer player = player(test, new BlockPos(1, 2, 2));
		TripodEntity cam0 = camera(test, player, new BlockPos(3, 2, 5), 0);
		TripodEntity cam1 = camera(test, player, new BlockPos(6, 2, 5), 90);
		ItemStack tablet = give(player, Things.TABLET);
		Tablets.link(player, tablet, cam0);
		Tablets.link(player, tablet, cam1);
		var data = Tablets.of(player, tablet);

		test.setBlock(new BlockPos(1, 3, 0), Blocks.STONE);
		BlockPos rel = new BlockPos(1, 3, 1);
		BlockPos pos = test.absolutePos(rel);
		test.setBlock(rel, Things.MONITOR_BLOCK.defaultBlockState().setValue(MonitorBlock.FACING, Direction.SOUTH));
		MonitorEntity monitor = (MonitorEntity) level.getBlockEntity(pos);
		test.assertTrue(monitor != null && !monitor.isOn() && monitor.isSoundOn() && monitor.tabletId() == null, "начальное состояние монитора неверно");
		test.assertTrue(!level.getBlockState(pos).getValue(MonitorBlock.ON) && level.getBlockState(pos).getValue(MonitorBlock.SOUND), "начальные свойства блока неверны");
		test.assertTrue(MonitorEntity.LOADED.contains(monitor), "монитор не зарегистрирован в LOADED");

		BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
		player.setItemInHand(InteractionHand.MAIN_HAND, tablet);
		player.gameMode.useItemOn(player, level, tablet, InteractionHand.MAIN_HAND, hit);
		test.assertTrue(data.id.equals(monitor.tabletId()) && monitor.camIndex() == 0 && monitor.isOn(), "планшет не привязался к монитору");
		test.assertTrue(cam0.where().equals(monitor.camPos()) && level.getBlockState(pos).getValue(MonitorBlock.ON), "монитор не выбрал первую камеру");
		test.assertTrue(monitor.liveCam(level) != null, "живая камера не найдена");

		// пустая рука: открывается управляемый настенный монитор без расхода батарейки ручного планшета
		int chargeBefore = Battery.charge(tablet);
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		player.setShiftKeyDown(false);
		player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
		test.assertTrue(Watch.isOpen(player) && cam0.getBlockPos().equals(Watch.camera(player)), "ПКМ не открыл управляемый монитор");
		test.assertTrue(Watch.watch(player, 1) && monitor.camIndex() == 1 && cam1.where().equals(monitor.camPos()), "переключение камеры с монитора не сработало");
		ru.slaviki.horror.gear.Watch.monitorAction(player, ru.slaviki.horror.gear.GearNet.TabletAction.TOGGLE_NIGHT);
		test.assertTrue(!monitor.isNightMode(), "ночной режим монитора не выключился");
		ru.slaviki.horror.gear.Watch.monitorAction(player, ru.slaviki.horror.gear.GearNet.TabletAction.TOGGLE_NIGHT);
		test.assertTrue(monitor.isNightMode(), "ночной режим монитора не включился");
		ru.slaviki.horror.gear.Watch.monitorAction(player, ru.slaviki.horror.gear.GearNet.TabletAction.TOGGLE_SOUND);
		test.assertTrue(!monitor.isSoundOn() && !level.getBlockState(pos).getValue(MonitorBlock.SOUND), "звук монитора не выключился из экрана");
		ru.slaviki.horror.gear.Watch.monitorAction(player, ru.slaviki.horror.gear.GearNet.TabletAction.TOGGLE_SOUND);
		test.assertTrue(monitor.isSoundOn() && level.getBlockState(pos).getValue(MonitorBlock.SOUND), "звук монитора не включился из экрана");
		ru.slaviki.horror.gear.Watch.monitorAction(player, ru.slaviki.horror.gear.GearNet.TabletAction.TOGGLE_POWER);
		test.assertTrue(!monitor.isOn() && Watch.camera(player) == null, "питание монитора не выключилось");
		ru.slaviki.horror.gear.Watch.monitorAction(player, ru.slaviki.horror.gear.GearNet.TabletAction.TOGGLE_POWER);
		test.assertTrue(monitor.isOn() && monitor.camIndex() == 0 && cam0.where().equals(monitor.camPos()), "питание монитора не включилось");
		test.assertTrue(Battery.charge(tablet) == chargeBefore, "настенный монитор разрядил ручной планшет");
		Watch.close(player);

		// метод cycle(): 0 -> 1 -> OFF -> 0
		monitor.cycle(level);
		test.assertTrue(monitor.camIndex() == 1 && cam1.where().equals(monitor.camPos()) && monitor.isOn(), "cycle не переключился на вторую камеру");
		monitor.cycle(level);
		test.assertTrue(monitor.camIndex() == -1 && !monitor.isOn() && !level.getBlockState(pos).getValue(MonitorBlock.ON), "cycle не выключился после последней камеры");
		monitor.cycle(level);
		test.assertTrue(monitor.camIndex() == 0 && cam0.where().equals(monitor.camPos()) && monitor.isOn(), "cycle не вернулся на первую камеру");

		// Shift+ПКМ пустой рукой: выключить и включить звук
		player.setShiftKeyDown(true);
		player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
		test.assertTrue(!monitor.isSoundOn() && !level.getBlockState(pos).getValue(MonitorBlock.SOUND), "звук не выключился");
		player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
		test.assertTrue(monitor.isSoundOn() && level.getBlockState(pos).getValue(MonitorBlock.SOUND), "звук не включился");
		player.setShiftKeyDown(false);

		// синхронизация и сохранение/загрузка
		CompoundTag updateTag = monitor.getUpdateTag(level.registryAccess());
		test.assertTrue(monitor.getUpdatePacket() != null && updateTag.hasUUID("tablet") && updateTag.getInt("cam_index") == 0
				&& updateTag.getBoolean("sound_on") && updateTag.getBoolean("night_mode") && updateTag.contains("cam_pos"), "update tag неполный");
		CompoundTag saved = monitor.saveWithFullMetadata(level.registryAccess());
		MonitorEntity copy = new MonitorEntity(pos, level.getBlockState(pos));
		copy.setLevel(level);
		copy.loadWithComponents(saved, level.registryAccess());
		test.assertTrue(data.id.equals(copy.tabletId()) && copy.camIndex() == 0 && cam0.where().equals(copy.camPos())
				&& copy.isSoundOn() && copy.isNightMode() && copy.camName().equals("#1"), "перезагрузка монитора потеряла поля");

		// севшая камера -> монитор остаётся включённым, но liveCam == null
		cam0.setCharge(0);
		test.assertTrue(monitor.isOn() && monitor.liveCam(level) == null, "севшая камера осталась живой на мониторе");

		// проверка Status.ask
		var status = ru.slaviki.horror.story.Status.ask(player, pos);
		test.assertTrue(!status.isEmpty(), "Status.ask ничего не вернул для монитора");

		level.destroyBlock(pos, false);
		test.assertTrue(!MonitorEntity.LOADED.contains(monitor), "сломанный монитор остался в LOADED");
		leave(test, player);
		test.succeed();
	}

	/** Камера молчит на идущих тиммейтов и на замаскированного мимика */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 120, batch = "slaviki_silent_cam")
	public void cameraSilentOnTeammateAndMimic(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		ServerPlayer owner = player(test, new BlockPos(1, 2, 1));
		ServerPlayer teammate = player(test, new BlockPos(4, 2, 5));
		TripodEntity camera = camera(test, owner, new BlockPos(4, 2, 1), 0);
		ItemStack tablet = give(owner, Things.TABLET);
		Tablets.link(owner, tablet, camera);
		var data = Tablets.of(owner, tablet);
		test.setBlock(new BlockPos(1, 3, 0), Blocks.STONE);
		BlockPos wall = new BlockPos(1, 3, 1);
		test.setBlock(wall, Things.SENSOR_BLOCK.defaultBlockState().setValue(SensorBlock.FACING, Direction.SOUTH));
		for (int x = 1; x < 8; x++) {
			for (int z = 3; z < 8; z++) {
				test.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
		var mimic = ru.slaviki.horror.intruder.IntruderInit.TYPE.create(level);
		mimic.setNoAi(true);
		mimic.setNoGravity(true);
		mimic.mimic(teammate.getUUID());
		Vec3 front = test.absoluteVec(new Vec3(4.5, 2, 6.0));
		mimic.moveTo(front.x, front.y, front.z);
		level.addFreshEntity(mimic);
		sent(owner);
		test.onEachTick(() -> {
			double dx = test.getLevel().getGameTime() / 6 % 2 == 0 ? 0.08 : -0.08;
			Vec3 pAt = test.absoluteVec(new Vec3(4.5, 2, 4.5));
			teammate.xo = pAt.x - dx;
			teammate.setPos(pAt.x, pAt.y, pAt.z);
			teammate.setDeltaMovement(dx, 0, 0);
			mimic.xo = front.x - dx;
			mimic.setPos(front.x, front.y, front.z);
			mimic.setDeltaMovement(dx, 0, 0);
		});
		test.runAfterDelay(5, () -> {
			test.assertTrue(Alarms.sees(level, camera) == null, "камера увидела замаскированного мимика");
			test.assertTrue(Alarms.moves(level, camera) == null, "камера увидела идущего тиммейта или мимика");
		});
		test.runAfterDelay(50, () -> {
			test.assertTrue(data.alarmAt == 0, "планшет пискнул на тиммейта или мимика");
			test.assertTrue(!heard(owner, Things.TABLET_ALARM), "прозвучал TABLET_ALARM на тиммейта/мимика");
			test.assertTrue(!heard(owner, Things.SENSOR), "прозвучал SENSOR на тиммейта/мимика");
			test.assertTrue(level.getBlockState(test.absolutePos(wall)).getValue(SensorBlock.BLINKS) == 0, "настенная пищалка сработала на тиммейта/мимика");
			mimic.discard();
			leave(test, owner, teammate);
			test.succeed();
		});
	}

	/** Формат SLV2 (голос u-law + звуки), обратная совместимость с SLV1, архив монитора и запуск кассеты ПКМ по монитору */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 120, batch = "tapes")
	public void tapeV2AudioAndMonitorArchive(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		// проверка SLV1 обратной совместимости
		try {
			var baos = new java.io.ByteArrayOutputStream();
			try (var dos = new java.io.DataOutputStream(baos)) {
				dos.writeInt(0x534C5631);
				dos.writeInt(1);
				dos.writeByte(12);
				byte[] jpeg = frame(200).jpeg();
				dos.writeInt(jpeg.length);
				dos.write(jpeg);
			}
			try (var dis = new java.io.DataInputStream(new java.io.ByteArrayInputStream(baos.toByteArray()))) {
				var legacy = Tape.readRecording(dis);
				test.assertTrue(legacy.frames().size() == 1 && !legacy.hasAudio(), "SLV1 не прочитался");
			}
		} catch (java.io.IOException e) {
			test.fail("SLV1 тест: " + e);
		}
		// u-law roundtrip
		short sample = 8000;
		short back = ru.slaviki.horror.gear.TapeMic.decodeUlaw(ru.slaviki.horror.gear.TapeMic.encodeUlaw(sample));
		test.assertTrue(Math.abs(back - sample) < 600, "u-law исказил сэмпл: " + back);

		ServerPlayer actor = player(test, AT);
		actor.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Things.HEADCAM));
		// инжектируем 20мс громкого сигнала и игровой звук
		short[] pcm = new short[960];
		for (int i = 0; i < pcm.length; i++) {
			pcm[i] = (short) (Math.sin(i * 0.15) * 12000);
		}
		ru.slaviki.horror.gear.TapeMic.injectForTest(actor, pcm, "minecraft:entity.warden.heartbeat", 0.9f, 0.8f);
		test.assertTrue(Tapes.save(actor), "не сохранилась кассета с аудио");
		var lbl = label(actor);
		test.assertTrue(lbl != null, "нет наклейки кассеты");
		for (int i = 0; i < 12; i++) {
			Tapes.receive(actor, lbl.id(), frame(300), 11 - i);
		}
		test.setBlock(new BlockPos(2, 3, 0), Blocks.STONE);
		BlockPos mPos = test.absolutePos(new BlockPos(2, 3, 1));
		test.setBlock(new BlockPos(2, 3, 1), Things.MONITOR_BLOCK.defaultBlockState().setValue(MonitorBlock.FACING, Direction.SOUTH));
		BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(mPos), Direction.SOUTH, mPos, false);

		test.runAfterDelay(25, () -> {
			GearState state = GearState.of(level.getServer());
			var meta = state.tapeMeta.get(lbl.id());
			test.assertTrue(meta != null && meta.hasAudio() && !meta.death(), "нет метаданных аудио: " + meta);
			// перезагрузка GearState сохраняет tape_meta
			CompoundTag saved = state.save(new CompoundTag(), level.registryAccess());
			GearState reloaded = GearState.load(saved, level.registryAccess());
			test.assertTrue(reloaded.tapeMeta.containsKey(lbl.id()) && reloaded.tapeMeta.get(lbl.id()).hasAudio()
					&& reloaded.recentTapes(60).stream().anyMatch(t -> t.id().equals(lbl.id()) && t.hasAudio()), "tape_meta не пережил сохранение");
			// чтение SLV2 файла
			var path = level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("slaviki_tapes").resolve(lbl.id() + ".tape");
			try (var in = new java.io.DataInputStream(java.nio.file.Files.newInputStream(path))) {
				var rec = Tape.readRecording(in);
				test.assertTrue(rec.frames().size() == 12 && !rec.sounds().isEmpty() && rec.voiceCompressed().length > 0 && rec.voiceRate() == Tape.VOICE_RATE,
						"SLV2 неполный: frames=" + rec.frames().size() + " sounds=" + rec.sounds().size() + " voice=" + rec.voiceCompressed().length);
			} catch (java.io.IOException e) {
				test.fail("SLV2 файл: " + e);
			}
			// непривязанный монитор открывается, если есть архив
			actor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			actor.gameMode.useItemOn(actor, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
			test.assertTrue(Watch.isOpen(actor), "непривязанный монитор не открыл архив записей");
			Watch.playArchiveTape(actor, lbl.id());
			Watch.close(actor);
			// ПКМ кассетой по монитору открывает и включает её
			ItemStack tapeStack = new ItemStack(Things.TAPE_ITEM);
			tapeStack.set(Things.TAPE, lbl);
			actor.setItemInHand(InteractionHand.MAIN_HAND, tapeStack);
			actor.gameMode.useItemOn(actor, level, tapeStack, InteractionHand.MAIN_HAND, hit);
			test.assertTrue(Watch.isOpen(actor), "ПКМ кассетой по монитору не открыл экран");
			Watch.close(actor);
			leave(test, actor);
			test.succeed();
		});
	}

	/** Кассету на стене видят соседи, она крутится и после того, как хозяин пульта отошёл, и слышна чужим ушам */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 160, batch = "tapes")
	public void tapeOnWallIsShared(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		ServerPlayer actor = player(test, AT), friend = player(test, AT.offset(2, 0, 2));
		actor.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Things.HEADCAM));
		short[] pcm = new short[960];
		for (int i = 0; i < pcm.length; i++) {
			pcm[i] = (short) (Math.sin(i * .15) * 12000);
		}
		ru.slaviki.horror.gear.TapeMic.injectForTest(actor, pcm, "minecraft:entity.warden.heartbeat", .9f, .8f);
		test.assertTrue(Tapes.save(actor), "кассета не сохранилась");
		var label = label(actor);
		for (int i = 0; i < 24; i++) {
			Tapes.receive(actor, label.id(), frame(300), 23 - i);
		}
		test.setBlock(new BlockPos(2, 3, 0), Blocks.STONE);
		BlockPos wall = test.absolutePos(new BlockPos(2, 3, 1));
		test.setBlock(new BlockPos(2, 3, 1), Things.MONITOR_BLOCK.defaultBlockState().setValue(MonitorBlock.FACING, Direction.SOUTH));
		boolean[] heard = {false};
		ru.slaviki.horror.api.Noise.listen((where, at, source, loud) -> heard[0] |= at.distanceToSqr(wall.getCenter()) < 1);
		test.runAfterDelay(25, () -> Watch.openMonitorTape(actor, wall, label));
		test.runAfterDelay(45, () -> {
			test.assertTrue(Tapes.audience(actor) >= 1, "друг у стены не видит кассету: " + Tapes.audience(actor));
			Watch.close(actor);
			test.assertTrue(Tapes.audience(actor) >= 1, "хозяин отошёл, и показ погас");
			test.assertTrue(heard[0], "запись из стены никого не зовёт");
			Watch.openMonitor(friend, wall);
			test.assertTrue(Tapes.audience(actor) == 0, "монитор открыли заново, а старая кассета не сошла");
			Watch.close(friend);
			leave(test, actor, friend);
			test.succeed();
		});
	}

	/** Камеры сами расходятся по местам, ярусам и сторонам света, имя игроков важнее угаданного */
	@GameTest(template = EMPTY_STRUCTURE)
	public void camerasSortThemselves(GameTestHelper test) {
		var cams = List.of(plan(0, 0, "bed", "#home", 0), plan(5, 4, "generator", "#home", -14), plan(0, -80, "radio", "#tower", 21), plan(2, -78, "stairs", "#tower", 9),
				plan(90, 0, "roof", "#tower", 24), plan(-60, 60, "forest", "Пасека", 0));
		var places = ru.slaviki.horror.gear.CamPlan.places(cams);
		test.assertTrue(places.size() == 4, "мест " + places.size());
		test.assertTrue(places.getFirst().site().equals("#home") && places.getFirst().side() == -1 && places.getFirst().cams().equals(List.of(0, 1)), "дом не первый: " + places);
		test.assertTrue(places.stream().anyMatch(p -> p.site().equals("#tower") && p.side() == 0 && p.cams().equals(List.of(2, 3))), "нет северной вышки: " + places);
		test.assertTrue(places.stream().anyMatch(p -> p.site().equals("#tower") && p.side() == 2), "нет восточной вышки: " + places);
		test.assertTrue(places.stream().anyMatch(p -> p.site().equals("Пасека") && p.side() == -1), "метка игроков потеряла имя: " + places);
		test.assertTrue(ru.slaviki.horror.gear.CamPlan.tier(-14) == -1 && ru.slaviki.horror.gear.CamPlan.floor(-14) == 2 && ru.slaviki.horror.gear.CamPlan.tier(3) == 0, "ярусы");
		ServerPlayer owner = player(test, AT);
		TripodEntity camera = camera(test, owner, new BlockPos(4, 2, 1), 0);
		test.setBlock(new BlockPos(5, 2, 1), Blocks.FURNACE);
		ItemStack tablet = give(owner, Things.TABLET);
		Tablets.link(owner, tablet, camera);
		var cam = Tablets.of(owner, tablet).cams.getFirst();
		test.assertTrue(cam.spot.kind().equals("stove"), "у печи камера названа " + cam.spot);
		owner.setItemInHand(InteractionHand.MAIN_HAND, tablet);
		tablet.use(test.getLevel(), owner, InteractionHand.MAIN_HAND);
		test.assertTrue(Watch.name(owner, 0, " Кухня ") && cam.name.equals("Кухня"), "имя камеры: '" + cam.name + "'");
		GearState reloaded = GearState.load(GearState.of(test.getLevel().getServer()).save(new CompoundTag(), test.getLevel().registryAccess()), test.getLevel().registryAccess());
		var kept = reloaded.holders(camera.where()).getFirst();
		test.assertTrue(kept.cams.get(kept.index(camera.where())).name.equals("Кухня") && kept.cams.get(kept.index(camera.where())).spot.equals(cam.spot), "имя не пережило сохранение");
		Watch.close(owner);
		leave(test, owner);
		test.succeed();
	}

	private static ru.slaviki.horror.gear.GearNet.CamInfo plan(int x, int z, String kind, String site, int height) {
		return new ru.slaviki.horror.gear.GearNet.CamInfo(new BlockPos(x, 64 + height, z), true, 1, -1, 0, false, "", new ru.slaviki.horror.gear.CamSpot(kind, site, height));
	}
}
