package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionJokeBank.Joke;
import dev.aicompanion.CompanionJokeBank.Theme;
import dev.aicompanion.CompanionJokes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.List;
import java.util.Set;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionJokesTests {
    @GameTest(template = "empty")
    public static void bankReloadKeepsCadenceAndHourlyHistory(GameTestHelper h) {
        var a = new Joke("История первая.", Set.of()); var b = new Joke("История вторая.", Set.of());
        var jokes = new CompanionJokes(); jokes.reloadBank(List.of(a,b)); jokes.reset(0, 0);
        String first = jokes.poll(6000, 5, true, 0);
        h.assertTrue(first != null, "First story missing");
        jokes.reloadBank(List.of(a,b));
        h.assertTrue(jokes.poll(11999, 5, true, 0) == null, "Reload shortened cadence");
        String second = jokes.poll(12000, 5, true, 0);
        h.assertTrue(second != null && !second.equals(first), "Reload lost previous story");
        jokes.reloadBank(List.of()); jokes.reloadBank(List.of(a,b));
        h.assertTrue(jokes.poll(18000, 5, true, 0) == null, "Language/reload lost hourly history");
        jokes.reset(0, 0); h.assertTrue(jokes.poll(6000, 5, true, 0) != null, "World reset retained history");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void weightsUseRecentEventsBeforeLocationAndSelectionIsReproducible(GameTestHelper h) {
        var mine = new Joke("Шахта.", Set.of(Theme.MINE)); var neutral = new Joke("Дорога.", Set.of());
        h.assertTrue(CompanionJokes.weight(mine, Set.of(Theme.MINE), Set.of(Theme.MINE)) == 5
                && CompanionJokes.weight(mine, Set.of(Theme.MINE), Set.of()) == 3
                && CompanionJokes.weight(neutral, Set.of(Theme.MINE), Set.of(Theme.MINE)) == 1, "Incorrect weights");
        var random = new java.util.Random(145); int matched = 0;
        for (int i = 0; i < 1000; i++) {
            var jokes = new CompanionJokes(); jokes.reloadBank(List.of(mine,neutral)); jokes.reset(0,0);
            if ("Шахта.".equals(jokes.poll(1200,1,true,0,Set.of(),Set.of(Theme.MINE),random))) matched++;
        }
        h.assertTrue(matched > 780 && matched < 880, "Weight five was not reflected in draws: " + matched);
        h.succeed();
    }
}
