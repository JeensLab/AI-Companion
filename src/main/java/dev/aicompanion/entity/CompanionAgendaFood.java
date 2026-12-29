package dev.aicompanion.entity;

import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.util.List;
import java.util.UUID;

/**
 * A goal's food before the hunt: what already lies ready in the chests of the home. What he left in his own furnaces is a batch of his own
 * and is collected as any other (CompanionFurnaceBatches.keepLeftover).
 */
final class CompanionAgendaFood {
    static final String HOME_FOOD = "food:home";
    private static final int RETRY_TICKS = 20 * 60 * 5, NIGHT_WAIT_TICKS = 20 * 60;
    /** What the hunt reports when no game is in range (CompanionHunting.finishHunt). */
    private static final String NO_GAME = "больше не нашёл", NIGHT = "Рядом дичи нет, а ночью далеко не пойду: подожду утра.",
            STORM = "Рядом дичи нет, а в грозу далеко не пойду: пережду.";

    private CompanionAgendaFood() { }

    /**
     * The food stage's hunt went as far as it goes and found nothing: asking again a second later changes nothing, so the goal says it once and
     * stops. At night (or in a thunderstorm) he has not looked farther, whatever he saw near: the goal waits for the day instead.
     */
    static boolean noGame(CompanionAgendaData data, UUID owner, Goal goal, Milestone milestone, CompanionEntity c, List<Integer> before,
                          CompanionPlanRunner.Outcome outcome, Throwable error) {
        if (milestone.kind() != Kind.FOOD || error != null || outcome == null || !outcome.report().contains(CompanionWork.NOTHING_HUNTED)) return false;
        boolean night = c.level().isNight();
        if (!night && (outcome.report().contains(CompanionGame.PENNED) || !outcome.report().contains(NO_GAME))) return false;
        CompanionFacts facts = CompanionFacts.of(c);
        if (!milestone.progress(facts, goal.fallback, goal.book().milestones()).equals(before)) return false;
        if (night) {
            String wait = c.level().isThundering() ? STORM : NIGHT;
            if (!wait.equals(goal.reason)) c.autonomySay(wait);
            goal.reason = wait;
            goal.waitUntil = c.level().getGameTime() + NIGHT_WAIT_TICKS;
            data.setDirty();
            return true;
        }
        int missing = Math.max(1, CompanionMilestones.portionsShort(milestone, facts)), last = missing % 10, tens = missing % 100;
        String word = last == 1 && tens != 11 ? "порцию" : last >= 2 && last <= 4 && (tens < 12 || tens > 14) ? "порции" : "порций";
        String why = "дичи не нашёл. Принеси хотя бы " + missing + " " + word + " — хлеб или жареное мясо — или покажи, где скот.";
        if (CompanionAgendaDetour.setAside(goal, c, milestone, why)) data.setDirty();
        else CompanionAgenda.block(data, owner, goal, c, why);
        return true;
    }

    /** True when the step taken now is the walk to the chest of the home; only as far as he walks to his chests under a goal. */
    static boolean fromHome(MinecraftServer server, CompanionAgendaData data, UUID owner, Goal goal, Milestone pick, CompanionFacts facts, CompanionEntity c) {
        if (pick.kind() != Kind.FOOD && pick.kind() != Kind.EXPEDITION || facts.belowMine() || !(c.level() instanceof ServerLevel level)) return false;
        int missing = CompanionMilestones.portionsShort(pick, facts), had = facts.carried(CompanionMilestones.READY_FOOD::contains);
        if (missing <= 0 || had <= goal.chestFoodHad && level.getGameTime() < goal.chestFoodAfter) return false;
        var home = c.places.home();
        if (home == null || home.pos().distSqr(c.blockPosition()) > CompanionHomeTrip.CHAIN_TRIP * CompanionHomeTrip.CHAIN_TRIP) return false;
        Item found = null;
        int there = 0;
        for (BlockPos pos : CompanionContainers.blockEntitiesNear(level, home.pos(), CompanionHomeTrip.HOME_RADIUS)) {
            var state = level.getBlockState(pos);
            // A double chest is one container seen from either half: counted once.
            if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) == ChestType.RIGHT) continue;
            Container chest = CompanionContainers.chestAt(level, pos);
            if (chest == null) continue;
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                ItemStack stack = chest.getItem(slot);
                // Golden carrots are no ration to take out of a chest.
                if (stack.isEmpty() || !CompanionMilestones.READY_FOOD.contains(stack.getItem()) || stack.is(Items.GOLDEN_CARROT)) continue;
                if (found == null && c.work.items.canStore(List.of(stack.copyWithCount(1)))) found = stack.getItem();
                if (stack.is(found)) there += stack.getCount();
            }
        }
        if (found == null) return false;
        goal.chestFoodHad = had;
        goal.chestFoodAfter = level.getGameTime() + RETRY_TICKS;
        data.setDirty();
        CompanionAgenda.start(server, owner, goal, c, HOME_FOOD, null, List.of(new PlannedAction("take_items", 0, Math.min(missing, there),
                BuiltInRegistries.ITEM.getKey(found).toString(), "auto", CompanionChests.HOME)));
        return true;
    }
}
