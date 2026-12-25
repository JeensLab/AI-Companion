package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionObtain;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The server takes 1..64 blocks per gathering step, so a plan must never ask for more in one. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionObtainSplitTests {
    @GameTest(template = "empty")
    public static void gatheringIsSplitAtSixtyFour(GameTestHelper h) {
        var plan = CompanionObtain.plan(h.getLevel(), List.of(), false, "minecraft:furnace", 9);
        h.assertTrue(!plan.refused(), "Refused: " + plan);
        h.assertTrue(plan.steps().stream().allMatch(step -> step.count() <= 64), "A step above 64: " + plan);
        int stone = plan.steps().stream().filter(step -> step.type().equals("gather_stone")).mapToInt(CompanionObtain.Step::count).sum();
        h.assertTrue(stone == 72, "Stone gathered " + stone + ": " + plan);
        h.succeed();
    }

    /** A furnace and a bench take 64 a time too: 64 stone brick stairs are 96 bricks, eight blocks of iron 72 ingots, one cut copper stair 72. */
    @GameTest(template = "empty")
    public static void smeltingAndCraftingAreSplitAtSixtyFour(GameTestHelper h) {
        var stairs = CompanionObtain.plan(h.getLevel(), List.of(), false, "minecraft:stone_brick_stairs", 64);
        var iron = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.RAW_IRON, 64), new ItemStack(Items.RAW_IRON, 8)), true, "minecraft:iron_block", 8);
        var copper = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.RAW_COPPER, 64), new ItemStack(Items.RAW_COPPER, 8)), true, "minecraft:cut_copper_stairs", 1);
        for (var plan : List.of(stairs, iron, copper))
            h.assertTrue(!plan.refused() && plan.steps().stream().allMatch(step -> step.count() <= 64), "A step above 64: " + plan);
        h.assertTrue(total(stairs, "smelt_items") == 96 && total(iron, "smelt_items") == 72 && total(copper, "smelt_items") == 72, "Smelted: " + stairs + " " + iron + " " + copper);
        h.succeed();
    }

    private static int total(CompanionObtain.Plan plan, String type) {
        return plan.steps().stream().filter(step -> step.type().equals(type)).mapToInt(CompanionObtain.Step::count).sum();
    }
}
