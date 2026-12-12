package com.eequickwire.net;

import com.eequickwire.QuickWire;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> server: the dye colour picked for the wire stringer. An empty id means "no dye".
 */
public record WireColorPayload(String color) implements CustomPacketPayload {

    public static final Type<WireColorPayload> TYPE = new Type<>(QuickWire.id("wire_color"));

    public static final StreamCodec<RegistryFriendlyByteBuf, WireColorPayload> CODEC =
            StreamCodec.of((buf, payload) -> buf.writeUtf(payload.color, 32),
                    buf -> new WireColorPayload(buf.readUtf(32)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
