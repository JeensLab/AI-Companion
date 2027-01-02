package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

final class CompanionEating {
    final CompanionEntity c;

    CompanionEating(CompanionEntity c) { this.c = c; drinking = new CompanionDrinking(c); }
    final CompanionDrinking drinking;

    void tickEating() {
        if (!(c.level() instanceof ServerLevel serverLevel)) return;
        if (drinking.active()) { drinking.tick(serverLevel); return; }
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
        // A caged crystal that waits for whole health does not wait for the stomach either: it heals no part of one, and nothing at all under blows.
        boolean mends = c.satiety <= 0 && c.work.expedition.retreating() && c.getHealth() < CompanionExpeditionRetreat.FIT || c.endCrystals.cage.waitsForMeal();
        // In his mine the meal does not wait: a loaf is five health in 32 ticks, as much as a zombie takes from him in that time, and the sword hand
        // is free while he eats (the mine probe: dead from 19 health in 100 ticks with sixteen loaves in the bag). Neither the twenty-tick beat
        // holds it nor a foe farther than a zombie's arm, and the next meal starts the tick this one ends, while the wound is below the line.
        boolean urgent = needsMealNow(serverLevel) || expedition && c.getHealth() <= EXPEDITION_EATS_BELOW;
        // The End's fight waits for his health (a tall column asks nearly all of it): he eats up to it, however small the wound.
        boolean held = c.endCrystals.heldByHealth();
        // A potion comes before the meal: it heals at once, and one meal following another would never let him reach for it.
        if (drinking.auto(serverLevel)) return;
        if (!urgent && (c.tickCount % 20 != 0 || missing < 4 && c.getHealth() > c.getMaxHealth() / 2 && !mends && !held)) return;
        if (!urgent && c.getTarget() != null && c.getTarget().isAlive() && (expedition ? c.distanceToSqr(c.getTarget()) < ARMS_REACH_SQR : c.distanceToSqr(c.getTarget()) < 16 && c.getHealth() > 6)) return;
        ItemStack food = bestFood(missing);
        if (held && tooDear(food, missing)) food = ItemStack.EMPTY;
        // Held out of the fight and nothing else mends him: raw meat then, as a player would, with nothing at his side.
        if (food.isEmpty() && held && !foeAtHand()) food = rawMeat();
        if (food.isEmpty()) {
            if (held && starved(c)) { c.endCrystals.tellHurt(); toldHungry(serverLevel); }
            else tellHungry(serverLevel);
            return;
        }
        startMeal(food);
    }

