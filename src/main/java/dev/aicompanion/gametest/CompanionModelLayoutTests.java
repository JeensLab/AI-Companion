package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionModelLayout;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionModelLayoutTests {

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
}
