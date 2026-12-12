package com.eequickwire;

import com.eequickwire.net.QWNetwork;
import com.eequickwire.server.CatenaryData;
import com.george_vi.electroenergetics.CEECreativeTab;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

/**
 * Create Electro Energetics: Quick Wire
 * <p>
 * A small addon that adds two tools which make running wires and catenary lines much faster:
 * <ul>
 *     <li>Wire Stringer - chain wiring: click node, click node, click node ... every click extends the line.</li>
 *     <li>Catenary Stringer - click two catenary holders and every pole in between is placed and strung automatically.</li>
 * </ul>
 */
@Mod(QuickWire.MODID)
public class QuickWire {
    public static final String MODID = "eequickwire";

    public QuickWire(IEventBus modBus, ModContainer container) {
        QWItems.ITEMS.register(modBus);
        QWComponents.COMPONENTS.register(modBus);
        modBus.addListener(QWNetwork::register);
        container.registerConfig(ModConfig.Type.SERVER, QWConfig.SPEC);
        modBus.addListener(QuickWire::addToCreativeTab);
        NeoForge.EVENT_BUS.addListener(QuickWire::onLevelLoad);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    /**
     * Repairs catenary save data of worlds that were written before the duplicate-link guard
     * existed, so they stop crashing during autosave.
     */
    private static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) {
            CatenaryData.repair(level);
        }
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        try {
            if (event.getTabKey().equals(CEECreativeTab.CREATIVE_TAB.getKey())) {
                event.accept(QWItems.WIRE_STRINGER.get());
                event.accept(QWItems.GRID_BLUEPRINT.get());
                event.accept(QWItems.CATENARY_GUN.get());
            }
        } catch (Throwable ignored) {
            // Electro Energetics' tab is unavailable - items can still be obtained another way.
        }
    }
}
