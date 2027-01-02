package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Every blow of his asks CompanionCombat.swingReady first (the creeper guard's and the dragon blade's too): no while he drinks. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDrinkSwingTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void noSwingIsReadyWhileHeDrinks(GameTestHelper h) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        c.setItem(0, PotionContents.createItemStack(Items.POTION, Potions.STRENGTH));
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.meals.drinking.order("potion:strength").success(), "Not accepted");
            h.assertTrue(!c.combat.swingReady(), "A swing is ready with the bottle at his mouth");
        });
        h.runAfterDelay(50, () -> {
            h.assertTrue(c.combat.swingReady(), "No swing after the drink");
            h.succeed();
        });
    }

    /** A drink that never ends (the plan's wait runs out) is told as a drink, not as a meal. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "drink_late")
    public static void aDrinkThatNeverEndsIsNotCalledAMeal(GameTestHelper h) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(c.getX() - 3, c.getY(), c.getZ());
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setItem(0, PotionContents.createItemStack(Items.POTION, Potions.STRENGTH));
        var plan = CompanionPlanRunner.run(CompanionLocalCommands.actions("companion drink potion:strength"),
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), owner.getUUID(), "gametest-drink-late", () -> false));
        h.onEachTick(() -> { if (c.meals.drinking.active()) c.eatTicks = 30; });
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone(), "The plan is still waiting");
            String said = plan.join().report();
            h.assertTrue(said.contains("Не успел допить зелье") && !said.contains("доесть"), "Said: " + said);
        });
    }
}
