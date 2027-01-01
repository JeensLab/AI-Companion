package dev.aicompanion.gametest;

import com.mojang.logging.LogUtils;
import dev.aicompanion.AICompanionMod;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRegistry;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import org.slf4j.Logger;

/**
 * Narrows a GameTest run from system properties, so a focused run or a shard leaves the sources alone.
 * Tests are spread by batch because a batch shares its before/after hooks; only the default batch is split per test.
 */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID)
public final class CompanionTestSelection {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DEFAULT_BATCH = "defaultBatch";
    private static final List<String> TEST_PACKAGES = List.of("dev.aicompanion.gametest.", "dev.aicompanion.entity.");
    /** The time of day every batch starts at: morning, the sun well up. */
    private static final long MORNING = 1000;

    private CompanionTestSelection() {
    }

    @SubscribeEvent
    public static void select(ServerAboutToStartEvent event) {
        if (!(event.getServer() instanceof GameTestServer server)) return;
        // The server copies the registry before any event fires, so its own list is the last place to narrow.
        List<TestFunction> tests = ObfuscationReflectionHelper.getPrivateValue(GameTestServer.class, server, "testFunctions");
        List<TestFunction> pool = pool(tests);
        List<TestFunction> selected = shard(pool, System.getProperty("aicompanion.gameTests.shard", ""));
        if (selected.isEmpty()) throw new IllegalStateException("The game test selection is empty");
        int repeat = repeat();
        List<TestFunction> run = repeat(selected, repeat);
        run = run.stream().map(CompanionTestSelection::withFixtureCleanup).toList();
        // Rebuild the list instead of retainAll: the copies are new TestFunctions the server has never seen.
        tests.clear();
        tests.addAll(run);
        cleanAfterEveryBatch(run);
        dayBeforeEveryBatch(run);
        LOGGER.info("Game test selection: pool={} selected={} pool-required={} selected-required={} repeat={}",
                pool.size(), selected.size(), required(pool), required(run), repeat);
        // Raw System.out is the path ad-hoc diagnostics take; a garbled sentinel means the log encoding is broken, not the data.
        System.out.println("ENCODING_SENTINEL \u041E\u043B\u0435\u0433");
    }

    /** Finishes the test's own fixtures as it ends, without touching the arenas of the tests still running beside it. */
    private static TestFunction withFixtureCleanup(TestFunction test) {
        return new TestFunction(test.batchName(), test.testName(), test.structureName(), test.rotation(), test.maxTicks(), test.setupTicks(),
                test.required(), test.manualOnly(), test.maxAttempts(), test.requiredSuccesses(), test.skyAccess(), helper -> {
                    helper.testInfo.addListener(new GameTestListener() {
                        @Override public void testStructureLoaded(GameTestInfo info) { }
                        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { CompanionFixtureCleanup.cleanTest(helper); }
                        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { CompanionFixtureCleanup.cleanTest(helper); }
                        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { }
                    });
                    test.function().accept(helper);
                });
    }

    // Batch order changes with the selection, so no batch may rely on what the previous one happened to leave.
    private static void cleanAfterEveryBatch(List<TestFunction> tests) {
        Map<String, Consumer<ServerLevel>> after = ObfuscationReflectionHelper.getPrivateValue(GameTestRegistry.class, null, "AFTER_BATCH_FUNCTIONS");
        for (TestFunction test : tests) after.putIfAbsent(test.batchName(), CompanionFixtureCleanup::clean);
    }

    /**
     * Every batch starts at the same morning. GameTest stops the weather and the spawning but not the clock, which ran on through a
     * whole shard: a test that leans on the light or the time of day passed or failed with how many tests ran before it (task 150: a
     * torch set down in the open at 20315). The clock still runs within a batch, for the long sessions live through their nights (the
     * ninety minutes in a cave light it at dusk). A batch that wants the night sets it in its own before-hook, which runs after this
     * one; a test that set it and then failed cannot hand it on to the next batch.
     */
    private static void dayBeforeEveryBatch(List<TestFunction> tests) {
        Map<String, Consumer<ServerLevel>> before = ObfuscationReflectionHelper.getPrivateValue(GameTestRegistry.class, null, "BEFORE_BATCH_FUNCTIONS");
        Set<String> batches = new HashSet<>();
        for (TestFunction test : tests) batches.add(test.batchName());
        Consumer<ServerLevel> morning = level -> level.setDayTime(MORNING);
        for (String batch : batches) before.merge(batch, morning, (own, day) -> day.andThen(own));
    }

    private static List<TestFunction> pool(List<TestFunction> tests) {
        Set<String> known = new HashSet<>();
        for (TestFunction test : tests) known.add(test.testName());
        Set<String> wanted = new HashSet<>(methods("aicompanion.gameTests.methods", known));
        for (String name : list("aicompanion.gameTests.classes")) wanted.addAll(methodsOf(name));
        boolean everything = list("aicompanion.gameTests.classes").isEmpty() && list("aicompanion.gameTests.methods").isEmpty();
        Set<String> skipped = methods("aicompanion.gameTests.skipMethods", known);
        List<TestFunction> pool = new ArrayList<>();
        for (TestFunction test : tests)
            if ((everything || wanted.contains(test.testName())) && !skipped.contains(test.testName())) pool.add(test);
        return pool;
    }

