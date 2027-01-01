package dev.aicompanion;

import net.minecraft.SharedConstants;
import net.minecraft.WorldVersion;
import net.neoforged.fml.loading.FMLLoader;

/** The game this build actually runs on, read from the running game so the prompt, the help and the startup line never claim another release. */
public final class GameVersion {
    /** Used only when the running game cannot report its own version yet, e.g. very early loading. */
    private static final String FALLBACK_MINECRAFT = "1.21.1";
    private static final String FALLBACK_NEOFORGE = "unknown";

    /** Policy, not a detected value: this build is a NeoForge mod. */
    public static final String EDITION = "NeoForge";

    private static volatile String minecraft;
    private static volatile String neoforge;

    private GameVersion() {}

    /** The Minecraft release the running game reports, e.g. {@code 1.21.1}; detected once and then reused. */
    public static String minecraft() {
        String version = minecraft;
        if (version == null) minecraft = version = detectMinecraft();
        return version;
    }

    /** The NeoForge build the running game reports, e.g. {@code 21.1.262}; detected once and then reused. */
    public static String neoforge() {
        String version = neoforge;
        if (version == null) neoforge = version = detectNeoForge();
        return version;
    }

    /** The line the model reads with every request: which game it plays and that newer mechanics are not for it. */
    public static String promptRule() {
        return "Игра — Minecraft " + minecraft() + " (" + EDITION + " " + neoforge()
                + "), и это единственная версия: не советуй механики и предметы из более новых версий. ";
    }

    private static String detectMinecraft() {
        try {
            // Fills SharedConstants from the running game's version.json when nothing has done it yet.
            SharedConstants.tryDetectVersion();
            WorldVersion running = SharedConstants.getCurrentVersion();
            String name = running.getName();
            if (name != null && !name.isBlank()) return name;
        } catch (RuntimeException | LinkageError unavailable) {
            // The game has not detected its version yet; the release this build targets is the best answer then.
        }
        return FALLBACK_MINECRAFT;
    }

    private static String detectNeoForge() {
        try {
            String version = FMLLoader.versionInfo().neoForgeVersion();
            if (version != null && !version.isBlank()) return version;
        } catch (RuntimeException | LinkageError unavailable) {
            // Loader metadata is missing; say so instead of claiming a number.
        }
        return FALLBACK_NEOFORGE;
    }
}
