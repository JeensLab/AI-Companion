package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The order's time on the walk home with the player: what he waits for them is not taken from it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHomeEscortTests {
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void waitingForThePlayerDoesNotEatTheOrdersTime(GameTestHelper h) {
        for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) h.setBlock(new BlockPos(x, 5, z), Blocks.GRASS_BLOCK);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 22, 6, 16);
        var player = h.makeMockServerPlayerInLevel();
        var stand = h.absolutePos(new BlockPos(21, 6, 16));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionMarkers.get(h.getLevel().getServer()).add(player.getUUID(), "дом", h.getLevel().dimension(),
                h.absolutePos(new BlockPos(124, 6, 16)), h.getLevel().getGameTime());
        h.runAfterDelay(5, () -> {
            var result = CompanionEvents.executeAction(player, "go_to_place", "дом", 1, "lead");
            h.assertTrue(result.success(), result.message());
            var far = h.absolutePos(new BlockPos(1, 6, 16));
            player.teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
            c.work.deadline = h.getLevel().getGameTime() + 100;
        });
        h.runAfterDelay(300, () -> {
            h.assertTrue(c.work.job == CompanionWork.Job.PLACE, "The time ran out while he waited: " + c.getLastTaskResult());
            c.discard();
            h.succeed();
        });
    }
}
