package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionBubbleTurns;
import dev.aicompanion.client.CompanionBubbleTurns.Kind;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Which line the bubble above him shows, for how long, how a long one is cut and where the bubble stands: the client's rules with
 * the client's ticks fed by hand. The wrapping itself needs the game's font and is checked by eye.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSpeechBubbleTests {
    @GameTest(template = "empty")
    public static void aLineStaysAsItsVoiceOrItsLengthSays(GameTestHelper h) {
        h.assertTrue(CompanionBubbleTurns.reading(1) == 40 && CompanionBubbleTurns.reading(33) == 40, "A short line is 2 s");
        h.assertTrue(CompanionBubbleTurns.reading(100) == 120, "100 characters: " + CompanionBubbleTurns.reading(100));
        h.assertTrue(CompanionBubbleTurns.reading(133) == 160 && CompanionBubbleTurns.reading(600) == 160, "A long line is 8 s");
        h.assertTrue(OpenRouterConfig.SPEECH_BUBBLE.getDefault(), "The bubble is on unless turned off");

        var turns = new CompanionBubbleTurns<String>();
        turns.add(Kind.REPLY, "", "без голоса", 100, "silent", false);
        shows(h, turns, 1, "silent");
        shows(h, turns, 120, "silent");
        shows(h, turns, 121, null);

        var voiced = turns.add(Kind.REPLY, "a", "долгая", 10, "long", true);
        shows(h, turns, 200, "long");
        turns.sounding("a", "долгая");
        shows(h, turns, 600, "long");
        turns.ended(voiced);
        shows(h, turns, 601, null);

        // A short voice does not blink the bubble: it stays its two seconds.
        var shortVoice = turns.add(Kind.REPLY, "b", "Ай!", 3, "ouch", true);
        shows(h, turns, 700, "ouch");
        turns.sounding("b", "Ай!");
        turns.ended(shortVoice);
        shows(h, turns, 739, "ouch");
        shows(h, turns, 740, null);

        // Synthesis slower than 8 s: the bubble goes and comes back with the sound.
        turns.add(Kind.REPLY, "c", "поздний", 10, "late", true);
        shows(h, turns, 1000, "late");
        shows(h, turns, 1159, "late");
        shows(h, turns, 1160, null);
        turns.sounding("c", "поздний");
        shows(h, turns, 1200, "late");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void repliesTakeTurnsAsTheVoiceQueueDoes(GameTestHelper h) {
        var turns = new CompanionBubbleTurns<String>();
        // The same trace for the model's reply and the summary of its work: the spoken text tells them apart.
        var first = turns.add(Kind.REPLY, "t", "иду", 200, "first", true);
        var second = turns.add(Kind.REPLY, "t", "пришёл", 200, "second", true);
        turns.sounding("t", "иду");
        shows(h, turns, 1, "first");
        shows(h, turns, 500, "first");
        turns.ended(first);
        shows(h, turns, 501, "second");
        turns.sounding("t", "пришёл");
        turns.ended(second);
        shows(h, turns, 502, "second");

        turns.clear();
        turns.add(Kind.REPLY, "", "раз", 200, "read", false);
        var next = turns.add(Kind.REPLY, "n", "два", 3, "next", true);
        shows(h, turns, 1000, "read");
        shows(h, turns, 1159, "read");
        shows(h, turns, 1160, "next");
        turns.ended(next);
        shows(h, turns, 1200, null);

        turns.add(Kind.REPLY, "", "раз", 200, "read", false);
        turns.add(Kind.REPLY, "n", "два", 3, "next", true);
        shows(h, turns, 2000, "read");
        turns.sounding("n", "два");
        shows(h, turns, 2001, "next");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aWarningGoesOverSpeechAndTheFillerOnlyFillsSilence(GameTestHelper h) {
        var turns = new CompanionBubbleTurns<String>();
        var speech = turns.add(Kind.REPLY, "a", "рассказ", 200, "speech", true);
        turns.sounding("a", "рассказ");
        shows(h, turns, 1, "speech");
        turns.add(Kind.WARNING, "w", "Крипер!", 7, "creeper", true);
        shows(h, turns, 2, "creeper");
        turns.ended(speech);
        var newer = turns.add(Kind.WARNING, "w2", "Сзади!", 6, "behind", true);
        shows(h, turns, 3, "behind");
        turns.ended(newer);
        // The cut reply is read out by its length from its first show, and the older warning is gone.
        shows(h, turns, 43, "speech");
        shows(h, turns, 161, null);

        var filler = turns.add(Kind.FILLER, "", "Хм", 2, "hm", true);
        shows(h, turns, 200, null); // its sound has not started
        turns.sounding("", "Хм");
        shows(h, turns, 201, "hm");
        turns.ended(filler);
        shows(h, turns, 202, null);
        turns.add(Kind.FILLER, "", "Хм", 2, "hm", true);
        turns.add(Kind.REPLY, "", "ответ", 5, "answer", false);
        shows(h, turns, 300, "answer");
        shows(h, turns, 340, null);

        // Nothing of a world left behind comes back.
        var gone = turns.add(Kind.REPLY, "g", "пока", 4, "gone", true);
        turns.clear();
        turns.sounding("g", "пока");
        turns.ended(gone);
        shows(h, turns, 400, null);

        var sounding = turns.add(Kind.REPLY, "s", "звучит", 6, "sounding", true);
        turns.sounding("s", "звучит");
        for (int i = 1; i <= 6; i++) turns.add(Kind.REPLY, "", "строка", 6, "line" + i, false);
        shows(h, turns, 500, "sounding");
        turns.ended(sounding);
        shows(h, turns, 540, "line4"); // the sounding one was kept, the three oldest silent ones went
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aCutTextEndsWithDotsAndTheBubbleClearsNameAndBar(GameTestHelper h) {
        var lines = List.of("раз", "два,", "три");
        h.assertTrue(CompanionBubbleTurns.fit(lines, 3).equals(lines), "Nothing to cut");
        h.assertTrue(CompanionBubbleTurns.fit(lines, 2).equals(List.of("раз", "два…")), "Cut: " + CompanionBubbleTurns.fit(lines, 2));
        h.assertTrue(CompanionBubbleTurns.fit(List.of("вот… ", "всё"), 1).equals(List.of("вот…")), "Dots are not doubled");

        // His name stays its own size while the bubble grows with the distance: in the bubble's units it spans 13/f..23/f down.
        for (int step = 0; step <= 49; step++) {
            float factor = 0.55F + step * 0.05F;
            for (int width : new int[] {6, 23, 100, 216}) {
                float half = (width / 2F + 1) / factor, top = 13 / factor;
                h.assertTrue(top >= CompanionBubbleTurns.BOTTOM || half <= CompanionBubbleTurns.gap(width),
                        "The body covers the name: width " + width + ", factor " + factor);
                h.assertTrue(top >= CompanionBubbleTurns.TAIL_BOTTOM || half <= CompanionBubbleTurns.tip(width),
                        "The tail covers the name: width " + width + ", factor " + factor);
                // The health bar reaches 18 to each side, the damage numbers 42.
                h.assertTrue(CompanionBubbleTurns.tip(width) > 18 && CompanionBubbleTurns.gap(width) > 42, "Over the bar: " + width);
                // Up close the bubble is smaller than him: where it stands in the world is the same, and past the name if moved down.
                float size = factor / 3, drop = 200;
                h.assertTrue(CompanionBubbleTurns.offset(width, factor, size, 0) * size >= CompanionBubbleTurns.gap(width) * factor - 0.01F,
                        "Nearer to him up close: width " + width + ", factor " + factor);
                h.assertTrue(CompanionBubbleTurns.offset(width, factor, size, drop) * size >= width / 2F + 1,
                        "Moved down over the name: width " + width + ", factor " + factor);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aTallBubbleStaysOnScreenAndGoesToTheFreeSide(GameTestHelper h) {
        h.assertTrue(CompanionBubbleTurns.drop(50, 1F, 0.01F) == 0, "It fits");
        h.assertTrue(CompanionBubbleTurns.drop(50, 0.25F, 0.01F) == 25, "The top is brought to the screen's edge");
        h.assertTrue(Math.abs(CompanionBubbleTurns.drop(50, -5F, 0.01F) - 135) < 0.01F, "Never below the top of his head");

        h.assertTrue(CompanionBubbleTurns.side(0, 0, 10) == 1, "Right of him");
        h.assertTrue(CompanionBubbleTurns.side(0, 3, 10) == -1, "He is in the right part of the screen");
        h.assertTrue(CompanionBubbleTurns.side(0, 0, -10) == 0, "Not chosen while he is behind");
        h.assertTrue(CompanionBubbleTurns.side(1, 4, 10) == 1 && CompanionBubbleTurns.side(-1, -4, 10) == -1, "A small turn keeps it");
        h.assertTrue(CompanionBubbleTurns.side(1, 5, 10) == -1 && CompanionBubbleTurns.side(-1, -5, 10) == 1, "Off its edge it goes over");
        h.assertTrue(CompanionBubbleTurns.side(1, 5, -10) == 1, "Behind, it keeps its side");
        h.succeed();
    }

    private static void shows(GameTestHelper h, CompanionBubbleTurns<String> turns, long now, String expected) {
        var line = turns.current(now);
        String shown = line == null ? null : line.payload();
        h.assertTrue(java.util.Objects.equals(shown, expected), "At tick " + now + ": " + shown + ", not " + expected);
    }
}
