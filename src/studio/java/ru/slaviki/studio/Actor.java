package ru.slaviki.studio;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Act;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.IntruderInit;
import ru.slaviki.horror.intruder.IntruderSounds;

/**
 * Актёры для съёмки. /actor spawn x y z поворот - поставить Intruder, /actor do <шаги через ;> - сценарий, /actor off.
 * /actor friend x y z поворот - манекен-игрок, /actor friendgo x y z скорость, /actor friendoff.
 * Координаты - от центра площадки, как у камеры. Шаги: go x y z creep|walk|run, wait n, look x y z [скорость], look off, turn x y z,
 * bend 0..1, hide on|off, peek -1..1, hand y, tap, face рот наклон, climb x y z, haul x y z, crawl on|off, perch on|off, pit on|off, mimic on|off, hold on|off, steps 0..2, sound имя,
 * feast x z - съесть камеру в этой точке: встаёт на Feast.STAND лицом к ней и проигрывает сцену, cross on|off - чучело, gesture имя [высота]
 */
public class Actor implements ModInitializer {
	private static Intruder body;
	private static Script script;
	/** Манекен-игрок. Первый - тот, кого пугают, второй нужен сценам на двоих: команды те же, но начинаются с second */
	private static final class Dummy {
		String name;
		ServerPlayer player;
		Vec3 to;
		double speed;
		/** friendgo x y z скорость walk: идёт ногами по земле, а не летит по прямой */
		boolean walks;
		/** Смотрит на Intruder, как напуганный человек: голова поворачивается за ним */
		boolean watching;
		int hop = -1;
		double ground;

		Dummy(String name) {
			this.name = name;
		}
	}

	private static final Dummy ONE = new Dummy("Friend"), TWO = new Dummy("Second");
	/** Для сцен на четверых */
	private static final java.util.Map<String, Dummy> MORE = java.util.Map.of("second", TWO, "third", new Dummy("Third"), "fourth", new Dummy("Fourth"), "fifth", new Dummy("Fifth"));

