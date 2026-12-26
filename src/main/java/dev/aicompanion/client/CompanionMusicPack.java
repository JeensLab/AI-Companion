package dev.aicompanion.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionMusicLibrary;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.resources.IoSupplier;
import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * The client's dynamic resource pack for the player's guitar folder: the player's own .ogg files, added to the recordings built into
 * the JAR (those need no pack: their sounds.json is in the JAR). The game's sound engine knows a sound only from a resource pack,
 * so this pack serves a sounds.json generated from the folder — every file there becomes a sound event, a file named like a
 * built-in recording too, though the evening never names it ({@link CompanionMusicLibrary#available()}) — and the files themselves.
 * It is always active (a
 * required pack at the top) and is rebuilt on every resource reload; joining a world reloads the resources when the folder has
 * changed since the sound engine last read it ({@link #folderChanged()}), so a recording put there is read without any command.
 *
 * <p>The folder is read afresh for every request too: the fingerprint of its recordings (their paths, sizes and times) is compared
 * with the one the sound engine read last, so files removed and then put back are seen on the first request, not after a restart.
 */
public final class CompanionMusicPack implements PackResources {
    static final String ID = "aicompanion_music";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NAMESPACE = AICompanionMod.MOD_ID;

    /** The fingerprint of the folder's recordings in the pack the sound engine read last, on a thread of the reload; null before the first. */
    private static volatile String loadedFingerprint;

    private final PackLocationInfo location;
    /** The pack's resource paths of the folder's recordings, by the file they are served from. */
    private final Map<String, Path> files = new LinkedHashMap<>();
    private final byte[] sounds;
    private final byte[] meta;
    /** The fingerprint of the recordings this pack declares; null for a pack over a test's folder. */
    private final String fingerprint;

    public CompanionMusicPack(PackLocationInfo location) { this(location, CompanionMusicLibrary.folder(), true); }

    /** The same pack over a given folder: the tests build it over a folder of their own, and it does not remember it as the player's. */
    public CompanionMusicPack(PackLocationInfo location, Path folder) { this(location, folder, false); }

    private CompanionMusicPack(PackLocationInfo location, Path folder, boolean playerFolder) {
        this.location = location;
        ensureFolder(folder);
        JsonObject root = new JsonObject();
        StringBuilder fingerprint = new StringBuilder();
        for (CompanionMusicLibrary.Track track : CompanionMusicLibrary.scan(folder)) {
            String path = "sounds/" + track.soundId().substring(NAMESPACE.length() + 1) + ".ogg";
            Path file = folder.resolve(track.file());
            files.put(path, file);
            fingerprint.append(track.file()).append(':').append(sizeAndTime(file)).append(';');
            JsonObject sound = new JsonObject();
            sound.addProperty("name", track.soundId());
            sound.addProperty("stream", true);
            JsonArray sounds = new JsonArray();
            sounds.add(sound);
            JsonObject entry = new JsonObject();
            entry.add("sounds", sounds);
            entry.addProperty("subtitle", "subtitles.aicompanion.guitar");
            root.add(track.soundId().substring(NAMESPACE.length() + 1), entry);
        }
        this.fingerprint = playerFolder ? fingerprint.toString() : null;
        this.sounds = root.toString().getBytes(StandardCharsets.UTF_8);
        int format = SharedConstants.getCurrentVersion().getPackVersion(PackType.CLIENT_RESOURCES);
        JsonObject pack = new JsonObject();
        pack.addProperty("pack_format", format);
        pack.addProperty("description", "AI Companion: музыка из папки");
        JsonObject description = new JsonObject();
        description.add("pack", pack);
        this.meta = description.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** The size and modification time of a recording, so a file replaced in place is not taken for the one the pack declared. */
    private static String sizeAndTime(Path file) {
        try {
            return Files.size(file) + "@" + Files.getLastModifiedTime(file).toMillis();
        } catch (IOException unreadable) {
            return "?";
        }
    }

    /** The fingerprint of every recording the folder holds now, read afresh. */
    private static String fingerprint(Path folder) {
        StringBuilder fingerprint = new StringBuilder();
        for (CompanionMusicLibrary.Track track : CompanionMusicLibrary.scan(folder))
            fingerprint.append(track.file()).append(':').append(sizeAndTime(folder.resolve(track.file()))).append(';');
        return fingerprint.toString();
    }

    /**
     * Whether the player's folder holds recordings the sound engine has not read, has lost some, or has one replaced: joining
     * a world then reloads the resources, so what was put there is heard without a command.
     */
    public static boolean folderChanged() {
        return !fingerprint(CompanionMusicLibrary.folder()).equals(loadedFingerprint);
    }

    /**
     * A request for another tune reads the folder afresh on this client too: when it has changed since the sound engine read it, the
     * resources are reloaded before the request is sent, so a recording put there while the game runs — or put back after the folder
     * was emptied — is one the sound engine knows and is heard without pressing F3+T. Nothing is done when the folder is as the pack
     * last read it.
     */
    public static CompletableFuture<Void> refreshForRequest() {
        if (!folderChanged()) return CompletableFuture.completedFuture(null);
        return Minecraft.getInstance().reloadResourcePacks();
    }

    /**
     * The folder is made on the first start, and the note in it is brought up to this build's text on every start: an upgraded
     * player would otherwise keep a note that still speaks of what this build no longer has.
     */
    private static void ensureFolder(Path folder) {
        try {
            Files.createDirectories(folder);
            Path note = folder.resolve("README.txt");
            if (!Files.isRegularFile(note) || !CompanionMusicLibrary.FOLDER_README.equals(Files.readString(note, StandardCharsets.UTF_8)))
                Files.writeString(note, CompanionMusicLibrary.FOLDER_README, StandardCharsets.UTF_8);
        } catch (IOException error) {
            LOGGER.warn("AI Companion: cannot make the guitar folder {}: {}", folder, error.toString());
        }
    }

    @Override public IoSupplier<InputStream> getRootResource(String... path) {
        return path.length == 1 && "pack.mcmeta".equals(path[0]) ? () -> new ByteArrayInputStream(meta) : null;
    }

    @Override public IoSupplier<InputStream> getResource(PackType type, ResourceLocation id) {
        if (type != PackType.CLIENT_RESOURCES || !NAMESPACE.equals(id.getNamespace())) return null;
        if ("sounds.json".equals(id.getPath())) {
            // Only the sound engine asks for it. The game's resource pack screen builds this pack too, and that loads nothing.
            if (fingerprint != null) loadedFingerprint = fingerprint;
            return () -> new ByteArrayInputStream(sounds);
        }
        Path file = files.get(id.getPath());
        return file == null ? null : IoSupplier.create(file);
    }

    @Override public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
        if (type != PackType.CLIENT_RESOURCES || !NAMESPACE.equals(namespace) || !(path.isEmpty() || "sounds".equals(path))) return;
        for (Map.Entry<String, Path> entry : files.entrySet())
            output.accept(ResourceLocation.fromNamespaceAndPath(NAMESPACE, entry.getKey()), IoSupplier.create(entry.getValue()));
    }

    @Override public Set<String> getNamespaces(PackType type) { return Set.of(NAMESPACE); }

    @Override @SuppressWarnings("unchecked")
    public <T> T getMetadataSection(MetadataSectionSerializer<T> serializer) {
        if (serializer != PackMetadataSection.TYPE) return null;
        int format = SharedConstants.getCurrentVersion().getPackVersion(PackType.CLIENT_RESOURCES);
        return (T) new PackMetadataSection(Component.literal("AI Companion: музыка из папки"), format, Optional.empty());
    }

    @Override public PackLocationInfo location() { return location; }

    @Override public void close() { }
}
