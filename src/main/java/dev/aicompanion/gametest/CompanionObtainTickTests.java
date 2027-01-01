package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionObtain;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * The tables of what blocks and monsters give are built as the server starts: built at the first order («make a bed»), they held
 * that tick 300 ms and more, a stall of the whole world; 150 leaves room for a cold JIT under load. Alone in its class, so run by itself nothing has planned before it.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionObtainTickTests {
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void theFirstPlanFindsTheTablesBuilt(GameTestHelper h) {
        long start = System.nanoTime();
        // String: a cobweb gives it (the blocks' table), a spider drops it (the monsters').
        var plan = CompanionObtain.plan(h.getLevel(), List.of(), true, "minecraft:string", 1, CompanionObtain.Options.none().withGrows(thing -> false).withRoams(thing -> true));
        double ms = (System.nanoTime() - start) / 1e6;
        h.assertTrue(!plan.refused(), "String: " + plan);
        h.assertTrue(ms < 150, "The first plan took " + ms + " ms");
        h.succeed();
    }
}
