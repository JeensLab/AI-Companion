package dev.aicompanion;

/** Shared refusals for actions that need an open world or a loaded companion, so every path says the same words. */
public final class CompanionFailures {
    public static final String WORK_NEEDS_WORLD = "Для работы нужен загруженный мир.";
    public static final String NEEDS_LOADED_WORLD = "Не могу без загруженного мира.";
    public static final String NEEDS_SINGLEPLAYER_WORLD = "Для действий компаньона нужен открытый одиночный мир.";
    public static final String COMPANION_NOT_LOADED = "Компаньон не загружен рядом с тобой.";

    private CompanionFailures() { }
}
