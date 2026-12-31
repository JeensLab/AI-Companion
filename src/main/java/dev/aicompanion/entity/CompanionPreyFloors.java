package dev.aicompanion.entity;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.pathfinder.Path;

/**
 * A blaze is hunted for its rod, so it is struck where he can fetch what falls: over a floor he walks to. In game 31.12, on a broken bridge of a
 * Nether fortress, one block from the floors the blazes walked, he shot them for twenty minutes, and every rod fell where he could not get.
 * With no such blaze he lays the few blocks to a floor of theirs, or to a rod already lying there, as he does to the player ({@link CompanionSpan}).
 * Those that attack him he answers as ever: this is only whom the order chooses.
 */
final class CompanionPreyFloors {
    static final String LEAD = " Веди к спавнеру ифритов или туда, где под ними пол, до которого можно дойти.";
    /** Blocks laid at most: more is a long stand on a bridge one block wide under their fire. */
    private static final int MOST = 4;
    /** How far under one its floor is looked for, how far a rod is gone for, how far a ghast drives him off a bridge. */
    private static final int DEEP = 16, FAR = 24, GHAST = 48;
    /** Ticks: an answer is believed, a walk over with no step is over, no shot has hit him before he goes out on more than one block, he waits for that. */
    private static final int KNOWN = 100, STILL = 100, QUIET = 60, HOLD = 400;
    /** Ways over begun on one order. */
    private static final int TRIES = 6;

    private record Known(boolean reached, long until) {}

    private final CompanionWork w;
    private final Map<UUID, Known> known = new HashMap<>();
    /** Rods with no way over. */
    private final Set<UUID> given = new HashSet<>();
    private boolean walking, beyond;
    private int tries, still, held;
    private long noWayTill;
    private BlockPos at;

    CompanionPreyFloors(CompanionWork w) { this.w = w; }

    void begin() { known.clear(); given.clear(); walking = beyond = false; tries = held = 0; noWayTill = 0; }

    /** The last hunt saw blazes, none of them over a floor he gets to. */
    boolean beyond() { return beyond; }

    /** The one to go for now, or none; null while that is being found out or he is on his way over. */
    List<Mob> reached(ServerLevel level, List<Mob> alive, Item drop) {
        CompanionEntity c = w.owner;
        if (walking) {
            if (!c.blockPosition().equals(at)) { at = c.blockPosition(); still = 0; }
            if (!c.getNavigation().isDone() && ++still < STILL) return null;
            walking = false;
            c.getNavigation().stop();
            known.clear();
            // From here what was out of reach may be in it.
            c.loot.beginCollection();
            return null;
        }
        // In the air nothing is searched, and that is no answer.
        if (!c.onGround()) return null;
        beyond = false;
        if (level.getGameTime() >= noWayTill) {
            Set<BlockPos> rods = new HashSet<>();
            for (ItemEntity rod : c.loot.tagged())
                if (rod.getItem().is(drop) && rod.onGround() && !given.contains(rod.getUUID()) && rod.closerThan(c, FAR)) rods.add(rod.blockPosition());
            if (!rods.isEmpty()) {
                Boolean over = over(level, rods, "Кладу мост к тому, что упало.");
                // Called off half way (a fight), the way is laid on after it.
                if (over == null || over) return null;
                for (ItemEntity rod : c.loot.tagged()) if (rods.contains(rod.blockPosition())) given.add(rod.getUUID());
            }
        }
        Set<BlockPos> floors = new HashSet<>();
        for (Mob mob : alive.stream().sorted(Comparator.comparingDouble(c::distanceToSqr)).toList()) {
            BlockPos floor = floor(level, mob);
            if (floor == null) continue;
            floors.add(floor);
            Known last = known.get(mob.getUUID());
            if (last == null || last.until() < level.getGameTime()) {
                var way = w.route.cells(Set.of(floor), 1);
                if (way.busy() || CompanionRoute.NOT_SEARCHED.equals(way.reason())) return null;
                known.put(mob.getUUID(), last = new Known(way.found(), level.getGameTime() + KNOWN));
                // One question a tick.
                if (!last.reached()) return null;
            }
            if (last.reached()) return List.of(mob);
        }
        if (!floors.isEmpty() && level.getGameTime() >= noWayTill) {
            Boolean over = over(level, floors, "Кладу мост к ифритам.");
            if (over == null || over) return null;
            noWayTill = level.getGameTime() + KNOWN;
        }
        beyond = !alive.isEmpty();
        return List.of();
    }

    /** Sets out over blocks of his own to the nearest of these cells: true once on the way, null while it is not known, false when there is no such way. */
    private Boolean over(ServerLevel level, Set<BlockPos> to, String says) {
        CompanionEntity c = w.owner;
        if (tries >= TRIES || !c.lavaBridgeOn || !c.buildWay()) return false;
        var nav = (CompanionNavigation) c.getNavigation();
        CompanionSearch search = nav.cross(to, false);
        if (search == null || search.state() == CompanionSearch.State.RUNNING) return null;
        Path way = search.reached() ? search.from(c.position()) : null;
        int takes = way == null ? 0 : CompanionCrossing.take(level, way);
        if (way == null || takes > Math.min(MOST, CompanionLava.plugsCarried(c))
                || !level.getEntitiesOfClass(Ghast.class, c.getBoundingBox().inflate(GHAST), ghast -> ghast.isAlive() && c.hasLineOfSight(ghast)).isEmpty()) return false;
        // Their fireball throws him: not out on a bridge while they hit him.
        if (takes > 1 && !c.waterBucket.shooters.within(QUIET).isEmpty()) return ++held > HOLD ? false : null;
        tries++;
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "prey_bridge", "entity", c.getUUID(), "from", c.blockPosition().toShortString(), "to", way.getTarget().toShortString(), "blocks", takes);
        c.setTarget(null);
        c.workStatus(says);
        nav.moveTo(way, 1);
        walking = true; still = 0; at = c.blockPosition();
        return true;
    }

    /** Where what it drops comes to lie: the floor right under it; null over lava or a deep drop. */
    private static BlockPos floor(ServerLevel level, Mob mob) {
        BlockPos cell = mob.blockPosition();
        for (int down = 0; down <= DEEP; down++, cell = cell.below()) {
            if (level.getFluidState(cell).is(FluidTags.LAVA)) return null;
            if (!CompanionBridge.missing(level, cell.below())) return cell;
        }
        return null;
    }
}
