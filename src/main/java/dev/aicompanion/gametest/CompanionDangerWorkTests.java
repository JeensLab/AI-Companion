package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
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

    /** The crowd comes to a tree with two logs down, a sapling for its stump in the bag: he goes over to the other tree, not back to the stump. */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 700)
    public static void theStumpOfATreeLeftToACrowdDoesNotCallHimBack(GameTestHelper h) {
        BlockPos held = new BlockPos(10, 1, 16), free = new BlockPos(28, 1, 16);
        h.setBlock(held.above(TRUNK), Blocks.OAK_LOG);
        h.setBlock(held.above(TRUNK + 1), Blocks.OAK_LOG);
        var rig = order(h, new BlockPos(14, 1, 16), 4, held, free);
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
        h.succeedWhen(() -> {
            h.assertTrue(standing(h, free) == 0, "The tree with nobody by it stands: " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition()));
            h.assertTrue(times[0] == 1 && h.getBlockState(held.above(TRUNK + 1)).is(Blocks.OAK_LOG), "He did not leave the first tree half felled: the scene proves nothing");
        });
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

    /** Ten blocks off and going for nobody it is no target of his while he holds off; the one that goes for the player stays one. */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 200)
    public static void aFoeHeHoldsOffFromThatGoesForNobodyIsNoTarget(GameTestHelper h) { target(h, false, false); }

    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 200)
    public static void aFoeHeHoldsOffFromThatGoesForThePlayerStaysHisTarget(GameTestHelper h) { target(h, true, false); }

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

    private static int standing(GameTestHelper h, BlockPos foot) {
        int logs = 0;
        for (int y = 0; y < TRUNK; y++) if (h.getBlockState(foot.above(y)).is(Blocks.OAK_LOG)) logs++;
        return logs;
    }
}
