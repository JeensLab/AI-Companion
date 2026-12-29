package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Objects;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHeadingCommandTests {
    @GameTest(template = "empty")
    public static void zeroBlocksIsNotAWalkUntilStop(GameTestHelper h) {
        for (String said : List.of("Олег, веди на восток 0 блоков", "пройди 0 шагов на запад", "иди на север 0000",
                "веди на юг 0 метров, пока не найдём деревню"))
            check(h, said, null);
        check(h, "пройди 0 блоков на север, пока я не скажу «стоп»", null);
        check(h, "веди на восток", "companion work walk_heading 0 east");
        check(h, "пройди 1 блок на запад", "companion work walk_heading 1 west");
        check(h, "веди на юг 0500 метров", "companion work walk_heading 500 south");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aMarkerStartingLikeAHeadingKeepsItsName(GameTestHelper h) {
        check(h, "Олег, веди к западне", "companion place lead западня", "западня");
        check(h, "иди к северной", "companion place go северная", "северная");
        check(h, "веди к восточному", "companion place lead восточный", "восточный");
        check(h, "веди к западу", "companion work walk_heading 0 west", "западня");
        check(h, "пойдём в сторону северо-востока", "companion work walk_heading 0 northeast");
        check(h, "иди на юго запад 30 блоков", "companion work walk_heading 30 southwest");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aCarrotIsNotTheSea(GameTestHelper h) {
        for (String noun : List.of("морковь", "лестницу", "курган", "морковку", "водоросли", "рекорд"))
            check(h, "веди на юг, пока не найдём " + noun, null);
        for (String noun : List.of("воду", "озеро", "реку", "море"))
            check(h, "веди на юг, пока не найдём " + noun, "companion work walk_heading 0 south:water");
        check(h, "веди на запад, пока не увидим лес", "companion work walk_heading 0 west:forest");
        check(h, "веди на север, пока не встретим курицу", "companion work walk_heading 0 north:chicken");
        check(h, "веди на северо-запад, пока не встретим коров", "companion work walk_heading 0 northwest:cow");
        check(h, "веди на юго-восток, пока не увидим свинью", "companion work walk_heading 0 southeast:pig");
        check(h, "веди на север, пока не найдём кролика", "companion work walk_heading 0 north:rabbit");
        check(h, "веди на юг, пока не встретим животных", "companion work walk_heading 0 south:animals");
        check(h, "веди на север, пока не найдём джунгли", "companion work walk_heading 0 north:jungle");
        check(h, "веди на восток, пока не найдём овец", "companion work walk_heading 0 east:sheep");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aFutureStopKeepsTheHeading(GameTestHelper h) {
        check(h, "Олег, веди на север, пока я не скажу «стоп»", "companion work walk_heading 0 north");
        check(h, "веди на восток, пока я тебе не скажу стоп", "companion work walk_heading 0 east");
        check(h, "веди на юго-восток, покуда не скажу тебе: «стоп»!", "companion work walk_heading 0 southeast");
        check(h, "Веди на запад, пока я не скажу «Стоп!»", "companion work walk_heading 0 west");
        check(h, "Плыви на восток, пока я не скажу «стоп!», Олег", "companion work row_boat 1 ride:east");
        check(h, "Веди на юг, пока я не скажу «стоп!». Стоп!", "companion stop");
        check(h, "плыви по реке, пока я не скажу «стоп»", "companion work row_boat 1 ride:river");
        check(h, "плыви на запад, пока не скажу «стоп»", "companion work row_boat 1 ride:west");
        check(h, "плыви вдоль берега, пока я не скажу стоп", "companion work row_boat 1 ride:coast");
        check(h, "Стоп! Веди на север, пока я не скажу «стоп»", "companion stop");
        check(h, "плыви на юг, пока я не скажу «стоп». Стоп!", "companion stop");
        check(h, "веди на север, пока не скажу. Стоп!", "companion stop");
        check(h, "веди на север, пока я не скажу «стоп», потом домой", null);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aBoatTripToAMarkerKeepsTheNextOrder(GameTestHelper h) {
        check(h, "Плыви к метке залив. Стоп!", "companion stop");
        check(h, "Плыви к метке залив. Жди там!", null);
        check(h, "Плыви к метке залив стоп", "companion stop");
        check(h, "Плыви к метке «залив стоп»", "companion work row_boat 1 ride:marker:залив стоп");
        check(h, "Плыви к метке «залив» и жди", null);
        check(h, "Плыви к бухте и причаль", null, "бухта");
        check(h, "Плыви к метке залив, потом домой", null, "залив");
        check(h, "Плыви к метке залив, потом домой", null);
        check(h, "Плыви к метке «залив» и причаль", null);
        check(h, "Отвези меня к базе и жди там", null, "база");
        check(h, "Плыви к бухте, жди там", null, "бухта");
        check(h, "Плыви до сада и до базы", null, "сад", "база");
        check(h, "Плыви к метке залив. Стоп!", "companion stop", "залив");
        check(h, "Плыви к бухте", "companion work row_boat 1 ride:marker:бухте", "бухта");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aBoatDestinationExcludesTheAddressAndPoliteEnding(GameTestHelper h) {
        check(h, "Плыви к бухте, пожалуйста", "companion work row_boat 1 ride:marker:бухте", "бухта");
        check(h, "Плыви к бухте, Олег!", "companion work row_boat 1 ride:marker:бухте", "бухта", "олег");
        check(h, "Плыви к метке «северная пристань», пожалуйста!", "companion work row_boat 1 ride:marker:северная пристань", "северная пристань");
        check(h, "Плыви к метке порт Олег", "companion work row_boat 1 ride:marker:порт олег", "порт Олег");
        check(h, "Плыви к метке «Олег 2»", "companion work row_boat 1 ride:marker:олег 2", "олег 2");
        check(h, "Плыви к метке «дальний причал»", "companion work row_boat 1 ride:marker:дальний причал");
        check(h, "Плыви к метке «сад и огород»", "companion work row_boat 1 ride:marker:сад и огород");
        check(h, "Плыви к саду и огороду", "companion work row_boat 1 ride:marker:саду и огороду", "сад", "сад и огород");
        check(h, "Плыви к той горе", "companion work row_boat 1 ride:landmark", "гора");
        h.succeed();
    }

    private static void check(GameTestHelper h, String said, String expected, String... markers) {
        String actual = CompanionLocalCommands.route(said, "Олег", List.of(markers), true);
        h.assertTrue(Objects.equals(expected, actual), "«" + said + "» expected " + expected + ", got " + actual);
    }
}
