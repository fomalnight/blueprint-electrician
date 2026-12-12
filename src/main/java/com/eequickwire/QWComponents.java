package com.eequickwire;

import com.eequickwire.CatenarySettings;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class QWComponents {

    public static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, QuickWire.MODID);

    /** Last radius the player picked in the blueprint, so it survives closing the screen. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> BLUEPRINT_RADIUS =
            COMPONENTS.registerComponentType("blueprint_radius", builder -> builder
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT));

    /** Last wire type picked in the blueprint. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> BLUEPRINT_WIRE =
            COMPONENTS.registerComponentType("blueprint_wire", builder -> builder
                    .persistent(Codec.STRING)
                    .networkSynchronized(ByteBufCodecs.STRING_UTF8));

    /** Dye colour picked on the wire stringer; empty means the plain wire. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> WIRE_COLOR =
            COMPONENTS.registerComponentType("wire_color", builder -> builder
                    .persistent(Codec.STRING)
                    .networkSynchronized(ByteBufCodecs.STRING_UTF8));

    /** Dye colour picked for new wires in the blueprint; empty means the plain wire. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> BLUEPRINT_COLOR =
            COMPONENTS.registerComponentType("blueprint_color", builder -> builder
                    .persistent(Codec.STRING)
                    .networkSynchronized(ByteBufCodecs.STRING_UTF8));

    /** Layout picked in the blueprint ("rings" or "chip"), so reopening keeps it. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> BLUEPRINT_LAYOUT =
            COMPONENTS.registerComponentType("blueprint_layout", builder -> builder
                    .persistent(Codec.STRING)
                    .networkSynchronized(ByteBufCodecs.STRING_UTF8));

    /** Pin offsets dragged inside the chip packages of the blueprint. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> BLUEPRINT_PINS =
            COMPONENTS.registerComponentType("blueprint_pins", builder -> builder
                    .persistent(Codec.STRING)
                    .networkSynchronized(ByteBufCodecs.STRING_UTF8));

    /** Spacing / count / height / offset of the catenary layer, tuned in its radial menu. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CatenarySettings>> CATENARY_SETTINGS =
            COMPONENTS.registerComponentType("catenary_settings", builder -> builder
                    .persistent(CatenarySettings.CODEC)
                    .networkSynchronized(CatenarySettings.STREAM_CODEC));

    private QWComponents() {
    }
}
