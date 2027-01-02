package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionPillar;
import dev.aicompanion.entity.CompanionPillarPlan;
import dev.aicompanion.entity.CompanionPicking;
import dev.aicompanion.entity.CompanionPlayerBuilds;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** Real movement, finite materials, interruption and ownership checks for temporary tree supports. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPillarTests {
    private static final int TREE_HEIGHT = 9;
    private static final int SOIL_SUPPLY = 8;

    @GameTest(template = "tall_tree", timeoutTicks = 1000)
    public static void climbsTallTreeAndRecoversOwnSoil(GameTestHelper helper) {
        CompanionEntity companion = setup(helper, true);
        double initialY = companion.getY();
        boolean[] climbed = {false};
        boolean[] placedSupports = {false};
        helper.onEachTick(() -> {
            climbed[0] |= companion.getY() > initialY + 1.0;
            placedSupports[0] |= companion.getTemporarySupportCount() > 0;
        });
        companion.startGatheringLogs(TREE_HEIGHT);
        helper.succeedWhen(() -> {
            helper.assertTrue(!companion.isGatheringTask() && !companion.isRecoveringSupports(), diagnostic(companion));
            helper.assertTrue(remainingLogs(helper) == 0, "Tall trunk was not fully harvested: " + diagnostic(companion));
            helper.assertTrue(count(companion, Items.OAK_LOG) == TREE_HEIGHT, "Real harvested logs were lost or invented");
            helper.assertTrue(climbed[0] && placedSupports[0], "High trunk was harvested without a real visible climb");
            assertCleanGround(helper, companion, SOIL_SUPPLY);
            helper.assertTrue(companion.didLastTaskSucceed(), "Completed tall-tree harvest did not report success");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void stopDuringClimbStopsMiningAndRemovesSupports(GameTestHelper helper) {
        CompanionEntity companion = setup(helper, true);
        long[] cancelledAt = {-1};
        int[] logsAfterStop = {-1};
        helper.onEachTick(() -> {
            if (cancelledAt[0] < 0 && companion.getTemporarySupportCount() >= 2) {
                companion.stopGathering();
                logsAfterStop[0] = remainingLogs(helper);
                cancelledAt[0] = helper.getTick();
            }
            if (cancelledAt[0] >= 0) {
                helper.assertTrue(remainingLogs(helper) == logsAfterStop[0], "Stop allowed another tree block to be mined");
            }
        });
        companion.startGatheringLogs(TREE_HEIGHT);
        helper.succeedWhen(() -> {
            helper.assertTrue(cancelledAt[0] >= 0, "Companion never started the climb: " + diagnostic(companion));
            helper.assertTrue(helper.getTick() - cancelledAt[0] >= 40, "Wait for the cancelled miner to settle");
            helper.assertTrue(!companion.isGatheringTask() && !companion.isRecoveringSupports(), diagnostic(companion));
            helper.assertTrue(logsAfterStop[0] > 0, "Cancellation did not happen before the whole trunk was mined");
            assertCleanGround(helper, companion, SOIL_SUPPLY);
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void walksUnderTheSixthLogAndCutsItFromTheGround(GameTestHelper helper) {
        CompanionEntity companion = setup(helper, 6, 0);
        double ground = companion.getY();
        helper.onEachTick(() -> helper.assertTrue(companion.getY() <= ground + .1 && companion.getTemporarySupportCount() == 0,
                "Climbed for a log reachable from the ground: " + diagnostic(companion)));
        companion.startGatheringLogs(6);
        helper.succeedWhen(() -> {
            helper.assertTrue(!companion.isGatheringTask() && !companion.isRecoveringSupports(), diagnostic(companion));
            helper.assertTrue(remainingLogs(helper) == 0 && count(companion, Items.OAK_LOG) == 6, diagnostic(companion));
            helper.assertTrue(companion.didLastTaskSucceed(), companion.getLastTaskResult());
            assertCleanGround(helper, companion, 0);
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void oneSupportIsEnoughForTheSeventhLog(GameTestHelper helper) {
        CompanionEntity companion = setup(helper, 7, 1);
        boolean[] climbed = {false};
        helper.onEachTick(() -> climbed[0] |= companion.getTemporarySupportCount() == 1);
        companion.startGatheringLogs(7);
        helper.succeedWhen(() -> {
            helper.assertTrue(!companion.isGatheringTask() && !companion.isRecoveringSupports(), diagnostic(companion));
            helper.assertTrue(climbed[0] && remainingLogs(helper) == 0 && count(companion, Items.OAK_LOG) == 7, diagnostic(companion));
            assertCleanGround(helper, companion, 1);
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void noSoilSkipsUnreachableTreeWithoutInventingBlocks(GameTestHelper helper) {
        CompanionEntity companion = setup(helper, false);
        boolean[] placedSupport = {false};
        helper.onEachTick(() -> placedSupport[0] |= companion.getTemporarySupportCount() != 0 || remainingDirt(helper) != 0);
        companion.startGatheringLogs(TREE_HEIGHT);
        helper.succeedWhen(() -> {
            helper.assertTrue(!companion.isGatheringTask() && !companion.isRecoveringSupports(), "No-soil target stalled: " + diagnostic(companion));
            helper.assertTrue(helper.getTick() < 600, "Unreachable high logs took too long to skip");
            helper.assertTrue(remainingLogs(helper) > 0, "Tall tree was harvested without enough reach or soil");
            helper.assertTrue(!placedSupport[0] && count(companion, Items.DIRT) == 0, "Temporary soil was created for free");
            helper.assertTrue(!companion.didLastTaskSucceed(), "Partial unreachable gathering claimed full success");
            assertCleanGround(helper, companion, 0);
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1000)
    public static void giantTreeStopsAtSixSupportsAndReturnsToGround(GameTestHelper helper) {
        CompanionEntity companion = setup(helper, true);
        for (int y = 10; y <= 18; y++) helper.setBlock(new BlockPos(16, y, 16), Blocks.OAK_LOG);
        int[] maximumSupports = {0};
        helper.onEachTick(() -> {
            maximumSupports[0] = Math.max(maximumSupports[0], companion.getTemporarySupportCount());
            helper.assertTrue(maximumSupports[0] <= 6, "Pillar exceeded its bounded height");
        });
        companion.startGatheringLogs(18);
        helper.succeedWhen(() -> {
            helper.assertTrue(!companion.isGatheringTask() && !companion.isRecoveringSupports(), diagnostic(companion));
            helper.assertTrue(maximumSupports[0] == 6, "Giant tree did not exercise the maximum climb: " + diagnostic(companion));
            helper.assertTrue(!companion.didLastTaskSucceed(), "An inaccessible crown was reported as fully harvested");
            helper.assertTrue(helper.getBlockState(new BlockPos(16, 18, 16)).is(Blocks.OAK_LOG), "Out-of-reach giant crown was destroyed");
            assertCleanGround(helper, companion, SOIL_SUPPLY);
        });
    }

    @GameTest(template = "empty")
    public static void supportOwnershipIsNotTransferredToAnotherDimension(GameTestHelper helper) {
        CompanionEntity companion = helper.spawn(AICompanionMod.COMPANION.get(), 2, 1, 2);
        companion.setNoAi(true);
        BlockPos support = new BlockPos(3, 1, 3);
        helper.setBlock(support, Blocks.DIRT);
        CompoundTag saved = new CompoundTag();
        saved.putLong("PillarBase", helper.absolutePos(support).asLong());
        saved.putString("PillarDimension", "minecraft:the_nether");
        CompoundTag block = new CompoundTag();
        block.putLong("Pos", helper.absolutePos(support).asLong());
        block.putString("Block", "minecraft:dirt");
        ListTag supports = new ListTag();
        supports.add(block);
        saved.put("PillarSupports", supports);
        CompanionPillar controller = new CompanionPillar(companion);
        controller.load(saved);
        helper.assertTrue(!controller.hasSupports() && !controller.isRecovering() && controller.tickCleanup(), "Wrong-dimension ownership was accepted");
        helper.assertTrue(helper.getBlockState(support).is(Blocks.DIRT) && count(companion, Items.DIRT) == 0, "Foreign dirt was removed or refunded");
        helper.succeed();
    }

    /** Series f16b s7 (09.12): off his column into water, he floated by a wall for 6000 ticks; afloat he is never on the ground. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void afloatOutOfReachOfHisSupportsHeLeavesThemInPlace(GameTestHelper helper) {
        BlockPos base = new BlockPos(3, 1, 3);
        helper.setBlock(base, Blocks.DIRT);
        helper.setBlock(base.above(), Blocks.DIRT);
        for (int x = 9; x <= 11; x++) for (int z = 9; z <= 11; z++) for (int y = 1; y <= 4; y++) {
            boolean pool = x == 10 && z == 10;
            helper.setBlock(new BlockPos(x, y, z), !pool ? Blocks.GLASS : y <= 2 ? Blocks.WATER : Blocks.AIR);
        }
        CompanionEntity companion = helper.spawn(AICompanionMod.COMPANION.get(), 10, 2, 10);
        CompoundTag saved = new CompoundTag();
        companion.saveWithoutId(saved);
        saved.putLong("PillarBase", helper.absolutePos(base).asLong());
        saved.putString("PillarDimension", "minecraft:overworld");
        ListTag supports = new ListTag();
        for (BlockPos pos : new BlockPos[]{base, base.above()}) {
            CompoundTag block = new CompoundTag();
            block.putLong("Pos", helper.absolutePos(pos).asLong());
            block.putString("Block", "minecraft:dirt");
            supports.add(block);
        }
        saved.put("PillarSupports", supports);
        companion.load(saved);
        helper.assertTrue(companion.isRecoveringSupports(), "The supports were not taken as his: " + diagnostic(companion));
        helper.succeedWhen(() -> {
            helper.assertTrue(companion.isInWater() && !companion.isRecoveringSupports(), diagnostic(companion));
            helper.assertTrue(helper.getBlockState(base).is(Blocks.DIRT) && helper.getBlockState(base.above()).is(Blocks.DIRT)
                    && count(companion, Items.DIRT) == 0, "Supports out of his reach were taken or refunded");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void savedClimberRecoversSupportsAfterReload(GameTestHelper helper) {
        CompanionEntity original = setup(helper, true);
        CompanionEntity[] active = {original};
        boolean[] reloaded = {false};
        boolean[] restoring = {false};
        int[] logsAtReload = {-1};
        helper.onEachTick(() -> {
            if (!restoring[0] && active[0].getTemporarySupportCount() >= 2) {
                CompanionEntity old = active[0];
                CompoundTag saved = new CompoundTag();
                old.saveWithoutId(saved);
                restoring[0] = true;
                old.discard();
                logsAtReload[0] = remainingLogs(helper);
                // Real world loading preserves UUID. Wait for removal before reusing that identity.
                helper.runAfterDelay(1, () -> {
                    CompanionEntity replacement = AICompanionMod.COMPANION.get().create(helper.getLevel());
                    helper.assertTrue(replacement != null, "Could not restore companion");
                    replacement.load(saved);
                    helper.assertTrue(helper.getLevel().addFreshEntity(replacement) && !replacement.isRemoved(), "Reloaded companion was rejected");
                    active[0] = replacement;
                    reloaded[0] = true;
                });
            }
            if (reloaded[0]) {
                helper.assertTrue(remainingLogs(helper) == logsAtReload[0], "Reload resumed abandoned mining before cleanup");
            }
        });
        original.startGatheringLogs(TREE_HEIGHT);
        helper.succeedWhen(() -> {
            helper.assertTrue(reloaded[0], "Companion never reached a reloadable climb: " + diagnostic(active[0]));
            helper.assertTrue(!active[0].isGatheringTask() && !active[0].isRecoveringSupports(), diagnostic(active[0]));
            assertCleanGround(helper, active[0], SOIL_SUPPLY);
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void replacedSupportIsNotDestroyedOrRefunded(GameTestHelper helper) {
        CompanionEntity companion = setup(helper, true);
        BlockPos[] foreignBlock = {null};
        helper.onEachTick(() -> {
            if (foreignBlock[0] == null && companion.getTemporarySupportCount() >= 2) {
                BlockPos support = lowestDirt(helper);
                helper.assertTrue(support != null, "Support count did not correspond to a real dirt block");
                helper.setBlock(support, Blocks.OBSIDIAN);
                foreignBlock[0] = support;
                companion.stopGathering();
            }
            if (foreignBlock[0] != null) {
                helper.assertTrue(helper.getBlockState(foreignBlock[0]).is(Blocks.OBSIDIAN), "Cleanup destroyed a player-replaced block");
            }
        });
        companion.startGatheringLogs(TREE_HEIGHT);
        helper.succeedWhen(() -> {
            helper.assertTrue(foreignBlock[0] != null, "Companion never placed two supports: " + diagnostic(companion));
            helper.assertTrue(!companion.isGatheringTask() && !companion.isRecoveringSupports(), diagnostic(companion));
            assertCleanGround(helper, companion, SOIL_SUPPLY - 1);
            helper.assertTrue(helper.getBlockState(foreignBlock[0]).is(Blocks.OBSIDIAN), "Player's replacement must remain");
        });
    }

    /** Skyblock probe 15.11: with an empty bag the support soil was dug out of the island itself. Thin ground is never dug for it. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aTreeTopOverAnIslandIsNotReachedByDiggingTheIsland(GameTestHelper helper) {
        final int top = 14; // three layers of soil in the air, nothing under them
        final int trunk = 7; // Only its top log is beyond eye-level reach from the ground.
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 30; y++)
            helper.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : Blocks.AIR);
        for (int x = 10; x <= 22; x++) for (int z = 10; z <= 22; z++) for (int y = top - 2; y <= top; y++)
            helper.setBlock(new BlockPos(x, y, z), y == top ? Blocks.GRASS_BLOCK : Blocks.DIRT);
        for (int y = top + 1; y <= top + trunk; y++) helper.setBlock(new BlockPos(16, y, 16), Blocks.OAK_LOG);
        for (int y = top + trunk; y <= top + trunk + 2; y++) {
            int radius = y == top + trunk + 2 ? 1 : 2;
            for (int x = 16 - radius; x <= 16 + radius; x++) for (int z = 16 - radius; z <= 16 + radius; z++) {
                if (x == 16 && z == 16 && y <= top + trunk) continue;
                helper.setBlock(new BlockPos(x, y, z), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
            }
        }
        CompanionEntity companion = helper.spawn(AICompanionMod.COMPANION.get(), 14, top + 1, 16);
        var owner = helper.makeMockServerPlayerInLevel();
        owner.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        companion.setItem(0, new ItemStack(Items.WOODEN_AXE));
        // A small order, as in the game: the first failed climb already ends it, so the reason must be told the first time.
        companion.startGatheringLogs(2);
        helper.succeedWhen(() -> {
            helper.assertTrue(!companion.isGatheringTask() && !companion.isRecoveringSupports(), diagnostic(companion));
            int broken = 0;
            for (int x = 10; x <= 22; x++) for (int z = 10; z <= 22; z++) for (int y = top - 2; y <= top; y++)
                if (!helper.getBlockState(new BlockPos(x, y, z)).is(y == top ? Blocks.GRASS_BLOCK : Blocks.DIRT)) broken++;
            helper.assertTrue(broken == 0, "Island blocks dug for the support: " + broken + " (" + companion.getLastTaskResult() + ")");
            helper.assertTrue(helper.getBlockState(new BlockPos(16, top + trunk, 16)).is(Blocks.OAK_LOG), "Out-of-reach top was cut");
            helper.assertTrue(companion.getLastTaskResult().contains("нечего подставить"), "No honest result: " + companion.getLastTaskResult());
        });
    }

    /** Cobblestone is a good support block: the pillar of it reaches the top, and the stones come back to the bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500)
    public static void cobblestoneFromTheBagMakesTheSupport(GameTestHelper helper) {
        CompanionEntity companion = setup(helper, false);
        companion.setItem(0, new ItemStack(Items.STONE_AXE)); // a wooden axe would be upgraded out of the cobblestone
        companion.setItem(2, new ItemStack(Items.STONE_PICKAXE)); // takes the stones back at a stone's pace
        companion.setItem(1, new ItemStack(Items.COBBLESTONE, SOIL_SUPPLY));
        boolean[] placed = {false};
        helper.onEachTick(() -> placed[0] |= companion.getTemporarySupportCount() > 0);
        companion.startGatheringLogs(TREE_HEIGHT);
        helper.succeedWhen(() -> {
            helper.assertTrue(!companion.isGatheringTask() && !companion.isRecoveringSupports(), diagnostic(companion));
            helper.assertTrue(placed[0] && remainingLogs(helper) == 0, "Top not reached on cobblestone: " + diagnostic(companion));
            for (int x = 10; x <= 22; x++) for (int z = 10; z <= 22; z++) for (int y = 1; y <= 13; y++)
                helper.assertTrue(!helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.COBBLESTONE), "Cobblestone left in the world");
            helper.assertTrue(count(companion, Items.COBBLESTONE) == SOIL_SUPPLY, "Cobblestone was lost: " + count(companion, Items.COBBLESTONE));
        });
    }

    /**
     * Review of the skyblock fix: six stones taken back with a wooden pickaxe (~58 ticks each for deepslate) take longer than the
     * one 10 s budget of a short cleanup; the rest used to be abandoned in the world. Every stone comes back.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void sixDeepslateSupportsAreAllTakenBackWithAWoodenPickaxe(GameTestHelper helper) {
        CompanionEntity companion = setup(helper, false);
        for (int y = 10; y <= 18; y++) helper.setBlock(new BlockPos(16, y, 16), Blocks.OAK_LOG);
        companion.setItem(0, new ItemStack(Items.STONE_AXE));
        companion.setItem(2, new ItemStack(Items.WOODEN_PICKAXE));
        companion.setItem(1, new ItemStack(Items.COBBLED_DEEPSLATE, SOIL_SUPPLY));
        int[] maximumSupports = {0};
        helper.onEachTick(() -> maximumSupports[0] = Math.max(maximumSupports[0], companion.getTemporarySupportCount()));
        companion.startGatheringLogs(18);
        helper.succeedWhen(() -> {
            helper.assertTrue(!companion.isGatheringTask() && !companion.isRecoveringSupports(), diagnostic(companion));
            // The scene was written for six supports: the climb uses all six, never more, and every support is taken back.
            helper.assertTrue(maximumSupports[0] == 6, "The climb used more than six supports, or none: " + maximumSupports[0] + ", " + diagnostic(companion));
            helper.assertTrue(companion.getTemporarySupportCount() == 0, "Support ownership was not cleared: " + diagnostic(companion));
            for (int x = 10; x <= 22; x++) for (int z = 10; z <= 22; z++) for (int y = 1; y <= 18; y++)
                helper.assertTrue(!helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.COBBLED_DEEPSLATE), "Deepslate left in the world at " + x + "," + y + "," + z);
            helper.assertTrue(count(companion, Items.COBBLED_DEEPSLATE) == SOIL_SUPPLY, "Deepslate was lost: " + count(companion, Items.COBBLED_DEEPSLATE));
            helper.assertTrue(companion.onGround(), "Work completed while companion was still falling");
        });
    }




    /** The new way to a block no walk reaches: off, the climb is refused; on, it starts. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void wayClimbIsRefusedWhenTheBuildWaySwitchIsOff(GameTestHelper helper) {
        CompanionEntity companion = flat(helper);
        companion.setBuildWay(false);
        var target = helper.absolutePos(new BlockPos(10, 10, 8));
        helper.setBlock(new BlockPos(10, 10, 8), Blocks.AIR);
        var outcome = companion.temporaryPillar().tickTowardCell(target, CompanionPillar.MAX_FOUNDATION_SUPPORTS);
        helper.assertTrue(outcome == CompanionPillar.Outcome.FAILED && companion.temporaryPillar().failureReason().contains("switch off"),
                "The way was not refused by its switch: " + outcome + " " + companion.temporaryPillar().failureReason());
        helper.assertTrue(companion.getTemporarySupportCount() == 0, "A column was laid with the way switched off");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void wayClimbStartsWhenTheBuildWaySwitchIsOn(GameTestHelper helper) {
        CompanionEntity companion = flat(helper);
        companion.setBuildWay(true);
        var target = helper.absolutePos(new BlockPos(10, 10, 8));
        helper.setBlock(new BlockPos(10, 10, 8), Blocks.AIR);
        var outcome = companion.temporaryPillar().tickTowardCell(target, CompanionPillar.MAX_FOUNDATION_SUPPORTS);
        helper.assertTrue(outcome != CompanionPillar.Outcome.FAILED && !companion.temporaryPillar().failureReason().contains("switch off"),
                "The way was refused with its switch on: " + outcome + " " + companion.temporaryPillar().failureReason());
        helper.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aJumpAtTheStartDoesNotRefuseTheClimb(GameTestHelper helper) {
        CompanionEntity companion = flat(helper);
        companion.setBuildWay(true);
        BlockPos targetBlock = new BlockPos(10, 10, 8);
        helper.setBlock(targetBlock, Blocks.AIR);
        BlockPos target = helper.absolutePos(targetBlock);
        int[] ticks = {0};
        boolean[] jumped = {false};
        boolean[] ready = {false};
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 8) {
                companion.getJumpControl().jump();
                jumped[0] = true;
            }
            if (!jumped[0] || ticks[0] <= 8 || ready[0]) return;
            var outcome = companion.temporaryPillar().tickTowardCell(target, CompanionPillar.MAX_FOUNDATION_SUPPORTS);
            helper.assertTrue(outcome != CompanionPillar.Outcome.FAILED,
                    "The jump start refused the climb: " + outcome + " " + companion.temporaryPillar().failureReason());
            if (outcome == CompanionPillar.Outcome.READY) {
                ready[0] = true;
                companion.temporaryPillar().requestCleanup();
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(jumped[0] && ready[0], "The climb did not reach READY after a jump start: " + diagnostic(companion));
            helper.assertTrue(!companion.isRecoveringSupports(), "The supports were not cleaned up: " + diagnostic(companion));
            helper.assertTrue(companion.getTemporarySupportCount() == 0, "The supports were left in the world: " + diagnostic(companion));
            helper.assertTrue(companion.onGround(), "The cleanup finished while he was still falling: " + diagnostic(companion));
            helper.assertTrue(count(companion, Items.DIRT) == 64, "The soil was not returned: " + count(companion, Items.DIRT) + ", " + diagnostic(companion));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void soulSandIsAStand(GameTestHelper helper) {
        CompanionEntity companion = flat(helper);
        helper.setBlock(new BlockPos(10, 1, 10), Blocks.SOUL_SAND);
        helper.setBlock(new BlockPos(10, 2, 10), Blocks.AIR);
        helper.assertTrue(companion.canStand(helper.absolutePos(new BlockPos(10, 2, 10))),
                "Soul sand, whose face is sturdy but 2/16 below the cell, was not a stand");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void anOpenTrapdoorIsNotAStand(GameTestHelper helper) {
        CompanionEntity companion = flat(helper);
        BlockPos cell = new BlockPos(10, 2, 10);
        helper.setBlock(new BlockPos(10, 1, 10), Blocks.OAK_TRAPDOOR.defaultBlockState()
                .setValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN, true));
        helper.setBlock(cell, Blocks.AIR);
        helper.assertTrue(!companion.canStand(helper.absolutePos(cell)), "An open trapdoor at the cell's edge counted as a stand");
        helper.assertTrue(companion.canStand(helper.absolutePos(new BlockPos(8, 2, 8))), "The flat ground is no stand");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void foundationBudgetAllowsSixteenSupports(GameTestHelper helper) {
        CompanionEntity companion = flat(helper);
        companion.temporaryPillar().tickToward(helper.absolutePos(new BlockPos(10, 10, 8)), false, CompanionPillar.MAX_FOUNDATION_SUPPORTS);
        helper.assertTrue(companion.temporaryPillar().attemptBudget() == 400,
                "The foundation budget for sixteen supports is " + companion.temporaryPillar().attemptBudget() + ", not 400");
        helper.succeed();
    }

    @GameTest(template = "way_high", timeoutTicks = 700)
    public static void highColumnKeepsAllSupportsAfterReloadWithASmallerRadius(GameTestHelper helper) {
        CompanionEntity companion = flat(helper);
        companion.setBuildWay(true);
        BlockPos targetBlock = new BlockPos(10, 24, 8);
        helper.setBlock(targetBlock, Blocks.AIR);
        BlockPos target = helper.absolutePos(targetBlock);
        CompanionEntity[] active = {companion};
        boolean[] ready = {false};
        boolean[] reloaded = {false};
        int[] supportsAtReady = {0};
        int[] ticks = {0};
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ready[0] && !reloaded[0]) {
                CompanionEntity old = active[0];
                reloaded[0] = true;
                old.setSearchRadius(16);
                CompoundTag saved = new CompoundTag();
                old.saveWithoutId(saved);
                old.discard();
                helper.runAfterDelay(1, () -> {
                    CompanionEntity replacement = AICompanionMod.COMPANION.get().create(helper.getLevel());
                    helper.assertTrue(replacement != null, "Could not restore companion");
                    replacement.load(saved);
                    helper.assertTrue(helper.getLevel().addFreshEntity(replacement) && !replacement.isRemoved(), "Reloaded companion was rejected");
                    active[0] = replacement;
                });
                return;
            }
            if (ready[0] || ticks[0] < 2) return;
            var outcome = active[0].temporaryPillar().tickTowardCell(target, 64);
            helper.assertTrue(outcome != CompanionPillar.Outcome.FAILED,
                    "The high climb failed: " + outcome + " " + active[0].temporaryPillar().failureReason());
            if (outcome == CompanionPillar.Outcome.READY) {
                ready[0] = true;
                supportsAtReady[0] = active[0].getTemporarySupportCount();
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(ready[0] && reloaded[0], "The high column never reached a reload: " + diagnostic(active[0]));
            helper.assertTrue(supportsAtReady[0] > 16, "The climb did not exercise more supports than the reduced radius: " + supportsAtReady[0]);
            helper.assertTrue(!active[0].isRecoveringSupports(), "Supports were not cleaned up: " + diagnostic(active[0]));
            helper.assertTrue(active[0].getTemporarySupportCount() == 0, "The supports stayed after reload: " + diagnostic(active[0]));
            helper.assertTrue(active[0].onGround(), "The cleanup finished while he was still on the column: " + diagnostic(active[0]));
            helper.assertTrue(count(active[0], Items.DIRT) == 64, "The soil was not returned: " + count(active[0], Items.DIRT) + ", " + diagnostic(active[0]));
        });
    }

    private static CompanionEntity flat(GameTestHelper helper) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            helper.setBlock(new BlockPos(x, 1, z), Blocks.DIRT);
            for (int y = 2; y <= 14; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        CompanionEntity companion = helper.spawn(AICompanionMod.COMPANION.get(), 8, 2, 8);
        var owner = helper.makeMockServerPlayerInLevel();
        owner.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(64);
        companion.setItem(0, new ItemStack(Items.DIRT, 64));
        companion.setFollowing(false);
        return companion;
    }

    /** A player placing a block fires the same event in the test as in play. */
    private static void placedByPlayer(GameTestHelper h, CompanionEntity c, BlockPos cell, BlockState state) {
        h.setBlock(cell, state);
        var player = (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(
                BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(cell)), state, player));
    }

    private static List<BlockPos> supportDirts(GameTestHelper helper) {
        List<BlockPos> dirt = new ArrayList<>();
        for (int y = 2; y <= 14; y++) for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            BlockPos pos = new BlockPos(x, y, z);
            if (helper.getBlockState(pos).is(Blocks.DIRT)) dirt.add(pos);
        }
        return dirt;
    }

    private static BlockPos lowestSupport(GameTestHelper helper, Block block) {
        for (int y = 2; y <= 14; y++) for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            BlockPos pos = new BlockPos(x, y, z);
            if (helper.getBlockState(pos).is(block)) return pos;
        }
        return null;
    }

    private static BlockPos lowestSupportDirt(GameTestHelper helper) {
        return lowestSupport(helper, Blocks.DIRT);
    }

    /** A way climb where the player replaces his lowest dirt support with dirt of his own. */
    private static void replacedDirtSupportOnWay(GameTestHelper helper, boolean switchOff) {
        CompanionEntity companion = flat(helper);
        companion.setBuildWay(true);
        BlockPos targetCell = new BlockPos(10, 10, 8);
        helper.setBlock(targetCell, Blocks.AIR);
        BlockPos target = helper.absolutePos(targetCell);
        BlockPos[] support = {null};
        boolean[] replaced = {false};
        boolean[] ready = {false};
        helper.onEachTick(() -> {
            if (ready[0]) return;
            var outcome = companion.temporaryPillar().tickTowardCell(target, 64);
            if (support[0] == null && companion.getTemporarySupportCount() >= 3) {
                support[0] = lowestSupportDirt(helper);
                helper.assertTrue(support[0] != null, "Three supports did not match three dirt blocks: " + diagnostic(companion));
                placedByPlayer(helper, companion, support[0], Blocks.DIRT.defaultBlockState());
                if (switchOff) companion.setBuildWay(false);
            }
            if (outcome == CompanionPillar.Outcome.READY) {
                companion.temporaryPillar().requestCleanup();
                ready[0] = true;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(ready[0] && !companion.isRecoveringSupports(), "The column did not descend: " + diagnostic(companion));
            helper.assertTrue(support[0] != null && helper.getBlockState(support[0]).is(Blocks.DIRT), "The player's replacement dirt was destroyed");
            helper.assertTrue(companion.getTemporarySupportCount() == 0, "Own supports were left in the world: " + diagnostic(companion));
            helper.assertTrue(count(companion, Items.DIRT) == 63, "The player block was refunded or own soil lost: " + count(companion, Items.DIRT));
            helper.assertTrue(companion.onGround(), "Cleanup finished while he was still falling: " + diagnostic(companion));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void playerDirtReplacingASupportIsLeftWhole(GameTestHelper helper) {
        replacedDirtSupportOnWay(helper, false);
    }

    /** «Стой» stops the pickup; switching the way-building off and on again does not start it anew (#412). */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void theWaySwitchAfterStopLeavesTheDropLying(GameTestHelper helper) {
        CompanionEntity companion = flat(helper);
        companion.setFollowing(false);
        BlockPos at = companion.blockPosition().offset(5, 0, 0);
        ItemEntity drop = new ItemEntity(helper.getLevel(), at.getX() + .5, at.getY(), at.getZ() + .5, new ItemStack(Items.OAK_LOG), 0, 0, 0);
        drop.getPersistentData().putUUID("aicompanion:harvester", companion.getUUID()); // his own harvest, as his drop() tags it
        helper.getLevel().addFreshEntity(drop);
        helper.runAfterDelay(20, () -> companion.setBuildWay(false));
        helper.runAfterDelay(40, () -> companion.setBuildWay(true));
        helper.runAfterDelay(240, () -> {
            helper.assertTrue(drop.isAlive() && count(companion, Items.OAK_LOG) == 0, "He went for the drop after «стой»: " + diagnostic(companion));
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void playerDirtReplacingASupportIsLeftWholeWithTheWayOff(GameTestHelper helper) {
        replacedDirtSupportOnWay(helper, true);
    }

    /** A way climb where the player replaces a middle support with dirt of his own; a side staircase is the control way down. */
    private static void middleSupportReplaced(GameTestHelper helper, boolean stairs, boolean switchOff, boolean blocked, boolean stoneBlocks) {
        CompanionEntity companion = flat(helper);
        companion.setBuildWay(true);
        BlockPos targetCell = new BlockPos(10, 12, 8);
        helper.setBlock(targetCell, Blocks.AIR);
        BlockPos target = helper.absolutePos(targetCell);
        BlockPos[] replaced = {null};
        boolean[] ready = {false};
        boolean[] succeeded = {false};
        long[] doneTick = {-1};
        double footY = companion.getY();
        helper.onEachTick(() -> {
            if (succeeded[0]) return;
            if (!ready[0]) {
                var outcome = companion.temporaryPillar().tickTowardCell(target, 64);
                if (replaced[0] == null && companion.getTemporarySupportCount() >= 8) {
                    List<BlockPos> dirts = supportDirts(helper);
                    helper.assertTrue(dirts.size() >= 6, "Fewer than six supports to replace: " + diagnostic(companion));
                    BlockPos support = dirts.get(5);
                    placedByPlayer(helper, companion, support, Blocks.DIRT.defaultBlockState());
                    if (switchOff) companion.setBuildWay(false);
                    if (stairs) {
                        for (int up = 0; up < 5; up++) {
                            BlockPos step = new BlockPos(support.getX() + 1 + up, support.getY() - 1 - up, support.getZ());
                            helper.setBlock(step, (stoneBlocks ? Blocks.STONE : Blocks.STONE_STAIRS).defaultBlockState());
                        }
                    }
                    replaced[0] = support;
                }
                if (outcome == CompanionPillar.Outcome.READY) {
                    companion.temporaryPillar().requestCleanup();
                    ready[0] = true;
                }
                return;
            }
            if (companion.isRecoveringSupports()) return;
            if (doneTick[0] < 0) doneTick[0] = helper.getTick();
            if (helper.getTick() < doneTick[0] + 40) return;
            succeeded[0] = true;
            helper.assertTrue(helper.getBlockState(replaced[0]).is(Blocks.DIRT), "The player's middle dirt was destroyed");
            helper.assertTrue(companion.getTemporarySupportCount() == 0, "Cleanup left stale ownership: " + diagnostic(companion));
            if (blocked) {
                helper.assertTrue(companion.temporaryPillar().failureReason().contains("помощь со спуском"), "Descent blockage was not named: " + companion.temporaryPillar().failureReason());
                helper.assertTrue(companion.getLastTaskResult().contains("помощь со спуском"), "The player was not told about the descent: " + companion.getLastTaskResult());
                helper.assertTrue(supportDirts(helper).size() == 6, "Unreachable lower supports were not left whole: " + diagnostic(companion));
                helper.assertTrue(count(companion, Items.DIRT) == 58, "Blocked descent credited or lost soil: " + count(companion, Items.DIRT));
                helper.assertTrue(companion.getY() > footY + 1.0D, "He was not left higher on the borrowed block: " + diagnostic(companion));
            } else {
                helper.assertTrue(supportDirts(helper).size() == 1, "Own supports were left behind: " + diagnostic(companion));
                helper.assertTrue(count(companion, Items.DIRT) == 63, "The side staircase did not return all own soil: " + count(companion, Items.DIRT));
                helper.assertTrue(Math.abs(companion.getY() - footY) < 0.25D, "He did not reach the foot of the stairs: " + diagnostic(companion));
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void middleSupportReplacedWithClosedDescentLeavesLowerSupports(GameTestHelper helper) {
        middleSupportReplaced(helper, false, false, true, false);
    }

    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void middleSupportReplacedWithClosedDescentLeavesLowerSupportsWithTheWayOff(GameTestHelper helper) {
        middleSupportReplaced(helper, false, true, true, false);
    }

    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void middleSupportReplacedWithSideStairsCleansAll(GameTestHelper helper) {
        middleSupportReplaced(helper, true, false, false, false);
    }

    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void middleSupportReplacedWithSideStairsCleansAllWithTheWayOff(GameTestHelper helper) {
        middleSupportReplaced(helper, true, true, false, false);
    }

    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void middleSupportReplacedWithStoneBlocksCleansAll(GameTestHelper helper) {
        middleSupportReplaced(helper, true, false, false, true);
    }

    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void middleSupportReplacedWithStoneBlocksCleansAllWithTheWayOff(GameTestHelper helper) {
        middleSupportReplaced(helper, true, true, false, true);
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void playerReplacementSurvivesReloadAndKeepsTheBlock(GameTestHelper helper) {
        replacementSurvivesReload(helper, false);
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void playerReplacementWhileUnloadedSurvivesReload(GameTestHelper helper) {
        replacementSurvivesReload(helper, true);
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void playerCobblestoneReplacementWhileUnloadedSurvivesReload(GameTestHelper helper) {
        replacementSurvivesReload(helper, true, Blocks.COBBLESTONE);
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void playerCobbledDeepslateReplacementWhileUnloadedSurvivesReload(GameTestHelper helper) {
        replacementSurvivesReload(helper, true, Blocks.COBBLED_DEEPSLATE);
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void playerReplacementAtHistoryBoundarySurvivesReload(GameTestHelper helper) {
        replacementSurvivesReload(helper, true, Blocks.DIRT, 4095);
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void playerReplacementPastHistoryBoundarySurvivesReload(GameTestHelper helper) {
        replacementSurvivesReload(helper, true, Blocks.DIRT, 4096);
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void untouchedSupportsReturnAfterHistoryBoundary(GameTestHelper helper) {
        replacementSurvivesReload(helper, false, false, Blocks.DIRT, 4096);
    }

    private static void replacementSurvivesReload(GameTestHelper helper, boolean replaceWhileUnloaded) {
        replacementSurvivesReload(helper, replaceWhileUnloaded, true, Blocks.DIRT, 0);
    }

    private static void replacementSurvivesReload(GameTestHelper helper, boolean replaceWhileUnloaded, Block supportBlock) {
        replacementSurvivesReload(helper, replaceWhileUnloaded, true, supportBlock, 0);
    }

    private static void replacementSurvivesReload(GameTestHelper helper, boolean replaceWhileUnloaded, Block supportBlock, int extraRecords) {
        replacementSurvivesReload(helper, replaceWhileUnloaded, true, supportBlock, extraRecords);
    }

    private static void replacementSurvivesReload(GameTestHelper helper, boolean replaceWhileUnloaded, boolean replace, Block supportBlock, int extraRecords) {
        CompanionEntity original = flat(helper);
        if (supportBlock != Blocks.DIRT) {
            original.setItem(0, new ItemStack(supportBlock.asItem(), 64));
            original.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        }
        original.setBuildWay(true);
        BlockPos targetCell = new BlockPos(10, 10, 8);
        helper.setBlock(targetCell, Blocks.AIR);
        BlockPos target = helper.absolutePos(targetCell);
        CompanionEntity[] active = {original};
        BlockPos[] support = {null};
        boolean[] reloaded = {false};
        helper.onEachTick(() -> {
            if (reloaded[0]) return;
            if (support[0] == null) {
                active[0].temporaryPillar().tickTowardCell(target, 64);
                if (active[0].getTemporarySupportCount() >= 3) {
                    support[0] = lowestSupport(helper, supportBlock);
                    helper.assertTrue(support[0] != null, "Three supports did not match the placed blocks: " + diagnostic(active[0]));
                    if (!replaceWhileUnloaded && replace) placedByPlayer(helper, active[0], support[0], supportBlock.defaultBlockState());
                    CompanionEntity old = active[0];
                    CompoundTag saved = new CompoundTag();
                    old.saveWithoutId(saved);
                    old.discard();
                    helper.runAfterDelay(1, () -> {
                        if (replaceWhileUnloaded && replace) {
                            helper.assertTrue(helper.getLevel().getEntity(old.getUUID()) == null, "Old companion was still loaded after a tick");
                            helper.setBlock(support[0], Blocks.AIR);
                            placedByPlayer(helper, old, support[0], supportBlock.defaultBlockState());
                            helper.assertTrue(CompanionPlayerBuilds.get(helper.getLevel().getServer())
                                            .placedNatural(old.getOwnerId(), helper.getLevel()).test(helper.absolutePos(support[0])),
                                    "The owner's replacement while the companion was unloaded was not registered");
                        }
                        if (extraRecords > 0) {
                            CompanionPlayerBuilds builds = CompanionPlayerBuilds.get(helper.getLevel().getServer());
                            BlockPos base = helper.absolutePos(support[0]);
                            for (int i = 0; i < extraRecords; i++)
                                builds.record(old.getOwnerId(), helper.getLevel(), base.offset(128 + i % 64, 0, 128 + i / 64), Blocks.DIRT.defaultBlockState());
                        }
                        CompanionEntity replacement = AICompanionMod.COMPANION.get().create(helper.getLevel());
                        helper.assertTrue(replacement != null, "Could not restore companion");
                        replacement.load(saved);
                        helper.assertTrue(helper.getLevel().addFreshEntity(replacement) && !replacement.isRemoved(), "Reloaded companion was rejected");
                        active[0] = replacement;
                        reloaded[0] = true;
                    });
                }
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(reloaded[0] && support[0] != null, "The column was not reloaded: " + diagnostic(active[0]));
            helper.assertTrue(!active[0].isRecoveringSupports() && active[0].getTemporarySupportCount() == 0, "Reloaded cleanup did not finish: " + diagnostic(active[0]));
            if (replace) {
                helper.assertTrue(helper.getBlockState(support[0]).is(supportBlock), "Reloaded cleanup destroyed the player's block");
                helper.assertTrue(count(active[0], supportBlock.asItem()) == 63, "Reloaded cleanup lost or refunded soil: " + count(active[0], supportBlock.asItem()));
            } else {
                helper.assertTrue(helper.getBlockState(support[0]).is(Blocks.AIR), "Own support was left in the world: " + diagnostic(active[0]));
                helper.assertTrue(count(active[0], supportBlock.asItem()) == 64, "Untouched supports were not all returned: " + count(active[0], supportBlock.asItem()));
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void supportOverPlayersEarlierBlockIsTakenBack(GameTestHelper helper) {
        CompanionEntity companion = flat(helper);
        companion.setBuildWay(true);
        BlockPos targetCell = new BlockPos(10, 10, 8);
        helper.setBlock(targetCell, Blocks.AIR);
        BlockPos target = helper.absolutePos(targetCell);
        BlockPos staleCell = new BlockPos(9, 2, 8);
        placedByPlayer(helper, companion, staleCell, Blocks.DIRT.defaultBlockState());
        helper.setBlock(staleCell, Blocks.AIR);
        helper.assertTrue(CompanionPlayerBuilds.get(helper.getLevel().getServer())
                        .placedNatural(companion.getOwnerId(), helper.getLevel()).test(helper.absolutePos(staleCell)),
                "The player's old block was not remembered");
        boolean[] ready = {false};
        boolean[] done = {false};
        long[] doneTick = {-1};
        helper.onEachTick(() -> {
            if (done[0]) return;
            if (!ready[0]) {
                var outcome = companion.temporaryPillar().tickTowardCell(target, 64);
                if (outcome == CompanionPillar.Outcome.READY) {
                    helper.assertTrue(helper.getBlockState(staleCell).is(Blocks.DIRT), "The column's foot was not at the old cell: " + diagnostic(companion));
                    companion.temporaryPillar().requestCleanup();
                    ready[0] = true;
                }
                return;
            }
            if (companion.isRecoveringSupports()) return;
            if (doneTick[0] < 0) doneTick[0] = helper.getTick();
            if (helper.getTick() < doneTick[0] + 40) return;
            done[0] = true;
            helper.assertTrue(helper.getBlockState(staleCell).is(Blocks.AIR), "The old player mark kept Oleg's own support in place");
            helper.assertTrue(companion.getTemporarySupportCount() == 0, "Cleanup left supports: " + diagnostic(companion));
            helper.assertTrue(count(companion, Items.DIRT) == 64, "The soil was not all returned: " + count(companion, Items.DIRT));
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void supportInTheNetherKeepsOverworldGraniteMarked(GameTestHelper helper) {
        CompanionEntity companion = flat(helper);
        BlockPos first = new BlockPos(3, 2, 3);
        BlockPos second = new BlockPos(4, 2, 3);
        placedByPlayer(helper, companion, first, Blocks.GRANITE.defaultBlockState());
        placedByPlayer(helper, companion, second, Blocks.GRANITE.defaultBlockState());
        BlockPos absoluteFirst = helper.absolutePos(first);
        BlockPos absoluteSecond = helper.absolutePos(second);
        helper.assertTrue(CompanionPicking.kept(companion, helper.getLevel()).test(absoluteFirst), "Player granite was not protected");
        helper.assertTrue(CompanionPicking.kept(companion, helper.getLevel()).test(absoluteSecond), "Player granite neighbor was not protected");
        var nether = helper.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        helper.assertTrue(nether != null, "No Nether");
        CompanionPillarPlan.rememberSupport(companion.temporaryPillar(), nether, absoluteFirst);
        helper.assertTrue(CompanionPicking.kept(companion, helper.getLevel()).test(absoluteFirst), "Nether support removed the overworld granite mark");
        helper.assertTrue(CompanionPicking.kept(companion, helper.getLevel()).test(absoluteSecond), "The neighboring granite lost its mark");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void loadingColumnReleasesPinsOfForgottenColumns(GameTestHelper helper) {
        CompanionEntity companion = flat(helper);
        BlockPos first = new BlockPos(3, 2, 3);
        BlockPos second = new BlockPos(4, 2, 3);
        helper.setBlock(first, Blocks.DIRT);
        helper.setBlock(second, Blocks.DIRT);
        BlockPos absoluteFirst = helper.absolutePos(first);
        BlockPos absoluteSecond = helper.absolutePos(second);
        CompanionPillarPlan.rememberSupport(companion.temporaryPillar(), helper.getLevel(), absoluteFirst);
        CompanionPillarPlan.rememberSupport(companion.temporaryPillar(), helper.getLevel(), absoluteSecond);
        var builds = CompanionPlayerBuilds.get(helper.getLevel().getServer());
        helper.assertTrue(builds.isPinned(companion.getOwnerId(), helper.getLevel(), absoluteFirst), "First support was not pinned");
        helper.assertTrue(builds.isPinned(companion.getOwnerId(), helper.getLevel(), absoluteSecond), "Second support was not pinned");
        CompoundTag savedFirst = new CompoundTag();
        savedFirst.putLong("PillarBase", absoluteFirst.asLong());
        savedFirst.putString("PillarDimension", "minecraft:overworld");
        ListTag firstSupports = new ListTag();
        CompoundTag firstEntry = new CompoundTag();
        firstEntry.putLong("Pos", absoluteFirst.asLong());
        firstEntry.putString("Block", "minecraft:dirt");
        firstSupports.add(firstEntry);
        savedFirst.put("PillarSupports", firstSupports);
        CompoundTag saved = new CompoundTag();
        saved.putLong("PillarBase", absoluteSecond.asLong());
        saved.putString("PillarDimension", "minecraft:overworld");
        ListTag supports = new ListTag();
        CompoundTag entry = new CompoundTag();
        entry.putLong("Pos", absoluteSecond.asLong());
        entry.putString("Block", "minecraft:dirt");
        supports.add(entry);
        saved.put("PillarSupports", supports);
        CompanionPillar restored = new CompanionPillar(companion);
        restored.load(savedFirst);
        helper.assertTrue(builds.isPinned(companion.getOwnerId(), helper.getLevel(), absoluteFirst), "First load did not pin its support");
        helper.assertTrue(!builds.isPinned(companion.getOwnerId(), helper.getLevel(), absoluteSecond), "First load kept the other column's pinned cell");
        restored.load(saved);
        helper.assertTrue(!builds.isPinned(companion.getOwnerId(), helper.getLevel(), absoluteFirst), "Second load kept the forgotten column's pinned cell");
        helper.assertTrue(builds.isPinned(companion.getOwnerId(), helper.getLevel(), absoluteSecond), "Saved support lost its pinned cell");
        restored.abandon();
        helper.assertTrue(!builds.isPinned(companion.getOwnerId(), helper.getLevel(), absoluteSecond), "Abandoned column kept its pinned cell");
        helper.succeed();
    }

    private static CompanionEntity setup(GameTestHelper helper, boolean giveSoil) {
        return setup(helper, TREE_HEIGHT, giveSoil ? SOIL_SUPPLY : 0);
    }

    private static CompanionEntity setup(GameTestHelper helper, int height, int soil) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        for (int y = 1; y <= height; y++) helper.setBlock(new BlockPos(16, y, 16), Blocks.OAK_LOG);
        // The crown is real collision-bearing foliage, with enough room below it for a short pillar.
        for (int y = height; y <= height + 2; y++) {
            int radius = y == height + 2 ? 1 : 2;
            for (int x = 16 - radius; x <= 16 + radius; x++) for (int z = 16 - radius; z <= 16 + radius; z++) {
                if (x == 16 && z == 16 && y <= height) continue;
                helper.setBlock(new BlockPos(x, y, z), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
            }
        }
        CompanionEntity companion = helper.spawn(AICompanionMod.COMPANION.get(), 14, 1, 16);
        var owner = helper.makeMockServerPlayerInLevel();
        owner.teleportTo(companion.getX() - 5, companion.getY(), companion.getZ() - 5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner); // Merge the login-created companion into this test's canonical entity.
        companion.setSearchRadius(16);
        companion.setItem(0, new ItemStack(Items.WOODEN_AXE));
        if (soil > 0) companion.setItem(1, new ItemStack(Items.DIRT, soil));
        return companion;
    }

    private static int count(CompanionEntity companion, Item item) {
        int result = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) {
            ItemStack stack = companion.getItem(slot);
            if (stack.is(item)) result += stack.getCount();
        }
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            ItemStack stack = companion.getItemBySlot(slot);
            if (stack.is(item)) result += stack.getCount();
        }
        return result;
    }

    private static int remainingLogs(GameTestHelper helper) {
        int count = 0;
        for (int y = 1; y <= TREE_HEIGHT; y++) if (helper.getBlockState(new BlockPos(16, y, 16)).is(Blocks.OAK_LOG)) count++;
        return count;
    }

    private static int remainingDirt(GameTestHelper helper) {
        int count = 0;
        for (int x = 10; x <= 22; x++) for (int z = 10; z <= 22; z++) for (int y = 1; y <= 13; y++) {
            if (helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.DIRT)) count++;
        }
        return count;
    }

    private static BlockPos lowestDirt(GameTestHelper helper) {
        for (int y = 1; y <= 13; y++) for (int x = 10; x <= 22; x++) for (int z = 10; z <= 22; z++) {
            BlockPos pos = new BlockPos(x, y, z);
            if (helper.getBlockState(pos).is(Blocks.DIRT)) return pos;
        }
        return null;
    }

    private static void assertCleanGround(GameTestHelper helper, CompanionEntity companion, int expectedSoil) {
        helper.assertTrue(companion.getTemporarySupportCount() == 0, "Support ownership was not cleared");
        helper.assertTrue(remainingDirt(helper) == 0, "Temporary dirt was left in the world");
        helper.assertTrue(count(companion, Items.DIRT) == expectedSoil, "Soil was lost or duplicated: expected " + expectedSoil + ", found " + count(companion, Items.DIRT));
        helper.assertTrue(companion.onGround(), "Work completed while companion was still falling");
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            helper.assertTrue(helper.getBlockState(new BlockPos(x, 0, z)).is(Blocks.STONE), "Cleanup changed the original floor");
        }
    }

    private static String diagnostic(CompanionEntity companion) {
        return "gathering=" + companion.isGatheringTask() + ", recovering=" + companion.isRecoveringSupports()
                + ", removed=" + companion.isRemoved() + ", grounded=" + companion.onGround()
                + ", supports=" + companion.getTemporarySupportCount() + ", y=" + companion.getY()
                + ", report=" + companion.getLastTaskResult();
    }
}
