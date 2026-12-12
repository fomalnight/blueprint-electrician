package com.eequickwire;

import com.eequickwire.net.CatenarySettingsPayload;
import com.eequickwire.server.CatenaryLiner;
import com.simibubi.create.content.trains.track.FakeTrackBlock;
import com.simibubi.create.content.trains.track.ITrackBlock;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The catenary layer: strings holders (and optional support poles) along a Create track.
 * <ul>
 *     <li>right-click a rail - lay a run</li>
 *     <li>sneak + right-click any block - use it as the pole block</li>
 *     <li>right-click air - open the settings panel</li>
 *     <li>remove mode on, right-click a pole - take the column down</li>
 * </ul>
 */
public class CatenaryGunItem extends Item {

    /** Filled in by the client setup; stays a no-op on a dedicated server. */
    public static Consumer<ItemStack> clientSettingsScreen = stack -> {
    };

    public CatenaryGunItem(Properties properties) {
        super(properties);
    }

    public static CatenarySettings settingsOf(ItemStack stack) {
        return stack.getOrDefault(QWComponents.CATENARY_SETTINGS.get(), CatenarySettings.DEFAULT);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            clientSettingsScreen.accept(stack);
        }
        return InteractionResultHolder.success(stack);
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
        CatenarySettings settings = settingsOf(stack);
        boolean track = state.getBlock() instanceof ITrackBlock || state.getBlock() instanceof FakeTrackBlock;

        if (player.isShiftKeyDown()) {
            if (track) {
                if (level.isClientSide) {
                    clientSettingsScreen.accept(stack);
                }
                return InteractionResult.SUCCESS;
            }
            Item picked = state.getBlock().asItem();
            if (picked == net.minecraft.world.item.Items.AIR) {
                return InteractionResult.PASS;
            }
            CatenarySettings next = settings.withPoleBlock(BuiltInRegistries.ITEM.getKey(picked).toString());
            if (level.isClientSide) {
                stack.set(QWComponents.CATENARY_SETTINGS.get(), next);
                PacketDistributor.sendToServer(new CatenarySettingsPayload(next));
                player.displayClientMessage(Component.translatable(
                        "quickwire.msg.pole_picked", picked.getDescription()), true);
            }
            return InteractionResult.SUCCESS;
        }

        if (settings.removeMode()) {
            Item pole = CatenaryLiner.poleItem(settings);
            if (pole != null && state.getBlock() == Block.byItem(pole)) {
                if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
                    int removed = CatenaryLiner.removePole((ServerLevel) level, serverPlayer, pos, pole,
                            QWConfig.consumeMaterials.get());
                    serverPlayer.displayClientMessage(removed > 0
                            ? Component.translatable("quickwire.msg.pole_removed", removed)
                            : Component.translatable("quickwire.msg.pole_none"), true);
                }
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        }

        if (!track) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            CatenaryLiner.Result result = CatenaryLiner.lay(serverPlayer, (ServerLevel) level, pos, settings);
            Component message;
            if (result.placed() > 0) {
                message = Component.translatable(result.outOfWire()
                        ? "quickwire.msg.catenary_lay_out" : "quickwire.msg.catenary_lay", result.placed());
            } else {
                message = Component.translatable(result.outOfWire()
                        ? "quickwire.msg.catenary_lay_nowire" : "quickwire.msg.catenary_lay_none");
            }
            serverPlayer.displayClientMessage(message, true);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        CatenarySettings settings = settingsOf(stack);
        tooltip.add(Component.translatable("item.eequickwire.catenary_gun.desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("quickwire.gun.summary",
                        settings.count(), settings.spacing(), settings.reach())
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("quickwire.gun.values", settings.height(), settings.offset())
                .withStyle(ChatFormatting.DARK_AQUA));
        Item pole = CatenaryLiner.poleItem(settings);
        tooltip.add(Component.translatable("quickwire.gun.pole_line",
                        pole == null ? Component.translatable("quickwire.gun.pole_none") : pole.getDescription())
                .withStyle(ChatFormatting.DARK_AQUA));
        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("quickwire.tooltip.gun.use").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("quickwire.tooltip.gun.pick").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("quickwire.tooltip.gun.settings").withStyle(ChatFormatting.DARK_GRAY));
    }
}
