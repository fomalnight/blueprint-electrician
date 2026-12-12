package com.eequickwire;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class QWConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.IntValue snapRadius;
    public static final ModConfigSpec.IntValue catenarySpan;
    public static final ModConfigSpec.IntValue maxSpans;
    public static final ModConfigSpec.IntValue maxPoleHeight;
    public static final ModConfigSpec.IntValue maxPoleDepth;
    public static final ModConfigSpec.IntValue poleOffset;
    public static final ModConfigSpec.IntValue blueprintRadius;
    public static final ModConfigSpec.BooleanValue ignoreWireLength;
    public static final ModConfigSpec.BooleanValue consumeMaterials;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.comment("How forgiving the node picker is. Bigger values make it easier to click a node.").push("wiring");
        snapRadius = builder
                .comment("Radius (in blocks, around the clicked point) used to look for an electrical node.")
                .defineInRange("snapRadius", 2, 1, 6);
        consumeMaterials = builder
                .comment("Consume wire spools / concrete poles / catenary holders from the player's inventory.",
                        "Creative mode players never consume anything.")
                .define("consumeMaterials", true);
        builder.pop();

        builder.comment("Automatic catenary construction.").push("catenary");
        catenarySpan = builder
                .comment("Preferred distance between two catenary poles when auto-building.")
                .defineInRange("catenarySpan", 8, 4, 64);
        maxSpans = builder
                .comment("Maximum amount of spans a single auto-build may create.")
                .defineInRange("maxSpans", 32, 1, 128);
        maxPoleHeight = builder
                .comment("Highest pole the auto-builder is allowed to build (blocks).")
                .defineInRange("maxPoleHeight", 12, 1, 32);
        maxPoleDepth = builder
                .comment("How far below the catenary the auto-builder searches for solid ground.")
                .defineInRange("maxPoleDepth", 8, 1, 32);
        poleOffset = builder
                .comment("Horizontal distance between a catenary holder and its pole (blocks).")
                .defineInRange("poleOffset", 1, 1, 3);
        builder.pop();

        builder.comment("The 2D grid blueprint.").push("blueprint");
        blueprintRadius = builder
                .comment("How far around the clicked block the blueprint collects nodes (blocks).")
                .defineInRange("radius", 32, 8, 96);
        ignoreWireLength = builder
                .comment("Let the blueprint connect nodes further apart than the wire type allows.",
                        "Only affects the blueprint, the wire stringer still respects the limit.")
                .define("ignoreWireLength", false);
        builder.pop();

        SPEC = builder.build();
    }

    private QWConfig() {
    }
}
