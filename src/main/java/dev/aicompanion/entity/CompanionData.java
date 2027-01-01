package dev.aicompanion.entity;

/** The keys of the mod's saved data shared by several classes: the companion's last chunk and dimension, and the gift mark on an item. */
public final class CompanionData {
    /** The chunk the companion was last seen in, saved with the player. */
    public static final String LAST_CHUNK = "aicompanion:last_chunk";
    /** The dimension of {@link #LAST_CHUNK}, saved with the player. */
    public static final String LAST_DIMENSION = "aicompanion:last_dimension";
    /** An item handed to the player: no pickup takes it back. */
    public static final String GIFT = "aicompanion:gift";

    private CompanionData() { }
}
