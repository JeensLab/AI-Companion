package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Two of the End's crystals stand in a cage of iron bars no arrow gets through (issue 368). As a player does it: a column of his own blocks up
 * the side of the pillar, the middle bars of that side broken with the pickaxe, down again, and the crystal is shot through the hole from
 * a stand like any other ({@link CompanionEndCrystals}). Broken by hand from the column it would blow up in his face.
 */
public final class CompanionCrystalCage {
    /** The bars stand two cells from the crystal, his column in the third. */
    private static final int BARS = 2, COLUMN = 3;
    /** Columns raised at one crystal, each up another side, before it is the player's. */
    private static final int TRIES = 3;
    /** Ticks at one crystal's cage in all: a column of twenty takes some three hundred each way. */
    private static final int LONGEST = 20 * 150;
    /** A try given up this soon laid nothing: no way to a foot of the column from where he is, as up on what was left of the last one. */
    private static final int AT_ONCE = 20;
    /** After such a one he looks again in a while, from another side; so many in a row cost no try, a minute of them in all. */
    private static final int PAUSE = 20 * 5, FREE = 12;
    /** A fall from the column costs its height less three; this much is to be left of him. */
    private static final float SPARE_HEALTH = 2;
    private static final int HURT_FOR = 60;

    private final CompanionEntity c;
    private final CompanionBlockBreaking breaking;
    private boolean on = true;
    private EndCrystal crystal;
    private Direction side;
    private int worked;
    /** Tries in a row that laid nothing, no new one before this tick, and the side of the next: another after any that failed. */
    private int barren, restUntil, turn;
    private boolean raising;
    /**
     * The crystal whose cage waits for his wounds alone, the health its column asks for and the tick it was seen to wait: he eats for it, however
     * small they are (CompanionEating), till he has that health or it is gone, or for a few scans.
     */
    private EndCrystal hurtFor;
    private float enough;
    private int hurtAt;
    private final Set<UUID> opened = new HashSet<>();
    private final Map<UUID, Integer> tries = new HashMap<>();

    CompanionCrystalCage(CompanionEntity c) { this.c = c; breaking = new CompanionBlockBreaking(c); }

    /** The player's switch, sent by the client like the others. */
    public static void setOn(CompanionEntity c, boolean on) { c.endCrystals.cage.on = on; }

    /** The player's switch: off, no bar of a cage is his to break. */
    boolean on() { return on; }

    /** Iron bars still keep the arrows out: none he has opened on his side. */
    boolean shut(ServerLevel level, EndCrystal one) { return !opened.contains(one.getUUID()) && caged(level, one); }

