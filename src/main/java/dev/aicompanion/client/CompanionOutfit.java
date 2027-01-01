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
    private static final int OLEG_SIZE = 1254;
    private static final int MAX_BYTES = 10 * 1024 * 1024;
    private static boolean loaded;
    private static int textureSize;

    private CompanionOutfit() {}

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve(AICompanionMod.MOD_ID + "/outfit.png");
    }

    public static boolean active() {
        if (!loaded) {
            loaded = true;
            Path file = file();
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

    static NativeImage read(Path path) throws IOException {
        byte[] bytes;
        try (var input = Files.newInputStream(path)) {
            bytes = input.readNBytes(MAX_BYTES + 1);
        }
        if (bytes.length > MAX_BYTES) throw new IOException("Outfit file is too large");
        PngInfo info = PngInfo.fromBytes(bytes);
        if (info.width() != info.height() || (info.width() != 64 && info.width() != OLEG_SIZE)) {
            throw new IOException("Unsupported outfit dimensions");
        }
        NativeImage image = NativeImage.read(new ByteArrayInputStream(bytes));
        // Neither the standard head/hat nor Oleg's face is part of an outfit.
        image.fillRect(0, 0, info.width(), info.width() == OLEG_SIZE ? 400 : 16, 0);
        return image;
    }

    public static NativeImage importFile(Path source) throws IOException {
        NativeImage image = read(source);
        try {
            Path target = file();
            Files.createDirectories(target.getParent());
            Path temp = Files.createTempFile(target.getParent(), ".outfit-", ".png");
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

    /** Takes ownership of the decoded image on the render thread. */
    public static void apply(NativeImage image) {
        Minecraft.getInstance().getTextureManager().register(TEXTURE, new DynamicTexture(image));
        textureSize = image.getWidth();
        loaded = true;
    }

    public static void restore() throws IOException {
        Files.deleteIfExists(file());
        Minecraft.getInstance().getTextureManager().release(TEXTURE);
        textureSize = 0;
        loaded = true;
    }
}
