package dev.aicompanion.client;

import java.util.EnumSet;
import java.util.Set;

/**
 * The player's switches for the abilities list: one value the answer takes instead of a ladder of booleans. Every switch
 * is on by default; {@link #with} gives a changed copy and never mutates the shared {@link #DEFAULT}.
 */
public record AbilitySettings(Set<Switch> off) {
    /** The switch behind one ability. */
    public enum Switch {
        CAVE_EXIT, SAMPLE_ORDER, BREAK_TARGET, DEATH_PLACES, HORSE, BOAT_CROSSING, ACTIVITY_OFFERS, ROOM_ENTRY,
        PLAYER_BLOCKS, SITE_CHEST, FOUNDATION, CHOP_HELP, BUILD_WAY, IRON_DOORS, CAMERA, DANGER_SENSE,
        DREAMS, FINDS_BUILDINGS, LEADS_TO_BUILDINGS, SWORD_AT_DRAGON, CRYSTAL_CAGES, CRYSTALS_BY_HAND
    }

    public static final AbilitySettings DEFAULT = new AbilitySettings(Set.of());

    public AbilitySettings { off = Set.copyOf(off); }

    /** The same settings with this switch on or off. */
    public AbilitySettings with(Switch which, boolean on) {
        EnumSet<Switch> next = off.isEmpty() ? EnumSet.noneOf(Switch.class) : EnumSet.copyOf(off);
        if (on) next.remove(which); else next.add(which);
        return new AbilitySettings(next);
    }

    public boolean enabled(Switch which) { return !off.contains(which); }
}
