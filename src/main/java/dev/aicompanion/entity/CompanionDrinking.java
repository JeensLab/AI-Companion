package dev.aicompanion.entity;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.phys.Vec3;

/**
 * He drinks the potions he has (issue 312), for real: the time of a meal (the same {@code eatTicks} and {@code eating}, so whatever
 * waits for his meal waits for his drink), the pace of a player with an item in use, no blow, bow or shield, the bottle stays. A reflex
 * of flight puts the bottle away: it wants his legs at their full pace. By himself only healing, badly hurt with a foe about, and fire
 * resistance while he burns with no water at hand; never on a trip into the mine. By word strength too. Not saved: a reload or
 * «стоп» in the middle of it leaves the potion in the bag. Splash and lingering bottles are never his to use.
 */
public final class CompanionDrinking {
    /** The kinds he knows, told by the effect in the bottle. The ids are those a potion is ordered by ({@code potion:healing}). */
    public enum Kind {
        HEALING(CompanionPotion.HEALING.gift(), "лечения", "лечение", MobEffects.HEAL),
        FIRE_RESISTANCE(CompanionPotion.FIRE_RESISTANCE.gift(), "огнестойкости", "огнестойкость", MobEffects.FIRE_RESISTANCE),
        STRENGTH(CompanionPotion.STRENGTH.gift(), "силы", "силу", MobEffects.DAMAGE_BOOST);

        final String id, genitive, drunk;
        final Holder<MobEffect> effect;

        Kind(String id, String genitive, String drunk, Holder<MobEffect> effect) { this.id = id; this.genitive = genitive; this.drunk = drunk; this.effect = effect; }

        public String id() { return id; }

        public static Kind byId(String id) {
            for (Kind kind : values()) if (kind.id.equals(id)) return kind;
            return null;
        }

        /** A bottle to drink, of this effect, with nothing harmful in it (the turtle master slows). */
        boolean matches(ItemStack stack) {
            if (!stack.is(Items.POTION)) return false;
            boolean has = false;
            for (MobEffectInstance inside : stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects()) {
                if (inside.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) return false;
                has |= inside.getEffect().equals(effect);
            }
            return has;
        }
    }

    /** By himself he drinks healing at this health and below: four hearts. */
    static final float LOW = 8;
    /** A foe this near is a fight he is in. */
    private static final double FOE = 8;
    /** A fire that goes out sooner than this is not worth a bottle: the drink alone takes 32 ticks. */
    private static final int SHORT_FIRE = 60;
    /** A player's push with an item in use: a fifth of the key's (0.98), on the ground of his walk's 0.1. */
    private static final double SLOWED = .196, GROUND = .1 * SLOWED;
    /** In lava he drinks before he is out only with this much health: the slow wade of the drink costs some sixteen. */
    private static final float WADES_DRINKING = 16;
    /** After «стоп» he does not reach for a bottle by himself for this long. */
    private static final int LET_BE = 200;
    /** A lit fuse or lit TNT this near: the reflex of flight has not started yet, but will. */
    private static final double BLAST = 9;

    private final CompanionEntity c;
    boolean on = true;
    private long nextLook;
    private float healthBefore;

    CompanionDrinking(CompanionEntity c) { this.c = c; }

    public static void setOn(CompanionEntity c, boolean on) { c.meals.drinking.on = on; }

    boolean active() { return c.eatTicks > 0 && c.eating.is(Items.POTION); }

    /** By himself. Unhurt and not burning it costs two comparisons; else the bag is looked through four times a second. */
    boolean auto(ServerLevel level) {
        boolean burning = c.isOnFire() && !c.fireImmune(), low = c.getHealth() <= LOW;
        if (!on || !burning && !low || level.getGameTime() < nextLook) return false;
        nextLook = level.getGameTime() + 5;
        // ponytail: the mine keeps its own rules of healing and retreat; drinking there wants a night series first.
        if (c.work.expedition.active()) return false;
        ItemStack fire = burning && !c.hasEffect(MobEffects.FIRE_RESISTANCE) ? spare(Kind.FIRE_RESISTANCE) : ItemStack.EMPTY;
        if (!fire.isEmpty() && fireWorthIt(level) && !blastNear(level) && !legsTaken(fire, c.getHealth())) { start(fire); return true; }
        ItemStack healing = low ? spare(Kind.HEALING) : ItemStack.EMPTY;
        if (healing.isEmpty() || !foeAbout(level) || blastNear(level) || legsTaken(healing, c.getHealth())) return false;
        start(healing);
        return true;
    }

    /** A bottle he may take by himself: none while he holds no more of the kind than he brewed for the player and still owes. */
    private ItemStack spare(Kind kind) {
        CompanionPotion brewed = CompanionPotion.valueOf(kind.name());
        int promised = c.work.brewing.promised(brewed);
        return promised > 0 && c.work.brewing.held(brewed) <= promised ? ItemStack.EMPTY : best(kind);
    }

