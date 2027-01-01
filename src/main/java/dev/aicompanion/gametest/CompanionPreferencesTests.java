package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.PreferencesSnapshot;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A preferences snapshot is built directly for tests, grouped by domain and does not read the live config. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPreferencesTests {
    @GameTest(template = "empty")
    public static void theSnapshotCarriesInjectedValuesByGroup(GameTestHelper h) {
        var snapshot = new PreferencesSnapshot(
                new PreferencesSnapshot.Identity(
                    "Тест",
                    48,
                    false,
                    false,
                    150,
                    false,
                    false,
                    false,
                    0,
                    false,
                    0,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    15,
                    false,
                    false,
                    false,
                    false),
                new PreferencesSnapshot.Pets(
                    false,
                    true,
                    false,
                    false,
                    8),
                new PreferencesSnapshot.Build(
                    false,
                    false,
                    false,
                    false,
                    16,
                    false,
                    true),
                new PreferencesSnapshot.Voice(
                    false),
                new PreferencesSnapshot.Behavior(
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    8,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    3,
                    4));
        h.assertTrue(snapshot.identity().companionName().equals("Тест") && snapshot.identity().searchRadius() == 48
                        && !snapshot.identity().chunkLoading() && !snapshot.identity().autonomousSpeech()
                        && snapshot.identity().murmurIntervalPercent() == 150 && snapshot.identity().foeCallSeconds() == 15
                        && !snapshot.identity().longTermMemory(), "Identity values were lost: " + snapshot.identity());
        h.assertTrue(!snapshot.pets().cat() && snapshot.pets().dog() && snapshot.pets().searchRadius() == 8,
                "Pet values were lost: " + snapshot.pets());
        h.assertTrue(snapshot.build().chestRadius() == 16 && snapshot.build().penHerding() && !snapshot.build().makeGlass(),
                "Build values were lost: " + snapshot.build());
        h.assertTrue(!snapshot.voice().shortMurmurs(), "Voice values were lost: " + snapshot.voice());
        h.assertTrue(!snapshot.behavior().chopHelp() && snapshot.behavior().pickUpRadius() == 8
                        && !snapshot.behavior().sleep() && snapshot.behavior().deathRecoveryAttempts() == 3
                        && snapshot.behavior().deathRecoveryDeaths() == 4, "Behavior values were lost: " + snapshot.behavior());
        h.succeed();
    }
}
