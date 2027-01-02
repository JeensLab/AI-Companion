package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionMusicPack;
import dev.aicompanion.entity.CompanionMusicLibrary;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

import static dev.aicompanion.gametest.MusicTestKit.deleteTree;
import static dev.aicompanion.gametest.MusicTestKit.tempFolder;
import static dev.aicompanion.gametest.MusicTestKit.write;
import static dev.aicompanion.gametest.MusicTestKit.writeOgg;

/** The dynamic resource pack built from the player's music folder: metadata, listed and served recordings. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMusicPackTests {
    private static final String GUITAR_BATCH = "guitar_builtin";

    /**
     * The dynamic resource pack the client builds from the folder: the game's sound engine knows a sound only from a pack, so the pack
     * has to declare every recording the server can name and serve its file at the path that id resolves to. Two recordings are built
     * and every id the server would send is checked in the generated sounds.json, in what the pack lists and in the file it serves, so
     * a pack that drops one, or serves it under another path, cannot pass. The game accepts the pack as a required one.
     */
    @GameTest(template = "empty")
    public static void theFolderPackDeclaresAndServesEveryRecording(GameTestHelper h) {
        java.nio.file.Path dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("aicompanion-pack");
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        try {
            writeOgg(dir, "3_evening.ogg", 40);
            writeOgg(dir, "8_morning.ogg", 30);
            // An upgraded player keeps the folder made by an older build, with its older note in it.
            write(dir, "README.txt", "Музыка: положите сюда записи.\n");
            var location = new net.minecraft.server.packs.PackLocationInfo("aicompanion_music_test",
                    net.minecraft.network.chat.Component.literal("test"), net.minecraft.server.packs.repository.PackSource.BUILT_IN, java.util.Optional.empty());
            var pack = new CompanionMusicPack(location, dir);
            h.assertTrue(java.nio.file.Files.readString(dir.resolve("README.txt")).equals(CompanionMusicLibrary.FOLDER_README),
                    "The note in the folder is not this build's: " + java.nio.file.Files.readString(dir.resolve("README.txt")));
            h.assertTrue(pack.getMetadataSection(net.minecraft.server.packs.metadata.pack.PackMetadataSection.TYPE) != null, "No pack metadata");
            h.assertTrue(pack.getRootResource("pack.mcmeta") != null, "No pack.mcmeta");
            var soundsId = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("aicompanion", "sounds.json");
            var sounds = pack.getResource(net.minecraft.server.packs.PackType.CLIENT_RESOURCES, soundsId);
            h.assertTrue(sounds != null, "No sounds.json served");
            String json;
            try (var in = sounds.get()) { json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8); }
            catch (java.io.IOException e) { throw new IllegalStateException(e); }
            var root = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            // Every id the server names for this folder, as CompanionMusicLibrary.scan makes it.
            var tracks = CompanionMusicLibrary.scan(dir);
            h.assertTrue(tracks.size() == 2 && root.size() == tracks.size(),
                    "sounds.json declares " + root.size() + " of " + tracks.size() + " recordings: " + json);
            var listed = new java.util.ArrayList<net.minecraft.resources.ResourceLocation>();
            pack.listResources(net.minecraft.server.packs.PackType.CLIENT_RESOURCES, "aicompanion", "sounds", (id, supplier) -> listed.add(id));
            for (var track : tracks) {
                var key = track.soundId().substring("aicompanion:".length());
                var entry = root.getAsJsonObject(key);
                h.assertTrue(entry != null, "sounds.json does not declare " + track.soundId() + ": " + json);
                var sound = entry.getAsJsonArray("sounds").get(0).getAsJsonObject();
                h.assertTrue(track.soundId().equals(sound.get("name").getAsString()) && sound.get("stream").getAsBoolean(),
                        "The declaration does not point at " + track.soundId() + ": " + entry);
                // The path the sound engine reads for that id: sounds/<id path>.ogg, listed and served as the recording itself.
                var id = net.minecraft.resources.ResourceLocation.parse(track.soundId());
                var fileId = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "sounds/" + id.getPath() + ".ogg");
                h.assertTrue(listed.contains(fileId), fileId + " is not listed: " + listed);
                var file = pack.getResource(net.minecraft.server.packs.PackType.CLIENT_RESOURCES, fileId);
                h.assertTrue(file != null, fileId + " is not served");
                try (var in = file.get()) {
                    h.assertTrue(java.util.Arrays.equals(in.readAllBytes(), java.nio.file.Files.readAllBytes(dir.resolve(track.file()))),
                            "The served file is not " + track.file());
                }
            }
            h.assertTrue(listed.size() == tracks.size(), "The pack lists more than its recordings: " + listed);
            var built = net.minecraft.server.packs.repository.Pack.readMetaAndCreate(location, new net.minecraft.server.packs.repository.Pack.ResourcesSupplier() {
                @Override public net.minecraft.server.packs.PackResources openPrimary(net.minecraft.server.packs.PackLocationInfo info) { return new CompanionMusicPack(info, dir); }
                @Override public net.minecraft.server.packs.PackResources openFull(net.minecraft.server.packs.PackLocationInfo info,
                                                                               net.minecraft.server.packs.repository.Pack.Metadata metadata) { return new CompanionMusicPack(info, dir); }
            }, net.minecraft.server.packs.PackType.CLIENT_RESOURCES,
                    new net.minecraft.server.packs.PackSelectionConfig(true, net.minecraft.server.packs.repository.Pack.Position.TOP, true));
            h.assertTrue(built != null, "The game refused the pack: no metadata");
            h.assertTrue(built.open().getResource(net.minecraft.server.packs.PackType.CLIENT_RESOURCES, soundsId) != null, "The opened pack serves no sounds.json");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        } finally {
            deleteTree(dir);
        }
        h.succeed();
    }

    /**
     * A recording put into the folder while the game runs still waits to be loaded after a look at the game's resource pack list:
     * that screen builds the folder's pack anew for its description and its icon, but the sound engine has read nothing.
     */
    @GameTest(template = "empty", batch = GUITAR_BATCH)
    public static void aLookAtTheResourcePacksDoesNotPassForLoadingANewRecording(GameTestHelper h) {
        Path dir = tempFolder("aicompanion-builtin");
        var location = new PackLocationInfo("aicompanion_music_test", Component.literal("test"), PackSource.BUILT_IN, Optional.empty());
        var sounds = ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "sounds.json");
        try {
            CompanionMusicLibrary.readFrom(dir);
            writeOgg(dir, "150_first.ogg", 100);
            // The sound engine asks every pack for its sounds.json, on each resource reload and only then.
            new CompanionMusicPack(location).getResource(PackType.CLIENT_RESOURCES, sounds);
            h.assertTrue(!CompanionMusicPack.folderChanged(), "The folder just loaded counts as changed");
            writeOgg(dir, "300_new.ogg", 30);
            new CompanionMusicPack(location).getMetadataSection(PackMetadataSection.TYPE);
            new CompanionMusicPack(location).getRootResource("pack.png");
            h.assertTrue(CompanionMusicPack.folderChanged(), "The new recording passes for loaded after a look at the pack list");
            new CompanionMusicPack(location).getResource(PackType.CLIENT_RESOURCES, sounds);
            h.assertTrue(!CompanionMusicPack.folderChanged(), "The new recording was loaded and still counts as new");
        } catch (IOException error) {
            throw new IllegalStateException(error);
        } finally {
            deleteTree(dir);
        }
        h.succeed();
    }
}
