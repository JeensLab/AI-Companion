package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionBelongings;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;


import static dev.aicompanion.gametest.DeathTestKit.place;
import static dev.aicompanion.gametest.DeathTestKit.setOut;
import static dev.aicompanion.gametest.DeathTestKit.settle;
import static dev.aicompanion.gametest.DeathTestKit.spawn;
import static dev.aicompanion.gametest.DeathTestKit.stack;
import static dev.aicompanion.gametest.DeathTestKit.walk;
import static dev.aicompanion.gametest.DeathTestKit.yard;

/** What a fall is worth: the value model and its threshold for going. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBelongingsTests {
    /** Junk is not worth a walk; one diamond is. */
    @GameTest(template = "empty")
    public static void junkIsNothingAndADiamondIsWorthGoing(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIRT, 32));
        c.setItem(1, new ItemStack(Items.COBBLESTONE, 32));
        c.setItem(2, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(3, new ItemStack(Items.WHEAT_SEEDS, 8));
        h.assertTrue(CompanionBelongings.worth(c) < CompanionBelongings.WORTH_GOING, "Junk was worth a walk: " + CompanionBelongings.worth(c));
        c.setItem(4, new ItemStack(Items.DIAMOND, 1));
        h.assertTrue(CompanionBelongings.worth(c) >= CompanionBelongings.WORTH_GOING, "A diamond was not worth a walk: " + CompanionBelongings.worth(c));
        c.setItem(5, new ItemStack(Items.BREAD, 32));
        h.assertTrue(CompanionBelongings.worth(c) >= CompanionBelongings.WORTH_GOING + 6, "A bag of food added nothing: " + CompanionBelongings.worth(c));
        h.succeed();
    }

    /** A bag of food alone is worth a walk, as the owner asked: more than twenty of it. */
    @GameTest(template = "empty")
    public static void aBagOfFoodAloneIsWorthGoing(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.BREAD, 21));
        h.assertTrue(CompanionBelongings.worth(c) >= CompanionBelongings.WORTH_GOING, "Twenty-one bread was not worth a walk");
        c.setItem(0, new ItemStack(Items.BREAD, 20));
        h.assertTrue(CompanionBelongings.worth(c) < CompanionBelongings.WORTH_GOING, "Twenty bread was worth a walk");
        h.succeed();
    }

    /** The player's things he was carrying are priced and fetched too: they fell with the rest. */
    @GameTest(template = "empty")
    public static void thePlayersThingsHeCarriedCountToo(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        c.playersThings.keep(new ItemStack(Items.DIAMOND, 4));
        h.assertTrue(CompanionBelongings.worth(c) >= CompanionBelongings.WORTH_GOING, "The player's diamonds were worth nothing");
        BlockPos place = c.blockPosition().offset(4, 0, 0);
        var kept = stack(h, place, new ItemStack(Items.DIAMOND, 4));
        kept.getPersistentData().putBoolean("aicompanion:players", true);
        place(h, c, place, 40, kept);
        h.assertTrue(setOut(h, c), "He did not set out for the player's things");
        walk(h, c, 600);
        h.assertTrue(kept.isRemoved() || kept.getItem().isEmpty(), "The player's things were left lying");
        h.succeed();
    }
}
