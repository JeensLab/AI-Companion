package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionNewYear;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.time.LocalDate;

/** The New Year's Oleg: the hat's dates, the snowball game, the salute and the greeting. No test reads the computer's clock. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionNewYearTests {
    @GameTest(template = "empty")
    public static void theHatIsWornFromTheTwentiethToTheTenth(GameTestHelper h) {
        for (String day : new String[]{"2026-12-20", "2026-12-31", "2027-01-01", "2027-01-10"})
            h.assertTrue(CompanionNewYear.hatSeason(LocalDate.parse(day)), "No hat on " + day);
        for (String day : new String[]{"2026-12-19", "2027-01-11", "2027-07-01", "2026-11-25"})
            h.assertTrue(!CompanionNewYear.hatSeason(LocalDate.parse(day)), "A hat on " + day);
        h.succeed();
    }
}
