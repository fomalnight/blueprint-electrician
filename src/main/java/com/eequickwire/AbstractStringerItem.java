package com.eequickwire;

import com.george_vi.electroenergetics.CEEBlocks;
import com.george_vi.electroenergetics.config.CEEConfigs;
import com.george_vi.electroenergetics.CEEDataComponents;
import com.george_vi.electroenergetics.CEEItems;
import com.george_vi.electroenergetics.CEEWireTypes;
import com.george_vi.electroenergetics.content.railway_electrification.catenary.CatenaryHolderBlock;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.simulation.WireType;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import com.simibubi.create.AllSoundEvents;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Shared behaviour for the two stringer tools: click a node to remember it, click a second node to act.
 */
public abstract class AbstractStringerItem extends Item {
    protected static final float CLIENT_SNAP_RADIUS = 2.0F;

    protected AbstractStringerItem(Properties properties) {
        super(properties);
    }

    /**
     * Sneak + right-click in the air never reaches {@link #useOn}, so cancelling is handled here too.
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) {
            return InteractionResultHolder.pass(stack);
        }
        if (stack.has(CEEDataComponents.SELECTED_NODE)) {
            if (!level.isClientSide) {
                stack.remove(CEEDataComponents.SELECTED_NODE);
                player.displayClientMessage(
                        Component.translatable("quickwire.msg.cancelled").withStyle(ChatFormatting.YELLOW), true);
            }
            return InteractionResultHolder.success(stack);
        }
        // Nothing selected: sneak + right-click is the settings gesture instead.
        if (level.isClientSide) {
            openSettings(player, stack);
        }
        return InteractionResultHolder.success(stack);
    }

    /** Called on the client when the player sneak-right-clicks with nothing selected. */
    protected void openSettings(Player player, ItemStack stack) {
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return stack.has(CEEDataComponents.SELECTED_NODE);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }

        BlockPos pos = context.getClickedPos();
        BlockState state = level.getBlockState(pos);
        ItemStack stack = context.getItemInHand();

        if (!(state.getBlock() instanceof ElectricalDeviceBlock<?>)) {
            return InteractionResult.PASS;
        }

        if (player.isShiftKeyDown()) {
            if (!level.isClientSide && stack.has(CEEDataComponents.SELECTED_NODE)) {
                stack.remove(CEEDataComponents.SELECTED_NODE);
                player.displayClientMessage(
                        Component.translatable("quickwire.msg.cancelled").withStyle(ChatFormatting.YELLOW), true);
            }
            return InteractionResult.SUCCESS;
        }

        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }

        float radius = QWConfig.snapRadius.get();
        InWorldNode hovered = InWorldNode.closestNode(level, context.getClickLocation(), radius);
        if (hovered == null) {
            hovered = InWorldNode.closestNode(level, pos, state, radius, context.getClickLocation());
        }
        if (hovered == null) {
            deny(level, player, pos, "quickwire.msg.no_node");
            return InteractionResult.SUCCESS;
        }

        InWorldNode selected = stack.get(CEEDataComponents.SELECTED_NODE);
        if (selected == null) {
            if (!onFirstClick((ServerLevel) level, player, stack, hovered)) {
                return InteractionResult.SUCCESS;
            }
            stack.set(CEEDataComponents.SELECTED_NODE, hovered);
            AllSoundEvents.WRENCH_ROTATE.playOnServer(level, pos);
            player.displayClientMessage(
                    Component.translatable("quickwire.msg.selected", posText(hovered.sourcePos()))
                            .withStyle(ChatFormatting.AQUA), true);
        } else {
            onSecondClick((ServerLevel) level, player, stack, selected, hovered, pos);
        }
        return InteractionResult.SUCCESS;
    }

    /** Called when the first node of a connection is picked. Return false to refuse the selection. */
    protected boolean onFirstClick(ServerLevel level, Player player, ItemStack stack, InWorldNode node) {
        return true;
    }

    protected abstract void onSecondClick(ServerLevel level, Player player, ItemStack stack,
                                          InWorldNode first, InWorldNode second, BlockPos clickedPos);

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    protected static boolean isCatenary(Level level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof CatenaryHolderBlock;
    }

    protected static void ensureNodes(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ElectricalDeviceBlock<?> device) {
            device.ensureNodesExist(level, pos, state);
        }
    }

    /** Wire type selected by the spool in the off hand or the inventory, copper by default. */
    protected static WireType wireTypeFor(Player player) {
        return WireCosts.wireTypeFor(player);
    }

    protected static String wireName(WireType wire) {
        return wire.getSpooledItem().getDescriptionId();
    }

    protected static boolean consumeSpool(Player player, WireType wire) {
        return WireCosts.consumeSpool(player, wire);
    }


    protected static Component posText(BlockPos pos) {
        return Component.literal("[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "]");
    }

    protected static void deny(Level level, Player player, BlockPos pos, String key, Object... args) {
        AllSoundEvents.DENY.playOnServer(level, pos);
        player.displayClientMessage(Component.translatable(key, args).withStyle(ChatFormatting.RED), true);
    }

    protected static void info(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable(key, args).withStyle(ChatFormatting.GREEN), true);
    }

    protected static void warn(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable(key, args).withStyle(ChatFormatting.YELLOW), true);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(descriptionKey() + ".desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("quickwire.tooltip.click1").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("quickwire.tooltip.click2").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("quickwire.tooltip.cancel").withStyle(ChatFormatting.DARK_GRAY));
        addExtraTooltip(tooltip);
        if (stack.has(CEEDataComponents.SELECTED_NODE)) {
            InWorldNode node = stack.get(CEEDataComponents.SELECTED_NODE);
            if (node != null) {
                tooltip.add(Component.translatable("quickwire.tooltip.selected", posText(node.sourcePos()))
                        .withStyle(ChatFormatting.AQUA));
            }
        }
    }

    protected abstract String descriptionKey();

    /** Extra tooltip lines for subclasses. */
    protected void addExtraTooltip(List<Component> tooltip) {
    }

    protected static String holderItemName() {
        return CEEBlocks.CATENARY_HOLDER.asItem().getDescriptionId();
    }

    protected static InfrastructureSavedData data(ServerLevel level) {
        return InfrastructureSavedData.load(level);
    }
}
