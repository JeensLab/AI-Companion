package dev.aicompanion.client;

import java.util.List;

/** Which world the lines of the chat window are from. */
final class CompanionShownWorld {
    private String world;

    /** Another world, or one that cannot be told apart (null), empties the window; the same one again keeps the talk he remembers too. */
    void enter(String entered, List<?> lines) {
        if (entered == null || !entered.equals(world)) lines.clear();
        world = entered;
    }
}
