package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.entity.CompanionBeds;
import dev.aicompanion.entity.CompanionObtain;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** «Сделай кровать» of the planks and wool already in the bag (BEDCR, #105): nothing is sought that he carries. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBedTests {
    /** «Сделай кровать» needs no model: one bed, got by the chain that starts from the bag. */
    @GameTest(template = "empty")
    public static void aBedOrderNeedsNoModel(GameTestHelper h) {
        for (String phrase : List.of("сделай кровать", "скрафти кровать", "Олег, сделай мне кровать"))
            h.assertTrue("companion work obtain_item 1 minecraft:white_bed".equals(CompanionLocalCommands.route(phrase, "Олег")),
                    "«" + phrase + "»: " + CompanionLocalCommands.route(phrase, "Олег"));
        h.succeed();
    }

    /** Red wool and planks in the bag, no bench about: a red bed of them, with a bench of the planks — no sheep, no tree. */
    @GameTest(template = "empty")
    public static void aBedIsMadeOfTheBagsWoolAndPlanks(GameTestHelper h) {
        List<ItemStack> bag = List.of(new ItemStack(Items.BIRCH_PLANKS, 7), new ItemStack(Items.RED_WOOL, 3));
        String bed = CompanionBeds.forBag(bag, "minecraft:white_bed", 1);
        h.assertTrue("minecraft:red_bed".equals(bed), "Not the bag's colour: " + bed);
        var plan = CompanionObtain.plan(h.getLevel(), bag, false, bed, 1);
        h.assertTrue(!plan.refused() && plan.steps().size() == 1 && plan.steps().getFirst().type().equals("craft_item")
                && plan.steps().getFirst().item().equals("minecraft:red_bed"), "More than the craft: " + plan);
        h.succeed();
    }

    /** White wool enough keeps the white bed; a colour named keeps that colour; wool short of a bed of every colour is no reason to change it. */
    @GameTest(template = "empty")
    public static void aBedKeepsItsColourWhenTheBagDoesNotChooseIt(GameTestHelper h) {
        List<ItemStack> both = List.of(new ItemStack(Items.WHITE_WOOL, 3), new ItemStack(Items.RED_WOOL, 5));
        h.assertTrue("minecraft:white_bed".equals(CompanionBeds.forBag(both, "minecraft:white_bed", 1)), "White wool was passed over");
        h.assertTrue("minecraft:blue_bed".equals(CompanionBeds.forBag(both, "minecraft:blue_bed", 1)), "The named colour was changed");
        List<ItemStack> short_ = List.of(new ItemStack(Items.RED_WOOL, 2), new ItemStack(Items.BLUE_WOOL, 2));
        h.assertTrue("minecraft:white_bed".equals(CompanionBeds.forBag(short_, "minecraft:white_bed", 1)), "A colour short of a bed was taken");
        h.assertTrue("minecraft:white_bed".equals(CompanionBeds.forBag(List.of(new ItemStack(Items.RED_WOOL, 3)), "minecraft:white_bed", 2)),
                "Wool for one bed was taken for two");
        h.succeed();
    }
}
