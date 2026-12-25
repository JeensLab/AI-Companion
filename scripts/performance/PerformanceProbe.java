package dev.aicompanion.entity;

import com.google.gson.JsonObject;
import com.sun.management.ThreadMXBean;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.function.Function;

/** Only compiled in disposable GameTest copies. Each scene has its own batch. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PerformanceProbe {
    private static final ThreadMXBean THREAD = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
    private static CompanionEntity watched;
    private static long calls, allocated, elapsed;

    private static void emit(String scene, JsonObject sample, long[] nanos, int n) {
        Arrays.sort(nanos, 0, n);
        sample.addProperty("scene", scene);
        sample.addProperty("samples", n);
        for (int p : new int[]{50, 95, 99}) {
            sample.addProperty("p" + p + "_ms", nanos[(n * p + 99) / 100 - 1] / 1e6);
        }
        System.out.println("COMPANION_PERF " + sample);
    }

    @GameTest(template = "large_search", batch = "perf_commands", timeoutTicks = 200)
    public static void measurePickupCommands(GameTestHelper h) {
        int[] reads = {0};
        Function<Item, String> names = item -> {
            reads[0]++;
            if (item == Items.STONE) return "Камень";
            if (item == Items.DIAMOND) return "Алмаз";
            return new ItemStack(item).getHoverName().getString();
        };
        String[] commands = {"подбери камень", "подбери всё кроме алмаза и камня"};
        String[] expected = {"companion work pick_up 64 minecraft:stone",
                "companion work pick_up 64 minecraft:any!minecraft:diamond,minecraft:stone"};
        long[][] times = new long[2][40];
        int[] counts = new int[2];
        for (int round = -10; round < times[0].length; round++) {
            for (int k = 0; k < 2; k++) {
                int i = k ^ (round & 1);
                reads[0] = 0;
                long start = System.nanoTime();
                String result = CompanionLocalCommands.route(commands[i], "Олег", names);
                long duration = System.nanoTime() - start;
                h.assertTrue(expected[i].equals(result), "Unexpected pickup command: " + result);
                if (round >= 0) {
                    times[i][round] = duration;
                    counts[i] += reads[0];
                }
            }
        }
        for (int i = 0; i < 2; i++) {
            var sample = new JsonObject();
            sample.addProperty("reads", (double) counts[i] / times[i].length);
            emit(i == 0 ? "stone" : "except", sample, times[i], times[i].length);
        }
        h.succeed();
    }

    static boolean stalled(CompanionWork work) {
        if (watched != work.owner) return CompanionWorkWay.stalled(work);
        long bytes = THREAD.getCurrentThreadAllocatedBytes();
        long start = System.nanoTime();
        try {
            return CompanionWorkWay.stalled(work);
        } finally {
            elapsed += System.nanoTime() - start;
            allocated += THREAD.getCurrentThreadAllocatedBytes() - bytes;
            calls++;
        }
    }

    public static void watch(GameTestHelper h, CompanionEntity companion, String name) {
        h.assertTrue(watched == null, "Overlapping performance tests");
        h.assertTrue(THREAD != null && THREAD.isThreadAllocatedMemorySupported()
                && THREAD.isThreadAllocatedMemoryEnabled(), "JVM thread allocation counters unavailable");
        watched = companion;
        calls = allocated = elapsed = 0;
        var nav = (CompanionNavigation) companion.getNavigation();
        nav.resetMaxTick();
        var before = nav.meter();
        var server = h.getLevel().getServer();
        int start = server.getTickCount();
        var origin = companion.position();
        long[] ticks = new long[10000];
        long baseline = THREAD.getCurrentThreadAllocatedBytes();
        h.onEachTick(new Runnable() {
            int last = start, n, first;
            boolean finished;

            @Override
            public void run() {
                int now = server.getTickCount();
                if (finished || now == last) return;
                last = now;
                long[] ring = server.getTickTimesNanos();
                ticks[n++] = ring[Math.floorMod(now - 1, ring.length)];
                if (first == 0 && (companion.swinging || companion.position().subtract(origin).horizontalDistanceSqr() > 0.0025)) {
                    first = now - start;
                }
                if (now <= start + 2 || companion.isGatheringTask() || companion.isWorking()) return;
                long bytes = THREAD.getCurrentThreadAllocatedBytes() - baseline;
                finished = true;
                watched = null;
                h.assertTrue(first > 0 && calls > 0 && bytes > 0, "Incomplete performance sample");
                var cost = nav.meter().since(before);
                var sample = new JsonObject();
                sample.addProperty("first_ticks", first);
                sample.addProperty("nodes", cost.nodes());
                sample.addProperty("search_ms", cost.ms());
                sample.addProperty("max_search_tick_ms", cost.maxTickMs());
                sample.addProperty("stall_calls", calls);
                sample.addProperty("stall_bytes", allocated);
                sample.addProperty("thread_bytes", bytes);
                sample.addProperty("bytes_per_call", (double) allocated / calls);
                sample.addProperty("stall_share_pct", 100.0 * allocated / bytes);
                sample.addProperty("us_per_call", elapsed / (1000.0 * calls));
                emit(name, sample, ticks, n);
            }
        });
    }
}
