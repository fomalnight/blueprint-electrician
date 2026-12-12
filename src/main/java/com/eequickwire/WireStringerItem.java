package com.eequickwire;

import com.eequickwire.catenary.CatenaryBuilder;
import com.george_vi.electroenergetics.config.CEEConfigs;
import com.george_vi.electroenergetics.CEEDataComponents;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.simulation.WireType;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import com.simibubi.create.AllSoundEvents;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Chain wiring tool: every successful connection becomes the starting point of the next one,
 * so a whole run of connectors can be wired with one click per node.
 */
public class WireStringerItem extends AbstractStringerItem {

    /** Set on the client so the common item class never references a screen. */
    public static Consumer<ItemStack> clientSettingsScreen;

    public WireStringerItem(Properties properties) {
        super(properties);
    }

    @Override
    protected void openSettings(Player player, ItemStack stack) {
        Consumer<ItemStack> screen = clientSettingsScreen;
        if (screen != null) {
            screen.accept(stack);
        }
    }

    @Override
    protected String descriptionKey() {
        return "item.eequickwire.wire_stringer";
    }

    @Override
    protected void addExtraTooltip(List<Component> tooltip) {
        tooltip.add(Component.translatable("quickwire.tooltip.offhand").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    protected void onSecondClick(ServerLevel level, Player player, ItemStack stack,
                                 InWorldNode first, InWorldNode second, BlockPos clickedPos) {
        if (first.equals(second)) {
            deny(level, player, clickedPos, "quickwire.msg.same");
            return;
        }

        BlockPos a = first.sourcePos();
        BlockPos b = second.sourcePos();
        ensureNodes(level, a);
        ensureNodes(level, b);

        InfrastructureSavedData data = data(level);
        if (!data.getNodes().contains(first) || !data.getNodes().contains(second)) {
            deny(level, player, clickedPos, "quickwire.msg.invalid");
            return;
        }
        if (data.isConnected(first, second)) {
            deny(level, player, clickedPos, "quickwire.msg.already");
            return;
        }

        if (a.equals(b)) {
            BlockState state = level.getBlockState(a);
            if (state.getBlock() instanceof ElectricalDeviceBlock<?> device
                    && !device.canSelfConnect(level, a, state, second.id(), first.id())) {
                deny(level, player, clickedPos, "quickwire.msg.same");
                return;
            }
        }

        if (isCatenary(level, a) && isCatenary(level, b)) {
            if (Math.sqrt(a.distSqr(b)) > CEEConfigs.server().maxCatenaryLength.get()) {
                deny(level, player, clickedPos, "quickwire.msg.too_long_catenary",
                        CEEConfigs.server().maxCatenaryLength.get());
                return;
            }
            if (!WireCosts.consumeCatenarySpool(player)) {
                deny(level, player, clickedPos, "quickwire.msg.no_catenary_spool");
                return;
            }
            CatenaryBuilder.connect(level, a, b);
        } else {
            String color = stack.getOrDefault(QWComponents.WIRE_COLOR.get(), "");
            WireType wire = WireCosts.dye(wireTypeFor(player), color);
            double distance = Math.sqrt(first.sableSourcePos(level).distSqr(second.sableSourcePos(level)));
            if (distance > wire.getMaxLength()) {
                deny(level, player, clickedPos, "quickwire.msg.too_long", (int) wire.getMaxLength());
                return;
            }
            if (!consumeSpool(player, wire)) {
                deny(level, player, clickedPos, "quickwire.msg.no_spool", Component.translatable(wireName(wire)));
                return;
            }
            data.connect(first, second, wire);
        }

        AllSoundEvents.WRENCH_REMOVE.playOnServer(level, clickedPos);
        info(player, "quickwire.msg.connected");

        // Keep going: the node we just reached becomes the new starting point.
        stack.set(CEEDataComponents.SELECTED_NODE, second);
    }
}
