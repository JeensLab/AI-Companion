package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMusicLibrary;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;

/** Shared fixtures for the campfire and music GameTests: folders, batch hooks, recordings, ground and owner. */
@GameTestHolder(AICompanionMod.MOD_ID)
public final class MusicTestKit {
    static final int GROUND = 5;
    static final BlockPos FIRE = new BlockPos(16, GROUND + 1, 16);

    private static java.nio.file.Path empty, oneSong;

    private MusicTestKit() { }

    /** The empty folder the batches below read, made once: an empty one, so whatever the player left in the run's config folder
     *  does not change what an evening by the fire plays. */
    static java.nio.file.Path emptyFolder() {
        if (empty == null) empty = tempFolder("aicompanion-empty");
        return empty;
    }

    /** A folder with one 30-second guitar recording, made once like the empty one: the disc tests point the library at it. */
    static java.nio.file.Path oneSongFolder() throws java.io.IOException {
        if (oneSong == null) {
            oneSong = java.nio.file.Files.createTempDirectory("aicompanion-guitar");
            writeOgg(oneSong, "song.ogg", 30);
        }
        return oneSong;
    }

    static java.nio.file.Path tempFolder(String prefix) {
        try {
            return java.nio.file.Files.createTempDirectory(prefix);
        } catch (java.io.IOException error) {
            throw new IllegalStateException(error);
        }
    }

    /** Before a batch: the library reads the empty folder, with the built-in recordings, as the game does with a folder of no files. */
    private static void readTheEmptyFolder() { CompanionMusicLibrary.readFrom(emptyFolder(), true); }

    /** After a batch: the player's own folder again, so a live client that ran these tests plays it. */
    private static void readThePlayersFolder() { CompanionMusicLibrary.readFrom(null); }

