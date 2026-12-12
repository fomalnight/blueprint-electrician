package com.eequickwire.net;

import com.eequickwire.QuickWire;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/**
 * Server -> client: everything the blueprint screen needs to draw the local grid.
 */
public record BlueprintSnapshot(BlockPos center, int radius, boolean ignoreWireLength, String selectedWire,
                                String selectedColor, String layout, String pinOffsets, List<Node> nodes,
                                List<Link> links, List<WireOption> wires)
        implements CustomPacketPayload {

    public static final int MAX_NODES = 1200;
    public static final int MAX_LINKS = 3000;
    public static final int MAX_WIRES = 64;

    public static final Type<BlueprintSnapshot> TYPE = new Type<>(QuickWire.id("blueprint_snapshot"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BlueprintSnapshot> CODEC =
            StreamCodec.of(BlueprintSnapshot::encode, BlueprintSnapshot::decode);

    public record Node(int id, BlockPos pos, float x, float y, float z, String name, int category) {
    }

    public record Link(int id1, BlockPos pos1, int id2, BlockPos pos2, int color, boolean catenary) {
    }

    public record WireOption(String id, String nameKey, String itemId, float maxLength) {
    }

    private static void encode(RegistryFriendlyByteBuf buf, BlueprintSnapshot snapshot) {
        buf.writeBlockPos(snapshot.center);
        buf.writeVarInt(snapshot.radius);
        buf.writeBoolean(snapshot.ignoreWireLength);
        buf.writeUtf(snapshot.selectedWire, 96);
        buf.writeUtf(snapshot.selectedColor, 32);
        buf.writeUtf(snapshot.layout, 16);
        buf.writeUtf(snapshot.pinOffsets, 4096);

        buf.writeVarInt(snapshot.nodes.size());
        for (Node node : snapshot.nodes) {
            buf.writeVarInt(node.id);
            buf.writeBlockPos(node.pos);
            buf.writeFloat(node.x);
            buf.writeFloat(node.y);
            buf.writeFloat(node.z);
            buf.writeUtf(node.name, 64);
            buf.writeByte(node.category);
        }

        buf.writeVarInt(snapshot.links.size());
        for (Link link : snapshot.links) {
            buf.writeVarInt(link.id1);
            buf.writeBlockPos(link.pos1);
            buf.writeVarInt(link.id2);
            buf.writeBlockPos(link.pos2);
            buf.writeInt(link.color);
            buf.writeBoolean(link.catenary);
        }

        buf.writeVarInt(snapshot.wires.size());
        for (WireOption wire : snapshot.wires) {
            buf.writeUtf(wire.id, 96);
            buf.writeUtf(wire.nameKey, 96);
            buf.writeUtf(wire.itemId, 96);
            buf.writeFloat(wire.maxLength);
        }
    }

    private static BlueprintSnapshot decode(RegistryFriendlyByteBuf buf) {
        BlockPos center = buf.readBlockPos();
        int radius = buf.readVarInt();
        boolean ignoreWireLength = buf.readBoolean();
        String selectedWire = buf.readUtf(96);
        String selectedColor = buf.readUtf(32);
        String layout = buf.readUtf(16);
        String pinOffsets = buf.readUtf(4096);

        int nodeCount = Math.min(buf.readVarInt(), MAX_NODES);
        List<Node> nodes = new ArrayList<>(nodeCount);
        for (int i = 0; i < nodeCount; i++) {
            int id = buf.readVarInt();
            BlockPos pos = buf.readBlockPos();
            float x = buf.readFloat();
            float y = buf.readFloat();
            float z = buf.readFloat();
            String name = buf.readUtf(64);
            int category = buf.readByte();
            nodes.add(new Node(id, pos, x, y, z, name, category));
        }

        int linkCount = Math.min(buf.readVarInt(), MAX_LINKS);
        List<Link> links = new ArrayList<>(linkCount);
        for (int i = 0; i < linkCount; i++) {
            int id1 = buf.readVarInt();
            BlockPos p1 = buf.readBlockPos();
            int id2 = buf.readVarInt();
            BlockPos p2 = buf.readBlockPos();
            int color = buf.readInt();
            boolean catenary = buf.readBoolean();
            links.add(new Link(id1, p1, id2, p2, color, catenary));
        }

        int wireCount = Math.min(buf.readVarInt(), MAX_WIRES);
        List<WireOption> wires = new ArrayList<>(wireCount);
        for (int i = 0; i < wireCount; i++) {
            wires.add(new WireOption(buf.readUtf(96), buf.readUtf(96), buf.readUtf(96), buf.readFloat()));
        }

        return new BlueprintSnapshot(center, radius, ignoreWireLength, selectedWire, selectedColor,
                layout, pinOffsets, nodes, links, wires);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