    private boolean blastNear(ServerLevel level) {
        var about = c.getBoundingBox().inflate(BLAST);
        return !level.getEntitiesOfClass(Creeper.class, about, creeper -> creeper.isAlive() && CompanionCreeperGuard.lit(creeper)).isEmpty()
                || !level.getEntitiesOfClass(PrimedTnt.class, about).isEmpty();
    }

    /** A reflex of flight runs: it has his legs and needs their full pace. */
    private boolean legsTaken(ItemStack bottle, float health) {
        boolean wadesDrinking = Kind.FIRE_RESISTANCE.matches(bottle) && health > WADES_DRINKING;
        return c.goalSelector().getAvailableGoals().stream().filter(WrappedGoal::isRunning).map(WrappedGoal::getGoal).anyMatch(goal ->
                goal instanceof CompanionCreeperGuard.GuardGoal || goal instanceof CompanionTntFlee.FleeGoal || goal instanceof CompanionFangStep.StepGoal || goal instanceof CompanionEntityGoals.DragonBreathGoal
                        || goal instanceof CompanionEntityGoals.BreatheGoal || goal instanceof CompanionExtinguish || goal instanceof CompanionLavaExit && !wadesDrinking);
    }

    /** Another goal walks him somewhere he means to be: he drinks on the way, with no step of the drink's own. */
    private boolean walkedElsewhere() {
        return c.goalSelector().getAvailableGoals().stream().filter(WrappedGoal::isRunning).map(WrappedGoal::getGoal).anyMatch(goal ->
                goal instanceof CompanionCover || goal instanceof CompanionHighGround || goal instanceof CompanionCombat.StepOffGoal
                        || goal instanceof CompanionWaterExit || goal instanceof CompanionLavaExit);
    }

    /** His walk while he drinks is a player's with an item in use, whatever goal walks him (CompanionEntity.travel). */
    Vec3 slowed(Vec3 input) {
        if (!active()) return input;
        double most = c.isInWater() || c.isInLava() ? SLOWED : GROUND / Math.max(GROUND, c.getSpeed()), asked = Math.hypot(input.x, input.z);
        return asked <= most ? input : new Vec3(input.x * most / asked, input.y, input.z * most / asked);
    }

    private boolean fireWorthIt(ServerLevel level) {
        if (c.isInLava()) return true;
        // In the air no way to water is found: he looks again on the ground.
        if (!c.onGround() || c.getRemainingFireTicks() <= SHORT_FIRE || c.waterBucket.extinguishOn && c.waterBucket.canDouseHere(level)) return false;
        // Water he would run to puts him out: none with «Тушиться при возгорании» off, or with no way to it.
        return !new CompanionExtinguish(c).wouldRun(level);
    }

