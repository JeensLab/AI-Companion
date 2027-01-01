package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionBuildList.Line;
import dev.aicompanion.entity.CompanionBuildSummary.Row;
import dev.aicompanion.entity.CompanionBuildSummary.Who;
import dev.aicompanion.entity.CompanionVillageBuildings;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBuildListTests {
    private static final String COMPANION = "Олег";

    @GameTest(template = "empty")
    public static void catalogueAndMaterialsGroupIntoTheKnownRows(GameTestHelper h) {
        var building = CompanionVillageBuildings.all().getFirst();
        h.assertTrue(CompanionBuildList.dimensions(building).equals(building.width() + "×" + building.depth() + "×" + building.height()),
                "The dimensions line differs");
        h.assertTrue("Дом".equals(CompanionBuildList.display("дом")), "The display name lost its capital");
        var catalogue = CompanionBuildList.catalogueLines(true, null);
        h.assertTrue(catalogue.stream().anyMatch(line -> CompanionBuildList.isFoundation(line.name()) && "Фундамент".equals(line.label())),
                "The catalogue lacks the foundation row");
        h.assertTrue(catalogue.stream().anyMatch(line -> "Дома по уровням".equals(line.label()) && "Ш×Г×В".equals(line.value())),
                "The catalogue lacks the dimensions heading");
        h.assertTrue(catalogue.stream().filter(line -> line.name() != null && !CompanionBuildList.isFoundation(line.name()))
                .allMatch(line -> line.value().matches("\\d+×\\d+×\\d+")), "A building row lost its dimensions");

        var rows = List.of(new Row(Items.DIRT, 3, 1, Who.PLAYER), new Row(Items.STONE, 2, 2, Who.COVERED),
                new Row(Items.COBBLESTONE, 4, 0, Who.COMPANION));
        var lines = CompanionBuildList.materialLines(rows, false, COMPANION);
        var dirtName = new ItemStack(Items.DIRT).getHoverName().getString();
        h.assertTrue(lines.getFirst().label().equals("Положи в сумку Олега"), "The player group heading is wrong: " + lines.getFirst());
        h.assertTrue(lines.stream().anyMatch(line -> dirtName.equals(line.label()) && "1 / 3".equals(line.value())
                && line.hint().equals("Положи ещё 2 в сумку компаньона.")), "The player row differs: " + lines);
        h.assertTrue(lines.stream().anyMatch(line -> line.label().equals(COMPANION + " добудет") && line.value().isEmpty()),
                "The companion heading is missing");
        h.assertTrue(lines.stream().anyMatch(line -> "Уже в сумке".equals(line.label())), "The covered heading is missing");
        h.assertTrue(CompanionBuildList.materialLines(null, false, COMPANION).getFirst().label().equals("Материалы недоступны"),
                "No rows did not say the materials are unavailable");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theFitKeepsTheTrailingNumberAndFitsTheRoom(GameTestHelper h) {
        {
            var width = (java.util.function.ToIntFunction<String>) String::length;
            var substr = (java.util.function.BiFunction<String, Integer, String>) (text, room) -> text.substring(0, Math.min(text.length(), Math.max(0, room)));
            h.assertTrue(CompanionBuildList.fit("дом", 3, width, substr).equals("дом"), "A fitting label changed");
            h.assertTrue(CompanionBuildList.fit("стандартный дом", 5, width, substr).equals("стан…"), "A long label was not cut: "
                    + CompanionBuildList.fit("стандартный дом", 5, width, substr));
            h.assertTrue(CompanionBuildList.fit("дом 12", 4, width, substr).equals("… 12"), "The trailing number was lost: "
                    + CompanionBuildList.fit("дом 12", 4, width, substr));
        }
        h.succeed();
    }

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
