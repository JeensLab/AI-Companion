package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;

/** The choice of the cloud voice, its positional WAV and the minimum recording length. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionVoicePcmTests {
    @GameTest(template = "empty")
    public static void elevenLabsChoiceAndVoiceWavKeepPositionalPcm(GameTestHelper h) throws Exception {
        h.assertTrue(SpeechEngine.choose(SpeechProvider.ELEVENLABS, "test-key", true, true, false) == SpeechEngine.ELEVENLABS,
                "The selected cloud voice was replaced by a local voice or Inworld");
        h.assertTrue(SpeechEngine.choose(SpeechProvider.ELEVENLABS, "", true, true, false) == SpeechEngine.WINDOWS,
                "An empty key disabled the local Windows voice");
        byte[] samples = {1, -2, 3, -4};
        var sound = VoicePcm.decode(ElevenLabsVoiceClient.voiceWav(samples));
        h.assertTrue(sound.format().getSampleRate() == 24_000 && sound.format().getChannels() == 1
                        && sound.format().getSampleSizeInBits() == 16 && Arrays.equals(sound.bytes(), samples),
                "Minecraft's WAV decoder lost the PCM format or samples");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aShortRecordingIsRejectedBeforeCredentials(GameTestHelper h) {
        // A malformed header value keeps this check offline even if the duration guard regresses.
        var shortRecording = CompanionSpeech.transcribe(new byte[3199], SpeechListener.ELEVENLABS, "\ninvalid");
        var error = shortRecording.handle((text, failure) -> failure).join();
        h.assertTrue(error != null && error.getMessage().contains("Запись слишком короткая"),
                "A recording under the ElevenLabs minimum reached credential validation");
        h.succeed();
    }
}
