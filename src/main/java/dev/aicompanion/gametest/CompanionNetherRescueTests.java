package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionPlayerBuilds;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Road to the End, 25.12: the rescue dug only soil, stone and netherrack, while the ground of four of the Nether's five lands is nylium,
 * soul sand, soul soil, wart and basalt. On a ledge of any of them he stood and waited for the player to come back.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionNetherRescueTests {
    /** From the top down: the first five have to go, from the last three he steps off. */
    private static final Block[] LEDGE = {Blocks.SOUL_SAND, Blocks.WARPED_NYLIUM, Blocks.BASALT, Blocks.SOUL_SOIL, Blocks.WARPED_WART_BLOCK,
            Blocks.NETHERRACK, Blocks.NETHERRACK, Blocks.NETHERRACK};

    private CompanionNetherRescueTests() { }

    /** The player is at the foot of a ledge eight blocks high, called: down through every kind of the Nether's ground, without a fall that hurts. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void calledFromALedgeOfTheNethersGroundHeDigsHisWayDown(GameTestHelper h) {
        CompanionEntity oleg = onLedge(h);
        var owner = CompanionMarathonFixTests.player(h, oleg);
        float[] lowest = {oleg.getHealth()};
        h.onEachTick(() -> lowest[0] = Math.min(lowest[0], oleg.getHealth()));
        h.runAfterDelay(20, () -> h.assertTrue(CompanionEvents.executeAction(owner, "come", "", 1).success(), "Not accepted"));
        h.succeedWhen(() -> {
            h.assertTrue(oleg.distanceToSqr(owner) < 4 * 4 && oleg.onGround() && oleg.getY() < h.absolutePos(new BlockPos(0, 2, 0)).getY(), "Not down with the player: " + at(h, oleg));
            h.assertTrue(lowest[0] >= oleg.getMaxHealth() - 1, "Hurt on the way down: " + lowest[0]);
        });
    }

    /** The same ledge, its top set down by the player: his block is no way down. */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void aLedgeThePlayerLaidOfSoulSandStays(GameTestHelper h) {
        CompanionEntity oleg = onLedge(h);
        var owner = CompanionMarathonFixTests.player(h, oleg);
        BlockPos top = new BlockPos(10, LEDGE.length, 10);
        CompanionPlayerBuilds.get(h.getLevel().getServer()).record(owner.getUUID(), h.getLevel(), h.absolutePos(top), h.getBlockState(top));
        h.runAfterDelay(20, () -> h.assertTrue(CompanionEvents.executeAction(owner, "come", "", 1).success(), "Not accepted"));
        h.runAtTickTime(500, () -> { h.assertBlockPresent(Blocks.SOUL_SAND, top); h.succeed(); });
    }

    /** Out of a pit floored with soul sand, no step to cut in its walls: up on the netherrack from his bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 1000)
    public static void outOfAPitHeStacksNetherrackOnSoulSand(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 5; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        h.setBlock(new BlockPos(16, 1, 16), Blocks.SOUL_SAND);
        for (int y = 2; y <= 5; y++) h.setBlock(new BlockPos(16, y, 16), Blocks.AIR);
        CompanionEntity oleg = CompanionMarathonFixTests.spawn(h, 16, 2, 16);
        oleg.setItem(0, new ItemStack(Items.NETHERRACK, 8));
        var owner = CompanionMarathonFixTests.player(h, oleg);
        h.runAfterDelay(20, () -> h.assertTrue(CompanionEvents.executeAction(owner, "come", "", 1).success(), "Not accepted"));
        h.succeedWhen(() -> h.assertTrue(oleg.onGround() && oleg.getY() >= h.absolutePos(new BlockPos(0, 6, 0)).getY() && oleg.distanceToSqr(owner) < 5 * 5, "Still in the pit: " + at(h, oleg)));
    }

    private static CompanionEntity onLedge(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 14; y++) h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : Blocks.AIR);
        for (int down = 0; down < LEDGE.length; down++) h.setBlock(new BlockPos(10, LEDGE.length - down, 10), LEDGE[down]);
        CompanionEntity oleg = CompanionMarathonFixTests.spawn(h, 10, LEDGE.length + 1, 10);
        Vec3 foot = h.absoluteVec(new Vec3(18.5, 1, 10.5));
        CompanionMarathonFixTests.player(h, oleg).teleportTo(foot.x, foot.y, foot.z);
        return oleg;
    }

    private static String at(GameTestHelper h, CompanionEntity oleg) {
        return "at " + oleg.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString() + " " + oleg.getLastTaskResult();
    }
}
