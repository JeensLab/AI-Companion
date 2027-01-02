package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.settings.CompanionSettingsLayout;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSettingsLayoutTests {
    @GameTest(template = "empty")
    public static void settingsHubAndScrollableListsFitAtEveryGuiScale(GameTestHelper h) {
        for (int[] size : new int[][]{{320, 240}, {384, 288}, {427, 240}, {640, 360}, {960, 540}, {1920, 1080}}) {
            var panel = CompanionSettingsLayout.fit(size[0], size[1]);
            var layout = panel.contentFrame();
            h.assertTrue(layout.y() - panel.y() >= 20 && layout.footerY() == panel.footerY(),
                    "Settings header or footer misplaced");
            int portraitWidth = layout.split() - layout.x();
            h.assertTrue(layout.width() - portraitWidth >= 2 * portraitWidth,
                    "The settings pane must keep at least two thirds of the frame");
            float scale = layout.portraitScale();
            h.assertTrue(scale > 0 && 2.2F * scale <= layout.height() - 19, "Portrait leaves the panel vertically");
            h.assertTrue(1.25F * scale + 7 <= layout.split() - layout.x() && layout.split() < layout.cardsX(),
                    "Portrait overlaps the category cards");
            h.assertTrue(layout.cardsWidth() >= 190 && layout.cardStep() >= 26, "Cards too small at " + size[0]);
            h.assertTrue(layout.cardsTop() + 4 * layout.cardStep() - 4 <= layout.listBottom(), "Last advanced card leaves the pane");
            int gap = CompanionSettingsLayout.GAP;
            int rightWidth = layout.cardsWidth() - gap - layout.startCardWidth();
            h.assertTrue(layout.cardsX() - layout.split() == gap
                            && layout.x() + layout.width() - (layout.cardsX() + layout.cardsWidth()) == gap
                            && layout.cardsTop() - layout.y() == gap,
                    "The hub must use the same inset above and beside the cards");
            h.assertTrue(layout.startCardWidth() >= 90 && Math.abs(rightWidth - layout.startCardWidth()) <= 1
                            && layout.startCardHeight() >= 100,
                    "Start cards must fit side by side at " + size[0]);
            int bottom = layout.y() + layout.height();
            h.assertTrue(layout.footerY() - (layout.cardsTop() + layout.startCardHeight()) == gap
                            && bottom - (layout.footerY() + CompanionSettingsLayout.SHORTCUT_HEIGHT) == gap,
                    "The shortcut row must have equal gaps above and below");
            h.assertTrue(layout.backY() - bottom == gap && layout.backY() + CompanionSettingsLayout.OUTER_BUTTON_HEIGHT <= size[1],
                    "Back must sit below the panel and inside the GUI");
            for (boolean search : new boolean[]{true, false}) {
                h.assertTrue(layout.listTop(search) + 4 == layout.cardsTop() + (search ? 24 : 0), "First row is misplaced under the header or search field");
                h.assertTrue(layout.listBottom() - (layout.listTop(search) + 4) >= 30 && layout.footerY() < layout.listBottom() && layout.listBottom() < layout.backY(),
                        "A full card and its scrollbar must fit above Back");
            }
        }
        h.succeed();
    }

    /** The model screen sizes: the shared frame fits each of them and keeps the content above its footer. */
    @GameTest(template = "empty")
    public static void modelScreenFrameFitsEveryGuiSize(GameTestHelper h) {
        for (int[] size : new int[][]{{320, 240}, {400, 240}, {640, 360}, {960, 540}, {1920, 1080}}) {
            var pane = CompanionSettingsLayout.fit(size[0], size[1]).contentFrame();
            h.assertTrue(pane.x() >= 0 && pane.y() >= 0 && pane.x() + pane.width() <= size[0],
                    "The model frame leaves the screen at " + size[0] + "×" + size[1]);
            h.assertTrue(pane.footerY() > pane.cardsTop() && pane.listBottom() <= pane.y() + pane.height(),
                    "The model pane has no room for its content at " + size[0] + "×" + size[1]);
        }
        h.succeed();
    }
}
