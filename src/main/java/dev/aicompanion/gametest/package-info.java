/**
 * Integration GameTests for the mod.
 *
 * <p>Test classes in this package register {@code @GameTest} methods that run on a real server
 * through {@code runGameTestServer} or one of the shard tasks; helper classes (arenas, probes,
 * test selection) live here too and declare no tests. {@code ./gradlew build} does not run them,
 * and {@code ./gradlew test} is NO-SOURCE while {@code src/test/java} is absent.
 *
 * <p>The test budget keeps the pool from shrinking: CI compares the number of required tests
 * in the shard summary with {@code gameTestPoolMin} in {@code gradle.properties}; the floor
 * may only be raised. It also checks the share of Java files declaring {@code @GameTest}
 * against {@code gameTestClassShareMin}, and can require a new test in a pull request that
 * changes production code.
 */
package dev.aicompanion.gametest;
