package dev.aicompanion.entity;

/**
 * Lines said on a walk together: the player in another place, called to keep up, and left behind. One source so every
 * escort order says the same thing.
 */
final class CompanionTravelText {
    static final String APART = "Мы в разных местах. Остановился.";
    static final String KEEP_UP = "Не отставай, жду тебя.";
    static final String LEFT_BEHIND = "Ты отстал, дальше без тебя не пойду. Стою тут.";

    private CompanionTravelText() { }
}
