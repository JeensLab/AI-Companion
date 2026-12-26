package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;

import java.util.HashSet;
import java.util.Set;

/**
 * The way he leads (CompanionCourse) ends at lava or a drop with no way round on foot: over it as a player goes (ticket 261), by a bridge of his own
 * blocks laid one before him at a time (CompanionBridge), a tunnel through a rock in the way, stairs down off a ledge (CompanionMoves).
 * One search a leg: how many blocks the bridge takes is counted from it, those he is short of are dug by the shore first (netherrack, as
 * gather_block digs it), and only then he sets out. A ghast in sight drives him back off the bridge till it is gone. The bridge stays: it is the way back.
 */
final class CompanionCrossing {
    /** The end of a leg, {ahead, aside}: the first of these with a way to it. Nearer ones where no way leads as far. */
    private static final int[][] LEGS = {{48, 0}, {44, 20}, {44, -20}, {24, 0}, {20, 16}, {20, -16}};
    /** A floor for the end of a leg is looked for this far above and below him. */
    private static final int HILL = 32;
    /** Past the end of a leg over the sea its far shore is looked for this far, to dig enough at once. */
    private static final int SHORE_WITHIN = 128;
    /** Dug over what the sea in sight takes, not to come back for a block or two. */
    private static final int MARGIN = 4;
    /** Ways begun without coming this much nearer, and he gives it up. */
    private static final int TRIES = 6, NEARER = 4, PART = 12;
    /** Without a step, a block laid or dug for so long the way is searched anew. */
    private static final int AT_ONCE = 5, STILL = 20 * 20, GAINLESS = 20 * 30;
    /** A ghast this near that he sees: off the bridge, till none is seen for a while; one that stays that long ends the way. */
    private static final int GHAST = 48, QUIET = 20 * 8, BESIEGED = 20 * 75;
    /** The lava he is stopped by is tried again from another place only: this far off. */
    private static final int ELSEWHERE = 8;

    private enum Stage { SEARCH, DIG, WALK, SHORE }

    private final CompanionCourse course;
    /** What he is at; null: no crossing. */
    private Stage stage;
    private int leg, tries;
    private double best;
    private Set<BlockPos> ends;
    private boolean stone;
    private Path way;
    /** The way of this leg through more stone than his pickaxe is good for, what it is not good for being the Nether's own: taken if there is no other. */
    private Path bare;
    /** The digging by the shore. {@code dry}: it brought no more. {@code aim}: the blocks he means to carry off from it. */
    private CompanionBridgeStone quarry;
    /** {@code owed}: what the rest of the sea takes, counted out on it, where he ran out of blocks: dug at the shore. */
    private int carried, seenPlugs, aim, owed;
    /** {@code dug}: just now, by the shore, whatever the ground there looks like (he is not out on his bridge). */
    private boolean dry, said, dug;
    /** The last cell he stood on that is no bridge, and since when the sky is clear and he has been waiting for it. */
    private BlockPos shore;
    private long seen, driven, moved, resumed, came;
    /** A ghast that has shot him, not only been seen. */
    private Ghast foe;
    /** Cells of the way left when it was last gone on with, and since when no fewer. */
    private int cells;
    private BlockPos at;
    /** Why there was no way over, as he says it after «Дальше лава, обхода нет, »; null: not tried. */
    private String why;
    private BlockPos stoppedAt;
    /** Where it was begun last: begun again round here with no gain (under a portal high over him), it is the same try going on. */
    private BlockPos begunAt;

    CompanionCrossing(CompanionCourse course) { this.course = course; }

    boolean on() { return stage != null; }
    /** It dug for blocks and got none: no walk along the shore helps. */
    boolean starved() { return dry; }
    /** By the shore with the pickaxe: the player is not waited for. */
    boolean digs() { return stage == Stage.DIG; }
    /** «на мост не хватает блоков: ещё 7, а накопать тут негде.», or null. */
    String why() { return why; }

