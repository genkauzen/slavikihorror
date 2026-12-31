package ru.slaviki.horror.night;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.SlavikiHorror;

/** Что сервер рассказывает про стёкла: тёплое пятно на инее */
public final class Panes {
	/** Пятно на инее. at - середина на стекле, axis - вдоль какой оси тянется окно (0 - X, 1 - Z), palm - ладонь или просто круг */
	public record Melt(double x, double y, double z, boolean alongX, boolean palm, int grow, int stay) implements CustomPacketPayload {
		public static final Type<Melt> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "melt"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Melt> CODEC = StreamCodec.of((buf, one) -> {
			buf.writeDouble(one.x);
			buf.writeDouble(one.y);
			buf.writeDouble(one.z);
			buf.writeBoolean(one.alongX);
			buf.writeBoolean(one.palm);
			buf.writeVarInt(one.grow);
			buf.writeVarInt(one.stay);
		}, buf -> new Melt(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Melt> type() {
			return TYPE;
		}
	}

	private Panes() {
	}

	static void init() {
		PayloadTypeRegistry.playS2C().register(Melt.TYPE, Melt.CODEC);
	}

	/** out - куда смотрит окно, side - сдвиг от середины блока вдоль стены, y - высота в мире */
	public static void melt(ServerLevel level, BlockPos pane, Direction out, double side, double y, boolean palm, int grow, int stay) {
		Direction along = out.getClockWise();
		Vec3 at = Vec3.atCenterOf(pane).add(along.getStepX() * side, 0, along.getStepZ() * side);
		Melt melt = new Melt(at.x, y, at.z, out.getAxis() == Direction.Axis.Z, palm, grow, stay);
		for (ServerPlayer player : level.players()) {
			if (player.blockPosition().closerThan(pane, 64) && ServerPlayNetworking.canSend(player, Melt.TYPE)) {
				ServerPlayNetworking.send(player, melt);
			}
		}
	}
}
