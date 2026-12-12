package com.eequickwire.server;

import com.eequickwire.BlueprintItem;
import com.eequickwire.QWComponents;
import com.eequickwire.QWConfig;
import com.eequickwire.WireCosts;
import com.eequickwire.catenary.CatenaryBuilder;
import com.eequickwire.net.BlueprintApply;
import com.eequickwire.net.BlueprintRequest;
import com.eequickwire.net.BlueprintSnapshot;
import com.george_vi.electroenergetics.CEERegistries;
import com.george_vi.electroenergetics.config.CEEConfigs;
import com.george_vi.electroenergetics.CEEWireTypes;
import com.george_vi.electroenergetics.content.connector.ConnectorBlock;
import com.george_vi.electroenergetics.content.connector.DoubleConnectorBlock;
import com.george_vi.electroenergetics.content.connector.InsulatorBlock;
import com.george_vi.electroenergetics.content.connector.QuadConnectorBlock;
import com.george_vi.electroenergetics.content.connector.TripleConnectorBlock;
import com.george_vi.electroenergetics.content.pole.ConcretePoleBlock;
import com.george_vi.electroenergetics.content.railway_electrification.catenary.CatenaryConnection;
import com.george_vi.electroenergetics.content.railway_electrification.catenary.CatenaryHolderBlock;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNodeConnection;
import com.george_vi.electroenergetics.simulation.WireType;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import com.george_vi.electroenergetics.simulation.infrastructure.WireData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Builds the blueprint snapshot and applies the edits coming back from the screen.
 */
public final class BlueprintService {

    public static final int MIN_RADIUS = 16;
    public static final int MAX_RADIUS = 256;

    private record NodeKey(BlockPos pos, int id) {
    }

    private BlueprintService() {
    }

    public static void open(ServerPlayer player, BlockPos center, ItemStack stack) {
        int radius = stack.getOrDefault(QWComponents.BLUEPRINT_RADIUS.get(), QWConfig.blueprintRadius.get());
        String wire = stack.getOrDefault(QWComponents.BLUEPRINT_WIRE.get(), "");
        PacketDistributor.sendToPlayer(player,
                build(player.serverLevel(), center, Mth.clamp(radius, MIN_RADIUS, MAX_RADIUS), wire,
                        rememberedColor(player), rememberedLayout(player), rememberedPins(player)));
    }

    public static void request(ServerPlayer player, BlueprintRequest payload) {
        int radius = Mth.clamp(payload.radius(), MIN_RADIUS, MAX_RADIUS);
        rememberRadius(player, radius);
        PacketDistributor.sendToPlayer(player,
                build(player.serverLevel(), payload.center(), radius, rememberedWire(player),
                        rememberedColor(player), rememberedLayout(player), rememberedPins(player)));
    }

    public static void rememberWire(ServerPlayer player, String wireId) {
        ItemStack stack = blueprintStack(player);
        if (stack != null) {
            stack.set(QWComponents.BLUEPRINT_WIRE.get(), wireId);
        }
    }

    private static String rememberedWire(ServerPlayer player) {
        ItemStack stack = blueprintStack(player);
        return stack == null ? "" : stack.getOrDefault(QWComponents.BLUEPRINT_WIRE.get(), "");
    }

