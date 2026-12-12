package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Collections;
import java.util.List;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionScoutingTests {
    @GameTest(template = "empty")
    public static void traderCountsUseTheSpokenFormsInOrderMet(GameTestHelper h) {
        check(h, "farmer", 1, "фермер");
        check(h, "farmer", 2, "2 фермера");
        check(h, "farmer", 5, "5 фермеров");
        for (int n = 11; n <= 14; n++) check(h, "farmer", n, n + " фермеров");
        check(h, "farmer", 21, "21 фермер");
        check(h, "librarian", 22, "22 библиотекаря");
        check(h, "librarian", 25, "25 библиотекарей");
        check(h, CompanionTraders.WANDERING, 2, "2 странствующих торговца");
        check(h, CompanionTraders.WANDERING, 5, "5 странствующих торговцев");
        check(h, "unknown", 3, "3 торговца");
        String list = CompanionScouting.professionList(List.of("mason", "farmer", "mason", "librarian"));
        h.assertTrue(list.equals("2 каменщика, фермер и библиотекарь"), list);
        h.succeed();
    }

    private static void check(GameTestHelper h, String kind, int count, String expected) {
        String actual = CompanionScouting.professionList(Collections.nCopies(count, kind));
        h.assertTrue(actual.equals(expected), "Expected " + expected + ", got " + actual);
    }
}
