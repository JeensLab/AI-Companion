package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

final class CompanionEating {
    final CompanionEntity c;

    CompanionEating(CompanionEntity c) { this.c = c; }

    void tickEating() {
        if (!(c.level() instanceof ServerLevel serverLevel)) return;
        if (c.eatTicks > 0) {
            c.eatTicks--;
            if (c.eatTicks % 4 == 0) {
                c.playSound(net.minecraft.sounds.SoundEvents.GENERIC_EAT, .5F, .9F + c.getRandom().nextFloat() * .2F);
                var mouth = c.getEyePosition().add(c.getLookAngle().scale(.3)).add(0, -.15, 0);
                serverLevel.sendParticles(new net.minecraft.core.particles.ItemParticleOption(net.minecraft.core.particles.ParticleTypes.ITEM, c.eating),
                        mouth.x, mouth.y, mouth.z, 4, .08, .08, .08, .04);
            }
            if (c.eatTicks == 0) finishEating();
            return;
        }
        if (c.inventoryViewers > 0 || !c.isAlive()) return;
        float missing = c.getMaxHealth() - c.getHealth();
        // Fed, out of a fight for ten seconds: slowly better, as a player with a full stomach.
        if (missing >= 1 && c.satiety > 0 && c.tickCount - c.lastHurtTick > 200 && c.tickCount % 80 == 0) { c.heal(1); c.satiety--; }
        boolean expedition = c.work.expedition.active();
        // An empty stomach does not heal the wound by itself: the retreat's rest eats up to the fit health, however small the wound.
        boolean mends = c.work.expedition.retreating() && c.satiety <= 0 && c.getHealth() < CompanionExpeditionRetreat.FIT;
        // In his mine the meal does not wait: a loaf is five health in 32 ticks, as much as a zombie takes from him in that time, and the sword hand
        // is free while he eats (the mine probe: dead from 19 health in 100 ticks with sixteen loaves in the bag). Neither the twenty-tick beat
        // holds it nor a foe farther than a zombie's arm, and the next meal starts the tick this one ends, while the wound is below the line.
        boolean urgent = needsMealNow(serverLevel) || expedition && c.getHealth() <= EXPEDITION_EATS_BELOW;
        if (!urgent && (c.tickCount % 20 != 0 || missing < 4 && c.getHealth() > c.getMaxHealth() / 2 && !mends)) return;
        if (!urgent && c.getTarget() != null && c.getTarget().isAlive() && (expedition ? c.distanceToSqr(c.getTarget()) < ARMS_REACH_SQR : c.distanceToSqr(c.getTarget()) < 16 && c.getHealth() > 6)) return;
        ItemStack food = bestFood(missing);
        if (food.isEmpty()) return;
        c.eating = food.copyWithCount(1); c.eatTicks = CompanionEntity.EAT_TICKS;
        c.animateAction(4, c.blockPosition(), c.eating);
    }

    /** On an order or a goal he eats at this health whoever is near. */
    private static final float ORDER_EATS_BELOW = 10;

    /**
     * The meal that does not wait: a loaf is five health in 32 ticks, as much as a zombie takes from him in that time, and the sword hand
     * is free while he eats, so a foe at his side is no reason to starve on a long order. Neither the foe's distance nor the twenty-tick
     * beat holds it, and the next meal starts the tick this one ends, while the wound is below the line.
     */
    private boolean needsMealNow(ServerLevel level) {
        return c.getHealth() <= ORDER_EATS_BELOW && (c.work.isActive() || CompanionAgenda.goal(level.getServer(), c.ownerId) != null);
    }

    /** Below this he eats in an expedition whoever is near: the next fight starts from more than the last one left. */
    private static final float EXPEDITION_EATS_BELOW = 14;
    private static final double ARMS_REACH_SQR = 4;

    private void finishEating() {
        var properties = c.eating.get(net.minecraft.core.component.DataComponents.FOOD);
        for (ItemStack stack : c.companionInventory) if (ItemStack.isSameItemSameComponents(stack, c.eating)) {
            stack.shrink(1); c.setChanged();
            if (properties != null) { c.heal(properties.nutrition()); c.satiety = Math.min(40, c.satiety + Math.round(properties.saturation())); }
            // Stew leaves its bowl: into the bag, else on the floor.
            if (properties != null) properties.usingConvertsTo().ifPresent(left -> { ItemStack bowl = left.copy(); c.storeLoot(bowl); if (!bowl.isEmpty()) c.spawnAtLocation(bowl, .5F); });
            c.playSound(net.minecraft.sounds.SoundEvents.PLAYER_BURP, .4F, 1F);
            dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), "companion_ate", "entity", c.getUUID(),
                    "item", BuiltInRegistries.ITEM.getKey(c.eating.getItem()), "health", c.getHealth());
            c.observeEvent("eat", "Перекусил: " + c.eating.getHoverName().getString() + ", стало лучше.");
            break;
        }
        c.eating = ItemStack.EMPTY;
    }

    static boolean hasFood(CompanionEntity c) { return !new CompanionEating(c).bestFood(1F, false).isEmpty(); }

    /**
     * His own food first. The player's food he carries from the chests only when he has none and is at half health or less: then a
     * friend eats what there is rather than die (Oleg, 29.10; in the game he ate it at 15 and died at night with it uneaten).
     */
    private ItemStack bestFood(float missing) {
        ItemStack own = bestFood(missing, false);
        return own.isEmpty() && c.getHealth() <= c.getMaxHealth() / 2 ? bestFood(missing, true) : own;
    }

    /** Food that does no harm: no rotten flesh, spider eyes, poison, chorus fruit or suspicious stew. Also «еда» of take and give orders. */
    static boolean safeFood(ItemStack stack) {
        var food = stack.get(net.minecraft.core.component.DataComponents.FOOD);
        if (stack.isEmpty() || food == null || stack.is(net.minecraft.world.item.Items.CHORUS_FRUIT) || stack.is(net.minecraft.world.item.Items.SUSPICIOUS_STEW)) return false;
        return food.effects().stream().allMatch(effect -> effect.effect().getEffect().value().isBeneficial());
    }

    /** Safe food only (no rotten flesh, spider eyes, poison, chorus fruit); the one that best fits the missing health. */
    private ItemStack bestFood(float missing, boolean playersToo) {
        ItemStack best = ItemStack.EMPTY;
        int bestScore = Integer.MIN_VALUE;
        for (ItemStack stack : c.companionInventory) {
            if (!safeFood(stack) || !playersToo && c.carriedForPlayer(stack)) continue;
            if (c.work.activePet != null && c.getHealth() > c.getMaxHealth() / 2 && c.work.activePet.kind.accepts(stack)) continue;
            var food = stack.get(net.minecraft.core.component.DataComponents.FOOD);
            int score = Math.round(Math.min(missing, food.nutrition()) * 10 + food.saturation());
            if (score > bestScore) { bestScore = score; best = stack; }
        }
        return best;
    }
}
