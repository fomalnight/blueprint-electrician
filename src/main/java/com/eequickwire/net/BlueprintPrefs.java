package com.eequickwire.net;

import com.eequickwire.QuickWire;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> server: remember the wire type the player picked, so reopening the blueprint keeps it.
 */
public record BlueprintPrefs(String wireId, String color, String layout) implements CustomPacketPayload {

    public static final Type<BlueprintPrefs> TYPE = new Type<>(QuickWire.id("blueprint_prefs"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BlueprintPrefs> CODEC =
            StreamCodec.of((buf, payload) -> {
                buf.writeUtf(payload.wireId, 96);
                buf.writeUtf(payload.color, 32);
                buf.writeUtf(payload.layout, 16);
            }, buf -> new BlueprintPrefs(buf.readUtf(96), buf.readUtf(32), buf.readUtf(16)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
