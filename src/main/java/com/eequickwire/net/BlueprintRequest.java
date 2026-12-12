package com.eequickwire.net;

import com.eequickwire.QuickWire;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> server: re-scan the grid with a different radius.
 */
public record BlueprintRequest(BlockPos center, int radius) implements CustomPacketPayload {

    public static final Type<BlueprintRequest> TYPE = new Type<>(QuickWire.id("blueprint_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BlueprintRequest> CODEC =
            StreamCodec.of(BlueprintRequest::encode, BlueprintRequest::decode);

    private static void encode(RegistryFriendlyByteBuf buf, BlueprintRequest payload) {
        buf.writeBlockPos(payload.center);
        buf.writeVarInt(payload.radius);
    }

    private static BlueprintRequest decode(RegistryFriendlyByteBuf buf) {
        return new BlueprintRequest(buf.readBlockPos(), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