    /** A new walk: nothing of the last one, but the shore while he is out over the sea («стой», «продолжай»): a ghast drives him back to it. */
    void reset() {
        if (stage == Stage.DIG) quarry.stop();
        if (shore != null && !overSea((ServerLevel) course.w.owner.level(), course.w.owner.blockPosition())) shore = null;
        stage = null; way = null; ends = null; why = null; stoppedAt = begunAt = null; said = dry = dug = false; owed = 0; foe = null;
    }

    /** Begun over what closed the way: on the way to a building, and by compass in the Nether, whose lava has no way round. */
    boolean over(ServerLevel level) {
        // No bridge into ground not loaded yet: the way there is not «closed», it is not seen.
        if ((course.sites.active() ? course.sites.unseenAhead() : level.dimension() != net.minecraft.world.level.Level.NETHER || course.wideWater()) || !begin(level)) return false;
        course.point = null;
        return true;
    }

    /** Over what lies ahead from here; false when it was tried from here already or he is not to lay bridges. */
    boolean begin(ServerLevel level) {
        var owner = course.w.owner;
        if (!owner.lavaBridgeOn || stoppedAt != null && stoppedAt.closerThan(owner.blockPosition(), ELSEWHERE)) return false;
        why = null;
        if (begunAt == null || !begunAt.closerThan(owner.blockPosition(), ELSEWHERE)) { begunAt = owner.blockPosition(); tries = 0; best = course.along(); }
        search(level);
        return true;
    }

    private void search(ServerLevel level) { stage = Stage.SEARCH; leg = 0; ends = null; stone = true; way = bare = null; still(level); }

    void tick(ServerLevel level) {
        if (course.along() >= best + NEARER) { best = course.along(); tries = 0; }
        // Going for a drop, his legs are the pickup's: a way asked anew now stopped them, and each such stop counted against the bridge.
        if (stage != Stage.DIG && course.w.owner.loot.chaseTarget() != null && course.w.owner.loot.chases()) { still(level); return; }
        switch (stage) {
            case SEARCH -> look(level);
            case DIG -> dig(level);
            case WALK -> walk(level);
            case SHORE -> { }
        }
    }

    /**
     * Asked before a fight has his legs: a ghast in sight while he is on the bridge. A target in the open with nowhere to step aside: back to
     * the shore he came from, there till none has been in sight for a while. True while he is driven off.
     */
    boolean driven(ServerLevel level) {
        var owner = course.w.owner;
        long now = level.getGameTime();
        if (stage != Stage.WALK && stage != Stage.SHORE) return false;
        boolean bridge = overSea(level, owner.blockPosition());
        if (stage == Stage.WALK) {
            if (!bridge && owner.onGround()) shore = owner.blockPosition();
            if (!bridge || shore == null || now % 10 != 0 || !ghast(level)) return false;
            stage = Stage.SHORE; driven = seen = now;
            owner.getNavigation().stop();
            course.say("Над лавой гаст, на мосту мы как в тире. Отхожу на берег, пока не улетит, и зову товарища за собой.", "Гаст! Отходим с моста на берег.");
        }
        var nav = (CompanionNavigation) owner.getNavigation();
        if (bridge && owner.getTarget() instanceof Ghast) owner.setTarget(null);
        // One that has shot him is still about while it lives in reach, seen or not: it is heard from behind the wall he hides from it.
        if (owner.waterBucket.shooters.latest() instanceof Ghast by) foe = by;
        boolean about = foe != null && foe.isAlive() && foe.level() == level && foe.distanceToSqr(owner) <= GHAST * GHAST;
        if (now % 10 == 0 && (about || ghast(level))) seen = now;
        var feet = owner.blockPosition();
        // Shot at, off the bridge and out of its sight (CompanionCover took him there) is shore enough: not walked back into the open.
        if (feet.getX() == shore.getX() && feet.getZ() == shore.getZ() || foe != null && !bridge && nav.isDone() && !ghast(level)) { if (now - seen >= QUIET) search(level); }
        else if (nav.isDone()) {
            Path back = nav.search(Set.of(shore), 0);
            if (back != CompanionNavigation.BUSY) {
                // No way back on foot (his own digging cut it off, his bridge is a drop under the shore): with blocks and by a stair, as he came.
                // None so either: on from here with what he has, not asked for more again and again, tick after tick.
                if (seen == 0 && (back == null || !back.canReach())) {
                    var over = nav.cross(Set.of(shore), false);
                    if (over != null && over.state() == CompanionSearch.State.RUNNING) return true;
                    // Beside it is as near as that search goes: the cell itself may be filled since.
                    if (feet.closerThan(shore, 1.8)) search(level);
                    // The search back lays as if his blocks had no end: a bridge broken behind him is walked only with enough to patch it.
                    else if (over != null && over.reached() && take(level, over.from(owner.position())) <= CompanionLava.plugsCarried(owner)) nav.moveTo(over.from(owner.position()), 1);
                    else { dry |= !dug; search(level); }
                } else if (back != null) nav.moveTo(back, 1);
            }
        }
        // No ghast held him there: the way back is what failed, and it is asked from where he is.
        if (stage == Stage.SHORE && now - driven > BESIEGED) { if (seen == 0) search(level); else stop("гаст не даёт положить мост."); }
        return stage == Stage.SHORE;
    }

