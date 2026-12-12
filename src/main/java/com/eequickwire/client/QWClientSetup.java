package com.eequickwire.client;

import com.eequickwire.CatenaryGunItem;
import com.eequickwire.WireStringerItem;
import com.eequickwire.QuickWire;
import com.eequickwire.net.QWNetwork;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = QuickWire.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class QWClientSetup {

    private QWClientSetup() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        QWNetwork.clientSnapshotHandler = BlueprintScreen::open;
        CatenaryGunItem.clientSettingsScreen = stack -> Minecraft.getInstance().setScreen(new CatenaryGunScreen(stack));
        WireStringerItem.clientSettingsScreen = stack -> Minecraft.getInstance().setScreen(new WireDyeScreen(stack));
    }
}
