package ru.slaviki.horror.voice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.mojang.logging.LogUtils;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.gear.Tablets;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.gear.Watch;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.IntruderInit;
import ru.slaviki.horror.intruder.IntruderSounds;
import ru.slaviki.horror.signal.Flares;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.tests.VoiceCheck;

/** Кто что слышит: на месте, по рации, в планшете и рядом с ними. Каждый звук - ровно один раз */
public class HearingTests implements FabricGameTest {
	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper test, Vec3 at) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.getInventory().clearContent();
		player.moveTo(at.x, at.y, at.z);
		return player;
	}

	private static void leave(GameTestHelper test, ServerPlayer... players) {
		for (ServerPlayer player : players) {
			Watch.close(player);
			if (test.getLevel().getServer().getPlayerList().getPlayer(player.getUUID()) == player) {
				test.getLevel().getServer().getPlayerList().remove(player);
			}
		}
	}

	private static List<SoundEvent> packets(ServerPlayer player) {
		try {
			var field = ServerCommonPacketListenerImpl.class.getDeclaredField("connection");
			field.setAccessible(true);
			var channel = Connection.class.getDeclaredField("channel");
			channel.setAccessible(true);
			EmbeddedChannel pipe = (EmbeddedChannel) channel.get(field.get(player.connection));
			pipe.runPendingTasks();
			List<Object> all = new ArrayList<>();
			for (Object packet; (packet = pipe.readOutbound()) != null; ) {
				if (packet instanceof ClientboundBundlePacket bundle) {
					bundle.subPackets().forEach(all::add);
				} else {
					all.add(packet);
				}
			}
			List<SoundEvent> out = new ArrayList<>();
			for (Object packet : all) {
				if (packet instanceof ClientboundSoundPacket sound) {
					out.add(sound.getSound().value());
				} else if (packet instanceof ClientboundSoundEntityPacket sound) {
					out.add(sound.getSound().value());
				} else if (packet instanceof ClientboundExplodePacket boom) {
					out.add(boom.getExplosionSound().value());
				}
			}
			return out;
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static TripodEntity camera(ServerPlayer owner, BlockPos pos) {
		ServerLevel level = owner.serverLevel();
		level.getChunk(pos);
		level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
		ItemStack stack = new ItemStack(Things.CAMERA_ITEM);
		owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
		stack.useOn(new UseOnContext(owner, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false)));
		TripodEntity camera = (TripodEntity) level.getBlockEntity(pos);
		ItemStack tablet = new ItemStack(Things.TABLET);
		owner.setItemInHand(InteractionHand.MAIN_HAND, tablet);
		Tablets.link(owner, tablet, camera);
		tablet.use(level, owner, InteractionHand.MAIN_HAND);
		return camera;
	}

	private static long count(List<SoundEvent> all, SoundEvent sound) {
		return all.stream().filter(s -> s == sound).count();
	}

	/** Голос на кадр, минуя микрофон: 20 мс по часам */
	private static void talk(ServerPlayer player, double seconds) {
		short[] pcm = VoiceCheck.speech(seconds, -22, t -> 140, .2);
		for (int i = 0; i + Dsp.FRAME <= pcm.length; i += Dsp.FRAME) {
			Voice.microphone(player.getUUID(), VoiceTests.pack(Arrays.copyOfRange(pcm, i, i + Dsp.FRAME)), false);
			sleep(20);
		}
		Voice.microphone(player.getUUID(), new byte[0], false);
		sleep(200);
	}

	private static void sleep(int ms) {
		try {
			Thread.sleep(ms);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** Матрица ТЗ: шаг друга, шаг Intruder, дверь, колокольчик, ракета, взрыв */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_hearing")
	public void everyoneHearsOnce(GameTestHelper test) {
		Voice voice = VoiceTests.voice();
		ServerLevel level = test.getLevel();
		Vec3 home = test.absoluteVec(new Vec3(0, 60, 0));
		BlockPos event = BlockPos.containing(home.add(5, 0, 0));
		level.setBlockAndUpdate(event.below(), Blocks.STONE.defaultBlockState());
		ServerPlayer talker = player(test, home), there = player(test, home.add(8, 0, 0));
		ServerPlayer radio = player(test, home.add(1500, 0, 0)), nearRadio = player(test, home.add(1503, 0, 0));
		ServerPlayer viewer = player(test, home.add(0, 0, 1500)), nearViewer = player(test, home.add(3, 0, 1500));
		talker.getInventory().setItem(0, new ItemStack(Radios.RADIO));
		radio.getInventory().setItem(0, new ItemStack(Radios.RADIO));
		camera(viewer, event.offset(0, 0, 4));
		test.assertTrue(Watch.watch(viewer, 0), "камера не включилась");
		Map<UUID, List<SoundEvent>> air = new LinkedHashMap<>(), tablet = new LinkedHashMap<>();
		voice.air.post = (player, sound) -> air.computeIfAbsent(player.getUUID(), id -> new CopyOnWriteArrayList<>()).add(sound.sound().value());
		var before = voice.mics.post;
		voice.mics.post = (player, sound) -> tablet.computeIfAbsent(player.getUUID(), id -> new CopyOnWriteArrayList<>()).add(sound.sound().value());
		StringBuilder table = new StringBuilder("звук | на месте | по рации | рядом с рацией | в планшете | рядом с планшетом");
		Vec3 at = Vec3.atBottomCenterOf(event);

		List<SoundEvent> live = new ArrayList<>(), screen = new ArrayList<>();
		record Case(String name, SoundEvent sound, boolean client, Runnable play) {
		}
		Intruder him = IntruderInit.TYPE.create(level);
		him.setNoAi(true);
		him.setNoGravity(true);
		List<Case> cases = List.of(
				new Case("шаг друга", SoundEvents.STONE_STEP, false, () -> {
					there.moveTo(at.x, at.y, at.z);
					level.playSound(null, at.x, at.y, at.z, SoundEvents.STONE_STEP, SoundSource.PLAYERS, .15f, 1);
					there.moveTo(home.x + 8, home.y, home.z);
				}),
				new Case("дверь", SoundEvents.WOODEN_DOOR_OPEN, false, () -> level.playSound(null, event, SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 1, 1)),
				new Case("колокольчик", SoundEvents.BELL_BLOCK, false, () -> level.playSound(null, event, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2.5f, 1.9f)),
				new Case("пуск ракеты", SoundEvents.FIREWORK_ROCKET_LAUNCH, false, () -> Flares.launch(level, at, there)),
				new Case("хлопок ракеты", SoundEvents.FIREWORK_ROCKET_LARGE_BLAST_FAR, true, () -> {
				}),
				new Case("взрыв", SoundEvents.GENERIC_EXPLODE.value(), false, () -> level.explode(null, at.x, at.y, at.z, 1, Level.ExplosionInteraction.NONE)),
				new Case("шаг Intruder", IntruderSounds.STEP_FLOOR, true, () -> {
					him.moveTo(at.x, at.y, at.z);
					him.steps(Intruder.Steps.HEAVY);
					level.addFreshEntity(him);
				}));
		voice.air.press(talker, true);
		int start = 30, each = 40;
		for (int i = 0; i < cases.size(); i++) {
			Case one = cases.get(i);
			test.runAfterDelay(start + i * each, () -> {
				packets(there);
				packets(viewer);
				// хлопок приходит через секунду после пуска: счёт пуска ему не обнуляем
				if (!one.name.equals("хлопок ракеты")) {
					air.clear();
					tablet.clear();
					live.clear();
					screen.clear();
				}
				one.play.run();
			});
			if (one.sound == IntruderSounds.STEP_FLOOR) {
				test.runAfterDelay(start + i * each + 5, () -> {
					him.setOnGround(true);
					him.setPos(at.x + 1.2, at.y, at.z);
				});
			}
			test.runAfterDelay(start + i * each + each - 5, () -> {
				live.addAll(packets(there));
				screen.addAll(packets(viewer));
				long here = count(live, one.sound), shown = count(screen, one.sound);
				long r = count(air.getOrDefault(radio.getUUID(), List.of()), one.sound), nr = count(air.getOrDefault(nearRadio.getUUID(), List.of()), one.sound);
				long nv = count(tablet.getOrDefault(nearViewer.getUUID(), List.of()), one.sound);
				boolean step = one.sound == IntruderSounds.STEP_FLOOR;
				table.append(String.format("; %s | %s | %d | %d | %s | %d", one.name, one.client ? "сам клиент" : here, r, nr, step ? "сам клиент" : shown, nv));
				LogUtils.getLogger().info("слышимость: {}", table);
				test.assertTrue(one.client ? here == 0 : here == 1, one.name + " на месте " + here + table);
				test.assertTrue(r == 1 && nr == 1, one.name + " по рации " + r + ", рядом с ней " + nr + table);
				test.assertTrue(shown == (step ? 0 : 1) && nv == 1, one.name + " в планшете " + shown + ", рядом " + nv + table);
				test.assertTrue(!air.containsKey(talker.getUUID()) && !air.containsKey(there.getUUID()) && !tablet.containsKey(talker.getUUID()), one.name + " вернулся туда, где прозвучал");
			});
		}
		test.runAfterDelay(start + cases.size() * each + 5, () -> {
			// закрыл планшет и отпустил кнопку: тишина у всех
			Watch.close(viewer);
			voice.air.press(talker, false);
		});
		test.runAfterDelay(start + cases.size() * each + 10, () -> {
			packets(viewer);
			air.clear();
			tablet.clear();
			level.playSound(null, event, SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 1, 1);
			him.setPos(at.x + 3, at.y, at.z);
		});
		test.runAfterDelay(start + cases.size() * each + 14, () -> {
			test.assertTrue(air.isEmpty() && tablet.isEmpty() && packets(viewer).isEmpty(), "связь закрыта, а слышно: " + air + tablet);
			voice.mics.post = before;
			him.discard();
			leave(test, talker, there, radio, nearRadio, viewer, nearViewer);
			test.succeed();
		});
	}

	/** Рядом с говорящим рация не повторяет его голос и звуки вокруг, дальше - заменяет живой голос, а не добавляется к нему */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_echo")
	public void noEcho(GameTestHelper test) {
		Voice voice = VoiceTests.voice();
		ServerLevel level = test.getLevel();
		Vec3 home = test.absoluteVec(new Vec3(0, 60, 0));
		ServerPlayer talker = player(test, home), close = player(test, home.add(5, 0, 0)), far = player(test, home.add(30, 0, 0)), other = player(test, home.add(8, 0, 0));
		for (ServerPlayer one : List.of(talker, close, far, other)) {
			one.getInventory().setItem(0, new ItemStack(Radios.RADIO));
		}
		List<UUID> heard = new CopyOnWriteArrayList<>(), mine = List.of(talker.getUUID(), close.getUUID(), far.getUUID(), other.getUUID());
		voice.air.post = (player, sound) -> {
			if (mine.contains(player.getUUID())) {      // канал один: рацию может держать и человек из соседнего теста
				heard.add(player.getUUID());
			}
		};
		voice.air.press(talker, true);
		test.assertTrue(voice.air.listening(close.getUUID()) && voice.air.listening(far.getUUID()), "канал не открылся");
		talk(talker, .6);
		int near = VoiceTests.CHAT.frames("ear", close), away = VoiceTests.CHAT.frames("ear", far);
		test.assertTrue(near == 0 && away > 15, "в ухо рядом " + near + " кадров, вдали " + away);
		test.assertTrue(!Voice.already(talker.getUUID(), close.getUUID(), 48) && Voice.already(talker.getUUID(), far.getUUID(), 48), "живой голос заглушен не у того");
		level.playSound(null, talker.blockPosition(), SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 1, 1);
		test.assertTrue(heard.equals(List.of(far.getUUID())), "дверь по рации услышали: " + heard.size());

		// двое в эфире у одной двери: далёкому она хлопает один раз
		heard.clear();
		voice.air.press(other, true);
		level.playSound(null, talker.blockPosition(), SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.BLOCKS, 1, 1);
		test.assertTrue(heard.equals(List.of(far.getUUID())), "дверь из двух раций: " + heard.size());
		voice.air.press(other, false);

		// отошёл - рация заговорила, без нового нажатия
		close.moveTo(home.x + 20, home.y, home.z);
		test.runAfterDelay(8, () -> {
			talk(talker, .6);
			test.assertTrue(VoiceTests.CHAT.frames("ear", close) > 15, "отошёл от говорящего, а рация молчит");
			voice.air.press(talker, false);
			test.assertTrue(!Voice.already(talker.getUUID(), far.getUUID(), 48), "кнопку отпустили, а живой голос всё ещё заглушен");
			int was = VoiceTests.CHAT.frames("ear", far);
			sleep(800);
			int quiet = VoiceTests.CHAT.frames("ear", far);
			sleep(300);
			test.assertTrue(VoiceTests.CHAT.frames("ear", far) == quiet, "эфир не замолчал: после кнопки " + (quiet - was) + " кадров, и ещё идут");
			leave(test, talker, close, far, other);
			test.succeed();
		});
	}

	/** Говорящий у камеры и в эфире: зритель с рацией слышит его один раз, без рации - из планшета. Закрыл планшет, вышел - линии закрыты */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_tablet_voice")
	public void tabletAndRadioDoNotDouble(GameTestHelper test) {
		Voice voice = VoiceTests.voice();
		Vec3 home = test.absoluteVec(new Vec3(0, 60, 0));
		ServerPlayer talker = player(test, home), viewer = player(test, home.add(0, 0, 1500));
		talker.getInventory().setItem(0, new ItemStack(Radios.RADIO));
		camera(viewer, BlockPos.containing(home.add(4, 0, 0)));
		test.assertTrue(Watch.watch(viewer, 0), "камера не включилась");
		test.runAfterDelay(30, () -> {
			talk(talker, .4);
			int alone = VoiceTests.CHAT.frames("point", viewer);
			test.assertTrue(alone > 10, "голос у камеры в планшете: " + alone);
			viewer.getInventory().setItem(8, new ItemStack(Radios.RADIO));
			voice.air.press(talker, true);
			talk(talker, .6);
			test.assertTrue(VoiceTests.CHAT.frames("ear", viewer) > 15 && VoiceTests.CHAT.frames("point", viewer) == alone,
					"вдвоём: рация " + VoiceTests.CHAT.frames("ear", viewer) + ", планшет +" + (VoiceTests.CHAT.frames("point", viewer) - alone));
			voice.air.press(talker, false);
			Watch.close(viewer);
		});
		test.runAfterDelay(34, () -> {
			int was = VoiceTests.CHAT.frames("point", viewer);
			talk(talker, .3);
			test.assertTrue(VoiceTests.CHAT.frames("point", viewer) == was, "планшет закрыт, а голос оттуда идёт");
			test.assertTrue(!Voice.already(talker.getUUID(), viewer.getUUID(), 48), "планшет закрыт, а живой голос заглушен");
			leave(test, talker, viewer);
			test.succeed();
		});
	}

	/** Станция: рядом с говорящим не повторяет его, у приёмной станции слышно её, а не её и рацию вместе; её щелчки по кругу не идут */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100, batch = "slaviki_station_echo")
	public void stationDoesNotHowl(GameTestHelper test) {
		Voice voice = VoiceTests.voice();
		ServerLevel level = test.getLevel();
		BlockPos a = test.absolutePos(new BlockPos(2, 2, 2)), b = a.offset(90, 0, 0);
		for (BlockPos pos : List.of(a, b)) {
			level.getChunk(pos);
			level.setBlock(pos, StoryInit.RADIO.defaultBlockState().setValue(RadioBlock.ON, true).setValue(RadioBlock.LIT, true), 3);
		}
		ServerPlayer talker = player(test, a.offset(2, 0, 0).getBottomCenter()), guest = player(test, b.offset(3, 0, 0).getBottomCenter()), own = player(test, b.offset(-3, 0, 0).getBottomCenter()),
				away = player(test, b.offset(14, 0, 0).getBottomCenter());
		for (ServerPlayer one : List.of(talker, own, away)) {
			one.getInventory().setItem(0, new ItemStack(Radios.RADIO));
		}
		List<SoundEvent> heard = new CopyOnWriteArrayList<>();
		voice.air.post = (player, sound) -> heard.add(sound.sound().value());
		voice.air.press(talker, true);
		test.assertTrue(voice.air.rooms(talker.getUUID()) == 1, "станций говорит " + voice.air.rooms(talker.getUUID()) + ", нужна одна, дальняя");
		level.playSound(null, a, StoryInit.STATIC, SoundSource.BLOCKS, 1, 1);
		test.assertTrue(heard.isEmpty(), "треск станции ушёл обратно в эфир: " + heard);
		talk(talker, .5);
		int[] point = {VoiceTests.CHAT.frames("point", guest), VoiceTests.CHAT.frames("point", own), VoiceTests.CHAT.frames("point", away)};
		int[] ear = {VoiceTests.CHAT.frames("ear", guest), VoiceTests.CHAT.frames("ear", own), VoiceTests.CHAT.frames("ear", away)};
		test.assertTrue(point[0] > 10 && ear[0] == 0 && point[1] > 10 && ear[1] == 0 && point[2] == 0 && ear[2] > 10,
				"станция " + Arrays.toString(point) + ", в ухо " + Arrays.toString(ear) + " (без рации, с рацией у станции, с рацией в 14 блоках)");
		voice.air.press(talker, false);
		for (BlockPos pos : List.of(a, b)) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		}
		leave(test, talker, guest, own, away);
		test.succeed();
	}

	/** Умер и возродился, вышел из мира: ничего не висит, рация друга работает дальше. Другие измерения в сборке закрыты (Sealed) */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_leaving")
	public void leavingClosesTheAir(GameTestHelper test) {
		Voice voice = VoiceTests.voice();
		ServerLevel level = test.getLevel();
		Vec3 home = test.absoluteVec(new Vec3(0, 60, 0));
		ServerPlayer talker = player(test, home), friend = player(test, home.add(100, 0, 0));
		ServerPlayer[] now = {friend};
		talker.getInventory().setItem(0, new ItemStack(Radios.RADIO));
		friend.getInventory().setItem(0, new ItemStack(Radios.RADIO));
		friend.teleportTo(level.getServer().getLevel(Level.NETHER), 0, 100, 0, 0, 0);
		test.assertTrue(friend.level() == level, "Незер открыт: проверь, что связь и планшет переживают портал");
		voice.air.press(talker, true);
		test.assertTrue(voice.air.listening(friend.getUUID()), "друг не слышит");
		friend.setHealth(0);
		test.runAfterDelay(8, () -> {
			test.assertTrue(!voice.air.listening(friend.getUUID()), "мёртвый слушает рацию");
			now[0] = level.getServer().getPlayerList().respawn(friend, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
			now[0].setGameMode(GameType.SURVIVAL);
			now[0].moveTo(home.x + 100, home.y, home.z);
			now[0].getInventory().setItem(0, new ItemStack(Radios.RADIO));
		});
		test.runAfterDelay(16, () -> {
			test.assertTrue(voice.air.listening(friend.getUUID()), "возродился, а рация молчит");
			int was = VoiceTests.CHAT.frames("ear", now[0]);
			talk(talker, .4);
			test.assertTrue(VoiceTests.CHAT.frames("ear", now[0]) > was + 8, "после возрождения не слышно");
			leave(test, talker);
		});
		test.runAfterDelay(20, () -> {
			test.assertTrue(!voice.air.talking(talker.getUUID()) && !voice.air.listening(friend.getUUID()), "говорящий вышел, а эфир висит");
			sleep(500);
			int was = VoiceTests.CHAT.frames("ear", now[0]);
			sleep(200);
			test.assertTrue(VoiceTests.CHAT.frames("ear", now[0]) == was, "говорящий вышел, а звук идёт");
			leave(test, now[0]);
			test.succeed();
		});
	}

	/** Хруст слышит друг, который стоит рядом: сервер шлёт его на 28 блоков, и в sounds.json стоит то же число */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 60, batch = "slaviki_crunch")
	public void crunchReachesFriend(GameTestHelper test) throws java.io.IOException {
		ServerLevel level = test.getLevel();
		Vec3 home = test.absoluteVec(new Vec3(0, 60, 0));
		com.google.gson.JsonObject json;
		try (var in = getClass().getResourceAsStream("/assets/slavikihorror/sounds.json")) {
			json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
		}
		StringBuilder line = new StringBuilder();
		for (SoundEvent sound : List.of(IntruderSounds.BITE, IntruderSounds.CHEW, IntruderSounds.DEVOUR, IntruderSounds.STEP_GROUND, IntruderSounds.STEP_FLOOR)) {
			for (var file : json.getAsJsonObject(sound.getLocation().getPath()).getAsJsonArray("sounds")) {
				float drawn = file.getAsJsonObject().get("attenuation_distance").getAsFloat();
				test.assertTrue(drawn == sound.getRange(.6f), sound.getLocation() + ": сервер шлёт на " + sound.getRange(.6f) + ", а слышно на " + drawn);
			}
		}
		for (int far : new int[]{5, 10, 16, 24}) {
			ServerPlayer friend = player(test, home.add(far, 0, 0));
			packets(friend);
			level.playSound(null, home.x, home.y, home.z, IntruderSounds.CHEW, SoundSource.HOSTILE, .6f, 1);
			long got = count(packets(friend), IntruderSounds.CHEW);
			double loud = .6 * (1 - far / IntruderSounds.CHEW.getRange(.6f));
			line.append(String.format(" %d блоков: %.2f;", far, loud));
			test.assertTrue(got == 1 && (far > 16 || loud > .2), "в " + far + " блоках хруст " + got + ", громкость " + loud);
			leave(test, friend);
		}
		LogUtils.getLogger().info("хруст:{}", line);
		test.succeed();
	}
}