    /** This tick's share of the search for the leg; found, what its bridge takes is counted. */
    private void look(ServerLevel level) {
        var owner = course.w.owner;
        var nav = (CompanionNavigation) owner.getNavigation();
        // A new leg is searched in the world as it is now: an answer kept from before he dug led over a floor no longer there.
        if (ends == null) { nav.stop(); nav.forget(); ends = ends(level, LEGS[leg]); }
        var search = ends.isEmpty() ? null : nav.cross(ends, stone);
        if (!ends.isEmpty() && (search == null || search.state() == CompanionSearch.State.RUNNING)) return;
        // A leg longer than one search sees over a sea: the part of it that leads well nearer is walked, and searched on from its end.
        Path found = search == null ? null : search.from(owner.position());
        if (found != null && !search.reached() && !nearer(found.getEndNode(), course.ahead(LEGS[leg][0], LEGS[leg][1]))) found = null;
        // His tools do not last for the stone in the way: the same leg without it.
        if (found != null && stone && CompanionDigging.verdict(owner, CompanionDigging.hardBlocks(found), true) != CompanionDigging.Verdict.OK) { stone = false; if (CompanionDigging.byHand(owner, found)) bare = found; return; }
        // No way without digging: that way all the same, what his pickaxe is not to be worn out on broken by hand, slowly.
        if (found == null && !stone && bare != null) { found = bare; owner.workStatus("Кирка на исходе, дальше пробиваюсь руками."); }
        bare = null;
        if (found == null) {
            stone = true; ends = null;
            if (++leg >= LEGS.length) stop("и моста тут не положить.");
            return;
        }
        way = found;
        int take = take(level, way);
        int have = CompanionLava.plugsCarried(owner), need = take + (way.getEndNode() instanceof CompanionNodeEvaluator.Laid ? sea(level) : 0);
        // Out on the sea there is nothing to dig: with enough for this leg he goes on, short of it he walks back to the shore first.
        boolean out = !dug && shore != null && overSea(level, owner.blockPosition());
        // From the shore the leg may be all his bridge, with nothing to lay in it: what he ran short of out there is still to be dug.
        if (!out) need = Math.max(need, owed);
        if (have < (out ? take : need) && !dry) {
            if (!out) { digFirst(level, need + MARGIN, have); return; }
            owed = need;
            course.w.owner.workStatus("Блоки на мост кончились. Вернусь на берег и накопаю ещё.");
            stage = Stage.SHORE; driven = level.getGameTime(); seen = 0;
            nav.stop();
            return;
        }
        if (have < take) { stop("на мост не хватает блоков: ещё " + (take - have) + ", а накопать тут негде."); return; }
        if (++tries > TRIES) { stop("и мост не получается."); return; }
        if (take > 0 && !said) {
            said = true;
            course.say("Дальше лава, обхода нет. Кладу мост из своих блоков, по одному перед собой, и веду товарища по нему. Пусть идёт следом и смотрит под ноги.", "Дальше лава. Кладу мост, иди следом.");
        } else if (take > 0) owner.workStatus("Кладу мост.");
        dug = false;
        stage = Stage.WALK;
        still(level);
        cells = way.getNodeCount(); came = level.getGameTime();
        nav.moveTo(way, 1);
    }