    private static List<TestFunction> shard(List<TestFunction> pool, String shard) {
        if (shard.isBlank()) return pool;
        String[] parts = shard.split("/");
        int index = Integer.parseInt(parts[0]);
        long[] load = new long[Integer.parseInt(parts[1])];
        Map<String, Long> weights = new TreeMap<>();
        for (TestFunction test : pool) weights.merge(unit(test), (long) test.maxTicks(), Long::sum);
        // Heaviest first into the lightest shard: every process computes the same deal from the same pool.
        List<Map.Entry<String, Long>> units = new ArrayList<>(weights.entrySet());
        units.sort(Map.Entry.<String, Long>comparingByValue().reversed());
        Set<String> mine = new HashSet<>();
        for (Map.Entry<String, Long> unit : units) {
            int lightest = 0;
            for (int i = 1; i < load.length; i++) if (load[i] < load[lightest]) lightest = i;
            load[lightest] += unit.getValue();
            if (lightest == index) mine.add(unit.getKey());
        }
        List<TestFunction> selected = new ArrayList<>();
        for (TestFunction test : pool) if (mine.contains(unit(test))) selected.add(test);
        return selected;
    }

    private static String unit(TestFunction test) {
        return test.batchName().equals(DEFAULT_BATCH) ? "test:" + test.testName() : "batch:" + test.batchName();
    }

    private static long required(List<TestFunction> tests) {
        return tests.stream().filter(TestFunction::required).count();
    }

    /** How many copies of every selected test to run: a flaky scene shows itself on the copy that fails. */
    private static int repeat() {
        String raw = System.getProperty("aicompanion.gameTests.repeat", "1").trim();
        if (raw.isEmpty()) return 1;
        try {
            int repeat = Integer.parseInt(raw);
            if (repeat < 1 || repeat > 64) throw new IllegalArgumentException("-PgameTestRepeat must be 1..64: " + raw);
            return repeat;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("-PgameTestRepeat must be a number 1..64: " + raw);
        }
    }

    private static List<TestFunction> repeat(List<TestFunction> tests, int repeat) {
        if (repeat == 1) return tests;
        List<TestFunction> copies = new ArrayList<>(tests.size() * repeat);
        // The hooks are looked up by batch name: a copy's batch takes its batch's own (a night batch sets the night).
        Map<String, Consumer<ServerLevel>> before = ObfuscationReflectionHelper.getPrivateValue(GameTestRegistry.class, null, "BEFORE_BATCH_FUNCTIONS");
        Map<String, Consumer<ServerLevel>> after = ObfuscationReflectionHelper.getPrivateValue(GameTestRegistry.class, null, "AFTER_BATCH_FUNCTIONS");
        // Each copy gets its own batch: batches run one at a time, so the copies cannot disturb each other.
        for (TestFunction test : tests)
            for (int copy = 1; copy <= repeat; copy++) {
                String batch = test.batchName() + "#" + copy;
                if (before.containsKey(test.batchName())) before.put(batch, before.get(test.batchName()));
                if (after.containsKey(test.batchName())) after.put(batch, after.get(test.batchName()));
                copies.add(new TestFunction(batch, test.testName() + "#" + copy, test.structureName(),
                        test.rotation(), test.maxTicks(), test.setupTicks(), test.required(), test.manualOnly(),
                        test.maxAttempts(), test.requiredSuccesses(), test.skyAccess(), test.function()));
            }
        return copies;
    }

    private static Set<String> methods(String property, Set<String> known) {
        Set<String> names = new HashSet<>();
        for (String name : list(property)) {
            String lower = name.toLowerCase(Locale.ROOT);
            if (!known.contains(lower)) throw new IllegalArgumentException("Unknown game test: " + name);
            names.add(lower);
        }
        return names;
    }

    private static Set<String> methodsOf(String simpleName) {
        for (String prefix : TEST_PACKAGES) {
            Class<?> type;
            try {
                type = Class.forName(prefix + simpleName, false, CompanionTestSelection.class.getClassLoader());
            } catch (ClassNotFoundException e) {
                continue;
            }
            Set<String> names = new HashSet<>();
            for (Method method : type.getDeclaredMethods())
                if (method.isAnnotationPresent(GameTest.class)) names.add(method.getName().toLowerCase(Locale.ROOT));
            if (names.isEmpty()) throw new IllegalArgumentException("No game tests in class: " + simpleName);
            return names;
        }
        throw new IllegalArgumentException("Unknown game test class: " + simpleName);
    }

    private static List<String> list(String property) {
        return Arrays.stream(System.getProperty(property, "").split(",")).map(String::trim).filter(name -> !name.isEmpty()).toList();
    }
}
