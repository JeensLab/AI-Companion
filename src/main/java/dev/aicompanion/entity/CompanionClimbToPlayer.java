package dev.aicompanion.entity;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * The walk to the player has no way at all, or failed with the player well above him, and he stands at the bottom of an open pit (a hole, a canyon, a
 * ravine under the sky, walled on every side, its walls at least {@link #ABOVE} high or the player that much higher), or in a walled-in place with
 * a roof over it (a pocket in a cliff, a chamber) with the player at least {@link #ABOVE} blocks higher, never in a place of a player's making
 * (a house, a yard with a door, a chest, planks, slabs, glass): as a player digs out of a hole, he cuts stairs of his own up towards him (at his own height the goal is raised to the
 * lip of the hole), with the tools he carries (not what he is handing over), a floor laid only over a solid block (a one-block gap, never a bridge) and
 * never into the column of blocks the player stands on. The stairs end once he is out of the pit under the sky, and the ordinary walk goes on from
 * there, or as soon as a walk is possible. In the open (a player on a pillar, a tree or in the air, with ground round him), in a roofed place with the
 * player no higher, or behind a wall at his own height none is cut: no stairs, no bridge into the air, no wall dug through. One climb per order; when
 * the cut gets nowhere the order ends with its honest text. It is kept by the hand-over and used by «иди ко мне» too, and writes nothing into the
 * mine's record.
 */
final class CompanionClimbToPlayer {
    private static final int MAX_STEPS = 48, RECHECK_TICKS = 40, ABOVE = 3, LIP_REACH = 64, SUPPORT = 64, RIM = 6, DROP = 3;
    /**
     * The most cells a pit or a chamber may hold: more is ground that leads on. Counted, not a reach round him: the ravines of seed 7 (21.11)
     * held some sixty cells, six wide and fifteen long, and a reach of six took them for open ground. An arena of the GameTests holds some two thousand.
     */
    // ponytail: a closed basin larger than this (a ravine six wide and longer than some eighty blocks) reads as open ground. Upgrade: the route search's own proof of a closed region.
    private static final int BASIN = 512;
    /** A drop of any depth, for the question whether he could leave by jumping down: a ledge, a mesa or a roof is no pit. */
    private static final int FALL = 512;
    /** With the goal this much higher, open ground under the sky is the bottom of a ravine for the self-rescue. */
    private static final int RAVINE = 8;
    private static final String STATUS = "Пути к тебе нет, прорубаю ступени наверх.";

    private final CompanionWork w;
    private CompanionExpeditionStairsUp stairs;
    private CompanionSpotPickaxe pickaxe;
    /** The order the climb was begun for: one per order, running or over. */
    private long task = -1;
    private boolean running;
    private long nextCheck;
    /** The cell the pit was last looked at from: the look is taken again only from another one. */
    private BlockPos lastCheck;
    /** Why the last climb ended where it did, said to the player with the order's own ending; empty when it did not fail or was not begun. */
    private String why = "";

    CompanionClimbToPlayer(CompanionWork w) { this.w = w; }

    /** The climb is cutting stairs for the order that is on now; the self-rescue leaves him alone then. */
    boolean running() { return running && task == w.taskId; }

    /**
     * Begins the climb where the walk has no way, or has failed with the player well above him: farther off than the search sees
     * («no way» is told only within one and a half follow ranges) a pit is a failed walk, never a proven lack of one.
     */
    boolean startWhenStuck(Player player, boolean noWay) { return (noWay || higher(player) || inPit()) && start(player, noWay); }

    private boolean higher(Player player) { return player.getBlockY() >= w.owner.getBlockY() + ABOVE; }

    /** The order is over or called off: the stairs are let go, a bench still standing is left as a travelling one. */
    void stop() { if (running) over(); }

    /** What to add to the order's ending: the honest reason the stairs were not cut (no floor blocks, a full bag, nothing to dig with), for this order only. */
    String whyText() { return task == w.taskId && !why.isEmpty() ? " Ступени наверх не вышли: " + why + "." : ""; }

    /**
     * Begins the climb if he is at the bottom of an open pit, or walled in under a roof with the player well above him, and this order had none yet.
     * False: the order goes on to its own ending (a roofed place with the player no higher, a yard behind a wall: no way, said as it is). Seed 7, run restart: with the diamond he came up into a hole five deep, the player at the entrance far off and a block
     * lower, and the hand-over ended «Не смог к тебе подойти» until the goal said «не получилось отдать алмазы».
     */
    private boolean start(Player player, boolean noWay) {
        if (task == w.taskId || !realPit(player, noWay)) return false;
        // A dig of its own for each climb: the counters of the last one (walk and cell patience, the way round) must not carry over.
        var dig = new CompanionExpeditionDig(w);
        // This climb is the way out itself: only the wear for ore is kept, none for a staircase out of a pit.
        dig.ironForRock(CompanionExpeditionDig.SPARE_DURABILITY);
        stairs = new CompanionExpeditionStairsUp(w, dig, false, STATUS);
        pickaxe = new CompanionSpotPickaxe(w, dig);
        if (w.owner.isSelfRescuing()) w.owner.recovery.cancel();
        task = w.taskId;
        running = true;
        nextCheck = 0;
        w.owner.getNavigation().stop();
        w.owner.travel().reset();
        lastCheck = null;
        why = "";
        stairs.begin(goal(player));
        w.owner.workStatus(STATUS);
        return true;
    }

    /**
     * The player's cell, raised to the lip of the hole he stands in: the top of the rock that rises from his feet in the cells round them, taken
     * again at every step. In a pit wider than three the cells round him are its floor until he stands at its wall; taken once there, the lip was
     * the floor and the stairs went level into the wall. Not the heightmap: it stands on a trunk, on leaves and on the barrier roof of a GameTest.
     */
    private BlockPos goal(Player player) {
        var level = (ServerLevel) w.owner.level();
        BlockPos at = w.owner.blockPosition();
        int lip = player.getBlockY();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) continue;
            BlockPos.MutableBlockPos cell = at.offset(dx, 0, dz).mutable();
            int top = at.getY();
            while (top < at.getY() + LIP_REACH && rock(level, cell.setY(top))) top++;
            lip = Math.max(lip, top);
        }
        return new BlockPos(player.getBlockX(), lip, player.getBlockZ());
    }

    /** A block of the pit's wall: anything a body cannot pass but a trunk or leaves. */
    private static boolean rock(ServerLevel level, BlockPos cell) {
        var state = level.getBlockState(cell);
        return !CompanionShaftPlan.open(level, cell) && !state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES);
    }

    /** At the bottom of a pit under the sky: no way out of it but up, not even a drop of any depth (a ledge, a mesa or a roof is none). */
    private boolean inPit() { return rim((ServerLevel) w.owner.level(), w.owner.blockPosition(), true, false, false, Set.of()) >= 0; }

    /**
     * No way out of here but up, and nothing of a player's making about: a hole, a ravine, a cave, his own diggings, not a room of the player's. For the
     * self-rescue by the player's home. A ravine too long to be walked through here goes by its depth ({@link #RAVINE}); standing in water he looks from the cell over it.
     */
    static boolean wild(ServerLevel level, BlockPos feet, BlockPos goal) {
        BlockPos at = level.getFluidState(feet).isEmpty() ? feet : feet.above();
        if (!CompanionExpeditionRecord.underSky(level, at)) return rim(level, at, false, true, true, Set.of()) >= 0;
        return rim(level, at, true, true, false, Set.of()) >= 0 || goal.getY() - at.getY() >= RAVINE && rim(level, at, false, true, true, Set.of()) >= 0;
    }

    /**
     * A pit the stairs are cut out of: he is at the bottom of an open one under the sky (its walls at least {@link #ABOVE} high, or the player at least
     * that much higher), or walled in under a roof with the player at least that much higher. Never in a place of a player's making (a house, a yard
     * with a door, a chest, planks, slabs, glass): there the wall is his, and a level yard or a room beside him is no pit.
     * Under a roof with {@code noWay} proven, caves of any size wall him in: the route search found no way through them to the player (run void of
     * seed 7, 01.12: his tunnel ran on into caves, a mineshaft and a dungeon of hundreds of cells, and the hand-over ended «Не могу к тебе пройти»).
     */
    private boolean realPit(Player player, boolean noWay) {
        var level = (ServerLevel) w.owner.level();
        BlockPos at = w.owner.blockPosition();
        // A bench of his own, set down for a pickaxe, is no player's making.
        var his = CompanionSpotPickaxe.benches(w);
        int open = rim(level, at, true, true, false, his);
        if (open >= 0 && (open >= ABOVE || higher(player))) return true;
        return higher(player) && rim(level, at, false, true, noWay && !CompanionExpeditionRecord.underSky(level, at), his) >= 0;
    }

    /**
     * -1 when the walk from {@code at} leads out of {@link #BASIN} cells, however deep a drop it takes ({@link #FALL}: a ledge, a mesa or a roof is no
     * pit), or with {@code strict} touches a block of a player's making; else the height of the lowest wall it meets above {@code at} (0 when it meets
     * none: a cave under a skylight is no pit). With {@code sky} only under the sky (a cell under a roof is no way out), else anywhere (a hole with
     * a roof over it is walled in too). With {@code caves} a walk past {@link #BASIN} cells is a cave system round him, not a way out: it stops
     * there, and a block of a player's making counts only within {@link #RIM} of him (far off in caves that big it is a dungeon's chest or a
     * mineshaft's fence, not his house); in a closed place of fewer cells it counts anywhere, as without.
     */
    private static int rim(ServerLevel level, BlockPos at, boolean sky, boolean strict, boolean caves, Set<BlockPos> his) {
        // The sky over a column is looked at once for the whole walk: the cells of one column are asked for in turn.
        Map<Long, Integer> ceilings = new HashMap<>();
        if (sky && !CompanionExpeditionRecord.underSky(level, at, ceilings)) return -1;
        ArrayDeque<BlockPos> next = new ArrayDeque<>(Set.of(at));
        Set<BlockPos> seen = new HashSet<>(next);
        int walked = 0, rim = Integer.MAX_VALUE;
        boolean builtFar = false;
        while (!next.isEmpty()) {
            BlockPos cell = next.poll();
            if (strict && CompanionShaftPlan.builtAround(level, cell, his)) {
                if (!caves || Math.abs(cell.getX() - at.getX()) <= RIM && Math.abs(cell.getZ() - at.getZ()) <= RIM) return -1;
                builtFar = true;
            }
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos side = cell.relative(d), feet = feetIn(level, side, FALL);
                if (feet == null) {
                    int height = 0;
                    while (height < LIP_REACH && !CompanionShaftPlan.open(level, side.above(height))) height++;
                    if (height > 0) rim = Math.min(rim, side.getY() + height - at.getY());
                    continue;
                }
                if (!seen.add(feet) || sky && !CompanionExpeditionRecord.underSky(level, feet, ceilings)) continue;
                if (++walked > BASIN) {
                    if (!caves) return -1;
                    return rim == Integer.MAX_VALUE ? 0 : Math.max(rim, 0);
                }
                next.add(feet);
            }
        }
        if (builtFar) return -1;
        return rim == Integer.MAX_VALUE ? 0 : Math.max(rim, 0);
    }

    /**
     * No walk under the sky leads more than {@link #RIM} cells away from {@code at}: the slot of a staircase or a hole, not a spot beside a trunk, a
     * wall or a cliff, where the ground goes on round them. A walk steps a block up or drops down to {@link #DROP}, never with its feet below
     * {@code lowest}; a cell under a roof (a tunnel, an overhang) is no way out. The mine's climb asks it of the place it comes out at.
     */
    static boolean walledIn(ServerLevel level, BlockPos at, int lowest) {
        if (!CompanionExpeditionRecord.underSky(level, at)) return false;
        ArrayDeque<BlockPos> next = new ArrayDeque<>(Set.of(at));
        Set<BlockPos> seen = new HashSet<>(next);
        while (!next.isEmpty()) {
            BlockPos cell = next.poll();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos feet = feetIn(level, cell.relative(d), DROP);
                if (feet == null || feet.getY() < lowest || !seen.add(feet) || !CompanionExpeditionRecord.underSky(level, feet)) continue;
                if (Math.abs(feet.getX() - at.getX()) > RIM || Math.abs(feet.getZ() - at.getZ()) > RIM) return false;
                next.add(feet);
            }
        }
        return true;
    }

    /** Where the feet go walking into {@code cell}: a block up, level, or down onto the first floor (no deeper than {@code drop}); null for a wall. */
    private static BlockPos feetIn(ServerLevel level, BlockPos cell, int drop) {
        if (!CompanionShaftPlan.open(level, cell)) return CompanionShaftPlan.open(level, cell.above()) && CompanionShaftPlan.open(level, cell.above(2)) ? cell.above() : null;
        if (!CompanionShaftPlan.open(level, cell.above())) return null;
        for (int down = 0; down <= drop && cell.getY() - down > level.getMinBuildHeight(); down++) if (!CompanionShaftPlan.open(level, cell.below(down + 1))) return cell.below(down);
        return null;
    }

    /** One tick of the cut: true while it holds the tick; false once it is over (arrived, a walk is possible, or stuck), and the caller starts its walk again. */
    boolean tick(ServerLevel level, Player player) {
        w.orderProgressPosition = null;
        // His bench is taken up before anything else, a way to the player that has opened too.
        if (pickaxe.busy(level)) return true;
        // In the air the search is skipped and says «no way» to nobody: asked on the ground only.
        if (level.getGameTime() >= nextCheck && w.owner.onGround()) {
            nextCheck = level.getGameTime() + RECHECK_TICKS;
            var reach = w.route.cells(Set.of(player.blockPosition()), 1);
            if (reach.found()) return over();
            // The search is not through (this tick's cells are spent): not «no way», so no cut yet; asked again at the next tick.
            if (reach.busy()) { nextCheck = level.getGameTime() + 1; return true; }
        }
        // Out is under the sky where the walk leads on: a step of his stairs under the rock of the pit's wall is still in it (run water of seed 7, 21.11).
        if (w.owner.onGround() && !w.owner.blockPosition().equals(lastCheck)) {
            lastCheck = w.owner.blockPosition();
            if (CompanionExpeditionRecord.underSky(level, lastCheck) && rim(level, lastCheck, true, false, false, Set.of()) < 0) return over();
        }
        stairs.aim(goal(player));
        stairs.keep(support(level, player));
        stairs.benches = CompanionSpotPickaxe.benches(w);
        var result = stairs.tick(level);
        if (result == CompanionExpeditionStairsUp.Result.NO_TOOL && pickaxe.begin()) { stairs.goOn(); return true; }
        if (result != CompanionExpeditionStairsUp.Result.WORKING) return over();
        if (stairs.steps() >= MAX_STEPS) { over(); why = "лестница наверх вышла слишком длинной"; return false; }
        return true;
    }

    /**
     * The blocks the player stands on, down the column of rock or soil under his feet (a pillar of his own too): the climb leaves them be. In the air
     * (a jump, a fall) the column is the one he will land on: the first solid block under him, and all below it.
     */
    private static Set<BlockPos> support(ServerLevel level, Player player) {
        var box = player.getBoundingBox();
        Set<BlockPos> cells = new HashSet<>();
        int top = Mth.floor(box.minY - 1.0E-3);
        for (int x = Mth.floor(box.minX); x <= Mth.floor(box.maxX); x++) for (int z = Mth.floor(box.minZ); z <= Mth.floor(box.maxZ); z++) {
            int y = top;
            while (y > top - SUPPORT && y > level.getMinBuildHeight() && CompanionShaftPlan.open(level, new BlockPos(x, y, z))) y--;
            for (int solid = 0; solid < SUPPORT && y > level.getMinBuildHeight() && !CompanionShaftPlan.open(level, new BlockPos(x, y, z)); solid++, y--) cells.add(new BlockPos(x, y, z));
        }
        return cells;
    }

    private boolean over() {
        if (!stairs.why().isEmpty()) why = stairs.why();
        // The pickaxe's reason says more than «нечем копать»; whyText puts the full stop.
        if (!pickaxe.why.isEmpty()) why = pickaxe.why.replaceFirst("\\.$", "");
        running = false;
        pickaxe.pause();
        stairs.reset();
        w.owner.getNavigation().stop();
        return false;
    }
}
