package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionModelLayout;
import dev.aicompanion.client.settings.CompanionNumberInput;
import dev.aicompanion.entity.CompanionMarkerBoard;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;


@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionScreenLayoutTests {
    /** An emptied coordinate of a marker was saved as 0 and the place was lost: the markers screen saves three typed numbers or nothing. */
    @GameTest(template = "empty")
    public static void anEmptyMarkerCoordinateIsNoZero(GameTestHelper h) {
        h.assertTrue(new BlockPos(12, 64, -7).equals(CompanionMarkerBoard.typed("12", "64", "-7")), "12 64 -7: " + CompanionMarkerBoard.typed("12", "64", "-7"));
        h.assertTrue(BlockPos.ZERO.equals(CompanionMarkerBoard.typed("0", "0", "0")), "A typed zero is a zero");
        for (String[] point : new String[][]{{"", "64", "-7"}, {"12", "", "-7"}, {"12", "64", ""}, {"-", "64", "-7"}, {"", "", ""}})
            h.assertTrue(CompanionMarkerBoard.typed(point[0], point[1], point[2]) == null, "A point out of «" + String.join("», «", point) + "»");
        h.succeed();
    }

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
     * The model screen behind that row: the thinking switch, the two sampling fields, the line under them and the
     * reference block stand one under another; none of them overlaps another, «Назад» or the edge of the screen at the
     * GUI sizes the game allows. 240 is 854×480 at GUI scale 2, 540 is 1920×1080 at scale 2, 1080 is 1920×1080 at scale 1.
     */
    @GameTest(template = "empty")
    public static void modelScreenRowsAreReachableAndDoNotOverlap(GameTestHelper h) {
        for (int[] size : new int[][]{{320, 240}, {400, 240}, {640, 360}, {960, 540}, {1920, 1080}}) {
            var pane = dev.aicompanion.client.settings.CompanionSettingsLayout.fit(size[0], size[1]).contentFrame();
            int height = pane.height(), width = pane.cardsWidth();
            String where = size[0] + "×" + size[1];
            int left = CompanionModelLayout.left(width), content = CompanionModelLayout.contentWidth(width);
            int column = CompanionModelLayout.columnWidth(width);
            h.assertTrue(left >= 0 && left + content <= width, "The content column leaves the screen at " + where);
            h.assertTrue(column >= 60 && 2 * column + CompanionModelLayout.COLUMN_GAP <= content,
                    "The two sampling columns do not fit the content column at " + where);
            int switchX = CompanionModelLayout.switchX(width), switchWidth = CompanionModelLayout.switchWidth(width);
            h.assertTrue(switchX >= 0 && switchX + switchWidth <= width, "The thinking switch leaves the screen at " + where);
            int thinkingY = CompanionModelLayout.thinkingY(height);
            h.assertTrue(pane.y() + thinkingY >= pane.cardsTop() && thinkingY + CompanionModelLayout.ROW_HEIGHT <= CompanionModelLayout.labelsY(height),
                    "The thinking switch leaves the pane or covers the field labels at " + where);
            int labelsY = CompanionModelLayout.labelsY(height), fieldsY = CompanionModelLayout.fieldsY(height);
            h.assertTrue(labelsY + CompanionModelLayout.LABEL_HEIGHT <= fieldsY, "The field labels overlap the fields at " + where);
            h.assertTrue(fieldsY + CompanionModelLayout.FIELD_HEIGHT <= CompanionModelLayout.hintY(height),
                    "The fields overlap the line under them at " + where);
            h.assertTrue(CompanionModelLayout.hintY(height) + CompanionModelLayout.HINT_LINES * CompanionModelLayout.LINE
                            <= CompanionModelLayout.referenceTop(height),
                    "The line under the fields overlaps the reference block at " + where);
            int referenceTop = pane.y() + CompanionModelLayout.referenceTop(height);
            h.assertTrue(referenceTop + 2 * CompanionModelLayout.LINE <= pane.listBottom(),
                    "The scrollable reference cannot show two lines above the footer at " + where);
        }
        // The reference block keeps what the owner needs to read there: the limit, both budgets and a rejected value.
        String reference = String.join(" ", CompanionModelLayout.REFERENCE);
        h.assertTrue(reference.contains("90 с") && reference.contains("1024") && reference.contains("4096")
                        && reference.contains("Отклонённое"),
                "The reference block lost the answer limit, the budgets or a rejected value: " + reference);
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
