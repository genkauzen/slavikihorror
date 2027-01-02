package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.List;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.BatteryEntity;
import ru.slaviki.horror.gear.GearState;
import ru.slaviki.horror.gear.MarkerBlock;
import ru.slaviki.horror.gear.MonitorBlock;
import ru.slaviki.horror.gear.MonitorEntity;
import ru.slaviki.horror.gear.SensorBlock;
import ru.slaviki.horror.gear.TripodBlock;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.story.yule.Feast;
import ru.slaviki.horror.story.yule.GiftBlock;
import ru.slaviki.horror.story.yule.SackBlock;
import ru.slaviki.horror.story.yule.SnowmanBlock;

/** Короткая подпись у прицела: работает ли прибор и чего ему не хватает. Клиент спрашивает о блоке, на который смотрит, отвечает сервер. */
public final class Status {
	private static final int GOOD = 0x9FB27A, WARN = 0xD0A24A, BAD = 0xD0543A, NOTE = 0xCCB896;

	/** Что с этим блоком? */
	public record Ask(BlockPos pos) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(StoryInit.id("status_ask"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = BlockPos.STREAM_CODEC.map(Ask::new, Ask::pos);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	public record View(BlockPos pos, List<Component> lines) implements CustomPacketPayload {
		public static final Type<View> TYPE = new Type<>(StoryInit.id("status"));
		public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, View::pos,
				ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(4)), View::lines, View::new);

		@Override
		public Type<View> type() {
			return TYPE;
		}
	}

	private Status() {
	}

	static void init() {
		PayloadTypeRegistry.playC2S().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.playS2C().register(View.TYPE, View.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (payload, context) -> {
			List<Component> lines = ask(context.player(), payload.pos());
			if (!lines.isEmpty()) {
				StoryNet.send(context.player(), new View(payload.pos(), lines));
			}
		});
	}

	/** Есть ли что сказать об этом блоке. Знает и клиент, поэтому о камнях сервер не спрашивают. */
	public static boolean about(BlockState state) {
		Block block = state.getBlock();
		return block instanceof GeneratorBlock || block instanceof FuseBoxBlock || block instanceof RadioBlock || block instanceof TerminalBlock
				|| block instanceof TripodBlock || block instanceof MarkerBlock || block instanceof SensorBlock || block instanceof MonitorBlock
				|| block instanceof SnowmanBlock || block instanceof GiftBlock || block instanceof SackBlock
				|| block instanceof DoorBellBlock || block instanceof SarcophagusBlock || block instanceof ChartBlock
				|| block instanceof ru.slaviki.horror.story.zip.ZipPostBlock || block instanceof ru.slaviki.horror.story.trail.TrapBlock;
	}

	/** Ответ игроку; пусто, если до блока не дотянуться */
	public static List<Component> ask(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.serverLevel();
		return player.canInteractWithBlock(pos, 2) && ru.slaviki.horror.park.Atlas.live(level, pos) ? of(level, pos) : List.of();
	}

	private static List<Component> of(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		List<Component> lines = new ArrayList<>();
		if (!about(state)) {
			return lines;
		}
		if (state.getBlock() instanceof SensorBlock) {
			int cameras = GearState.of(level.getServer()).watching(GlobalPos.of(level.dimension(), pos), level.getGameTime());
			lines.add(cameras > 0 ? line(GOOD, "sensor", cameras) : line(WARN, "sensor_idle"));
			if (cameras == 0) {
				lines.add(line(NOTE, "sensor_need"));
			}
			return lines;
		}
		if (state.getBlock() instanceof MonitorBlock && level.getBlockEntity(pos) instanceof MonitorEntity monitor) {
			var tape = ru.slaviki.horror.gear.Tapes.showing(level, pos);
			if (tape != null) {      // поверх картинки подсказка в три строки только мешает
				lines.add(gearLine(NOTE, "monitor_tape", tape.who(), tape.day()));
				return lines;
			}
			if (monitor.tabletId() == null) {
				lines.add(gearLine(WARN, "monitor_unlinked"));
				lines.add(gearLine(NOTE, "monitor_link_hint"));
			} else if (!monitor.isOn()) {
				lines.add(gearLine(NOTE, "monitor_off"));
			} else if (monitor.liveCam(level) != null) {
				String label = monitor.camName().isEmpty() ? String.valueOf(monitor.camIndex() + 1) : monitor.camName();
				lines.add(gearLine(GOOD, "monitor_live", label));
			} else {
				lines.add(gearLine(BAD, "monitor_no_signal"));
			}
			lines.add(gearLine(monitor.isSoundOn() ? GOOD : NOTE, monitor.isSoundOn() ? "monitor_sound_on" : "monitor_sound_off"));
			if (monitor.tabletId() != null) {
				lines.add(gearLine(NOTE, "monitor_controls"));
			}
			return lines;
		}
		if (state.getBlock() instanceof DoorBellBlock) {
			lines.add(line(NOTE, "bell_hint"));
			return lines;
		}
		if (state.getBlock() instanceof SarcophagusBlock) {
			Story story = Story.of(level);
			if (story.won() && story.isTomb(level, pos)) {
				lines.add(line(WARN, "tomb_after"));
			} else if (story.isTomb(level, pos)) {
				lines.add(line(NOTE, "tomb_slab"));
			} else {
				lines.add(line(NOTE, "tomb_soil"));
			}
			return lines;
		}
		if (state.getBlock() instanceof ChartBlock) {
			lines.add(line(NOTE, "chart_hint"));
			return lines;
		}
		if (state.getBlock() instanceof ru.slaviki.horror.story.zip.ZipPostBlock) {
			BlockPos top = ru.slaviki.horror.story.zip.ZipPostBlock.top(state, pos);
			boolean linked = level.getBlockEntity(top) instanceof ru.slaviki.horror.story.zip.ZipPost post && post.to() != null;
			lines.add(linked ? line(GOOD, "zip_linked") : line(NOTE, "zip_free"));
			return lines;
		}
		if (state.getBlock() instanceof ru.slaviki.horror.story.trail.TrapBlock) {
			boolean has = level.getBlockEntity(pos) instanceof ru.slaviki.horror.story.trail.TrapBlock.Card card && card.hasFrames();
			lines.add(has ? line(GOOD, "trap_full") : line(NOTE, "trap_empty"));
			return lines;
		}
		if (feast(level, pos, state, lines)) {
			return lines;
		}
		if (level.getBlockEntity(pos) instanceof BatteryEntity device) {
			lines.add(device.works() ? line(device.part() > .2f ? GOOD : WARN, "charge", Battery.percent(device.part())) : line(BAD, "flat"));
			if (!device.works()) {
				lines.add(line(NOTE, "flat_need"));
			} else if (device instanceof TripodEntity camera && camera.tablet() == null) {
				lines.add(line(NOTE, "unlinked"));
			}
			return lines;
		}
		Towers.Tower tower = Towers.of(level).byDevice(pos);
		if (tower == null) {
			return lines;
		}
		if (state.getBlock() instanceof GeneratorBlock) {
			generator(level, tower, state, lines);
		} else if (state.getBlock() instanceof FuseBoxBlock) {
			box(level, tower, lines);
		} else {
			station(level, tower, state, lines);
		}
		return lines;
	}