    /** The blocks still to be laid along a way. */
    private static int take(ServerLevel level, Path path) {
        int take = 0;
        for (int i = 0; i < path.getNodeCount(); i++) if (path.getNode(i) instanceof CompanionNodeEvaluator.Laid && CompanionBridge.missing(level, path.getNode(i).asBlockPos().below())) take++;
        return take;
    }

    /** The part of a way ends this much nearer to the end of its leg than he is. */
    private boolean nearer(net.minecraft.world.level.pathfinder.Node end, BlockPos column) {
        var owner = course.w.owner;
        return end != null && Math.hypot(end.x - column.getX(), end.z - column.getZ()) + PART < Math.hypot(owner.getX() - column.getX(), owner.getZ() - column.getZ());
    }

    /** What he is short of is dug by the shore (CompanionBridgeStone): the Nether's stone there, elsewhere the ground's own dirt. */
    private void digFirst(ServerLevel level, int wanted, int have) {
        stage = Stage.DIG;
        aim = wanted;
        owed = 0;
        shore = course.w.owner.blockPosition();
        carried = seenPlugs = have;
        course.w.owner.getNavigation().stop();
        course.w.owner.workStatus("Дальше лава, на мост не хватает блоков. Накопаю ещё " + (wanted - have) + ".");
        quarry = new CompanionBridgeStone(course.w.owner); quarry.start(level);
        still(level);
    }

    /** Till he has them, his bag is full, there is nothing left in reach, or nothing new has come for long; then the way is counted anew. */
    private void dig(ServerLevel level) {
        var owner = course.w.owner;
        int now = CompanionLava.plugsCarried(owner);
        if (now > seenPlugs) { seenPlugs = now; moved = level.getGameTime(); }
        boolean room = owner.canStore(new ItemStack(level.dimension() == Level.NETHER ? Items.NETHERRACK : Items.DIRT));
        if (now < aim && room && level.getGameTime() - moved <= GAINLESS && quarry.tick(level)) return;
        quarry.stop();
        // Whatever it brought, the way is counted anew with it; nothing at all, and no more is dug on this walk.
        // The digging took him off the way: what he comes nearer by is counted from here, or the walk back alone used up all his tries.
        best = course.along(); tries = 0; dug = true;
        dry = now <= carried;
        // Back to where the way was found from: the digging led him into its own tunnels and pits, and from there there may be none.
        stage = Stage.SHORE; driven = level.getGameTime(); seen = 0;
    }

    private void walk(ServerLevel level) {
        var owner = course.w.owner;
        var nav = owner.getNavigation();
        if (nav.getPath() == way && !nav.isDone()) { if (standsStill(level)) search(level); return; }
        var end = way.getEndNode();
        boolean there = end != null && Math.hypot(end.x + .5 - owner.getX(), end.z + .5 - owner.getZ()) <= 1.5 && Math.abs(end.y - owner.getY()) <= 1.5;
        // Called off by a drop picked up (every block of a tunnel is one): the same way goes on, neither searched anew nor counted as a try.
        // Stopped again at once, or no nearer its end for long, it is the way that does not go.
        Path rest = there || level.getGameTime() - resumed < AT_ONCE ? null : CompanionSearch.rest(way, owner.position());
        if (rest != null && rest.getNodeCount() < cells) { cells = rest.getNodeCount(); came = level.getGameTime(); }
        if (rest != null && level.getGameTime() - came <= GAINLESS) { resumed = level.getGameTime(); way = rest; nav.moveTo(way, 1); return; }
        // On land the usual walk goes on. Over the sea or in the rock still, or stopped on the way (a fight, a drop picked up, a changed world): the next leg from here.
        if (there && !(end instanceof CompanionNodeEvaluator.Laid || end instanceof CompanionNodeEvaluator.Dug)) { stage = null; way = null; dry = false; }
        else search(level);
    }

