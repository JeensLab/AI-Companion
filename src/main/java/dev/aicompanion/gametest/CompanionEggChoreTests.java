package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionObtain;
import dev.aicompanion.entity.CompanionObtain.Step;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionChoreTestSupport.GROUND;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.count;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.ground;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.run;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.spawn;

/** collect_eggs: the eggs that lie about the hens, picked up with no hen waited for. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionEggChoreTests {
    /** Plan only: eggs lying about make the step; with none lying he says so. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void eggsArePlanned(GameTestHelper h) {
        var level = h.getLevel();
        var eggs = CompanionObtain.plan(level, List.of(), false, "minecraft:egg", 2, thing -> true, thing -> false);
        h.assertTrue(eggs.steps().equals(List.of(new Step("collect_eggs", "minecraft:egg", 2))), "Eggs: " + eggs);
        var noEggs = CompanionObtain.plan(level, List.of(), false, "minecraft:egg", 2, thing -> false, thing -> false);
        h.assertTrue(noEggs.refused() && noEggs.steps().isEmpty() && noEggs.refusal().contains("несутся"), "Eggs with none lying: " + noEggs);
        h.succeed();
    }

    /** «Добудь 3 яйца» with two lying about: both are picked up and the missing one is said, no hen is waited for or killed. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void theEggsThatLieArePickedUp(GameTestHelper h) {
        ground(h);
        var hen = h.spawnWithNoFreeWill(EntityType.CHICKEN, 20, GROUND + 1, 16);
        h.spawnItem(Items.EGG, 19, GROUND + 1, 14);
        h.spawnItem(Items.EGG, 21, GROUND + 1, 18);
        CompanionEntity c = spawn(h, 12, 16);
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:egg\",\"count\":3}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.EGG) == 2 && hen.isAlive(), "Not the two eggs that lay: " + count(c, Items.EGG) + ", " + future.join().report());
            h.assertTrue(future.join().report().contains("несутся"), "The missing egg is not explained: " + future.join().report());
        });
    }
}
