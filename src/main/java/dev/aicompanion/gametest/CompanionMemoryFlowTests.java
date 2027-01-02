package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionMemoryFlow;
import dev.aicompanion.entity.CompanionBonds;
import dev.aicompanion.entity.CompanionMemory;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Field;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** The server side of the memory flow: queued talk obeys a later memory-off switch, and forgetting saves once. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMemoryFlowTests {
    @GameTest(template = "empty", batch = "memory_flow_talk_off", timeoutTicks = 100)
    public static void talkQueuedBeforeMemoryOffIsNotStored(GameTestHelper h) throws Exception {
        MinecraftServer server = h.getLevel().getServer();
        UUID owner = UUID.randomUUID();
        try {
            CompanionMemoryFlow.bind(server, owner, true);
            CountDownLatch spoken = new CountDownLatch(1);
            Thread speaker = new Thread(() -> {
                CompanionMemoryFlow.playerSaid("Реплика до выключения", null);
                spoken.countDown();
            }, "memory-off-test");
            speaker.start();
            h.assertTrue(spoken.await(5, TimeUnit.SECONDS), "The speaker thread did not finish");
            speaker.join(1000);
            CompanionMemoryFlow.bind(server, owner, false);
        } catch (RuntimeException | InterruptedException error) {
            CompanionMemoryFlow.bind(null, null, false);
            throw error instanceof InterruptedException interrupted ? new IllegalStateException(interrupted) : (RuntimeException) error;
        }
        h.runAfterDelay(3, () -> {
            try {
                CompanionBonds bonds = CompanionBonds.get(server);
                h.assertTrue(bonds.pendingTalk(owner).isEmpty() && bonds.memory(owner).recentTalk().isEmpty(),
                        "Talk queued before memory was switched off was stored: pending=" + bonds.pendingTalk(owner)
                                + " recent=" + bonds.memory(owner).recentTalk());
                h.succeed();
            } finally {
                CompanionMemoryFlow.bind(null, null, false);
            }
        });
    }

    @GameTest(template = "empty", batch = "memory_flow_forget", timeoutTicks = 100)
    public static void forgetSavesOnceAfterBondsAreForgotten(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        UUID owner = UUID.randomUUID();
        int[] saves = {0};
        boolean[] clearedBeforeSave = {false};
        try {
            CompanionMemoryFlow.bind(server, owner, false);
            CompanionBonds bonds = CompanionBonds.get(server);
            bonds.remember(owner, CompanionMemory.PLAYER_FACT, "Любит железо");
            bonds.recordTalk(owner, true, "Привет");
            CompanionMemoryFlow.useSaver(saved -> {
                saves[0]++;
                clearedBeforeSave[0] = CompanionBonds.get(saved).memory(owner).entries().isEmpty()
                        && CompanionBonds.get(saved).pendingTalk(owner).isEmpty();
            });
            CompanionMemoryFlow.forget();
            h.runAfterDelay(2, () -> {
                try {
                    h.assertTrue(saves[0] == 1, "The world was not saved exactly once after forgetting: " + saves[0]);
                    h.assertTrue(clearedBeforeSave[0], "The world was saved before the bonds were forgotten");
                    h.succeed();
                } finally {
                    restoreForget();
                }
            });
        } catch (RuntimeException error) {
            restoreForget();
            throw error;
        }
    }

    @GameTest(template = "empty", batch = "memory_flow_stopped", timeoutTicks = 100)
    public static void stoppedServerForgetsNothingAndSavesNothing(GameTestHelper h) throws Exception {
        MinecraftServer server = h.getLevel().getServer();
        UUID owner = UUID.randomUUID();
        int[] saves = {0};
        try {
            CompanionMemoryFlow.bind(server, owner, false);
            CompanionBonds.get(server).remember(owner, CompanionMemory.PLAYER_FACT, "Любит железо");
            CompanionMemoryFlow.useSaver(ignored -> saves[0]++);
            Field stopped = MinecraftServer.class.getDeclaredField("stopped");
            stopped.setAccessible(true);
            boolean wasStopped = stopped.getBoolean(server);
            try {
                stopped.setBoolean(server, true);
                CompanionMemoryFlow.forget();
            } finally {
                stopped.setBoolean(server, wasStopped);
            }
            h.runAfterDelay(2, () -> {
                try {
                    h.assertTrue(saves[0] == 0, "A stopped server was saved after forgetting");
                    h.assertTrue(!CompanionBonds.get(server).memory(owner).entries().isEmpty(), "A stopped server forgot the memory");
                    h.succeed();
                } finally {
                    restoreForget();
                }
            });
        } catch (RuntimeException error) {
            restoreForget();
            throw error;
        }
    }

    private static void restoreForget() {
        CompanionMemoryFlow.useSaver(null);
        CompanionMemoryFlow.bind(null, null, false);
    }
}
