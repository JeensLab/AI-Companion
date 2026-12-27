package dev.aicompanion.entity;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Where the player stood when he asked for an order that works around him («разложи сундуки»), and in which dimension. An order can wait in
 * the queue for minutes behind a long job, and by then the player is elsewhere: the order is done where it was asked. It travels to the server in
 * the item field of the step as text, set by the plan port only; a point of another dimension than the companion's is ignored.
 * {@code tick}: the game time the request was made at, or -1 when not taken (a held attack order counts its five seconds from it, CompanionDanger.holds).
 */
public record CompanionAskedPoint(String dimension, double x, double y, double z, long tick) {
    private static final String PREFIX = "asked:";
    /** Two requests for a sorting from points farther apart than this are two requests (the sorting reaches six blocks around its point). */
    public static final double SAME_PLACE = 6;

    public CompanionAskedPoint(String dimension, double x, double y, double z) { this(dimension, x, y, z, -1); }

    public static CompanionAskedPoint of(ResourceKey<Level> dimension, Vec3 at) { return of(dimension, at, -1); }

    public static CompanionAskedPoint of(ResourceKey<Level> dimension, Vec3 at, long tick) {
        return new CompanionAskedPoint(dimension.location().toString(), at.x, at.y, at.z, tick);
    }

    public String encode() { return PREFIX + x + "," + y + "," + z + "@" + dimension; }

    /** The point of a step's item text, or null when it is none (an ordinary step has an empty item). */
    public static CompanionAskedPoint parse(String item) {
        if (item == null || !item.startsWith(PREFIX)) return null;
        int at = item.indexOf('@');
        if (at < 0) return null;
        String[] parts = item.substring(PREFIX.length(), at).split(",");
        if (parts.length != 3) return null;
        try {
            return new CompanionAskedPoint(item.substring(at + 1), Double.parseDouble(parts[0]), Double.parseDouble(parts[1]), Double.parseDouble(parts[2]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Whether the two points are at different places: another dimension, or farther apart than {@link #SAME_PLACE}. */
    public boolean elsewhere(CompanionAskedPoint other) {
        return !dimension.equals(other.dimension) || new Vec3(x, y, z).distanceToSqr(other.x, other.y, other.z) > SAME_PLACE * SAME_PLACE;
    }

    /** The point as a position in this level, or null when it was asked in another dimension. */
    public Vec3 in(ServerLevel level) {
        return level.dimension().location().toString().equals(dimension) ? new Vec3(x, y, z) : null;
    }
}
