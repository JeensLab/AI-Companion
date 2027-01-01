package dev.aicompanion.entity;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** The everyday names of the game's dimensions as the player reads them in the settings. */
public final class CompanionWorldNames {
    private CompanionWorldNames() { }

    /** The everyday name of a dimension as the player reads it in the settings: the three known ones, or the path of any other. */
    public static String worldName(ResourceKey<Level> dimension) {
        if (dimension.equals(Level.OVERWORLD)) return "world";
        if (dimension.equals(Level.NETHER)) return "nether";
        if (dimension.equals(Level.END)) return "end";
        return dimension.location().getPath();
    }
}
