package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;

import java.util.HashSet;
import java.util.List;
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
    /** Past the end of a leg over the sea its far shore is looked for this far, to dig enough at once; and no more than this is carried for it. */
    private static final int SHORE_WITHIN = 96, MOST = 192;
    /** Ways begun without coming this much nearer, and he gives it up. */
    private static final int TRIES = 6, NEARER = 4, PART = 12;
    /** Without a step, a block laid or dug for so long the way is searched anew. */
    private static final int STILL = 20 * 20, GAINLESS = 20 * 30, DIG_REACH = 8;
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
    /** The digging by the shore: gather_block's own, ended here and not as an order. {@code dry}: it brought no more. */
    private CompanionPicking digging;
    private List<String> soils = List.of();
    private int carried, seenPlugs;
    private boolean dry, said;
    /** The last cell he stood on that is no bridge, and since when the sky is clear and he has been waiting for it. */
    private BlockPos shore;
    private long seen, driven, moved;
    private BlockPos at;
    private int count;
    /** Why there was no way over, as he says it after «Дальше лава, обхода нет, »; null: not tried. */
    private String why;
    private BlockPos stoppedAt;

    CompanionCrossing(CompanionCourse course) { this.course = course; }

    boolean on() { return stage != null; }
    /** It dug for blocks and got none: no walk along the shore helps. */
    boolean starved() { return dry; }
    /** By the shore with the pickaxe: the player is not waited for. */
    boolean digs() { return stage == Stage.DIG; }
    /** «на мост не хватает блоков: ещё 7, а накопать тут негде.», or null. */
    String why() { return why; }

    /** A new walk: nothing of the last one. */
    void reset() { stage = null; digging = null; way = null; ends = null; why = null; stoppedAt = null; shore = null; said = dry = false; }

    /** Over what lies ahead from here; false when it was tried from here already or he is not to lay bridges. */
    boolean begin(ServerLevel level) {
        var owner = course.w.owner;
        if (!owner.lavaBridgeOn || stoppedAt != null && stoppedAt.closerThan(owner.blockPosition(), ELSEWHERE)) return false;
        why = null; tries = 0; best = course.along();
        search(level);
        return true;
    }

    private void search(ServerLevel level) { stage = Stage.SEARCH; leg = 0; ends = null; stone = true; way = null; still(level); }

    void tick(ServerLevel level) {
        if (course.along() >= best + NEARER) { best = course.along(); tries = 0; }
        switch (stage) {
            case SEARCH -> look(level);
            case DIG -> {
                // Near by only: all the Nether about him is netherrack, and looked over whole it stood the server for seconds a tick.
                var owner = course.w.owner;
                int far = owner.searchRadius;
                owner.searchRadius = DIG_REACH;
                digging.tick(level);
                owner.searchRadius = far;
                if (stage == Stage.DIG && gainsNothing(level)) { course.w.breaking.reset(); soils = List.of(); dug(false); }
            }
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
        if (now % 10 == 0 && ghast(level)) seen = now;
        var feet = owner.blockPosition();
        if (feet.getX() == shore.getX() && feet.getZ() == shore.getZ()) { if (now - seen >= QUIET) search(level); }
        else if (nav.isDone()) {
            Path back = nav.search(Set.of(shore), 0);
            if (back != null && back != CompanionNavigation.BUSY) nav.moveTo(back, 1);
        }
        if (stage == Stage.SHORE && now - driven > BESIEGED) stop("гаст не даёт положить мост.");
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
        if (found != null && stone && CompanionDigging.verdict(owner, CompanionDigging.hardBlocks(found)) != CompanionDigging.Verdict.OK) { stone = false; return; }
        if (found == null) {
            stone = true; ends = null;
            if (++leg >= LEGS.length) stop("и моста тут не положить.");
            return;
        }
        way = found;
        int take = 0;
        for (int i = 0; i < way.getNodeCount(); i++) if (way.getNode(i) instanceof CompanionNodeEvaluator.Laid && CompanionBridge.missing(level, way.getNode(i).asBlockPos().below())) take++;
        int have = CompanionLava.plugsCarried(owner), wanted = Math.min(Math.max(take, MOST), take + (way.getEndNode() instanceof CompanionNodeEvaluator.Laid ? sea(level) : 0));
        // Out on the sea there is nothing to dig: with enough for this leg he goes on, short of it he walks back to the shore first.
        boolean out = shore != null && overSea(level, owner.blockPosition());
        if (have < (out ? take : wanted) && !dry) {
            if (!out) { dig(level, wanted - have); return; }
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
        stage = Stage.WALK;
        still(level);
        nav.moveTo(way, 1);
    }

    /** The part of a way ends this much nearer to the end of its leg than he is. */
    private boolean nearer(net.minecraft.world.level.pathfinder.Node end, BlockPos column) {
        var owner = course.w.owner;
        return end != null && Math.hypot(end.x - column.getX(), end.z - column.getZ()) + PART < Math.hypot(owner.getX() - column.getX(), owner.getZ() - column.getZ());
    }

    /** What he is short of is dug by the shore: the Nether's stone there, elsewhere the ground's own dirt. */
    private void dig(ServerLevel level, int short_) {
        stage = Stage.DIG;
        carried = CompanionLava.plugsCarried(course.w.owner);
        soils = level.dimension() == Level.NETHER ? List.of("minecraft:netherrack", "minecraft:basalt") : List.of("minecraft:dirt");
        course.w.owner.workStatus("Дальше лава, на мост не хватает блоков. Накопаю ещё " + short_ + ".");
        still(level);
        seenPlugs = carried;
        next(short_);
    }

    /** Nothing new in the bag for so long: out of reach or too far, whatever he walks about. */
    private boolean gainsNothing(ServerLevel level) {
        int now = CompanionLava.plugsCarried(course.w.owner);
        if (now > seenPlugs) { seenPlugs = now; moved = level.getGameTime(); }
        return level.getGameTime() - moved > GAINLESS;
    }

    private void next(int short_) {
        while (!soils.isEmpty()) {
            digging = new CompanionPicking(course.w, result -> dug(result.success()));
            String soil = soils.getFirst();
            soils = soils.subList(1, soils.size());
            count = short_;
            if (digging.begin(soil, short_) == null) return;
        }
        // Whatever it brought, the way is counted anew with it, and no more is dug.
        dry = true;
        search((ServerLevel) course.w.owner.level());
    }

    private void dug(boolean all) {
        int brought = CompanionLava.plugsCarried(course.w.owner) - carried;
        carried += brought;
        if (!all) { next(count - brought); return; }
        dry = brought <= 0;
        search((ServerLevel) course.w.owner.level());
    }

    private void walk(ServerLevel level) {
        var owner = course.w.owner;
        var nav = owner.getNavigation();
        if (nav.getPath() == way && !nav.isDone()) { if (standsStill(level)) search(level); return; }
        var end = way.getEndNode();
        boolean there = end != null && Math.hypot(end.x + .5 - owner.getX(), end.z + .5 - owner.getZ()) <= 1.5 && Math.abs(end.y - owner.getY()) <= 1.5;
        // On land the usual walk goes on. Over the sea still, or stopped on the way (a fight, a drop picked up, a changed world): the next leg from here.
        if (there && !(end instanceof CompanionNodeEvaluator.Laid)) { stage = null; way = null; dry = false; }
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
        stoppedAt = course.w.owner.blockPosition();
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

    /** Where a leg may end in this column: any floor there, the lava's surface (his bridge), or, over a drop, his own level. */
    private Set<BlockPos> ends(ServerLevel level, int[] leg) {
        Set<BlockPos> ends = new HashSet<>();
        BlockPos column = course.ahead(leg[0], leg[1]);
        if (!loaded(level, column)) return ends;
        int y = course.w.owner.blockPosition().getY();
        for (int at = y - HILL; at <= y + HILL; at++) if (CompanionCourse.stands(level, column.atY(at))) ends.add(column.atY(at));
        if (CompanionCourse.open(level, column.atY(y)) && CompanionCourse.open(level, column.atY(y + 1))) ends.add(column.atY(y));
        return ends;
    }

    /** The blocks the sea past the end of the leg takes to its far shore, as far as it is seen. */
    private int sea(ServerLevel level) {
        int from = LEGS[leg][0], y = way.getEndNode().y, to = (int) Math.min(from + SHORE_WITHIN, course.left());
        for (int at = from + 1; at <= to; at++) {
            BlockPos column = course.ahead(at, LEGS[leg][1]);
            if (!loaded(level, column)) return at - from;
            for (int up = 1; up >= -CompanionMoves.LAND_DROP; up--) if (!CompanionBridge.missing(level, column.atY(y - 1 + up))) return at - from;
        }
        return Math.max(0, to - from);
    }

    private static boolean loaded(ServerLevel level, BlockPos column) {
        return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(column.getX()), SectionPos.blockToSectionCoord(column.getZ())) != null;
    }
}
