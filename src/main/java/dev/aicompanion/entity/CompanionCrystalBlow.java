package dev.aicompanion.entity;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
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
    /** This far off where he found no way to a column's foot, there may be one. */
    private static final int OFF_THE_PLACE = 16;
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
    private int worked, rise;
    private boolean raising, forWantOfArrows, toldAway, toldClimb;
    private final Map<UUID, Integer> tries = new HashMap<>();
    /** Columns he could not so much as begin, by where he stood then: no try at the crystal, and tried again from elsewhere. */
    private final Map<BlockPos, BlockPos> noWay = new HashMap<>();
    /** A column's cell and the blocks it takes. */
    private record Foot(BlockPos at, int rise) { }

    CompanionCrystalBlow(CompanionEntity c) { this.c = c; }

    /** Whether he may still be at this work: «жди» and «охраняй» end it, and so do the switches. */
    boolean allowed() { return on && c.buildWay() && c.following; }

    /** At a crystal now. */
    boolean working() { return crystal != null && crystal.isAlive(); }
    EndCrystal crystal() { return crystal; }
    /** He took it up with no arrow to shoot: with arrows again, shooting comes first. */
    boolean forWantOfArrows() { return forWantOfArrows; }
    /** The column standing is his own way to a crystal, and no order of the player runs beside it. */
    boolean climbing() { return working() && raising && !c.gatheringLogs && !c.gatheringDirt && !c.work.isActive() && !c.temporaryPillar.isRecovering(); }

    /** Takes the nearest of these he can break by hand now; false when there is none. */
    boolean take(ServerLevel level, List<EndCrystal> open) {
        if (!allowed() || c.temporaryPillar.isActive()) return false;
        for (EndCrystal one : open.stream().sorted(Comparator.comparingDouble(c::distanceToSqr)).toList()) {
            Foot foot = column(level, one);
            if (foot == null || foot.rise() > carried() || !sound(foot) || dragonBy(level, foot.at(), DRAGON_FAR)) continue;
            crystal = one;
            cell = foot.at();
            rise = foot.rise();
            worked = 0;
            forWantOfArrows = !c.archery.armed();
            event("end_crystal_by_hand", "");
            return true;
        }
        return false;
    }

    /** True the first time in a fight: the word that he climbs is said once, however often he has to begin again. */
    boolean firstClimb() {
        boolean first = !toldClimb;
        toldClimb = true;
        return first;
    }

    /** One of these he could break once the dragon is away or his wounds are better: nothing to leave to the player yet. */
    boolean waits(ServerLevel level, List<EndCrystal> open) {
        return allowed() && open.stream().anyMatch(one -> {
            Foot foot = column(level, one);
            return foot != null && foot.rise() <= carried() && (!sound(foot) || dragonBy(level, foot.at(), DRAGON_FAR));
        });
    }

    /** Whether there is a column to one of these that his blocks are enough for, for the answer to an order. */
    boolean could(ServerLevel level, List<EndCrystal> open) {
        return on && c.buildWay() && open.stream().anyMatch(one -> {
            Foot foot = column(level, one);
            return foot != null && foot.rise() <= carried();
        });
    }

    /** «А дашь кирку…», «…ещё блоки на столб: 5…»: only what he lacks for the nearest to enough of these, or nothing. */
    String wants(ServerLevel level, List<EndCrystal> open) {
        if (!allowed()) return "";
        int least = Integer.MAX_VALUE;
        for (EndCrystal one : open) {
            Foot foot = column(level, one);
            if (foot != null && foot.rise() > carried()) least = Math.min(least, foot.rise());
        }
        if (least == Integer.MAX_VALUE) return "";
        boolean pickaxe = CompanionPillarPlan.hasPickaxe(c.temporaryPillar);
        // With no pickaxe only dirt counts as carried: the stone in his bag is enough the moment he has one.
        int missing = least - (pickaxe ? carried() : blocks());
        if (missing <= 0) return "А дашь кирку — залезу и разобью вплотную.";
        return "А дашь " + (pickaxe ? "ещё " : "кирку и ") + "блоки на столб: " + missing + " (камень Края сойдёт) — разобью вплотную.";
    }

    /** All in his hands and bag that would go under his feet with a pickaxe at hand. */
    private int blocks() {
        int count = 0;
        List<ItemStack> held = new ArrayList<>(List.of(c.getMainHandItem(), c.getOffhandItem()));
        for (int slot = 0; slot < c.getContainerSize(); slot++) held.add(c.getItem(slot));
        for (ItemStack stack : held)
            if (stack.getItem() instanceof BlockItem item && (CompanionPillarPlan.isSoilBlock(item.getBlock()) || item.getBlock() == Blocks.END_STONE)) count += stack.getCount();
        return count;
    }

    /**
     * The cell his feet are to be in: two under the crystal, within a blow of it, over ground, clear all the way up, and no higher than
     * he would live through a fall from. The farthest from the crystal of those, the pillar the more between; then the nearest to him.
     * Null with a pillar too wide or too high, one tried enough, or one in iron bars, opened or not: a blow would go through the corner
     * ones, and those are the cage's.
     */
    private Foot column(ServerLevel level, EndCrystal one) {
        int tried = tries.getOrDefault(one.getUUID(), 0);
        if (tried >= TRIES || CompanionCrystalCage.caged(level, one)) return null;
        int highest = highest(c.getMaxHealth());
        BlockPos under = one.blockPosition().below(UNDER);
        AABB box = one.getBoundingBox();
        List<Foot> feet = new ArrayList<>();
        for (BlockPos at : BlockPos.betweenClosed(under.offset(-AROUND, 0, -AROUND), under.offset(AROUND, 0, AROUND))) {
            if (away(box, at) > REACH - SPARE) continue;
            BlockPos from = noWay.get(at);
            if (from != null && c.blockPosition().closerThan(from, OFF_THE_PLACE)) continue;
            int height = height(level, at, highest);
            if (height > 0) feet.add(new Foot(at.immutable(), height));
        }
        feet.sort(Comparator.<Foot>comparingDouble(foot -> -away(box, foot.at())).thenComparingDouble(foot -> c.distanceToSqr(foot.at().getBottomCenter())));
        return feet.isEmpty() ? null : feet.get(tried % feet.size());
    }

    private double away(AABB box, BlockPos feet) { return Math.sqrt(box.distanceToSqr(feet.getBottomCenter().add(0, c.getEyeHeight(), 0))); }

    /** The blocks a column takes to have him stand in this cell, or -1: no ground within {@code most} of them, or something in the way. */
    private static int height(ServerLevel level, BlockPos feet, int most) {
        if (!clear(level, feet) || !clear(level, feet.above())) return -1;
        BlockPos.MutableBlockPos floor = feet.below().mutable();
        for (int height = 0; height <= most; height++, floor.move(0, -1, 0))
            if (!clear(level, floor)) return level.getFluidState(floor).isEmpty() ? height : -1;
        return -1;
    }

    private static boolean clear(ServerLevel level, BlockPos pos) {
        return level.getFluidState(pos).isEmpty() && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    /** Health for the fight, and enough of it for this column. */
    private boolean sound(Foot foot) {
        return c.getHealth() >= Math.min(c.getMaxHealth(), CompanionDragonBlade.RESUME_HEALTH) && foot.rise() <= highest(c.getHealth());
    }

    /** The highest column a head's blow through his armour and the fall off it (its height less three) leave him alive from. */
    private int highest(float health) {
        float blow = CombatRules.getDamageAfterAbsorb(c, HEAD_BLOW, c.damageSources().mobAttack(c), c.getArmorValue(), (float) c.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        return (int) Math.floor(health - blow - SPARE_HEALTH) + 3;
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
        // Waiting on top for one of his own to step away costs the crystal nothing.
        if (!c.dragonBreath.ram.on() && !(held && c.temporaryPillar.onTop()) && ++worked > LONGEST) { failed("time"); return false; }
        // By the clock, not by the work counted. Neither is a failed try: he goes up again once it is away, or he is better.
        if (c.tickCount % DRAGON_LOOK == 0) {
            if (dragonBy(level, cell, DRAGON_NEAR)) {
                if (!toldAway) { toldAway = true; c.endCrystals.say("Дракон рядом — слезаю, пережду."); }
                event("end_crystal_by_hand_dragon", "");
                release();
                return false;
            }
            if (rise > highest(c.getHealth())) {
                event("end_crystal_by_hand_hurt", "");
                release();
                return false;
            }
        }
        raising = true;
        CompanionPillar.Outcome outcome = c.temporaryPillar.tickUnder(cell, c.temporaryPillar.waySpan());
        if (outcome == CompanionPillar.Outcome.FAILED) {
            // No block laid: no way to its foot from here. Another cell, or the same from another place.
            if (c.temporaryPillar.supportCount() == 0) {
                noWay.put(cell, c.blockPosition());
                event("end_crystal_by_hand_no_way", c.temporaryPillar.failureReason());
                release();
            } else failed(c.temporaryPillar.failureReason());
            return false;
        }
        if (outcome != CompanionPillar.Outcome.READY) return false;
        c.getNavigation().stop();
        c.lookAt(EntityAnchorArgument.Anchor.EYES, crystal.getBoundingBox().getCenter());
        if (held) return false;
        if (c.equipment.hasMeleeWeapon() && !CompanionEquipment.isMelee(c.getMainHandItem())) { c.equipment.takeMelee(); return false; }
        if (crystal.getBoundingBox().distanceToSqr(c.getEyePosition()) > REACH * REACH) { failed("reach"); return false; }
        // No blow through a block, as a player's: the line from his eyes to the nearest of it.
        AABB box = crystal.getBoundingBox();
        Vec3 eye = c.getEyePosition(), nearest = new Vec3(Math.clamp(eye.x, box.minX, box.maxX), Math.clamp(eye.y, box.minY, box.maxY), Math.clamp(eye.z, box.minZ, box.maxZ));
        if (level.clip(new ClipContext(eye, nearest, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c)).getType() != HitResult.Type.MISS) { failed("blocked"); return false; }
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
    void ordered() { tries.clear(); noWay.clear(); }

    /** The fight is over. */
    void newFight() { release(); tries.clear(); noWay.clear(); toldAway = toldClimb = false; }

    /** The player's switch, sent by the client like the others. */
    void setOn(boolean on) { this.on = on; }

    private void event(String name, String why) {
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), name, "crystal", crystal.blockPosition().toShortString(), "from", c.blockPosition().toShortString(),
                "column", cell.toShortString(), "ticks", worked, "health", c.getHealth(), "reason", why);
    }

    String state() { return crystal == null ? "-" : crystal.blockPosition().toShortString() + " at " + cell.toShortString() + " " + worked + " tries " + tries + " column " + c.temporaryPillar.supportCount() + " " + c.temporaryPillar.failureReason(); }
}
