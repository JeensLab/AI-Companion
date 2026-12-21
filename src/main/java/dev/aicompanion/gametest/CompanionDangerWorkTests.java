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
    /** From where he starts the crowd is out of the sixteen blocks he looks for foes in, and the tree by it is the nearer of the two. */
    private static final BlockPos START = new BlockPos(28, 1, 28), CROWD_AT = new BlockPos(8, 1, 10), BY_THE_CROWD = new BlockPos(14, 1, 14), FREE = new BlockPos(28, 1, 5);

    @GameTest(template = "empty", batch = "danger_work", timeoutTicks = 900)
    public static void aTreeByACrowdIsLeftForAnotherOne(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_AXE));
        var crowd = CompanionDangerTests.crowd(h, c, CROWD, 0, CompanionDangerTests.Mode.STILL);
        BlockPos stand = h.absolutePos(CROWD_AT), start = h.absolutePos(START);
        for (int i = 0; i < CROWD; i++) crowd.get(i).moveTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5 + i);
        c.moveTo(start.getX() + .5, start.getY(), start.getZ() + .5);
        rig.player().teleportTo(start.getX() + 1.5, start.getY(), start.getZ() - 1.5);
        for (int y = 0; y < TRUNK; y++) { h.setBlock(BY_THE_CROWD.above(y), Blocks.OAK_LOG); h.setBlock(FREE.above(y), Blocks.OAK_LOG); }
        h.assertTrue(CompanionEvents.executeAction(rig.player(), "gather_wood", "", 1).success(), "The order was not taken: " + c.getLastTaskResult());
        boolean[] saw = {false};
        h.onEachTick(() -> saw[0] |= CompanionDanger.scales(c)[1] > CompanionDanger.scales(c)[0]);
        h.succeedWhen(() -> {
            h.assertTrue(standing(h, FREE) == 0, "The tree with nobody by it stands: " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition()));
            h.assertTrue(saw[0], "He never saw the crowd: the scene proves nothing");
            h.assertTrue(standing(h, BY_THE_CROWD) == TRUNK, "He chopped the tree by the crowd");
        });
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
