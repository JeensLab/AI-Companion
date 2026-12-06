package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;

/**
 * Run void-5 of seed 20261031 (series t129a, 06.12): on the surface a creeper came at him, he struck it, and the run from its fuse went down
 * a slope one ledge at a time to the brink of a pit thirty-five blocks deep, and over it. A run from a fuse never ends in a fall.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCreeperCliffTests {
    /** The spit he stands on: three wide, stepping down twice towards its tip; past it and on both sides the pit, down to near the bedrock. */
    private static final int HALF_WIDTH = 1, TIP = 2, PIT_FLOOR = 2, PIT_REACH = 10, CREEPER_OFF = 3, BLAST_TICKS = 200;
    /** Feet lower than this are in the pit: the tip's floor is two below the ground, and a fall off it is many more. */
    private static final int LOWEST_FEET = GROUND - 3;

    private CompanionCreeperCliffTests() { }

    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aRunFromALitFuseOnASpitOverAPitDoesNotGoOverItsEdge(GameTestHelper h) {
        mountain(h, false);
        var level = h.getLevel();
        for (int x = -PIT_REACH; x <= PIT_REACH; x++) for (int z = -PIT_REACH; z <= PIT_REACH; z++) {
            boolean spit = Math.abs(z) <= HALF_WIDTH && x <= TIP;
            int top = !spit ? PIT_FLOOR : x <= 0 ? GROUND : GROUND - x;
            for (int y = top + 1; y <= GROUND; y++) level.setBlock(h.absolutePos(new BlockPos(CENTER + x, y, CENTER + z)), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        CompanionEntity c = rig(h);
        c.setItem(6, new ItemStack(Items.STONE_SWORD));
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        BlockPos far = h.absolutePos(new BlockPos(CENTER - PIT_REACH - 3, GROUND + 1, CENTER));
        player.teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        BlockPos stand = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER));
        c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        BlockPos at = h.absolutePos(new BlockPos(CENTER - CREEPER_OFF, GROUND + 1, CENTER));
        Creeper creeper = EntityType.CREEPER.create(level);
        h.assertTrue(creeper != null, "SETUP: no creeper");
        creeper.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        creeper.setPersistenceRequired();
        level.addFreshEntity(creeper);
        creeper.ignite();
        long begun = h.getTick();
        int lowest = h.absolutePos(new BlockPos(CENTER, LOWEST_FEET, CENTER)).getY();
        h.onEachTick(() -> {
            String trace = " | he at " + c.blockPosition().subtract(h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER))).toShortString() + ", health "
                    + c.getHealth() + ", creeper " + (creeper.isAlive() ? "alive" : "gone") + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(c.getBlockY() >= lowest, "Went over the edge into the pit" + trace);
            if (h.getTick() - begun >= BLAST_TICKS) h.succeed();
        });
    }
}
