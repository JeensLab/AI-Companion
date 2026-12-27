package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionCampfirePlayback;
import dev.aicompanion.client.CompanionMusicPack;
import dev.aicompanion.entity.CompanionMusicLibrary;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The seven guitar recordings that ship in the JAR: they play with an empty folder, the player's own files join them, and the mood
 * number in a name works over the one shared list. The expected names and moods are written out here, from the file names of the
 * set, not read back from the library under test.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGuitarBuiltinTests {
    private static final String BATCH = "guitar_builtin";
    private static final String BUILTIN = "aicompanion:guitar_builtin/";
    /** The file names of the built-in set, without ".ogg": the number at the start is the mood. */
    private static final Map<String, Integer> SET = Map.of("150_recuerdos", 150, "300_romance", 300, "400_canon", 400,
            "450_fugue_143", 450, "500_fugue_144", 500, "700_noi", 700, "850_gavotte", 850);

    /** A batch of its own, and the player's folder given back after it, so no other batch reads what these tests set. */
    @AfterBatch(batch = BATCH)
    public static void givesBackThePlayersFolder(ServerLevel level) { CompanionMusicLibrary.readFrom(null); }

    private static Path tempFolder() {
        try {
            return Files.createTempDirectory("aicompanion-builtin");
        } catch (IOException error) {
            throw new IllegalStateException(error);
        }
    }

    /** An empty folder does not mean vanilla discs: the seven recordings of the JAR are what he plays, each with its own mood. */
    @GameTest(template = "empty", batch = BATCH)
    public static void anEmptyFolderPlaysTheBuiltInRecordingsNotDiscs(GameTestHelper h) {
        Path dir = tempFolder();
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
            CompanionCampfireTests.deleteTree(dir);
        }
        h.succeed();
    }

    /**
     * The way the game itself reads: no folder override at all. The run's config folder may hold anything, so the list is only
     * required to contain all seven built-in recordings, and no disc.
     */
    @GameTest(template = "empty", batch = BATCH)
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
    @GameTest(template = "empty", batch = BATCH)
    public static void aFolderFileJoinsTheBuiltInOnesOnOneMoodScale(GameTestHelper h) throws IOException {
        Path dir = tempFolder();
        try {
            CompanionCampfireTests.writeOgg(dir, "200_mine.ogg", 60);
            CompanionCampfireTests.writeOgg(dir, "999_zzz.ogg", 60);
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
            CompanionCampfireTests.deleteTree(dir);
        }
        h.succeed();
    }

    /**
     * A file in the folder with the name of a built-in recording is the same melody, not a second one: the unpacked
     * oleg-guitar-tracks.zip of an earlier build holds exactly these files. The built-in one is kept, and its id is the same on the
     * server and on a client that has the folder or has none; the case of the name and a subfolder make no difference.
     */
    @GameTest(template = "empty", batch = BATCH)
    public static void aFolderFileWithABuiltInNameIsNotPlayedTwice(GameTestHelper h) throws IOException {
        Path dir = tempFolder();
        try {
            CompanionCampfireTests.writeOgg(dir, "150_recuerdos.ogg", 30);
            Files.createDirectories(dir.resolve("old"));
            CompanionCampfireTests.writeOgg(dir.resolve("old"), "850_GAVOTTE.OGG", 30);
            CompanionCampfireTests.writeOgg(dir, "160_other.ogg", 30);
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
            CompanionCampfireTests.deleteTree(dir);
        }
        h.succeed();
    }

    /**
     * What the client needs, with no folder at all: every id the server names for a built-in recording is declared in the JAR's
     * sounds.json as a streamed sound of the file that ships beside it, and that file is the Ogg Vorbis the library measured. The
     * credits of the licences sit in the JAR next to the files and name every one of them.
     */
    @GameTest(template = "empty", batch = BATCH)
    public static void theBuiltInRecordingsAreInTheJarDeclaredAndCredited(GameTestHelper h) throws IOException {
        Path dir = tempFolder();
        try {
            CompanionMusicLibrary.readFrom(dir, true);
            var tracks = CompanionMusicLibrary.available();
            h.assertTrue(tracks.size() == SET.size(), "Not the built-in set: " + tracks);
            String json;
            try (var in = CompanionGuitarBuiltinTests.class.getResourceAsStream("/assets/aicompanion/sounds.json")) {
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
                try (var in = CompanionGuitarBuiltinTests.class.getResourceAsStream("/assets/aicompanion/sounds/guitar_builtin/" + name + ".ogg")) {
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
            try (var in = CompanionGuitarBuiltinTests.class.getResourceAsStream("/assets/aicompanion/sounds/guitar_builtin/CREDITS.md")) {
                h.assertTrue(in != null, "The credits are not in the JAR next to the recordings");
                credits = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            for (String name : Set.copyOf(SET.keySet()))
                h.assertTrue(credits.contains(name + ".ogg"), "The credits do not name " + name + ".ogg");
            h.assertTrue(List.of("CC BY-SA 3.0", "CC BY-SA 4.0", "CC BY 4.0", "CC0 1.0", "Bert Alink", "Aitua").stream().allMatch(credits::contains),
                    "The licences or authors are missing in the credits");
        } finally {
            CompanionCampfireTests.deleteTree(dir);
        }
        h.succeed();
    }

    /**
     * A recording is read from disk once: the list of them goes into every message to the model, and it is looked through on the
     * client's own thread. The bytes are swapped for junk here with the size and the time kept, so only a scan that opened the file
     * again can notice. A file replaced for real is read again at once, and one added is found.
     */
    @GameTest(template = "empty", batch = BATCH)
    public static void anUnchangedRecordingIsNotReadFromDiskAgain(GameTestHelper h) {
        Path dir = tempFolder();
        try {
            CompanionMusicLibrary.readFrom(dir);
            Path first = dir.resolve("150_first.ogg");
            // Whole seconds: every file system gives the time back as it was set.
            var time = FileTime.fromMillis(1_700_000_000_000L);
            CompanionCampfireTests.writeOgg(dir, "150_first.ogg", 100);
            Files.setLastModifiedTime(first, time);
            String line = CompanionMusicLibrary.recordingsLine();
            h.assertTrue("150 First".equals(line), "The recording was not found: " + line);
            Files.write(first, new byte[(int) Files.size(first)]);
            Files.setLastModifiedTime(first, time);
            line = CompanionMusicLibrary.recordingsLine();
            h.assertTrue("150 First".equals(line), "An unchanged recording was opened again: " + line);
            CompanionCampfireTests.writeOgg(dir, "150_first.ogg", 40);
            CompanionCampfireTests.writeOgg(dir, "300_second.ogg", 30);
            var tracks = CompanionMusicLibrary.available();
            h.assertTrue(tracks.size() == 2 && tracks.getFirst().ticks() == 800 && tracks.getLast().ticks() == 600,
                    "The replaced or the added recording was not read: " + tracks);
        } catch (IOException error) {
            throw new IllegalStateException(error);
        } finally {
            CompanionCampfireTests.deleteTree(dir);
        }
        h.succeed();
    }

    /**
     * A recording put into the folder while the game runs still waits to be loaded after a look at the game's resource pack list:
     * that screen builds the folder's pack anew for its description and its icon, but the sound engine has read nothing.
     */
    @GameTest(template = "empty", batch = BATCH)
    public static void aLookAtTheResourcePacksDoesNotPassForLoadingANewRecording(GameTestHelper h) {
        Path dir = tempFolder();
        var location = new PackLocationInfo("aicompanion_music_test", Component.literal("test"), PackSource.BUILT_IN, Optional.empty());
        var sounds = ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "sounds.json");
        try {
            CompanionMusicLibrary.readFrom(dir);
            CompanionCampfireTests.writeOgg(dir, "150_first.ogg", 100);
            // The sound engine asks every pack for its sounds.json, on each resource reload and only then.
            new CompanionMusicPack(location).getResource(PackType.CLIENT_RESOURCES, sounds);
            h.assertTrue(!CompanionMusicPack.folderChanged(), "The folder just loaded counts as changed");
            CompanionCampfireTests.writeOgg(dir, "300_new.ogg", 30);
            new CompanionMusicPack(location).getMetadataSection(PackMetadataSection.TYPE);
            new CompanionMusicPack(location).getRootResource("pack.png");
            h.assertTrue(CompanionMusicPack.folderChanged(), "The new recording passes for loaded after a look at the pack list");
            new CompanionMusicPack(location).getResource(PackType.CLIENT_RESOURCES, sounds);
            h.assertTrue(!CompanionMusicPack.folderChanged(), "The new recording was loaded and still counts as new");
        } catch (IOException error) {
            throw new IllegalStateException(error);
        } finally {
            CompanionCampfireTests.deleteTree(dir);
        }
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
