package dev.aicompanion.gametest;

import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

import static dev.aicompanion.gametest.CompanionBrewingTests.hurry;
import static dev.aicompanion.gametest.CompanionBrewingTests.order;
import static dev.aicompanion.gametest.CompanionBrewingTests.owner;
import static dev.aicompanion.gametest.CompanionBrewingTests.potions;
import static dev.aicompanion.gametest.CompanionBrewingTests.standBlock;
import static dev.aicompanion.gametest.CompanionBrewingTests.supplied;

/** The potions he brewed for the player, and his drinking them (issue 312). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDrinkBrewTests {
    /**
     * What he brewed for the player he does not drink by himself (issue 312), a reload between too; a potion of his own above that he does.
     * On a word he drinks a brewed one and says so; handed over, they stop counting.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2000)
    public static void hisBrewForThePlayerIsNotDrunkByHimself(GameTestHelper h) {
        CompanionEntity[] c = {supplied(h)};
        order(h, c[0], "healing", 3);
        var zombie = new net.minecraft.world.entity.monster.Zombie[1];
        java.util.concurrent.CompletableFuture<?>[] plan = new java.util.concurrent.CompletableFuture<?>[1];
        int[] stage = {0};
        long[] since = {0};
        h.onEachTick(() -> {
            hurry(h, standBlock(h));
            CompanionEntity him = c[0];
            boolean waited = h.getTick() - since[0] >= 80;
            if (stage[0] == 1 || stage[0] == 2 || stage[0] == 5) { him.setHealth(6); zombie[0].setHealth(20); zombie[0].setTarget(him); }
            int held = potions(him, Potions.HEALING), before = stage[0];
            if (stage[0] == 0 && !him.isWorking() && !him.isGatheringTask() && held == 3) {
                CompoundTag saved = him.saveWithoutId(new CompoundTag());
                him.discard(); c[0] = him = AICompanionMod.COMPANION.get().create(h.getLevel()); him.load(saved);
                h.assertTrue(h.getLevel().addFreshEntity(him), "Not loaded");
                CompanionEvents.getOwnedCompanion(owner(h, him));
                zombie[0] = foe(h, him);
                stage[0] = 1;
            } else if (stage[0] == 1 && waited) {
                h.assertTrue(held == 3, "He drank the player's potion: " + held + " left");
                give(him, PotionContents.createItemStack(Items.POTION, Potions.HEALING));
                stage[0] = 2;
            } else if (stage[0] == 2 && waited) {
                h.assertTrue(held == 3, "Of four, one of them his own, left: " + held);
                zombie[0].discard();
                him.setHealth(6);
                plan[0] = CompanionPlanRunner.run(CompanionLocalCommands.actions("companion drink potion:healing"),
                        new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), him.getOwnerId(), "gametest-drink-brewed", () -> false));
                stage[0] = 3;
            } else if (stage[0] == 3 && plan[0].isDone()) {
                String said = ((dev.aicompanion.client.CompanionPlanRunner.Outcome) plan[0].join()).report();
                h.assertTrue(held == 2 && said.contains("из сваренных для тебя, осталось 2"), held + " left, said: " + said);
                h.assertTrue(CompanionEvents.executeAction(owner(h, him), "give_items", "potion:healing", 2).success(), "Hand-over refused");
                stage[0] = 4;
            } else if (stage[0] == 4 && !him.isWorking() && !him.isGatheringTask() && held == 0) {
                give(him, PotionContents.createItemStack(Items.POTION, Potions.HEALING));
                zombie[0] = foe(h, him);
                stage[0] = 5;
            } else if (stage[0] == 5 && held == 0) {
                h.succeed();
            }
            if (stage[0] != before) since[0] = h.getTick();
            h.assertTrue(stage[0] != 5 || h.getTick() - since[0] < 120, "His own potion after the hand-over is not drunk");
        });
    }

    /** A zombie two blocks from him that stands where it is, out of the noon sun. */
    private static net.minecraft.world.entity.monster.Zombie foe(GameTestHelper h, CompanionEntity c) {
        var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(h.getLevel());
        zombie.moveTo(c.getX() - 2, c.getY(), c.getZ(), 0, 0);
        zombie.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, -1));
        zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
        h.getLevel().addFreshEntity(zombie);
        return zombie;
    }

    private static void give(CompanionEntity c, ItemStack stack) {
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).isEmpty()) { c.setItem(slot, stack); return; }
    }
}
