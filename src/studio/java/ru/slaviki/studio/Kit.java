package ru.slaviki.studio;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import ru.slaviki.horror.gear.Tablets;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.gear.Watch;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.story.RadioStation;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.Terminal;
import ru.slaviki.horror.story.TerminalBlock;

/** Снаряжение в руках самого зрителя: камеры, планшет, приборы вышки */
final class Kit {
	private static ItemStack tablet = ItemStack.EMPTY, tape = ItemStack.EMPTY;

	private Kit() {
	}

	static void run(ServerPlayer player, BlockPos origin, String[] p) {
		ServerLevel level = player.serverLevel();
		switch (p[1]) {
			case "new" -> {
				// живой игрок наверху, в руке новый планшет: gear new x y z поворот
				BlockPos at = origin.offset(num(p, 2), num(p, 3), num(p, 4));
				player.setGameMode(GameType.CREATIVE);
				player.teleportTo(level, at.getX() + .5, at.getY(), at.getZ() + .5, num(p, 5), 10);
				ru.slaviki.horror.gear.GearState.of(level.getServer()).tablets().forEach(old -> old.cams.clear());      // камеры прошлых сцен не съедают предел на человека
				tablet = new ItemStack(Things.TABLET);
				player.setItemInHand(InteractionHand.MAIN_HAND, tablet);
				tablet = player.getMainHandItem();
				Tablets.turnOn(player, tablet);
			}
			case "camera" -> {
				// gear camera x z поворот
				BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, origin.offset(num(p, 2), 0, num(p, 3)));
				level.setBlockAndUpdate(at, Things.TRIPOD.defaultBlockState());
				TripodEntity camera = (TripodEntity) level.getBlockEntity(at);
				camera.setCharge(TripodEntity.CAPACITY);
				camera.turn(num(p, 4));
				System.out.println("[Kit] " + at + " " + Tablets.link(player, tablet, camera).getString());
			}
			case "mount" -> {
				// gear mount x y z поворот: камера ровно здесь, на любом этаже
				BlockPos at = origin.offset(num(p, 2), num(p, 3), num(p, 4));
				level.setBlockAndUpdate(at, Things.TRIPOD.defaultBlockState());
				TripodEntity camera = (TripodEntity) level.getBlockEntity(at);
				camera.setCharge(TripodEntity.CAPACITY);
				camera.turn(num(p, 5));
				System.out.println("[Kit] " + at + " " + Tablets.link(player, tablet, camera).getString());
			}
			case "shoot" -> System.out.println("[Kit] съёмка " + ru.slaviki.horror.gear.Tapes.save(player));
			case "wall" -> {
				// gear wall: последняя снятая кассета в ближайший монитор
				for (var monitor : ru.slaviki.horror.gear.MonitorEntity.LOADED) {
					if (monitor.getBlockPos().closerToCenterThan(player.position(), 8)) {
						for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
							ItemStack found = player.getInventory().getItem(i);
							if (found.is(Things.TAPE_ITEM)) {
								Watch.openMonitorTape(player, monitor.getBlockPos(), found.get(Things.TAPE));
								return;
							}
						}
					}
				}
				throw new IllegalStateException("нет монитора или кассеты");
			}
			case "zip" -> ride(level, player, origin.offset((int) Math.round(Double.parseDouble(p[2])), (int) Math.round(Double.parseDouble(p[3])), (int) Math.round(Double.parseDouble(p[4]))));      // gear zip x y z: сам зритель на канатку
			case "tablet" -> tablet.use(level, player, InteractionHand.MAIN_HAND);
			case "watch" -> Watch.watch(player, num(p, 2));
			case "radio", "terminal" -> {
				for (BlockPos pos : BlockPos.betweenClosed(player.blockPosition().offset(-5, -2, -5), player.blockPosition().offset(5, 3, 5))) {
					if (p[1].equals("radio") && level.getBlockState(pos).getBlock() instanceof RadioBlock) {
						RadioStation.open(player, pos.immutable());
						return;
					}
					if (p[1].equals("terminal") && level.getBlockState(pos).getBlock() instanceof TerminalBlock) {
						Terminal.open(player, pos.immutable());
						return;
					}
				}
				throw new IllegalStateException("рядом нет прибора " + p[1]);
			}
			case "bed" -> {
				// gear bed x y z: зритель залезает под кровать, как Shift+ПКМ
				BlockPos bed = origin.offset(num(p, 2), num(p, 3), num(p, 4));
				player.setShiftKeyDown(true);
				net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND,
						new net.minecraft.world.phys.BlockHitResult(bed.getCenter(), net.minecraft.core.Direction.UP, bed, false));
				player.setShiftKeyDown(false);
			}
			case "friend" -> {
				// gear friend 2: манекен со своим планшетом первым открыл камеру под этим номером. Клиента у него нет, через пять секунд сервер сочтёт его пропавшим
				ServerPlayer friend = Actor.friend();
				ItemStack own = new ItemStack(Things.TABLET);
				friend.setItemInHand(InteractionHand.MAIN_HAND, own);
				own = friend.getMainHandItem();
				var cams = ru.slaviki.horror.gear.GearState.of(level.getServer()).tablet(tablet.get(Things.TABLET_ID), level.getGameTime()).cams;
				System.out.println("[Kit] " + Tablets.link(friend, own, (TripodEntity) level.getBlockEntity(cams.get(num(p, 2)).pos.pos())).getString());
				own.use(level, friend, InteractionHand.MAIN_HAND);
				Watch.watch(friend, 0);
			}
			case "friendaim" -> Watch.aim(Actor.friend(), num(p, 2), num(p, 3));      // gear friendaim поворот наклон
			case "smash" -> {
				// gear smash 2: камера под этим номером (с нуля) разбита
				var cams = ru.slaviki.horror.gear.GearState.of(level.getServer()).tablet(tablet.get(Things.TABLET_ID), level.getGameTime()).cams;
				ru.slaviki.horror.gear.Alarms.smash(level, (TripodEntity) level.getBlockEntity(cams.get(num(p, 2)).pos.pos()));
			}
			case "hush" -> // пауза между писками в ролике короче настоящей
					ru.slaviki.horror.gear.GearState.of(level.getServer()).tablet(tablet.get(Things.TABLET_ID), level.getGameTime()).alarmAt = 0;
			case "doors" -> // gear doors x y z левая правая: створки шкафа, 0..1
					{
						var closet = (ru.slaviki.horror.home.WardrobeEntity) level.getBlockEntity(origin.offset(num(p, 2), num(p, 3), num(p, 4)));
						closet.set(0, Float.parseFloat(p[5]));
						closet.set(1, Float.parseFloat(p[6]));
					}
			case "tape" -> {
				// подобрать кассету, что осталась на месте смерти
				var found = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(origin).inflate(120), e -> e.getItem().is(Things.TAPE_ITEM));
				if (found.isEmpty()) {
					throw new IllegalStateException("кассеты нет");
				}
				tape = found.getLast().getItem().copy();
				found.forEach(net.minecraft.world.entity.Entity::discard);
			}
			case "play" -> {
				player.setItemInHand(InteractionHand.MAIN_HAND, tape.copy());
				tape.use(level, player, InteractionHand.MAIN_HAND);
			}
			case "blow" -> {
				// выбить предохранитель ближайшей вышки
				var towers = ru.slaviki.horror.story.Towers.of(level);
				towers.blow(level, towers.near(origin, 64));
			}
			case "memo" -> new ItemStack(StoryInit.MEMO).use(level, player, InteractionHand.MAIN_HAND);
			default -> throw new IllegalArgumentException(p[1]);
		}
	}

	private static int num(String[] p, int i) {
		return Integer.parseInt(p[i]);
	}

	/** Посадить на ближайшую к точке верхнюю опору */
	static void ride(ServerLevel level, ServerPlayer who, BlockPos near) {
		who.setGameMode(GameType.SURVIVAL);
		for (BlockPos pos : BlockPos.withinManhattan(near, 4, 4, 4)) {
			if (level.getBlockEntity(pos) instanceof ru.slaviki.horror.story.zip.ZipPost post && post.to() != null) {
				System.out.println("[Kit] канатка " + pos + " -> " + post.to() + " " + ru.slaviki.horror.story.zip.Zip.ride(level, pos.immutable(), who));
				return;
			}
		}
		System.out.println("[Kit] канатки рядом нет");
	}
}
