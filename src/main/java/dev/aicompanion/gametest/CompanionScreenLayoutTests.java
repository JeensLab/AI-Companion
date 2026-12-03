package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionModelLayout;
import dev.aicompanion.client.CompanionNumberInput;
import dev.aicompanion.client.CompanionSwitchLayout;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Review of PR #158: at 854×480 (427×240 at GUI scale 2) the behaviour screen pages its switches a few rows at a time,
 * as many pages as the rows it adds need; 1920×1080 (960×540) keeps more. Paging is deliberate, and no switch may
 * become unreachable on the smaller screen, however many rows the screen grows. The model settings have their own screen behind the first row of
 * «Поведение»: its switch, fields and reference block must not overlap and must stay reachable at every GUI size too.
 * No client is needed: the geometry is pure arithmetic.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionScreenLayoutTests {
    @GameTest(template = "empty")
    public static void everySwitchStaysReachableAtASmallGui(GameTestHelper h) {
        // The switches the screen adds today, and counts above and below it: the layout must cover any of them.
        for (int rows : new int[]{CompanionSwitchLayout.BEHAVIOUR_ROWS, 1, 12, 45}) {
            for (int height : new int[]{240, 540}) {
                int perPage = CompanionSwitchLayout.perPage(height), pages = CompanionSwitchLayout.pages(rows, height);
                List<Integer> seen = new ArrayList<>();
                for (int page = 0; page < pages; page++) {
                    int from = CompanionSwitchLayout.firstRow(rows, height, page);
                    int onPage = CompanionSwitchLayout.rowsOnPage(rows, height, page);
                    h.assertTrue(onPage >= 1 && onPage <= perPage, "Page " + page + " of " + pages + " holds " + onPage + " rows");
                    int step = CompanionSwitchLayout.step(height, onPage);
                    int y = CompanionSwitchLayout.firstY(CompanionSwitchLayout.top(height), height, onPage);
                    h.assertTrue(y >= CompanionSwitchLayout.HIGHEST_ROW, "A row at height " + height + " covers the title");
                    h.assertTrue(step >= CompanionSwitchLayout.ROW_HEIGHT, "Rows overlap at height " + height);
                    for (int i = 0; i < onPage; i++) {
                        int rowY = y + i * step;
                        h.assertTrue(rowY + CompanionSwitchLayout.ROW_HEIGHT <= CompanionSwitchLayout.bottom(height),
                                "A row at height " + height + " reaches the note");
                        seen.add(from + i);
                    }
                }
                Set<Integer> unique = new HashSet<>(seen);
                h.assertTrue(seen.size() == rows && unique.size() == rows,
                        "Not every switch is reachable at height " + height + " with " + rows + " rows: " + seen);
            }
        }
        // The pages are the rows the screen adds, whatever that number is: a small GUI shows fewer of them at a time than a
        // large one, and a row added to the screen must not break the layout (the loop above proves every row reachable).
        h.assertTrue(CompanionSwitchLayout.perPage(240) < CompanionSwitchLayout.perPage(540),
                "854×480 no longer pages fewer rows at a time than 1920×1080");
        h.assertTrue(CompanionSwitchLayout.pages(12, 240) > CompanionSwitchLayout.pages(12, 540),
                "854×480 no longer takes more pages than 1920×1080");
        h.assertTrue(CompanionSwitchLayout.perPage(240) == 4 && CompanionSwitchLayout.pages(CompanionSwitchLayout.BEHAVIOUR_ROWS, 240) == 10,
                "854×480 no longer pages four rows at a time");
        h.assertTrue(CompanionSwitchLayout.pages(CompanionSwitchLayout.BEHAVIOUR_ROWS, 540) == 3, "1920×1080 no longer keeps three pages");
        int rows = CompanionSwitchLayout.BEHAVIOUR_ROWS;
        h.assertTrue(CompanionSwitchLayout.firstRow(rows, 240, CompanionSwitchLayout.pages(rows, 240)) == 0,
                "A page past the last does not wrap to the first");
        // The model settings left the behaviour screen, but its first row still opens their own screen, on the first page.
        h.assertTrue(CompanionSwitchLayout.MODEL_ENTRY_ROW == 0 && CompanionSwitchLayout.MODEL_ENTRY_LABEL.startsWith("Модель и ответы"),
                "The first row of «Поведение» no longer opens the model screen: " + CompanionSwitchLayout.MODEL_ENTRY_LABEL);
        for (int height : new int[]{240, 360, 480, 540, 1080}) {
            h.assertTrue(CompanionSwitchLayout.firstRow(CompanionSwitchLayout.BEHAVIOUR_ROWS, height, 0) == CompanionSwitchLayout.MODEL_ENTRY_ROW
                            && CompanionSwitchLayout.rowsOnPage(CompanionSwitchLayout.BEHAVIOUR_ROWS, height, 0) >= 1,
                    "The model entry is not on the first page of «Поведение» at height " + height);
        }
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
        int[] heights = {240, 360, 480, 540, 1080};
        int[] widths = {427, 640, 854, 960, 1920};
        for (int size = 0; size < heights.length; size++) {
            int height = heights[size], width = widths[size];
            String where = width + "×" + height;
            int left = CompanionModelLayout.left(width), content = CompanionModelLayout.contentWidth(width);
            int column = CompanionModelLayout.columnWidth(width);
            h.assertTrue(left >= 4 && left + content <= width - 4, "The content column leaves the screen at " + where);
            h.assertTrue(column >= 60 && 2 * column + CompanionModelLayout.COLUMN_GAP <= content,
                    "The two sampling columns do not fit the content column at " + where);
            int switchX = CompanionModelLayout.switchX(width), switchWidth = CompanionModelLayout.switchWidth(width);
            h.assertTrue(switchX >= 4 && switchX + switchWidth <= width - 4, "The thinking switch leaves the screen at " + where);
            int thinkingY = CompanionModelLayout.thinkingY(height);
            h.assertTrue(thinkingY >= 24 && thinkingY + CompanionModelLayout.ROW_HEIGHT <= CompanionModelLayout.labelsY(height),
                    "The thinking switch covers the title or the field labels at " + where);
            int labelsY = CompanionModelLayout.labelsY(height), fieldsY = CompanionModelLayout.fieldsY(height);
            h.assertTrue(labelsY + CompanionModelLayout.LABEL_HEIGHT <= fieldsY, "The field labels overlap the fields at " + where);
            h.assertTrue(fieldsY + CompanionModelLayout.FIELD_HEIGHT <= CompanionModelLayout.hintY(height),
                    "The fields overlap the line under them at " + where);
            h.assertTrue(CompanionModelLayout.hintY(height) + CompanionModelLayout.HINT_LINES * CompanionModelLayout.LINE
                            <= CompanionModelLayout.referenceTop(height),
                    "The line under the fields overlaps the reference block at " + where);
            int referenceTop = CompanionModelLayout.referenceTop(height);
            h.assertTrue(referenceTop + (CompanionModelLayout.REFERENCE.length - 1) * CompanionModelLayout.LINE
                            + CompanionModelLayout.LABEL_HEIGHT <= CompanionModelLayout.referenceBottom(height),
                    "The reference block reaches «Назад» at " + where);
            int backY = CompanionModelLayout.backY(height);
            h.assertTrue(CompanionModelLayout.referenceBottom(height) <= backY && backY + CompanionModelLayout.BACK_HEIGHT <= height - 4,
                    "«Назад» leaves the screen or overlaps the reference block at " + where);
        }
        // The reference block keeps what the owner needs to read there: the limit, both budgets and a rejected value.
        String reference = String.join(" ", CompanionModelLayout.REFERENCE);
        h.assertTrue(reference.contains("90 с") && reference.contains("1024") && reference.contains("4096")
                        && reference.contains("Отклонённое"),
                "The reference block lost the answer limit, the budgets or a rejected value: " + reference);
        h.succeed();
    }
}
