package com.eequickwire.net;

import com.eequickwire.QuickWire;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> server: remember where the player dragged the pins inside the chip packages, so the
 * layout survives closing the blueprint.
 */
public record BlueprintPins(String data) implements CustomPacketPayload {

    public static final Type<BlueprintPins> TYPE = new Type<>(QuickWire.id("blueprint_pins"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BlueprintPins> CODEC =
            StreamCodec.of((buf, payload) -> buf.writeUtf(payload.data, 4096),
                    buf -> new BlueprintPins(buf.readUtf(4096)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
