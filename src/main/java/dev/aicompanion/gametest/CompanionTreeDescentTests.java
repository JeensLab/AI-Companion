package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionPlayerBuilds;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionTreeDescentTests {
    private static final BlockPos TRUNK = new BlockPos(16, 12, 16);
    private static final BlockPos FOOT = new BlockPos(16, 2, 16);
    // After landing he is inside the usual follow start radius and still outside the stop radius.
    private static final BlockPos PLAYER = new BlockPos(11, 2, 16);

    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void followsThePlayerDownThroughTheTrunkWithoutTools(GameTestHelper h) {
        tree(h);
        CompanionEntity c = spawn(h, TRUNK.above());
        float health = c.getHealth();
        h.succeedWhen(() -> {
            assertAtFoot(h, c, health);
            h.assertTrue(h.getBlockState(TRUNK).isAir() && h.getBlockState(FOOT).isAir(), "Did not cut the trunk from top to bottom");
            h.assertTrue(CompanionSingleRouteTests.count(c, Items.OAK_LOG) == 11, "Did not pick up all eleven dropped logs");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void reachesTheTrunkFromTheCanopy(GameTestHelper h) {
        tree(h);
        h.setBlock(TRUNK.east(2), Blocks.OAK_LEAVES);
        CompanionEntity c = spawn(h, TRUNK.east(2).above());
        float health = c.getHealth();
        h.succeedWhen(() -> {
            assertAtFoot(h, c, health);
            h.assertTrue(h.getBlockState(TRUNK).isAir(), "Did not move onto the trunk to descend");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void respondsToComeFromLeavesAboveTheTrunk(GameTestHelper h) {
        tree(h);
        h.setBlock(TRUNK.above(), Blocks.OAK_LEAVES);
        CompanionEntity c = spawn(h, TRUNK.above(2));
        float health = c.getHealth();
        h.assertTrue(c.startWork("come", "", 1).success(), "Come order was not accepted");
        h.succeedWhen(() -> {
            assertAtFoot(h, c, health);
            h.assertTrue(c.didLastTaskSucceed() && !c.hasActiveWorkOrder(), "Did not finish the come order");
            h.assertTrue(h.getBlockState(TRUNK).isAir(), "Did not cut through the trunk underneath the leaves");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void descendsExistingStepsWithoutCuttingTheTrunk(GameTestHelper h) {
        tree(h);
        for (int step = 1; step <= 10; step++) h.setBlock(TRUNK.south(step).below(step), Blocks.STONE);
        CompanionEntity c = spawn(h, TRUNK.above());
        float health = c.getHealth();
        h.succeedWhen(() -> {
            assertAtFoot(h, c, health);
            h.assertTrue(h.getBlockState(TRUNK).is(Blocks.OAK_LOG), "Cut a tree that already had a safe route down");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 350)
    public static void leavesTheTrunkIntactAboveAnUnsafeLanding(GameTestHelper h) {
        tree(h);
        h.setBlock(FOOT.below(), Blocks.MAGMA_BLOCK);
        CompanionEntity c = spawn(h, TRUNK.above());
        h.runAfterDelay(300, () -> {
            h.assertTrue(h.getBlockState(TRUNK).is(Blocks.OAK_LOG), "Cut into a column without a safe landing");
            h.assertTrue(c.getY() >= h.absolutePos(TRUNK.above()).getY(), "Left the tree over a dangerous landing");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 350)
    public static void leavesLogSupportsNearCraftedBlocksIntact(GameTestHelper h) {
        tree(h);
        h.setBlock(FOOT.east(), Blocks.OAK_PLANKS);
        CompanionEntity c = spawn(h, TRUNK.above());
        h.runAfterDelay(300, () -> {
            h.assertTrue(h.getBlockState(TRUNK).is(Blocks.OAK_LOG), "Cut a column that touched a wooden structure");
            h.assertTrue(c.getY() >= h.absolutePos(TRUNK.above()).getY(), "Left the protected wooden support");
            h.succeed();
        });
    }

    /** A column of his own cobblestone with the player far below (tester, 02.12: «Не могу пройти к тебе» on top of it, for good). */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void digsDownHisCobblestoneColumnToThePlayer(GameTestHelper h) {
        CompanionSingleRouteTests.box(h, 4, 2, 4, 27, 16, 27, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 4, 1, 4, 27, 1, 27, Blocks.DIRT);
        for (int y = FOOT.getY(); y <= TRUNK.getY(); y++) h.setBlock(TRUNK.atY(y), Blocks.COBBLESTONE);
        CompanionEntity c = spawn(h, TRUNK.above());
        c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(Items.STONE_PICKAXE));
        float health = c.getHealth();
        h.succeedWhen(() -> {
            assertAtFoot(h, c, health);
            h.assertTrue(CompanionSingleRouteTests.count(c, Items.COBBLESTONE) == 11, "Did not take the column back into the bag");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 480)
    public static void guardOrderBringsHimDownToAnEndermanBelowAnElevatedPlayer(GameTestHelper h) {
        GuardScene scene = guardOnPillars(h, true);
        CompanionEntity c = scene.companion();
        float health = c.getHealth();
        h.succeedWhen(() -> {
            h.assertTrue(c.isAlive() && c.getHealth() == health, "Took damage coming down");
            h.assertTrue(h.relativePos(c.blockPosition()).getY() == FOOT.getY(), "Still on the pillar: " + c.watchDetail());
            h.assertTrue(scene.enderman().getHealth() < scene.enderman().getMaxHealth(), "Did not strike the threatening enderman");
            h.assertBlockPresent(Blocks.END_STONE, PLAYER.atY(TRUNK.getY() + 1));
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 260)
    public static void guardOrderRespectsTheColumnDescentSwitch(GameTestHelper h) {
        GuardScene scene = guardOnPillars(h, false);
        h.runAfterDelay(200, () -> {
            h.assertTrue(scene.companion().getY() == h.absolutePos(TRUNK.above()).getY(), "Descended with column descent disabled");
            h.assertBlockPresent(Blocks.DIRT, TRUNK);
            h.assertTrue(scene.enderman().getHealth() == scene.enderman().getMaxHealth(), "The enderman was struck from out of reach");
            h.succeed();
        });
    }

    /** Issue #260: told to guard with the player on another column, higher: down to the foot, and no column up again from the dirt. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void guardOrderBringsHimDownWhenThePlayerIsOutOfReach(GameTestHelper h) { guardsAtTheFoot(h, 0); }

    /** The same with three blocks in the bag: enough for the height, not for the bridge across from the top. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void guardOrderBringsHimDownWithTooFewBlocksForTheBridge(GameTestHelper h) { guardsAtTheFoot(h, 3); }

    /** He stays at the foot, and the player's own column of end stone is not dug for steps. */
    private static void guardsAtTheFoot(GameTestHelper h, int blocks) {
        CompanionEntity c = onPillars(h, true);
        if (blocks > 0) c.setItem(2, new ItemStack(Items.COBBLESTONE, blocks));
        float health = c.getHealth();
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var order = CompanionEvents.executeAction(owner, "protect", "", 1);
        h.assertTrue(order.success() && c.isProtecting(), order.message());
        h.runAfterDelay(500, () -> {
            h.assertTrue(c.isAlive() && c.getHealth() == health, "Took damage coming down: " + c.getHealth() + " of " + health + ", " + c.getLastDamageSource() + ", at " + h.relativePos(c.blockPosition()));
            h.assertTrue(h.relativePos(c.blockPosition()).getY() == FOOT.getY(), "Not guarding at the foot: " + c.watchDetail());
            for (int y = FOOT.getY(); y <= TRUNK.getY() + 1; y++) h.assertBlockPresent(Blocks.END_STONE, PLAYER.atY(y));
            h.succeed();
        });
    }

    /** The same order, but he is wounded and a husk stands at the foot: he stays on top, as he did before. */
    @GameTest(template = "tall_tree", timeoutTicks = 260)
    public static void aWoundedGuardDoesNotComeDownToTheFoeAtTheFoot(GameTestHelper h) {
        CompanionEntity c = onPillars(h, true);
        c.setHealth(4);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var husk = h.spawn(EntityType.HUSK, FOOT.east(2));
        husk.setNoAi(true);
        husk.setTarget(owner);
        var order = CompanionEvents.executeAction(owner, "protect", "", 1);
        h.assertTrue(order.success() && c.isProtecting(), order.message());
        h.runAfterDelay(200, () -> {
            h.assertTrue(c.getY() == h.absolutePos(TRUNK.above()).getY(), "Went down wounded to the husk: " + c.watchDetail());
            h.assertBlockPresent(Blocks.DIRT, TRUNK);
            h.succeed();
        });
    }

    /** The player far higher, more than one rescue climbs, and blocks enough for it: up to him, not down. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aGuardWithBlocksForTheClimbGoesUpNotDown(GameTestHelper h) {
        CompanionEntity c = onPillars(h, true);
        CompanionSingleRouteTests.box(h, 4, 17, 4, 27, 30, 27, Blocks.AIR);
        for (int y = TRUNK.getY() + 2; y <= TRUNK.getY() + 12; y++) h.setBlock(PLAYER.atY(y), Blocks.END_STONE);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var higher = h.absolutePos(PLAYER.atY(TRUNK.getY() + 13)).getBottomCenter();
        owner.teleportTo(higher.x, higher.y, higher.z);
        c.setItem(2, new ItemStack(Items.COBBLESTONE, 64));
        double top = c.getY();
        var order = CompanionEvents.executeAction(owner, "protect", "", 1);
        h.assertTrue(order.success() && c.isProtecting(), order.message());
        h.onEachTick(() -> h.assertTrue(c.getY() > top - .5, "Went down with the blocks to go up: " + c.watchDetail()));
        h.succeedWhen(() -> h.assertTrue(c.getY() >= top + 10, "Not past the first eight blocks: " + (c.getY() - top) + " | " + c.watchDetail()));
    }

    /** Told to stay, he stays on his column, however far out of reach the player is. */
    @GameTest(template = "tall_tree", timeoutTicks = 260)
    public static void toldToStayHeKeepsHisColumnWithThePlayerOutOfReach(GameTestHelper h) {
        CompanionEntity c = onPillars(h, true);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var order = CompanionEvents.executeAction(owner, "wait", "", 1);
        h.assertTrue(order.success(), order.message());
        h.runAfterDelay(200, () -> {
            h.assertTrue(c.getY() == h.absolutePos(TRUNK.above()).getY(), "Left the column told to stay");
            h.assertBlockPresent(Blocks.DIRT, TRUNK);
            h.succeed();
        });
    }

    /** The player on a column of one block, twelve up, and he with the blocks for one beside it: he comes up by the player and does not fall off at the top. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void upBesideThePlayersColumnHeDoesNotFallOff(GameTestHelper h) {
        CompanionEntity c = onPillars(h, true);
        for (int y = FOOT.getY(); y <= TRUNK.getY(); y++) h.setBlock(TRUNK.atY(y), Blocks.AIR);
        var foot = h.absolutePos(PLAYER.east()).getBottomCenter();
        c.moveTo(foot.x, foot.y, foot.z);
        c.setItem(2, new ItemStack(Items.DIRT, 14));
        float health = c.getHealth();
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        h.onEachTick(() -> h.assertTrue(c.getHealth() >= health, "Fell: " + c.getHealth() + " at " + h.relativeVec(c.position()) + ", dirt " + CompanionSingleRouteTests.count(c, Items.DIRT)));
        h.succeedWhen(() -> {
            h.assertTrue(c.getY() > owner.getY() - 1.5 && c.onGround(), "Not up by the player: " + h.relativeVec(c.position()) + " | " + c.watchDetail());
            h.assertTrue(h.getTick() > 400, "Not yet");
        });
    }

    private record GuardScene(CompanionEntity companion, EnderMan enderman) {}

    /** His dirt column, and the player two blocks over its top on an end stone one. */
    private static CompanionEntity onPillars(GameTestHelper h, boolean columnDescent) {
        CompanionSingleRouteTests.box(h, 4, 2, 4, 27, 16, 27, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 4, 1, 4, 27, 1, 27, Blocks.END_STONE);
        for (int y = FOOT.getY(); y <= TRUNK.getY(); y++) h.setBlock(TRUNK.atY(y), Blocks.DIRT);
        for (int y = FOOT.getY(); y <= TRUNK.getY() + 1; y++) h.setBlock(PLAYER.atY(y), Blocks.END_STONE);
        CompanionEntity c = spawn(h, TRUNK.above());
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        owner.setGameMode(GameType.SURVIVAL);
        var upper = h.absolutePos(PLAYER.atY(TRUNK.getY() + 2)).getBottomCenter();
        for (int y = FOOT.getY(); y <= TRUNK.getY() + 1; y++)
            CompanionPlayerBuilds.get(h.getLevel().getServer()).record(owner.getUUID(), h.getLevel(), h.absolutePos(PLAYER.atY(y)), Blocks.END_STONE.defaultBlockState());
        owner.teleportTo(upper.x, upper.y, upper.z);
        c.setColumnDescent(columnDescent);
        c.setItem(0, new ItemStack(Items.IRON_SWORD));
        c.setItem(1, new ItemStack(Items.IRON_SHOVEL));
        return c;
    }

    private static GuardScene guardOnPillars(GameTestHelper h, boolean columnDescent) {
        CompanionEntity c = onPillars(h, columnDescent);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var enderman = h.spawn(EntityType.ENDERMAN, PLAYER.east(2).south(8));
        enderman.setNoAi(true);
        enderman.setTarget(owner);
        var order = CompanionEvents.executeAction(owner, "protect", "", 1);
        h.assertTrue(order.success() && c.isProtecting(), order.message());
        h.runAfterDelay(25, () -> h.assertTrue(c.getTarget() == enderman, "Guard did not choose the threatening enderman"));
        return new GuardScene(c, enderman);
    }

    /**
     * The switch «Слезает со столба» off: on a column of 25 with a pickaxe and a water bucket he stays on top and the column stands, as
     * before the feature. Without the check of the switch he is off it within a few seconds.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 300, skyAccess = true)
    public static void switchedOffHeStaysOnHisColumn(GameTestHelper h) {
        CompanionSingleRouteTests.box(h, 4, 2, 4, 27, 30, 27, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 4, 1, 4, 27, 1, 27, Blocks.DIRT);
        BlockPos top = FOOT.above(24);
        for (int y = FOOT.getY(); y <= top.getY(); y++) h.setBlock(TRUNK.atY(y), Blocks.COBBLESTONE);
        CompanionEntity c = spawn(h, top.above());
        c.setColumnDescent(false);
        c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(Items.STONE_PICKAXE));
        c.setItem(0, new net.minecraft.world.item.ItemStack(Items.WATER_BUCKET));
        h.runAfterDelay(240, () -> {
            h.assertTrue(h.relativePos(c.blockPosition()).getY() == top.above().getY(), "Came off his column with the switch off: "
                    + h.relativePos(c.blockPosition()).toShortString());
            h.assertBlockPresent(Blocks.COBBLESTONE, top);
            h.succeed();
        });
    }

    /** A player's own dirt on top of the old supports stays his when following sends the tree-descent mechanic to it. */
    @GameTest(template = "tall_tree", timeoutTicks = 450)
    public static void leavesPlayerPlacedSupportWholeWhenFollowing(GameTestHelper h) {
        CompanionSingleRouteTests.box(h, 4, 2, 4, 27, 16, 27, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 4, 1, 4, 27, 1, 27, Blocks.DIRT);
        BlockPos top = FOOT.above(4);
        for (int y = FOOT.getY(); y <= top.getY(); y++) h.setBlock(TRUNK.atY(y), Blocks.COBBLESTONE);
        h.setBlock(top, Blocks.DIRT.defaultBlockState());
        CompanionEntity c = spawn(h, top.above());
        var owner = (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(
                BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(top)), Blocks.DIRT.defaultBlockState(), owner));
        h.assertTrue(dev.aicompanion.entity.CompanionPlayerBuilds.get(h.getLevel().getServer())
                .placedNatural(c.getOwnerId(), h.getLevel()).test(h.absolutePos(top)), "Top dirt was not recorded as player's");
        h.runAfterDelay(300, () -> {
            h.assertBlockPresent(Blocks.DIRT, top);
            for (int y = FOOT.getY(); y < top.getY(); y++) h.assertBlockPresent(Blocks.COBBLESTONE, TRUNK.atY(y));
            h.assertTrue(h.relativePos(c.blockPosition()).getY() == top.above().getY(),
                    "Left the column over the player's block: " + h.relativePos(c.blockPosition()).toShortString());
            h.succeed();
        });
    }

    /** No pickaxe: slow and for nothing, but down by hand rather than helpless on top (the owner, 02.12). Five blocks, 10 s each. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void digsDownByHandWithoutAPickaxe(GameTestHelper h) {
        CompanionSingleRouteTests.box(h, 4, 2, 4, 27, 16, 27, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 4, 1, 4, 27, 1, 27, Blocks.DIRT);
        BlockPos top = FOOT.above(4);
        for (int y = FOOT.getY(); y <= top.getY(); y++) h.setBlock(TRUNK.atY(y), Blocks.COBBLESTONE);
        CompanionEntity c = spawn(h, top.above());
        float health = c.getHealth();
        h.succeedWhen(() -> assertAtFoot(h, c, health));
    }

    /**
     * A water bucket and no pickaxe on a column of 25: he steps off its edge and the bucket catches him, as a speedrunner's does, the
     * column left standing. A height the bucket would not catch in time he first breaks a block or two of, by hand (the owner, 02.12).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, skyAccess = true)
    public static void stepsOffHisColumnWithAWaterBucket(GameTestHelper h) {
        CompanionSingleRouteTests.box(h, 4, 2, 4, 27, 30, 27, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 4, 1, 4, 27, 1, 27, Blocks.DIRT);
        BlockPos top = FOOT.above(24);
        for (int y = FOOT.getY(); y <= top.getY(); y++) h.setBlock(TRUNK.atY(y), Blocks.COBBLESTONE);
        CompanionEntity c = spawn(h, top.above());
        c.setItem(0, new net.minecraft.world.item.ItemStack(Items.WATER_BUCKET));
        float health = c.getHealth();
        h.succeedWhen(() -> {
            assertAtFoot(h, c, health);
            h.assertTrue(CompanionSingleRouteTests.count(c, Items.WATER_BUCKET) == 1, "The water is not back in the bucket");
            int left = 0;
            for (int y = FOOT.getY(); y <= top.getY(); y++) if (h.getBlockState(TRUNK.atY(y)).is(Blocks.COBBLESTONE)) left++;
            h.assertTrue(left >= 22, "Broke the column down to " + left + " instead of stepping off it");
        });
    }

    /**
     * From 129 the bucket would come too late (his eyes over 4.5 above the ground the tick he lands, CompanionWaterBucket.catches): he
     * breaks one block by hand first and steps off from 128.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 700, skyAccess = true)
    public static void breaksABlockToAHeightTheBucketCatches(GameTestHelper h) {
        CompanionSingleRouteTests.box(h, 4, 2, 4, 27, 30, 27, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 4, 1, 4, 27, 1, 27, Blocks.DIRT);
        BlockPos top = FOOT.above(128);
        for (int y = FOOT.getY(); y <= top.getY(); y++) h.setBlock(TRUNK.atY(y), Blocks.COBBLESTONE);
        CompanionEntity c = spawn(h, top.above());
        c.setItem(0, new net.minecraft.world.item.ItemStack(Items.WATER_BUCKET));
        float health = c.getHealth();
        h.succeedWhen(() -> {
            assertAtFoot(h, c, health);
            h.assertTrue(CompanionSingleRouteTests.count(c, Items.WATER_BUCKET) == 1, "The water is not back in the bucket");
            h.assertTrue(h.getBlockState(top).isAir() && h.getBlockState(top.below()).is(Blocks.COBBLESTONE), "Not one block broken off the top");
        });
    }

    /** Water at the foot of his column, no bucket and no pickaxe: he steps off into it rather than break 20 blocks by hand. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, skyAccess = true)
    public static void stepsOffHisColumnIntoTheWaterAtItsFoot(GameTestHelper h) {
        CompanionSingleRouteTests.box(h, 4, 2, 4, 27, 30, 27, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 4, 1, 4, 27, 1, 27, Blocks.DIRT);
        // A pool sunk in the ground east of the column, a block deep, two out and three across: it stays where it is.
        CompanionSingleRouteTests.box(h, TRUNK.getX() + 1, 1, TRUNK.getZ() - 1, TRUNK.getX() + 2, 1, TRUNK.getZ() + 1, Blocks.WATER);
        BlockPos top = FOOT.above(19);
        for (int y = FOOT.getY(); y <= top.getY(); y++) h.setBlock(TRUNK.atY(y), Blocks.COBBLESTONE);
        CompanionEntity c = spawn(h, top.above());
        float health = c.getHealth();
        h.succeedWhen(() -> assertAtFoot(h, c, health));
    }

    /**
     * Waterlogged mangrove roots at the foot are no water to step into: their top stands over the water, and he would land on it as on
     * stone. Five blocks by hand instead, unhurt.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void waterloggedRootsAtTheFootAreNoWaterToStepInto(GameTestHelper h) {
        CompanionSingleRouteTests.box(h, 4, 2, 4, 27, 16, 27, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 4, 1, 4, 27, 1, 27, Blocks.DIRT);
        for (int x = TRUNK.getX() - 2; x <= TRUNK.getX() + 2; x++) for (int z = TRUNK.getZ() - 2; z <= TRUNK.getZ() + 2; z++) if (x != TRUNK.getX() || z != TRUNK.getZ())
            h.setBlock(new BlockPos(x, 1, z), Blocks.MANGROVE_ROOTS.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true));
        BlockPos top = FOOT.above(4);
        for (int y = FOOT.getY(); y <= top.getY(); y++) h.setBlock(TRUNK.atY(y), Blocks.COBBLESTONE);
        CompanionEntity c = spawn(h, top.above());
        float health = c.getHealth();
        h.succeedWhen(() -> assertAtFoot(h, c, health));
    }

    private static void tree(GameTestHelper h) {
        CompanionSingleRouteTests.box(h, 4, 2, 4, 27, 16, 27, Blocks.AIR);
        CompanionSingleRouteTests.box(h, 4, 1, 4, 27, 1, 27, Blocks.DIRT);
        for (int y = FOOT.getY(); y <= TRUNK.getY(); y++) h.setBlock(TRUNK.atY(y), Blocks.OAK_LOG);
        h.setBlock(TRUNK.east(), Blocks.OAK_LEAVES);
        h.setBlock(TRUNK.west(), Blocks.OAK_LEAVES);
        h.setBlock(TRUNK.north(), Blocks.OAK_LEAVES);
    }

    private static CompanionEntity spawn(GameTestHelper h, BlockPos start) {
        CompanionEntity c = CompanionSingleRouteTests.spawn(h, start.getX(), start.getY(), start.getZ());
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var ground = h.absolutePos(PLAYER).getBottomCenter();
        owner.teleportTo(ground.x, ground.y, ground.z);
        return c;
    }

    private static void assertAtFoot(GameTestHelper h, CompanionEntity c, float health) {
        h.assertTrue(c.isAlive() && c.getHealth() == health, "Took damage coming down");
        h.assertTrue(c.onGround() && h.relativePos(c.blockPosition()).getY() == FOOT.getY(),
                "Did not reach ground: " + h.relativePos(c.blockPosition()).toShortString());
        h.assertTrue(c.distanceToSqr(h.absolutePos(PLAYER).getBottomCenter()) <= 16, "Did not get back to the player");
    }
}
