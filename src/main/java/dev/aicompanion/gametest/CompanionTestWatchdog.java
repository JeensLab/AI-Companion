package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import java.lang.management.ManagementFactory;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Two shards on CI (28 and 29 December 2026) went silent in the middle of a batch and were killed by the step's timeout half an hour later,
 * with nothing to say where the server stood: the GameTest server has no watchdog of its own. This one prints every thread and stops it.
 */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID)
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionTestWatchdog {
    // The longest tick seen on CI, the start of a batch of 28 arenas, takes about 15 seconds.
    private static final int SILENT_SECONDS = 120;
    private static final int EXIT_CODE = 86;
    private static volatile int ticks;

    private CompanionTestWatchdog() {
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Pre event) {
        ticks++;
    }

    @SubscribeEvent
    public static void watch(ServerStartedEvent event) {
        // A breakpoint is a silent server too.
        if (!(event.getServer() instanceof GameTestServer)
                || ManagementFactory.getRuntimeMXBean().getInputArguments().stream().anyMatch(argument -> argument.contains("jdwp"))) return;
        Thread watchdog = new Thread(CompanionTestWatchdog::run, "GameTest watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
    }

    private static void run() {
        try {
            // Seconds this thread has lived through, not the clock: a machine that slept is no hung server.
            for (int seen = ticks, silent = 0; silent < SILENT_SECONDS; silent = seen == ticks ? silent + 1 : 0) {
                seen = ticks;
                Thread.sleep(1000);
            }
            // Twice: a loop moves between the two, a wait does not.
            System.out.println("GAMETEST_HUNG no tick for " + SILENT_SECONDS + " s\n" + stacks());
            Thread.sleep(5000);
            System.out.println("GAMETEST_HUNG 5 s later\n" + stacks());
            System.out.flush();
        } catch (InterruptedException stopped) {
            return;
        }
        // Not exit(): its hooks may wait for the very thread that hangs.
        Runtime.getRuntime().halt(EXIT_CODE);
    }

    private static String stacks() {
        StringBuilder text = new StringBuilder("background pool: ").append(Util.backgroundExecutor()).append('\n');
        for (Map.Entry<Thread, StackTraceElement[]> thread : Thread.getAllStackTraces().entrySet()) {
            text.append('"').append(thread.getKey().getName()).append("\" ").append(thread.getKey().getState()).append('\n');
            for (StackTraceElement frame : thread.getValue()) text.append("    at ").append(frame).append('\n');
        }
        return text.toString();
    }

    /** What it prints of a server that stands still names the place it stands in. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void theStacksNameWhereTheServerStands(GameTestHelper h) {
        String stacks = CompletableFuture.supplyAsync(CompanionTestWatchdog::stacks).join();
        h.assertTrue(stacks.contains("\"Server thread\"") && stacks.contains("theStacksNameWhereTheServerStands"), "The server thread is not in the stacks");
        h.succeed();
    }
}
