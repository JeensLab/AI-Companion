package dev.aicompanion;

import dev.aicompanion.entity.CompanionBuildPlans;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Building preview, construction site and pen settings. Defined on the single specification builder. */
public final class BuildConfig {
    private static final ModConfigSpec.Builder BUILDER = SettingsSpec.BUILDER;

    public static final ModConfigSpec.BooleanValue BUILD_LIVE_PREVIEW = BUILDER
            .comment("Show the building preview as soon as the catalogue opens.")
            .translation("config.aicompanion.build_live_preview")
            .define("buildLivePreview", true);

    public static final ModConfigSpec.IntValue BUILD_PREVIEW_TRANSPARENCY = BUILDER
            .comment("Building preview transparency while choosing a location, in percent.")
            .translation("config.aicompanion.build_preview_transparency")
            .defineInRange("buildPreviewTransparency", 50, 0, 90);

    public static final ModConfigSpec.BooleanValue BUILD_FOUNDATION = BUILDER
            .comment("Allow preparing foundations from the construction menu.")
            .translation("config.aicompanion.build_foundation")
            .define("buildFoundation", true);

    public static final ModConfigSpec.BooleanValue BUILD_SHOW_BOARD = BUILDER
            .comment("Show and interact with construction boards and plans at confirmed sites.")
            .translation("config.aicompanion.build_show_board")
            .define("buildShowBoard", true);

    public static final ModConfigSpec.IntValue BUILD_GHOST_TRANSPARENCY = BUILDER
            .comment("Transparency of unfinished blocks after confirming a site, in percent.")
            .translation("config.aicompanion.build_ghost_transparency")
            .defineInRange("buildGhostTransparency", 68, 0, 90);

    public static final ModConfigSpec.BooleanValue BUILD_SITE_CHEST = BUILDER
            .comment("Use the construction chest and nearby chests for supplies.")
            .translation("config.aicompanion.build_site_chest")
            .define("buildSiteChest", true);

    public static final ModConfigSpec.IntValue BUILD_CHEST_RADIUS = BUILDER
            .comment("Search loaded chests within this many blocks of the construction site centre.")
            .translation("config.aicompanion.build_chest_radius")
            .defineInRange("buildChestRadius", CompanionBuildPlans.DEFAULT_CHEST_RADIUS,
                    CompanionBuildPlans.MIN_CHEST_RADIUS, CompanionBuildPlans.MAX_CHEST_RADIUS);

    public static final ModConfigSpec.BooleanValue BUILD_MAKE_GLASS = BUILDER
            .comment("Glaze windows: dig sand, smelt it and craft panes when a building needs glass and none is carried.")
            .translation("config.aicompanion.build_make_glass")
            .define("buildMakeGlass", true);

    public static final ModConfigSpec.BooleanValue BUILD_PLAYER_BLOCKS = BUILDER
            .comment("Accept the owner's blocks in confirmed blueprints even when the material differs.")
            .translation("config.aicompanion.build_player_blocks")
            .define("buildPlayerBlocks", true);

    public static final ModConfigSpec.BooleanValue PEN_COMFORT = BUILDER
            .comment("Building a pen he also sinks a water source into its floor, puts a torch or lantern in when it is dark and clears flowers and bushes off the ring where there is no clean site. Off: fences and gate only.")
            .translation("config.aicompanion.pen_comfort")
            .define("penComfort", true);

    public static final ModConfigSpec.BooleanValue PEN_HERDING = BUILDER
            .comment("Animals outside a pen of his are led in with their food in his hand; the food is not spent. Off: a pen is only put up round the animals where they stand.")
            .translation("config.aicompanion.pen_herding")
            .define("penHerding", true);

    private BuildConfig() {}
}
