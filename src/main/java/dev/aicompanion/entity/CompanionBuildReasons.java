package dev.aicompanion.entity;

import java.util.List;
import java.util.Map;

/**
 * The reason codes of {@link CompanionBuildDiagnostics} and the exact lines they print, in one place. The loop picks
 * the first reason in its own order; the formatters stay pure so a GameTest can check every code and the limits of
 * the searches without a building.
 */
final class CompanionBuildReasons {
    static final String NO_MATERIAL = "no_material";
    static final String CANNOT_GET = "(cannot_get)";
    static final String HELD_BY_GATE = "held_by_gate";
    static final String HELD_BY_DOOR = "held_by_door";
    static final String OCCUPIED = "occupied";
    static final String OCCUPIED_ABOVE = "above_an_occupied_cell";
    static final String NOT_FREE = "not_free";
    static final String UNSUPPORTED = "unsupported";
    static final String PLACEABLE_NOW = "placeable_now";
    static final String NO_STAND_CELL = "no_stand_cell";
    static final String ROUTE_OK = "route_ok";
    static final String ROUTE = "route_";
    static final String SCAFFOLD_LIMIT = "scaffold_limit";
    static final String COLUMN_UNCHECKED = "column_unchecked";
    static final String COLUMN_NONE = "column_none";
    static final String COLUMN_AVAILABLE = "column_available";
    static final String FOOT_ROUTE = "foot_route_";
    static final String ROUTE_FOUND = "ok", ROUTE_PARTIAL = "partial", ROUTE_NONE = "none", ROUTE_BUSY = "busy", ROUTE_UNCHECKED = "unchecked";
    static final int GROUND_UNLOADED = 0, GROUND_TAKEN = 1, GROUND_BLOCKED = 2, GROUND_BODY = 3, GROUND_NOT_VISIBLE = 4, GROUND_READY = 5;

    private CompanionBuildReasons() { }

    /** A bounded number of checks: {@link #take()} is true for the first {@code limit} calls only. */
    static final class Budget {
        private final int limit;
        private int used;

        Budget(int limit) { this.limit = limit; }

        boolean take() { return used++ < limit; }

        int used() { return used; }
    }

    /** The first {@code limit} items of a list, as the event keeps only that many steps or queued cells. */
    static <T> List<T> upTo(List<T> items, int limit) {
        return items.subList(0, Math.min(limit, items.size()));
    }

    static String noMaterial(boolean cannotGet) {
        return NO_MATERIAL + (cannotGet ? CANNOT_GET : "");
    }

    static String heldByGate(int gate) {
        return HELD_BY_GATE + "(gate=" + gate + ")";
    }

    static String heldByDoor() { return HELD_BY_DOOR; }

    static String occupied(String who) {
        return OCCUPIED + "(" + (who == null ? OCCUPIED_ABOVE : who) + ")";
    }

    static String notFree(String cells) { return NOT_FREE + "(" + cells + ")"; }

    static String unsupported() { return UNSUPPORTED; }

    static String placeableNow() { return PLACEABLE_NOW; }

    static String noStandCell(Map<String, Integer> rejected) {
        return NO_STAND_CELL + "(rejected=" + rejected + ")";
    }

    static String routeOk(int feet) { return ROUTE_OK + "(feet=" + feet + ")"; }

    static String route(String route, int feet) { return ROUTE + route + "(feet=" + feet + ")"; }

    static boolean routeIsOk(String route) { return ROUTE_FOUND.equals(route); }

    static String withScaffoldLimit(String head) { return head + " " + SCAFFOLD_LIMIT; }

    static String withColumnUnchecked(String head) { return head + " " + COLUMN_UNCHECKED; }

    /** The column search's verdict: a helping cell, a missing foot route or none at all, with the counts and the best cells. */
    static String column(String head, Map<String, Integer> counts, List<String> best) {
        StringBuilder out = new StringBuilder(head).append("(counts=").append(counts).append(" best=[");
        for (String row : best) out.append(row).append("; ");
        return out.toString().stripTrailing() + "])";
    }

    static String columnAvailable() { return COLUMN_AVAILABLE; }

    static String columnNone() { return COLUMN_NONE; }

    static String columnNoneFoot(String footRoute) { return COLUMN_NONE + "(" + FOOT_ROUTE + footRoute + ")"; }
}
