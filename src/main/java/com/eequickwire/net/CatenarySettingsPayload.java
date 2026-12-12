package com.eequickwire.net;

import com.eequickwire.CatenarySettings;
import com.eequickwire.QuickWire;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> server: store the settings the player dialled in on the catenary layer item.
 */
public record CatenarySettingsPayload(CatenarySettings settings) implements CustomPacketPayload {

    public static final Type<CatenarySettingsPayload> TYPE = new Type<>(QuickWire.id("catenary_settings"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CatenarySettingsPayload> CODEC =
            StreamCodec.of((buf, payload) -> CatenarySettings.STREAM_CODEC.encode(buf, payload.settings),
                    buf -> new CatenarySettingsPayload(CatenarySettings.STREAM_CODEC.decode(buf)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
