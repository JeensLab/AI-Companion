/**
 * Integration GameTests for the mod.
 *
 * <p>Every class in this package registers {@code @GameTest} methods that run on a real server
 * through {@code runGameTestServer} or one of the shard tasks; {@code ./gradlew build} does not
 * run them, and {@code ./gradlew test} is NO-SOURCE while {@code src/test/java} is absent.
 *
 * <p>The TST95 budget counts these files as the integration share of the suite:
 * {@code scripts/test-budget.sh --class-share} excludes this {@code package-info.java} from the
 * file count. Thresholds live in {@code gradle.properties} ({@code gameTestPoolMin},
 * {@code gameTestClassShareMin}); they may only be raised and are multiples of 5.
 */
package dev.aicompanion.gametest;
