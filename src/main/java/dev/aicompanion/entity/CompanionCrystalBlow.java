package dev.aicompanion.entity;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A crystal of the End no arrow of his is for (issue 388): a column of his own blocks up beside its pillar, and one blow of a player's
 * reach from two blocks under the crystal. The bedrock it stands on is then between its middle and every point of his body, so the blast
 * costs him the game's least one health. Shooting stays first ({@link CompanionEndCrystals}); caged ones are the cage's.
 * <p>
 * The dragon is what kills here: its head hits for 10 a block round it, its wings for 5 and push some eleven blocks to a side
 * (EnderDragon.aiStep), and either throws him off. Circling, it keeps to a ring of radius 60 round pillars at 42, out of his reach; a
 * strafe at the player or its way down to the portal crosses them at no time that can be told ahead. So no column is raised that a head's
 * blow and the fall off it would not leave him alive from, and with the dragon near he comes down.
 */
final class CompanionCrystalBlow {
    /** His feet are this far under the crystal's: the top of his body below the face of the bedrock the blast starts on. */
    private static final int UNDER = 2;
    /** His column is looked for this many cells round the crystal: the widest pillar a blow gets past has its corner cell here. */
    private static final int AROUND = 3;
    /** A blow's reach (isWithinMeleeAttackRange), and what a column keeps of it to spare: he is not steered to the middle to a hair. */
    private static final double REACH = 3, SPARE = .1;
    /** Columns raised at one crystal, each at another cell, and ticks at it in all. */
    private static final int TRIES = 3, LONGEST = 20 * 150, DRAGON_LOOK = 10;
    /**
     * A dragon nearer than the first to the top of the column: no climb is begun; nearer than the second, he comes down. The gap keeps
     * one pass from sending him up and down. Its blows reach some eleven blocks, and it flies some ten a second.
     */
    private static final double DRAGON_FAR = 48, DRAGON_NEAR = 28;
    /** Its head's blow (EnderDragon.hurt), and what is to be left of him after it and the fall. */
    private static final float HEAD_BLOW = 10, SPARE_HEALTH = 2;

    private final CompanionEntity c;
    private boolean on = true;
    private EndCrystal crystal;
    private BlockPos cell;
    private int worked;
    private boolean raising, forWantOfArrows, toldAway;
    private final Map<UUID, Integer> tries = new HashMap<>();

    CompanionCrystalBlow(CompanionEntity c) { this.c = c; }

    /** At a crystal now. */
    boolean working() { return crystal != null && crystal.isAlive(); }
    EndCrystal crystal() { return crystal; }
    /** He took it up with no arrow to shoot: with arrows again, shooting comes first. */
    boolean forWantOfArrows() { return forWantOfArrows; }
    /** The column standing is his own way to a crystal, and no order of the player runs beside it. */
    boolean climbing() { return working() && raising && !c.gatheringLogs && !c.gatheringDirt && !c.work.isActive() && !c.temporaryPillar.isRecovering(); }

    /** Takes the nearest of these he can break by hand now; false when there is none. */
    boolean take(ServerLevel level, List<EndCrystal> open) {
        if (!on || !c.buildWay() || !c.following || c.temporaryPillar.isActive()) return false;
        for (EndCrystal one : open.stream().sorted(Comparator.comparingDouble(c::distanceToSqr)).toList()) {
            BlockPos at = column(level, one);
            if (at == null || height(level, at) > carried() || !sound(level, at) || dragonBy(level, at, DRAGON_FAR)) continue;
            crystal = one;
            cell = at;
            worked = 0;
            forWantOfArrows = !c.archery.armed();
            event("end_crystal_by_hand", "");
            return true;
        }
        return false;
    }

    /** One of these he could break once the dragon is away or his wounds are better: nothing to leave to the player yet. */
    boolean waits(ServerLevel level, List<EndCrystal> open) {
        return on && c.buildWay() && c.following && open.stream().anyMatch(one -> {
            BlockPos at = column(level, one);
            return at != null && height(level, at) <= carried() && (!sound(level, at) || dragonBy(level, at, DRAGON_FAR));
        });
    }

    /** «Дашь блоки на столб: 12 — разобью вплотную.» when blocks are all he lacks for one of these, or nothing. */
    String wants(ServerLevel level, List<EndCrystal> open) {
        if (!on || !c.buildWay() || !c.following) return "";
        int least = Integer.MAX_VALUE;
        for (EndCrystal one : open) {
            BlockPos at = column(level, one);
            if (at != null && height(level, at) > carried()) least = Math.min(least, height(level, at));
        }
        if (least == Integer.MAX_VALUE) return "";
        return "А дашь " + (CompanionPillarPlan.hasPickaxe(c.temporaryPillar) ? "" : "кирку и ") + "блоки на столб: " + least + " (камень Края сойдёт) — разобью вплотную.";
    }

    /**
     * The cell his feet are to be in: two under the crystal, within a blow of it, over ground, clear all the way up. The farthest from
     * the crystal of those, the pillar the more between; then the nearest to him. Null with a pillar too wide, or one tried enough.
     */
    private BlockPos column(ServerLevel level, EndCrystal one) {
        int tried = tries.getOrDefault(one.getUUID(), 0);
        if (tried >= TRIES) return null;
        BlockPos under = one.blockPosition().below(UNDER);
        AABB box = one.getBoundingBox();
        List<BlockPos> cells = BlockPos.betweenClosedStream(under.offset(-AROUND, 0, -AROUND), under.offset(AROUND, 0, AROUND)).map(BlockPos::immutable)
                .filter(at -> away(box, at) <= REACH - SPARE && height(level, at) > 0 && survives(height(level, at), c.getMaxHealth()))
                .sorted(Comparator.<BlockPos>comparingDouble(at -> -away(box, at)).thenComparingDouble(at -> c.distanceToSqr(at.getBottomCenter()))).toList();
        return cells.isEmpty() ? null : cells.get(tried % cells.size());
    }

