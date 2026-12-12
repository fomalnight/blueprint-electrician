package com.eequickwire;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

/**
 * Per-item settings of the catenary layer: where the holders go and, optionally, which block is
 * used for the support poles underneath them.
 */
public record CatenarySettings(int spacing, int count, int height, int offset, int poleOffset,
                               boolean poleOn, String poleBlock, boolean removeMode) {

    public static final int MIN_SPACING = 2;
    public static final int MAX_SPACING = 32;
    public static final int MIN_COUNT = 1;
    public static final int MAX_COUNT = 64;
    public static final int MIN_HEIGHT = 1;
    public static final int MAX_HEIGHT = 15;
    public static final int MIN_OFFSET = -2;
    public static final int MAX_OFFSET = 2;
    public static final int MIN_POLE_OFFSET = -5;
    public static final int MAX_POLE_OFFSET = 5;

    public static final CatenarySettings DEFAULT =
            new CatenarySettings(8, 8, 2, 0, 3, true, "", false);

    public static final Codec<CatenarySettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("spacing", 8).forGetter(CatenarySettings::spacing),
            Codec.INT.optionalFieldOf("count", 8).forGetter(CatenarySettings::count),
            Codec.INT.optionalFieldOf("height", 2).forGetter(CatenarySettings::height),
            Codec.INT.optionalFieldOf("offset", 0).forGetter(CatenarySettings::offset),
            Codec.INT.optionalFieldOf("pole_offset", 3).forGetter(CatenarySettings::poleOffset),
            Codec.BOOL.optionalFieldOf("pole_on", true).forGetter(CatenarySettings::poleOn),
            Codec.STRING.optionalFieldOf("pole_block", "").forGetter(CatenarySettings::poleBlock),
            Codec.BOOL.optionalFieldOf("remove_mode", false).forGetter(CatenarySettings::removeMode)
    ).apply(instance, CatenarySettings::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, CatenarySettings> STREAM_CODEC =
            StreamCodec.of((buf, value) -> {
                buf.writeVarInt(value.spacing);
                buf.writeVarInt(value.count);
                buf.writeVarInt(value.height);
                buf.writeVarInt(value.offset);
                buf.writeVarInt(value.poleOffset);
                buf.writeBoolean(value.poleOn);
                buf.writeUtf(value.poleBlock, 128);
                buf.writeBoolean(value.removeMode);
            }, buf -> new CatenarySettings(
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readBoolean(), buf.readUtf(128), buf.readBoolean()));

    public CatenarySettings {
        spacing = Mth.clamp(spacing, MIN_SPACING, MAX_SPACING);
        count = Mth.clamp(count, MIN_COUNT, MAX_COUNT);
        height = Mth.clamp(height, MIN_HEIGHT, MAX_HEIGHT);
        offset = Mth.clamp(offset, MIN_OFFSET, MAX_OFFSET);
        poleOffset = Mth.clamp(poleOffset, MIN_POLE_OFFSET, MAX_POLE_OFFSET);
    }

    public CatenarySettings withSpacing(int value) {
        return new CatenarySettings(value, count, height, offset, poleOffset, poleOn, poleBlock, removeMode);
    }

    public CatenarySettings withCount(int value) {
        return new CatenarySettings(spacing, value, height, offset, poleOffset, poleOn, poleBlock, removeMode);
    }

    public CatenarySettings withHeight(int value) {
        return new CatenarySettings(spacing, count, value, offset, poleOffset, poleOn, poleBlock, removeMode);
    }

    public CatenarySettings withOffset(int value) {
        return new CatenarySettings(spacing, count, height, value, poleOffset, poleOn, poleBlock, removeMode);
    }

    public CatenarySettings withPoleOn(boolean value) {
        return new CatenarySettings(spacing, count, height, offset, poleOffset, value, poleBlock, removeMode);
    }

    public CatenarySettings withPoleBlock(String value) {
        return new CatenarySettings(spacing, count, height, offset, poleOffset, poleOn, value, removeMode);
    }

    public CatenarySettings withPoleOffset(int value) {
        return new CatenarySettings(spacing, count, height, offset, value, poleOn, poleBlock, removeMode);
    }

    public CatenarySettings withRemoveMode(boolean value) {
        return new CatenarySettings(spacing, count, height, offset, poleOffset, poleOn, poleBlock, value);
    }

    /** How much track a single right-click covers. */
    public int reach() {
        return count * spacing;
    }
}
