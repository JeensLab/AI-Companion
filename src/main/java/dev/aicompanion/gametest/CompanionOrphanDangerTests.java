package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionTaskQueue;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionMultitaskSupport.*;

/** A batch nobody waits for, and the monsters that cut his walk for it short. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOrphanDangerTests {
    private CompanionOrphanDangerTests() { }

    /**
     * Game 31.12, 14:49: drowned about, his walk for the cooked chicken was cut three times in three seconds and the batch given up with «Не вышло
     * забрать». A collection cut short by monsters is no failure of the batch: he goes again when they are gone.
     */
    @GameTest(template = "tall_tree", batch = "multitask_orphan_monsters", timeoutTicks = 4800)
    public static void monstersDoNotGiveABatchUp(GameTestHelper h) {
        // A player and a link of its own: the shared helpers give every copy of a scene the same player and close each other's links.
        CompanionEntity companion = setup(h);
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "test-mock-player"), false);
        var player = new net.minecraft.server.level.ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setInvulnerable(true);
        player.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        dev.aicompanion.entity.CompanionEvents.getOwnedCompanion(player);
        h.setBlock(new BlockPos(19, 1, 16), Blocks.FURNACE);
        companion.setItem(0, new ItemStack(Items.BEEF, 4)); companion.setItem(1, new ItemStack(Items.COAL, 2));
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), player.getUUID());
        link.submit(List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:beef")), "gametest-multitask-orphan-monsters", () -> false);
        boolean[] cut = {false};
        net.minecraft.world.entity.monster.Zombie[] zombie = {null};
        int[] scares = {0};
        String[] wrong = {null};
        h.onEachTick(() -> {
            if (!cut[0]) {
                if (status(link, "smelt_items") == CompanionTaskQueue.Status.WAITING) { link.cancelAll(false); // Far from the furnace, so that the collection is a walk.
                    BlockPos spot = h.absolutePos(new BlockPos(3, 1, 3));
                    companion.moveTo(spot.getX() + .5, spot.getY(), spot.getZ() + .5);
                    companion.getNavigation().stop();
                    player.teleportTo(spot.getX() + 3.5, spot.getY(), spot.getZ() + 3.5); cut[0] = true; }
                return;
            }
            if (zombie[0] == null && scares[0] < 3 && companion.autonomy().running() && companion.isWorking()) {
                zombie[0] = net.minecraft.world.entity.EntityType.ZOMBIE.create(h.getLevel());
                zombie[0].moveTo(companion.getX() + 2, companion.getY(), companion.getZ(), 0, 0);
                zombie[0].setNoAi(true); zombie[0].setInvulnerable(true); zombie[0].setSilent(true);
                h.getLevel().addFreshEntity(zombie[0]);
                scares[0]++;
            } else if (zombie[0] != null && !companion.autonomy().running()) {
                if (failures(companion) != 0) wrong[0] = "A failure for the monsters: " + failures(companion) + " after " + scares[0];
                zombie[0].discard(); zombie[0] = null;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(wrong[0] == null, String.valueOf(wrong[0]));
            h.assertTrue(scares[0] >= 1 && count(companion, Items.COOKED_BEEF) == 4,
                    "Not fetched after the monsters: " + companion.getStoredItemsSummary() + " " + companion.autonomy().said() + " scares " + scares[0]);
            link.close();
        });
    }
}