    private boolean ghast(ServerLevel level) {
        var owner = course.w.owner;
        return !level.getEntitiesOfClass(Ghast.class, owner.getBoundingBox().inflate(GHAST), ghast -> ghast.isAlive() && owner.hasLineOfSight(ghast)).isEmpty();
    }

    /** On a bridge: no floor on two sides of the one he stands on. */
    private static boolean overSea(ServerLevel level, BlockPos feet) {
        int none = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos under = feet.below().relative(side);
            // Lava one deep has a floor under it and is no floor all the same.
            if (CompanionBridge.missing(level, under) && (!level.getFluidState(under).isEmpty() || CompanionBridge.missing(level, under.below()))) none++;
        }
        return none >= 2;
    }

    private void stop(String why) {
        this.why = why;
        stoppedAt = course.w.owner.blockPosition(); begunAt = null;
        // {@code dry} stays: the same walk digs no second time after it brought nothing.
        stage = null; way = null;
        course.w.owner.getNavigation().stop();
    }

    private void still(ServerLevel level) { moved = level.getGameTime(); at = course.w.owner.blockPosition(); }

    private boolean standsStill(ServerLevel level) {
        var owner = course.w.owner;
        if (!owner.blockPosition().equals(at) || owner.actionAnimation() != 0) still(level);
        return level.getGameTime() - moved > STILL;
    }

    /** Where a leg may end in this column: any floor there, the lava's surface (his bridge), or his own level, over a drop or inside a rock (his tunnel). */
    private Set<BlockPos> ends(ServerLevel level, int[] leg) {
        Set<BlockPos> ends = new HashSet<>();
        BlockPos column = course.ahead(leg[0], leg[1]);
        if (!loaded(level, column)) return ends;
        int y = course.w.owner.blockPosition().getY();
        // Not the roof over the Nether: the only floor of a column of solid rock, and none he can come to.
        for (int at = y - HILL; at <= Math.min(y + HILL, level.getMinBuildHeight() + level.getLogicalHeight() - 1); at++) if (CompanionCourse.stands(level, column.atY(at))) ends.add(column.atY(at));
        if (level.getFluidState(column.atY(y)).isEmpty() && level.getFluidState(column.atY(y + 1)).isEmpty()) ends.add(column.atY(y));
        return ends;
    }

    /** The blocks the sea past the end of the leg takes to its far shore, as far as it is seen. */
    private int sea(ServerLevel level) {
        int from = LEGS[leg][0], y = way.getEndNode().y, to = (int) Math.min(from + SHORE_WITHIN, course.left());
        for (int at = from + 1; at <= to; at++) {
            BlockPos column = course.ahead(at, LEGS[leg][1]);
            if (!loaded(level, column)) break; // not seen: sea as far as he looks
            // A floor under lava is no far shore: most of the sea of the Nether is a few blocks deep.
            for (int up = 1; up >= -CompanionMoves.LAND_DROP && !CompanionLava.at(level, column.atY(y - 1 + up)); up--)
                if (!CompanionBridge.missing(level, column.atY(y - 1 + up))) return at - from;
        }
        return Math.max(0, to - from);
    }

    private static boolean loaded(ServerLevel level, BlockPos column) {
        return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(column.getX()), SectionPos.blockToSectionCoord(column.getZ())) != null;
    }
}
