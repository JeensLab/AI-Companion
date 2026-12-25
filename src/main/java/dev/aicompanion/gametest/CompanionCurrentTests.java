package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionMarathonFixTests.player;
import static dev.aicompanion.gametest.CompanionMarathonFixTests.spawn;

/** Ticket 66: a current holds him back no harder than it holds a player. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCurrentTests {
    private CompanionCurrentTests() { }

    private static final double NUDGE = .6;
    /** The tick he is put into the water: the spring has spread by then. */
    private static final int SPREAD = 80;

    /** One spilt source on flat ground, the player beyond it: up the thin spill and through (16 s before, a player's push now: 11 s). */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void aSpiltSourceIsCrossedAsAPlayerWouldCrossIt(GameTestHelper h) {
        ground(h, 1);
        set(h, 16, 2, 16, Blocks.WATER);
        follow(h, new Vec3(21.5, 2, 16.5), new Vec3(4.5, 2, 16.5), 5, 260);
    }

    /** Ankle deep, five blocks down the same spill and doing nothing: moved as a player is, not swept (under .4 of a block in a second; a mob's whole push: 1.0). */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void ankleDeepHeIsOnlyNudged(GameTestHelper h) {
        ground(h, 1);
        set(h, 16, 2, 16, Blocks.WATER);
        CompanionEntity c = spawn(h, 2, 8, 2);
        var start = h.absoluteVec(new Vec3(21.5, 2, 16.5));
        h.runAtTickTime(SPREAD, () -> {
            c.teleportTo(start.x, start.y, start.z);
            c.setDeltaMovement(Vec3.ZERO);
            // Left to himself he wades out of the water: told to stay, only the water moves him.
            h.assertTrue(dev.aicompanion.entity.CompanionEvents.executeAction(player(h, c), "wait", "", 1).success(), "Not told to stay");
        });
        h.runAtTickTime(SPREAD + 20, () -> {
            h.assertTrue(c.isInWater() && c.position().distanceTo(start) <= NUDGE, "Swept " + c.position().distanceTo(start) + " in a second");
            h.succeed();
        });
    }

    /** Bedrock floor and rim, stone to {@code top}, air over it. */
    private static void ground(GameTestHelper h, int top) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= 12; y++)
            set(h, x, y, z, y == 0 || (x == 0 || x == 31 || z == 0 || z == 31) && y <= top + 1 ? Blocks.BEDROCK : y <= top ? Blocks.STONE : Blocks.AIR);
    }

    private static void set(GameTestHelper h, int x, int y, int z, Block block) { h.setBlock(new BlockPos(x, y, z), block); }

    /** Follows the player at {@code to} from {@code from} in the water; on dry ground within {@code near} of him in {@code within} ticks. */
    private static void follow(GameTestHelper h, Vec3 from, Vec3 to, double near, int within) {
        CompanionEntity c = spawn(h, 2, 8, 2);
        var at = h.absoluteVec(to);
        player(h, c).teleportTo(at.x, at.y, at.z);
        h.runAtTickTime(SPREAD, () -> {
            var start = h.absoluteVec(from);
            c.teleportTo(start.x, start.y, start.z);
            c.setDeltaMovement(Vec3.ZERO);
            c.setFollowing(true);
        });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > SPREAD + 10 && h.getTick() <= SPREAD + within && c.onGround() && c.position().distanceTo(at) <= near,
                "Not at the player: " + c.position().subtract(h.absoluteVec(Vec3.ZERO)) + " at " + (h.getTick() - SPREAD)));
    }
}
