package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionCampfirePlayback;
import dev.aicompanion.entity.CompanionCampfire;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMusicLibrary;
import dev.aicompanion.entity.CompanionTunes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static dev.aicompanion.gametest.MusicTestKit.FIRE;
import static dev.aicompanion.gametest.MusicTestKit.deleteTree;
import static dev.aicompanion.gametest.MusicTestKit.ground;
import static dev.aicompanion.gametest.MusicTestKit.owner;
import static dev.aicompanion.gametest.MusicTestKit.spawn;
import static dev.aicompanion.gametest.MusicTestKit.tempFolder;
import static dev.aicompanion.gametest.MusicTestKit.tune;
import static dev.aicompanion.gametest.MusicTestKit.write;
import static dev.aicompanion.gametest.MusicTestKit.writeBytes;
import static dev.aicompanion.gametest.MusicTestKit.writeOgg;

/** The music library and its folder: the built-in set, scanning, the mood scale, the cache and the vanilla catalogue. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMusicLibraryTests {
    private static final String GUITAR_BATCH = "guitar_builtin";
    private static final String BUILTIN = "aicompanion:guitar_builtin/";
    /** The file names of the built-in set, without ".ogg": the number at the start is the mood. */
    private static final Map<String, Integer> SET = Map.of("150_recuerdos", 150, "300_romance", 300, "400_canon", 400,
            "450_fugue_143", 450, "500_fugue_144", 500, "700_noi", 700, "850_gavotte", 850);

    /**
     * Standard Minecraft music is for the request «из майнкрафта» only, no fallback for an empty folder: every disc is a registered
     * vanilla sound (so the client resolves it from the game's own sounds.json) and is timed like a tune, so the evening goes on to
     * the next one, and none of them is in the list the evening plays from.
     */
    @GameTest(template = "empty", batch = "campfire_library")
    public static void theVanillaDiscsAreForTheExplicitRequestOnly(GameTestHelper h) {
        var titles = new HashSet<String>();
        var ids = new HashSet<String>();
        h.assertTrue(CompanionTunes.ALL.size() >= 3, "Too few standard tunes: " + CompanionTunes.ALL.size());
        h.assertTrue(CompanionTunes.ALL.stream().anyMatch(CompanionTunes.Tune::cheerful) && CompanionTunes.ALL.stream().anyMatch(t -> !t.cheerful()),
                "Both cheerful and calm tunes are needed");
        for (var tune : CompanionTunes.ALL) {
            h.assertTrue(titles.add(tune.title()) && ids.add(tune.soundId()), "Two tunes alike: " + tune);
            var id = net.minecraft.resources.ResourceLocation.parse(tune.soundId());
            h.assertTrue("minecraft".equals(id.getNamespace()) && id.getPath().startsWith("music_disc."),
                    "Not vanilla music: " + tune.soundId());
            h.assertTrue(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.containsKey(id), "Not a registered sound: " + id);
            h.assertTrue(tune.ticks() >= 20 * 60 && tune.ticks() <= 20 * 330, "Not a tune's length: " + tune.ticks() + " ticks");
        }
        var vanilla = CompanionMusicLibrary.vanilla();
        h.assertTrue(vanilla.size() == CompanionTunes.ALL.size(), "The vanilla set is not the catalog: " + vanilla.size());
        for (var track : vanilla) {
            h.assertTrue(track.file().isEmpty() && track.soundId().startsWith("minecraft:"), "Not vanilla music: " + track);
            h.assertTrue(CompanionTunes.ALL.stream().anyMatch(t -> t.soundId().equals(track.soundId()) && t.ticks() == track.ticks()
                            && track.mood() == (t.cheerful() ? 900 : 100)),
                    "The vanilla set disagrees with the catalog: " + track);
        }
        for (var track : CompanionMusicLibrary.available())
            h.assertTrue(!track.soundId().startsWith("minecraft:"), "A disc is in the list the evening plays from: " + track);
        h.succeed();
    }

    /**
     * The player's folder is read as it is: every .ogg in it and in its subfolders is a playable recording with its own sound id, its
     * length and its title; a mood is the integer the name starts with, 0 (the saddest) to 999 (the happiest), while a plain name or a
     * longer number (a year) carries none; a broken file is skipped, and a missing folder is simply empty.
     */
    @GameTest(template = "empty")
    public static void theFolderIsReadForEveryRecordingInIt(GameTestHelper h) {
        java.nio.file.Path dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("aicompanion-guitar");
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        try {
            writeOgg(dir, "0_first.ogg", 100);
            writeOgg(dir, "150_second.ogg", 30);
            writeOgg(dir, "quiet_one.ogg", 50);
            writeOgg(dir, "1999_live.ogg", 20);
            java.nio.file.Files.createDirectories(dir.resolve("1"));
            writeOgg(dir.resolve("1"), "999_last.ogg", 40);
            write(dir, "broken.ogg", "not an ogg file at all");
            var tracks = CompanionMusicLibrary.scan(dir);
            h.assertTrue(tracks.size() == 5, "Found " + tracks.size() + " of five recordings: " + tracks);
            var byTitle = new java.util.HashMap<String, CompanionMusicLibrary.Track>();
            for (var track : tracks) byTitle.put(track.title(), track);
            h.assertTrue(byTitle.containsKey("First") && byTitle.containsKey("Second") && byTitle.containsKey("Quiet one")
                            && byTitle.containsKey("1999 live") && byTitle.containsKey("Last"),
                    "Titles: " + byTitle.keySet());
            var first = byTitle.get("First");
            var second = byTitle.get("Second");
            var quiet = byTitle.get("Quiet one");
            var year = byTitle.get("1999 live");
            var last = byTitle.get("Last");
            h.assertTrue(first.mood() == 0 && second.mood() == 150 && quiet.mood() == CompanionMusicLibrary.UNTAGGED
                            && year.mood() == CompanionMusicLibrary.UNTAGGED && last.mood() == 999,
                    "Moods: " + first.mood() + ", " + second.mood() + ", " + quiet.mood() + ", " + year.mood() + ", " + last.mood());
            h.assertTrue(first.ticks() == 2000 && second.ticks() == 600 && quiet.ticks() == 1000 && year.ticks() == 400 && last.ticks() == 800,
                    "Lengths: " + first.ticks() + ", " + second.ticks() + ", " + quiet.ticks() + ", " + year.ticks() + ", " + last.ticks());
            // A recording in a subfolder is still read: the file keeps its path inside the folder, so the pack can serve it.
            h.assertTrue("1/999_last.ogg".equals(last.file()), "The subfolder recording lost its path: " + last.file());
            var ids = new HashSet<String>();
            for (var track : tracks) {
                h.assertTrue(track.soundId().startsWith("aicompanion:guitar_folder/") && ids.add(track.soundId()),
                        "Sound id: " + track.soundId());
                // The sound id goes into a ResourceLocation on the client: it must be one the game accepts.
                var id = net.minecraft.resources.ResourceLocation.parse(track.soundId());
                h.assertTrue(id.getPath().equals(track.soundId().substring("aicompanion:".length())), "Parsed: " + id);
            }
            h.assertTrue(CompanionMusicLibrary.scan(dir.resolve("no-such-folder")).isEmpty(), "A missing folder is not empty");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        } finally {
            deleteTree(dir);
        }
        h.succeed();
    }

    /**
     * The player's folder is the game's own config folder unless a test points the library elsewhere: merely loading this class
     * used to point it at an empty temporary folder, and an evening by the fire then played vanilla music while the folder was
     * full. Nothing is reset here first — a reset would produce the very answer it checks — and the folder is compared with the
     * one the library read when this class was loaded, before any test body or batch hook could have pointed it elsewhere.
     */
    @GameTest(template = "empty", batch = "campfire_defaults")
    public static void thePlayerFolderIsTheConfigFolderUntilATestPointsElsewhere(GameTestHelper h) {
        var expected = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve(CompanionMusicLibrary.FOLDER);
        h.assertTrue(FOLDER_WHEN_LOADED.equals(expected), "Loading this test class pointed the library at " + FOLDER_WHEN_LOADED);
        h.assertTrue(expected.equals(CompanionMusicLibrary.folder()), "The folder is not the player's: " + CompanionMusicLibrary.folder());
        h.succeed();
    }

    /**
     * A tiny file is skipped, not thrown on: a recording cut short after the identification header (191 bytes here, the marker at its
     * very end) has no sample rate inside the file, and the scan used to fail on it with an IndexOutOfBoundsException, which broke the
     * whole folder and the resource pack built from it. The good recording next to it is still found.
     */
    @GameTest(template = "empty")
    public static void aTinyFileIsSkippedAndTheScanDoesNotThrow(GameTestHelper h) {
        java.nio.file.Path dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("aicompanion-tiny");
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        try {
            // The identification header starts at 180: only eleven bytes are left for the marker and nothing for the sample rate.
            byte[] cut = new byte[191];
            System.arraycopy(new byte[]{1, 'v', 'o', 'r', 'b', 'i', 's'}, 0, cut, 180, 7);
            writeBytes(dir, "tiny.ogg", cut);
            writeBytes(dir, "empty.ogg", new byte[0]);
            writeBytes(dir, "short.ogg", new byte[63]);
            writeOgg(dir, "good.ogg", 16);
            var tracks = CompanionMusicLibrary.scan(dir);
            h.assertTrue(tracks.size() == 1 && tracks.getFirst().ticks() == 320,
                    "The good recording was lost or a tiny one was taken: " + tracks);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        } finally {
            deleteTree(dir);
        }
        h.succeed();
    }

    /**
     * The mood scale the owner set (0 the saddest, 999 the happiest) and the requests along it: «самую грустную» takes the lowest,
     * «самую весёлую» the highest, «повеселее» the nearest strictly higher, «погрустнее» the nearest strictly lower, two «повеселее»
     * requests move strictly up, and a change request never returns the recording that is playing. At the ends of the scale a
     * direction request has no step left: it keeps the recording playing (no wrap to the other end) and says so. One recording in the
     * folder means no change at all; an untagged folder is answered honestly, still with another recording when there is one.
     */
    @GameTest(template = "empty", batch = "campfire_library")
    public static void aTaggedRecordingIsPickedForTheMoodOrHeSaysThereIsNone(GameTestHelper h) {
        var random = net.minecraft.util.RandomSource.create(7);
        var zero = new CompanionMusicLibrary.Track("0_aerie.ogg", "aicompanion:guitar_folder/0_aerie", "Aerie", 400, 0);
        var low = new CompanionMusicLibrary.Track("150_blue-blood.ogg", "aicompanion:guitar_folder/150_blue-blood", "Blue blood", 400, 150);
        var middle = new CompanionMusicLibrary.Track("400_dolphin.ogg", "aicompanion:guitar_folder/400_dolphin", "Dolphin", 400, 400);
        var high = new CompanionMusicLibrary.Track("850_gavotte.ogg", "aicompanion:guitar_folder/850_gavotte", "Gavotte", 400, 850);
        var top = new CompanionMusicLibrary.Track("999_water-dripping.ogg", "aicompanion:guitar_folder/999_water-dripping", "Water dripping", 400, 999);
        var all = java.util.List.of(zero, low, middle, high, top);
        for (int i = 0; i < 20; i++) {
            var pick = CompanionMusicLibrary.pick(all, "saddest", "", random);
            h.assertTrue(pick.track() == zero && pick.moodMatched(), "«Самую грустную» was not the 0 one: " + pick.track().title());
            pick = CompanionMusicLibrary.pick(all, "happiest", "", random);
            h.assertTrue(pick.track() == top && pick.moodMatched(), "«Самую весёлую» was not the 999 one: " + pick.track().title());
            pick = CompanionMusicLibrary.pick(all, "happier", middle.soundId(), random);
            h.assertTrue(pick.track() == high, "«Повеселее» from 400 was not 850: " + pick.track().title());
            pick = CompanionMusicLibrary.pick(all, "sadder", middle.soundId(), random);
            h.assertTrue(pick.track() == low, "«Погрустнее» from 400 was not 150: " + pick.track().title());
            pick = CompanionMusicLibrary.pick(all, "next", middle.soundId(), random);
            h.assertTrue(pick.track() != middle, "«Другую» played the same tune: " + pick.track().title());
            pick = CompanionMusicLibrary.pick(all, "", low.soundId(), random);
            h.assertTrue(pick.track() != low, "No request repeated the tune: " + pick.track().title());
        }
        // A request while he plays moves along the scale and never returns the recording playing.
        for (int i = 0; i < 20; i++) {
            var changed = CompanionMusicLibrary.change(all, "saddest", middle.soundId(), random);
            h.assertTrue(changed != null && changed.track() == zero, "«Самую грустную» did not take the 0 one: " + changed);
            changed = CompanionMusicLibrary.change(all, "happiest", middle.soundId(), random);
            h.assertTrue(changed != null && changed.track() == top, "«Самую весёлую» did not take the 999 one: " + changed);
            changed = CompanionMusicLibrary.change(all, "happier", middle.soundId(), random);
            h.assertTrue(changed != null && changed.track() == high, "«Повеселее» did not take 850: " + changed);
            changed = CompanionMusicLibrary.change(all, "sadder", middle.soundId(), random);
            h.assertTrue(changed != null && changed.track() == low, "«Погрустнее» did not take 150: " + changed);
            changed = CompanionMusicLibrary.change(all, "next", middle.soundId(), random);
            h.assertTrue(changed != null && changed.track() != middle, "«Другую» played the same tune: " + changed);
        }
        // At the end of the scale nothing is strictly beyond the recording playing: it keeps playing, and the request says so
        // instead of wrapping to the opposite end («погрустнее» on the 0 one used to jump to the 999 one).
        for (int i = 0; i < 20; i++) {
            h.assertTrue(CompanionMusicLibrary.change(all, "happier", top.soundId(), random) == null,
                    "«Повеселее» on the happiest recording still changed it");
            h.assertTrue(CompanionMusicLibrary.change(all, "sadder", zero.soundId(), random) == null,
                    "«Погрустнее» on the saddest recording still changed it");
        }
        h.assertTrue(CompanionMusicLibrary.atEndOfScale(all, "happier", top.soundId())
                        && CompanionMusicLibrary.atEndOfScale(all, "sadder", zero.soundId()),
                "The end of the scale was not seen where it is");
        h.assertTrue(!CompanionMusicLibrary.atEndOfScale(all, "happier", middle.soundId())
                        && !CompanionMusicLibrary.atEndOfScale(all, "sadder", middle.soundId())
                        && !CompanionMusicLibrary.atEndOfScale(all, "next", top.soundId())
                        && !CompanionMusicLibrary.atEndOfScale(all, "happier", "aicompanion:guitar_folder/nothing"),
                "A step that the scale can make was called its end");
        // «Самую грустную» and «самую весёлую» still pick the extreme itself, even from the other end of the scale.
        h.assertTrue(CompanionMusicLibrary.change(all, "saddest", top.soundId(), random).track() == zero,
                "«Самую грустную» from the top did not take the 0 one");
        h.assertTrue(CompanionMusicLibrary.change(all, "happiest", zero.soundId(), random).track() == top,
                "«Самую весёлую» from the bottom did not take the 999 one");
        // Two consecutive «повеселее» requests move strictly up each time.
        var first = CompanionMusicLibrary.change(all, "happier", middle.soundId(), random);
        h.assertTrue(first != null && first.track() == high, "The first «повеселее» did not move up: " + first);
        var second = CompanionMusicLibrary.change(all, "happier", first.track().soundId(), random);
        h.assertTrue(second != null && second.track() == top && second.track().mood() > first.track().mood(),
                "The second «повеселее» did not move strictly up: " + second);
        // One recording in the folder: no change request has anything else to play.
        var one = java.util.List.of(middle);
        h.assertTrue(CompanionMusicLibrary.change(one, "next", middle.soundId(), random) == null, "One recording was promised as another");
        h.assertTrue(CompanionMusicLibrary.change(one, "saddest", middle.soundId(), random) == null, "One recording was promised the saddest");
        h.assertTrue(CompanionMusicLibrary.change(one, "happier", middle.soundId(), random) == null, "One recording was promised as happier");
        var plain = new CompanionMusicLibrary.Track("plain.ogg", "aicompanion:guitar_folder/plain", "Plain", 400, CompanionMusicLibrary.UNTAGGED);
        var other = new CompanionMusicLibrary.Track("other.ogg", "aicompanion:guitar_folder/other", "Other", 400, CompanionMusicLibrary.UNTAGGED);
        var untagged = java.util.List.of(plain, other);
        var honest = CompanionMusicLibrary.pick(untagged, "saddest", "", random);
        h.assertTrue(!honest.moodMatched(), "An untagged saddest pick was not honest");
        h.assertTrue(!CompanionMusicLibrary.hasMood(untagged, "saddest") && !CompanionMusicLibrary.hasMood(untagged, "happiest"),
                "An untagged set claims a mood");
        h.assertTrue(CompanionMusicLibrary.hasMood(all, "saddest") && CompanionMusicLibrary.hasMood(all, "happiest")
                        && CompanionMusicLibrary.hasMood(all, "sadder") && CompanionMusicLibrary.hasMood(all, "happier"),
                "Tagged moods not seen");
        // The standard Minecraft music of the «из майнкрафта» request sits at the ends of the same scale.
        var bundled = CompanionMusicLibrary.vanilla();
        var saddestVanilla = CompanionMusicLibrary.pick(bundled, "saddest", "", random);
        var happiestVanilla = CompanionMusicLibrary.pick(bundled, "happiest", "", random);
        h.assertTrue(saddestVanilla.track().mood() == 100 && saddestVanilla.moodMatched()
                        && happiestVanilla.track().mood() == 900 && happiestVanilla.moodMatched(),
                "The standard music has no tune of a kind: " + saddestVanilla + ", " + happiestVanilla);
        // This batch reads an empty folder: the evening plays from the seven built-in recordings alone, no disc among them.
        h.assertTrue(CompanionMusicLibrary.available().size() == 7 && CompanionMusicLibrary.available().stream()
                        .allMatch(t -> t.soundId().startsWith("aicompanion:guitar_builtin/")),
                "An empty folder is not the seven built-in recordings: " + CompanionMusicLibrary.available());
        h.succeed();
    }

    /**
     * The standard music of the «из майнкрафта» request answers the mood scale too: a disc at the cheerful end for «повеселее», one at
     * the sad end for «погрустнее», always a different one than the disc playing — and the one disc of that end that is playing now is
     * started over rather than replaced by a disc of the wrong end. With nothing else to play the change says so instead.
     */
    @GameTest(template = "empty", batch = "campfire_library")
    public static void theVanillaDiscsChangeWithTheMood(GameTestHelper h) {
        var random = net.minecraft.util.RandomSource.create(11);
        var discs = CompanionMusicLibrary.vanilla();
        var playing = "minecraft:music_disc.cat";
        for (int i = 0; i < 20; i++) {
            var cheerful = CompanionMusicLibrary.pick(discs, "happier", playing, random);
            h.assertTrue(cheerful.moodMatched() && cheerful.track().mood() >= 500
                            && !cheerful.track().soundId().equals(playing),
                    "«Повеселее» did not change the disc: " + cheerful.track());
            var calm = CompanionMusicLibrary.pick(discs, "sadder", cheerful.track().soundId(), random);
            h.assertTrue(calm.moodMatched() && calm.track().mood() < 500
                            && !calm.track().soundId().equals(cheerful.track().soundId()),
                    "«Погрустнее» did not change the disc: " + calm.track());
        }
        var onlyCheerful = java.util.List.of(discs.stream().filter(t -> t.mood() >= 500).findFirst().orElseThrow());
        var again = CompanionMusicLibrary.pick(onlyCheerful, "happiest", onlyCheerful.getFirst().soundId(), random);
        h.assertTrue(again.moodMatched() && again.track().soundId().equals(onlyCheerful.getFirst().soundId()),
                "The only cheerful disc was not started over: " + again.track());
        var onlyCalm = java.util.List.of(discs.stream().filter(t -> t.mood() < 500).findFirst().orElseThrow());
        var honest = CompanionMusicLibrary.pick(onlyCalm, "happiest", "", random);
        h.assertTrue(honest.moodMatched() && honest.track().mood() == onlyCalm.getFirst().mood(),
                "The only disc was not the happiest of its folder: " + honest.track());
        // A request while he plays changes the disc only to a really different one; with nothing else it says so instead.
        for (int i = 0; i < 20; i++) {
            var changed = CompanionMusicLibrary.change(discs, "saddest", playing, random);
            h.assertTrue(changed != null && changed.track().mood() < 500
                            && !changed.track().soundId().equals(playing),
                    "«Погрустнее» did not change the disc: " + changed);
            var vanilla = CompanionMusicLibrary.change(discs, "vanilla", "minecraft:music_disc.cat", random);
            h.assertTrue(vanilla != null && vanilla.track().soundId().startsWith("minecraft:music_disc.")
                            && !vanilla.track().soundId().equals("minecraft:music_disc.cat"),
                    "«Из майнкрафта» did not change the disc: " + vanilla);
        }
        h.assertTrue(CompanionMusicLibrary.change(onlyCheerful, "happiest", onlyCheerful.getFirst().soundId(), random) == null,
                "The only cheerful disc was promised as another one");
        h.assertTrue(CompanionMusicLibrary.change(onlyCalm, "happiest", onlyCalm.getFirst().soundId(), random) == null,
                "The only calm disc was promised as another one");
        h.succeed();
    }

    /**
     * The player's folder is what the evening plays: two recordings there and «сыграй» plays one of them, not a vanilla disc; asked
     * «повеселее» and then «погрустнее» while he plays, the tune moves along the mood scale to the nearest recording that way and
     * starts over, and the answer names the recording that really started, by its number and its file name. The recording asked for
     * again is the one the client restarts (the start counter moves).
     */
    @GameTest(template = "empty", batch = "campfire_folder", timeoutTicks = 900)
    public static void aMoodRequestPlaysAFolderRecordingOfThatKind(GameTestHelper h) {
        ground(h);
        java.nio.file.Path dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("aicompanion-folder-evening");
            writeOgg(dir, "0_quiet.ogg", 100);
            writeOgg(dir, "800_lively.ogg", 100);
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        CompanionMusicLibrary.readFrom(dir);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "saddest", 1).success(), "Not taken");
        int[] stage = {0};
        String[] quietTitle = {null};
        h.onEachTick(() -> {
            if (stage[0] == 0 && c.campfirePose() == CompanionCampfire.PLAYING && c.campfire().playedTicks() > 20) {
                var quiet = tune(c);
                h.assertTrue(quiet.soundId().startsWith("aicompanion:guitar_folder/"), "Not the folder's recording: " + quiet);
                h.assertTrue(quiet.mood() == 0, "Asked for the saddest one, got «" + quiet.title() + "» (" + quiet.mood() + ")");
                quietTitle[0] = quiet.title();
                int starts = c.campfireTuneStart();
                var again = CompanionEvents.executeAction(player, "campfire_song", "happier", 1);
                h.assertTrue(again.success() && "Играю 800 Lively.".equals(again.message()), "Answer: " + again.message());
                var lively = tune(c);
                h.assertTrue(lively.mood() == 800 && !lively.title().equals(quietTitle[0]),
                        "Not the nearest higher recording at once: «" + lively.title() + "» (" + lively.mood() + ")");
                h.assertTrue(c.campfireTuneStart() == starts + 1 && c.campfire().playedTicks() <= 2,
                        "Not started over: start " + c.campfireTuneStart() + ", played " + c.campfire().playedTicks());
                stage[0] = 1;
            } else if (stage[0] == 1 && c.campfire().playedTicks() > 20) {
                int starts = c.campfireTuneStart();
                var again = CompanionEvents.executeAction(player, "campfire_song", "sadder", 1);
                h.assertTrue(again.success() && "Играю 0 Quiet.".equals(again.message()), "Answer: " + again.message());
                var quiet = tune(c);
                h.assertTrue(quiet.mood() == 0 && quiet.title().equals(quietTitle[0]),
                        "Not back to the saddest recording at once: «" + quiet.title() + "»");
                h.assertTrue(c.campfireTuneStart() == starts + 1 && c.campfire().playedTicks() <= 2,
                        "Not started over: start " + c.campfireTuneStart() + ", played " + c.campfire().playedTicks());
                h.assertTrue(c.campfirePose() == CompanionCampfire.PLAYING, "Stopped instead of playing on");
                stage[0] = 2;
            }
        });
        h.succeedWhen(() -> h.assertTrue(stage[0] == 2,
                "Never asked again: pose " + c.campfirePose() + ", tune «" + c.campfire().tuneTitle() + "»"));
    }

    /**
     * One recording in the folder, and he plays it: asked to move up, down, or simply for another one, there is nothing else to
     * change to — the recording goes on playing (it is not started over), and each answer says plainly that there are no other songs.
     */
    @GameTest(template = "empty", batch = "campfire_alone", timeoutTicks = 1200)
    public static void theOnlyRecordingGoesOnAndTheAnswerSaysThereAreNoOthers(GameTestHelper h) {
        ground(h);
        java.nio.file.Path dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("aicompanion-alone");
            writeOgg(dir, "800_lively.ogg", 100);
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        CompanionMusicLibrary.readFrom(dir);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "happiest", 1).success(), "Not taken");
        int[] stage = {0};
        String[] title = {null};
        int[] start = {0};
        h.onEachTick(() -> {
            if (stage[0] == 0 && c.campfirePose() == CompanionCampfire.PLAYING && c.campfire().playedTicks() > 20) {
                title[0] = c.campfire().tuneTitle();
                start[0] = c.campfireTuneStart();
                int played = c.campfire().playedTicks();
                var again = CompanionEvents.executeAction(player, "campfire_song", "happier", 1);
                h.assertTrue(again.success() && "Других песен не знаю.".equals(again.message()), "Answer: " + again.message());
                h.assertTrue(c.campfire().tuneTitle().equals(title[0]) && c.campfireTuneStart() == start[0]
                                && c.campfire().playedTicks() >= played && c.campfirePose() == CompanionCampfire.PLAYING,
                        "The only recording was restarted or stopped: «" + c.campfire().tuneTitle() + "», start "
                                + c.campfireTuneStart() + ", played " + c.campfire().playedTicks());
                stage[0] = 1;
            } else if (stage[0] == 1 && c.campfire().playedTicks() > 40) {
                int played = c.campfire().playedTicks();
                var again = CompanionEvents.executeAction(player, "campfire_song", "sadder", 1);
                h.assertTrue(again.success() && "Других песен не знаю.".equals(again.message()), "Answer: " + again.message());
                h.assertTrue(c.campfire().tuneTitle().equals(title[0]) && c.campfireTuneStart() == start[0]
                                && c.campfire().playedTicks() >= played,
                        "Not the only recording still playing: «" + c.campfire().tuneTitle() + "»");
                stage[0] = 2;
            } else if (stage[0] == 2 && c.campfire().playedTicks() > 60) {
                var again = CompanionEvents.executeAction(player, "campfire_song", "next", 1);
                h.assertTrue(again.success() && "Других песен не знаю.".equals(again.message()), "Answer: " + again.message());
                h.assertTrue(c.campfire().tuneTitle().equals(title[0]) && c.campfireTuneStart() == start[0],
                        "Not the only recording still playing: «" + c.campfire().tuneTitle() + "»");
                stage[0] = 3;
            }
        });
        h.succeedWhen(() -> h.assertTrue(stage[0] == 3,
                "Never asked again: pose " + c.campfirePose() + ", tune «" + c.campfire().tuneTitle() + "»"));
    }

    /**
     * «Погрустнее» while the saddest recording (mood 0) plays: the scale has no step below it, so the recording goes on — not
     * restarted, not swapped for the happiest one — and the answer is short and plain: «Грустнее некуда.». The evening goes on.
     */
    @GameTest(template = "empty", batch = "campfire_bottom", timeoutTicks = 900)
    public static void sadderOnTheSaddestRecordingKeepsItAndSaysSo(GameTestHelper h) {
        ground(h);
        java.nio.file.Path dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("aicompanion-bottom");
            writeOgg(dir, "0_quiet.ogg", 100);
            writeOgg(dir, "800_lively.ogg", 100);
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        CompanionMusicLibrary.readFrom(dir);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "saddest", 1).success(), "Not taken");
        int[] stage = {0};
        String[] title = {null};
        int[] start = {0};
        h.onEachTick(() -> {
            if (stage[0] != 0 || c.campfirePose() != CompanionCampfire.PLAYING || c.campfire().playedTicks() <= 20) return;
            var quiet = tune(c);
            h.assertTrue(quiet.mood() == 0, "Asked for the saddest one, got «" + quiet.title() + "» (" + quiet.mood() + ")");
            title[0] = c.campfire().tuneTitle();
            start[0] = c.campfireTuneStart();
            int played = c.campfire().playedTicks();
            var again = CompanionEvents.executeAction(player, "campfire_song", "sadder", 1);
            h.assertTrue(again.success() && "Грустнее некуда.".equals(again.message()), "Answer: " + again.message());
            h.assertTrue(c.campfire().active() && c.campfirePose() == CompanionCampfire.PLAYING,
                    "The evening ended at the bottom of the scale: pose " + c.campfirePose() + ", ended " + c.campfire().ended());
            h.assertTrue(c.campfire().tuneTitle().equals(title[0]) && c.campfireTuneStart() == start[0]
                            && c.campfire().playedTicks() >= played && tune(c).mood() == 0,
                    "The saddest recording was restarted or swapped: «" + c.campfire().tuneTitle() + "», start "
                            + c.campfireTuneStart() + ", played " + c.campfire().playedTicks());
            stage[0] = 1;
        });
        h.succeedWhen(() -> h.assertTrue(stage[0] == 1,
                "Never asked «погрустнее»: pose " + c.campfirePose() + ", tune «" + c.campfire().tuneTitle() + "»"));
    }

    /**
     * «Повеселее» while the happiest recording (mood 800, the highest in this folder) plays: nothing is strictly higher, so it goes
     * on — not restarted, not swapped for the saddest one — and the answer is «Веселее некуда.». The evening goes on.
     */
    @GameTest(template = "empty", batch = "campfire_top", timeoutTicks = 900)
    public static void happierOnTheHappiestRecordingKeepsItAndSaysSo(GameTestHelper h) {
        ground(h);
        java.nio.file.Path dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("aicompanion-top");
            writeOgg(dir, "0_quiet.ogg", 100);
            writeOgg(dir, "800_lively.ogg", 100);
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        CompanionMusicLibrary.readFrom(dir);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "happiest", 1).success(), "Not taken");
        int[] stage = {0};
        String[] title = {null};
        int[] start = {0};
        h.onEachTick(() -> {
            if (stage[0] != 0 || c.campfirePose() != CompanionCampfire.PLAYING || c.campfire().playedTicks() <= 20) return;
            var lively = tune(c);
            h.assertTrue(lively.mood() == 800, "Asked for the happiest one, got «" + lively.title() + "» (" + lively.mood() + ")");
            title[0] = c.campfire().tuneTitle();
            start[0] = c.campfireTuneStart();
            int played = c.campfire().playedTicks();
            var again = CompanionEvents.executeAction(player, "campfire_song", "happier", 1);
            h.assertTrue(again.success() && "Веселее некуда.".equals(again.message()), "Answer: " + again.message());
            h.assertTrue(c.campfire().active() && c.campfirePose() == CompanionCampfire.PLAYING,
                    "The evening ended at the top of the scale: pose " + c.campfirePose() + ", ended " + c.campfire().ended());
            h.assertTrue(c.campfire().tuneTitle().equals(title[0]) && c.campfireTuneStart() == start[0]
                            && c.campfire().playedTicks() >= played && tune(c).mood() == 800,
                    "The happiest recording was restarted or swapped: «" + c.campfire().tuneTitle() + "», start "
                            + c.campfireTuneStart() + ", played " + c.campfire().playedTicks());
            stage[0] = 1;
        });
        h.succeedWhen(() -> h.assertTrue(stage[0] == 1,
                "Never asked «повеселее»: pose " + c.campfirePose() + ", tune «" + c.campfire().tuneTitle() + "»"));
    }

    /**
     * A request while he plays takes the nearest recording in the asked direction, never the one playing, and the answer names it:
     * «погрустнее» from the 800 one takes the 700 one, and «другую» then takes the 800 one back. Nothing is restarted and called a
     * change; the id and the start counter move on the first request.
     */
    @GameTest(template = "empty", batch = "campfire_nokind", timeoutTicks = 900)
    public static void theAnswerTellsNoSuchKindFromNoOtherSong(GameTestHelper h) {
        ground(h);
        java.nio.file.Path dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("aicompanion-nokind");
            writeOgg(dir, "700_happy.ogg", 100);
            writeOgg(dir, "800_lively.ogg", 100);
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        CompanionMusicLibrary.readFrom(dir);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "happiest", 1).success(), "Not taken");
        int[] stage = {0};
        String[] playing = {null};
        int[] start = {0};
        h.onEachTick(() -> {
            if (stage[0] == 0 && c.campfirePose() == CompanionCampfire.PLAYING && c.campfire().playedTicks() > 20) {
                playing[0] = c.campfire().tuneTitle();
                start[0] = c.campfireTuneStart();
                // The 700 recording is the nearest one lower than the 800 playing: «погрустнее» takes it, and says so by name.
                var again = CompanionEvents.executeAction(player, "campfire_song", "sadder", 1);
                h.assertTrue(again.success() && "Играю 700 Happy.".equals(again.message()), "Answer: " + again.message());
                h.assertTrue(!c.campfire().tuneTitle().equals(playing[0]) && tune(c).mood() == 700
                                && c.campfireTuneStart() == start[0] + 1,
                        "«Погрустнее» did not change to 700: «" + c.campfire().tuneTitle() + "», start " + c.campfireTuneStart());
                playing[0] = c.campfire().tuneTitle();
                start[0] = c.campfireTuneStart();
                stage[0] = 1;
            } else if (stage[0] == 1 && c.campfire().playedTicks() > 30) {
                // «Другую» takes the other recording back.
                var again = CompanionEvents.executeAction(player, "campfire_song", "next", 1);
                h.assertTrue(again.success() && "Играю 800 Lively.".equals(again.message()), "Answer: " + again.message());
                h.assertTrue(!c.campfire().tuneTitle().equals(playing[0]) && tune(c).mood() == 800
                                && c.campfireTuneStart() == start[0] + 1,
                        "«Другую» did not change the recording: «" + c.campfire().tuneTitle() + "»");
                stage[0] = 2;
            }
        });
        h.succeedWhen(() -> h.assertTrue(stage[0] == 2,
                "Never asked twice: pose " + c.campfirePose() + ", tune «" + c.campfire().tuneTitle() + "»"));
    }

    /**
     * Asked for another tune while he plays, with another recording in the folder, he really switches: the sound id the server
     * syncs changes (not only the start counter), the new recording starts from its beginning, and the answer names the recording
     * that started. A mood request moves along the scale; «из майнкрафта» plays standard Minecraft music even while the folder is full.
     */
    @GameTest(template = "empty", batch = "campfire_switch", timeoutTicks = 1200)
    public static void aRequestReallyChangesTheRecordingAndVanillaIgnoresTheFolder(GameTestHelper h) {
        ground(h);
        java.nio.file.Path dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("aicompanion-switch");
            writeOgg(dir, "0_quiet.ogg", 100);
            writeOgg(dir, "150_sad.ogg", 100);
            writeOgg(dir, "800_lively.ogg", 100);
            writeOgg(dir, "700_happy.ogg", 100);
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        CompanionMusicLibrary.readFrom(dir);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "saddest", 1).success(), "Not taken");
        int[] stage = {0};
        String[] playing = {null};
        h.onEachTick(() -> {
            if (stage[0] == 0 && c.campfirePose() == CompanionCampfire.PLAYING && c.campfire().playedTicks() > 20) {
                playing[0] = tune(c).soundId();
                int mood = tune(c).mood();
                int starts = c.campfireTuneStart();
                var again = CompanionEvents.executeAction(player, "campfire_song", "happier", 1);
                h.assertTrue(again.success() && again.message().startsWith("Играю "), "Answer: " + again.message());
                h.assertTrue(tune(c).mood() > mood && !tune(c).soundId().equals(playing[0]),
                        "Not a recording strictly higher at once: «" + c.campfire().tuneTitle() + "» (" + tune(c).mood() + ")");
                h.assertTrue(again.message().contains(CompanionMusicLibrary.label(tune(c))),
                        "The answer does not name the recording that started: " + again.message());
                h.assertTrue(c.campfireTuneStart() == starts + 1 && c.campfire().playedTicks() <= 2,
                        "The new recording was not started from its beginning: start " + c.campfireTuneStart() + ", played " + c.campfire().playedTicks());
                stage[0] = 1;
            } else if (stage[0] == 1 && c.campfire().playedTicks() > 20) {
                playing[0] = tune(c).soundId();
                var again = CompanionEvents.executeAction(player, "campfire_song", "next", 1);
                h.assertTrue(again.success() && again.message().startsWith("Играю "), "Answer: " + again.message());
                h.assertTrue(!tune(c).soundId().equals(playing[0]), "The recording did not change: " + tune(c).soundId());
                h.assertTrue(again.message().contains(CompanionMusicLibrary.label(tune(c))),
                        "The answer does not name the recording that started: " + again.message());
                stage[0] = 2;
            } else if (stage[0] == 2 && c.campfire().playedTicks() > 20) {
                playing[0] = tune(c).soundId();
                int starts = c.campfireTuneStart();
                var again = CompanionEvents.executeAction(player, "campfire_song", "vanilla", 1);
                h.assertTrue(again.success() && "Сыграю из майнкрафта.".equals(again.message()), "Answer: " + again.message());
                h.assertTrue(tune(c).soundId().startsWith("minecraft:music_disc.") && !tune(c).soundId().equals(playing[0])
                                && c.campfireTuneStart() == starts + 1,
                        "«Из майнкрафта» did not play vanilla music: " + tune(c).soundId());
                stage[0] = 3;
            } else if (stage[0] == 3 && c.campfire().playedTicks() > 20) {
                var again = CompanionEvents.executeAction(player, "campfire_song", "saddest", 1);
                h.assertTrue(again.success() && "Самая грустная — 0 Quiet.".equals(again.message()), "Answer: " + again.message());
                h.assertTrue(tune(c).mood() == 0 && tune(c).soundId().startsWith("aicompanion:guitar_folder/"),
                        "Not back to the folder's saddest recording: «" + c.campfire().tuneTitle() + "»");
                stage[0] = 4;
            }
        });
        h.succeedWhen(() -> h.assertTrue(stage[0] == 4,
                "Never asked again: pose " + c.campfirePose() + ", tune «" + c.campfire().tuneTitle() + "»"));
    }

    /**
     * A recording put into the folder while the evening goes on is picked up by the next request: the folder is read afresh, so
     * «другую» switches to the file just added, without a reload and without the player pressing F3+T.
     */
    @GameTest(template = "empty", batch = "campfire_added", timeoutTicks = 1200)
    public static void aRequestPicksUpARecordingAddedToTheFolder(GameTestHelper h) {
        ground(h);
        java.nio.file.Path dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("aicompanion-added");
            writeOgg(dir, "0_quiet.ogg", 100);
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        CompanionMusicLibrary.readFrom(dir);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "saddest", 1).success(), "Not taken");
        int[] stage = {0};
        String[] playing = {null};
        h.onEachTick(() -> {
            if (stage[0] == 0 && c.campfirePose() == CompanionCampfire.PLAYING && c.campfire().playedTicks() > 20) {
                playing[0] = tune(c).soundId();
                try {
                    writeOgg(dir, "800_added.ogg", 100);
                } catch (java.io.IOException e) { throw new IllegalStateException(e); }
                int starts = c.campfireTuneStart();
                var again = CompanionEvents.executeAction(player, "campfire_song", "next", 1);
                h.assertTrue(again.success() && "Играю 800 Added.".equals(again.message()), "Answer: " + again.message());
                h.assertTrue("Added".equals(c.campfire().tuneTitle()) && !tune(c).soundId().equals(playing[0])
                                && c.campfireTuneStart() == starts + 1,
                        "The recording added to the folder was not picked up: «" + c.campfire().tuneTitle() + "», start " + c.campfireTuneStart());
                stage[0] = 1;
            }
        });
        h.succeedWhen(() -> h.assertTrue(stage[0] == 1,
                "Never asked again: pose " + c.campfirePose() + ", tune «" + c.campfire().tuneTitle() + "»"));
    }

    /**
     * The first «повеселее» request is authoritative: the synced tune and its start counter move to the picked recording at once, and
     * the automatic rotation does not replace that pick on the following ticks — it only takes over when the recording has played
     * out. The client decision for the new id is START_OVER, so the sound restarts with the picked file. Further requests move
     * strictly up the scale each time.
     */
    @GameTest(template = "empty", batch = "campfire_mood", timeoutTicks = 1200)
    public static void aRequestMovesTheTuneAtOnceAndTheRotationDoesNotReplaceIt(GameTestHelper h) {
        ground(h);
        java.nio.file.Path dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("aicompanion-mood");
            writeOgg(dir, "0_quiet.ogg", 100);
            writeOgg(dir, "150_low.ogg", 100);
            writeOgg(dir, "400_mid.ogg", 100);
            writeOgg(dir, "850_high.ogg", 100);
            writeOgg(dir, "999_top.ogg", 100);
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        CompanionMusicLibrary.readFrom(dir);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "saddest", 1).success(), "Not taken");
        int[] stage = {0};
        String[] picked = {null};
        int[] pickedStart = {0};
        long[] guardUntil = {0};
        h.onEachTick(() -> {
            if (stage[0] == 0 && c.campfirePose() == CompanionCampfire.PLAYING && c.campfire().playedTicks() > 20) {
                var zero = tune(c);
                h.assertTrue(zero.mood() == 0, "The evening did not start at 0: " + zero);
                int starts = c.campfireTuneStart();
                var again = CompanionEvents.executeAction(player, "campfire_song", "happier", 1);
                h.assertTrue(again.success() && "Играю 150 Low.".equals(again.message()), "Answer: " + again.message());
                var low = tune(c);
                h.assertTrue(low.mood() == 150 && !low.soundId().equals(zero.soundId()) && c.campfireTuneStart() == starts + 1
                                && c.campfire().playedTicks() <= 2,
                        "The first «повеселее» did not switch at once: «" + low.title() + "», start " + c.campfireTuneStart());
                // The client sees the new id and a moved counter: it starts the picked recording over.
                h.assertTrue(CompanionCampfirePlayback.decide(low.soundId(), c.campfireTuneStart(), starts, false, false, 0,
                                low.ticks(), "", true) == CompanionCampfirePlayback.Action.START_OVER,
                        "The client did not start the picked id over");
                h.assertTrue(CompanionCampfirePlayback.decide(low.soundId(), c.campfireTuneStart(), c.campfireTuneStart(), true, true, 0,
                                low.ticks(), "", true) == CompanionCampfirePlayback.Action.KEEP_SOUNDING,
                        "The client did not keep the picked id sounding");
                picked[0] = low.soundId();
                pickedStart[0] = c.campfireTuneStart();
                guardUntil[0] = h.getTick() + 2;
                stage[0] = 1;
            } else if (stage[0] == 1) {
                // The automatic rotation must not replace the request's pick on the next ticks.
                h.assertTrue(c.campfireTune().equals(picked[0]) && c.campfireTuneStart() == pickedStart[0],
                        "The rotation replaced the request's pick: «" + c.campfireTune() + "», start " + c.campfireTuneStart());
                if (h.getTick() < guardUntil[0]) return;
                var again = CompanionEvents.executeAction(player, "campfire_song", "happier", 1);
                h.assertTrue(again.success() && "Играю 400 Mid.".equals(again.message()), "Answer: " + again.message());
                var mid = tune(c);
                h.assertTrue(mid.mood() == 400 && !mid.soundId().equals(picked[0]) && c.campfireTuneStart() == pickedStart[0] + 1,
                        "The second «повеселее» did not move up: «" + mid.title() + "»");
                picked[0] = mid.soundId();
                pickedStart[0] = c.campfireTuneStart();
                stage[0] = 2;
            } else if (stage[0] == 2 && c.campfire().playedTicks() > 20) {
                var again = CompanionEvents.executeAction(player, "campfire_song", "happier", 1);
                h.assertTrue(again.success() && "Играю 850 High.".equals(again.message()), "Answer: " + again.message());
                var high = tune(c);
                h.assertTrue(high.mood() == 850 && high.mood() > 400 && c.campfireTuneStart() == pickedStart[0] + 1,
                        "The third «повеселее» did not move strictly up: «" + high.title() + "»");
                pickedStart[0] = c.campfireTuneStart();
                stage[0] = 3;
            } else if (stage[0] == 3 && c.campfire().playedTicks() > 20) {
                var again = CompanionEvents.executeAction(player, "campfire_song", "happier", 1);
                h.assertTrue(again.success() && "Играю 999 Top.".equals(again.message()), "Answer: " + again.message());
                var top = tune(c);
                h.assertTrue(top.mood() == 999 && top.mood() > 850 && c.campfireTuneStart() == pickedStart[0] + 1,
                        "The fourth «повеселее» did not move strictly up: «" + top.title() + "»");
                stage[0] = 4;
            }
        });
        h.succeedWhen(() -> h.assertTrue(stage[0] == 4,
                "Never asked again: pose " + c.campfirePose() + ", tune «" + c.campfire().tuneTitle() + "»"));
    }

    /**
     * A folder whose files were taken away and then put back is read as it is on the FIRST request: with one recording «другую»
     * answers that there are no others, and after three recordings are added the very next «другую» takes one of them at once, not
     * after a restart. The server scan is fresh, and the client's pack is rebuilt for the request by its folder fingerprint.
     */
    @GameTest(template = "empty", batch = "campfire_restored", timeoutTicks = 1200)
    public static void aRestoredFolderIsSeenOnTheFirstRequest(GameTestHelper h) {
        ground(h);
        java.nio.file.Path dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("aicompanion-restored");
            writeOgg(dir, "0_quiet.ogg", 100);
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        CompanionMusicLibrary.readFrom(dir);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "saddest", 1).success(), "Not taken");
        int[] stage = {0};
        String[] title = {null};
        int[] start = {0};
        h.onEachTick(() -> {
            if (stage[0] == 0 && c.campfirePose() == CompanionCampfire.PLAYING && c.campfire().playedTicks() > 20) {
                title[0] = c.campfire().tuneTitle();
                start[0] = c.campfireTuneStart();
                var again = CompanionEvents.executeAction(player, "campfire_song", "next", 1);
                h.assertTrue(again.success() && "Других песен не знаю.".equals(again.message()), "Answer: " + again.message());
                h.assertTrue(c.campfire().tuneTitle().equals(title[0]) && c.campfireTuneStart() == start[0],
                        "The only recording was restarted or stopped: «" + c.campfire().tuneTitle() + "»");
                // The files come back while the evening goes on: three new recordings, no reload and no restart of the game.
                try {
                    writeOgg(dir, "150_blue.ogg", 100);
                    writeOgg(dir, "400_dolphin.ogg", 100);
                    writeOgg(dir, "850_gavotte.ogg", 100);
                } catch (java.io.IOException e) { throw new IllegalStateException(e); }
                h.assertTrue(CompanionMusicLibrary.rescan().size() == 4, "The server scan did not see the restored files");
                int starts = c.campfireTuneStart();
                var next = CompanionEvents.executeAction(player, "campfire_song", "next", 1);
                h.assertTrue(next.success() && next.message().startsWith("Играю ") && !next.message().contains("Других песен"),
                        "The first request after the restore did not see the files: " + next.message());
                var picked = tune(c);
                h.assertTrue(!"0 Quiet".equals(c.campfire().tuneTitle()) && picked.mood() > 0
                                && c.campfireTuneStart() == starts + 1 && c.campfire().playedTicks() <= 2,
                        "The restored recording was not picked on the first request: «" + c.campfire().tuneTitle() + "», start "
                                + c.campfireTuneStart());
                h.assertTrue(next.message().contains(CompanionMusicLibrary.label(picked)),
                        "The answer does not name the restored recording: " + next.message());
                stage[0] = 1;
            }
        });
        h.succeedWhen(() -> h.assertTrue(stage[0] == 1,
                "Never asked again: pose " + c.campfirePose() + ", tune «" + c.campfire().tuneTitle() + "»"));
    }

    /**
     * Every name he says for a guitar request comes from the recording that really started, never from the model's imagination:
     * «самую грустную» answers with the folder's 0 recording, «повеселее» with the picked file, and each name is one the scan made
     * from the file. A reply that names a recording the folder does not hold («Lullaby», «Sunrise») is not kept.
     */
    @GameTest(template = "empty", batch = "campfire_names", timeoutTicks = 1200)
    public static void theGuitarAnswerNamesTheRealRecordingAndNeverAnInventedOne(GameTestHelper h) {
        ground(h);
        java.nio.file.Path dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("aicompanion-names");
            writeOgg(dir, "0_Aerie.ogg", 100);
            writeOgg(dir, "150_blue-blood.ogg", 100);
            writeOgg(dir, "400_dolphin.ogg", 100);
            writeOgg(dir, "550_guitar-improvisation.ogg", 100);
            writeOgg(dir, "800_hypnotic-heartbeat-atmosphere.ogg", 100);
            writeOgg(dir, "999_water-dripping.ogg", 100);
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        CompanionMusicLibrary.readFrom(dir);
        h.setBlock(FIRE, Blocks.CAMPFIRE);
        CompanionEntity c = spawn(h, 9, 16, 14, 16);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "campfire_song", "happiest", 1).success(), "Not taken");
        int[] stage = {0};
        h.onEachTick(() -> {
            if (stage[0] == 0 && c.campfirePose() == CompanionCampfire.PLAYING && c.campfire().playedTicks() > 20) {
                var top = tune(c);
                h.assertTrue(top.mood() == 999, "The evening did not start at 999: " + top);
                var again = CompanionEvents.executeAction(player, "campfire_song", "saddest", 1);
                h.assertTrue(again.success() && "Самая грустная — 0 Aerie.".equals(again.message()), "Answer: " + again.message());
                var zero = tune(c);
                h.assertTrue(zero.mood() == 0 && zero.title().equals("Aerie"), "Not the folder's 0 recording: " + zero);
                h.assertTrue(again.message().contains(CompanionMusicLibrary.label(zero)),
                        "The answer does not name the scanned recording: " + again.message());
                h.assertTrue(!CompanionMusicLibrary.namesUnknownRecording(again.message()),
                        "The answer names something the folder does not hold: " + again.message());
                stage[0] = 1;
            } else if (stage[0] == 1 && c.campfire().playedTicks() > 20) {
                var again = CompanionEvents.executeAction(player, "campfire_song", "happier", 1);
                h.assertTrue(again.success() && again.message().startsWith("Играю "), "Answer: " + again.message());
                var low = tune(c);
                h.assertTrue(low.mood() == 150, "Not the nearest higher recording: " + low);
                h.assertTrue(again.message().contains(CompanionMusicLibrary.label(low)),
                        "The answer does not name the picked file: " + again.message());
                h.assertTrue(!CompanionMusicLibrary.namesUnknownRecording(again.message()),
                        "The answer names something the folder does not hold: " + again.message());
                // A model reply that invents a name is recognised, and a real name is not.
                h.assertTrue(CompanionMusicLibrary.namesUnknownRecording("Играю «Lullaby» — вот тебе другая."),
                        "An invented name was taken for a recording");
                h.assertTrue(CompanionMusicLibrary.namesUnknownRecording("Играю «Sunrise», слушай."),
                        "An invented name was taken for a recording");
                h.assertTrue(!CompanionMusicLibrary.namesUnknownRecording("Играю 800 Hypnotic heartbeat atmosphere."),
                        "A real recording was taken for an invented name");
                h.assertTrue(!CompanionMusicLibrary.namesUnknownRecording("Сыграю повеселее, без названий."),
                        "A reply without a recording name was taken for an invented one");
                stage[0] = 2;
            }
        });
        h.succeedWhen(() -> h.assertTrue(stage[0] == 2,
                "Never asked again: pose " + c.campfirePose() + ", tune «" + c.campfire().tuneTitle() + "»"));
    }

    /** An empty folder does not mean vanilla discs: the seven recordings of the JAR are what he plays, each with its own mood. */
    @GameTest(template = "empty", batch = GUITAR_BATCH)
    public static void anEmptyFolderPlaysTheBuiltInRecordingsNotDiscs(GameTestHelper h) {
        Path dir = tempFolder("aicompanion-builtin");
        try {
            CompanionMusicLibrary.readFrom(dir, true);
            var tracks = CompanionMusicLibrary.available();
            h.assertTrue(tracks.size() == SET.size(), "Not the seven built-in recordings: " + tracks);
            for (var track : tracks) {
                h.assertTrue(track.soundId().startsWith(BUILTIN) && !track.soundId().startsWith("minecraft:"),
                        "Not a built-in recording: " + track);
                String name = track.soundId().substring(BUILTIN.length());
                h.assertTrue(SET.containsKey(name) && SET.get(name) == track.mood(), "Unknown name or wrong mood: " + track);
                h.assertTrue(track.ticks() >= 20 * 20 && track.ticks() <= 20 * 300, "Not a recording's length: " + track);
                h.assertTrue(!track.title().isBlank() && !Character.isDigit(track.title().charAt(0)), "Bad title: " + track);
            }
            var random = RandomSource.create(5);
            h.assertTrue(CompanionMusicLibrary.pick(tracks, "", "", random).track().soundId().startsWith(BUILTIN),
                    "A plain request did not take a built-in recording");
            h.assertTrue(CompanionMusicLibrary.pick(tracks, "saddest", "", random).track().soundId().equals(BUILTIN + "150_recuerdos"),
                    "The saddest is not 150");
            h.assertTrue(CompanionMusicLibrary.pick(tracks, "happiest", "", random).track().soundId().equals(BUILTIN + "850_gavotte"),
                    "The happiest is not 850");
        } finally {
            deleteTree(dir);
        }
        h.succeed();
    }

    /**
     * The way the game itself reads: no folder override at all. The run's config folder may hold anything, so the list is only
     * required to contain all seven built-in recordings, and no disc.
     */
    @GameTest(template = "empty", batch = GUITAR_BATCH)
    public static void thePlayersOwnFolderPathAlwaysHasTheBuiltInSet(GameTestHelper h) {
        CompanionMusicLibrary.readFrom(null);
        var ids = new java.util.HashSet<String>();
        for (var track : CompanionMusicLibrary.available()) {
            h.assertTrue(!track.soundId().startsWith("minecraft:"), "A disc in the list: " + track);
            ids.add(track.soundId());
        }
        for (String name : SET.keySet())
            h.assertTrue(ids.contains(BUILTIN + name), "The player's folder path lost " + name + ": " + ids);
        h.succeed();
    }

    /** The player's own file is added to the built-in set, and the mood number steps over both: one shared list. */
    @GameTest(template = "empty", batch = GUITAR_BATCH)
    public static void aFolderFileJoinsTheBuiltInOnesOnOneMoodScale(GameTestHelper h) throws IOException {
        Path dir = tempFolder("aicompanion-builtin");
        try {
            writeOgg(dir, "200_mine.ogg", 60);
            writeOgg(dir, "999_zzz.ogg", 60);
            CompanionMusicLibrary.readFrom(dir, true);
            var tracks = CompanionMusicLibrary.available();
            h.assertTrue(tracks.size() == SET.size() + 2, "Seven built-in and two own recordings are expected: " + tracks);
            h.assertTrue(tracks.stream().anyMatch(t -> t.soundId().equals("aicompanion:guitar_folder/200_mine") && t.mood() == 200),
                    "The folder's file is not in the list: " + tracks);
            var random = RandomSource.create(9);
            h.assertTrue(CompanionMusicLibrary.pick(tracks, "happiest", "", random).track().soundId().equals("aicompanion:guitar_folder/999_zzz"),
                    "The happiest is not the folder's 999");
            var up = CompanionMusicLibrary.change(tracks, "happier", BUILTIN + "150_recuerdos", random);
            h.assertTrue(up != null && up.track().soundId().equals("aicompanion:guitar_folder/200_mine"),
                    "From the built-in 150 the nearest higher is not the folder's 200: " + up);
            var down = CompanionMusicLibrary.change(tracks, "sadder", BUILTIN + "300_romance", random);
            h.assertTrue(down != null && down.track().soundId().equals("aicompanion:guitar_folder/200_mine"),
                    "From the built-in 300 the nearest lower is not the folder's 200: " + down);
            var overTheTop = CompanionMusicLibrary.change(tracks, "happier", "aicompanion:guitar_folder/200_mine", random);
            h.assertTrue(overTheTop != null && overTheTop.track().soundId().equals(BUILTIN + "300_romance"),
                    "From the folder's 200 the nearest higher is not the built-in 300: " + overTheTop);
        } finally {
            deleteTree(dir);
        }
        h.succeed();
    }

    /**
     * A file in the folder with the name of a built-in recording is the same melody, not a second one: the unpacked
     * oleg-guitar-tracks.zip of an earlier build holds exactly these files. The built-in one is kept, and its id is the same on the
     * server and on a client that has the folder or has none; the case of the name and a subfolder make no difference.
     */
    @GameTest(template = "empty", batch = GUITAR_BATCH)
    public static void aFolderFileWithABuiltInNameIsNotPlayedTwice(GameTestHelper h) throws IOException {
        Path dir = tempFolder("aicompanion-builtin");
        try {
            writeOgg(dir, "150_recuerdos.ogg", 30);
            Files.createDirectories(dir.resolve("old"));
            writeOgg(dir.resolve("old"), "850_GAVOTTE.OGG", 30);
            writeOgg(dir, "160_other.ogg", 30);
            CompanionMusicLibrary.readFrom(dir, true);
            var tracks = CompanionMusicLibrary.available();
            h.assertTrue(tracks.size() == SET.size() + 1, "A melody is listed twice or the other file is lost: " + tracks);
            h.assertTrue(tracks.stream().filter(t -> t.title().equals("Recuerdos")).count() == 1
                            && tracks.stream().filter(t -> t.title().equals("Gavotte")).count() == 1,
                    "A same-named file made a second recording: " + tracks);
            h.assertTrue(tracks.stream().noneMatch(t -> t.soundId().equals("aicompanion:guitar_folder/150_recuerdos")),
                    "The same-named file was taken in place of the built-in one: " + tracks);
            h.assertTrue(tracks.stream().anyMatch(t -> t.soundId().equals(BUILTIN + "150_recuerdos"))
                            && tracks.stream().anyMatch(t -> t.soundId().equals("aicompanion:guitar_folder/160_other")),
                    "The built-in one or the different file is missing: " + tracks);
        } finally {
            deleteTree(dir);
        }
        h.succeed();
    }

    /**
     * What the client needs, with no folder at all: every id the server names for a built-in recording is declared in the JAR's
     * sounds.json as a streamed sound of the file that ships beside it, and that file is the Ogg Vorbis the library measured. The
     * credits of the licences sit in the JAR next to the files and name every one of them.
     */
    @GameTest(template = "empty", batch = GUITAR_BATCH)
    public static void theBuiltInRecordingsAreInTheJarDeclaredAndCredited(GameTestHelper h) throws IOException {
        Path dir = tempFolder("aicompanion-builtin");
        try {
            CompanionMusicLibrary.readFrom(dir, true);
            var tracks = CompanionMusicLibrary.available();
            h.assertTrue(tracks.size() == SET.size(), "Not the built-in set: " + tracks);
            String json;
            try (var in = CompanionMusicLibraryTests.class.getResourceAsStream("/assets/aicompanion/sounds.json")) {
                h.assertTrue(in != null, "The JAR has no sounds.json");
                json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            var declared = JsonParser.parseString(json).getAsJsonObject();
            for (var track : tracks) {
                String name = track.soundId().substring(BUILTIN.length());
                var entry = declared.getAsJsonObject("guitar_builtin/" + name);
                h.assertTrue(entry != null, "sounds.json does not declare " + track.soundId());
                var sound = entry.getAsJsonArray("sounds").get(0).getAsJsonObject();
                h.assertTrue(track.soundId().equals(sound.get("name").getAsString()) && sound.get("stream").getAsBoolean(),
                        "The declaration does not stream " + track.soundId() + ": " + entry);
                byte[] file;
                try (var in = CompanionMusicLibraryTests.class.getResourceAsStream("/assets/aicompanion/sounds/guitar_builtin/" + name + ".ogg")) {
                    h.assertTrue(in != null, name + ".ogg is not in the JAR");
                    file = in.readAllBytes();
                }
                Path copy = dir.resolve(name + ".ogg");
                Files.write(copy, file);
                h.assertTrue(CompanionMusicLibrary.ticks(copy) == track.ticks(), "The length of " + name + " is not the file's: "
                        + track.ticks() + " against " + CompanionMusicLibrary.ticks(copy));
            }
            h.assertTrue(declared.keySet().stream().filter(key -> key.startsWith("guitar_builtin/")).count() == SET.size(),
                    "sounds.json declares more or fewer built-in recordings than the set: " + declared.keySet());
            String credits;
            try (var in = CompanionMusicLibraryTests.class.getResourceAsStream("/assets/aicompanion/sounds/guitar_builtin/CREDITS.md")) {
                h.assertTrue(in != null, "The credits are not in the JAR next to the recordings");
                credits = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            for (String name : Set.copyOf(SET.keySet()))
                h.assertTrue(credits.contains(name + ".ogg"), "The credits do not name " + name + ".ogg");
            h.assertTrue(List.of("CC BY-SA 3.0", "CC BY-SA 4.0", "CC BY 4.0", "CC0 1.0", "Bert Alink", "Aitua").stream().allMatch(credits::contains),
                    "The licences or authors are missing in the credits");
        } finally {
            deleteTree(dir);
        }
        h.succeed();
    }

    /**
     * A recording is read from disk once: the list of them goes into every message to the model, and it is looked through on the
     * client's own thread. The bytes are swapped for junk here with the size and the time kept, so only a scan that opened the file
     * again can notice. A file replaced for real is read again at once, and one added is found.
     */
    @GameTest(template = "empty", batch = GUITAR_BATCH)
    public static void anUnchangedRecordingIsNotReadFromDiskAgain(GameTestHelper h) {
        Path dir = tempFolder("aicompanion-builtin");
        try {
            CompanionMusicLibrary.readFrom(dir);
            Path first = dir.resolve("150_first.ogg");
            // Whole seconds: every file system gives the time back as it was set.
            var time = FileTime.fromMillis(1_700_000_000_000L);
            writeOgg(dir, "150_first.ogg", 100);
            Files.setLastModifiedTime(first, time);
            String line = CompanionMusicLibrary.recordingsLine();
            h.assertTrue("150 First".equals(line), "The recording was not found: " + line);
            Files.write(first, new byte[(int) Files.size(first)]);
            Files.setLastModifiedTime(first, time);
            line = CompanionMusicLibrary.recordingsLine();
            h.assertTrue("150 First".equals(line), "An unchanged recording was opened again: " + line);
            writeOgg(dir, "150_first.ogg", 40);
            writeOgg(dir, "300_second.ogg", 30);
            var tracks = CompanionMusicLibrary.available();
            h.assertTrue(tracks.size() == 2 && tracks.getFirst().ticks() == 800 && tracks.getLast().ticks() == 600,
                    "The replaced or the added recording was not read: " + tracks);
        } catch (IOException error) {
            throw new IllegalStateException(error);
        } finally {
            deleteTree(dir);
        }
        h.succeed();
    }

    /**
     * The folder the library read when this class was loaded, taken in the last static initializer of the class so that every
     * static field above it has already run: a test class must not change what the game plays merely by being loaded. The guard
     * test compares this instead of resetting first, because a reset would produce the very answer it checks.
     */
    private static final Path FOLDER_WHEN_LOADED;
    static { FOLDER_WHEN_LOADED = CompanionMusicLibrary.folder(); }
}
