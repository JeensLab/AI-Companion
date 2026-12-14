package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionPillar;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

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
            // The swing is the hand's from the eye (WORK_REACH), so a vein is reached from lower stands than before: at most the
            // six the scene was written for, never more, and every support taken back.
            helper.assertTrue(maximumSupports[0] > 0 && maximumSupports[0] <= 6,
                    "The climb used more than six supports, or none: " + maximumSupports[0] + ", " + diagnostic(companion));
            helper.assertTrue(companion.getTemporarySupportCount() == 0, "Support ownership was not cleared: " + diagnostic(companion));
            for (int x = 10; x <= 22; x++) for (int z = 10; z <= 22; z++) for (int y = 1; y <= 18; y++)
                helper.assertTrue(!helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.COBBLED_DEEPSLATE), "Deepslate left in the world at " + x + "," + y + "," + z);
            helper.assertTrue(count(companion, Items.COBBLED_DEEPSLATE) == SOIL_SUPPLY, "Deepslate was lost: " + count(companion, Items.COBBLED_DEEPSLATE));
            helper.assertTrue(companion.onGround(), "Work completed while companion was still falling");
        });
    }

    /**
     * A fight holds a climb, and the same climb goes on once the fight is over: with a live target the column answers WORKING,
     * knows it waits (so the work's stall watchdog does not age) and lays no support; a foe that stays alive past the bound
     * does not hold it for ever — the pause is spent after its 45 seconds, the column climbs with the foe still there, and with
     * the foe gone the same column builds to the block and comes READY (the judge, 30.11).
     */
    @GameTest(template = "way_high", timeoutTicks = 1400)
    public static void aFightHoldsTheClimbAndTheClimbGoesOnAfterIt(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(16);
        c.setItem(0, new ItemStack(Items.DIRT, 16));
        c.setItem(1, new ItemStack(Items.STONE_PICKAXE));
        // Beside the column line: a block in the column's own cells is no clear column to plan from. The pillar takes absolute
        // cells, the helper's setBlock relative ones.
        BlockPos relative = new BlockPos(17, 7, 16);
        BlockPos block = h.absolutePos(relative);
        h.setBlock(relative, Blocks.PUMPKIN);
        var zombie = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, 19, 1, 16);
        zombie.setNoAi(true);
        int[] stage = {0};
        int[] pausedTicks = {0};
        boolean[] spent = {false};
        boolean[] climbedInFight = {false};
        int[] refused = {0};
        String[] why = {""};
        h.onEachTick(() -> {
            zombie.setHealth(zombie.getMaxHealth());
            switch (stage[0]) {
                case 0 -> {
                    c.setTarget(zombie);
                    var out = c.temporaryPillar().tickToward(block, false, 8);
                    h.assertTrue(out == CompanionPillar.Outcome.WORKING, "The climb went on in a fight: " + out
                            + ", supports " + c.getTemporarySupportCount() + ", target " + c.getTarget());
                    h.assertTrue(c.getTemporarySupportCount() == 0, "A support was laid in a fight: " + c.getTemporarySupportCount());
                    h.assertTrue(c.temporaryPillar().waitingForFight(), "The column does not know it waits for a fight");
                    if (h.getTick() >= 40) stage[0] = 1;
                }
                case 1 -> {
                    // The foe stays alive: the pause must be spent after its bound, and the column then climbs with the foe there.
                    c.setTarget(zombie);
                    var out = c.temporaryPillar().tickToward(block, false, 8);
                    if (c.temporaryPillar().waitingForFight()) pausedTicks[0]++;
                    else if (pausedTicks[0] >= 800) spent[0] = true;
                    h.assertTrue(pausedTicks[0] <= 1100, "The pause outlived its bound: " + pausedTicks[0]);
                    climbedInFight[0] |= spent[0] && c.getTemporarySupportCount() > 0;
                    if (spent[0] && c.getTemporarySupportCount() > 0) { zombie.discard(); c.setTarget(null); stage[0] = 2; }
                }
                case 2 -> {
                    var out = c.temporaryPillar().tickToward(block, false, 8);
                    if (out == CompanionPillar.Outcome.READY) { stage[0] = 3; h.succeed(); }
                    else if (out == CompanionPillar.Outcome.FAILED) { refused[0]++; why[0] = c.temporaryPillar().failureReason(); }
                    h.assertTrue(refused[0] < 60, "The climb never went on after the fight: " + why[0]
                            + ", supports " + c.getTemporarySupportCount() + ", at " + c.blockPosition());
                }
                default -> { }
            }
        });
    }

    /**
     * A stand raised for a fight, with a drop of that fight at his feet, comes down once the drop is in his bag: the goal's own ask
     * for the descent ({@link CompanionPillar#requestCleanupAfterFight}) finds the column held for the drop, the column stays while
     * the drop is there, and with it taken the column comes down and its blocks are back in the bag. A regression pin of that order:
     * the row is green at the old order too, because a column held for a drop is never held for a fight at the same moment — the drop
     * hold is taken only while the descent is not recovering and the fight hold is set only while it is — so the guard in
     * {@link CompanionPillar#requestCleanup(boolean)} is kept for the path where both would meet, not claimed as a behaviour change.
     */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void aStandHeldForItsDropComesDownOnceTheDropIsTaken(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(16);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 16));
        c.setItem(1, new ItemStack(Items.STONE_PICKAXE));
        int stone = count(c, Items.COBBLESTONE);
        long begun = h.getTick();
        boolean[] stood = {false}, claimed = {false};
        ItemEntity[] drop = {null};
        h.onEachTick(() -> {
            if (!stood[0]) {
                if (c.temporaryPillar().tickUp(2) == CompanionPillar.Outcome.READY) stood[0] = true;
                return;
            }
            if (!claimed[0]) {
                claimed[0] = true;
                // The drop of the fight lies on the stand's own top, within his reach: the column standing is the way to it.
                drop[0] = new ItemEntity(h.getLevel(), c.getX(), c.getY() + .6, c.getZ(), new ItemStack(Items.ROTTEN_FLESH));
                drop[0].setPickUpDelay(0);
                h.assertTrue(h.getLevel().addFreshEntity(drop[0]), "The drop of the fight was not added");
                c.claimDrops(List.of(drop[0]));
                // The goal that raised the stand asks for the descent while the column is held for that drop.
                c.temporaryPillar().requestCleanupAfterFight();
                h.assertTrue(c.temporaryPillar().isHeld() && c.getTemporarySupportCount() == 2,
                        "The stand was not held for the drop: held " + c.temporaryPillar().isHeld()
                                + ", supports " + c.getTemporarySupportCount() + ", recovering " + c.isRecoveringSupports()
                                + ", drop at " + drop[0].blockPosition().toShortString() + ", he at " + c.blockPosition().toShortString());
                return;
            }
            h.assertTrue(c.isAlive(), "Died while the stand waited for its drop");
            if (drop[0] != null && drop[0].isAlive()) {
                h.assertTrue(c.getTemporarySupportCount() > 0 && c.temporaryPillar().isHeld(),
                        "The stand came down before the drop was in his bag: supports " + c.getTemporarySupportCount()
                                + ", held " + c.temporaryPillar().isHeld() + ", recovering " + c.isRecoveringSupports()
                                + ", drop at " + drop[0].blockPosition().toShortString() + " onGround " + drop[0].onGround()
                                + ", he at " + c.blockPosition().toShortString() + ", pending " + c.hasPendingLoot());
                return;
            }
            h.assertTrue(h.getTick() - begun < 850, "The drop is gone but the stand is still there: supports "
                    + c.getTemporarySupportCount() + ", recovering " + c.isRecoveringSupports() + ", held " + c.temporaryPillar().isHeld()
                    + ", onGround " + c.onGround() + ", cobblestone " + count(c, Items.COBBLESTONE) + " of " + stone
                    + ", he at " + c.blockPosition().toShortString());
            if (c.getTemporarySupportCount() == 0 && !c.isRecoveringSupports() && c.onGround() && count(c, Items.COBBLESTONE) >= stone) h.succeed();
        });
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
