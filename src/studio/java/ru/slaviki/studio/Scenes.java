package ru.slaviki.studio;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

import ru.slaviki.horror.intruder.Director;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

/**
 * Играет сцены из run/scene.txt.
 * Язык сцен описан в scenes/README.md.
 */
public class Scenes implements ClientModInitializer {
	private static final Deque<String> STEPS = new ArrayDeque<>();
	private static boolean running;

	public static boolean running() {
		return running;
	}

	private static int wait;
	private static BooleanSupplier until;
	private static int patience;

	private static BlockPos origin;
	private static Studio.Cam cam;
	private static double oldGamma = -1;

	@Override
	public void onInitializeClient() {
		if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
			ClientTickEvents.END_CLIENT_TICK.register(Scenes::tick);
			// ночью человек спит: SLAVIKI_MUTE=1 глушит динамики, журнал звуков и дорожка ролика не страдают
			if (System.getenv("SLAVIKI_MUTE") != null) {
				ClientTickEvents.END_CLIENT_TICK.register(mc -> mc.getSoundManager().updateSourceVolume(net.minecraft.sounds.SoundSource.MASTER, 0));
			}
		}
	}

	/** Места, найденные сценой: подставляются в строки */
	private static net.minecraft.world.level.block.Rotation turned = net.minecraft.world.level.block.Rotation.NONE;
	private static final java.util.Map<String, Double> VARS = new java.util.HashMap<>();

	private static void tick(Minecraft mc) {
		Studio.onTick();
		Real.tick(mc);
		Drive.tick(mc);
		IntegratedServer server = mc.getSingleplayerServer();
		if (mc.level == null || mc.player == null || server == null || mc.getOverlay() != null) {
			return;
		}
		if (wait > 0 && --wait > 0) {
			return;
		}
		if (until != null) {
			try {
				if (!until.getAsBoolean() && --patience > 0) {
					return;
				}
			} catch (RuntimeException e) {
				// сцена не вышла, но игра и студия живы
				e.printStackTrace();
				STEPS.clear();
				until = null;
				finish(mc, "Сцена не вышла: " + e.getMessage());
				return;
			}
			until = null;
		}

		Path file = mc.gameDirectory.toPath().resolve("scene.txt");
		if (!running && Files.exists(file)) {
			try {
				STEPS.addAll(Files.readAllLines(file));
				Files.delete(file);
			} catch (IOException e) {
				throw new IllegalStateException("Не читается " + file, e);
			}
			if (mc.screen != null) {
				mc.setScreen(null);
			}
			oldGamma = mc.options.gamma().get();
			mc.options.gamma().set(.5);                    // одинаковая яркость кадров при любых настройках
			origin = null;
			net.minecraft.client.KeyMapping.releaseAll();
			mc.mouseHandler.releaseMouse();
			running = true;
			// первые секунды после входа в мир ещё грузятся чанки
			wait = 20;
			return;
		}

		while (running && wait == 0 && until == null) {
			String step = STEPS.poll();
			if (step == null) {
				finish(mc, "ok");
				return;
			}
			int comment = step.indexOf(" # ");
			step = (comment >= 0 ? step.substring(0, comment) : step).trim();
			if (step.isEmpty() || step.startsWith("#")) {
				continue;
			}
			for (var one : VARS.entrySet()) {
				step = step.replace(one.getKey(), String.format(java.util.Locale.ROOT, "%.2f", one.getValue()));
			}
			step = java.util.regex.Pattern.compile("@(~?)(-?[\\d.]+),(-?[\\d.]+),(-?[\\d.]+)").matcher(step).replaceAll(m -> {
				double x = Double.parseDouble(m.group(2)), z = Double.parseDouble(m.group(4));
				double[] to = switch (turned) {
					case NONE -> new double[]{x, z};
					case CLOCKWISE_90 -> new double[]{-z, x};
					case CLOCKWISE_180 -> new double[]{-x, -z};
					case COUNTERCLOCKWISE_90 -> new double[]{z, -x};
				};
				return String.format(java.util.Locale.ROOT, "%4$s%1$.2f %4$s%2$s %4$s%3$.2f", to[0], m.group(3), to[1], m.group(1));      // @~ - для команд игры
			});
			try {
				run(mc, server, step);
			} catch (RuntimeException | IOException e) {
				e.printStackTrace();
				STEPS.clear();
				finish(mc, "Ошибка в строке \"" + step + "\": " + e);
				return;
			}
		}
	}

	private static void waitFor(BooleanSupplier condition, int ticks) {
		until = condition;
		patience = ticks;
	}

	private static void run(Minecraft mc, IntegratedServer server, String step) throws IOException {
		String[] p = step.split("\\s+");
		String arg = p.length > 1 ? p[1] : "";
		switch (p[0]) {
			case "location" -> {
				origin = Locations.origin(arg);
				Vec3 at = Vec3.atBottomCenterOf(origin);
				boolean again = p.length > 2 && p[2].equals("rebuild");
				CompletableFuture<Void> built = server.submit(() -> {
					ServerPlayer player = player(server);
					for (String command : new String[]{"gamemode spectator", "gamerule doMobSpawning false", "gamerule doDaylightCycle false",
							"gamerule doWeatherCycle false", "gamerule randomTickSpeed 0", "weather clear", "effect clear @s", "model hide"}) {
						command(server, player.createCommandSourceStack(), command);
					}
					player.teleportTo(server.overworld(), at.x, at.y + 1, at.z, 0, 0);
					Locations.build(server.overworld(), arg, again);
					command(server, player.createCommandSourceStack(), "kill @e[type=!player,distance=..150]");
				});
				waitFor(built::isDone, 600);
				STEPS.addFirst("wait 10");
			}
			case "quiet" -> // сам режиссёр в сцену не лезет
				server.execute(() -> Director.of(server).pause(20 * 60 * 20));
			case "include" -> {
				// общая декорация: scenes/<имя>.txt
				var lines = Files.readAllLines(mc.gameDirectory.toPath().resolve("../scenes/" + arg + ".txt"));
				for (int i = lines.size() - 1; i >= 0; i--) {
					STEPS.addFirst(lines.get(i));
				}
			}
			case "winter" -> ru.slaviki.horror.night.Winter.set(Float.parseFloat(arg));
			case "towers" -> {
				// ближняя группа вышек: точка отсчёта - первая, {ax ay az} - её мостик, {bx by bz} - кабина соседней
				BlockPos[] found = {null};
				CompletableFuture<Void> search = server.submit(() -> {
					var pair = Nature.towers(server.overworld());
					ServerPlayer player = player(server);
					for (String command : new String[]{"gamemode spectator", "gamerule doMobSpawning false", "gamerule doDaylightCycle false",
							"gamerule doWeatherCycle false", "weather clear", "model hide"}) {
						command(server, player.createCommandSourceStack(), command);
					}
					Vec3 a = Vec3.atBottomCenterOf(pair.get(0).origin), b = Vec3.atBottomCenterOf(pair.get(1).origin).subtract(a);
					double far = Math.hypot(b.x, b.z);
					VARS.put("{ax}", b.x / far * 7);
					VARS.put("{ay}", pair.get(0).size + 2.6);
					VARS.put("{az}", b.z / far * 7);
					VARS.put("{bx}", b.x);
					VARS.put("{by}", b.y + pair.get(1).size + 2.6);
					VARS.put("{bz}", b.z);
					System.out.println("[Studio] towers " + pair.get(0).origin + " и " + pair.get(1).origin + ", между ними " + Math.round(far));
					player.teleportTo(server.overworld(), a.x + b.x / 2, a.y + 40, a.z + b.z / 2, 0, 0);
					found[0] = pair.get(0).origin;
				});
				waitFor(() -> {
					origin = search.isDone() ? found[0] : origin;
					if (search.isCompletedExceptionally()) {
						search.join();
					}
					return search.isDone();
				}, 2400);
				STEPS.addFirst("settle");
				STEPS.addFirst("wait 60");
			}
			case "site" -> {
				// site <вид>: сюжетная постройка. Дальше @x,y,z - точка в координатах её чертежа, с учётом поворота
				CompletableFuture<Void> search = server.submit(() -> {
					var piece = Nature.site(server.overworld(), arg);
					ServerPlayer player = player(server);
					for (String command : new String[]{"gamemode spectator", "gamerule doMobSpawning false", "gamerule doDaylightCycle false",
							"gamerule doWeatherCycle false", "weather clear", "model hide"}) {
						command(server, player.createCommandSourceStack(), command);
					}
					origin = piece.origin;
					turned = piece.turn;
					// пол вышки, глаза стоящего и взгляд из-под потолка: настил у всех вышек на разной высоте
					VARS.put("{floor}", piece.size + 1.0);
					VARS.put("{eyes}", piece.size + 2.6);
					VARS.put("{above}", piece.size + 3.1);
					System.out.println("[Studio] " + arg + " " + origin + " " + turned);
					player.teleportTo(server.overworld(), origin.getX() + .5, origin.getY() + 20, origin.getZ() + .5, 0, 0);
				});
				waitFor(() -> {
					if (search.isCompletedExceptionally()) {
						search.join();
					}
					return search.isDone();
				}, 2400);
				STEPS.addFirst("settle");
				STEPS.addFirst("wait 60");
			}
			case "trail" -> {
				// trail <k>: начало координат на тропе у k-го столбика. {f6x f6y f6z} - шесть шагов вперёд по тропе, {b6..} назад, {r3..} вправо, {l3..} влево
				// {px py pz} сам столбик, {nx ny nz} следующий, {tx ty tz} фотоловушка, {hx hy hz} кормушка
				CompletableFuture<Void> search = server.submit(() -> {
					net.minecraft.server.level.ServerLevel level = server.overworld();
					var trail = Nature.trail(level);
					var one = trail.get(Integer.parseInt(arg));
					Vec3 at = Vec3.atBottomCenterOf(one.end()), from = Vec3.atBottomCenterOf(one.start());
					at = new Vec3(at.x, Nature.ground(level, at.x, at.z), at.z);
					origin = BlockPos.containing(at);
					Vec3 zero = Vec3.atBottomCenterOf(origin), way = at.subtract(from).multiply(1, 0, 1).normalize();
					if (Integer.parseInt(arg) + 1 < trail.size() && trail.get(Integer.parseInt(arg) + 1).post()) {
						way = Vec3.atBottomCenterOf(trail.get(Integer.parseInt(arg) + 1).end()).subtract(at).multiply(1, 0, 1).normalize();
					}
					for (int far : new int[]{1, 2, 3, 4, 6, 9, 12, 16, 22, 30}) {
						// вперёд и назад - по самой тропе с её поворотами, вбок - по прямой
						for (var side : java.util.Map.of("f", Nature.along(trail, Integer.parseInt(arg), far).subtract(zero), "b", Nature.along(trail, Integer.parseInt(arg), -far).subtract(zero),
								"r", new Vec3(-way.z, 0, way.x).scale(far), "l", new Vec3(way.z, 0, -way.x).scale(far)).entrySet()) {
							Vec3 to = side.getValue();
							VARS.put("{" + side.getKey() + far + "x}", to.x);
							VARS.put("{" + side.getKey() + far + "y}", Nature.ground(level, zero.x + to.x, zero.z + to.z) - zero.y);
							VARS.put("{" + side.getKey() + far + "z}", to.z);
						}
					}
					for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-24, -14, -24), origin.offset(24, 14, 24))) {
						var state = level.getBlockState(pos);
						String name = state.is(ru.slaviki.horror.story.StoryInit.TRAP) ? "t" : state.is(net.minecraft.world.level.block.Blocks.HAY_BLOCK) ? "h"
								: state.is(ru.slaviki.horror.story.StoryInit.WAYMARK) ? pos.closerThan(origin, 6) ? "p" : Vec3.atBottomCenterOf(pos).subtract(zero).normalize().dot(way) > .7 ? "n" : null : null;
						if (name != null) {
							Vec3 to = Vec3.atBottomCenterOf(pos).subtract(zero);
							VARS.put("{" + name + "x}", to.x);
							VARS.put("{" + name + "y}", to.y);
							VARS.put("{" + name + "z}", to.z);
						}
					}
					System.out.println("[Studio] тропа " + trail.size() + ", столбик " + origin + ", ловушка " + VARS.containsKey("{tx}"));
				});
				waitFor(() -> {
					if (search.isCompletedExceptionally()) {
						search.join();
					}
					return search.isDone();
				}, 2400);
				STEPS.addFirst("settle");
			}
			case "place" -> {
				// place <биом> [шаг поиска]: ближайшая ровная площадка в настоящем мире
				BlockPos[] found = {null};
				CompletableFuture<Void> search = server.submit(() -> {
					ServerPlayer player = player(server);
					// найденное место запоминается: поиск генерирует мир и может идти минутами
					java.nio.file.Path book = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("sites.properties");
					java.util.Properties sites = new java.util.Properties();
					String key = (arg + "/" + (p.length > 2 ? p[2] : "0")).replace(':', '.');
					try {
						if (java.nio.file.Files.exists(book)) {
							try (var in = java.nio.file.Files.newBufferedReader(book)) {
								sites.load(in);
							}
						}
						if (!sites.containsKey(key)) {
							sites.setProperty(key, Long.toString(Nature.find(server.overworld(), arg, p.length > 2 ? Integer.parseInt(p[2]) : 0).asLong()));
							try (var out = java.nio.file.Files.newBufferedWriter(book)) {
								sites.store(out, null);
							}
						}
					} catch (java.io.IOException e) {
						throw new java.io.UncheckedIOException(e);
					}
					found[0] = BlockPos.of(Long.parseLong(sites.getProperty(key)));
					for (String command : new String[]{"gamemode spectator", "gamerule doMobSpawning false", "gamerule doDaylightCycle false",
							"gamerule doWeatherCycle false", "weather clear", "model hide"}) {
						command(server, player.createCommandSourceStack(), command);
					}
					player.teleportTo(server.overworld(), found[0].getX() + .5, found[0].getY() + 1, found[0].getZ() + .5, 0, 0);
				});
				waitFor(() -> {
					if (search.isDone()) {
						origin = found[0];
						System.out.println("[Studio] place " + arg + " " + origin);
					}
					return search.isDone();
				}, 2400);
				STEPS.addFirst("settle");
				STEPS.addFirst("wait 60");
			}
			case "real" -> {
				// настоящий трюк для актёра-игрока: дальше Intruder решает сам
				String[] problem = {null};
				Real.log = -1;
				CompletableFuture<Void> begun = server.submit(() -> {
					for (int i = 0; i < 12; i++) {
						problem[0] = Director.of(server).play(arg, Actor.friend(), true);
						if (problem[0] == null) {
							Real.log = 0;
							break;
						}
					}
				});
				waitFor(() -> {
					if (begun.isDone() && problem[0] != null) {
						throw new IllegalStateException("трюк не вышел: " + problem[0]);
					}
					if (begun.isCompletedExceptionally()) {
						begun.join();
					}
					return begun.isDone() && Real.body(mc) != null;
				}, 200);
			}
			case "lurk" -> {
				// lurk under|roof|corner <тиков ждать> | lurk open|shut: засада на тёмной вышке после real lurk
				CompletableFuture<Void> told = arg.equals("why") ? server.submit(() -> System.out.println("[Studio] " + ru.slaviki.horror.intruder.LurkDesk.why(server, Actor.friend()))) : server.submit(() -> ru.slaviki.horror.intruder.LurkDesk.direct(server, arg, p.length > 2 ? Integer.parseInt(p[2]) : 0));
				waitFor(() -> {
					if (told.isCompletedExceptionally()) {
						told.join();
					}
					return told.isDone();
				}, 100);
			}
			case "follow" -> {
				// follow <расстояние> <высота> [fov]: камера сама держится рядом с Intruder
				double far = Double.parseDouble(arg), up = Double.parseDouble(p[2]);
				Studio.pilot(Real.follow(mc, far, up, p.length > 3 ? Float.parseFloat(p[3]) : 60));
			}
			case "track" -> // track x y z [fov]: камера стоит на месте и поворачивается за ним
					Studio.pilot(Real.track(mc, point(p, 1), p.length > 4 ? Float.parseFloat(p[4]) : 60));
			case "chase" -> {
				// chase x y z look x y z [to x y z тики] [fov N] [stiff 0..1]: камера едет с машиной, точки в её осях (вправо, вверх, вперёд)
				Vec3 eye = raw(p, 1), target = raw(p, 5), end = eye;
				int ticks = 0;
				float fov = 60;
				double stiff = .25;
				for (int i = 8; i < p.length; i++) {
					switch (p[i]) {
						case "to" -> {
							end = raw(p, i + 1);
							ticks = Integer.parseInt(p[i + 4]);
							i += 4;
						}
						case "fov" -> fov = Float.parseFloat(p[++i]);
						case "stiff" -> stiff = Double.parseDouble(p[++i]);
						default -> throw new IllegalArgumentException(p[i]);
					}
				}
				Studio.pilot(Drive.chase(mc, eye, target, end, ticks, fov, stiff));
			}
			case "watch" -> // watch x y z [fov]: камера стоит и провожает машину зрителя
					Studio.pilot(Drive.watch(mc, point(p, 1), p.length > 4 ? Float.parseFloat(p[4]) : 50));
			case "drive" -> {
				// drive x z [x z ...] | drive off: вести машину по точкам
				var way = new java.util.ArrayList<Vec3>();
				for (int i = 1; i + 1 < p.length; i += 2) {
					way.add(base().add(Double.parseDouble(p[i]), 0, Double.parseDouble(p[i + 1])));
				}
				Drive.way(mc, way);
			}
			case "pace" -> Drive.pace = Float.parseFloat(arg);      // не быстрее стольких км/ч, 0 - без предела
			case "far" -> mc.options.renderDistance().set(Integer.parseInt(arg));
			case "overlay" -> Studio.overlay = arg.equals("on");      // приборы, цель и плашки мода в кадре записи
			case "until" -> {
				// until near <блоков> [тиков] | gone [тиков] | say <часть отчёта> [тиков]
				BooleanSupplier done = switch (arg) {
					case "near" -> () -> Real.distance(mc) < Double.parseDouble(p[2]);
					case "gone" -> () -> Real.body(mc) == null;
					case "caught" -> () -> mc.player.getRootVehicle() instanceof ru.slaviki.horror.ride.Vehicle v && v.caught();     // мотор схватил: можно отпускать стартер
					case "lurk" -> () -> ru.slaviki.horror.intruder.LurkDesk.step(server).equals(p[2]);
					case "say" -> () -> Real.report.contains(p[2].replace('_', ' '));
					default -> throw new IllegalArgumentException(arg);
				};
				int last = arg.equals("gone") || arg.equals("caught") ? 2 : 3;
				waitFor(done, p.length > last ? Integer.parseInt(p[last]) : 1200);
			}
			case "wait" -> {
				if (arg.equals("cam")) {
					waitFor(() -> !Studio.moving(), 20 * 120);
				} else {
					wait = Integer.parseInt(arg);
				}
			}
			case "settle" -> settle(mc);
			case "shot" -> {
				// кадр только когда всё вокруг прогрузилось
				if (!Studio.isRecording()) {
					settle(mc);
					STEPS.addFirst("snap " + arg);
				} else {
					Studio.shot(arg);
				}
			}
			case "snap" -> {
				Studio.shot(arg);
				waitFor(() -> !Studio.busy(), 200);
			}
			case "record" -> {
				int fps = 30;
				boolean film = false;
				for (int i = 2; i < p.length; i++) {
					if (p[i].equals("film")) {
						film = true;
					} else {
						fps = Integer.parseInt(p[i]);
					}
				}
				System.out.println("[Studio] запись " + arg + ", зритель " + mc.player.position().subtract(base()) + " поворот " + mc.player.getYRot());
				Studio.startRecording(arg, fps, film);
			}
			case "stop" -> {
				Studio.stopRecording();
				waitFor(() -> !Studio.busy(), 20 * 60);
			}
			case "cam" -> {
				if (arg.equals("off")) {
					Studio.cameraOff();
				} else {
					cam = cam(p, 1);
					Studio.camera(cam);
				}
			}
			case "seek" -> {
				// seek <x y z> <ближе> <дальше> <высота над землёй> <fov> [x y z]: сама найти место, откуда точку видно целиком, поближе к указанной стороне
				Vec3 target = point(p, 1);
				cam = seek(mc, target, Double.parseDouble(p[4]), Double.parseDouble(p[5]), Double.parseDouble(p[6]), Float.parseFloat(p[7]), p.length > 10 ? point(p, 8) : null);
				Studio.camera(cam);
			}
			case "move" -> {
				Studio.Cam from = cam;
				Studio.Cam to = cam(p, 2);
				boolean linear = step.endsWith(" linear");
				cam = to;
				Studio.animate(t -> from.lerp(to, linear ? t : t * t * (3 - 2 * t)), Integer.parseInt(arg));
			}
			case "orbit" -> {
				// orbit <тики> <x y z центра> <радиус> <высота камеры> <от°> <до°> [fov]
				Vec3 center = point(p, 2);
				double radius = Double.parseDouble(p[5]);
				double height = Double.parseDouble(p[6]);
				double from = Double.parseDouble(p[7]);
				double to = Double.parseDouble(p[8]);
				float fov = p.length > 9 ? Float.parseFloat(p[9]) : 40;
				double y = base().y + height;
				Studio.animate(t -> {
					double a = Math.toRadians(from + (to - from) * t);
					return new Studio.Cam(new Vec3(center.x + Math.sin(a) * radius, y, center.z - Math.cos(a) * radius), center, fov, 0);
				}, Integer.parseInt(arg));
				double a = Math.toRadians(to);
				cam = new Studio.Cam(new Vec3(center.x + Math.sin(a) * radius, y, center.z - Math.cos(a) * radius), center, fov, 0);
			}
			case "shake" -> Studio.shake(Float.parseFloat(arg));
			case "fog" -> {
				if (arg.equals("off")) {
					Studio.fog = null;
				} else {
					int rgb = Integer.parseInt(p[3].replace("#", ""), 16);
					Studio.fog = new Studio.Fog(Float.parseFloat(arg), Float.parseFloat(p[2]),
							(rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
				}
			}
			case "bright" -> mc.options.gamma().set(Double.parseDouble(arg));
			case "reload" -> {
				ru.slaviki.horror.gear.client.StudioTablet.forget();
				mc.reloadResourcePacks();
			}
			case "particles" -> {
				// что сейчас летает в воздухе: класс, сколько, цвет
				try {
					for (var field : net.minecraft.client.particle.ParticleEngine.class.getDeclaredFields()) {
						if (java.util.Map.class.isAssignableFrom(field.getType())) {
							field.setAccessible(true);
							for (Object queue : ((java.util.Map<?, ?>) field.get(mc.particleEngine)).values()) {
								if (queue instanceof java.util.Queue<?> all) {
									var count = new java.util.TreeMap<String, Integer>();
									all.forEach(x -> count.merge(x.getClass().getName(), 1, Integer::sum));
									System.out.println("[Studio] particles " + count);
								}
							}
						}
					}
				} catch (IllegalAccessException e) {
					throw new IllegalStateException(e);
				}
			}
			case "skip" -> {
				ru.slaviki.horror.client.atmos.Atmosphere.skip = Integer.parseInt(arg);
				System.out.println("[Studio] кадр " + mc.getMainRenderTarget().width + "x" + mc.getMainRenderTarget().height);
			}
			case "look" -> ru.slaviki.horror.client.atmos.Atmosphere.set(ru.slaviki.horror.client.atmos.Atmosphere.Look.valueOf(arg.toUpperCase(java.util.Locale.ROOT)));
			case "view" -> mc.options.setCameraType(switch (arg) {
				case "back" -> CameraType.THIRD_PERSON_BACK;
				case "front" -> CameraType.THIRD_PERSON_FRONT;
				default -> CameraType.FIRST_PERSON;
			});
			case "errand" -> {
				// errand <дело> [again]: место дня прямо на площадке, при актёре
				BlockPos at = origin;
				waitFor(server.submit(() -> ru.slaviki.horror.story.StudioPlace.here(server.overworld(), Actor.friend(), at, arg, p.length > 2))::isDone, 200);
			}
			case "window" -> {
				// окно игры как есть, вместе с открытым экраном
				try (var image = net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
					Path out = Path.of("..", "showcase", "photo", arg + ".png");
					Files.createDirectories(out.getParent());
					image.writeToFile(out);
				}
			}
			case "gear" -> {
				BlockPos at = origin;
				var done = server.submit(() -> Kit.run(player(server), at, p));
				waitFor(() -> {
					if (done.isDone()) {
						done.join();      // ошибка в наборе должна срывать сцену, а не теряться
					}
					return done.isDone();
				}, 200);
			}
			case "turn" -> ru.slaviki.horror.gear.client.StudioTablet.turn(Float.parseFloat(arg), Integer.parseInt(p[2]));
			case "reel" -> ru.slaviki.horror.gear.client.StudioTablet.reel(Path.of("..", "showcase", "video", arg + ".tape"));
			case "tape" -> ru.slaviki.horror.gear.client.StudioTablet.tape(Path.of("..", "showcase", "photo", arg + ".jpg"));
			case "night" -> ru.slaviki.horror.gear.client.StudioTablet.night();
			case "tab" -> ru.slaviki.horror.gear.client.StudioTablet.map();
			case "close" -> {
				if (mc.screen != null) {
					mc.screen.onClose();
				}
			}
			case "hold" -> {
				// hold <предмет> [offhand]: взять в руку живого зрителя
				var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(arg));
				var hand = p.length > 2 ? net.minecraft.world.InteractionHand.OFF_HAND : net.minecraft.world.InteractionHand.MAIN_HAND;
				server.execute(() -> player(server).setItemInHand(hand, new net.minecraft.world.item.ItemStack(item)));
			}
			case "gaze" -> {
				// gaze <поворот> <наклон> [градусов в тик] | gaze him [скорость] | gaze off
				Real.gazeHim = arg.equals("him");
				if (arg.equals("base")) {
					Real.gazeBase = mc.player.getYRot();
				} else if (arg.equals("off")) {
					Real.gazeSpeed = 0;
				} else if (Real.gazeHim) {
					Real.gazeSpeed = p.length > 2 ? Float.parseFloat(p[2]) : 9;
				} else {
					Real.gazeYaw = Real.yaw(arg);
					Real.gazePitch = Float.parseFloat(p[2]);
					Real.gazeSpeed = p.length > 3 ? Float.parseFloat(p[3]) : 9;
				}
			}
			case "catch" -> // catch scare|knock|kill [блоков [поворот]] | catch hang x y z: сидит там в кроне и готов повиснуть
			{
				BlockPos at = origin;
				server.execute(() -> {
					ServerPlayer who = player(server);
					if (arg.equals("hang")) {
						ru.slaviki.horror.intruder.StudioCatch.hang(who, net.minecraft.world.phys.Vec3.atBottomCenterOf(at).add(Double.parseDouble(p[2]), Double.parseDouble(p[3]), Double.parseDouble(p[4])));
					} else {
						ru.slaviki.horror.intruder.StudioCatch.start(who, arg, p.length > 2 ? Double.parseDouble(p[2]) : 6, p.length > 3 ? Real.yaw(p[3]) : who.getYRot());
					}
				});
			}
			case "paper" -> ru.slaviki.horror.story.client.StudioPaper.step(mc, p);
			case "swing" -> mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
			case "screenkey" -> {       // screenkey <код GLFW>: нажать клавишу в открытом окне
				if (mc.screen != null) {
					mc.screen.keyPressed(Integer.parseInt(arg), 0, 0);
				}
			}
			case "inventory" -> mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
			case "key" -> {
				// key forward|sprint|sneak|jump|use|left|right|back on|off, key ride:start|blade|horn on|off
				if (arg.startsWith("ride:")) {
					for (var mapping : mc.options.keyMappings) {
						if (mapping.getName().contains("slaviki_ride") && mapping.getName().endsWith(arg.substring(5))) {
							if (p[2].equals("on")) {
								ru.slaviki.horror.ride.client.RideClient.STUDIO.add(mapping.getName());
							} else {
								ru.slaviki.horror.ride.client.RideClient.STUDIO.remove(mapping.getName());
							}
						}
					}
					return;
				}
				var key = switch (arg) {
					case "forward" -> mc.options.keyUp;
					case "sprint" -> mc.options.keySprint;
					case "sneak" -> mc.options.keyShift;
					case "jump" -> mc.options.keyJump;
					case "left" -> mc.options.keyLeft;
					case "right" -> mc.options.keyRight;
					case "back" -> mc.options.keyDown;
					default -> mc.options.keyUse;
				};
				key.setDown(p[2].equals("on"));
				if (key == mc.options.keyUse && key.isDown()) {
					mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND);
				}
			}
			case "free" -> {        // free on: без потолка кадров, чтобы видеть настоящую цену кадра
				mc.options.framerateLimit().set(arg.equals("on") ? 260 : 60);
				mc.options.enableVsync().set(false);
			}
			case "hud" -> mc.options.hideGui = arg.equals("off");
			default -> {
				BlockPos at = origin;
				server.execute(() -> {
					CommandSourceStack source = player(server).createCommandSourceStack();
					if (at == null && step.startsWith("actor ")) {
						source = source.withPosition(Vec3.ZERO).withRotation(Vec2.ZERO);      // без площадки актёры ставятся по координатам мира
					}
					if (at != null) {
						source = source.withPosition(Vec3.atBottomCenterOf(at)).withRotation(Vec2.ZERO);
					}
					command(server, source, step);
				});
				wait = Studio.isRecording() ? 0 : 2;
			}
		}
	}

	/** Сервер догнал сцену, чанки у камеры и там, куда она смотрит, пришли и нарисованы */
	private static void settle(Minecraft mc) {
		int[] calm = {0};
		CompletableFuture<?>[] server = {mc.getSingleplayerServer().submit(() -> { })};
		waitFor(() -> {
			boolean ready = server[0].isDone() && mc.levelRenderer.hasRenderedAllSections();
			if (ready && cam != null) {
				for (Vec3 at : new Vec3[]{cam.eye(), cam.eye().lerp(cam.target(), .5), cam.target()}) {
					BlockPos pos = BlockPos.containing(at);
					for (int i = 0; i < 9; i++) {
						ready &= mc.level.getChunkSource().hasChunk((pos.getX() >> 4) + i % 3 - 1, (pos.getZ() >> 4) + i / 3 - 1);
					}
				}
			}
			calm[0] = ready ? calm[0] + 1 : 0;
			return calm[0] >= 15;
		}, 20 * 90);
	}

	private static ServerPlayer player(IntegratedServer server) {
		return server.getPlayerList().getPlayers().get(0);
	}

	private static void command(IntegratedServer server, CommandSourceStack source, String command) {
		server.getCommands().performPrefixedCommand(source.withPermission(4), command);
	}

	// ---------- разбор камеры: x y z look x y z [fov N] [roll N] ----------

	private static Vec3 base() {
		return origin == null ? Vec3.ZERO : Vec3.atBottomCenterOf(origin);
	}

	private static Vec3 point(String[] p, int i) {
		return base().add(Double.parseDouble(p[i]), Double.parseDouble(p[i + 1]), Double.parseDouble(p[i + 2]));
	}

	private static Vec3 raw(String[] p, int i) {
		return new Vec3(Double.parseDouble(p[i]), Double.parseDouble(p[i + 1]), Double.parseDouble(p[i + 2]));
	}

	private static Studio.Cam seek(Minecraft mc, Vec3 target, double near, double far, double height, float fov, Vec3 side) {
		Vec3 best = null;
		double top = -1e9;
		var pos = new BlockPos.MutableBlockPos();
		for (int turn = 0; turn < 48; turn++) {
			double angle = turn * Math.PI / 24;
			for (double r = near; r <= far; r += .75) {
				double x = target.x + Math.sin(angle) * r, z = target.z + Math.cos(angle) * r;
				// карты высот без листвы у клиента нет: землю ищем сверху вниз сами
				double ground = target.y + 9;
				while (ground > target.y - 14) {
					var under = mc.level.getBlockState(pos.set(x, ground - 1, z));
					if (!under.getCollisionShape(mc.level, pos).isEmpty() && !under.is(net.minecraft.tags.BlockTags.LEAVES) && !under.is(net.minecraft.tags.BlockTags.LOGS)) {
						break;
					}
					ground--;
				}
				for (double up : new double[]{height, height + .8, height + 2}) {
					Vec3 eye = new Vec3(x, ground + up, z);
					boolean room = true;
					for (int i = 0; i < 27 && room; i++) {
						pos.set(eye.x + (i % 3 - 1) * .6, eye.y + (i / 3 % 3 - 1) * .5, eye.z + (i / 9 - 1) * .6);
						room = mc.level.getBlockState(pos).isAir() || mc.level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.SNOW) && eye.y > pos.getY() + .7;
					}
					if (!room) {
						continue;
					}
					Vec3 right = target.subtract(eye).cross(new Vec3(0, 1, 0)).normalize();
					double score = -Math.abs(up - height) * .4 - Math.abs(eye.y - target.y) * .15 - (side == null ? 0 : eye.subtract(target).multiply(1, 0, 1).normalize().distanceTo(side.subtract(target).multiply(1, 0, 1).normalize()) * 1.5);
					for (int i = 0; i < 15; i++) {
						Vec3 to = target.add(right.scale((i % 5 - 2) * .7)).add(0, (i / 5 - 1) * .7, 0);
						var hit = mc.level.clip(new net.minecraft.world.level.ClipContext(eye, to, net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, mc.player));
						score += hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS || hit.getLocation().distanceTo(target) < 1.4 ? 1 : -.4;
					}
					if (score > top) {
						top = score;
						best = eye;
					}
				}
			}
		}
		if (best == null) {
			throw new IllegalStateException("Камере негде встать у " + target);
		}
		System.out.printf(java.util.Locale.ROOT, "[Studio] камера %s, видно %.1f%n", best.subtract(base()), top);
		return new Studio.Cam(best, target, fov, 0);
	}

	private static Studio.Cam cam(String[] p, int i) {
		Vec3 eye = point(p, i);
		Vec3 target = null;
		float fov = cam == null ? 50 : cam.fov();
		float roll = 0;
		for (int k = i + 3; k < p.length; k++) {
			switch (p[k]) {
				case "look" -> {
					target = point(p, k + 1);
					k += 3;
				}
				case "fov" -> fov = Float.parseFloat(p[++k]);
				case "roll" -> roll = Float.parseFloat(p[++k]);
				case "linear" -> { }
				default -> throw new IllegalArgumentException("Не понимаю \"" + p[k] + "\"");
			}
		}
		if (target == null) {
			throw new IllegalArgumentException("Камере нужно look x y z");
		}
		return new Studio.Cam(eye, target, fov, roll);
	}

	private static void finish(Minecraft mc, String result) {
		running = false;
		Drive.way(mc, java.util.List.of());
		Studio.overlay = false;
		Drive.pace = 0;
		mc.options.renderDistance().set(10);
		Real.gazeSpeed = 0;
		Studio.stopRecording();
		Studio.cameraOff();
		Studio.fog = null;
		cam = null;
		mc.options.hideGui = false;
		mc.options.gamma().set(oldGamma);
		if (origin != null) {
			IntegratedServer server = mc.getSingleplayerServer();
			Vec3 at = base();
			server.execute(() -> {
				// оставляем игрока на площадке лицом к модели, чтобы можно было осмотреться
				ServerPlayer player = player(server);
				command(server, player.createCommandSourceStack(), "gamemode creative");
				player.teleportTo(server.overworld(), at.x, at.y, at.z - 5, 0, 0);
			});
		}
		try {
			Files.writeString(mc.gameDirectory.toPath().resolve("scene.done"), result);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}
}
