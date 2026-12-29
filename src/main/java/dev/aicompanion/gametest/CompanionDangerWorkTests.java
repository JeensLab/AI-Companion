package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Fight or not (ticket 44, CompanionDanger): a crowd that stands where it is and goes for nobody is walked round, it does not hold his work. Series w44on,
 * seed 314159, come: skeletons in the shade of a wood; two minutes he walked to the tree by them and backed off, and four and a half more
 * the diamond goal stood «in danger» with one of them for his target, whatever the player said.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDangerWorkTests {
    private static final int CROWD = 4, TRUNK = 3, LET_GO_BY = 100;

    /** The crowd stands where he would chop the nearer tree from: he backs off from it once and takes the other tree. */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 900)
    public static void aTreeByACrowdIsLeftForAnotherOne(GameTestHelper h) {
        otherTree(h, new BlockPos(28, 1, 28), new BlockPos(15, 1, 13), new BlockPos(14, 1, 14), new BlockPos(28, 1, 5));
    }

    /** The crowd is far from the nearer tree, but on the way to it: the same. */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 900)
    public static void aTreeBehindACrowdIsLeftForAnotherOne(GameTestHelper h) {
        otherTree(h, new BlockPos(29, 1, 16), new BlockPos(19, 1, 17), new BlockPos(9, 1, 16), new BlockPos(14, 1, 1));
    }

    private static void otherTree(GameTestHelper h, BlockPos start, BlockPos crowdAt, BlockPos held, BlockPos free) {
        Scene scene = scene(h, start, crowdAt, held, free);
        var c = scene.rig().companion();
        h.succeedWhen(() -> {
            h.assertTrue(standing(h, free) == 0, "The tree with nobody by it stands: " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition()));
            h.assertTrue(scene.saw()[0], "He never saw the crowd: the scene proves nothing");
            h.assertTrue(standing(h, held) == TRUNK, "He chopped the tree by the crowd");
        });
    }

    /** No other tree: he waits, not walking up to the crowd again and again, and fells the tree as soon as those left of it are no match for him, before his half minute is out. */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 650)
    public static void theOnlyTreeByACrowdIsFelledWhenItIsGone(GameTestHelper h) {
        BlockPos tree = new BlockPos(14, 1, 14);
        Scene scene = scene(h, new BlockPos(28, 1, 28), new BlockPos(15, 1, 13), tree);
        var c = scene.rig().companion();
        int[] times = approaches(h, c, scene.crowd());
        h.runAtTickTime(350, () -> {
            h.assertTrue(scene.saw()[0], "He never saw the crowd: the scene proves nothing");
            h.assertTrue(standing(h, tree) == TRUNK && c.hasActiveWorkOrder(), "The order did not outlast the crowd: " + c.getLastTaskResult());
            h.assertTrue(times[0] == 1 && c.getLastTaskResult().contains("пережду"), "He does not wait: walked up to the crowd " + times[0] + " times, " + c.getLastTaskResult());
            scene.crowd().subList(1, CROWD).forEach(net.minecraft.world.entity.Entity::discard);
        });
        h.succeedWhen(() -> h.assertTrue(standing(h, tree) == 0, "The tree stands: " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition())));
    }

    /** The crowd never goes: when the order's time is out it ends with the crowd for the reason, a failure and not the answer of «no tree» (the plan would give up wood for it). */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 4000)
    public static void theOnlyTreeByACrowdThatStaysEndsTheOrderWithTheCrowdForTheReason(GameTestHelper h) {
        BlockPos tree = new BlockPos(14, 1, 14);
        Scene scene = scene(h, new BlockPos(28, 1, 28), new BlockPos(15, 1, 13), tree);
        var c = scene.rig().companion();
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            var result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking(), "The order goes on: " + c.getLastTaskResult());
            h.assertTrue(result.status() == CompanionActionResult.Status.FAILED && result.message().contains("У деревьев слишком много врагов"), "Not the crowd for the reason: " + result);
        });
    }

    /**
     * The crowd comes to a tree with two logs down, a sapling for its stump in the bag: he goes over to the other tree, not back to the stump. The crowd
     * gone, he fells the rest and the stump gets its sapling.
     */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 900)
    public static void theStumpOfATreeLeftToACrowdDoesNotCallHimBack(GameTestHelper h) {
        BlockPos held = new BlockPos(10, 1, 16), free = new BlockPos(28, 1, 16);
        h.setBlock(held.above(TRUNK), Blocks.OAK_LOG);
        h.setBlock(held.above(TRUNK + 1), Blocks.OAK_LOG);
        var rig = order(h, new BlockPos(14, 1, 16), 2 * TRUNK + 2, held, free);
        var c = rig.companion();
        // The bedrock of the scene grows nothing.
        h.setBlock(held.below(), Blocks.DIRT);
        c.setItem(5, new ItemStack(Items.OAK_SAPLING, 4));
        rig.player().teleportTo(c.getX() + 3, c.getY(), c.getZ() - 1.5);
        var crowd = new java.util.ArrayList<Zombie>();
        int[] times = approaches(h, c, crowd);
        h.onEachTick(() -> {
            if (crowd.isEmpty() && standing(h, held) == TRUNK - 2) crowd.addAll(row(h, c, new BlockPos(7, 1, 15)));
            h.assertTrue(times[0] < 2, "He went back to the crowd: " + c.getLastTaskResult());
        });
        // succeedWhen tries again after an assertion: what was wrong at the turn of the scene is kept.
        String[] wrong = {null};
        boolean[] gone = {false};
        h.succeedWhen(() -> {
            h.assertTrue(standing(h, free) == 0, "The tree with nobody by it stands: " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition()));
            if (!gone[0]) {
                gone[0] = true;
                if (times[0] != 1 || !h.getBlockState(held.above(TRUNK + 1)).is(Blocks.OAK_LOG)) wrong[0] = "He did not leave the first tree half felled: the scene proves nothing";
                crowd.forEach(Zombie::discard);
            }
            h.assertTrue(wrong[0] == null, wrong[0]);
            h.assertTrue(h.getBlockState(held).is(Blocks.OAK_SAPLING), "No sapling on the stump: " + c.getLastTaskResult());
        });
    }

    /**
     * A log rolled off to the crowd: he lets it lie and gets the one he was asked for from the rest of the tree, which nobody is near. With the crowd
     * gone he picks it up at once.
     */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 550)
    public static void aLogByACrowdIsLeftAndMadeUpForFromTheTree(GameTestHelper h) {
        BlockPos tree = new BlockPos(16, 1, 16);
        var rig = order(h, new BlockPos(19, 1, 16), 1, tree);
        var c = rig.companion();
        var crowd = row(h, c, new BlockPos(3, 1, 15));
        int[] times = approaches(h, c, crowd);
        ItemEntity[] log = rolledOff(h, tree, 1, new BlockPos(7, 1, 16));
        long id = c.activeWorkId();
        String[] wrong = {null};
        boolean[] gone = {false};
        h.succeedWhen(() -> {
            var result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking(), "The order goes on: " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition()));
            if (!gone[0]) {
                gone[0] = true;
                if (log[0] == null || !log[0].isAlive() || times[0] != 1 || !result.success()) wrong[0] = "He did not leave the log and take another: came up to the crowd " + times[0] + " times, " + result;
                else if (standing(h, tree) != 0) wrong[0] = "He left the tree nobody is near half felled";
                crowd.forEach(Zombie::discard);
            }
            h.assertTrue(wrong[0] == null, wrong[0]);
            h.assertTrue(!log[0].isAlive(), "The log lies with nobody by it");
        });
    }

    /** The last log of a tree has rolled off to the crowd: it is not waited for with another tree standing free. */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 550)
    public static void theLastLogByACrowdIsMadeUpForAtAnotherTree(GameTestHelper h) {
        BlockPos tree = new BlockPos(16, 1, 16), other = new BlockPos(28, 1, 16);
        var rig = order(h, new BlockPos(19, 1, 16), TRUNK, tree, other);
        var c = rig.companion();
        row(h, c, new BlockPos(3, 1, 15));
        ItemEntity[] log = rolledOff(h, tree, TRUNK, new BlockPos(7, 1, 16));
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            var result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking() && result.success() && standing(h, other) == 0, "He stands by the free tree: " + result + ", " + c.getLastTaskResult());
            h.assertTrue(log[0] != null && log[0].isAlive(), "He has the log from the crowd: the scene proves nothing");
        });
    }

    /** The last log of the only tree has rolled off to the crowd: he waits and says so, and does not end the order with «no more logs here». */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 650)
    public static void theLastLogByACrowdIsWaitedFor(GameTestHelper h) {
        BlockPos tree = new BlockPos(16, 1, 16);
        var rig = order(h, new BlockPos(19, 1, 16), TRUNK, tree);
        var c = rig.companion();
        var crowd = row(h, c, new BlockPos(3, 1, 15));
        rolledOff(h, tree, TRUNK, new BlockPos(7, 1, 16));
        long id = c.activeWorkId();
        h.runAtTickTime(400, () -> {
            h.assertTrue(standing(h, tree) == 0 && c.isWorking() && c.getLastTaskResult().contains("у врагов"), "He does not wait for the log: " + c.getLastTaskResult());
            crowd.forEach(Zombie::discard);
        });
        h.succeedWhen(() -> {
            var result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking() && result.success(), "The order is not done: " + result + ", " + c.getLastTaskResult());
        });
    }

    /** A log he has let lie is asked for by name when the crowd has moved off: he goes for it at once. */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 600)
    public static void aLogHeLetLieIsPickedUpWhenAskedFor(GameTestHelper h) {
        BlockPos tree = new BlockPos(16, 1, 16);
        var rig = order(h, new BlockPos(19, 1, 16), 1, tree);
        var c = rig.companion();
        var crowd = row(h, c, new BlockPos(3, 1, 15));
        ItemEntity[] log = rolledOff(h, tree, 1, new BlockPos(7, 1, 16));
        long id = c.activeWorkId();
        String[] wrong = {null};
        boolean[] asked = {false};
        h.succeedWhen(() -> {
            h.assertTrue(asked[0] || c.workResult(id) != null && !c.isWorking(), "The order goes on: " + c.getLastTaskResult());
            if (!asked[0]) {
                asked[0] = true;
                // Behind a wall, out of his sight, but there: too many for him still.
                for (int x = 24; x < 32; x++) for (int y = 1; y < 4; y++) h.setBlock(new BlockPos(x, y, 26), Blocks.STONE);
                for (int z = 26; z < 32; z++) for (int y = 1; y < 4; y++) h.setBlock(new BlockPos(24, y, z), Blocks.STONE);
                BlockPos off = h.absolutePos(new BlockPos(30, 1, 30));
                crowd.forEach(foe -> foe.moveTo(off.getX() + .5, off.getY(), off.getZ() + .5));
                if (log[0] == null || !log[0].isAlive()) wrong[0] = "He has the log already: the scene proves nothing";
                CompanionEvents.executeAction(rig.player(), "pick_up", "minecraft:oak_log", 1);
            }
            h.assertTrue(wrong[0] == null, wrong[0]);
            h.assertTrue(!log[0].isAlive(), "The log he was asked for lies: " + c.getLastTaskResult());
        });
    }

    /**
     * With nothing to strike with on the diamond goal he steps off only from a foe on him (CompanionCombat.StepOffGoal): a log of his first tree, four blocks
     * from a crowd that goes for nobody, still goes into the bag.
     */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 700)
    public static void unarmedOnTheDiamondGoalHePicksUpALogByACrowd(GameTestHelper h) {
        BlockPos tree = new BlockPos(20, 1, 16), start = new BlockPos(23, 1, 16);
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        BlockPos from = h.absolutePos(start);
        c.moveTo(from.getX() + .5, from.getY(), from.getZ() + .5);
        rig.player().teleportTo(from.getX() + 1.5, from.getY(), from.getZ() - 1.5);
        for (int y = 0; y < TRUNK; y++) h.setBlock(tree.above(y), Blocks.OAK_LOG);
        row(h, c, new BlockPos(14, 1, 15));
        var goal = CompanionEvents.executeAction(rig.player(), "pursue_goal", "find_diamonds", 1);
        h.assertTrue(goal.status() == CompanionActionResult.Status.ACCEPTED, "The goal was not taken: " + goal.message());
        ItemEntity[] log = rolledOff(h, tree, 1, new BlockPos(17, 1, 12));
        h.succeedWhen(() -> h.assertTrue(log[0] != null && !log[0].isAlive() && c.getStoredItemsSummary().contains("Oak"),
                "The log by the crowd is not in the bag: " + standing(h, tree) + " stand, " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition())));
    }

    /** The {@code n}-th log to fall from the trunk is moved to this place as it falls. */
    private static ItemEntity[] rolledOff(GameTestHelper h, BlockPos trunk, int n, BlockPos to) {
        ItemEntity[] log = {null};
        BlockPos at = h.absolutePos(to);
        h.onEachTick(() -> {
            if (log[0] != null || standing(h, trunk) != TRUNK - n) return;
            log[0] = h.getLevel().getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(trunk)).inflate(2, TRUNK + 2, 2),
                    item -> item.getItem().is(Items.OAK_LOG)).stream().max(java.util.Comparator.comparingInt(ItemEntity::getId)).orElse(null);
            if (log[0] == null) return;
            log[0].setDeltaMovement(0, 0, 0);
            log[0].teleportTo(at.getX() + .5, at.getY() + .1, at.getZ() + .5);
        });
        return log;
    }

    /** The crowd keeps its eight blocks off, he fells the tree and does not back off: the player who looks into his bag for a second does not make him leave the tree. */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 450)
    public static void aTreeHeWasNotDrivenFromIsNotLeft(GameTestHelper h) {
        // On his far side from the crowd, so that the logs that fall do not bring him nearer to it.
        BlockPos tree = new BlockPos(22, 1, 16);
        h.setBlock(tree.above(TRUNK), Blocks.OAK_LOG);
        var rig = order(h, new BlockPos(20, 1, 16), 4, tree);
        var c = rig.companion();
        rig.player().teleportTo(c.getX() + 5, c.getY(), c.getZ() + 3);
        var crowd = row(h, c, new BlockPos(12, 1, 15));
        int[] times = approaches(h, c, crowd);
        boolean[] looked = {false};
        h.onEachTick(() -> {
            if (looked[0] || standing(h, tree) == TRUNK) return;
            looked[0] = true;
            // When he is at the next log.
            h.runAfterDelay(10, () -> c.startOpen(rig.player()));
            h.runAfterDelay(30, () -> c.stopOpen(rig.player()));
        });
        h.succeedWhen(() -> {
            h.assertTrue(standing(h, tree) == 0 && h.getBlockState(tree.above(TRUNK)).isAir(), "The tree stands: " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition()));
            h.assertTrue(looked[0] && times[0] == 0 && CompanionDanger.scales(c)[1] > CompanionDanger.scales(c)[0], "He was driven off or saw no crowd: the scene proves nothing");
        });
    }

    private record Scene(CompanionDangerTests.Rig rig, java.util.List<Zombie> crowd, boolean[] saw) { }

    /** He and the player at the start, a crowd that stands in a row from its place on, a trunk at each of the feet; the order for one log. */
    private static Scene scene(GameTestHelper h, BlockPos start, BlockPos crowdAt, BlockPos... trees) {
        var rig = order(h, start, 1, trees);
        var c = rig.companion();
        var crowd = row(h, c, crowdAt);
        boolean[] saw = {false};
        h.onEachTick(() -> saw[0] |= CompanionDanger.scales(c)[1] > CompanionDanger.scales(c)[0]);
        return new Scene(rig, crowd, saw);
    }

    private static CompanionDangerTests.Rig order(GameTestHelper h, BlockPos start, int logs, BlockPos... trees) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_AXE));
        BlockPos from = h.absolutePos(start);
        c.moveTo(from.getX() + .5, from.getY(), from.getZ() + .5);
        rig.player().teleportTo(from.getX() + 1.5, from.getY(), from.getZ() - 1.5);
        for (BlockPos foot : trees) for (int y = 0; y < TRUNK; y++) h.setBlock(foot.above(y), Blocks.OAK_LOG);
        h.assertTrue(CompanionEvents.executeAction(rig.player(), "gather_wood", "", logs).success(), "The order was not taken: " + c.getLastTaskResult());
        return rig;
    }

    /** The crowd in a row to the south from this cell on. */
    private static java.util.List<Zombie> row(GameTestHelper h, CompanionEntity c, BlockPos first) {
        var crowd = CompanionDangerTests.crowd(h, c, CROWD, 0, CompanionDangerTests.Mode.STILL);
        BlockPos stand = h.absolutePos(first);
        for (int i = 0; i < CROWD; i++) crowd.get(i).moveTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5 + i);
        return crowd;
    }

    /** How many times he came as near to the crowd as he backs off from it (seven blocks), after having been farther off. */
    private static int[] approaches(GameTestHelper h, CompanionEntity c, java.util.List<Zombie> crowd) {
        int[] times = {0};
        boolean[] near = {false};
        h.onEachTick(() -> {
            double off = crowd.stream().filter(Zombie::isAlive).mapToDouble(c::distanceTo).min().orElse(Double.MAX_VALUE);
            if (!near[0] && off < 7.1) { near[0] = true; times[0]++; }
            else if (off > 8.5) near[0] = false;
        });
        return times;
    }

    /**
     * One foe alone has struck him and is his target; its crowd comes, he lets go of it, and then he is taken out of their sight: he does not go
     * back to it, though the game's own «hit back» goal remembers it.
     */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 300)
    public static void theFoeThatStruckHimIsForgottenWithItsCrowd(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        var foe = CompanionDangerTests.crowd(h, c, 1, 10, CompanionDangerTests.Mode.STILL).getFirst();
        h.runAtTickTime(2, () -> c.hurt(c.damageSources().mobAttack(foe), 1));
        h.runAtTickTime(8, () -> {
            h.assertTrue(c.getTarget() == foe, "One foe that struck him is no target of his: the scene proves nothing");
            CompanionDangerTests.crowd(h, c, CROWD, 11, CompanionDangerTests.Mode.STILL);
        });
        // His back-off from the blow is over by then (three seconds after it): no walk of it is left.
        h.runAtTickTime(100, () -> {
            h.assertTrue(CompanionDanger.dangerous(c), "The crowd is no danger to him: the scene proves nothing");
            BlockPos far = h.absolutePos(new BlockPos(3, 1, 16));
            c.moveTo(far.getX() + .5, far.getY(), far.getZ() + .5);
            // Halfway: neither has strayed so far from the player that the fight would be off for that alone.
            rig.player().teleportTo(far.getX() + 13.5, far.getY(), far.getZ() + .5);
        });
        h.onEachTick(() -> { if (h.getTick() > 110) h.assertTrue(c.getTarget() == null && c.distanceTo(foe) > 18, "He goes back to the foe he had let go of: " + c.distanceTo(foe) + " blocks from it"); });
        h.runAtTickTime(280, h::succeed);
    }

    /** Ten blocks off and going for nobody it is no target of his while he holds off. */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 200)
    public static void aFoeHeHoldsOffFromThatGoesForNobodyIsNoTarget(GameTestHelper h) { target(h, false, false); }

    /**
     * A target he already has that goes for the player is not dropped. Only that: the test sets it by hand and looks for no blow, and holding off
     * he does not strike it (ticket 44).
     */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 200)
    public static void aTargetThatGoesForThePlayerIsNotDroppedThoughNotStruck(GameTestHelper h) { target(h, true, false); }

    /** With a bow he shoots from there, danger or not: the target stays. */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 200)
    public static void aFoeInReachOfHisBowThatGoesForNobodyIsShot(GameTestHelper h) { target(h, false, true); }

    private static void target(GameTestHelper h, boolean huntsThePlayer, boolean bow) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        var foe = CompanionDangerTests.crowd(h, c, CROWD, 10, CompanionDangerTests.Mode.STILL).getFirst();
        if (huntsThePlayer) foe.setTarget(rig.player());
        if (bow) { c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW)); c.setItem(0, new ItemStack(Items.ARROW, 32)); }
        c.setTarget(foe);
        h.runAtTickTime(LET_GO_BY, () -> {
            h.assertTrue(CompanionDanger.dangerous(c), "The crowd is no danger to him: the scene proves nothing");
            if (bow) h.assertTrue(c.getItem(0).getCount() < 32, "He loosed no arrow at the foe");
            else h.assertTrue((c.getTarget() == foe) == huntsThePlayer, huntsThePlayer ? "He forgot the one that goes for the player" : "A foe that goes for nobody is still his target");
            h.succeed();
        });
    }

    /** A job that is not wood (stone here) goes on beside a crowd that goes for nobody: backing off from it, he walked up and away until the order's time ran out. */
    @GameTest(template = "empty", batch = "danger_stone", timeoutTicks = 900)
    public static void stoneByACrowdThatGoesForNobodyIsDug(GameTestHelper h) { stone(h, false); }

    /** The same stone and the same three zombies set on him: he backs off from them as before. */
    @GameTest(template = "empty", batch = "danger_stone_hunted", timeoutTicks = 300)
    public static void aCrowdSetOnHimStillDrivesHimOffTheStone(GameTestHelper h) { stone(h, true); }

    private static void stone(GameTestHelper h, boolean setOnHim) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        BlockPos from = h.absolutePos(new BlockPos(20, 1, 16)), far = h.absolutePos(new BlockPos(31, 1, 31));
        c.moveTo(from.getX() + .5, from.getY(), from.getZ() + .5);
        rig.player().teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        for (int z = 15; z <= 17; z++) h.setBlock(new BlockPos(12, 1, z), Blocks.STONE);
        var crowd = CompanionDangerTests.crowd(h, c, 3, 0, CompanionDangerTests.Mode.GOALLESS);
        for (int i = 0; i < crowd.size(); i++) {
            BlockPos stand = h.absolutePos(new BlockPos(8, 1, 15 + i));
            crowd.get(i).moveTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
            if (!setOnHim) crowd.get(i).setTarget(null);
        }
        int[] times = approaches(h, c, crowd);
        CompanionActionResult[] order = {null};
        h.runAtTickTime(5, () -> {
            order[0] = CompanionEvents.executeAction(rig.player(), "gather_stone", "", 2);
            h.assertTrue(order[0].success(), "The order was not taken: " + order[0].message());
        });
        boolean[] near = {false}, drivenOff = {false};
        h.onEachTick(() -> {
            double off = crowd.stream().mapToDouble(c::distanceTo).min().orElse(0);
            near[0] |= off < 7.1;
            drivenOff[0] |= near[0] && off > 8.5;
            h.assertTrue(!CompanionDangerTests.hurt(crowd), "He struck a crowd that outweighs him");
        });
        long[] id = {0};
        h.runAtTickTime(6, () -> id[0] = c.activeWorkId());
        h.succeedWhen(() -> {
            if (setOnHim) {
                h.assertTrue(drivenOff[0], "He did not back off from the crowd set on him: near " + near[0] + ", " + c.getLastTaskResult());
                return;
            }
            var result = id[0] == 0 ? null : c.workResult(id[0]);
            h.assertTrue(result != null && result.success() && !c.isWorking(), "The stone is not dug: came up to the crowd " + times[0] + " times, " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition()));
            h.assertTrue(times[0] <= 1 && CompanionDanger.scales(c)[1] == 18, "He walked up to the crowd " + times[0] + " times, or saw none: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
    }

    /** A creeper in a danger he holds off from is left alone like the rest: he ran from it and then went back to it with his bare hands. */
    @GameTest(template = "empty", batch = "danger_creeper", timeoutTicks = 300)
    public static void anUngearedManDoesNotGoBackToTheCreeperHeRanFrom(GameTestHelper h) { creeper(h, false); }

    /** The same with two zombies between them: the way to the creeper is not through them. */
    @GameTest(template = "empty", batch = "danger_creeper_crowd", timeoutTicks = 300)
    public static void anUngearedManDoesNotGoThroughZombiesToACreeper(GameTestHelper h) { creeper(h, true); }

    private static void creeper(GameTestHelper h, boolean zombiesBetween) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        rig.player().teleportTo(c.getX() - 8, c.getY(), c.getZ());
        var creeper = CompanionDangerTests.foes(h, c, net.minecraft.world.entity.EntityType.CREEPER, 1, 6, mob -> {
            mob.setNoAi(false);
            mob.goalSelector.removeAllGoals(goal -> true);
            mob.targetSelector.removeAllGoals(goal -> true);
        }).getFirst();
        var zombies = zombiesBetween ? CompanionDangerTests.crowd(h, c, 2, 3, CompanionDangerTests.Mode.GOALLESS) : java.util.List.<Zombie>of();
        double[] farthest = {0};
        h.onEachTick(() -> {
            double off = c.distanceTo(creeper);
            farthest[0] = Math.max(farthest[0], off);
            h.assertTrue(off > Math.min(5, farthest[0] - 1.5), "He goes back to the creeper: " + off + " from it, was " + farthest[0]);
            h.assertTrue(creeper.getHealth() >= creeper.getMaxHealth() && !CompanionDangerTests.hurt(zombies), "He struck with no gear");
        });
        h.runAtTickTime(200, () -> {
            h.assertTrue(CompanionDanger.dangerous(c), "The creeper is no danger to him: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(farthest[0] >= 8 && c.getTarget() != creeper, "He did not leave the creeper: farthest " + farthest[0] + ", target " + c.getTarget());
            h.succeed();
        });
    }

    @AfterBatch(batch = "danger_agenda_run") public static void afterRun(net.minecraft.server.level.ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /**
     * The long goal while he only runs from a crowd: its minute of danger goes five times slower, so he is not given up on after one. A target he
     * holds and does not strike kept the goal «in danger» until it stopped for good.
     */
    @GameTest(template = "empty", batch = "danger_agenda_run", timeoutTicks = 1600)
    public static void aGoalIsNotStoppedAfterAMinuteOfRunningFromACrowd(GameTestHelper h) {
        var r = CompanionDiamondGoalTests.bare(h);
        var c = r.c();
        c.tickCount = 300;
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        CompanionDanger.configure(c, true);
        CompanionDiamondGoalTests.start(h, r, 1);
        var zombies = CompanionDangerTests.crowd(h, c, 7, 6, CompanionDangerTests.Mode.GOALLESS);
        c.setTarget(zombies.getFirst());
        h.runAtTickTime(1500, () -> {
            var goal = CompanionDiamondGoalTests.goal(h, r);
            h.assertTrue(goal.state() == CompanionAgenda.State.PAUSED_DANGER, "The goal is not waiting the crowd out: " + goal.state() + " " + goal.reason());
            h.assertTrue(c.getTarget() == zombies.getFirst() && CompanionDanger.dangerous(c) && !CompanionDangerTests.hurt(zombies), "He does not just run from them: the scene proves nothing, target " + c.getTarget());
            h.succeed();
        });
    }

    /** «Защищай меня» refused in danger while he gathers wood for the long goal: nothing came of the order, so the goal goes on by itself (review of 24.12). */
    @GameTest(template = "marathon_cave", batch = "danger_agenda_run", timeoutTicks = 4000)
    public static void aRefusedGuardOrderLeavesTheLongGoalGoing(GameTestHelper h) {
        var r = CompanionDiamondGoalTests.bare(h);
        CompanionEntity c = r.c();
        for (int x = 6; x < 27; x += 5) for (int y = 1; y < 5; y++) h.setBlock(new BlockPos(x, y, 26), Blocks.OAK_LOG);
        CompanionDanger.configure(c, true);
        CompanionDiamondGoalTests.start(h, r, 1);
        var link = new dev.aicompanion.client.CompanionParkLink();
        link.bind(h.getLevel().getServer(), r.p().getUUID());
        java.util.List<Zombie> zombies = new java.util.ArrayList<>();
        long[] at = {-1};
        String[] said = {""};
        h.onEachTick(() -> {
            if (at[0] < 0) {
                if (!c.isWorking() || !c.expeditionStage().isEmpty()) return;
                at[0] = h.getTick();
                for (int k = 0; k < 6; k++) {
                    Zombie zombie = CompanionMineFightTests.zombie(h, h.absolutePos(new BlockPos(12 + k, 1, 8)));
                    zombie.setTarget(c);
                    zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
                    zombies.add(zombie);
                }
                return;
            }
            long since = h.getTick() - at[0];
            if (since == 5) {
                h.assertTrue(CompanionDanger.dangerous(c), "SETUP: the crowd is no danger");
                link.submit(dev.aicompanion.client.CompanionLocalCommands.actions("companion guard"), "gametest-guard-in-a-goal", () -> false).whenComplete((text, error) -> said[0] = text);
            }
            if (since == 60) {
                h.assertTrue(said[0].contains("План остановлен") && !c.isProtecting(), "SETUP: the guard was not refused: " + said[0]);
                zombies.forEach(net.minecraft.world.entity.Entity::discard);
            }
            if (since < 60) return;
            var state = CompanionDiamondGoalTests.state(h, r);
            h.assertTrue(state != dev.aicompanion.entity.CompanionAgenda.State.HELD && state != dev.aicompanion.entity.CompanionAgenda.State.INTERRUPTED, "The refused order stopped the goal: " + state);
            if (since > 400 && c.isWorking()) { link.close(); h.succeed(); }
        });
    }

    /**
     * He is driven off with the order unfilled and nothing left but a log wall of the player's by the crowd: no tree is held, he does not wait out half a minute
     * for «the trees by the foes» and ends the order with no more logs here.
     */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 800)
    public static void aLogWallByACrowdIsNotWaitedFor(GameTestHelper h) {
        BlockPos tree = new BlockPos(16, 1, 16), wall = new BlockPos(10, 1, 16);
        var rig = order(h, new BlockPos(19, 1, 16), 2 * TRUNK, tree);
        var c = rig.companion();
        for (int y = 0; y < TRUNK; y++) { h.setBlock(wall.above(y), Blocks.OAK_LOG); h.setBlock(wall.above(y).south(), Blocks.OAK_PLANKS); }
        long id = c.activeWorkId();
        long[] filled = {-1}, came = {-1};
        h.onEachTick(() -> {
            if (filled[0] < 0 && standing(h, tree) == 0 && logs(c) == TRUNK) filled[0] = h.getTick();
            if (came[0] < 0 && filled[0] >= 0 && h.getTick() == filled[0] + 30) { came[0] = h.getTick(); row(h, c, new BlockPos(11, 1, 14)); }
        });
        h.succeedWhen(() -> {
            h.assertTrue(came[0] >= 0, "The crowd never came: " + c.getLastTaskResult());
            var result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking(), "The order goes on: " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition()));
            h.assertTrue(h.getTick() - came[0] < 400 && standing(h, wall) == TRUNK, "He waited for the wall: " + (h.getTick() - came[0]) + " ticks, " + result);
        });
    }

    /** The order is filled and the crowd comes to the tree before it is down; the crowd gone, the stump left to it still gets its sapling. */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 700)
    public static void theStumpOfAFilledOrderIsPlantedWhenTheCrowdIsGone(GameTestHelper h) {
        BlockPos tree = new BlockPos(16, 1, 16);
        h.setBlock(tree.above(TRUNK), Blocks.OAK_LOG);
        var rig = order(h, new BlockPos(19, 1, 16), 2, tree);
        var c = rig.companion();
        h.setBlock(tree.below(), Blocks.DIRT);
        c.setItem(5, new ItemStack(Items.OAK_SAPLING, 4));
        long id = c.activeWorkId();
        var crowd = new java.util.ArrayList<Zombie>();
        long[] came = {-1};
        boolean[] drivenOff = {false};
        h.onEachTick(() -> {
            if (came[0] < 0 && logs(c) >= 2) { came[0] = h.getTick(); crowd.addAll(row(h, c, new BlockPos(13, 1, 15))); }
            if (came[0] < 0 || drivenOff[0]) return;
            if (crowd.stream().mapToDouble(c::distanceTo).min().orElse(0) > 8) { drivenOff[0] = true; crowd.forEach(Zombie::discard); }
        });
        h.succeedWhen(() -> {
            var result = c.workResult(id);
            h.assertTrue(drivenOff[0] && result != null && !c.isWorking(), "The order goes on: " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition()));
            h.assertTrue(h.getBlockState(tree).is(Blocks.OAK_SAPLING), "No sapling on the stump: " + result.message());
        });
    }

    /** A dark oak left to a crowd half felled: its square of stumps is not given up while logs stand on it, and gets its four saplings once the tree is down. */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 1500)
    public static void aDarkOakLeftHalfFelledIsStillReplanted(GameTestHelper h) {
        BlockPos dark = new BlockPos(10, 1, 16), near = new BlockPos(28, 1, 16), next = new BlockPos(28, 1, 21);
        var square = java.util.List.of(dark, dark.east(), dark.south(), dark.south().east());
        var rig = order(h, new BlockPos(14, 1, 16), 8 + 2 * TRUNK, near, next);
        var c = rig.companion();
        for (BlockPos cell : square) {
            h.setBlock(cell.below(), Blocks.DIRT);
            for (int y = 0; y < 2; y++) h.setBlock(cell.above(y), Blocks.DARK_OAK_LOG);
        }
        c.setItem(5, new ItemStack(Items.DARK_OAK_SAPLING, 4));
        rig.player().teleportTo(c.getX() + 3, c.getY(), c.getZ() - 1.5);
        long id = c.activeWorkId();
        var crowd = new java.util.ArrayList<Zombie>();
        boolean[] came = {false}, gone = {false};
        h.onEachTick(() -> {
            if (!came[0] && square.stream().filter(cell -> h.getBlockState(cell).is(Blocks.DARK_OAK_LOG)).count() <= 2) {
                came[0] = true;
                crowd.addAll(row(h, c, new BlockPos(7, 1, 15)));
            }
            if (came[0] && !gone[0] && standing(h, near) < TRUNK) { gone[0] = true; crowd.forEach(Zombie::discard); }
        });
        h.succeedWhen(() -> {
            var result = c.workResult(id);
            h.assertTrue(gone[0] && result != null && !c.isWorking(), "The order goes on: " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition()));
            h.assertTrue(square.stream().allMatch(cell -> h.getBlockState(cell).is(Blocks.DARK_OAK_SAPLING)), "No four saplings on the square: " + result.message());
        });
    }

    /**
     * The crowd comes by a log wall he never looked at, on the tick the only tree is down (its drops taken away, so that nothing else is waited for):
     * the wall is no tree held by the foes, the order ends at once.
     */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 800)
    public static void aLogWallHeNeverLookedAtIsNotWaitedFor(GameTestHelper h) {
        BlockPos tree = new BlockPos(18, 1, 16), wall = new BlockPos(8, 1, 16);
        var rig = order(h, new BlockPos(20, 1, 16), 2 * TRUNK, tree);
        var c = rig.companion();
        for (int y = 0; y < TRUNK; y++) { h.setBlock(wall.above(y), Blocks.OAK_LOG); h.setBlock(wall.above(y).south(), Blocks.OAK_PLANKS); }
        long id = c.activeWorkId();
        long[] came = {-1};
        h.onEachTick(() -> {
            if (came[0] >= 0 || standing(h, tree) != 0) return;
            came[0] = h.getTick();
            h.getLevel().getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(tree)).inflate(6),
                    item -> item.getItem().is(net.minecraft.tags.ItemTags.LOGS)).forEach(ItemEntity::discard);
            row(h, c, new BlockPos(14, 1, 14));
            // The player steps back too: by his first place the spot behind him is still in the back-off's reach, and he never gets to the next tree.
            BlockPos back = h.absolutePos(new BlockPos(24, 1, 15));
            rig.player().teleportTo(back.getX() + .5, back.getY(), back.getZ() + .5);
            // Looked at now, not up to half a second later: he backs off before he looks for the next tree.
            CompanionDanger.dangerous(c);
        });
        h.succeedWhen(() -> {
            h.assertTrue(came[0] >= 0, "The crowd never came: " + c.getLastTaskResult());
            var result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking(), "The order goes on: " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition()));
            h.assertTrue(h.getTick() - came[0] < 400 && standing(h, wall) == TRUNK, "He waited for the wall: " + (h.getTick() - came[0]) + " ticks, " + result);
        });
    }

    /**
     * The order is filled with the upper logs of a dark oak still standing and the crowd comes; the crowd gone, he fells the rest of that tree and
     * plants its four saplings, and leaves the other tree alone.
     */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 900)
    public static void theDarkOakOfAFilledOrderIsFelledAndReplantedWhenTheCrowdIsGone(GameTestHelper h) {
        BlockPos dark = new BlockPos(10, 1, 16), other = new BlockPos(28, 1, 16);
        var square = java.util.List.of(dark, dark.east(), dark.south(), dark.south().east());
        var rig = order(h, new BlockPos(14, 1, 16), 2, other);
        var c = rig.companion();
        for (BlockPos cell : square) {
            h.setBlock(cell.below(), Blocks.DIRT);
            for (int y = 0; y < 2; y++) h.setBlock(cell.above(y), Blocks.DARK_OAK_LOG);
        }
        c.setItem(5, new ItemStack(Items.DARK_OAK_SAPLING, 4));
        long id = c.activeWorkId();
        var crowd = new java.util.ArrayList<Zombie>();
        long[] came = {-1};
        boolean[] drivenOff = {false}, stood = {false};
        h.onEachTick(() -> {
            if (came[0] < 0 && logs(c) >= 2) {
                came[0] = h.getTick();
                stood[0] = square.stream().anyMatch(cell -> h.getBlockState(cell.above()).is(Blocks.DARK_OAK_LOG));
                crowd.addAll(row(h, c, new BlockPos(7, 1, 15)));
            }
            if (came[0] < 0 || drivenOff[0]) return;
            if (crowd.stream().mapToDouble(c::distanceTo).min().orElse(0) > 8) { drivenOff[0] = true; crowd.forEach(Zombie::discard); }
        });
        h.succeedWhen(() -> {
            var result = c.workResult(id);
            h.assertTrue(drivenOff[0] && result != null && !c.isWorking(), "The order goes on: " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition()));
            h.assertTrue(stood[0], "No upper log stood when the crowd came: the scene proves nothing");
            h.assertTrue(square.stream().allMatch(cell -> h.getBlockState(cell).is(Blocks.DARK_OAK_SAPLING)), "No four saplings on the square: " + result.message());
            h.assertTrue(standing(h, other) == TRUNK, "He felled another tree for a filled order");
        });
    }

    private static int logs(CompanionEntity c) {
        int logs = 0;
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(net.minecraft.tags.ItemTags.LOGS)) logs += c.getItem(i).getCount();
        return logs;
    }

    private static int standing(GameTestHelper h, BlockPos foot) {
        int logs = 0;
        for (int y = 0; y < TRUNK; y++) if (h.getBlockState(foot.above(y)).is(Blocks.OAK_LOG)) logs++;
        return logs;
    }
}