    /** A monster within a few blocks that is after him: no time to chew on what he would not eat otherwise. */
    private boolean foeAtHand() {
        return !c.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, c.getBoundingBox().inflate(3),
                mob -> mob.isAlive() && mob.getTarget() == c).isEmpty();
    }

    /** His own raw meat that is not safe food (a chicken: one bite in three leaves him hungry); never the player's. */
    private ItemStack rawMeat() {
        for (ItemStack stack : c.companionInventory)
            if (CompanionMilestones.RAW_MEAT.contains(stack.getItem()) && !c.carriedForPlayer(stack) && !c.forPlayer.playersFood(stack)) return stack;
        return ItemStack.EMPTY;
    }

    /** Wounded too much for the dragon with no arrow to shoot, and nothing at all that would mend it. */
    static boolean starved(CompanionEntity c) {
        if (c.satiety > 0 || c.eatTicks > 0 || !c.endCrystals.tooHurt()) return false;
        CompanionEating eating = new CompanionEating(c);
        float missing = c.getMaxHealth() - c.getHealth();
        ItemStack food = eating.bestFood(missing);
        return (food.isEmpty() || tooDear(food, missing)) && eating.rawMeat().isEmpty();
    }

    /** Between two words that he is wounded with nothing to eat. */
    static final int HUNGRY_PAUSE = 6000;
    static final java.util.List<String> HUNGRY = java.util.List.of("Я ранен, а есть нечего. Дай еды или скажи поохотиться.",
            "Раны сами не заживают, а еды у меня нет. Поделишься — отъемся.", "Еле стою, и в сумке ни крошки. Мне бы поесть.");
    private long nextHungry;

    /** Said by another already (CompanionCover): not told over again. */
    void toldHungry(ServerLevel level) { nextHungry = level.getGameTime() + HUNGRY_PAUSE; }

    /** Half his health or less with no meal in the bag: the wound does not heal by itself. The task window tells it too (CompanionWhereabouts). */
    static boolean woundedWithoutFood(CompanionEntity c) { return c.getHealth() <= c.getMaxHealth() / 2 && !hasMeal(c); }

    /** The player hears once why he does not get better, when the fight is over and he is near; an order and a goal speak of food themselves. */
    private void tellHungry(ServerLevel level) {
        if (level.getGameTime() < nextHungry || c.satiety > 0 || c.tickCount - c.lastHurtTick <= 200 || !c.talksOnOwn() || !woundedWithoutFood(c)
                || c.getTarget() != null && c.getTarget().isAlive() || c.isSleeping() || c.hasActiveWorkOrder()
                || CompanionAgenda.goal(level.getServer(), c.ownerId) != null) return;
        var player = c.getOwnerPlayer();
        double voice = CompanionHappeningEvents.voiceBlocks();
        if (player == null || !player.isAlive() || player.level() != level || c.distanceToSqr(player) > voice * voice) return;
        nextHungry = level.getGameTime() + HUNGRY_PAUSE;
        c.autonomySay(HUNGRY.get(c.getRandom().nextInt(HUNGRY.size())), false);
    }

    private void startMeal(ItemStack food) {
        c.eating = food.copyWithCount(1); c.eatTicks = CompanionEntity.EAT_TICKS;
        mealBefore = c.getHealth();
        c.animateAction(4, c.blockPosition(), c.eating);
    }

    /**
     * How the meal an order began went, for its answer: null until that meal ends or fails. Only an order sets orderPending, so the
     * bites he takes by himself after it (at low health they follow one another) neither reset the answer nor become it.
     */
    private CompanionActionResult mealOutcome;
    private boolean orderPending;
    private float mealBefore;

    CompanionActionResult mealOutcome() { return mealOutcome; }

    /** The plan steps of a meal and of a drink. */
    CompanionActionResult order(String action, String item) { return "drink_potion".equals(action) ? drinking.order(item) : order(); }

    /**
     * «Поешь»: wounded at all, he eats at once from his own bag, whoever is near; whole, he says so and spends nothing; with no safe food
     * he says that. The player's food carried from the chests is not touched; a meal already begun is the answer.
     */
    CompanionActionResult order() {
        if (drinking.active()) return CompanionActionResult.blocked("Сначала допью.");
        if (c.eatTicks > 0) {
            // The order's own meal is already awaited: asking again must not wipe its answer.
            if (!orderPending) { mealOutcome = null; orderPending = true; }
            return CompanionActionResult.accepted("Уже ем: " + c.eating.getHoverName().getString() + ".");
        }
        if (c.getHealth() >= c.getMaxHealth()) return CompanionActionResult.ok("Я не голоден, целый.");
        if (c.inventoryViewers > 0) return CompanionActionResult.blocked("Закрой мою сумку, тогда поем.");
        ItemStack food = bestFood(c.getMaxHealth() - c.getHealth(), false);
        if (food.isEmpty()) return CompanionActionResult.blocked("Есть нечего.");
        mealOutcome = null; orderPending = true;
        startMeal(food);
        return CompanionActionResult.accepted("Ем: " + c.eating.getHoverName().getString() + ".");
    }

    /** An order waits for the meal or the drink that goes now; its answer comes at the end. */
    void awaitOrder() { if (!orderPending) { mealOutcome = null; orderPending = true; } }

    /** How the meal or the drink ended; true when an order waited for it. */
    boolean answerOrder(CompanionActionResult result) {
        if (!orderPending) return false;
        mealOutcome = result; orderPending = false;
        return true;
    }

    static String health(float value) {
        float half = Math.round(value * 2) / 2F;
        return half == (int) half ? String.valueOf((int) half) : String.valueOf(half).replace('.', ',');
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
            stack.shrink(1); c.setChanged(); c.forPlayer.used(c.eating);
            if (properties != null) { c.heal(properties.nutrition()); c.satiety = Math.min(40, c.satiety + Math.round(properties.saturation())); }
            // The rest of what a player gets: the effects of a golden apple, the bowl of a stew or the bottle of honey (into the bag, else on the floor).
            if (properties != null) {
                for (var effect : properties.effects()) if (c.getRandom().nextFloat() < effect.probability()) c.addEffect(effect.effect());
                ItemStack left = properties.usingConvertsTo().orElseGet(c.eating::getCraftingRemainingItem).copy();
                if (!left.isEmpty()) c.storeLoot(left);
                if (!left.isEmpty()) c.spawnAtLocation(left, .5F);
            }
            c.playSound(net.minecraft.sounds.SoundEvents.PLAYER_BURP, .4F, 1F);
            dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), "companion_ate", "entity", c.getUUID(),
                    "item", BuiltInRegistries.ITEM.getKey(c.eating.getItem()), "health", c.getHealth());
            c.observeEvent("eat", "Перекусил: " + c.eating.getHoverName().getString() + ", стало лучше.");
            if (orderPending) mealOutcome = CompanionActionResult.ok("Съел " + c.eating.getHoverName().getString() + ": здоровье " + health(mealBefore) + " → "
                    + health(c.getHealth()) + " из " + health(c.getMaxHealth()) + ".")
                    .withEvidence(new CompanionActionResult.Evidence(0, "eat_food", BuiltInRegistries.ITEM.getKey(c.eating.getItem()).toString(), 1, null, null, null));
            break;
        }
        if (orderPending && mealOutcome == null) mealOutcome = CompanionActionResult.failed("Не вышло поесть: еда пропала из сумки.");
        orderPending = false;
        c.eating = ItemStack.EMPTY;
    }

    static boolean hasFood(CompanionEntity c) { return !new CompanionEating(c).bestFood(1F, false).isEmpty(); }

    /** What he would eat now, wounded as he is: the player's food he carries counts at half health or less. */
    static boolean hasMeal(CompanionEntity c) { return !new CompanionEating(c).bestFood(c.getMaxHealth() - c.getHealth()).isEmpty(); }

    /**
     * His own food first. The player's food (from the chests, or made for them) only when he has none and is at half health or less: then a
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

    /** The food of the table first; the golden kind (apples, carrots) only when nothing else safe is in the bag. */
    private ItemStack bestFood(float missing, boolean playersToo) {
        ItemStack plain = bestFood(missing, playersToo, false);
        return plain.isEmpty() ? bestFood(missing, playersToo, true) : plain;
    }

    private static boolean golden(ItemStack stack) {
        return stack.is(net.minecraft.world.item.Items.GOLDEN_APPLE) || stack.is(net.minecraft.world.item.Items.ENCHANTED_GOLDEN_APPLE) || stack.is(net.minecraft.world.item.Items.GOLDEN_CARROT);
    }

    /** No golden apple or carrot for the heart or less the fight may ask for. */
    private static boolean tooDear(ItemStack food, float missing) { return missing < 3 && golden(food); }

    /** Safe food only (no rotten flesh, spider eyes, poison, chorus fruit); the one that closes the missing health with the least left over. */
    private ItemStack bestFood(float missing, boolean playersToo, boolean goldenToo) {
        ItemStack best = ItemStack.EMPTY;
        float bestScore = -Float.MAX_VALUE;
        for (ItemStack stack : c.companionInventory) {
            if (!safeFood(stack) || !playersToo && (c.carriedForPlayer(stack) || c.forPlayer.playersFood(stack)) || golden(stack) != goldenToo) continue;
            if (c.work.activePet != null && c.getHealth() > c.getMaxHealth() / 2 && c.work.activePet.kind.accepts(stack)) continue;
            var food = stack.get(net.minecraft.core.component.DataComponents.FOOD);
            // The one that closes the missing health with the least left over; short of that, the one that closes most of it.
            float score = food.nutrition() >= missing ? 1000 - (food.nutrition() - missing) * 10 : food.nutrition() * 10;
            // On equal left over the cheaper food: less saturation.
            score -= food.saturation() / 100;
            if (score > bestScore) { bestScore = score; best = stack; }
        }
        return best;
    }
}
