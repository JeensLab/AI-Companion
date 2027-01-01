package dev.aicompanion;

/**
 * Section markers of a work report: the spoken answer keeps the gist before them, the engine line and the failure
 * texts split on the same headers, and the producers write the same words. One place for the markers keeps the
 * reader and the writers from drifting apart.
 */
public final class CompanionReport {
    public static final String KNOWN_PLACES = "Известные места:";
    public static final String IN_BAG = "В сумке:";
    public static final String IN_MY_BAG = "У меня в сумке:";
    public static final String CHAIN = "Цепочка:";
    public static final String COORDINATES = "Координаты:";
    public static final String MATERIALS_SAVED = "Материалы сохранены";
    public static final String NOT_DONE = "Не выполнено:";
    public static final String STOPPED = "План остановлен:";

    /** What {@code speakable} reads aloud: the gist before the first section marker. */
    public static final String SPEECH_SPLIT = String.join("|", KNOWN_PLACES, IN_BAG, IN_MY_BAG, CHAIN, COORDINATES, MATERIALS_SAVED);
    /** What the primary failure line is: the order's own reason before any section marker. */
    public static final String PRIMARY_SPLIT = String.join("|", IN_BAG, IN_MY_BAG, KNOWN_PLACES, CHAIN, COORDINATES, NOT_DONE);

    private CompanionReport() { }
}
