package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Arrows kept for the End. The bow stays his as ever (CompanionArchery) but in the one case known to be safe: the goal of the dragon is
 * unfinished (a deferred one is not), he is not in the End and has no more arrows than the goal gets him before it goes on
 * (CompanionMilestones.ARROWS_ENOUGH), and the foe is a plain one on foot that he can walk to, one of two at the most and no other
 * kind of foe in sight, with no danger to weigh, no edge or lava by either, and he above half his health. Anything else, or not known, is the bow.
 */
final class CompanionArrowSaving {
    private static final Set<EntityType<?>> PLAIN = Set.of(EntityType.ZOMBIE, EntityType.HUSK, EntityType.ZOMBIE_VILLAGER, EntityType.DROWNED,
            EntityType.PIGLIN, EntityType.ZOMBIFIED_PIGLIN, EntityType.SPIDER, EntityType.HOGLIN);
    /** Foes about him: more than two, or one that is not plain, and the bow. Looked for as far as CompanionDanger looks. */
    private static final int FEW = 2;
    private static final double ABOUT = 16;
    /** What he found of the foes about and of the ground is remembered so long; the bow once taken for a foe is kept so long, not to break off a draw. */
    private static final int LOOK_EVERY = 20, BOW_HELD = 60;
    /** Lava this near him or the foe: a blow knocks into it. A hoglin met with the blade two blocks from it had him in it 16 fights of 64, with the bow 3. */
    private static final int LAVA_NEAR = 4;
    /** A fall of four blocks or more hurts: the edge here. Footwork's own, for what kills, is far deeper. */
    private static final int DEEP = 4;

    private final CompanionEntity c;
    private final Map<LivingEntity, Look> looks = new WeakHashMap<>();
    private record Look(int until, boolean bow) { }
    private int aboutUntil;
    private boolean crowded;

    CompanionArrowSaving(CompanionEntity c) { this.c = c; }

    /** The arrows are kept from this foe: the sword for it. */
    boolean spares(LivingEntity foe) {
        if (!keeping()) return false;
        Look look = looks.get(foe);
        if (look != null && look.bow && c.tickCount < look.until) return false;
        ServerLevel level = (ServerLevel) c.level();
        boolean safe = plain(foe) && c.getHealth() > c.getMaxHealth() / 2 && !c.combat.standsGround(foe)
                && !c.combat.danger.outweighed() && !crowded(level) && reaches(level, foe);
        if (safe && (look == null || look.bow || c.tickCount >= look.until)) {
            safe = !edgeBy(level, c.position()) && !edgeBy(level, foe.position());
            if (safe) looks.put(foe, new Look(c.tickCount + LOOK_EVERY, false));
        }
        if (!safe) looks.put(foe, new Look(c.tickCount + BOW_HELD, true));
        return safe;
    }

    /** The cheap things that hold for every foe: on a mine trip and waiting for the player at a portal he fights as ever. */
    private boolean keeping() {
        if (c.level().dimension() == Level.END || !(c.level() instanceof ServerLevel level) || c.work.expedition.active() || c.firstThrough.waiting()) return false;
        var goal = CompanionAgendaData.get(level.getServer()).active(c.getOwnerId());
        // The one goal that ends with the dragon (Kind.DRAGON), by its name: the playbook is built anew on every look.
        if (goal == null || !goal.state().outstanding() || !goal.playbook().equals("defeat_ender_dragon")) return false;
        int arrows = 0;
        for (ItemStack stack : c.companionInventory) if (stack.is(net.minecraft.tags.ItemTags.ARROWS) && !c.carriedForPlayer(stack)) arrows += stack.getCount();
        return arrows <= CompanionMilestones.ARROWS_ENOUGH && c.equipment.hasMeleeWeapon();
    }

    private static boolean plain(LivingEntity foe) {
        if (!PLAIN.contains(foe.getType()) || foe.isBaby() || foe.isVehicle() || foe.isPassenger()) return false;
        if (foe.getType() == EntityType.PIGLIN) return foe.getMainHandItem().getItem() instanceof SwordItem;
        return foe.getType() != EntityType.DROWNED || !foe.isInWater() && !(foe.getMainHandItem().getItem() instanceof TridentItem);
    }

    /** More than {@link #FEW} foes he sees about him, flying ones too, or one that shoots, blows up or flies. */
    private boolean crowded(ServerLevel level) {
        if (c.tickCount >= aboutUntil) {
            aboutUntil = c.tickCount + LOOK_EVERY;
            crowded = false;
            int seen = 0;
            for (Mob mob : level.getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(ABOUT), mob -> mob.isAlive() && (mob instanceof Enemy || CompanionCombat.hostile(mob)))) {
                if (!c.combat.fairTarget(mob, c.combat.provokes(mob)) || !c.getSensing().hasLineOfSight(mob)) continue;
                if (!plain(mob) || ++seen > FEW) {
                    crowded = true;
                    break;
                }
            }
        }
        return crowded;
    }

    /**
     * In his reach, or the walk he is on already leads to it, or it stands on his level with floor all the straight way to it. No
     * search of a way is made for this: what is not known so is not reached.
     */
    private boolean reaches(ServerLevel level, LivingEntity foe) {
        if (c.isWithinMeleeAttackRange(foe)) return true;
        Path path = c.getNavigation().getPath();
        if (path != null && !path.isDone() && path.canReach() && path.getTarget().distManhattan(foe.blockPosition()) <= 1) return true;
        if (Math.abs(foe.getY() - c.getY()) > .6) return false;
        Vec3 from = c.position(), way = foe.position().subtract(from);
        int steps = (int) Math.ceil(way.horizontalDistance() * 2);
        for (int i = 1; i < steps; i++) {
            BlockPos feet = BlockPos.containing(from.x + way.x * i / steps, from.y + .001, from.z + way.z * i / steps);
            if (!open(level, feet) || !open(level, feet.above()) || level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty()) return false;
        }
        return true;
    }

    private static boolean open(ServerLevel level, BlockPos cell) {
        return level.getFluidState(cell).isEmpty() && level.getBlockState(cell).getCollisionShape(level, cell).isEmpty();
    }

    /** A drop or lava a blow would throw him or it into. */
    private static boolean edgeBy(ServerLevel level, Vec3 at) {
        if (CompanionFootwork.byTheBrink(level, at, DEEP)) return true;
        BlockPos feet = BlockPos.containing(at);
        for (BlockPos near : BlockPos.betweenClosed(feet.offset(-LAVA_NEAR, -2, -LAVA_NEAR), feet.offset(LAVA_NEAR, 1, LAVA_NEAR)))
            if (level.hasChunkAt(near) && level.getFluidState(near).is(FluidTags.LAVA)) return true;
        return false;
    }
}
