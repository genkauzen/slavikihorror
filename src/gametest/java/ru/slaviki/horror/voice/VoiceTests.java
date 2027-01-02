package ru.slaviki.horror.voice;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.api.Voices;
import ru.slaviki.horror.api.Voices.Mood;
import ru.slaviki.horror.consent.Consent;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.wear.Wear;
import ru.slaviki.horror.wear.Belt;
import ru.slaviki.horror.wear.WearInit;
import ru.slaviki.tests.VoiceCheck;

/** Голоса и рации на настоящем сервере, но с подставным голосовым чатом: настоящий включает микрофон */
public class VoiceTests implements FabricGameTest {
	/** Помнит, кому что пришло. Сжатия нет, кадры как есть. */
	static final class FakeChat implements Chat {
		final Map<String, List<short[]>> got = new ConcurrentHashMap<>();

		int frames(String kind, ServerPlayer player) {
			return got.getOrDefault(kind + player.getUUID(), List.of()).size();
		}

		@Override
		public boolean hears(ServerPlayer player) {
			return true;
		}

		@Override
		public Codec codec() {
			return new Codec() {
				@Override
				public byte[] encode(short[] frame) {
					return pack(frame);
				}

				@Override
				public short[] decode(byte[] packet) {
					short[] out = new short[packet.length / 2];
					ByteBuffer.wrap(packet).asShortBuffer().get(out);
					return out;
				}

				@Override
				public void close() {
				}
			};
		}

		private Line line(String key) {
			Codec codec = codec();
			return new Line() {
				@Override
				public void send(byte[] packet) {
					got.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>()).add(codec.decode(packet));
				}

				@Override
				public void close() {
				}
			};
		}

		@Override
		public Line at(ServerLevel level, Vec3 at, float distance, UUID listener) {
			return line("point" + listener);
		}

		@Override
		public Line ear(ServerPlayer listener) {
			return line("ear" + listener.getUUID());
		}