	@Override
	public void onInitialize() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("actor")
				.then(Commands.argument("line", StringArgumentType.greedyString()).executes(context -> {
					run(context.getSource(), StringArgumentType.getString(context, "line"));
					return 1;
				}))));
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.START_SERVER_TICK.register(server -> {
			tick(ONE);
			MORE.values().forEach(Actor::tick);
		});
	}

	private static void run(CommandSourceStack source, String line) {
		ServerLevel level = source.getLevel();
		Vec3 base = source.getPosition();
		String[] p = line.split("\\s+");
		Dummy who = ONE;
		for (var one : MORE.entrySet()) {
			if (p[0].startsWith(one.getKey())) {
				who = one.getValue();
				p[0] = "friend" + p[0].substring(one.getKey().length());
			}
		}
		ServerPlayer friend = who.player;
		switch (p[0]) {
			case "spawn" -> {
				off();
				body = IntruderInit.TYPE.create(level);
				Vec3 at = at(base, p, 1);
				float yaw = Float.parseFloat(p[4]);
				body.moveTo(at.x, at.y, at.z, yaw, 0);
				body.setYBodyRot(yaw);
				body.setYHeadRot(yaw);
				body.setOnGround(true);
				script = new Script(level, source.getPlayer(), base);
				script.begin(body);
				level.addFreshEntity(body);
			}
			case "do" -> {
				for (String step : line.substring(3).split(";")) {
					script.steps.add(step.trim());
				}
			}
			case "off" -> off();
			case "friend" -> {
				if (friend == null || friend.isRemoved()) {
					friend = who.player = friend(level, who.name);
				}
				Vec3 at = at(base, p, 1);
				float yaw = Float.parseFloat(p[4]);
				friend.moveTo(at.x, at.y, at.z, yaw, 0);
				friend.setYBodyRot(yaw);
				friend.setYHeadRot(yaw);
				who.to = null;
			}
			case "friendgo" -> {
				who.to = at(base, p, 1);
				who.speed = Double.parseDouble(p[4]);
				who.walks = p.length > 5;
			}
			case "friendlook" -> {
				float yaw = Float.parseFloat(p[1]);
				friend.setYRot(yaw);
				friend.setYHeadRot(yaw);
				friend.setYBodyRot(yaw);
				friend.setXRot(p.length > 2 ? Float.parseFloat(p[2]) : 0);
			}
			case "friendaway" -> {
				who.watching = false;
				float yaw = friend.getYRot() + 170;
				friend.setYRot(yaw);
				friend.setYHeadRot(yaw);
				friend.setYBodyRot(yaw);
			}
			case "friendwatch" -> who.watching = p[1].equals("on");
			case "friendhand" -> friend.setItemInHand(InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(
					net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(p[1]))));
			// friendwear head|chest|legs|feet|mainhand|offhand предмет
			case "friendwear" -> {
				var slot = net.minecraft.world.entity.EquipmentSlot.byName(p[1]);
				var stack = new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(p[2])));
				if (stack.is(ru.slaviki.horror.gear.Flashlight.ITEM)) {
					stack.set(ru.slaviki.horror.gear.Flashlight.ON, true);
				}
				friend.setItemSlot(slot, stack);
				// манекен не живёт своим тиком, поэтому о новой вещи сам никому не скажет
				level.getChunkSource().broadcast(friend, new net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket(friend.getId(), java.util.List.of(com.mojang.datafixers.util.Pair.of(slot, stack))));
			}
			// friendname имя: ник над головой, до появления в мире
			case "friendname" -> who.name = p[1];
			case "friendoff" -> {
				if (friend != null) {
					level.getServer().getPlayerList().remove(friend);
					who.player = null;
				}
			}
			// friendbody x y z поворот: тело этого человека на земле, без настоящей смерти
			case "friendbody" -> {
				var tag = new net.minecraft.nbt.CompoundTag();
				var profile = new GameProfile(UUID.nameUUIDFromBytes(who.name.toLowerCase().getBytes()), who.name);
				tag.put("Profile", net.minecraft.world.item.component.ResolvableProfile.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE,
						new net.minecraft.world.item.component.ResolvableProfile(profile)).getOrThrow());
				tag.putLong("Born", level.getGameTime());
				tag.putInt("BodyPose", 7);
				var corpse = ru.slaviki.horror.home.HomeInit.CORPSE.create(level);
				corpse.load(tag);
				Vec3 at = at(base, p, 1);
				corpse.moveTo(at.x, at.y, at.z, Float.parseFloat(p[4]), 0);
				level.addFreshEntity(corpse);
			}
			case "friendzip" -> Kit.ride(level, friend, net.minecraft.core.BlockPos.containing(at(base, p, 1)));
			case "friendhop" -> {
				who.hop = 0;
				who.ground = friend.getY();
			}
			case "friendswing" -> friend.swing(InteractionHand.MAIN_HAND, true);
			case "friendcrouch" -> {
				friend.setShiftKeyDown(p[1].equals("on"));
				friend.setPose(p[1].equals("on") ? net.minecraft.world.entity.Pose.CROUCHING : net.minecraft.world.entity.Pose.STANDING);
			}
			// badge own|check имя знак: жетон крупно у зрителя
			case "badge" -> net.minecraft.client.Minecraft.getInstance().execute(() -> ru.slaviki.horror.client.badge.BadgeView.show(
					new ru.slaviki.horror.badge.Look(p[1].equals("own"), p[2], Integer.parseInt(p[3]))));
			// trail boot|bare|drag x z x z: цепочка следов; trail clear
			// rime 0..1 - иней на экране; flare x z - ракета из этой точки
			case "rime" -> ru.slaviki.horror.client.Rimed.show(Float.parseFloat(p[1]));
			case "flare" -> ru.slaviki.horror.signal.Flares.launch(level, base.add(Double.parseDouble(p[1]), 1.6, Double.parseDouble(p[2])), ONE.player);
			case "sleigh" -> ru.slaviki.horror.night.Sleigh.launch(level, p[1].equals("broken"), false);
			case "trail" -> {
				var tracks = ru.slaviki.horror.track.Tracks.of(level);
				if (p[1].equals("clear")) {
					tracks.clear();
				} else {
					var shape = ru.slaviki.horror.track.Tracks.Shape.valueOf(p[1].toUpperCase());
					tracks.lay(level, base.add(Double.parseDouble(p[2]), 0, Double.parseDouble(p[3])), base.add(Double.parseDouble(p[4]), 0, Double.parseDouble(p[5])), shape, Double.parseDouble(p[6]));
				}
			}
			// accuse body|second: первый обвиняет. Красное имя видит и камера
			case "accuse" -> {
				Intruder real = ru.slaviki.horror.intruder.Director.of(level.getServer()).body();
				net.minecraft.world.entity.LivingEntity suspect = p[1].equals("body") ? real : TWO.player;
				ru.slaviki.horror.intruder.Accusation.accuse(ONE.player, suspect);
			}
			default -> throw new IllegalArgumentException(line);
		}
	}

	/** Манекен, а когда его нет - живой зритель: тогда трюк играется ему и снимается от первого лица */
	static ServerPlayer friend() {
		var server = net.minecraft.client.Minecraft.getInstance().getSingleplayerServer();
		return ONE.player != null && !ONE.player.isRemoved() || server == null || server.getPlayerList().getPlayers().isEmpty() ? ONE.player : server.getPlayerList().getPlayers().get(0);
	}

	private static void off() {
		if (body != null) {
			body.discard();
			body = null;
		}
	}

	private static Vec3 at(Vec3 base, String[] p, int i) {
		if (p[i + 1].equals("g")) {
			// высота настоящей земли: для сцен на холмах
			Vec3 at = base.add(Double.parseDouble(p[i]), 0, Double.parseDouble(p[i + 2]));
			var world = net.minecraft.client.Minecraft.getInstance().getSingleplayerServer().overworld();
			return at.with(net.minecraft.core.Direction.Axis.Y, world.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.x), (int) Math.floor(at.z)));
		}
		return base.add(Double.parseDouble(p[i]), Double.parseDouble(p[i + 1]), Double.parseDouble(p[i + 2]));
	}

	private static ServerPlayer friend(ServerLevel level, String name) {
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.nameUUIDFromBytes(name.toLowerCase().getBytes()), name), false);
		ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		player.setGameMode(GameType.SURVIVAL);
		// мир помнит манекена, убитого в прошлой сцене, мёртвым
		player.setHealth(player.getMaxHealth());
		player.deathTime = 0;
		return player;
	}

	/** У манекена нет клиента, поэтому шагает его сервер */
	private static void tick(Dummy who) {
		ServerPlayer friend = who.player;
		if (friend != null && who.hop >= 0) {
			// прыжок по той же дуге, что у живого
			double up = who.hop > 11 ? 0 : .42 * who.hop - .035 * who.hop * who.hop;
			friend.setKnownMovement(new Vec3(0, who.hop < 4 ? .3 : 0, 0));
			friend.setOnGround(who.hop > 11);
			friend.setPos(friend.getX(), who.ground + Math.max(0, up), friend.getZ());
			who.hop = who.hop > 11 ? -1 : who.hop + 1;
		}
		Intruder seen = friend == null || !who.watching ? null : ru.slaviki.horror.intruder.Director.of(friend.server).body();
		if (seen != null) {
			Vec3 to = seen.position().add(0, 2.6, 0).subtract(friend.getEyePosition());
			float yaw = (float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90;
			friend.setYRot(net.minecraft.util.Mth.approachDegrees(friend.getYRot(), yaw, 14));
			friend.setYHeadRot(friend.getYRot());
			friend.setYBodyRot(friend.getYRot());
			friend.setXRot((float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())));
		}
		if (friend == null || who.to == null) {
			return;
		}
		Vec3 way = who.to.subtract(friend.position());
		if (who.walks) {
			way = way.multiply(1, 0, 1);
		}
		if (way.length() < who.speed) {
			who.to = null;
			return;
		}
		Vec3 step = way.normalize().scale(who.speed);
		float yaw = (float) Math.toDegrees(Math.atan2(step.z, step.x)) - 90;
		if (who.walks) {
			friend.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT).setBaseValue(1.1);
			Vec3 old = friend.position();
			friend.move(net.minecraft.world.entity.MoverType.SELF, step.add(0, -.4, 0));
			if (friend.position().subtract(old).horizontalDistance() < who.speed * .4) {
				friend.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(step.z, 0, -step.x).scale(1.5));     // обходит ствол
			}
			if (!who.watching) {
				friend.setYRot(yaw);
				friend.setYHeadRot(yaw);
			}
			return;
		}
		friend.moveTo(friend.getX() + step.x, friend.getY() + step.y, friend.getZ() + step.z, yaw, 0);
		friend.setYHeadRot(yaw);
	}

	private static final class Script extends Act {
		private final Deque<String> steps = new ArrayDeque<>();
		private final Vec3 base;
		private int wait;
		private Vec3 goal;
		private Vec3 climb;
		private ru.slaviki.horror.intruder.Ledge ledge;
		private double pace;
		/** Камера, которую ест, и тик сцены */
		private net.minecraft.core.BlockPos meal;
		private int eaten;

		Script(ServerLevel level, ServerPlayer owner, Vec3 base) {
			super("script", level, owner);
			this.base = base;
		}

		@Override
		public Vec3 stage() {
			return base;
		}

		@Override
		protected boolean posing() {
			return true;
		}

		/** Актёр не убегает со съёмки, даже если оператор рядом */
		@Override
		protected void leave(double pace) {
		}

		@Override
		protected void run() {
			if (climb != null) {
				if (me.climb(climb)) {
					climb = null;
				}
				return;
			}
			if (ledge != null) {
				if (me.haul(ledge)) {
					ledge = null;
				}
				return;
			}
			if (meal != null) {
				eats();
				return;
			}
			if (goal != null && !arriveSoft(goal, pace, .35)) {
				if (me.position().distanceTo(goal) < 1.2) {
					me.shuffle(goal, pace * .1);
				}
				return;
			}
			goal = null;
			while (wait <= 0 && goal == null && climb == null && ledge == null && !steps.isEmpty()) {
				step(steps.poll().split("\\s+"));
			}
			wait--;
		}

		/** То же, что сервер делает в настоящей сцене с самим телом и штативом, без связи и планшета */
		private void eats() {
			var tripod = level.getBlockEntity(meal) instanceof ru.slaviki.horror.gear.TripodEntity one ? one : null;
			me.getNavigation().stop();
			if (eaten == ru.slaviki.horror.intruder.Feast.GRAB && tripod != null) {
				tripod.behead();
			}
			if (++eaten > ru.slaviki.horror.intruder.Feast.END) {
				me.feast(null);
				level.removeBlock(meal, false);
				meal = null;
			}
		}

		private void step(String[] p) {
			boolean on = p.length > 1 && p[1].equals("on");
			switch (p[0]) {
				case "go" -> {
					goal = at(base, p, 1);
					pace = switch (p[4]) {
						case "creep" -> Intruder.CREEP;
						case "run" -> Intruder.RUN;
						default -> Intruder.WALK;
					};
					next();
				}
				case "wait" -> wait = Integer.parseInt(p[1]);
				case "look" -> me.look(p[1].equals("off") ? null : at(base, p, 1), p.length > 4 ? Float.parseFloat(p[4]) : 10);
				case "turn" -> me.turnTo(at(base, p, 1), 180);
				case "bend" -> me.bend(Float.parseFloat(p[1]));
				case "hide" -> me.hide(on);
				case "peek" -> me.peek(Float.parseFloat(p[1]));
				case "hand" -> me.raiseHand(Float.parseFloat(p[1]));
				case "windowtap" -> System.out.println("[Studio] windowtap " + ru.slaviki.horror.intruder.StudioDoor.tryWindow(level, me));
				case "ajar" -> System.out.println("[Studio] ajar " + ru.slaviki.horror.intruder.StudioDoor.tryDoor(level, me));
				case "tap" -> me.tap();
				case "press" -> me.press(Float.parseFloat(p[1]));      // ладонь на стекле, низ окна над ступнями
				case "face" -> me.face(Float.parseFloat(p[1]), Float.parseFloat(p[2]));
				case "gesture" -> me.gesture(ru.slaviki.horror.intruder.Gesture.valueOf(p[1].toUpperCase(java.util.Locale.ROOT)), p.length > 2 ? Float.parseFloat(p[2]) : 1);
				case "guise" -> me.guise(Intruder.Guise.values()[Integer.parseInt(p[1])]);
				case "climb" -> climb = at(base, p, 1);
				case "haul" -> {
					// залезть на ближайший край в сторону точки
					Vec3 way = at(base, p, 1).subtract(me.position());
					ledge = ru.slaviki.horror.intruder.Ledge.find(level, me.blockPosition(), net.minecraft.core.Direction.getNearest(way.x, 0, way.z), 8);
					if (ledge == null) {
						System.out.println("[Studio] нет края: " + me.position());
					}
				}
				case "crawl" -> me.crawl(on);
				case "perch" -> me.perch(on);
				case "pit" -> me.pit(on);
				case "hang" -> me.hang(on);
				case "hold" -> me.hold(on);
				case "mimic" -> {
					if (on) {
						me.disguise(ONE.player);
					} else {
						me.mimic(null);
					}
				}
				case "cross" -> me.cross(on);
				case "feast" -> {
					Vec3 at = at(base, new String[]{p[1], "g", p[2]}, 0);
					meal = net.minecraft.core.BlockPos.containing(at);
					for (int down = 0; down < 3 && !(level.getBlockEntity(meal) instanceof ru.slaviki.horror.gear.TripodEntity); down++) {
						meal = meal.below();
					}
					Vec3 middle = Vec3.atBottomCenterOf(meal), away = me.position().subtract(middle).multiply(1, 0, 1).normalize();
					Vec3 stand = middle.add(away.scale(ru.slaviki.horror.intruder.Feast.STAND));
					me.setPos(stand.x, me.getY(), stand.z);
					me.turnTo(middle, 360);
					me.feast(meal);
					eaten = 0;
				}
				case "board" -> ru.slaviki.horror.intruder.StudioDoor.board(level, me);      // сесть в ближайшую машину сзади
				case "crouch" -> me.setShiftKeyDown(on);
				case "swing" -> me.swing(InteractionHand.MAIN_HAND);
				case "steps" -> me.steps(Intruder.Steps.values()[Integer.parseInt(p[1])]);
				case "slam" -> {
					sound(IntruderSounds.SLAM, me.position(), 2, .8f);
				}
				default -> throw new IllegalArgumentException(String.join(" ", p));
			}
		}
	}
}
