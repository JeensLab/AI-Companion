package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionBlockOrder;
import dev.aicompanion.client.CompanionFoundationOrder;
import dev.aicompanion.client.CompanionParkHold;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionSampleOrder;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionParkHoldTests {
    /** Local-command steps that run through the queue but are not in the plan codec's ACTIONS. */
    private static final List<String> LOCAL = List.of("autonomy", "goal_status", "goal_cancel", "goal_defer", "goal_resume", "collect_smelt",
            CompanionBlockOrder.ACTION, CompanionSampleOrder.ACTION, CompanionFoundationOrder.ACTION, "fill_bucket");

    /** Every action that does not need the furnace's product runs at once; a new action nobody sorted turns this red. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void unrelatedActionsDoNotWaitForParkedSmelt(GameTestHelper h) {
        var iron = List.of(new CompanionParkHold.Parked("minecraft:raw_iron", "minecraft:iron_ingot"));
        List<String> waiting = new ArrayList<>();
        // Item-bound actions are held only for their own items, so the stranger item keeps them out of the way here too.
        for (String type : CompanionPlanCodec.ACTIONS.stream().sorted().toList()) check(type, iron, waiting);
        for (String type : LOCAL) check(type, iron, waiting);
        h.assertTrue(waiting.isEmpty(), "Actions wait for a parked smelt they do not depend on: " + waiting);
        h.succeed();
    }

    /** «Принеси такое же» may craft the sample: it waits for its own product and for what is made of it, for nothing else. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aSampleWaitsOnlyForTheSmeltItNeeds(GameTestHelper h) {
        var iron = List.of(new CompanionParkHold.Parked("minecraft:raw_iron", "minecraft:iron_ingot"));
        for (String item : List.of("iron_ingot", "shears", "torch"))
            h.assertTrue(CompanionParkHold.held(List.of(new PlannedAction(CompanionSampleOrder.ACTION, 0, 1, "minecraft:" + item)), iron,
                    made -> made.equals("shears") ? Set.of("iron_ingot") : Set.of()) == !item.equals("torch"), "The wrong wait for " + item);
        h.succeed();
    }

    private static void check(String type, List<CompanionParkHold.Parked> parked, List<String> waiting) {
        if (CompanionParkHold.held(List.of(new PlannedAction(type, 0, 1, "minecraft:dirt")), parked)) waiting.add(type);
    }
}