	/** Праздничное: что не так со снеговиком, чей свёрток, сколько в мешке */
	private static boolean feast(ServerLevel level, BlockPos pos, BlockState state, List<Component> lines) {
		if (state.getBlock() instanceof SnowmanBlock) {
			if (Feast.of(level.getServer()).frosty.moved(pos)) {
				lines.add(line(BAD, "snowman_moved"));
				lines.add(line(NOTE, "snowman_need"));
			}
			return true;
		}
		if (state.getBlock() instanceof GiftBlock) {
			if (level.getBlockEntity(pos) instanceof GiftBlock.Tag tag && tag.owner() != null) {
				lines.add(tag.owner().equals(GiftBlock.NOBODY) ? line(BAD, "gift_nobody", Component.translatable("message.slaviki_story.klimov")) : line(NOTE, "gift_for", tag.name()));
			}
			return true;
		}
		if (state.getBlock() instanceof SackBlock) {
			int gifts = state.getValue(SackBlock.GIFTS);
			lines.add(gifts > 0 ? line(GOOD, "sack", gifts) : line(NOTE, "sack_empty"));
			if (gifts > 0) {
				lines.add(line(NOTE, "sack_need"));
			}
			return true;
		}
		return false;
	}

	private static void generator(ServerLevel level, Towers.Tower tower, BlockState state, List<Component> lines) {
		if (tower.engine()) {
			lines.add(line(tower.charge() >= 20 ? GOOD : WARN, "engine", Math.max(1, tower.charge())));
			if (!tower.alive()) {
				lines.add(Towers.why(level, tower).copy().withColor(WARN));
			}
			return;
		}
		lines.add(tower.fuel > 0 ? line(BAD, "engine_off", Math.max(1, tower.charge())) : line(BAD, "engine_dry"));
		List<Item> missing = Generator.missing(state);
		if (!missing.isEmpty()) {
			lines.add(Generator.needs(missing).copy().withColor(NOTE));
		} else {
			lines.add(line(NOTE, tower.fuel > 0 ? "pull" : "need_coal"));
		}
	}

	private static void box(ServerLevel level, Towers.Tower tower, List<Component> lines) {
		if (tower.alive()) {
			lines.add(line(GOOD, "box"));
		} else if (!tower.breaker) {
			lines.add(line(BAD, "box_off"));
			lines.add(line(NOTE, "box_flip"));
		} else if (tower.blown) {
			lines.add(line(BAD, "box_blown"));
			lines.add(line(NOTE, "box_mend"));
		} else {
			lines.add(Towers.why(level, tower).copy().withColor(BAD));
		}
	}

	private static void station(ServerLevel level, Towers.Tower tower, BlockState state, List<Component> lines) {
		if (!tower.talks()) {
			lines.add(Towers.why(level, tower).copy().withColor(BAD));
			return;
		}
		if (state.getBlock() instanceof RadioBlock && !state.getValue(RadioBlock.ON)) {
			lines.add(line(WARN, "radio_off"));
		} else {
			lines.add(line(tower.alive() ? GOOD : WARN, tower.alive() ? "on" : "on_reserve"));
		}
		lines.add(line(NOTE, "reserve", tower.minutes(), Towers.capacity(level) / (20 * 60)));
	}

	private static Component line(int color, String key, Object... args) {
		return Component.translatable("status.slaviki_story." + key, args).withColor(color);
	}

	private static Component gearLine(int color, String key, Object... args) {
		return Component.translatable("status.slaviki_gear." + key, args).withColor(color);
	}
}
