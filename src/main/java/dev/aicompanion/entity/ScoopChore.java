package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** scoop_mob: a fish under open water is scooped alive into his bucket of water, as a player does. */
final class ScoopChore implements Chore {
    private final CompanionChores ctx;
    /** The mob he swims to, since when he got no nearer, and animals he found no way to. */
    private UUID target;
    private long since;
    private double best;
    private final Set<UUID> passed = new HashSet<>();

    ScoopChore(CompanionChores ctx) { this.ctx = ctx; }

    @Override public boolean accepts(Item item) { return CompanionChores.CATCHES.containsKey(item); }

    @Override
    public void begin() {
        passed.clear();
        release();
    }

    @Override public void release() { target = null; }

    @Override public String jobName() { return "ловля в ведро"; }

    @Override
    public Mob dive() {
        CompanionEntity c = ctx.c();
        return target != null && c.level() instanceof ServerLevel level && level.getEntity(target) instanceof Mob mob ? mob : null;
    }

    @Override
    public void tick(ServerLevel level) {
        CompanionEntity c = ctx.c();
        int got = ctx.got();
        if (ctx.w().items.countCarried(Items.WATER_BUCKET) == 0) { ctx.end(CompanionActionResult.blocked("Ведра воды нет: черпать нечем." + ctx.part(got))); return; }
        CompanionChores.Catch caught = CompanionChores.CATCHES.get(ctx.item());
        // A pufferfish stings whoever comes near: hurt, he does not go (as he does not go striking first, CompanionMobDrops).
        if (caught.kind() == EntityType.PUFFERFISH && c.getHealth() <= CompanionCreeperGuard.FIGHT_HEALTH) { ctx.end(CompanionActionResult.blocked("Я ранен: к иглобрюху сейчас не полезу, он жалит. Поем — тогда." + ctx.part(got))); return; }
        long now = level.getGameTime();
        Mob mob = target != null && level.getEntity(target) instanceof Mob found && CompanionChores.scoopable(c, level, caught.kind(), found) ? found : null;
        if (mob == null) {
            release();
            mob = CompanionChores.swimmers(c, level, caught.kind(), passed).stream().min(Comparator.comparingDouble(c::distanceToSqr)).orElse(null);
            if (mob == null) { ctx.out(got, passed.isEmpty() ? "Рядом нет " + caught.whom() + " под открытой водой." : "Вижу, кого черпать, но добраться не смог."); return; }
            target = mob.getUUID(); since = now; best = Double.MAX_VALUE;
        }
        double distance = mob.getBoundingBox().distanceToSqr(c.getEyePosition());
        // A player's bucket reaches what his eye sees, not a fish behind the glass of a pond or a block of the bank.
        if (distance > CompanionChores.REACH * CompanionChores.REACH || !c.hasLineOfSight(mob)) {
            if (distance + .05 < best) { best = distance; since = now; }
            if (now - since > (c.isInWater() ? CompanionMobDrops.SWIM_STALL : CompanionChores.STALL)) { passed.add(target); c.getNavigation().stop(); release(); return; }
            c.workStatus("Ловлю в ведро.");
            // In the water with it he swims straight at it (as for a fish to fight, CompanionMobDrops.watch): a route would pull him
            // back to the surface over it. Not against the way up: with his air short the swim for air has him. Also out of sight
            // (round a pillar of the bed): he swims on to it, and behind glass the stall gives it up.
            if (mob.isInWater() && c.isInWater()) {
                c.getNavigation().stop();
                if (c.getAirSupply() > c.getMaxAirSupply() / 2) CompanionMobDrops.swimAt(c, mob);
            } else if (CompanionMobDrops.wade(ctx.w(), level, mob) != CompanionTravel.Step.WALKING) c.travel().reset();
            return;
        }
        c.getNavigation().stop();
        c.getLookControl().setLookAt(mob, 30, 30);
        ItemStack water = ctx.w().items.takeCarried(Items.WATER_BUCKET, 1);
        c.animateAction(3, mob.blockPosition(), water);
        Bucketable kept = (Bucketable) mob;
        ItemStack full = kept.getBucketItemStack();
        kept.saveToBucketTag(full);
        mob.playSound(kept.getPickupSound(), 1F, 1F);
        mob.discard();
        c.storeLoot(full);
        c.setChanged();
        ctx.w().cooldown = 8;
        release();
    }
}
