package com.eequickwire.net;

import com.eequickwire.QuickWire;
import com.eequickwire.server.BlueprintService;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.Consumer;

public final class QWNetwork {

    /** Set by the client during setup; stays a no-op on a dedicated server. */
    public static Consumer<BlueprintSnapshot> clientSnapshotHandler = snapshot -> {
    };

    private QWNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");

        registrar.playToClient(BlueprintSnapshot.TYPE, BlueprintSnapshot.CODEC, (payload, context) ->
                context.enqueueWork(() -> clientSnapshotHandler.accept(payload)));

        registrar.playToServer(CatenarySettingsPayload.TYPE, CatenarySettingsPayload.CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) {
                        var main = player.getMainHandItem();
                        if (main.getItem() instanceof com.eequickwire.CatenaryGunItem) {
                            main.set(com.eequickwire.QWComponents.CATENARY_SETTINGS.get(), payload.settings());
                        }
                        var off = player.getOffhandItem();
                        if (off.getItem() instanceof com.eequickwire.CatenaryGunItem) {
                            off.set(com.eequickwire.QWComponents.CATENARY_SETTINGS.get(), payload.settings());
                        }
                    }
                }));

        registrar.playToServer(WireColorPayload.TYPE, WireColorPayload.CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) {
                        var main = player.getMainHandItem();
                        if (main.getItem() instanceof com.eequickwire.WireStringerItem) {
                            main.set(com.eequickwire.QWComponents.WIRE_COLOR.get(), payload.color());
                        }
                        var off = player.getOffhandItem();
                        if (off.getItem() instanceof com.eequickwire.WireStringerItem) {
                            off.set(com.eequickwire.QWComponents.WIRE_COLOR.get(), payload.color());
                        }
                    }
                }));

        registrar.playToServer(BlueprintPins.TYPE, BlueprintPins.CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) {
                        BlueprintService.rememberPins(player, payload.data());
                    }
                }));

        registrar.playToServer(BlueprintPrefs.TYPE, BlueprintPrefs.CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) {
                        BlueprintService.rememberWire(player, payload.wireId());
                        BlueprintService.rememberColor(player, payload.color());
                        BlueprintService.rememberLayout(player, payload.layout());
                    }
                }));

        registrar.playToServer(BlueprintRequest.TYPE, BlueprintRequest.CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) {
                        BlueprintService.request(player, payload);
                    }
                }));

        registrar.playToServer(BlueprintApply.TYPE, BlueprintApply.CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) {
                        BlueprintService.apply(player, payload);
                    }
                }));
    }
}
