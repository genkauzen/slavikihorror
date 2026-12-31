package ru.drist.cam.impl;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public record ShakePayload(Vec3 pos, float strength, float radius, float seconds) implements CustomPacketPayload {
	public static final Type<ShakePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("drist-cam-api", "shake"));
	public static final StreamCodec<FriendlyByteBuf, ShakePayload> CODEC = StreamCodec.of((buf, shake) -> {
		buf.writeVec3(shake.pos);
		buf.writeFloat(shake.strength).writeFloat(shake.radius).writeFloat(shake.seconds);
	}, buf -> new ShakePayload(buf.readVec3(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

	@Override
	public Type<ShakePayload> type() {
		return TYPE;
	}
}