		@Override
		public Line around(ServerPlayer holder, float distance, Predicate<UUID> who) {
			Codec codec = codec();
			return new Line() {
				@Override
				public void send(byte[] packet) {
					for (ServerPlayer p : holder.serverLevel().players()) {
						if (p.distanceTo(holder) < distance && who.test(p.getUUID())) {
							got.computeIfAbsent("around" + p.getUUID(), k -> new CopyOnWriteArrayList<>()).add(codec.decode(packet));
						}
					}
				}

				@Override
				public void close() {
				}
			};
		}
	}

	static final FakeChat CHAT = new FakeChat();

	static byte[] pack(short[] frame) {
		ByteBuffer out = ByteBuffer.allocate(frame.length * 2);
		out.asShortBuffer().put(frame);
		return out.array();
	}

	static Voice voice() {
		Voice.connect(CHAT);
		return Voice.current();
	}

	/** Сервер тестов тикает быстрее настоящего времени, а звук идёт по часам, поэтому ждём прямо здесь */
	private static void until(GameTestHelper test, String what, BooleanSupplier ready) {
		long end = System.currentTimeMillis() + 5000;
		while (!ready.getAsBoolean()) {
			test.assertTrue(System.currentTimeMillis() < end, "не дождались: " + what);
			sleep(10);
		}
	}

	private static void sleep(int ms) {
		try {
			Thread.sleep(ms);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** Точки далеко друг от друга и от чужих тестов */
	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper test, double x) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.getInventory().clearContent();
		Vec3 at = test.absoluteVec(new Vec3(x, 60, 0));
		player.moveTo(at.x, at.y, at.z);
		return player;
	}

	private static void leave(GameTestHelper test, ServerPlayer... players) {
		for (ServerPlayer player : players) {
			if (test.getLevel().getServer().getPlayerList().getPlayer(player.getUUID()) == player) {
				test.getLevel().getServer().getPlayerList().remove(player);
			}
		}
	}

	private static ItemStack radio(int channel) {
		ItemStack radio = new ItemStack(Radios.RADIO);
		radio.set(Radios.CHANNEL, channel);
		return radio;
	}

	private static short[] speech(double seconds) {
		return VoiceCheck.speech(seconds, -22, t -> 140, .2);
	}

	/** Говорит в микрофон: пакеты по 20 мс, в конце пустой */
	private static void talk(ServerPlayer player, short[] pcm, int pace) {
		for (int i = 0; i + Dsp.FRAME <= pcm.length; i += Dsp.FRAME) {
			Voice.microphone(player.getUUID(), pack(Arrays.copyOfRange(pcm, i, i + Dsp.FRAME)), false);
			sleep(pace);
		}
		Voice.microphone(player.getUUID(), new byte[0], false);
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void soundMath(GameTestHelper test) {
		try {
			VoiceCheck.run();
			gaps();
			ears();
		} catch (AssertionError e) {
			test.fail(e.getMessage());
		}
		test.succeed();
	}

	/** Потерянный кадр посреди слова не превращается в тишину, а конец фразы - превращается */
	private static void gaps() {
		Frames frames = new Frames();
		short[] word = Arrays.copyOf(speech(.1), Dsp.FRAME);
		for (int i = 0; i < 4; i++) {
			frames.add(word);
		}
		int silent = 0, after = 0;
		for (int i = 0; i < 40; i++) {
			if (i != 4 && i != 11 && i != 12) {      // три потерянных пакета
				frames.add(word);
			}
			silent += frames.next() == null ? 1 : 0;
		}
		frames.hush();
		for (int i = 0; i < 20; i++) {
			after += frames.next() == null ? 1 : 0;
		}
		if (silent != 0 || after < 15) {
			throw new AssertionError("дыр в слове " + silent + ", тишины после фразы " + after + " из 20");
		}
	}

	/** Справа в кадре - справа в ушах, и одно и то же дважды не слышно */
	private static void ears() {
		Vec3 ahead = Ears.seen(new Vec3(0, 0, 1), 0, 0), right = Ears.seen(new Vec3(-1, 0, 0), 0, 0), up = Ears.seen(new Vec3(0, 1, 0), 0, 0);
		Vec3 back = Ears.turned(Ears.seen(new Vec3(.3, .5, -.8), 77, -20), 77, -20);
		if (ahead.z < .99 || right.x < .99 || up.y < .99 || back.distanceTo(new Vec3(.3, .5, -.8)) > .001) {
			throw new AssertionError("стороны: " + ahead + " " + right + " " + up + " " + back);
		}
		if (!Ears.tablet(3, 100, 16) || Ears.tablet(3, 3, 16) || Ears.tablet(17, 100, 16) || Ears.tablet(100, 3, 16)) {
			throw new AssertionError("планшет и свои уши спорят");
		}
	}

	/** Голос стоящего рядом тоже уходит в эфир, а сам он слышит всё вживую: его рация рядом с говорящим молчит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_air_beside")
	public void voiceBesideGoesOnAir(GameTestHelper test) {
		Voice voice = voice();
		ServerPlayer talker = player(test, 5000), beside = player(test, 5003), far = player(test, 6000), away = player(test, 5100);
		talker.setItemInHand(InteractionHand.MAIN_HAND, radio(1));
		beside.setItemInHand(InteractionHand.MAIN_HAND, radio(2));
		far.setItemInHand(InteractionHand.MAIN_HAND, radio(3));
		test.runAfterDelay(3, () -> {
			voice.air.press(talker, true);
			talk(beside, speech(1), 20);
			until(test, "голос рядом с рацией", () -> CHAT.frames("ear", far) > 30);
			double heard = level(CHAT.got.get("ear" + far.getUUID()));
			test.assertTrue(heard > -40 && CHAT.frames("ear", beside) == 0, "голос рядом " + heard + ", в своей рации кадров " + CHAT.frames("ear", beside));
			sleep(400);
			CHAT.got.clear();
			talk(away, speech(1), 20);
			sleep(100);
			double none = CHAT.frames("ear", far) < 25 ? -100 : level(CHAT.got.get("ear" + far.getUUID()));
			test.assertTrue(none < heard - 12, "слышно за сто блоков от рации: " + none);
			voice.air.press(talker, false);
			leave(test, talker, beside, far, away);
			test.succeed();
		});
	}

	/** Станция: нажал - пять минут, нажал ещё раз - конец; сама молчит, когда вышло время, выключили или ушёл из кабины */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_air_station")
	public void stationKeepsAir(GameTestHelper test) {
		Voice voice = voice();
		ServerLevel level = test.getLevel();
		BlockPos desk = test.absolutePos(new BlockPos(3, 2, 3));
		var on = ru.slaviki.horror.story.StoryInit.RADIO.defaultBlockState().setValue(ru.slaviki.horror.story.DeviceBlock.LIT, true).setValue(ru.slaviki.horror.story.RadioBlock.ON, true);
		ServerPlayer first = player(test, 0), second = player(test, 1);
		Vec3 seat = desk.south().getBottomCenter();
		first.moveTo(seat);
		second.moveTo(seat);
		Runnable ready = () -> level.setBlock(desk, on, 3);
		ready.run();
		UUID id = first.getUUID();
		voice.air.press(first, true);      // своей рации нет: клавиша жмёт кнопку станции
		voice.air.press(first, false);
		test.assertTrue(voice.air.talking(id) && voice.air.left(level, desk) == Air.ON_AIR && Air.ON_AIR == 6000 && voice.air.onAir(level, desk) == first, "эфир не пошёл сам");
		voice.air.press(first, true);
		test.assertTrue(!voice.air.talking(id), "повторное нажатие не остановило");
		voice.air.toggle(first, desk);
		voice.air.toggle(second, desk);
		test.assertTrue(!voice.air.talking(id) && !voice.air.talking(second.getUUID()), "второй не смог остановить");
		voice.air.toggle(first, desk);
		voice.air.hurry(id, 4);
		test.runAfterDelay(8, () -> {
			test.assertTrue(!voice.air.talking(id) && voice.air.left(level, desk) == 0, "пять минут прошли, а эфир идёт");
			ready.run();
			voice.air.toggle(first, desk);
			test.assertTrue(voice.air.talking(id), "после конца эфира не включается");
			level.setBlock(desk, on.setValue(ru.slaviki.horror.story.DeviceBlock.LIT, false), 3);
		});
		test.runAfterDelay(12, () -> {
			test.assertTrue(!voice.air.talking(id), "без тока, а в эфире");
			ready.run();
			voice.air.toggle(first, desk);
			first.moveTo(seat.add(6, 0, 0));
		});
		test.runAfterDelay(14, () -> {
			ready.run();
			test.assertTrue(voice.air.talking(id), "отошёл по кабине, а эфир пропал");
			first.moveTo(seat.add(12, 0, 0));
		});
		test.runAfterDelay(18, () -> {
			test.assertTrue(!voice.air.talking(id), "ушёл из кабины, а эфир идёт");
			level.setBlock(desk, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
			leave(test, first, second);
			test.succeed();
		});
	}

	/** Смотрящий в камеру слышит голоса и звуки возле неё, сосед - тише, говорящий себя не слышит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_camera_voice")
	public void cameraHearsVoices(GameTestHelper test) {
		Voice voice = voice();
		ServerLevel level = test.getLevel();
		ServerPlayer viewer = player(test, 0), beside = player(test, 3), speaker = player(test, 5);
		BlockPos pos = BlockPos.containing(viewer.position()).offset(150, 0, 0);
		level.getChunk(pos);
		level.setBlockAndUpdate(pos.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
		ItemStack tripod = new ItemStack(ru.slaviki.horror.gear.Things.CAMERA_ITEM);
		viewer.setItemInHand(InteractionHand.MAIN_HAND, tripod);
		tripod.useOn(new net.minecraft.world.item.context.UseOnContext(viewer, InteractionHand.MAIN_HAND,
				new net.minecraft.world.phys.BlockHitResult(Vec3.atBottomCenterOf(pos), net.minecraft.core.Direction.UP, pos.below(), false)));
		ItemStack tablet = new ItemStack(ru.slaviki.horror.gear.Things.TABLET);
		viewer.setItemInHand(InteractionHand.MAIN_HAND, tablet);
		ru.slaviki.horror.gear.Tablets.link(viewer, tablet, (ru.slaviki.horror.gear.TripodEntity) level.getBlockEntity(pos));
		tablet.use(level, viewer, InteractionHand.MAIN_HAND);
		test.assertTrue(ru.slaviki.horror.gear.Watch.watch(viewer, 0), "камера не включилась");
		speaker.moveTo(pos.getX() + 3.5, pos.getY(), pos.getZ() + .5);
		List<ServerPlayer> heard = new CopyOnWriteArrayList<>();
		var post = voice.mics.post;
		voice.mics.post = (player, sound) -> heard.add(player);
		test.runAfterDelay(5, () -> {
			CHAT.got.clear();
			talk(speaker, speech(1), 20);
			until(test, "голос из планшета", () -> CHAT.frames("point", viewer) > 30 && CHAT.frames("around", beside) > 30);
			double loud = level(CHAT.got.get("point" + viewer.getUUID())), soft = level(CHAT.got.get("around" + beside.getUUID()));
			test.assertTrue(loud > -40 && loud - soft > 5 && loud - soft < 10, "смотрящему " + loud + ", соседу " + soft);
			test.assertTrue(CHAT.frames("point", speaker) + CHAT.frames("around", speaker) + CHAT.frames("point", beside) == 0, "лишние слушатели");
			// чат не должен прислать то же самое ещё раз, а живой голос рядом заглушать нельзя
			test.assertTrue(voice.mics.instead(speaker.getUUID(), viewer.getUUID(), 48) && !voice.mics.instead(beside.getUUID(), viewer.getUUID(), 48)
					&& !voice.mics.instead(speaker.getUUID(), beside.getUUID(), 48), "кого слышно из планшета");
			level.playSound(null, pos.east(2), SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 1, 1);
			test.assertTrue(heard.equals(List.of(beside)), "дверь у камеры: " + heard.size());
			level.playSound(null, viewer.blockPosition(), SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 1, 1);
			test.assertTrue(heard.size() == 1, "дверь у смотрящего идёт из планшета");
			speaker.playNotifySound(ru.slaviki.horror.intruder.IntruderSounds.SCREAMER, SoundSource.HOSTILE, 1, 1);
			test.assertTrue(heard.size() == 2, "камера не поймала крик в ухо жертве");
			viewer.playNotifySound(ru.slaviki.horror.intruder.IntruderSounds.SCREAMER, SoundSource.HOSTILE, 1, 1);
			test.assertTrue(heard.size() == 2, "крик из планшета пошёл по кругу");
			ru.slaviki.horror.gear.Watch.close(viewer);
		});
		test.runAfterDelay(10, () -> {
			sleep(1000);
			CHAT.got.clear();
			talk(speaker, speech(.4), 5);
			sleep(100);
			test.assertTrue(CHAT.frames("point", viewer) == 0, "планшет закрыт, а голос идёт");
			voice.mics.post = post;
			level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(pos.below(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
			leave(test, viewer, beside, speaker);
			test.succeed();
		});
	}

	/** Отдельная пачка: на время теста чат выключен для всех */
	@GameTest(template = EMPTY_STRUCTURE, batch = "voice_off")
	public void livesWithoutChat(GameTestHelper test) {
		Voice.disconnect();
		test.assertTrue(!FabricLoader.getInstance().isModLoaded("voicechat"), "в тестовой игре голосовой чат");
		test.assertTrue(Voice.current() != null && Voices.Bank.get() == Voices.NONE, "без чата банк не пустой");
		ServerPlayer a = player(test, 0), b = player(test, 500);
		a.getInventory().setItem(3, radio(8));
		b.setItemInHand(InteractionHand.OFF_HAND, radio(8));
		Voice voice = Voice.current();
		List<ServerPlayer> heard = post(voice, a, b);
		voice.air.press(a, true);
		sleep(80);
		test.getLevel().playSound(null, a.blockPosition(), SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 1, 1);
		test.assertTrue(heard.equals(List.of(b)), "звуки вокруг без чата не дошли");
		voice.air.press(a, false);
		leave(test, a, b);
		Voice.connect(CHAT);
		test.assertTrue(Voices.Bank.get() == voice.bank, "чат включился, а банк нет");
		test.succeed();
	}

	/** Кто из этих людей получил звук. Канал один на всех, поэтому рации соседних тестов не считаем */
	private static List<ServerPlayer> post(Voice voice, ServerPlayer... mine) {
		List<ServerPlayer> heard = new CopyOnWriteArrayList<>();
		voice.air.post = (player, sound) -> {
			if (List.of(mine).contains(player)) {
				heard.add(player);
			}
		};
		return heard;
	}

	/** По умолчанию голос и дневник включены; отказ (/voices off) прекращает запись и стирает уже накопленное */
	@GameTest(template = EMPTY_STRUCTURE)
	public void silentWithoutConsent(GameTestHelper test) {
		Voice voice = voice();
		ServerPlayer speaker = player(test, 2000);
		UUID id = speaker.getUUID();
		var folder = test.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("slaviki_voices").resolve(id.toString());
		var kind = Consent.Kind.VOICE;
		test.assertTrue(Consent.given(UUID.randomUUID(), kind), "новичок не записывается по умолчанию");
		test.assertTrue(Consent.given(UUID.randomUUID(), Consent.Kind.REPORT), "дневник выключен по умолчанию");
		short[] words = speech(1.2);
		short[] said = Arrays.copyOf(words, words.length + Dsp.FRAME * 12);
		talk(speaker, said, 0);
		until(test, "фраза записана по умолчанию", () -> {
			voice.recorder.idle();
			return voice.store.of(id).size() == 1 && !voice.recorder.talking(id);
		});
		Consent.set(speaker, kind, false);
		until(test, "стёрто после отказа", () -> voice.store.of(id).isEmpty() && !Files.exists(folder));
		talk(speaker, said, 0);
		until(test, "замолчал", () -> {
			voice.recorder.idle();
			return !voice.recorder.talking(id);
		});
		sleep(300);
		test.assertTrue(voice.store.of(id).isEmpty() && !Files.exists(folder), "записал после отказа");
		Consent.set(speaker, kind, true);
		talk(speaker, said, 0);
		until(test, "фраза записана снова", () -> {
			voice.recorder.idle();
			return voice.store.of(id).size() == 1;
		});
		Consent.set(speaker, kind, false);
		until(test, "стёрто", () -> voice.store.of(id).isEmpty() && !Files.exists(folder));
		leave(test, speaker);
		test.succeed();
	}

	/** Записали фразу, сказали её голосом друга, перезагрузили мир, стёрли */
	@GameTest(template = EMPTY_STRUCTURE)
	public void friendVoice(GameTestHelper test) {
		Voice voice = voice();
		ServerPlayer speaker = player(test, 1000), listener = player(test, 1010), beside = player(test, 1062), other = player(test, 1015);
		UUID id = speaker.getUUID();
		Consent.set(speaker, Consent.Kind.VOICE, false);
		short[] words = speech(1.2);
		// после явного отказа (/voices off) голос не пишут (Consent)
		talk(speaker, Arrays.copyOf(words, words.length + Dsp.FRAME * 12), 0);
		sleep(600);
		voice.recorder.idle();
		sleep(200);
		test.assertTrue(voice.store.of(id).isEmpty(), "записал голос после отказа");
		Consent.set(speaker, Consent.Kind.VOICE, true);
		talk(speaker, Arrays.copyOf(words, words.length + Dsp.FRAME * 12), 0);
		until(test, "фраза записана", () -> {
			voice.recorder.idle();
			return voice.store.of(id).size() == 1;
		});
		until(test, "замолчал", () -> !voice.recorder.talking(id));
		Voices bank = Voices.Bank.get();
		Vec3 at = listener.position().add(0, 0, 10);
		test.assertTrue(!bank.has(id, Set.of(), listener.getUUID()) && bank.play(test.getLevel(), id, Set.of(), at, listener, 1) == 0, "друг стоит рядом, а голос звучит");
		Vec3 far = speaker.position().add(50, 0, 0);
		speaker.moveTo(far.x, far.y, far.z);
		test.assertTrue(bank.has(id, Set.of(), listener.getUUID()), "нечего сказать");
		Mood wrong = voice.store.of(id).getFirst().mood == Mood.LAUGH ? Mood.CALM : Mood.LAUGH;
		test.assertTrue(!bank.has(id, Set.of(wrong), listener.getUUID()), "настроение не проверяется");
		test.assertTrue(bank.play(test.getLevel(), id, Set.of(), at.add(200, 0, 0), listener, 1) == 0, "сказал за 200 блоков");

		int ticks = bank.play(test.getLevel(), id, Set.of(), at, listener, 1);
		int frames = voice.store.of(id).getFirst().frames.length;
		test.assertTrue(Math.abs(ticks * 50 - frames * 20) < 50, "длина " + ticks + " тиков при " + frames + " кадрах");
		until(test, "фраза прозвучала", () -> CHAT.frames("point", listener) == frames && CHAT.frames("point", other) >= frames);
		test.assertTrue(CHAT.frames("point", other) == frames, "второй рядом не услышал");
		test.assertTrue(CHAT.frames("point", speaker) == 0 && CHAT.frames("point", beside) == 0, "слышит хозяин голоса или тот, кто рядом с ним");
		test.assertTrue(bank.play(test.getLevel(), id, Set.of(), at, listener, .8f) > 0, "второй раз не сказал");
		test.assertTrue(!bank.has(id, Set.of(), listener.getUUID()) && bank.play(test.getLevel(), id, Set.of(), at, listener, 1) == 0, "одна фраза третий раз");

		// мир перезагрузили: фраза и счёт на месте, у другого человека пусто
		var root = test.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("slaviki_voices");
		until(test, "сохранено", () -> {
			PhraseStore again = new PhraseStore(root);
			again.load();
			List<Phrase> all = again.of(id);
			return all.size() == 1 && all.getFirst().frames.length == frames && !all.getFirst().fresh(List.of(listener.getUUID())) && all.getFirst().fresh(List.of(beside.getUUID()))
					&& again.base(id).count == 1 && again.of(listener.getUUID()).isEmpty();
		});

		test.assertTrue(voice.forget(id) == 1 && voice.store.of(id).isEmpty(), "не забыл");
		until(test, "папка стёрта", () -> !Files.exists(root.resolve(id.toString())));
		leave(test, speaker, listener, beside, other);
		test.succeed();
	}

	/** Фраза из шахты в шахте и возвращается; старые записи без обстановки не теряются */
	@GameTest(template = EMPTY_STRUCTURE)
	public void saidThereComesBackThere(GameTestHelper test) throws java.io.IOException {
		UUID id = UUID.randomUUID();
		Phrase mine = new Phrase(UUID.randomUUID(), id, Mood.CALM, null, 1, 5, new byte[][]{{1}}, Where.MINE | Where.NIGHT);
		Phrase home = new Phrase(UUID.randomUUID(), id, Mood.CALM, null, 1, 5, new byte[][]{{2}}, Where.HOME);
		int right = 0;
		for (int i = 0; i < 1000; i++) {
			right += VoiceBank.pick(List.of(home, mine), Where.MINE | Where.NIGHT) == mine ? 1 : 0;
		}
		test.assertTrue(right > 800 && right < 1000, "в шахте о шахте " + right + " из 1000");
		var out = new java.io.ByteArrayOutputStream();
		mine.write(new java.io.DataOutputStream(out));
		Phrase again = Phrase.read(mine.id, id, new java.io.DataInputStream(new java.io.ByteArrayInputStream(out.toByteArray())));
		test.assertTrue(again.where == mine.where && again.frames.length == 1, "обстановка забыта");
		test.succeed();
	}

	/** Голос друга слышат другие, а сам хозяин не слышит себя никогда: ни рядом с источником, ни вдали, ни когда спросил он сам */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300, batch = "slaviki_own")
	public void neverHearsHimself(GameTestHelper test) {
		Voice voice = voice();
		ServerLevel level = test.getLevel();
		ServerPlayer speaker = player(test, 3000), listener = player(test, 3040);
		UUID id = speaker.getUUID();
		byte[][] frames = new byte[50][];
		for (int i = 0; i < frames.length; i++) {
			frames[i] = CHAT.codec().encode(new short[Dsp.FRAME]);
		}
		for (int i = 0; i < 3; i++) {
			voice.store.add(new Phrase(UUID.randomUUID(), id, Mood.CALM, null, 1, 5, frames, Where.OUTSIDE));
		}
		// ему самому его голосом не говорят вовсе, даже издалека
		Vec3 far = speaker.position().add(0, 0, 30);
		test.assertTrue(!voice.bank.has(id, Set.of(), id) && voice.bank.play(level, id, Set.of(), far, speaker, 1) == 0, "хозяину предложили его же голос");
		// говорят другому, а хозяин стоит в пределах слышимости того же места
		Vec3 between = listener.position().add(-20, 0, 0);
		test.assertTrue(speaker.position().distanceTo(between) < 48, "хозяин слишком далеко для проверки");
		test.assertTrue(voice.bank.play(level, id, Set.of(), between, listener, 1) > 0, "другому не сказал");
		until(test, "другой услышал", () -> CHAT.frames("point", listener) == frames.length);
		// его собственный вопрос не возвращается к нему
		voice.replies.answer(level, speaker, level.getGameTime() + Replies.PAUSE);
		sleep(300);
		test.assertTrue(CHAT.frames("point", speaker) == 0, "хозяин услышал себя: " + CHAT.frames("point", speaker));
		voice.forget(id);
		leave(test, speaker, listener);
		test.succeed();
	}

	/** Спор: двойник говорит голосом друга при нём самом. Слышат все вокруг, кроме хозяина голоса */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300, batch = "slaviki_beside")
	public void doubleSpeaksInTrial(GameTestHelper test) {
		Voice voice = voice();
		ServerLevel level = test.getLevel();
		ServerPlayer owner = player(test, 3400), viewer = player(test, 3404), third = player(test, 3408);
		UUID id = owner.getUUID();
		byte[][] frames = new byte[50][];
		for (int i = 0; i < frames.length; i++) {
			frames[i] = CHAT.codec().encode(new short[Dsp.FRAME]);
		}
		voice.store.add(new Phrase(UUID.randomUUID(), id, Mood.CALM, null, 1, 5, frames, Where.OUTSIDE));
		Vec3 mouth = viewer.getEyePosition().add(2, 0, 0);
		test.assertTrue(voice.bank.play(level, id, Set.of(), mouth, viewer, .95f) == 0, "обычный трюк сработал при хозяине голоса");
		test.assertTrue(voice.bank.playBeside(level, id, Set.of(), mouth, viewer, .95f) > 0, "двойник в споре промолчал");
		until(test, "спор услышали оба", () -> CHAT.frames("point", viewer) == frames.length && CHAT.frames("point", third) == frames.length);
		test.assertTrue(CHAT.frames("point", owner) == 0, "хозяин услышал себя");
		test.assertTrue(voice.bank.playBeside(level, id, Set.of(), mouth, owner, .95f) == 0, "хозяину предложили его же голос");
		voice.forget(id);
		leave(test, owner, viewer, third);
		test.succeed();
	}

	/** Рация в рюкзаке: слышно тише, сосед не слышит, говорить нельзя. Питание щёлкает прямо в инвентаре */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_pack")
	public void radioInBackpack(GameTestHelper test) {
		Voice voice = voice();
		ServerPlayer talker = player(test, 5000), hand = player(test, 5200), pack = player(test, 5400), near = player(test, 5403);
		ServerPlayer belt = player(test, 5600), nearBelt = player(test, 5603);
		talker.setItemInHand(InteractionHand.MAIN_HAND, radio(4));
		hand.setItemInHand(InteractionHand.MAIN_HAND, radio(4));
		pack.getInventory().setItem(20, radio(4));
		var rig = new ItemStack(WearInit.BELT_RIG);
		test.assertTrue(Belt.put(rig, radio(4)), "не удалось пристегнуть рацию");
		Wear.BELT.set(belt, rig);
		test.assertTrue(Radios.working(belt) == Belt.radio(belt) && !Radios.muffled(belt), "рация с пояса не готова говорить");
		voice.air.press(belt, true);
		Belt.tick(belt);
		test.assertTrue(Belt.get(Wear.BELT.get(belt), 0).getOrDefault(Radios.LIVE, false), "огонёк пояса не мигает");
		test.assertTrue(voice.air.talking(belt.getUUID()), "с пояса нельзя говорить");
		voice.air.press(belt, false);
		voice.air.press(pack, true);
		test.assertTrue(!voice.air.talking(pack.getUUID()), "говорит из рюкзака");
		voice.air.press(talker, true);
		test.assertTrue(voice.air.listening(pack.getUUID()) && pack.getInventory().getItem(20).getOrDefault(Radios.LIVE, false), "рюкзак молчит");
		talk(talker, speech(1), 20);
		until(test, "голос из рюкзака", () -> CHAT.frames("ear", pack) > 30 && CHAT.frames("ear", hand) > 30);
		double a = level(CHAT.got.get("ear" + hand.getUUID())), b = level(CHAT.got.get("ear" + pack.getUUID()));
		test.assertTrue(a - b > 5 && b > -50, "в руке " + a + ", в рюкзаке " + b);
		test.assertTrue(CHAT.frames("around", near) == 0, "сосед слышит рацию из рюкзака");
		test.assertTrue(voice.air.listening(belt.getUUID()), "рация с пояса не принимает");
		until(test, "голос у пояса", () -> CHAT.frames("ear", belt) > 30 && CHAT.frames("around", nearBelt) > 0);
		voice.air.press(talker, false);

		ItemStack radio = pack.getInventory().getItem(20);
		var slot = new net.minecraft.world.inventory.Slot(pack.getInventory(), 20, 0, 0);
		var click = net.minecraft.world.inventory.ClickAction.SECONDARY;
		test.assertTrue(radio.overrideOtherStackedOnMe(ItemStack.EMPTY, slot, click, pack, net.minecraft.world.entity.SlotAccess.NULL) && !Radios.works(radio), "в инвентаре не выключилась");
		test.assertTrue(!radio.overrideOtherStackedOnMe(new ItemStack(Items.TORCH), slot, click, pack, net.minecraft.world.entity.SlotAccess.NULL), "мешает положить вещь");
		voice.air.press(talker, true);
		test.assertTrue(!voice.air.listening(pack.getUUID()), "выключенная слышит");
		voice.air.press(talker, false);
		leave(test, talker, hand, pack, near, belt, nearBelt);
		test.succeed();
	}

	/** На вопрос отвечает коротко и не чаще раза в сорок секунд */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_reply")
	public void repliesShortly(GameTestHelper test) {
		Voice voice = voice();
		ServerPlayer friend = player(test, 4100), listener = player(test, 4000);
		byte[][] small = new byte[50][], big = new byte[200][];
		for (int i = 0; i < 200; i++) {
			big[i] = CHAT.codec().encode(new short[Dsp.FRAME]);
			if (i < 50) {
				small[i] = big[i];
			}
		}
		UUID id = friend.getUUID();
		voice.store.add(new Phrase(UUID.randomUUID(), id, Mood.CALM, null, 1, 5, big, 0));
		Vec3 at = listener.position().add(0, 0, 8);
		test.assertTrue(voice.bank.say(test.getLevel(), id, Set.of(Mood.CALM), at, listener, .5f, Replies.SHORT) == 0, "ответил длинной фразой");
		voice.store.add(new Phrase(UUID.randomUUID(), id, Mood.CALM, null, 1, 5, small, 0));
		int ticks = voice.bank.say(test.getLevel(), id, Set.of(Mood.CALM), at, listener, .5f, Replies.SHORT);
		test.assertTrue(ticks > 0 && ticks <= Replies.SHORT, "длина ответа " + ticks);
		voice.forget(id);
		leave(test, friend, listener);
		test.succeed();
	}

	/** Смысл вопроса и чем на него можно ответить */
	@GameTest(template = EMPTY_STRUCTURE)
	public void answersByMeaning(GameTestHelper test) {
		Object[][] asks = {
				{"Ты где?", Talk.Ask.WHERE}, {"куда ты пропал", Talk.Ask.WHERE}, {"Алло, меня слышно?", Talk.Ask.HELLO}, {"это ты", Talk.Ask.IS_IT_YOU},
				{"кто там за дверью", Talk.Ask.DOOR}, {"пошли домой", Talk.Ask.HOME}, {"Пошли, я нашёл алмазы", Talk.Ask.COME}, {"беги, он сзади", Talk.Ask.DANGER},
				{"а что мы только что нашли", Talk.Ask.CHECK}, {"помоги мне", Talk.Ask.HELP}, {"сегодня холодно", null}, {null, null}};
		for (Object[] one : asks) {
			test.assertTrue(Talk.ask((String) one[0]) == one[1], one[0] + ": " + Talk.ask((String) one[0]));
		}
		test.assertTrue(Talk.replies(Talk.Ask.DANGER).isEmpty() && Talk.replies(Talk.Ask.CHECK).isEmpty(), "отвечает там, где выдаст себя");
		test.assertTrue(Talk.Say.YES.in("Да.") && !Talk.Say.YES.in("да не ходи ты туда") && !Talk.Say.YES.in("давай"), "«да» только коротко");
		test.assertTrue(Talk.Say.HERE.in("я тут внизу") && !Talk.Say.HERE.in("тут темно"), "место");
		test.assertTrue(Talk.Say.HERE.in("я в пещере") && Talk.Say.HERE.in("я у вышки") && Talk.Say.HERE.in("я на базе"), "я в/у/на");
		test.assertTrue(Replies.SHORT == 60, "короткий ответ: " + Replies.SHORT);
		UUID id = UUID.randomUUID();
		Phrase below = new Phrase(UUID.randomUUID(), id, Mood.CALM, "я внизу", 1, 5, new byte[][]{{1}}, Where.MINE);
		test.assertTrue(Talk.placeFits(below, Where.MINE) && !Talk.placeFits(below, Where.HOME), "соврал о месте");
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void keepsFortyDifferent(GameTestHelper test) {
		PhraseStore store = new PhraseStore(test.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("voices_test"));
		UUID id = UUID.randomUUID();
		for (int i = 0; i < 70; i++) {
			store.add(new Phrase(UUID.randomUUID(), id, i < 3 ? Mood.HELP : Mood.CALM, null, i < 3 ? .1f : 1, System.currentTimeMillis(), new byte[][]{{1}}));
		}
		var count = store.count(id);
		test.assertTrue(store.of(id).size() == PhraseStore.MAX && count.get(Mood.HELP) == 3, "осталось " + count);
		store.erase(id);
		test.succeed();
	}

	/**
	 * Канал один на всех (справочник, стр. «Рация», с 1.0): номер, оставшийся в рациях старых миров, ничего не делит. Слышно на любом расстоянии,
	 * соседу чужой рации - тихо, выключенной - ничего
	 */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_wave")
	public void radioChannels(GameTestHelper test) {
		Voice voice = voice();
		ServerPlayer talker = player(test, 2000), friend = player(test, 9000), old = player(test, 2200), off = player(test, 2010), near = player(test, 9003);
		talker.getInventory().setItem(5, radio(2));        // на поясе, в руках факелы
		talker.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TORCH));
		talker.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TORCH));
		friend.setItemInHand(InteractionHand.OFF_HAND, radio(2));
		old.setItemInHand(InteractionHand.MAIN_HAND, radio(3));
		ItemStack silent = radio(2);
		silent.set(Radios.ON, false);
		off.getInventory().setItem(0, silent);
		talk(talker, speech(.3), 0);
		sleep(150);
		test.assertTrue(CHAT.frames("ear", friend) == 0, "слышно без кнопки");

		voice.air.press(talker, true);
		test.assertTrue(voice.air.listening(friend.getUUID()) && voice.air.listening(old.getUUID()) && !voice.air.listening(off.getUUID()), "канал не один на всех");
		test.assertTrue(talker.getInventory().getItem(5).getOrDefault(Radios.LIVE, false) && friend.getOffhandItem().getOrDefault(Radios.LIVE, false)
				&& !silent.getOrDefault(Radios.LIVE, false), "лампочки");
		talk(talker, speech(1), 20);
		until(test, "голос в рации", () -> CHAT.frames("ear", friend) > 30);
		List<short[]> loud = CHAT.got.get("ear" + friend.getUUID()), soft = CHAT.got.get("around" + near.getUUID());
		test.assertTrue(soft != null && soft.size() > 25, "сосед ничего не слышит");
		double a = level(loud), b = level(soft);
		test.assertTrue(a > -35 && a - b > 5 && a - b < 11, "громкость у уха " + a + ", у соседа " + b);
		test.assertTrue(CHAT.frames("ear", old) > 30, "рация с чужим номером молчит");
		test.assertTrue(CHAT.frames("ear", off) + CHAT.frames("ear", talker) + CHAT.frames("around", friend) == 0, "лишние слушатели");

		// друг вышел посреди передачи
		leave(test, friend);
		test.runAfterDelay(10, () -> {
			test.assertTrue(!voice.air.listening(friend.getUUID()) && voice.air.talking(talker.getUUID()), "передача сломалась от выхода друга");
			off.getInventory().getItem(0).set(Radios.ON, true);
		});
		test.runAfterDelay(20, () -> {
			test.assertTrue(voice.air.listening(off.getUUID()), "включил рацию посреди передачи и не слышит");
			talker.setHealth(0);
		});
		test.runAfterDelay(30, () -> {
			test.assertTrue(!voice.air.talking(talker.getUUID()), "мёртвый говорит");
			test.assertTrue(!off.getInventory().getItem(0).getOrDefault(Radios.LIVE, false), "лампочка горит после передачи");
			leave(test, talker, old, off, near);
			test.succeed();
		});
	}

	private static double level(List<short[]> frames) {
		double worst = -100;
		for (int i = 10; i < 25; i++) {
			worst = Math.max(worst, Dsp.db(frames.get(i), 0, Dsp.FRAME));
		}
		return worst;
	}

	/** Дверь и взрыв рядом с говорящим слышны в эфире, поток ограничен, далёкое не слышно. Отдельная пачка: канал один, и чужие рации слышали бы то же */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_around")
	public void soundsAroundGoOnAir(GameTestHelper test) {
		Voice voice = voice();
		ServerPlayer talker = player(test, 3000), friend = player(test, 4000), stranger = player(test, 3002);
		talker.getInventory().setItem(0, radio(4));
		friend.getInventory().setItem(8, radio(4));
		List<ServerPlayer> heard = post(voice, talker, friend, stranger);
		ServerLevel level = test.getLevel();
		level.playSound(null, talker.blockPosition(), SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 1, 1);
		test.assertTrue(heard.isEmpty(), "слышно без кнопки");
		voice.air.press(talker, true);
		level.playSound(null, talker.blockPosition().offset(300, 0, 0), SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 1, 1);
		test.assertTrue(heard.isEmpty(), "слышна дверь за 300 блоков или щелчок самой рации");
		for (int i = 0; i < 100; i++) {
			level.playSound(null, talker.blockPosition().offset(3, 0, 0), SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 1, 1);
		}
		int doors = heard.size();
		test.assertTrue(doors >= 3 && doors <= 8, "дверей в эфире " + doors);
		test.assertTrue(heard.stream().allMatch(p -> p == friend), "услышал не тот");
		level.explode(null, talker.getX() + 8, talker.getY(), talker.getZ(), 1, net.minecraft.world.level.Level.ExplosionInteraction.NONE);
		test.assertTrue(heard.size() == doors + 1, "взрыв не попал в эфир");
		talker.playNotifySound(ru.slaviki.horror.intruder.IntruderSounds.SCREAMER, SoundSource.HOSTILE, 1, 1);
		test.assertTrue(heard.size() == doors + 2, "крик Intruder в ухо говорящему не попал в эфир");
		var bolt = net.minecraft.world.entity.EntityType.LIGHTNING_BOLT.create(level);
		bolt.moveTo(talker.getX() + 40, talker.getY(), talker.getZ());
		bolt.setVisualOnly(true);
		level.addFreshEntity(bolt);
		test.assertTrue(heard.size() == doors + 3, "грома в эфире нет");
		voice.air.press(talker, false);
		leave(test, talker, friend, stranger);
		test.succeed();
	}

	/** Intruder слышит голос и чужую рацию; шёпот почти нет */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_air_noise")
	public void voiceIsNoise(GameTestHelper test) {
		double loud = Recorder.loudness(Arrays.copyOf(speech(.08), Dsp.FRAME * 4), false);
		double whisper = Recorder.loudness(Arrays.copyOf(speech(.08), Dsp.FRAME * 4), true);
		double scream = Recorder.loudness(Arrays.copyOf(VoiceCheck.speech(.08, -9, t -> 300, .5), Dsp.FRAME * 4), false);
		short[] hiss = new short[Dsp.FRAME * 4];
		var random = new java.util.Random(1);
		for (int i = 0; i < hiss.length; i++) {
			hiss[i] = (short) (random.nextGaussian() * 1500);
		}
		double breath = Recorder.loudness(hiss, false);
		test.assertTrue(loud > 15 && loud < 32 && whisper <= 6 && breath <= 6 && scream > 36, "речь " + loud + ", шёпот " + whisper + ", без голоса " + breath + ", крик " + scream);

		Voice voice = voice();
		ServerPlayer talker = player(test, 5000), friend = player(test, 6000);
		talker.getInventory().setItem(0, radio(5));
		friend.getInventory().setItem(0, radio(5));
		Map<UUID, Double> heard = new ConcurrentHashMap<>();
		Noise.listen((level, at, source, loudness) -> {
			if (source != null) {
				heard.merge(source.getUUID(), loudness, Math::max);
			}
		});
		voice.air.press(talker, true);
		test.succeedWhen(() -> {
			short[] frame = Arrays.copyOf(speech(.1), Dsp.FRAME);
			Voice.microphone(talker.getUUID(), pack(frame), false);
			test.assertTrue(heard.getOrDefault(talker.getUUID(), 0.0) > 15, "голос не шумит: " + heard);
			test.assertTrue(heard.getOrDefault(friend.getUUID(), 0.0) == Air.NOISE, "рация друга не шумит: " + heard);
			voice.air.press(talker, false);
			leave(test, talker, friend);
		});
	}

	/** Погода и он - разные беды. Погода слабее прежней на четверть, но по-прежнему подсказывает; у него голос портится, а не пропадает */
	@GameTest(template = EMPTY_STRUCTURE)
	public void jamming(GameTestHelper test) {
		float clear = Jam.haze(false, false, 0, true), rain = Jam.haze(false, true, 0, true), deep = Jam.haze(false, false, 120, true), storm = Jam.haze(true, true, 0, true);
		test.assertTrue(clear == 0 && rain > .04 && Math.abs(deep - .375) < .01 && Math.abs(storm - .225) < .01 && storm > rain, clear + " " + rain + " " + deep + " " + storm);
		Jam both = new Jam(storm, .2f).with(new Jam(deep, .9f));
		test.assertTrue(both.haze() > deep && both.haze() < 1 && both.him() == .9f, "сложились неверно: " + both);
		test.assertTrue(new Jam(0, .95f).level() > .7 && new Jam(0, .95f).level() > new Jam(deep, 0).level(), "стрелка станции о нём молчит");
		test.assertTrue(RadioFilter.voice(storm) > .95 && RadioFilter.voice(1) > .5, "помехи глушат слова");
		test.succeed();
	}

	/** Питание, замена батарейки, старый канал загружается, и лампочка не остаётся в сохранении */
	@GameTest(template = EMPTY_STRUCTURE)
	public void radioItem(GameTestHelper test) {
		ServerPlayer player = player(test, 7000);
		ItemStack radio = radio(8);
		test.assertTrue(Battery.works(radio) && Battery.part(radio) == 1f, "новая рация не заряжена");
		player.setItemInHand(InteractionHand.MAIN_HAND, radio);
		// с 1.0 канал один, и Shift + ПКМ больше его не крутит: это та же кнопка питания
		player.setShiftKeyDown(true);
		radio.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
		player.setShiftKeyDown(false);
		test.assertTrue(radio.get(Radios.CHANNEL) == 8, "Shift сменил канал");
		test.assertTrue(!Radios.works(radio) && Radios.working(player) == null, "не выключилась");
		radio.use(test.getLevel(), player, InteractionHand.MAIN_HAND);

		Battery.drain(radio, Battery.capacity(radio));
		test.assertTrue(!Radios.works(radio), "севшая рация работает");
		radio.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
		test.assertTrue(!radio.getOrDefault(Radios.ON, true), "севшая рация осталась включённой");

		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Things.BATTERY, 2));
		radio.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
		test.assertTrue(player.getOffhandItem().getCount() == 1 && Battery.part(radio) == 1f, "не заменилась батарейка рации");
		radio.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
		test.assertTrue(Radios.works(radio), "рация не включилась после замены батарейки");
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		ItemStack carried = radio;

		// промах факелом не выключает рацию во второй руке
		player.setItemInHand(InteractionHand.OFF_HAND, carried);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TORCH));
		carried.set(Radios.ON, true);
		carried.use(test.getLevel(), player, InteractionHand.OFF_HAND);
		test.assertTrue(carried.getOrDefault(Radios.ON, true), "рация выключилась от факела");

		carried.set(Radios.LIVE, true);
		carried.set(Radios.CHANNEL, 6);
		ItemStack loaded = ItemStack.parse(test.getLevel().registryAccess(), carried.save(test.getLevel().registryAccess())).orElseThrow();
		test.assertTrue(!loaded.has(Radios.LIVE), "сохранение: " + loaded.getComponents());
		leave(test, player);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void radioIsCraftable(GameTestHelper test) {
		var recipe = test.getLevel().getRecipeManager().byKey(Radios.id("radio"));
		test.assertTrue(recipe.isPresent() && recipe.get().value().getResultItem(test.getLevel().registryAccess()).is(Radios.RADIO), "нет рецепта");
		test.succeed();
	}
}
