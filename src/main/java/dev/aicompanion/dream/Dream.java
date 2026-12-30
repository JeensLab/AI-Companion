package dev.aicompanion.dream;

import java.util.Locale;

/** Journal keys stay independent of the localized wish. */
public enum Dream {
    ARCHITECT("построить город над облаками"),
    LIBRARIAN("построить огромную библиотеку"),
    NATURALIST("создать заповедник с двумя просторными лугами"),
    KING("основать собственное королевство");

    private final String wish;

    Dream(String wish) {
        this.wish = wish;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }
    public String wish() { return wish; }
}