    // A set and a give-back per batch, one method each: the game itself always reads the player's folder, and a batch must not
    // leave the library pointed at the tests' empty one. A batch missing its pair fails at once in ground(), not silently later.
    @BeforeBatch(batch = "campfire_gaze") public static void gazeReadsOneShortSong(ServerLevel level) throws java.io.IOException {
        CompanionMusicLibrary.readFrom(oneSongFolder());
    }
    @AfterBatch(batch = "campfire_gaze") public static void gazeReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_request") public static void requestReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_request") public static void requestReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_seat") public static void seatReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_seat") public static void seatReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_again") public static void againReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_again") public static void againReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_discs") public static void discsReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_discs") public static void discsReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_discs_end") public static void discsEndReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_discs_end") public static void discsEndReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_sit") public static void sitReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_sit") public static void sitReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_bag") public static void bagReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_bag") public static void bagReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_none") public static void noneReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_none") public static void noneReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_linger") public static void lingerReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_linger") public static void lingerReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_monster") public static void monsterReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_monster") public static void monsterReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_off") public static void offReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_off") public static void offReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_folder") public static void folderReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_folder") public static void folderReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_alone") public static void aloneReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_alone") public static void aloneReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_switch") public static void switchReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_switch") public static void switchReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_added") public static void addedReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_added") public static void addedReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_library") public static void libraryReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_library") public static void libraryReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_nokind") public static void noKindReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_nokind") public static void noKindReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_mood") public static void moodReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_mood") public static void moodReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_restored") public static void restoredReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_restored") public static void restoredReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_names") public static void namesReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_names") public static void namesReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_bottom") public static void bottomReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_bottom") public static void bottomReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_top") public static void topReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_top") public static void topReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_slope") public static void slopeReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_slope") public static void slopeReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_passing") public static void passingReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_passing") public static void passingReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @BeforeBatch(batch = "campfire_calm") public static void calmReadsTheEmptyFolder(ServerLevel level) { readTheEmptyFolder(); }
    @AfterBatch(batch = "campfire_calm") public static void calmReadsThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }
    @AfterBatch(batch = "guitar_builtin") public static void guitarBuiltinGivesBackThePlayersFolder(ServerLevel level) { readThePlayersFolder(); }

    static void gazeGround(GameTestHelper h) {
        h.assertTrue(oneSong != null && oneSong.equals(CompanionMusicLibrary.folder()), "Not the one short song: " + CompanionMusicLibrary.folder());
        lay(h);
    }

    static void ground(GameTestHelper h) {
        // Every batch that lays a ground points the library at the empty folder before its tests: a batch that forgot says so
        // here, instead of playing whatever the player left in the run's config folder.
        h.assertTrue(emptyFolder().equals(CompanionMusicLibrary.folder()),
                "This batch did not point the guitar library at the empty folder: " + CompanionMusicLibrary.folder());
        lay(h);
    }

    static void lay(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 6; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            h.setBlock(new BlockPos(x, y, z), y <= GROUND || border ? Blocks.BEDROCK : Blocks.AIR);
        }
    }

    static CompanionEntity spawn(GameTestHelper h, int x, int z, int playerX, int playerZ) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), x, GROUND + 1, z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(playerX, GROUND + 1, playerZ));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        return companion;
    }

    /** The recording he plays: one of the list he plays from (the built-in and the folder's), or a standard disc asked for by name. */
    static CompanionMusicLibrary.Track tune(CompanionEntity c) {
        for (var track : CompanionMusicLibrary.vanilla()) if (track.title().equals(c.campfire().tuneTitle())) return track;
        return CompanionMusicLibrary.available().stream()
                .filter(t -> t.title().equals(c.campfire().tuneTitle())).findFirst().orElseThrow();
    }

    /**
     * A small Ogg Vorbis-like file of the given length in seconds: the identification header with its channels and sample rate, and a
     * last page carrying the granule position. The library reads only those, so a fixture needs no real audio and no file of the
     * repository's music folder.
     */
    private static byte[] ogg(int channels, int rate, int seconds) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.writeBytes(new byte[]{'O', 'g', 'g', 'S', 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}); // a page header, granule 0
        out.writeBytes(new byte[]{1, 'v', 'o', 'r', 'b', 'i', 's'});                    // the identification header's marker
        out.writeBytes(new byte[]{0, 0, 0, 0});                                         // version
        out.write(channels);
        out.writeBytes(little(rate, 4));                                                // sample rate
        out.writeBytes(new byte[12]);                                                   // bitrates
        out.writeBytes(new byte[]{0, 1});                                               // block sizes, framing
        while (out.size() < 64) out.write(0);                                           // the scan reads a file from 64 bytes up
        out.writeBytes(new byte[]{'O', 'g', 'g', 'S', 0, 0});                           // the last page: granule at +6
        out.writeBytes(little((long) rate * seconds, 8));                               // samples played
        return out.toByteArray();
    }

    private static byte[] little(long value, int bytes) {
        byte[] out = new byte[bytes];
        for (int i = 0; i < bytes; i++) out[i] = (byte) (value >>> (8 * i));
        return out;
    }

    /** A mono 32 kHz recording of the given length, as the folder would hold it. */
    static void writeOgg(java.nio.file.Path dir, String name, int seconds) throws java.io.IOException {
        writeBytes(dir, name, ogg(1, 32000, seconds));
    }

    static void writeBytes(java.nio.file.Path dir, String name, byte[] bytes) throws java.io.IOException {
        java.nio.file.Files.write(dir.resolve(name), bytes);
    }

    static void write(java.nio.file.Path dir, String name, String text) throws java.io.IOException {
        java.nio.file.Files.writeString(dir.resolve(name), text);
    }

    static void deleteTree(java.nio.file.Path dir) {
        try (var paths = java.nio.file.Files.walk(dir)) {
            paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                try { java.nio.file.Files.deleteIfExists(path); } catch (java.io.IOException ignored) { }
            });
        } catch (java.io.IOException ignored) { }
    }

    static ServerPlayer owner(GameTestHelper h, CompanionEntity companion) {
        return h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
    }

    static int campfires(GameTestHelper h) {
        int found = 0;
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(1, GROUND + 1, 1), new BlockPos(30, GROUND + 3, 30)))
            if (h.getBlockState(pos).is(Blocks.CAMPFIRE)) found++;
        return found;
    }

    static int count(CompanionEntity companion, net.minecraft.world.item.Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        return count;
    }
}
