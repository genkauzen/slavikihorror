package ru.slaviki.horror.badge;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ru.slaviki.horror.SlavikiHorror;

/** Что человек увидел на жетоне. own - смотрит на свой, тогда name и sign про того, за кого он ручается. Свой знак сюда не попадает никогда. */
public record Look(boolean own, String name, int sign) implements CustomPacketPayload {
	public static final int NONE = -1;
	public static final Type<Look> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "badge"));
	public static final StreamCodec<ByteBuf, Look> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Look::own, ByteBufCodecs.STRING_UTF8, Look::name,
			ByteBufCodecs.VAR_INT, Look::sign, Look::new);

	@Override
	public Type<Look> type() {
		return TYPE;
	}
}