    /** Iron bars round it, as the game guards two of the ten (SpikeFeature): from its base up three blocks, two to each side. */
    static boolean caged(ServerLevel level, EndCrystal crystal) {
        BlockPos at = crystal.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, 2, 2))) if (level.getBlockState(pos).is(Blocks.IRON_BARS) && !theirs(level, pos)) return true;
        return false;
    }

    /** A player set this block down: none of his to break at a crystal, whatever it is made of. Asked before every blow at one. */
    static boolean theirs(ServerLevel level, BlockPos pos) { return CompanionPlayerBuilds.get(level.getServer()).anyonesPlaced(level).test(pos); }

    /** At a cage now. */
    boolean working() { return crystal != null && crystal.isAlive(); }

    /** The column standing is his own way to a cage, and no order of the player runs beside it. */
    boolean climbing() { return working() && raising && !c.gatheringLogs && !c.gatheringDirt && !c.work.isActive() && !c.temporaryPillar.isRecovering(); }

    /** Takes the nearest cage he can open, or stays at the one he is at; false when there is none, or he is too hurt for a fall now. */
    boolean take(ServerLevel level, List<EndCrystal> caged) {
        if (working() && caged.contains(crystal) && able(level, crystal)) return true;
        if (c.tickCount < restUntil) { release(); return false; }
        EndCrystal next = caged.stream().filter(one -> able(level, one) && sound(level, one)).min(Comparator.comparingDouble(c::distanceToSqr)).orElse(null);
        if (next == null) {
            release();
            // The lowest column of those: it asks for the least.
            hurtFor = caged.stream().filter(one -> could(level, one)).min(Comparator.comparingDouble(one -> needs(level, one))).orElse(null);
            if (hurtFor != null) { enough = needs(level, hurtFor); hurtAt = c.tickCount; }
            return false;
        }
        hurtFor = null;
        crystal = next;
        worked = 0;
        chooseSide(level);
        return true;
    }

    /** He could open one of them, now or once his wounds are better: nothing to leave to the player yet. They do not heal on an empty stomach, and less than one never does. */
    boolean can(ServerLevel level, List<EndCrystal> caged) { return caged.stream().anyMatch(one -> could(level, one)); }

    private boolean could(ServerLevel level, EndCrystal one) { return able(level, one) && (sound(level, one) || CompanionEating.canMendFromStomach(c) && c.getMaxHealth() - c.getHealth() >= 1 || CompanionEating.hasFood(c)); }

    /** Only a meal is between him and the cage. */
    boolean waitsForMeal() { return hurtFor != null && hurtFor.isAlive() && c.getHealth() < enough && c.tickCount - hurtAt < HURT_FOR; }

    private boolean able(ServerLevel level, EndCrystal one) { return "".equals(lacks(level, one)); }

    /** What he lacks to open one himself, in the words of a request to the player; empty when he can, null when it is not his at all. */
    String wants(ServerLevel level, List<EndCrystal> caged) {
        String least = null;
        for (EndCrystal one : caged) {
            String lack = lacks(level, one);
            if (lack != null && (least == null || lack.length() < least.length())) least = lack;
        }
        return least;
    }

    private String lacks(ServerLevel level, EndCrystal one) {
        if (!on || !c.buildWay() || !c.following || tries.getOrDefault(one.getUUID(), 0) >= TRIES || !c.archery.armed()) return null;
        boolean pickaxe = CompanionTools.bestToolForBlock(c, Blocks.IRON_BARS.defaultBlockState()).isCorrectToolForDrops(Blocks.IRON_BARS.defaultBlockState());
        // The blocks of the column he stands on count as carried: they come back with him.
        int blocks = height(level, one) - c.temporaryPillar.soilCarried() - (one == crystal ? c.temporaryPillar.supportCount() : 0);
        return blocks <= 0 ? pickaxe ? "" : "кирку" : (pickaxe ? "" : "кирку и ") + "блоки на столб: " + blocks;
    }

    private boolean sound(ServerLevel level, EndCrystal one) { return c.getHealth() >= needs(level, one); }

    /** The health a fall from its column asks for. */
    private float needs(ServerLevel level, EndCrystal one) { return Math.min(c.getMaxHealth(), height(level, one) - 3 + SPARE_HEALTH); }

    /** The height of the shortest column up to its base. */
    private static int height(ServerLevel level, EndCrystal one) {
        int least = CompanionPillar.WAY_CEILING;
        for (Direction way : Direction.Plane.HORIZONTAL) least = Math.min(least, height(level, one, way));
        return least;
    }

    private static int height(ServerLevel level, EndCrystal one, Direction way) {
        BlockPos.MutableBlockPos foot = one.blockPosition().below().relative(way, COLUMN).mutable();
        int height = 0;
        while (height < CompanionPillar.WAY_CEILING && level.getBlockState(foot.move(Direction.DOWN)).getCollisionShape(level, foot).isEmpty()) height++;
        return height;
    }

    /** The side nearest to him his blocks are enough for, and at each new try the next one: over the edge of the island there is no ground. */
    private void chooseSide(ServerLevel level) {
        BlockPos at = crystal.blockPosition();
        List<Direction> sides = Direction.Plane.HORIZONTAL.stream().filter(way -> height(level, crystal, way) <= c.temporaryPillar.soilCarried())
                .sorted(Comparator.comparingDouble(way -> c.position().multiply(1, 0, 1).distanceToSqr(at.relative(way, COLUMN).getBottomCenter().multiply(1, 0, 1)))).toList();
        side = sides.isEmpty() ? Direction.NORTH : sides.get(turn % sides.size());
    }

    void tick(ServerLevel level) {
        if (c.temporaryPillar.isRecovering()) return;
        if (!c.dragonBreath.ram.on() && ++worked > LONGEST) { failed("time"); return; }
        BlockPos at = crystal.blockPosition(), stand = at.below().relative(side, COLUMN);
        if (!breaking.busy() || !c.temporaryPillar.onTop()) {
            breaking.reset();
            raising = true;
            CompanionPillar.Outcome outcome = c.temporaryPillar.tickTowardCell(stand, c.temporaryPillar.waySpan());
            if (outcome == CompanionPillar.Outcome.FAILED) { failed(c.temporaryPillar.failureReason()); return; }
            if (outcome != CompanionPillar.Outcome.READY) return;
        }
        BlockPos bar = null;
        for (int up = 1; up >= -1 && bar == null; up--) {
            BlockPos cell = at.relative(side, BARS).above(up);
            if (level.getBlockState(cell).is(Blocks.IRON_BARS)) bar = cell;
        }
        if (bar == null) { open(); return; }
        if (theirs(level, bar)) { failed("a player's"); return; }
        c.getNavigation().stop();
        BlockState state = level.getBlockState(bar);
        c.takeToolForBlock(state);
        if (!breaking.tick(level, bar)) return;
        ItemStack tool = c.getMainHandItem();
        if (level.destroyBlock(bar, tool.isCorrectToolForDrops(state), c)) {
            CompanionTools.wearOnBreak(tool, level, state, bar, c);
            c.swing(InteractionHand.MAIN_HAND);
        }
        breaking.reset();
    }

    private void open() {
        opened.add(crystal.getUUID());
        barren = turn = 0;
        event("end_crystal_cage_open", "");
        c.endCrystals.say("Решётку выломал. Спущусь и собью.");
        release();
    }

    private void failed(String why) {
        turn++;
        boolean nothing = worked <= AT_ONCE && c.temporaryPillar.supportCount() == 0;
        if (nothing && barren < FREE) { barren++; restUntil = c.tickCount + PAUSE; }
        else {
            if (!nothing) barren = 0;
            tries.merge(crystal.getUUID(), 1, Integer::sum);
        }
        event("end_crystal_cage_failed", why);
        release();
        // A foot looked for and not found is kept for the same cell (CompanionPillarPlan.planCellColumn): from the ground it is another matter.
        if (nothing && !c.temporaryPillar.isRecovering()) c.temporaryPillar.requestCleanup();
    }

    /** Leaves the cage: his column comes down with him, the crystal waits for the next look. */
    void release() {
        hurtFor = null;
        if (crystal == null) return;
        crystal = null;
        breaking.reset();
        c.putToolAway();
        if (raising && c.temporaryPillar.isActive() && !c.temporaryPillar.isRecovering()) c.temporaryPillar.requestCleanup();
        raising = false;
    }

    /** The player's order: every cage is tried anew. */
    void ordered() { tries.clear(); barren = restUntil = turn = 0; }

    /** The fight is over. */
    void newFight() { release(); opened.clear(); ordered(); }

    private void event(String name, String why) {
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), name, "crystal", crystal.blockPosition().toShortString(), "from", c.blockPosition().toShortString(),
                "side", side, "ticks", worked, "try", tries.getOrDefault(crystal.getUUID(), 0), "reason", why);
    }

    String state() { return crystal == null ? "-" : crystal.blockPosition().toShortString() + " " + side + " " + worked + " tries " + tries + " column " + c.temporaryPillar.supportCount() + " " + c.temporaryPillar.failureReason(); }
}
