package dev.aicompanion.dream;

import java.util.Locale;

/** Stable keys are shared by the journal, the display blocks and the advancement tree. */
public enum Dream {
    ARCHITECT("sky_heart", "построить город над облаками"),
    TRAVELLER("world_compass", "исследовать все биомы мира"),
    LIBRARIAN("eternal_book", "построить огромную библиотеку"),
    NATURALIST("life_tree", "создать заповедник с двумя просторными лугами"),
    ENGINEER("perpetual_engine", "соединить деревни железной дорогой"),
    COLLECTOR("rarity_prism", "открыть музей редчайших предметов"),
    KING("dawn_crown", "основать собственное королевство");

    private final String artifact;
    private final String wish;

    Dream(String artifact, String wish) {
        this.artifact = artifact;
        this.wish = wish;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }
    public String artifact() { return artifact; }
    public String wish() { return wish; }
}
