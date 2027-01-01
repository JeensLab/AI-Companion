package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Push-to-talk hush (#261): active voices are cut when it turns on, ready sounds are dropped while it is on. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionVoiceHushTests {
    @GameTest(template = "empty")
    public static void hushCutsOnceAndSkipsReadySounds(GameTestHelper h) {
        CompanionVoiceHush hush = new CompanionVoiceHush();
        int[] cuts = {0};
        h.assertTrue(!hush.hushed() && !hush.skipsPlayback(), "Started hushed");
        h.assertTrue(hush.set(true, () -> cuts[0]++), "Turning the hush on did not change the state");
        h.assertTrue(hush.hushed() && hush.skipsPlayback(), "A hushed companion still starts sounds");
        h.assertTrue(cuts[0] == 1, "Turning the hush on did not cut the active voice once: " + cuts[0]);
        h.assertTrue(!hush.set(true, () -> cuts[0]++), "Repeated hush changed the state on");
        h.assertTrue(cuts[0] == 1, "Repeated hush cut again: " + cuts[0]);
        h.assertTrue(hush.set(false, () -> cuts[0]++), "Turning the hush off did not change the state");
        h.assertTrue(!hush.hushed() && !hush.skipsPlayback(), "A sound is still skipped after the hush");
        h.assertTrue(cuts[0] == 1, "Turning the hush off cut a voice: " + cuts[0]);
        h.succeed();
    }
}
