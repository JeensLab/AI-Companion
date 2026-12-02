package dev.aicompanion.entity;

import java.util.List;

/**
 * What he plays when the player asks for standard Minecraft music by name («сыграй из майнкрафта»): the evening picks one of these
 * discs at random, the client plays it from where he sits as it plays any other recording, and its length is the music's, so the
 * evening goes on to the next disc by itself, until another kind of tune is asked for or the evening ends. It is no part of the list the evening normally plays from, the guitar recordings of
 * the JAR and the player's folder ({@link CompanionMusicLibrary}). «Jukebox/Note Blocks» controls the volume.
 */
public final class CompanionTunes {
    /**
     * One vanilla recording: the sound event the client resolves, the title he gives it, its length in ticks and whether it is a
     * cheerful one (he smiles to it). The length is a little shorter than the music, so a tune is not cut off in the middle.
     */
    public record Tune(String soundId, String title, int ticks, boolean cheerful) { }

    /** Music discs, the vanilla music that sounds from a place: mono, positional, and on the «Jukebox/Note Blocks» volume. */
    public static final List<Tune> ALL = List.of(
            new Tune("minecraft:music_disc.cat", "Cat", 3620, true),
            new Tune("minecraft:music_disc.mellohi", "Mellohi", 1880, true),
            new Tune("minecraft:music_disc.stal", "Stal", 2940, false),
            new Tune("minecraft:music_disc.mall", "Mall", 3860, false),
            new Tune("minecraft:music_disc.chirp", "Chirp", 3620, false),
            new Tune("minecraft:music_disc.far", "Far", 3400, false));

    private CompanionTunes() { }
}
