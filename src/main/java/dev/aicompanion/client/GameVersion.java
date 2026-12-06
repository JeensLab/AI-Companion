package dev.aicompanion.client;

/** The one game version this build runs on, said in the prompt and the help so the model does not advise from newer releases. */
public final class GameVersion {
    public static final String VERSION = "1.21.1";
    public static final String EDITION = "NeoForge";

    private GameVersion() {}

    /** The line the model reads with every request: which game it plays and that newer mechanics are not for it. */
    public static String promptRule() {
        return "Игра — Minecraft " + VERSION + " (" + EDITION + "), и это единственная версия: не советуй механики и предметы из более новых версий. ";
    }
}
