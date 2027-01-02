package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionCampfirePlayback;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The client's music playback decisions, driven without a client. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCampfirePlaybackTests {
    /**
     * The client's restart, driven without a client: the start counter the server syncs decides what this client does with the
     * tune it names — asked for again, the recording is started over rather than left sounding; one that has played out by its
     * length is not started again while the server still names it; another tune starts, and no tune stops the sound.
     */
    @GameTest(template = "empty", batch = "campfire_defaults")
    public static void theClientStartsTheRecordingOverWhenTheStartCounterMoves(GameTestHelper h) {
        String tune = "aicompanion:guitar_folder/quiet";
        var over = CompanionCampfirePlayback.decide(tune, 4, 3, true, true, 40, 2000, "");
        h.assertTrue(over == CompanionCampfirePlayback.Action.START_OVER, "Asked for again it was not started over: " + over);
        var on = CompanionCampfirePlayback.decide(tune, 3, 3, true, true, 40, 2000, "");
        h.assertTrue(on == CompanionCampfirePlayback.Action.KEEP_SOUNDING, "The same start did not let it sound on: " + on);
        var out = CompanionCampfirePlayback.decide(tune, 3, 3, true, false, 2000, 2000, "");
        h.assertTrue(out == CompanionCampfirePlayback.Action.PLAYED_OUT, "A played-out recording was started again: " + out);
        var gone = CompanionCampfirePlayback.decide(tune, 3, 3, false, false, 0, -1, tune);
        h.assertTrue(gone == CompanionCampfirePlayback.Action.FINISHED, "A played-out recording came back: " + gone);
        var other = CompanionCampfirePlayback.decide("minecraft:music_disc.cat", 3, 3, false, false, 0, 2000, "");
        h.assertTrue(other == CompanionCampfirePlayback.Action.START, "Another tune did not start: " + other);
        var none = CompanionCampfirePlayback.decide("", -1, 3, false, false, 0, -1, "");
        h.assertTrue(none == CompanionCampfirePlayback.Action.STOP, "The sound stayed after the tune was gone: " + none);
        // A tune this client's sound engine does not know — on a server, a recording in the server's folder and not in this
        // player's — cannot start: the tune sounding goes on and nothing is claimed changed, while a known one does start.
        var unknown = CompanionCampfirePlayback.decide("aicompanion:guitar_folder/server_only", 4, 3, false, false, 0, 2000, "", false);
        h.assertTrue(unknown == CompanionCampfirePlayback.Action.KEEP_OLD, "An unknown tune stopped the old sound: " + unknown);
        var unknownFirst = CompanionCampfirePlayback.decide("aicompanion:guitar_folder/server_only", -1, -1, false, false, 0, -1, "", false);
        h.assertTrue(unknownFirst == CompanionCampfirePlayback.Action.KEEP_OLD, "An unknown tune was claimed to start: " + unknownFirst);
        var known = CompanionCampfirePlayback.decide("aicompanion:guitar_folder/server_only", 4, 3, false, false, 0, 2000, "", true);
        h.assertTrue(known == CompanionCampfirePlayback.Action.START_OVER, "A tune the engine knows was not started: " + known);
        // An id unknown here never stops the recording that is sounding on its own tune.
        var sounding = CompanionCampfirePlayback.decide(tune, 3, 3, true, true, 40, 2000, "", false);
        h.assertTrue(sounding == CompanionCampfirePlayback.Action.KEEP_SOUNDING, "The sounding recording was stopped: " + sounding);
        h.succeed();
    }

    /**
     * The game's own music is counted down by the game: a world entered and every portal stop the guitar whether it sounds or not, and
     * without a guitar the countdown runs on. Only after a tune, which held it at zero, does it get a new wait of ten to twenty minutes.
     */
    @GameTest(template = "empty")
    public static void onlyATuneSetsTheGamesMusicCountdownAnew(GameTestHelper h) {
        int min = 12000, max = 24000; // Musics.GAME
        var random = RandomSource.create(5);
        int first = CompanionCampfirePlayback.musicWait(false, 600, min, max, random);
        h.assertTrue(first == 600, "On entering the world the wait for the first track of the game became " + first + " ticks instead of the 600 the menu left");
        int left = 20000;
        for (int portal = 1; portal <= 4; portal++) left = CompanionCampfirePlayback.musicWait(false, left - 6000, min, max, random);
        h.assertTrue(left == 20000 - 4 * 6000, "After four portals in twenty minutes the game's music still has " + left + " ticks to wait");
        for (int i = 0; i < 50; i++) {
            int after = CompanionCampfirePlayback.musicWait(true, 0, min, max, random);
            h.assertTrue(after >= min && after <= max, "After the guitar the game's music comes in " + after + " ticks");
        }
        h.succeed();
    }
}
