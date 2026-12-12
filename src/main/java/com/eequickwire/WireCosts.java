package com.eequickwire;

import com.george_vi.electroenergetics.CEERegistries;
import com.george_vi.electroenergetics.CEETags;
import com.george_vi.electroenergetics.config.CEEConfigs;
import com.george_vi.electroenergetics.CEEItems;
import com.george_vi.electroenergetics.CEEWireTypes;
import com.george_vi.electroenergetics.simulation.WireType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Wire type selection and material costs, shared by the tools and the blueprint.
 */
public final class WireCosts {

    /** Every wire spool in the base mod is crafted from one empty spool plus four wires. */
    public static final int WIRES_PER_SPOOL = 4;

    private WireCosts() {
    }

    /** True when the base mod allows this wire type to be dyed at all. */
    public static boolean isDyeable(WireType wire) {
        return wire instanceof WireType.Dyeable;
    }

    /**
     * Applies a dye colour. Only the insulated families register dyed variants, so everything else
     * silently keeps its normal look instead of pretending to change.
     */
    public static WireType dye(WireType wire, String colorName) {
        if (wire == null || colorName == null || colorName.isEmpty()) {
            return wire;
        }
        if (!(wire instanceof WireType.Dyeable dyeable)) {
            return wire;
        }
        DyeColor color = DyeColor.byName(colorName, null);
        if (color == null) {
            return wire;
        }
        try {
            WireType dyed = dyeable.getDyed(color);
            return dyed == null ? wire : dyed;
        } catch (Throwable ignored) {
            return wire;
        }
    }

    /** Vanilla dye item for a colour, shared by the wire picker and the blueprint palette. */
    public static Item dyeItem(DyeColor color) {
        ResourceLocation id = ResourceLocation.withDefaultNamespace(color.getSerializedName() + "_dye");
        Item item = BuiltInRegistries.ITEM.get(id);
        return item == null || item == Items.AIR ? Items.WHITE_DYE : item;
    }

    /** Localised name of a dye colour; the vanilla string is English-only. */
    public static Component colorLabel(String id) {
        DyeColor color = DyeColor.byName(id == null ? "" : id, null);
        if (color == null) {
            return Component.empty();
        }
        return Component.translatable("quickwire.color." + color.getSerializedName());
    }

    /** Display name of a dye colour, or empty when the id is unknown. */
    public static String colorName(String colorName) {
        return colorLabel(colorName).getString();
    }

    /**
     * Wire type picked by the spool the player is carrying: the off hand wins, then the first
     * spool found in the inventory. Every registered wire type is supported, not just copper and
     * insulated - otherwise the tool would eat an electrum spool and still place copper.
     */
    public static WireType wireTypeFor(Player player) {
        WireType held = typeOfSpool(player.getOffhandItem());
        if (held != null) {
            return held;
        }
        for (ItemStack stack : player.getInventory().items) {
            WireType type = typeOfSpool(stack);
            if (type != null) {
                return type;
            }
        }
        return CEEWireTypes.COPPER.get();
    }

    /** Maps a spool stack back to its wire type. Registry order keeps dyed variants last. */
    private static WireType typeOfSpool(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        for (WireType type : CEERegistries.WIRE_TYPE) {
            if (type.isDecorative()) {
                continue;
            }
            Item spool;
            try {
                spool = type.getSpooledItem();
            } catch (Throwable ignored) {
                continue;
            }
            if (spool != null && spool != Items.AIR && stack.is(spool)) {
                return type;
            }
        }
        return null;
    }

    public static boolean consumeSpool(Player player, WireType wire) {
        if (player.isCreative() || !QWConfig.consumeMaterials.get()) {
            return true;
        }
        Item spool = wire.getSpooledItem();
        if (spool == Items.AIR) {
            return true;
        }
        if (!takeOne(player, spool)) {
            return false;
        }
        if (!CEEConfigs.server().alternateWirePlacement.get()) {
            player.getInventory().placeItemBackInInventory(CEEItems.EMPTY_SPOOL.asStack());
        }
        return true;
    }

    /**
     * Catenary spans cost one wire spool, exactly like the base mod's spool placement.
     * Copper is preferred so an expensive spool is never eaten for a catenary span by accident.
     */
    public static boolean consumeCatenarySpool(Player player) {
        if (player.isCreative() || !QWConfig.consumeMaterials.get()) {
            return true;
        }
        boolean taken = takeOne(player, CEEItems.COPPER_WIRE_SPOOL.get()) || takeAnySpool(player);
        if (!taken) {
            return false;
        }
        if (!CEEConfigs.server().alternateWirePlacement.get()) {
            player.getInventory().placeItemBackInInventory(CEEItems.EMPTY_SPOOL.asStack());
        }
        return true;
    }

    /**
     * Removing a wire gives back a full spool worth of bare wire (4), because that is exactly what
     * a spool holds - the empty spool itself already came back when the wire was placed.
     */
    public static void giveWire(Player player, WireType wire) {
        if (player.isCreative() || wire == null) {
            return;
        }
        Item drop;
        try {
            drop = wire.getDrops();
        } catch (Throwable ignored) {
            return;
        }
        if (drop == null || drop == Items.AIR) {
            return;
        }
        player.getInventory().placeItemBackInInventory(new ItemStack(drop, WIRES_PER_SPOOL));
    }

    private static boolean takeAnySpool(Player player) {
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(CEETags.WIRE_SPOOLS)) {
                stack.shrink(1);
                return true;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.is(CEETags.WIRE_SPOOLS)) {
                stack.shrink(1);
                return true;
            }
        }
        return false;
    }

    public static int count(Player player, Item item) {
        int found = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(item)) {
                found += stack.getCount();
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.is(item)) {
                found += stack.getCount();
            }
        }
        return found;
    }

    public static void take(Player player, Item item, int amount) {
        int remaining = amount;
        for (ItemStack stack : player.getInventory().items) {
            if (remaining <= 0) {
                break;
            }
            if (stack.is(item)) {
                int taken = Math.min(remaining, stack.getCount());
                stack.shrink(taken);
                remaining -= taken;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (remaining <= 0) {
                break;
            }
            if (stack.is(item)) {
                int taken = Math.min(remaining, stack.getCount());
                stack.shrink(taken);
                remaining -= taken;
            }
        }
    }

    private static boolean takeOne(Player player, Item item) {
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(item)) {
                stack.shrink(1);
                return true;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.is(item)) {
                stack.shrink(1);
                return true;
            }
        }
        return false;
    }
}
