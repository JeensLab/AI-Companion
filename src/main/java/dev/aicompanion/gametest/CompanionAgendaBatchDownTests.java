package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFacts;
import dev.aicompanion.entity.CompanionFurnaceBatches;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static dev.aicompanion.gametest.CompanionDiamondGoalTests.report;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.start;
import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.count;

/**
 * Ticket 393: a batch cooked in a furnace above while he is down in his mine. It waits until he is up for another reason, unless the step
 * cannot do without it. The furnaces stand on the surface, the batches are ready before the goal begins at the end of his tunnel.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAgendaBatchDownTests {
    private static final int TUNNEL = 6, DUG = 3, CHOPS = 3, TIMEOUT = 12000;

    private CompanionAgendaBatchDownTests() { }

    @AfterBatch(batch = "batch_down") public static void after(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** The live run: fed and lit, he does not climb for the meat; once up, he takes it. */
    @GameTest(template = "marathon_cave", batch = "batch_down", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void cookedMeatWaitsWhileHeDigsBelow(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, bag(32, 8, new ItemStack(Items.MUTTON, CHOPS)));
        Runnable down = downAfter(h, r, List.of(new Order("minecraft:mutton", CHOPS)));
        CompanionEntity c = r.c();
        int[] opened = {-1};
        boolean[] up = {false};
        h.succeedWhen(() -> {
            down.run();
            if (!up[0]) {
                if (c.batches().summaries().isEmpty() || !CompanionFacts.of(c).belowMine()) h.fail("He went up for the batch | " + report(h, r));
                if (opened[0] < 0) opened[0] = c.mineSite().opened();
                h.assertTrue(c.mineSite().opened() >= opened[0] + DUG, "Not digging on yet | " + report(h, r));
                CompanionEvents.executeAction(r.p(), "stop", "", 1);
                BlockPos top = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER + 3));
                c.teleportTo(top.getX() + .5, top.getY(), top.getZ() + .5);
                CompanionAgenda.resume(r.p(), c);
                up[0] = true;
            }
            h.assertTrue(count(c, Items.COOKED_MUTTON) == CHOPS && c.batches().summaries().isEmpty(), "Up, and the batch is not taken yet | " + report(h, r));
        });
    }

    /** Charcoal with half a kit of torches left is no reason to climb: what he has is enough to dig on. */
    @GameTest(template = "marathon_cave", batch = "batch_down", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void charcoalWaitsWhileHeStillHasTorches(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, bag(16, 8, new ItemStack(Items.OAK_LOG, CHOPS)));
        Runnable down = downAfter(h, r, List.of(new Order("charcoal", CHOPS)));
        CompanionEntity c = r.c();
        int[] opened = {-1};
        h.succeedWhen(() -> {
            down.run();
            if (c.batches().summaries().isEmpty()) h.fail("He went up for the charcoal | " + report(h, r));
            if (opened[0] < 0) opened[0] = c.mineSite().opened();
            h.assertTrue(c.mineSite().opened() >= opened[0] + DUG, "Not digging on yet | " + report(h, r));
        });
    }

    /** No torch and no coal: the charcoal is what the dig needs. */
    @GameTest(template = "marathon_cave", batch = "batch_down", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void withTheTorchesOutHeGoesForTheCharcoal(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false, bag(0, 8, new ItemStack(Items.OAK_LOG, CHOPS)));
        fetches(h, r, downAfter(h, r, List.of(new Order("charcoal", CHOPS))), Items.CHARCOAL);
    }

    /** Nothing to eat, and the food is in a furnace; the charcoal cooked before it could have waited, the meat behind it cannot. */
    @GameTest(template = "marathon_cave", batch = "batch_down", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void hungryHeGoesForTheMeatCookedAfterTheCharcoal(GameTestHelper h) {
        CompanionDiamondGoalTests.Rig r = CompanionDiamondGoalTests.rig(h, false,
                bag(32, 0, new ItemStack(Items.OAK_LOG, CHOPS), new ItemStack(Items.MUTTON, CHOPS)));
        fetches(h, r, downAfter(h, r, List.of(new Order("charcoal", CHOPS), new Order("minecraft:mutton", CHOPS))), Items.COOKED_MUTTON);
    }

    private static void fetches(GameTestHelper h, CompanionDiamondGoalTests.Rig r, Runnable down, Item product) {
        h.succeedWhen(() -> {
            down.run();
            h.assertTrue(count(r.c(), product) >= CHOPS, "Not fetched yet | " + report(h, r));
        });
    }

    private record Order(String item, int count) { }

    private static ItemStack[] bag(int torches, int bread, ItemStack... raw) {
        List<ItemStack> bag = new ArrayList<>(List.of(new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.STONE_SWORD), new ItemStack(Items.STONE_PICKAXE),
                new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.COBBLESTONE, 32), new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.OAK_PLANKS, 16)));
        if (torches > 0) bag.add(new ItemStack(Items.TORCH, torches));
        if (bread > 0) bag.add(new ItemStack(Items.BREAD, bread));
        bag.addAll(List.of(raw));
        return bag.toArray(ItemStack[]::new);
    }

    /**
     * Cooks the orders one after another into batches of his own, and once all are ready puts him at the end of his tunnel and starts the goal
     * there: the light engine runs between ticks, so only when the tunnel reads as roofed over. Throws until the goal has begun.
     */
    private static Runnable downAfter(GameTestHelper h, CompanionDiamondGoalTests.Rig r, List<Order> orders) {
        CompanionEntity c = r.c();
        for (int i = 0; i < orders.size(); i++) h.setBlock(new BlockPos(CENTER + 2, GROUND + 1, CENTER - 1 + 2 * i), Blocks.FURNACE);
        int[] ordered = {0};
        boolean[] down = {false}, started = {false}, stepped = {false};
        return () -> {
            if (!down[0]) {
                h.assertTrue(!c.hasActiveWorkOrder(), "Still loading the furnace | " + report(h, r));
                // Left behind, not following, he does not fetch a cooked batch by himself before the goal begins.
                c.setFollowing(false);
                if (ordered[0] < orders.size()) {
                    Order next = orders.get(ordered[0]++);
                    h.assertTrue(CompanionEvents.executeAction(r.p(), "smelt_items", next.item(), next.count()).success(), "Smelt order not accepted");
                    c.markDeedParkable(c.activeWorkId());
                }
                long cooked = c.batches().summaries().stream().filter(batch -> c.batches().state(batch.id()).status() == CompanionFurnaceBatches.Status.READY).count();
                h.assertTrue(cooked == orders.size(), "Not cooked yet, " + cooked + " | " + report(h, r));
                carveMine(h, c, TUNNEL);
                BlockPos end = c.mineSite().foot().relative(Direction.WEST, TUNNEL);
                c.teleportTo(end.getX() + .5, end.getY(), end.getZ() + .5);
                down[0] = true;
            }
            if (!started[0]) {
                h.assertTrue(c.onGround() && CompanionFacts.of(c).inMine(), "Not in his tunnel yet | " + report(h, r));
                start(h, r, 2);
                started[0] = true;
            }
            if (!stepped[0]) {
                h.assertTrue(CompanionAgenda.running(r.p().getUUID()), "The goal takes no step yet | " + report(h, r));
                stepped[0] = true;
            }
        };
    }
}