    /**
     * A foe within {@link #FOE}: any enemy of the game that is after him or the player, a flying one too (a phantom, a ghast, the
     * dragon are no Monster), and the strikers about that his step back minds. A calm neutral and another's foe are none.
     */
    private boolean foeAbout(ServerLevel level) {
        var owner = c.getOwnerPlayer();
        for (Mob foe : level.getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(FOE), mob -> mob.isAlive() && mob instanceof Enemy
                // The smallest green slime is one too, and harms nobody.
                && (!(mob instanceof Slime) || CompanionCombat.hostile(mob)))) {
            // To its body, not to its middle: the dragon is eight blocks to a side.
            if (foe.getBoundingBox().distanceToSqr(c.position()) > FOE * FOE) continue;
            LivingEntity after = foe.getTarget();
            if (foe == c.getTarget() || foe instanceof EnderDragon
                    || foe == c.getLastHurtByMob() && c.tickCount - c.getLastHurtByMobTimestamp() < 60
                    || owner != null && foe == owner.getLastHurtByMob() && owner.tickCount - owner.getLastHurtByMobTimestamp() < 60
                    || after != null && (after == c || after == owner) && c.hasLineOfSight(foe)) return true;
        }
        return c.combat.footwork.near(level, FOE);
    }

    /** «Выпей зелье …»: from his own bag; what is the player's or meant for them stays. */
    CompanionActionResult order(String item) {
        Kind kind = Kind.byId(item);
        if (kind == null) return CompanionActionResult.blocked("Пью только зелья лечения, огнестойкости и силы.");
        String potion = "зелье " + kind.genitive;
        if (active()) {
            if (!kind.matches(c.eating)) return CompanionActionResult.blocked("Сначала допью это.");
            c.meals.awaitOrder();
            return CompanionActionResult.accepted("Уже пью " + potion + ".");
        }
        if (c.inventoryViewers > 0) return CompanionActionResult.blocked("Закрой мою сумку, тогда выпью.");
        if (kind == Kind.HEALING && c.getHealth() >= c.getMaxHealth()) return CompanionActionResult.ok("Я целый, " + potion + " приберегу.");
        if (kind != Kind.HEALING && c.hasEffect(kind.effect)) return CompanionActionResult.ok("Зелье " + kind.genitive + " ещё действует.");
        ItemStack found = best(kind);
        if (found.isEmpty()) {
            for (ItemStack stack : c.companionInventory) if (kind.matches(stack)) return CompanionActionResult.blocked("Это " + potion + " для тебя, сам не выпью.");
            return CompanionActionResult.blocked("У меня нет зелья " + kind.genitive + ".");
        }
        if (legsTaken(found, c.getHealth())) return CompanionActionResult.blocked("Сейчас не до зелья, сперва спасусь.");
        c.meals.awaitOrder();
        start(found);
        return CompanionActionResult.accepted("Пью " + potion + ".");
    }

    /** His own bottle of the kind; of healing the one that closes the wound with the least left over. */
    private ItemStack best(Kind kind) {
        ItemStack best = ItemStack.EMPTY;
        float missing = c.getMaxHealth() - c.getHealth(), bestScore = -Float.MAX_VALUE;
        for (ItemStack stack : c.companionInventory) {
            if (!kind.matches(stack) || c.carriedForPlayer(stack) || c.forPlayer.playersFood(stack) || c.work.handOver.givingAll()) continue;
            int amplifier = 0;
            for (MobEffectInstance inside : stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects())
                if (inside.getEffect().equals(kind.effect)) amplifier = inside.getAmplifier();
            float heals = 4 << amplifier, score = heals >= missing ? 1000 - (heals - missing) : heals;
            if (score > bestScore) { bestScore = score; best = stack; }
        }
        return best;
    }

    private void start(ItemStack potion) {
        c.eating = potion.copyWithCount(1); c.eatTicks = CompanionEntity.EAT_TICKS;
        healthBefore = c.getHealth();
        if (c.isUsingItem()) c.stopUsingItem();
        c.combat.footwork.begin();
        c.animateAction(4, c.blockPosition(), c.eating);
    }

    /** Each tick of the drink: the bottle at his mouth, a step back from the foe on him. */
    void tick(ServerLevel level) {
        if (legsTaken(c.eating, healthBefore)) { putAway(); return; }
        c.eatTicks--;
        if (c.eatTicks % 4 == 0) c.playSound(SoundEvents.GENERIC_DRINK, .5F, .9F + c.getRandom().nextFloat() * .2F);
        if (c.eatTicks > 0 && c.eatTicks % 8 == 0) c.animateAction(4, c.blockPosition(), c.eating);
        if (!walkedElsewhere()) c.combat.footwork.withdraw(level);
        if (c.eatTicks == 0) finish();
    }

    private void finish() {
        ItemStack drunk = c.eating;
        c.eating = ItemStack.EMPTY;
        Kind kind = null;
        for (Kind each : Kind.values()) if (kind == null && each.matches(drunk)) kind = each;
        CompanionPotion brewed = kind == null ? null : CompanionPotion.valueOf(kind.name());
        // The last ones he holds are the player's: drunk on a word only, and said so.
        boolean theirs = brewed != null && c.work.brewing.promised(brewed) >= c.work.brewing.held(brewed) && c.work.brewing.held(brewed) > 0;
        for (ItemStack stack : c.companionInventory) if (kind != null && ItemStack.isSameItemSameComponents(stack, drunk)) {
            stack.shrink(1); c.setChanged();
            // As a player's drink (PotionItem.finishUsingItem): instant health at once, the rest as effects, the bottle left.
            for (MobEffectInstance inside : drunk.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects()) {
                if (inside.getEffect().value().isInstantenous()) inside.getEffect().value().applyInstantenousEffect(c, c, c, inside.getAmplifier(), 1);
                else c.addEffect(new MobEffectInstance(inside));
            }
            ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
            c.storeLoot(bottle);
            if (!bottle.isEmpty()) c.spawnAtLocation(bottle, .5F);
            dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), "companion_drank", "entity", c.getUUID(),
                    "potion", kind.id, "health", c.getHealth());
            c.observeEvent("eat", "Выпил зелье " + kind.genitive + ".");
            String owed = theirs ? " Это было из сваренных для тебя, осталось " + c.work.brewing.promised(brewed) + "." : "";
            if (!c.meals.answerOrder(CompanionActionResult.ok("Выпил зелье " + kind.genitive + ": здоровье " + CompanionEating.health(healthBefore) + " → "
                    + CompanionEating.health(c.getHealth()) + " из " + CompanionEating.health(c.getMaxHealth()) + "." + owed)
                    .withEvidence(new CompanionActionResult.Evidence(0, "drink_potion", BuiltInRegistries.ITEM.getKey(drunk.getItem()).toString(), 1, null, null, null)))
                    && c.talksOnOwn()) c.autonomySay("Выпил " + kind.drunk + ".", false);
            return;
        }
        c.meals.answerOrder(CompanionActionResult.failed("Не вышло выпить: зелье пропало из сумки."));
    }

    /** «Стоп»: the bottle is put away undrunk, and stays put away for a while. */
    void drop() {
        if (!active()) return;
        nextLook = c.level().getGameTime() + LET_BE;
        putAway();
    }

    private void putAway() {
        c.eatTicks = 0; c.eating = ItemStack.EMPTY;
        c.meals.answerOrder(CompanionActionResult.cancelled("Не стал допивать, зелье цело."));
    }
}
