package ru.slaviki.horror.frost;

import java.util.List;
import java.util.SplittableRandom;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.story.TerminalBlock;
import ru.slaviki.horror.story.Towers;

public final class News {
	private static MinecraftServer current;

	public record Ask(BlockPos pos) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(FrostInit.id("ask"));
		static final StreamCodec<ByteBuf, Ask> CODEC = BlockPos.STREAM_CODEC.map(Ask::new, Ask::pos);
		public Type<Ask> type() { return TYPE; }
	}

	public record Edition(long day, List<Component> lines) implements CustomPacketPayload {
		public static final Type<Edition> TYPE = new Type<>(FrostInit.id("edition"));
		static final StreamCodec<RegistryFriendlyByteBuf, Edition> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Edition::day,
				ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(4)), Edition::lines, Edition::new);
		public Type<Edition> type() { return TYPE; }
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> current = server);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> current = null);
		PayloadTypeRegistry.playC2S().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.playS2C().register(Edition.TYPE, Edition.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (ask, context) -> open(context.player(), ask.pos()));
	}

	/** Ключ перевода сюжета на сегодня. Вызывать на сервере. */
	public static void topic(String key) {
		if (current == null || !Atlas.on()) return;
		Frosts data = Frosts.of(current);
		data.begin(current.overworld());
		if (key.equals(data.topic)) return;
		data.topic = key;
		data.readers.getAllKeys().clear();
		data.setDirty();
	}

	public static boolean open(ServerPlayer player, BlockPos pos) {
		var level = player.serverLevel();
		if (!Atlas.on() || level.dimension() != Level.OVERWORLD || !player.isAlive() || player.isSpectator()
				|| !player.canInteractWithBlock(pos, 1) || !ru.slaviki.horror.park.Atlas.live(level, pos) || !ServerPlayNetworking.canSend(player, Edition.TYPE)) return false;
		var state = level.getBlockState(pos);
		if (state.getBlock() instanceof TerminalBlock) {
			var tower = Towers.of(level).byDevice(pos);
			if (tower == null || !tower.talks()) return false;
		} else if (!(state.getBlock() instanceof RadioBlock && state.getValue(RadioBlock.LIT))) return false;
		Frosts data = Frosts.of(level.getServer());
		data.begin(level);
		long day = Night.day(level.getDayTime()), seed = level.getSeed();
		Component[] sky = new Component[3];
		for (int i = 0; i < 3; i++) {
			int code = switch (Climate.forecast(level, day + i)) {
				case DEADLY -> 5;
				case THAW -> 4;
				case STORM -> 2;
				case NORMAL -> 1;
				case COLD -> 0;
			};
			sky[i] = Component.translatable("frost.sky." + code);
		}
		var random = new SplittableRandom(seed ^ (day * 1777));
		Component road = Component.translatable("frost.road." + random.nextInt(20));
		Component village = Component.translatable("frost.village." + random.nextInt(20));
		Component notice = Component.translatable(data.topic.isBlank() ? "frost.notice." + random.nextInt(20) : data.topic);
		if (random.nextInt(4) == 0) {
			village = Component.translatable("frost.echo." + random.nextInt(6), player.getName());
		}
		ServerPlayNetworking.send(player, new Edition(day, List.of(Component.translatable("frost.forecast", (Object[]) sky), road, village, notice)));
		data.readers.putBoolean(player.getStringUUID(), true);
		data.setDirty();
		return true;
	}
}
