package com.eequickwire.net;

import com.eequickwire.QuickWire;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/**
 * Client -> server: the edits the player made in the blueprint screen.
 */
public record BlueprintApply(BlockPos center, String wireId, List<Edit> adds, List<Edit> removes)
        implements CustomPacketPayload {

    public static final int MAX_EDITS = 256;

    public static final Type<BlueprintApply> TYPE = new Type<>(QuickWire.id("blueprint_apply"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BlueprintApply> CODEC =
            StreamCodec.of(BlueprintApply::encode, BlueprintApply::decode);

    public record Edit(int id1, BlockPos pos1, int id2, BlockPos pos2) {
    }

    private static void encode(RegistryFriendlyByteBuf buf, BlueprintApply payload) {
        buf.writeBlockPos(payload.center);
        buf.writeUtf(payload.wireId, 96);
        buf.writeVarInt(payload.adds.size());
        for (Edit edit : payload.adds) {
            writeEdit(buf, edit);
        }
        buf.writeVarInt(payload.removes.size());
        for (Edit edit : payload.removes) {
            writeEdit(buf, edit);
        }
    }

    private static void writeEdit(RegistryFriendlyByteBuf buf, Edit edit) {
        buf.writeVarInt(edit.id1);
        buf.writeBlockPos(edit.pos1);
        buf.writeVarInt(edit.id2);
        buf.writeBlockPos(edit.pos2);
    }

    private static BlueprintApply decode(RegistryFriendlyByteBuf buf) {
        BlockPos center = buf.readBlockPos();
        String wireId = buf.readUtf(96);
        int addCount = Math.min(buf.readVarInt(), MAX_EDITS);
        List<Edit> adds = new ArrayList<>(addCount);
        for (int i = 0; i < addCount; i++) {
            adds.add(readEdit(buf));
        }
        int removeCount = Math.min(buf.readVarInt(), MAX_EDITS);
        List<Edit> removes = new ArrayList<>(removeCount);
        for (int i = 0; i < removeCount; i++) {
            removes.add(readEdit(buf));
        }
        return new BlueprintApply(center, wireId, adds, removes);
    }

    private static Edit readEdit(RegistryFriendlyByteBuf buf) {
        int id1 = buf.readVarInt();
        BlockPos p1 = buf.readBlockPos();
        int id2 = buf.readVarInt();
        BlockPos p2 = buf.readBlockPos();
        return new Edit(id1, p1, id2, p2);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
