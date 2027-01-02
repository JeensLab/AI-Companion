package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionToolsTests {
    @GameTest(template = "empty")
    public static void theCarriedCountModesIncludeExactlyTheirSlots(GameTestHelper h) {
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 2, 1, 2);
        oleg.setItem(0, new ItemStack(Items.DIRT, 3));
        oleg.setItem(1, new ItemStack(Items.COARSE_DIRT, 2));
        oleg.setItem(2, new ItemStack(Items.OAK_LOG, 2));
        oleg.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIRT, 2));
        oleg.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT, 5));
        oleg.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.OAK_LOG, 1));
        oleg.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_LOG, 4));
        h.assertTrue(CompanionTools.countCarried(oleg, Items.DIRT, true, true) == 3, "bag+hands dirt differs: " + CompanionTools.countCarried(oleg, Items.DIRT, true, true));
        h.assertTrue(CompanionTools.countCarried(oleg, Items.DIRT, true, false) == 3, "bag+main dirt differs");
        h.assertTrue(CompanionTools.countCarried(oleg, Items.DIRT, false, false) == 3, "bag only dirt differs");
        h.assertTrue(CompanionTools.countCarried(oleg, Items.OAK_LOG, true, true) == 7, "logs bag+hands differ: " + CompanionTools.countCarried(oleg, Items.OAK_LOG, true, true));

        oleg.setItem(0, new ItemStack(Items.DIRT, 3));
        oleg.setItem(2, ItemStack.EMPTY);
        oleg.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIRT, 2));
        oleg.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT, 5));
        h.assertTrue(CompanionTools.countCarried(oleg, Items.DIRT, true, true) == 10, "bag+hands dirt differs");
        h.assertTrue(CompanionTools.countCarried(oleg, Items.DIRT, true, false) == 5, "bag+main dirt differs");
        h.assertTrue(CompanionTools.countCarried(oleg, Items.DIRT, false, false) == 3, "bag only dirt differs");
        h.assertTrue(CompanionTools.countCarriedHandsAsOne(oleg, Items.DIRT) == 4, "both hands together must count as one: " + CompanionTools.countCarriedHandsAsOne(oleg, Items.DIRT));
        h.assertTrue(CompanionTools.soil(oleg) == 12, "the soil predicate differs: " + CompanionTools.soil(oleg));
        h.assertTrue(CompanionTools.count(oleg, net.minecraft.tags.ItemTags.LOGS) == 0, "logs tag counted an absent item");
        h.succeed();
    }
}