    private static ItemStack blueprintStack(ServerPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof BlueprintItem) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        return off.getItem() instanceof BlueprintItem ? off : null;
    }

    private static int radiusOf(ServerPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof BlueprintItem) {
            return Mth.clamp(main.getOrDefault(QWComponents.BLUEPRINT_RADIUS.get(),
                    QWConfig.blueprintRadius.get()), MIN_RADIUS, MAX_RADIUS);
        }
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof BlueprintItem) {
            return Mth.clamp(off.getOrDefault(QWComponents.BLUEPRINT_RADIUS.get(),
                    QWConfig.blueprintRadius.get()), MIN_RADIUS, MAX_RADIUS);
        }
        return Mth.clamp(QWConfig.blueprintRadius.get(), MIN_RADIUS, MAX_RADIUS);
    }

    /** Keeps the chosen size on the item so reopening the blueprint does not reset it. */
    private static void rememberRadius(ServerPlayer player, int radius) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof BlueprintItem) {
            main.set(QWComponents.BLUEPRINT_RADIUS.get(), radius);
            return;
        }
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof BlueprintItem) {
            off.set(QWComponents.BLUEPRINT_RADIUS.get(), radius);
        }
    }

    /** Every wire type that has a spool, ordered by how far it reaches. */
    public static List<BlueprintSnapshot.WireOption> wireOptions() {
        List<BlueprintSnapshot.WireOption> options = new ArrayList<>();
        Set<Item> seen = new HashSet<>();
        for (WireType type : CEERegistries.WIRE_TYPE) {
            Item spool;
            try {
                spool = type.getSpooledItem();
            } catch (Throwable ignored) {
                continue;
            }
            if (spool == null || spool == Items.AIR || type.isDecorative() || !seen.add(spool)) {
                continue;
            }
            ResourceLocation key = CEERegistries.WIRE_TYPE.getKey(type);
            if (key == null) {
                continue;
            }
            options.add(new BlueprintSnapshot.WireOption(
                    key.toString(),
                    spool.getDescriptionId(),
                    BuiltInRegistries.ITEM.getKey(spool).toString(),
                    type.getMaxLength()));
        }
        options.sort(Comparator.comparingDouble(BlueprintSnapshot.WireOption::maxLength));
        return options;
    }

    public static void rememberColor(ServerPlayer player, String color) {
        ItemStack stack = blueprintStack(player);
        if (stack != null) {
            stack.set(QWComponents.BLUEPRINT_COLOR.get(), color == null ? "" : color);
        }
    }

    public static void rememberLayout(ServerPlayer player, String layout) {
        ItemStack stack = blueprintStack(player);
        if (stack != null) {
            stack.set(QWComponents.BLUEPRINT_LAYOUT.get(), "chip".equals(layout) ? "chip" : "rings");
        }
    }

    private static String rememberedLayout(ServerPlayer player) {
        ItemStack stack = blueprintStack(player);
        return stack == null ? "rings" : stack.getOrDefault(QWComponents.BLUEPRINT_LAYOUT.get(), "rings");
    }

    private static String rememberedColor(ServerPlayer player) {
        ItemStack stack = blueprintStack(player);
        return stack == null ? "" : stack.getOrDefault(QWComponents.BLUEPRINT_COLOR.get(), "");
    }

    public static void rememberPins(ServerPlayer player, String data) {
        ItemStack stack = blueprintStack(player);
        if (stack != null) {
            stack.set(QWComponents.BLUEPRINT_PINS.get(), data == null ? "" : data);
        }
    }

    private static String rememberedPins(ServerPlayer player) {
        ItemStack stack = blueprintStack(player);
        return stack == null ? "" : stack.getOrDefault(QWComponents.BLUEPRINT_PINS.get(), "");
    }

    public static BlueprintSnapshot build(ServerLevel level, BlockPos center, int radius,
                                          String selectedWire, String selectedColor, String layout,
                                          String pinOffsets) {
        InfrastructureSavedData data = InfrastructureSavedData.load(level);
        long radiusSqr = (long) radius * radius;

        List<BlueprintSnapshot.Node> nodes = new ArrayList<>();
        Map<InWorldNode, BlueprintSnapshot.Node> byNode = new HashMap<>();

        for (InWorldNode node : data.getNodes()) {
            if (nodes.size() >= BlueprintSnapshot.MAX_NODES) {
                break;
            }
            BlockPos pos = node.sourcePos();
            if (pos.distSqr(center) > radiusSqr) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof ElectricalDeviceBlock<?>)) {
                continue;
            }
            Vec3 global = data.getNodePositionOrCenter(node);
            String name = state.getBlock().getName().getString();
            BlueprintSnapshot.Node entry = new BlueprintSnapshot.Node(
                    node.id(), pos, (float) global.x, (float) global.y, (float) global.z, name,
                    categoryOf(state));
            nodes.add(entry);
            byNode.put(node, entry);
        }

        List<BlueprintSnapshot.Link> links = new ArrayList<>();
        Set<NodePair> seen = new HashSet<>();

        for (Map.Entry<InWorldNode, BlueprintSnapshot.Node> entry : byNode.entrySet()) {
            BlueprintSnapshot.Node from = entry.getValue();
            for (InWorldNodeConnection connection : data.getConnections(entry.getKey())) {
                BlueprintSnapshot.Node to = byNode.get(connection.node2());
                if (to == null || !seen.add(NodePair.of(keyOf(from), keyOf(to)))) {
                    continue;
                }
                WireData wire = data.getConnectionData(connection);
                int color = wire == null ? 0x9AA0A6 : colorOf(wire.wireType());
                links.add(new BlueprintSnapshot.Link(from.id(), from.pos(), to.id(), to.pos(), color, false));
            }
        }

        for (CatenaryConnection catenary : data.getAllCatenaryConnections()) {
            BlueprintSnapshot.Node a = byNode.get(new InWorldNode(0, catenary.pos1()));
            BlueprintSnapshot.Node b = byNode.get(new InWorldNode(0, catenary.pos2()));
            if (a == null || b == null || !seen.add(NodePair.of(keyOf(a), keyOf(b)))) {
                continue;
            }
            links.add(new BlueprintSnapshot.Link(a.id(), a.pos(), b.id(), b.pos(), 0x6FD3E8, true));
        }

        return new BlueprintSnapshot(center, radius, QWConfig.ignoreWireLength.get(), selectedWire,
                selectedColor == null ? "" : selectedColor,
                layout == null || layout.isEmpty() ? "rings" : layout,
                pinOffsets == null ? "" : pinOffsets, nodes, links, wireOptions());
    }

    public static void apply(ServerPlayer player, BlueprintApply payload) {
        ServerLevel level = player.serverLevel();
        InfrastructureSavedData data = InfrastructureSavedData.load(level);

        WireType wire = CEEWireTypes.COPPER.get();
        ResourceLocation wireKey = ResourceLocation.tryParse(payload.wireId());
        if (wireKey != null) {
            WireType resolved = CEERegistries.WIRE_TYPE.get(wireKey);
            if (resolved != null) {
                wire = resolved;
            }
        }
        // Colour only applies to the insulated families; every other wire keeps its own look.
        wire = WireCosts.dye(wire, rememberedColor(player));
        boolean ignoreLength = QWConfig.ignoreWireLength.get();

        int added = 0;
        int removed = 0;
        int tooLong = 0;
        int failed = 0;

        for (BlueprintApply.Edit edit : payload.removes()) {
            InWorldNode a = new InWorldNode(edit.id1(), edit.pos1());
            InWorldNode b = new InWorldNode(edit.id2(), edit.pos2());
            if (a.equals(b) || !data.isConnected(a, b)) {
                continue;
            }
            if (isCatenary(level, edit.pos1()) && isCatenary(level, edit.pos2())) {
                if (!CatenaryData.has(data, edit.pos1(), edit.pos2())) {
                    continue;
                }
                data.removeCatenary(edit.pos1(), edit.pos2());
                WireCosts.giveWire(player, CEEWireTypes.COPPER.get());
            } else {
                WireData gone = data.removeConnection(new InWorldNodeConnection(a, b));
                if (gone != null) {
                    WireCosts.giveWire(player, gone.wireType());
                }
            }
            removed++;
        }

        for (BlueprintApply.Edit edit : payload.adds()) {
            InWorldNode a = new InWorldNode(edit.id1(), edit.pos1());
            InWorldNode b = new InWorldNode(edit.id2(), edit.pos2());
            if (a.equals(b)) {
                failed++;
                continue;
            }
            ensureNodes(level, edit.pos1());
            ensureNodes(level, edit.pos2());
            if (!data.getNodes().contains(a) || !data.getNodes().contains(b)) {
                failed++;
                continue;
            }
            if (data.isConnected(a, b)) {
                continue;
            }
            if (isCatenary(level, edit.pos1()) && isCatenary(level, edit.pos2())) {
                if (Math.sqrt(edit.pos1().distSqr(edit.pos2())) > CEEConfigs.server().maxCatenaryLength.get()) {
                    tooLong++;
                    continue;
                }
                if (!WireCosts.consumeCatenarySpool(player)) {
                    failed++;
                    continue;
                }
                if (!CatenaryBuilder.connect(level, edit.pos1(), edit.pos2())) {
                    tooLong++;
                } else {
                    added++;
                }
                continue;
            }

            double distance = Math.sqrt(a.sableSourcePos(level).distSqr(b.sableSourcePos(level)));
            if (!ignoreLength && distance > wire.getMaxLength()) {
                tooLong++;
                continue;
            }
            if (!WireCosts.consumeSpool(player, wire)) {
                failed++;
                continue;
            }
            data.connect(a, b, wire);
            added++;
        }

        if (removed > 0) {
            // A link that was strung twice leaves an orphan adjacency entry behind; the base mod
            // NPEs on save when that happens.
            CatenaryData.repair(data);
        }

        rememberWire(player, payload.wireId());
        PacketDistributor.sendToPlayer(player,
                build(level, payload.center(), radiusOf(player), payload.wireId(),
                        rememberedColor(player), rememberedLayout(player), rememberedPins(player)));

        if (added > 0 || removed > 0 || tooLong > 0 || failed > 0) {
            player.displayClientMessage(Component.translatable(
                    "quickwire.msg.blueprint_result", added, removed, tooLong, failed), true);
        }
    }

    public static int categoryOf(BlockState state) {
        var block = state.getBlock();
        if (block instanceof ConcretePoleBlock) {
            return 2;
        }
        if (block instanceof CatenaryHolderBlock) {
            return 3;
        }
        if (block instanceof ConnectorBlock || block instanceof DoubleConnectorBlock
                || block instanceof TripleConnectorBlock || block instanceof QuadConnectorBlock
                || block instanceof InsulatorBlock) {
            return 1;
        }
        return 0;
    }

    /**
     * Unordered pair of node keys. The previous version returned only the smaller endpoint, so a
     * second wire leaving the same node produced the same key and was silently dropped.
     */
    private record NodePair(NodeKey a, NodeKey b) {
        static NodePair of(NodeKey first, NodeKey second) {
            return compare(first, second) <= 0 ? new NodePair(first, second) : new NodePair(second, first);
        }
    }

    private static NodeKey keyOf(BlueprintSnapshot.Node node) {
        return new NodeKey(node.pos(), node.id());
    }

    private static int compare(NodeKey a, NodeKey b) {
        int byPos = Long.compare(a.pos().asLong(), b.pos().asLong());
        return byPos != 0 ? byPos : Integer.compare(a.id(), b.id());
    }

    private static boolean isCatenary(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof CatenaryHolderBlock;
    }

    private static void ensureNodes(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ElectricalDeviceBlock<?> device) {
            device.ensureNodesExist(level, pos, state);
        }
    }

    private static int colorOf(WireType type) {
        if (type == CEEWireTypes.COPPER.get()) {
            return 0xD98A5F;
        }
        if (type == CEEWireTypes.STANDARD.get()) {
            return 0xE6E6E6;
        }
        if (type == CEEWireTypes.HEAVILY_INSULATED.get()) {
            return 0x8A8F96;
        }
        int hash;
        try {
            hash = type.getSpooledItem().getDescriptionId().hashCode();
        } catch (Throwable ignored) {
            hash = type.hashCode();
        }
        return Mth.hsvToRgb(Math.floorMod(hash, 360) / 360.0F, 0.55F, 0.95F);
    }
}
