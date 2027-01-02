package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.settings.CompanionNumberInput;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionNumberInputTests {

    /**
     * Idea NUMIN (#105): a number setting takes what is typed instead of a cycle of ready values. Only a whole number in the
     * setting's own range of the config is kept; «-5», «3.5», «abc», an empty field, 93 past the radius' 32 and a number too
     * long for an int are not, and do not throw.
     */
    @GameTest(template = "empty")
    public static void aNumberSettingKeepsOnlyAWholeNumberInItsRange(GameTestHelper h) {
        var radius = OpenRouterConfig.PICK_UP_RADIUS;
        h.assertTrue(CompanionNumberInput.min(radius) == 4 && CompanionNumberInput.max(radius) == 32,
                "The pick-up radius no longer reads 4–32 from the config: " + CompanionNumberInput.min(radius) + "–" + CompanionNumberInput.max(radius));
        for (String kept : new String[]{"4", "16", "32", "08"}) {
            h.assertTrue(CompanionNumberInput.parse(kept, radius).isPresent(), "A valid radius is not kept: «" + kept + "»");
        }
        h.assertTrue(CompanionNumberInput.parse("16", radius).getAsInt() == 16, "16 is not read as 16");
        for (String refused : new String[]{"93", "3", "33", "-5", "3.5", "abc", "", " 16", "16 ", "+16", "99999999999", "１６"}) {
            h.assertTrue(CompanionNumberInput.parse(refused, radius).isEmpty(), "A wrong radius is kept: «" + refused + "»");
        }
        // Zero switches his own fishing off, so it stays in that setting's range.
        h.assertTrue(CompanionNumberInput.parse("0", OpenRouterConfig.FISHING_LEISURE_MINUTES).getAsInt() == 0,
                "Zero no longer switches his own fishing off");
        // Typed a key at a time, «93» passes through «9», which is a valid voice distance (8–64): the wrong whole must not
        // leave that half saved, so a wrong field brings the value the screen opened with back.
        var voice = OpenRouterConfig.VOICE_DISTANCE;
        h.assertTrue(CompanionNumberInput.kept("9", voice, 32) == 9 && CompanionNumberInput.kept("93", voice, 32) == 32
                        && CompanionNumberInput.kept("", voice, 32) == 32 && CompanionNumberInput.kept("48", voice, 32) == 48,
                "A wrong field does not bring back the value the screen opened with");
        h.succeed();
    }

    /**
     * «Дальность поиска» is typed: every whole number in 16..128 is taken as itself — 40 and 100, the numbers a cycle of
     * 16/32/64/128 never gave — and nothing else is: empty, spaces, letters, a decimal point, a number under or over the
     * range. A refused field brings back the value the screen opened with (CompanionNumberInput.kept), so a wrong number
     * never reaches the config. This is the search-radius half of the settings test from #337, adapted to the live field:
     * the field does not trim, so « 64 » and «64 » are refused too.
     */
    @GameTest(template = "empty")
    public static void theSearchRadiusIsTypedAsAWholeNumberInItsOwnRange(GameTestHelper h) {
        var radius = OpenRouterConfig.SEARCH_RADIUS;
        h.assertTrue(CompanionNumberInput.min(radius) == 16 && CompanionNumberInput.max(radius) == 128,
                "The search radius no longer reads 16–128 from the config: " + CompanionNumberInput.min(radius) + "–" + CompanionNumberInput.max(radius));
        for (int r = 16; r <= 128; r++) {
            int typed = r;
            h.assertTrue(CompanionNumberInput.parse(Integer.toString(typed), radius).orElse(-1) == typed,
                    "The typed number " + typed + " is refused or read as another");
        }
        h.assertTrue(CompanionNumberInput.parse("40", radius).orElse(-1) == 40, "40, typed, is not taken as 40");
        h.assertTrue(CompanionNumberInput.parse("100", radius).orElse(-1) == 100, "100, typed, is not taken as 100");
        // «93» passes through a valid «9» when typed a key at a time: a wrong whole must not leave that half saved.
        h.assertTrue(CompanionNumberInput.kept("64", radius, 32) == 64 && CompanionNumberInput.kept(" 64 ", radius, 32) == 32
                        && CompanionNumberInput.kept("15", radius, 32) == 32 && CompanionNumberInput.kept("129", radius, 32) == 32,
                "A wrong search radius does not bring back the value the screen opened with");
        for (String refused : new String[]{"", "   ", "15", "129", "0", "-32", "abc", "64.0", "4 0", "1e2", "1000", " 64 ", "64 "}) {
            h.assertTrue(CompanionNumberInput.parse(refused, radius).isEmpty(), "A wrong search radius is kept: «" + refused + "»");
        }
        h.succeed();
    }
}