    private double away(AABB box, BlockPos feet) { return Math.sqrt(box.distanceToSqr(feet.getBottomCenter().add(0, c.getEyeHeight(), 0))); }

    /** The blocks a column takes to have him stand in this cell, or -1: no ground within a way's height, or something in the way. */
    private static int height(ServerLevel level, BlockPos feet) {
        if (!clear(level, feet) || !clear(level, feet.above())) return -1;
        BlockPos.MutableBlockPos floor = feet.below().mutable();
        for (int height = 0; height <= CompanionPillar.WAY_CEILING; height++, floor.move(0, -1, 0))
            if (!clear(level, floor)) return level.getFluidState(floor).isEmpty() ? height : -1;
        return -1;
    }

    private static boolean clear(ServerLevel level, BlockPos pos) {
        return level.getFluidState(pos).isEmpty() && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    /** Health for the fight, and enough of it for this column. */
    private boolean sound(ServerLevel level, BlockPos at) {
        return c.getHealth() >= Math.min(c.getMaxHealth(), CompanionDragonBlade.RESUME_HEALTH) && survives(height(level, at), c.getHealth());
    }

    /** A head's blow through his armour, then the fall off a column this high (its height less three), leaves him alive. */
    private boolean survives(int height, float health) {
        float blow = CombatRules.getDamageAfterAbsorb(c, HEAD_BLOW, c.damageSources().mobAttack(c), c.getArmorValue(), (float) c.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        return health - blow - Math.max(0, height - 3) >= SPARE_HEALTH;
    }

    /** The blocks for this column: with the End's stone, which no other column of his takes. */
    private int carried() { return c.temporaryPillar.soilCarriedUnder(); }

    private static boolean dragonBy(ServerLevel level, BlockPos top, double range) {
        for (EnderDragon dragon : level.getDragons()) if (dragon.isAlive() && dragon.distanceToSqr(Vec3.atBottomCenterOf(top)) < range * range) return true;
        return false;
    }

    /** True once the crystal is broken. With {@code held} (someone of his own is by it) he stands on his column and waits. */
    boolean tick(ServerLevel level, boolean held) {
        if (c.temporaryPillar.isRecovering()) return false;
        if (!c.dragonBreath.ram.on() && ++worked > LONGEST) { failed("time"); return false; }
        // Not a failed try: he goes up again once it is away.
        if (worked % DRAGON_LOOK == 0 && dragonBy(level, cell, DRAGON_NEAR)) {
            if (!toldAway) { toldAway = true; c.endCrystals.say("Дракон рядом — слезаю, пережду."); }
            event("end_crystal_by_hand_dragon", "");
            release();
            return false;
        }
        raising = true;
        CompanionPillar.Outcome outcome = c.temporaryPillar.tickUnder(cell, c.temporaryPillar.waySpan());
        if (outcome == CompanionPillar.Outcome.FAILED) { failed(c.temporaryPillar.failureReason()); return false; }
        if (outcome != CompanionPillar.Outcome.READY) return false;
        c.getNavigation().stop();
        c.lookAt(EntityAnchorArgument.Anchor.EYES, crystal.getBoundingBox().getCenter());
        if (held) return false;
        if (c.equipment.hasMeleeWeapon() && !CompanionEquipment.isMelee(c.getMainHandItem())) { c.equipment.takeMelee(); return false; }
        if (crystal.getBoundingBox().distanceToSqr(c.getEyePosition()) > REACH * REACH) { failed("reach"); return false; }
        // The game's own measure of what of him the blast sees: not struck unless none of him.
        Vec3 blast = crystal.position();
        if (Explosion.getSeenPercent(blast, c) > 0) { failed("exposed"); return false; }
        event("end_crystal_struck", "");
        c.doHurtTarget(crystal);
        release();
        return true;
    }

    private void failed(String why) {
        tries.merge(crystal.getUUID(), 1, Integer::sum);
        event("end_crystal_by_hand_failed", why);
        release();
    }

    /** Leaves the crystal: his column comes down with him. */
    void release() {
        if (crystal == null) return;
        crystal = null;
        if (raising && c.temporaryPillar.isActive() && !c.temporaryPillar.isRecovering()) c.temporaryPillar.requestCleanup();
        raising = false;
    }

    /** The player's order: every crystal is tried anew. */
    void ordered() { tries.clear(); }

    /** The fight is over. */
    void newFight() { release(); tries.clear(); toldAway = false; }

    /** The player's switch, sent by the client like the others. */
    void setOn(boolean on) { this.on = on; }

    private void event(String name, String why) {
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), name, "crystal", crystal.blockPosition().toShortString(), "from", c.blockPosition().toShortString(),
                "column", cell.toShortString(), "ticks", worked, "health", c.getHealth(), "reason", why);
    }

    String state() { return crystal == null ? "-" : crystal.blockPosition().toShortString() + " at " + cell.toShortString() + " " + worked + " tries " + tries + " column " + c.temporaryPillar.supportCount() + " " + c.temporaryPillar.failureReason(); }
}
