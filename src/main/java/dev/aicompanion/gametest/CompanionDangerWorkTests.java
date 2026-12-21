package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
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

    /** No other tree: he waits for the crowd to go and then fells this one, and does not say that there is no tree. */
    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 1500)
    public static void theOnlyTreeByACrowdIsFelledWhenItIsGone(GameTestHelper h) {
        BlockPos tree = new BlockPos(14, 1, 14);
        Scene scene = scene(h, new BlockPos(28, 1, 28), new BlockPos(15, 1, 13), tree);
        var c = scene.rig().companion();
        h.runAtTickTime(500, () -> {
            h.assertTrue(scene.saw()[0], "He never saw the crowd: the scene proves nothing");
            h.assertTrue(standing(h, tree) == TRUNK && c.hasActiveWorkOrder(), "The order did not outlast the crowd: " + c.getLastTaskResult());
            scene.crowd().forEach(net.minecraft.world.entity.Entity::discard);
        });
        h.succeedWhen(() -> h.assertTrue(standing(h, tree) == 0, "The tree stands: " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition())));
    }

    private record Scene(CompanionDangerTests.Rig rig, java.util.List<net.minecraft.world.entity.monster.Zombie> crowd, boolean[] saw) { }

    /** He and the player at the start, a crowd that stands in a row from its place on, a trunk at each of the feet; the order for one log. */
    private static Scene scene(GameTestHelper h, BlockPos start, BlockPos crowdAt, BlockPos... trees) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_AXE));
        var crowd = CompanionDangerTests.crowd(h, c, CROWD, 0, CompanionDangerTests.Mode.STILL);
        BlockPos stand = h.absolutePos(crowdAt), from = h.absolutePos(start);
        for (int i = 0; i < CROWD; i++) crowd.get(i).moveTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5 + i);
        c.moveTo(from.getX() + .5, from.getY(), from.getZ() + .5);
        rig.player().teleportTo(from.getX() + 1.5, from.getY(), from.getZ() - 1.5);
        for (BlockPos foot : trees) for (int y = 0; y < TRUNK; y++) h.setBlock(foot.above(y), Blocks.OAK_LOG);
        h.assertTrue(CompanionEvents.executeAction(rig.player(), "gather_wood", "", 1).success(), "The order was not taken: " + c.getLastTaskResult());
        boolean[] saw = {false};
        h.onEachTick(() -> saw[0] |= CompanionDanger.scales(c)[1] > CompanionDanger.scales(c)[0]);
        return new Scene(rig, crowd, saw);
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
    public static void aFoeHeHoldsOffFromThatGoesForNobodyIsNoTarget(GameTestHelper h) { target(h, false); }

    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 200)
    public static void aFoeHeHoldsOffFromThatGoesForThePlayerStaysHisTarget(GameTestHelper h) { target(h, true); }

    private static void target(GameTestHelper h, boolean huntsThePlayer) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        var foe = CompanionDangerTests.crowd(h, c, CROWD, 10, CompanionDangerTests.Mode.STILL).getFirst();
        if (huntsThePlayer) foe.setTarget(rig.player());
        c.setTarget(foe);
        h.runAtTickTime(LET_GO_BY, () -> {
            h.assertTrue(CompanionDanger.dangerous(c), "The crowd is no danger to him: the scene proves nothing");
            h.assertTrue((c.getTarget() == foe) == huntsThePlayer, huntsThePlayer ? "He forgot the one that goes for the player" : "A foe that goes for nobody is still his target");
            h.succeed();
        });
    }

    private static int standing(GameTestHelper h, BlockPos foot) {
        int logs = 0;
        for (int y = 0; y < TRUNK; y++) if (h.getBlockState(foot.above(y)).is(Blocks.OAK_LOG)) logs++;
        return logs;
    }
}
