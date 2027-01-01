package dev.aicompanion.client;

import com.mojang.blaze3d.platform.NativeImage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** The outfit PNG: the 10 MB cap, the two allowed sizes, the head mask, the atomic import and removal. */
public final class OutfitFilesCheck {
    private OutfitFilesCheck() {}

    public static void run() throws Exception {
        tooLargeAndWrongSizedOutfitsAreRefused();
        theHeadAndHatAreMaskedForBothSizes();
        importReplacesTheTargetAndRemoveDeletesIt();
    }

    private static void tooLargeAndWrongSizedOutfitsAreRefused() throws Exception {
        Path dir = Files.createTempDirectory("aicompanion-outfit-");
        try {
            Path large = dir.resolve("large.png");
            Files.write(large, new byte[CompanionOutfit.MAX_BYTES + 1]);
            check(refused(large), "A file over 10 MB is accepted");
            Path small = dir.resolve("small.png");
            Files.write(small, png(CompanionOutfit.SKIN_SIZE / 2));
            check(refused(small), "A 32×32 PNG is accepted");
            Path wide = dir.resolve("wide.png");
            Files.write(wide, png(CompanionOutfit.SKIN_SIZE, CompanionOutfit.SKIN_SIZE / 2));
            check(refused(wide), "A 64×32 PNG is accepted");
            Path missing = dir.resolve("missing.png");
            check(refused(missing), "A missing file is accepted");
        } finally {
            deleteTree(dir);
        }
    }

    private static void theHeadAndHatAreMaskedForBothSizes() throws Exception {
        Path dir = Files.createTempDirectory("aicompanion-outfit-");
        try {
            Path skin = dir.resolve("skin.png");
            Files.write(skin, png(CompanionOutfit.SKIN_SIZE));
            try (NativeImage image = CompanionOutfit.read(skin)) {
                check(image.getWidth() == CompanionOutfit.SKIN_SIZE && image.getHeight() == CompanionOutfit.SKIN_SIZE, "The 64×64 skin changed size");
                check(image.getPixelRGBA(0, 0) == 0 && image.getPixelRGBA(8, CompanionOutfit.SKIN_FACE_HEIGHT - 1) == 0,
                        "The standard head/hat is not masked");
                check(image.getPixelRGBA(8, CompanionOutfit.SKIN_FACE_HEIGHT) != 0, "The body is masked too");
            }
            Path oleg = dir.resolve("oleg.png");
            Files.write(oleg, png(CompanionOutfit.OLEG_SIZE));
            try (NativeImage image = CompanionOutfit.read(oleg)) {
                check(image.getWidth() == CompanionOutfit.OLEG_SIZE && image.getHeight() == CompanionOutfit.OLEG_SIZE, "The 1254×1254 texture changed size");
                check(image.getPixelRGBA(0, 0) == 0 && image.getPixelRGBA(8, CompanionOutfit.OLEG_FACE_HEIGHT - 1) == 0,
                        "Oleg's face is not masked");
                check(image.getPixelRGBA(8, CompanionOutfit.OLEG_FACE_HEIGHT) != 0, "The body is masked too");
            }
        } finally {
            deleteTree(dir);
        }
    }

    private static void importReplacesTheTargetAndRemoveDeletesIt() throws Exception {
        Path dir = Files.createTempDirectory("aicompanion-outfit-");
        try {
            Path source = dir.resolve("source.png");
            Files.write(source, png(CompanionOutfit.SKIN_SIZE));
            Path target = dir.resolve("nested/outfit.png");
            try (NativeImage imported = CompanionOutfit.importFile(source, target)) {
                check(imported.getWidth() == CompanionOutfit.SKIN_SIZE && Files.isRegularFile(target), "The import did not write the target");
            }
            List<Path> left;
            try (var entries = Files.list(target.getParent())) { left = entries.toList(); }
            check(left.equals(List.of(target)), "The import left temporary files: " + left);
            Files.write(source, png(CompanionOutfit.OLEG_SIZE));
            try (NativeImage replaced = CompanionOutfit.importFile(source, target)) {
                check(replaced.getWidth() == CompanionOutfit.OLEG_SIZE && Files.isRegularFile(target), "The second import did not replace the target");
            }
            CompanionOutfit.removeFile(target);
            check(!Files.exists(target), "removeFile kept the outfit file");
            CompanionOutfit.removeFile(target);
            check(!Files.exists(target), "Removing a missing outfit failed");
        } finally {
            deleteTree(dir);
        }
    }

    private static void check(boolean right, String wrong) { if (!right) throw new AssertionError("Outfit: " + wrong); }

    private static boolean refused(Path path) {
        try (NativeImage image = CompanionOutfit.read(path)) {
            return false;
        } catch (IOException expected) {
            return true;
        }
    }

    private static byte[] png(int size) throws IOException {
        return png(size, size);
    }

    private static byte[] png(int width, int height) throws IOException {
        try (NativeImage image = new NativeImage(width, height, false)) {
            image.fillRect(0, 0, width, height, 0xFFFFFFFF);
            return image.asByteArray();
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (var walk = Files.walk(dir)) {
            for (Path path : walk.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }
}
