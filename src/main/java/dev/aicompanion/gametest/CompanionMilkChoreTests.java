package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionObtain;
import dev.aicompanion.entity.CompanionObtain.Step;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionChoreTestSupport.GROUND;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.count;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.ground;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.run;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.spawn;

/** milk_animal: an empty bucket of his under a cow comes back full. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMilkChoreTests {
    /** Plan only: an empty bucket makes the step; with no cow about he says so. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void milkingIsPlanned(GameTestHelper h) {
        var level = h.getLevel();
        var milk = CompanionObtain.plan(level, List.of(new ItemStack(Items.BUCKET)), false, "minecraft:milk_bucket", 1, thing -> true, thing -> false);
        h.assertTrue(milk.steps().equals(List.of(new Step("milk_animal", "minecraft:milk_bucket", 1))), "Milk: " + milk);
        var noCow = CompanionObtain.plan(level, List.of(new ItemStack(Items.BUCKET)), false, "minecraft:milk_bucket", 1, thing -> false, thing -> false);
        h.assertTrue(noCow.refused() && noCow.steps().isEmpty() && noCow.refusal().contains("Рядом не вижу коровы"), "Milk with no cow about: " + noCow);
        h.succeed();
    }

    /** «Добудь ведро молока»: his empty bucket comes back full from the cow, which lives. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aCowIsMilkedIntoHisBucket(GameTestHelper h) {
        ground(h);
        var cow = h.spawnWithNoFreeWill(EntityType.COW, 20, GROUND + 1, 16);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.BUCKET));
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:milk_bucket\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.MILK_BUCKET) == 1 && count(c, Items.BUCKET) == 0 && cow.isAlive(), "No milk for the bucket: " + future.join().report());
        });
    }
}
