package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionBuildList.Line;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBuildListModelTests {
    @GameTest(template = "empty")
    public static void theListModelScrollsRevealsAndTakesRows(GameTestHelper h) {
        var lines = List.of(Line.heading("Дома", 0), new Line("дом", "Дом", "5×5×3", ItemStack.EMPTY, 0, ""),
                new Line("кузница", "Кузница", "4×4×3", ItemStack.EMPTY, 0, ""), Line.heading("Прочее", 0),
                new Line("башня", "Башня", "3×3×6", ItemStack.EMPTY, 0, ""));
        var model = new CompanionBuildListModel(lines, true);
        h.assertTrue(model.indexOf("кузница") == 2 && model.indexOf("нет") == -1, "The index lookup differs");
        h.assertTrue(model.top(1) == 14 && model.top(2) == 38 && model.top(3) == 62, "The choosing row tops differ");
        model.setHeight(40);
        h.assertTrue(model.maxScroll() == model.top(lines.size()) - 40 && model.hasBar(), "The scroll range is wrong");
        model.scrollBy(1000);
        h.assertTrue(model.offset() == model.maxScroll(), "Scrolling did not clamp at the end");
        model.setLines(lines, true);
        h.assertTrue(model.offset() == 0, "Replacing with reset did not return to the top");
        model.reveal("башня");
        h.assertTrue(model.offset() > 0, "Reveal did not scroll a hidden row into view");
        model.setLines(lines, true);
        h.assertTrue(model.rowAt(0) == lines.getFirst(), "The first row was not the heading");
        h.assertTrue(model.rowAt(20) == lines.get(1), "The building row at 20 is wrong: " + model.rowAt(20));
        h.assertTrue(model.rowAt(1000) == null, "A click past the list took a row");
        model.setHeight(30);
        model.startDrag(20);
        model.dragTo(0);
        h.assertTrue(model.scroll() == 0 && model.draggingBar(), "A drag to the top did not scroll to zero");
        h.assertTrue(model.stopDrag() && !model.draggingBar(), "The drag did not stop");
        h.succeed();
    }
}
