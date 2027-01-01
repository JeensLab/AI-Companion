package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionVoiceDiscardTests {
    private static final String SKIPPED_PHRASE = "Фразу, сказанную вместе с просьбой забыть всё, я пропустил. Если она нужна — повтори.";

    @GameTest(template = "empty")
    public static void theSessionChangedNoticeIsSaidOnlyInTheWorldItWasHeardIn(GameTestHelper h) {
        Object world = new Object();
        var same = CompanionVoiceDiscard.sessionChanged(world, world, null);
        h.assertTrue("text".equals(same.outcome()), "The recognised text is not reported as text: " + same.outcome());
        h.assertTrue(same.notice().isPresent() && SKIPPED_PHRASE.equals(same.notice().get().getString()),
                "The same world did not show the notice: " + same.notice());
        h.assertTrue(CompanionVoiceDiscard.sessionChanged(world, new Object(), null).notice().isEmpty(),
                "The notice was shown in another world");
        h.assertTrue(CompanionVoiceDiscard.sessionChanged(null, world, null).notice().isEmpty(),
                "The notice was shown after leaving the world");
        h.assertTrue(CompanionVoiceDiscard.sessionChanged(world, null, null).notice().isEmpty(),
                "The notice was shown with no current world");
        var error = CompanionVoiceDiscard.sessionChanged(world, world, new IllegalStateException("failed"));
        h.assertTrue("error".equals(error.outcome()), "A transcription error is not reported as an error: " + error.outcome());
        h.assertTrue(error.notice().isPresent(), "A transcription error in the same world lost the notice");
        h.succeed();
    }
}
