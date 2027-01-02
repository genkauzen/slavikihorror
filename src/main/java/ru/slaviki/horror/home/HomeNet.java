package ru.slaviki.horror.home;

import java.util.UUID;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Что сервер рассказывает клиентам: кто спрятан и какую сцену играть */
public final class HomeNet {
	public static final int NONE = 0;
	public static final int BED = 2;

	private HomeNet() {
	}

	private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
		return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(HomeInit.ID, name));
	}

	/** kind: NONE - вышел; place - где лежит, посередине кровати на полу; body - куда лежит тело (к изголовью) */
	public record Hide(UUID player, int kind, Vec3 place, float body) implements CustomPacketPayload {
		public static final Type<Hide> TYPE = HomeNet.type("hide");
		public static final StreamCodec<ByteBuf, Hide> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Hide::player,
				ByteBufCodecs.VAR_INT, Hide::kind, StreamCodec.composite(ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new), Hide::place,
				ByteBufCodecs.FLOAT, Hide::body, Hide::new);

		@Override
		public Type<Hide> type() {
			return TYPE;
		}
	}

	/** ticks = 0 - сцена кончилась */
	public record Scene(int ticks, boolean canSkip) implements CustomPacketPayload {
		public static final Type<Scene> TYPE = HomeNet.type("scene");
		public static final StreamCodec<ByteBuf, Scene> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Scene::ticks,
				ByteBufCodecs.BOOL, Scene::canSkip, Scene::new);

		@Override
		public Type<Scene> type() {
			return TYPE;
		}
	}

	public record Skip() implements CustomPacketPayload {
		public static final Type<Skip> TYPE = HomeNet.type("skip");
		public static final StreamCodec<ByteBuf, Skip> CODEC = StreamCodec.unit(new Skip());

		@Override
		public Type<Skip> type() {
			return TYPE;
		}
	}

	/** Клиент тянет створку (angle) или щёлкнул по ней (click) */
	public record Door(BlockPos pos, int side, float angle, boolean click) implements CustomPacketPayload {
		public static final Type<Door> TYPE = HomeNet.type("door");
		public static final StreamCodec<ByteBuf, Door> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Door::pos,
				ByteBufCodecs.VAR_INT, Door::side, ByteBufCodecs.FLOAT, Door::angle, ByteBufCodecs.BOOL, Door::click, Door::new);

		@Override
		public Type<Door> type() {
			return TYPE;
		}
	}

	/** Шкала шума места в блоках: loud - сейчас (меньше нуля - убрать), risk - сколько может стать и why - чем (Din.Risk), friend - кто из друзей шумит, danger - расстояние до него (0 - нет) */
	public record Meter(float loud, float risk, float danger, int why, String friend) implements CustomPacketPayload {
		public static final Type<Meter> TYPE = HomeNet.type("meter");
		public static final StreamCodec<ByteBuf, Meter> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Meter::loud,
				ByteBufCodecs.FLOAT, Meter::risk, ByteBufCodecs.FLOAT, Meter::danger, ByteBufCodecs.VAR_INT, Meter::why, ByteBufCodecs.STRING_UTF8, Meter::friend, Meter::new);

		@Override
		public Type<Meter> type() {
			return TYPE;
		}
	}

	/** Эту дверь сейчас откроют, и поворот займёт ticks тиков */
	public record Slow(BlockPos pos, int ticks) implements CustomPacketPayload {
		public static final Type<Slow> TYPE = HomeNet.type("slow");
		public static final StreamCodec<ByteBuf, Slow> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Slow::pos,
				ByteBufCodecs.VAR_INT, Slow::ticks, Slow::new);

		@Override
		public Type<Slow> type() {
			return TYPE;
		}
	}

	/** Эту закрытую дверь приоткрыли на щель: только показать */
	public record Ajar(BlockPos pos) implements CustomPacketPayload {
		public static final Type<Ajar> TYPE = HomeNet.type("ajar");
		public static final StreamCodec<ByteBuf, Ajar> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Ajar::pos, Ajar::new);

		@Override
		public Type<Ajar> type() {
			return TYPE;
		}
	}

	/** Кнопка «Забрать всё» в меню тела */
	public record LootCorpse(int containerId) implements CustomPacketPayload {
		public static final Type<LootCorpse> TYPE = HomeNet.type("loot_corpse");
		public static final StreamCodec<ByteBuf, LootCorpse> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, LootCorpse::containerId, LootCorpse::new);

		@Override
		public Type<LootCorpse> type() {
			return TYPE;
		}
	}

	static void init() {
		PayloadTypeRegistry.playC2S().register(LootCorpse.TYPE, LootCorpse.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(LootCorpse.TYPE, (payload, context) -> {
			var player = context.player();
			if (player.containerMenu instanceof CorpseMenu menu && menu.containerId == payload.containerId()
					&& menu.corpse() != null && menu.corpse().isAlive() && menu.stillValid(player)) {
				Corpse body = menu.corpse();
				body.takeAll(player);
				if (body.items.isEmpty()) {
					player.closeContainer();
				}
			}
		});
		PayloadTypeRegistry.playS2C().register(Ajar.TYPE, Ajar.CODEC);
		PayloadTypeRegistry.playS2C().register(Slow.TYPE, Slow.CODEC);
		PayloadTypeRegistry.playS2C().register(Meter.TYPE, Meter.CODEC);
		PayloadTypeRegistry.playC2S().register(Door.TYPE, Door.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Door.TYPE, (payload, context) -> {
			var player = context.player();
			if (payload.side() >= 0 && payload.side() < 2 && ru.slaviki.horror.park.Atlas.live(player.level(), payload.pos())
					&& player.level().getBlockEntity(payload.pos()) instanceof WardrobeEntity wardrobe) {
				if (payload.click()) {
					wardrobe.click(player, payload.side());
				} else {
					wardrobe.pull(player, payload.side(), payload.angle());
				}
			}
		});
		PayloadTypeRegistry.playS2C().register(Hide.TYPE, Hide.CODEC);
		PayloadTypeRegistry.playS2C().register(Scene.TYPE, Scene.CODEC);
		PayloadTypeRegistry.playC2S().register(Skip.TYPE, Skip.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Skip.TYPE, (payload, context) -> Comeback.skip(context.player()));
	}

	static void send(ServerPlayer to, CustomPacketPayload payload) {
		if (ServerPlayNetworking.canSend(to, payload.type())) {
			ServerPlayNetworking.send(to, payload);
		}
	}
}
