package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Obsidian under water he does not hold for his own (game 31.12: his own pour of before a reload): twenty-five blocks were mined
 * from the ledge, the current carried the drops off, two came into his bag. Each scene is a lake of five by five obsidian, one
 * block thick over lava, water over all of it.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionObsidianFloodTests {
    private static final int GROUND = 6, WEST = 14, NORTH = 14, SIZE = 5;

    /** One source, as his own pour is left by a reload; his only bucket has been filled elsewhere since. */
    @GameTest(template = "tall_tree", batch = "obsidian_flood", timeoutTicks = 4000)
    public static void aLakeUnderOneSourceGivesItsTen(GameTestHelper h) {
        flooded(h, List.of(new BlockPos(16, GROUND, 16)), Items.WATER_BUCKET);
    }

    /** The same with his bucket empty: the source goes back into it. */
    @GameTest(template = "tall_tree", batch = "obsidian_flood", timeoutTicks = 4000)
    public static void theOneSourceGoesBackIntoHisEmptyBucket(GameTestHelper h) {
        flooded(h, List.of(new BlockPos(15, GROUND, 17)), Items.BUCKET);
    }

    /** Still water along one side and running over the rest, as an aquifer floods a lake: no one block stops it. */
    @GameTest(template = "tall_tree", batch = "obsidian_flood", timeoutTicks = 4800)
    public static void aLakeUnderManySourcesGivesItsTen(GameTestHelper h) {
        flooded(h, List.of(new BlockPos(18, GROUND, 14), new BlockPos(18, GROUND, 15), new BlockPos(18, GROUND, 16),
                new BlockPos(18, GROUND, 17), new BlockPos(18, GROUND, 18)), Items.WATER_BUCKET);
    }

    /** What he mines never comes to him (here taken away at once): three blocks, and he leaves the lake. */
    @GameTest(template = "tall_tree", batch = "obsidian_flood", timeoutTicks = 3000)
    public static void threeDropsThatDoNotComeInEndTheMining(GameTestHelper h) {
        lost(h, List.of(new BlockPos(18, GROUND, 15), new BlockPos(18, GROUND, 16), new BlockPos(18, GROUND, 17)), 3);
    }

    /** The same under one source: its drops wait for the water to be stopped, so he learns of it after the ten, and mines no eleventh. */
    @GameTest(template = "tall_tree", batch = "obsidian_flood", timeoutTicks = 4000)
    public static void aLakeWhoseTenAreLostIsLeft(GameTestHelper h) {
        lost(h, List.of(new BlockPos(16, GROUND, 16)), 10);
    }

    private static void lost(GameTestHelper h, List<BlockPos> sources, int blocks) {
        CompanionEntity c = lake(h, sources, Items.WATER_BUCKET);
        int[] mined = {0};
        h.onEachTick(() -> {
            for (var drop : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(new BlockPos(16, GROUND, 16))).inflate(12)))
                if (drop.isAlive() && drop.getItem().is(Items.OBSIDIAN)) { mined[0]++; drop.discard(); }
        });
        h.runAfterDelay(60, () -> {
            var future = order(h, c);
            h.succeedWhen(() -> {
                h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running, mined " + mined[0]);
                h.assertTrue(mined[0] == blocks, "Mined " + mined[0] + " blocks for nothing: " + future.join().report());
            });
        });
    }

    private static CompletableFuture<CompanionPlanRunner.Outcome> order(GameTestHelper h, CompanionEntity c) {
        var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"obtain_item\",\"item\":\"minecraft:obsidian\",\"count\":10}]"));
        return CompanionPlanRunner.run(plan, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), c.getOwnerId(), "gametest-obsidian-flood-" + c.getUUID(), () -> false));
    }

    /** The lake and him beside it, with a diamond pickaxe, this bucket and some cobblestone. */
    private static CompanionEntity lake(GameTestHelper h, List<BlockPos> sources, Item bucket) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 6; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            boolean lake = x >= WEST && x < WEST + SIZE && z >= NORTH && z < NORTH + SIZE;
            h.setBlock(new BlockPos(x, y, z), y == 0 || border ? Blocks.BEDROCK : y > GROUND || lake && y == GROUND ? Blocks.AIR
                    : !lake ? Blocks.STONE : y == GROUND - 1 ? Blocks.OBSIDIAN : y >= GROUND - 3 ? Blocks.LAVA : Blocks.STONE);
        }
        for (BlockPos source : sources) h.setBlock(source, Blocks.WATER);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 11, GROUND + 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(8, GROUND + 1, 14));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(16);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(bucket));
        c.setItem(2, new ItemStack(Items.COBBLESTONE, 16));
        return c;
    }

    private static void flooded(GameTestHelper h, List<BlockPos> sources, Item bucket) {
        CompanionEntity c = lake(h, sources, bucket);
        ServerLevel level = h.getLevel();
        Set<BlockPos> whole = new HashSet<>();
        int[] mined = {0};
        float health = c.getHealth();
        h.onEachTick(() -> {
            for (BlockPos pos : BlockPos.betweenClosed(h.absolutePos(new BlockPos(WEST, 1, NORTH)), h.absolutePos(new BlockPos(WEST + SIZE - 1, GROUND, NORTH + SIZE - 1)))) {
                if (level.getBlockState(pos).is(Blocks.OBSIDIAN)) whole.add(pos.immutable());
                else if (whole.remove(pos)) mined[0]++;
            }
            h.assertTrue(!c.isInLava() && c.getHealth() >= health, "Hurt at the lake: " + c.getHealth() + ", in lava " + c.isInLava());
        });
        // The water has run over the whole lake before he is asked.
        h.runAfterDelay(60, () -> {
            var future = order(h, c);
            h.succeedWhen(() -> {
                int got = c.getMainHandItem().is(Items.OBSIDIAN) ? c.getMainHandItem().getCount() : 0;
                for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.OBSIDIAN)) got += c.getItem(slot).getCount();
                h.assertTrue(got >= 10, "In his bag " + got + " of ten, mined " + mined[0] + ": " + c.getLastTaskResult());
                h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running with " + got + ", mined " + mined[0]);
                h.assertTrue(mined[0] <= got + 2, "Mined " + mined[0] + " for " + got + " in his bag");
            });
        });
    }
}
