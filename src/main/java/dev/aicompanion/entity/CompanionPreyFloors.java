package dev.aicompanion.entity;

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
    static final String LEAD = " Отведи меня к спавнеру ифритов или туда, где под ними пол, до которого можно дойти: иди первым, а я за тобой.";
    /** Blocks laid at most: more is a long stand on a bridge one block wide under their fire. */
    private static final int MOST = 4;
    /** How far under one its floor is looked for, how far a rod is gone for, how far a ghast drives him off a bridge. */
    private static final int DEEP = 16, FAR = 24, GHAST = 48;
    /** Ticks: an answer is believed, a walk over with no step is over, no shot has hit him before he goes out on more than one block, he waits for that. */
    private static final int KNOWN = 100, STILL = 100, QUIET = 60, HOLD = 400;
    /** Ticks one look may take, the walk and the bridge searched one after the other; not answered by then, it is no. */
    private static final int LOOK = 160;
    /** Ways over begun on one order. */
    private static final int TRIES = 6;

    private enum Look { RODS, WALK, BRIDGE }

    private final CompanionWork w;
    /** What this look asks for, as it was when it began: a blaze flies on, and a search for where it is now would begin anew each tick. */
    private Map<BlockPos, UUID> asked = Map.of();
    private Look look;
    /** Rods with no way over. */
    private final Set<UUID> given = new HashSet<>();
    /** The one he goes for; {@code last} stays while the next look is on. */
    private UUID chosen, last;
    private boolean walking, beyond, underFire;
    private int tries, still, held, spent;
    private long chosenTill, noWayTill;
    private BlockPos at;

    CompanionPreyFloors(CompanionWork w) { this.w = w; }

    void begin() { look = null; chosen = last = null; given.clear(); walking = beyond = underFire = false; tries = held = 0; noWayTill = 0; }

    /** This hunt has a blaze to go for over a floor he walks to. */
    boolean found() { return last != null; }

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
            look = null; chosen = null;
            // From here what was out of reach may be in it.
            c.loot.beginCollection();
            return null;
        }
        long now = level.getGameTime();
        if (chosen != null && now < chosenTill) for (Mob mob : alive) if (mob.getUUID().equals(chosen)) return List.of(mob);
        chosen = null;
        // Their fireball throws him: not out on a bridge while they hit him, and nothing is searched meanwhile.
        if (underFire) {
            if (!c.waterBucket.shooters.within(QUIET).isEmpty() && ++held <= HOLD) return null;
            underFire = false; look = null;
        }
        if (look == null) {
            beyond = false; spent = 0;
            if (now < noWayTill || !ask(Look.RODS, rods(c, drop))) ask(Look.WALK, floors(level, alive));
        } else if (++spent > LOOK) return none(alive, now);
        if (asked.isEmpty()) return none(alive, now);
        var nav = (CompanionNavigation) c.getNavigation();
        if (look == Look.WALK) {
            Path way = nav.probe(asked.keySet(), 1);
            // In the air nothing is searched, and that is no answer.
            if (way == CompanionNavigation.BUSY || way == null && nav.lastNotSearched()) return null;
            if (way != null && way.canReach()) {
                chosen = last = asked.get(way.getTarget());
                chosenTill = now + KNOWN; look = null;
                return null;
            }
            look = Look.BRIDGE;
            return null;
        }
        Boolean over = over(level, asked.keySet(), look == Look.RODS ? "Кладу мост к тому, что упало." : "Кладу мост к ифритам.");
        if (over == null || over) return null;
        if (look == Look.BRIDGE) return none(alive, now);
        given.addAll(asked.values());
        look = null;
        return null;
    }

    /** No way to any of them, for a while. */
    private List<Mob> none(List<Mob> alive, long now) {
        if (look == Look.RODS) given.addAll(asked.values());
        look = null; last = null; noWayTill = now + KNOWN; beyond = !alive.isEmpty();
        return List.of();
    }

    private boolean ask(Look what, Map<BlockPos, UUID> cells) { look = what; asked = cells; return !cells.isEmpty(); }

    private Map<BlockPos, UUID> rods(CompanionEntity c, Item drop) {
        Map<BlockPos, UUID> cells = new HashMap<>();
        for (ItemEntity rod : c.loot.tagged())
            if (rod.getItem().is(drop) && rod.onGround() && !given.contains(rod.getUUID()) && rod.closerThan(c, FAR)) cells.put(rod.blockPosition(), rod.getUUID());
        return cells;
    }

    private static Map<BlockPos, UUID> floors(ServerLevel level, List<Mob> alive) {
        Map<BlockPos, UUID> cells = new HashMap<>();
        for (Mob mob : alive) {
            BlockPos floor = floor(level, mob);
            if (floor != null) cells.put(floor, mob.getUUID());
        }
        return cells;
    }

    /** Sets out over blocks of his own to the nearest of these cells: true once on the way, null while it is not known, false when there is no such way. */
    private Boolean over(ServerLevel level, Set<BlockPos> to, String says) {
        CompanionEntity c = w.owner;
        if (tries >= TRIES || !c.lavaBridgeOn || !c.buildWay() || CompanionLava.plugsCarried(c) == 0) return false;
        var nav = (CompanionNavigation) c.getNavigation();
        CompanionSearch search = nav.probeCross(to);
        if (search == null || search.state() == CompanionSearch.State.RUNNING) return null;
        Path way = search.reached() ? search.from(c.position()) : null;
        int takes = way == null ? 0 : CompanionCrossing.take(level, way);
        if (way == null || takes > Math.min(MOST, CompanionLava.plugsCarried(c))
                || !level.getEntitiesOfClass(Ghast.class, c.getBoundingBox().inflate(GHAST), ghast -> ghast.isAlive() && c.hasLineOfSight(ghast)).isEmpty()) return false;
        if (takes > 1 && !c.waterBucket.shooters.within(QUIET).isEmpty()) {
            if (held > HOLD) return false;
            underFire = true;
            return null;
        }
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
