package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A trip after iron alone ({@link CompanionExpeditionOre#IRON_ONLY}) works at iron's level, not at the diamonds' (live run 26.12: four trips
 * at -58 and not one iron): the stairs stop there, or a mine that already goes deeper is left at its step of that height and tunnelled there.
 */
final class CompanionExpeditionIron {
    /** So far below iron's level iron is scarce: a mine whose very entrance lies there is left for one from above. */
    private static final int TOO_DEEP = 16;

    private CompanionExpeditionIron() { }

    private static boolean trip(CompanionWork w) { return w.requestedItem.startsWith(CompanionExpeditionOre.IRON_ONLY); }

    /** The height a trip of its own level works at: iron's, or the one lava is looked for at ({@link CompanionLavaTrip}, the same way there). */
    private static int feet(CompanionWork w) { return trip(w) ? w.mine.deep().ironFeet : w.obsidian.seen.ear.feet; }

    private static boolean leveled(CompanionWork w) { return trip(w) || CompanionLavaTrip.trip(w); }

    /** The height of the tunnels of this step. */
    static int depth(CompanionWork w, ServerLevel level) {
        int deepest = CompanionShaftPlan.targetFeetY(level.getMinBuildHeight());
        // A mine begun far under iron has no way up to it by itself (entranceTooDeep sends him up first): it goes on as for diamonds.
        boolean fromAbove = w.mine.exists() && w.mine.entrance().getY() >= feet(w) - TOO_DEEP;
        return leveled(w) && fromAbove ? Math.max(deepest, feet(w)) : deepest;
    }

    /** The whole mine lies under iron, or under where lava is dug to from above, and there is a higher ground it was begun from: up, for a mine of its own. */
    static boolean entranceTooDeep(CompanionWork w) {
        CompanionMineSite mine = w.mine;
        int low = trip(w) ? feet(w) - TOO_DEEP : feet(w) - 1;
        return leveled(w) && mine.exists() && mine.origin() != null && mine.entrance().getY() < low && mine.origin().getY() >= low;
    }

    static String tooDeep(CompanionWork w) { return trip(w) ? "Железа так глубоко почти нет." : "Моя шахта ниже лавы, к ней отсюда не выйти."; }

    /** A step after diamonds gets the stairs put aside below back. */
    static void begin(CompanionWork w, boolean surfaceOnly) {
        if (!trip(w) && !surfaceOnly) w.mine.takeBack();
    }

    /** The first stand of the mine at iron's level or below with stairs going down from it (not the flat of a base moved on); -1 when none. */
    private static int cut(CompanionWork w, ServerLevel level) {
        List<BlockPos> stands = w.mine.stands();
        if (!leveled(w)) return -1;
        for (int i = 0; i + 1 < stands.size(); i++) if (stands.get(i).getY() <= depth(w, level) && stands.get(i + 1).getY() < stands.get(i).getY()) return i;
        return -1;
    }

    record Way(List<BlockPos> route, int index) { }

    /** The walk of the mine's way ends at iron's level: cut there from above, led up to it from below. */
    static Way way(CompanionWork w, ServerLevel level, List<BlockPos> route, int index) {
        int cut = cut(w, level);
        return cut < 0 ? new Way(route, index) : way(w.mine.stands(), cut, route, index);
    }

    /** As above, to the stand {@code cut}. In a tunnel left at an older base below it the route begins at that base: back along the tunnel, then up. */
    static Way way(List<BlockPos> stands, int cut, List<BlockPos> route, int index) {
        int end = route.lastIndexOf(stands.get(cut));
        if (end < 0) {
            List<BlockPos> back = new ArrayList<>();
            int at = -1;
            for (int i = index; i < route.size() && at < 0; i++) {
                back.add(route.get(i));
                at = stands.indexOf(route.get(i));
            }
            for (int i = at - 1; i >= cut; i--) back.add(stands.get(i));
            return new Way(back, 0);
        }
        if (index <= end) return new Way(new ArrayList<>(route.subList(0, end + 1)), index);
        List<BlockPos> up = new ArrayList<>(route.subList(end, index + 1));
        Collections.reverse(up);
        return new Way(up, 0);
    }

    /** Arrived at iron's level: the stairs below are put aside. The way to the foot as the mine now records it, or null when nothing was. */
    static List<BlockPos> arrive(CompanionWork w, ServerLevel level) {
        int cut = cut(w, level);
        if (cut < 0) return null;
        w.mine.putAside(cut + 1);
        List<BlockPos> route = new ArrayList<>(List.of(w.mine.entrance()));
        route.addAll(w.mine.stands());
        return route;
    }

    /** The direction of the last way down: the last move of the route, the stairs' own while there is none. */
    static Direction facing(List<BlockPos> route, Direction stairs) {
        if (route.size() < 2) return stairs;
        BlockPos before = route.get(route.size() - 2), last = route.get(route.size() - 1);
        if (before.getX() == last.getX() && before.getZ() == last.getZ()) return stairs;
        return Direction.getNearest(last.getX() - before.getX(), 0, last.getZ() - before.getZ());
    }
}
