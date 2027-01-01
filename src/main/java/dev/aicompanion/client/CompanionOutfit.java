package dev.aicompanion.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.aicompanion.AICompanionMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.PngInfo;
import net.neoforged.fml.loading.FMLPaths;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** A profile-local body texture, shared by the portrait and the entity renderer. */
public final class CompanionOutfit {
    public static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "dynamic/outfit");
    public static final String FORMATS = "PNG: скин Minecraft 64×64 или текстура Олега 1254×1254.";
    /** A standard Minecraft skin and Oleg's own texture. */
    public static final int SKIN_SIZE = 64, OLEG_SIZE = 1254;
    public static final int MAX_BYTES = 10 * 1024 * 1024;
    /** Neither the standard head/hat (16) nor Oleg's face (400) is part of an outfit. */
    public static final int SKIN_FACE_HEIGHT = 16, OLEG_FACE_HEIGHT = 400;
    private static boolean loaded;
    private static int textureSize;

    private CompanionOutfit() {}

    /** The saved outfit of this profile: one PNG beside the mod's config. */
    public static Path savedFile() {
        return FMLPaths.CONFIGDIR.get().resolve(AICompanionMod.MOD_ID + "/outfit.png");
    }

    public static boolean active() {
        if (!loaded) {
            loaded = true;
            Path file = savedFile();
            if (Files.isRegularFile(file)) {
                try {
                    apply(read(file));
                } catch (IOException invalid) {
                    AICompanionMod.LOGGER.warn("Could not read the saved companion outfit");
                }
            }
        }
        return textureSize != 0;
    }

    static boolean usesOlegAtlas() { return textureSize == OLEG_SIZE; }

    public static NativeImage read(Path path) throws IOException {
        byte[] bytes;
        try (var input = Files.newInputStream(path)) {
            bytes = input.readNBytes(MAX_BYTES + 1);
        }
        if (bytes.length > MAX_BYTES) throw new IOException("Outfit file is too large");
        PngInfo info = PngInfo.fromBytes(bytes);
        if (info.width() != info.height() || (info.width() != SKIN_SIZE && info.width() != OLEG_SIZE)) {
            throw new IOException("Unsupported outfit dimensions");
        }
        NativeImage image = NativeImage.read(new ByteArrayInputStream(bytes));
        image.fillRect(0, 0, info.width(), info.width() == OLEG_SIZE ? OLEG_FACE_HEIGHT : SKIN_FACE_HEIGHT, 0);
        return image;
    }

    public static NativeImage importFile(Path source) throws IOException {
        return importFile(source, savedFile());
    }

    /** Decodes {@code source} and replaces {@code target} with it atomically; the decoded image keeps the masked head. */
    public static NativeImage importFile(Path source, Path target) throws IOException {
        NativeImage image = read(source);
        try {
            Path folder = target.toAbsolutePath().getParent();
            Files.createDirectories(folder);
            Path temp = Files.createTempFile(folder, ".outfit-", ".png");
            try {
                image.writeToFile(temp);
                try {
                    Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
            return image;
        } catch (IOException | RuntimeException failure) {
            image.close();
            throw failure;
        }
    }

    /** Removes the saved outfit file, if any. */
    public static void removeFile(Path path) throws IOException {
        Files.deleteIfExists(path);
    }

    /** Takes ownership of the decoded image on the render thread. */
    public static void apply(NativeImage image) {
        Minecraft.getInstance().getTextureManager().register(TEXTURE, new DynamicTexture(image));
        textureSize = image.getWidth();
        loaded = true;
    }

    public static void restore() throws IOException {
        removeFile(savedFile());
        Minecraft.getInstance().getTextureManager().release(TEXTURE);
        textureSize = 0;
        loaded = true;
    }
}
