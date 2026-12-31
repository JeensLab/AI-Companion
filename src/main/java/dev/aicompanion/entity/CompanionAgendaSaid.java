package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionAgendaData.Goal;
import net.minecraft.world.item.Items;

/** What a long goal remembers of its own steps, so that it neither goes back to one nor speaks of it for nothing. */
final class CompanionAgendaSaid {
    /** The key in {@link Goal#reached}: the cobblestone was stocked in full and not much of it is spent. */
    static final String STOCKED = "stocked:cobblestone";
    /** Of the 64 asked for: a step on the stairs, a pillar or a pickaxe made is no reason to go and dig nine stones (game 31.12). */
    private static final int STOCK_FULL = 64, STOCK_LEFT = 48;

    private CompanionAgendaSaid() { }

    /**
     * A line that announces a step, said once for the goal: a step taken up again after another one (food, a stow, a trip for lava, the step
     * once more) is no news to the player (game 31.12: «Дальше: …» five and seven times). The written status still names the step.
     */
    static void once(Goal goal, CompanionEntity c, String line) {
        if (goal.heard.add(line)) c.autonomySay(line);
    }

    static void keepStock(CompanionAgendaData data, Goal goal, CompanionFacts facts) {
        int have = facts.carried(Items.COBBLESTONE);
        if (have >= STOCK_FULL ? goal.reached.add(STOCKED) : have < STOCK_LEFT && goal.reached.remove(STOCKED)) data.setDirty();
    }
}
