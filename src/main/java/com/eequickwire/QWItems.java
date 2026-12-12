package com.eequickwire;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class QWItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(QuickWire.MODID);

    public static final DeferredItem<WireStringerItem> WIRE_STRINGER = ITEMS.registerItem(
            "wire_stringer",
            WireStringerItem::new,
            new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)
    );

    public static final DeferredItem<BlueprintItem> GRID_BLUEPRINT = ITEMS.registerItem(
            "grid_blueprint",
            BlueprintItem::new,
            new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)
    );

    public static final DeferredItem<CatenaryGunItem> CATENARY_GUN = ITEMS.registerItem(
            "catenary_gun",
            CatenaryGunItem::new,
            new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)
    );

    private QWItems() {
    }
}
