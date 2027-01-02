package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/** A long goal's smelt that parks as his own batch: the stage that starts again must wait for that furnace, not set down another. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGoalSmeltTests {
    @AfterBatch(batch = "goal_smelt") public static void afterGoalSmelt(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /**
     * The iron of his first pickaxe for diamond gear is in the furnace, diamonds are in sight and no other iron is: he waits for the pickaxe. Before, he
     * went for the diamonds without one every few seconds while the batch cooked, and each time spent an attempt of that stage.
     */
    @GameTest(template = "tall_tree", batch = "goal_smelt", timeoutTicks = 2400)
    public static void diamondsForGearWaitForThePickaxeStillInTheFurnace(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        h.setBlock(new BlockPos(17, 1, 16), Blocks.CRAFTING_TABLE); h.setBlock(new BlockPos(19, 1, 16), Blocks.FURNACE); h.setBlock(new BlockPos(16, 1, 21), Blocks.DIAMOND_ORE);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = player(h);
        p.teleportTo(c.getX() - 5, c.getY(), c.getZ() - 5); c.setOwnerId(p.getUUID()); c.setSearchRadius(16); c.setLifestyle(false, false);
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID()); CompanionEvents.getOwnedCompanion(p);
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE)); c.setItem(1, new ItemStack(Items.RAW_IRON, 3)); c.setItem(2, new ItemStack(Items.COAL, 2)); c.setItem(3, new ItemStack(Items.STICK, 4));
        h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", "gear_up", 2).success(), "Goal not accepted");
        boolean[] cooked = {false};
        h.onEachTick(() -> {
            if (CompanionAgendaTests.count(c, Items.IRON_PICKAXE) > 0) return;
            cooked[0] |= c.batches().summaries().stream().anyMatch(batch -> batch.orphan());
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            int tries = goal.counter("materials:diamond")[0];
            h.assertTrue(tries == 0, "He went for diamonds with the iron of his pickaxe still in the furnace, tries " + tries + ": " + goal.reason());
        });
        h.succeedWhen(() -> {
            h.assertTrue(cooked[0], "The iron did not cook as a batch of his own: " + c.getLastTaskResult());
            h.assertTrue(CompanionAgendaTests.count(c, Items.IRON_PICKAXE) == 1, "No iron pickaxe yet: " + c.getStoredItemsSummary() + " / " + c.getLastTaskResult());
        });
    }

    /** Eight logs cook 80 seconds, past the park limit: the first step ends parked, the stage's second run waits for the same furnace and sets down no other. */
    @GameTest(template = "tall_tree", batch = "goal_smelt", timeoutTicks = 4000)
    public static void aGoalCharcoalBatchPastTheParkLimitUsesOneFurnaceAndIsCollected(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = player(h);
        p.teleportTo(c.getX() - 5, c.getY(), c.getZ() - 5); c.setOwnerId(p.getUUID()); c.setSearchRadius(16); c.setLifestyle(false, false);
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID()); CompanionEvents.getOwnedCompanion(p);
        c.setItem(0, new ItemStack(Items.OAK_LOG, 8)); c.setItem(1, new ItemStack(Items.COAL, 3)); c.setItem(2, new ItemStack(Items.FURNACE, 3));

        var first = goalStep(h, p);
        AtomicReference<CompletableFuture<CompanionPlanRunner.Outcome>> second = new AtomicReference<>();
        h.onEachTick(() -> {
            if (!first.isDone() || second.get() != null) return;
            // The stage gathered logs again before it started over: the furnace still cooking the first lot is the one to wait for.
            c.setItem(3, new ItemStack(Items.OAK_LOG, 8));
            second.set(goalStep(h, p));
        });
        h.succeedWhen(() -> {
            h.assertTrue(first.isDone() && first.join().cancelled(), "The first smelt did not park and end the goal's step");
            h.assertTrue(second.get() != null && second.get().isDone(), "The second run of the stage did not finish");
            h.assertTrue(furnaces(h) == 1, "Not exactly one furnace placed: " + furnaces(h));
            var bag = CompanionEvents.getOwnedCompanion(p);
            h.assertTrue(count(bag, Items.CHARCOAL) == 8 && count(bag, Items.OAK_LOG) == 8, "Not the first lot back as charcoal, the second lot untouched: " + bag.getStoredItemsSummary());
            h.assertTrue(bag.batches().summaries().isEmpty(), "A batch is left behind: " + bag.batches().summaries());
        });
    }

    /**
     * Three fights, each while he is on his way to the furnace with the goal's ingots, put the batch back and are no failure of it: the goal still takes its
     * iron from there. Before, the third one gave the batch up, and the goal went for other iron.
     */
    @GameTest(template = "tall_tree", batch = "goal_smelt", timeoutTicks = 4000)
    public static void threeFightsOnTheWayToTheFurnaceDoNotCostTheGoalItsIron(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        BlockPos furnace = new BlockPos(24, 1, 16);
        h.setBlock(furnace, Blocks.FURNACE); h.setBlock(new BlockPos(17, 1, 16), Blocks.CRAFTING_TABLE);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = player(h);
        p.teleportTo(c.getX() - 5, c.getY(), c.getZ() - 5); c.setOwnerId(p.getUUID()); c.setSearchRadius(16); c.setLifestyle(false, false);
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID()); CompanionEvents.getOwnedCompanion(p);
        // The set takes 29 ingots: the last four are the ones in the furnace.
        c.setItem(0, new ItemStack(Items.IRON_INGOT, 25)); c.setItem(1, new ItemStack(Items.STICK, 3));
        c.setItem(2, new ItemStack(Items.RAW_IRON, 4)); c.setItem(3, new ItemStack(Items.COAL, 2));
        h.assertTrue(CompanionEvents.executeAction(p, "smelt_items", "minecraft:raw_iron", 4).success(), "Smelt order not accepted");
        c.markDeedParkable(c.activeWorkId());
        h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", "gear_up", 1).success(), "Goal not accepted");
        int[] fights = {0};
        Zombie[] foe = {null};
        Container oven = (Container) h.getBlockEntity(furnace);
        h.onEachTick(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(goal.state() != CompanionAgenda.State.BLOCKED && c.autonomy().said().stream().noneMatch(line -> line.contains("Не вышло забрать")),
                    "The iron in the furnace was given up after " + fights[0] + " fights: " + goal.state() + " " + goal.reason() + " " + c.autonomy().said());
            if (foe[0] != null) {
                if (goal.state() == CompanionAgenda.State.PAUSED_DANGER) {
                    foe[0].discard(); foe[0] = null; c.setTarget(null); fights[0]++;
                } else c.setTarget(foe[0]);
                return;
            }
            // The collecting work holds the batch: it is out of the list with the ingots still in the furnace.
            boolean collecting = CompanionAgenda.running(p.getUUID()) && c.hasActiveWorkOrder() && c.batches().summaries().isEmpty() && oven.getItem(2).getCount() == 4;
            if (fights[0] >= 3 || !collecting) return;
            BlockPos away = h.absolutePos(new BlockPos(10, 1, 16));
            c.teleportTo(away.getX() + .5, away.getY(), away.getZ() + .5);
            foe[0] = h.spawn(EntityType.ZOMBIE, 8, 1, 16);
            foe[0].setNoAi(true); foe[0].setInvulnerable(true); foe[0].setPersistenceRequired();
            c.setTarget(foe[0]);
        });
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
            h.assertTrue(fights[0] == 3, "Only " + fights[0] + " fights on the way to the furnace: " + goal.state() + " " + c.getLastTaskResult());
            h.assertTrue(goal.state() == CompanionAgenda.State.COMPLETED, "Goal incomplete: " + goal.state() + " " + goal.reason() + " / " + c.getLastTaskResult());
            h.assertTrue(oven.isEmpty() && c.batches().summaries().isEmpty(), "Left in the furnace: " + oven.getItem(2) + " " + c.batches().summaries());
        });
    }

    private static CompletableFuture<CompanionPlanRunner.Outcome> goalStep(GameTestHelper h, ServerPlayer p) {
        var port = CompanionServerPlanPort.forGoal(new CompanionPlanScheduler(h.getLevel().getServer()), p.getUUID(), CompanionDiagnostics.newTrace(), () -> false);
        List<PlannedAction> plan = new ArrayList<>(List.of(new PlannedAction("smelt_items", 0, 8, "charcoal")));
        return CompanionPlanRunner.run(plan, port);
    }

    private static int furnaces(GameTestHelper h) {
        int n = 0;
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) if (h.getBlockState(new BlockPos(x, 1, z)).is(Blocks.FURNACE)) n++;
        return n;
    }

    private static int count(CompanionEntity c, Item item) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(item)) n += c.getItem(i).getCount();
        return n;
    }

    private static ServerPlayer player(GameTestHelper h) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, p, cookie); p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); p.setInvulnerable(true);
        return p;
    }
}
