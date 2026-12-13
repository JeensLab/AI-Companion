/**
 * Integration GameTests for the mod.
 *
 * <p>Test classes in this package register {@code @GameTest} methods that run on a real server
 * through {@code runGameTestServer} or one of the shard tasks; helper classes (arenas, probes,
 * test selection) live here too and declare no tests. {@code ./gradlew build} does not run them,
 * and {@code ./gradlew test} is NO-SOURCE while {@code src/test/java} is absent.
 *
 * <p>The TST95 budget counts Java files that declare {@code @GameTest}, most of which live in this
 * package; {@code scripts/test-budget.sh --class-share} excludes {@code package-info.java} and
 * {@code module-info.java} from the file count. Thresholds live in {@code gradle.properties}
 * ({@code gameTestPoolMin}, {@code gameTestClassShareMin}); they may only be raised and are
 * multiples of 5.
 */
package dev.aicompanion.gametest;
