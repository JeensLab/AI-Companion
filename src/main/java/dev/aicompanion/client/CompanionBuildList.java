package dev.aicompanion.client;

import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionBuildSummary;
import dev.aicompanion.entity.CompanionBuildSummary.Who;
import dev.aicompanion.entity.CompanionFoundation;
import dev.aicompanion.entity.CompanionVillageBuildings;
import dev.aicompanion.entity.CompanionVillageBuildings.Building;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.ToIntFunction;

import static dev.aicompanion.client.settings.CompanionMenuStyle.ACCENT;
import static dev.aicompanion.client.settings.CompanionMenuStyle.INK;
import static dev.aicompanion.client.settings.CompanionMenuStyle.MUTED;

/**
 * The catalogue and material rows of the build window, and the pure text fitting that draws them. Kept apart from the
 * screen so a server GameTest can check the grouping and the list arithmetic without a client.
 */
final class CompanionBuildList {
    private static final int PLAYER_MATERIAL = 0xffffca73;
    private static final Map<String, String> KIND_NAMES = Map.of("дом", "Стандартные дома", "кузница", "Кузницы", "храм", "Храмы", "башня", "Башни", "стена", "Стены", "сарай", "Сараи", "мостик", "Мосты");

    record Line(String name, String label, String value, ItemStack icon, int color, String hint) {
        static Line heading(String label, int color) { return new Line(null, label, "", ItemStack.EMPTY, color, ""); }
        static Line dimensionsHeading(String label) { return new Line(null, label, "Ш×Г×В", ItemStack.EMPTY, ACCENT, ""); }
    }

    private CompanionBuildList() { }

    static List<Line> catalogueLines(boolean foundationEnabled, String asked) {
        List<Line> lines = new ArrayList<>();
        String group = "";
        for (String name : CompanionVillageBuildings.menu(foundationEnabled, asked)) {
            if (isFoundation(name)) {
                lines.add(Line.heading("Конструкции", ACCENT));
                lines.add(new Line(name, "Фундамент", "", ItemStack.EMPTY, INK, ""));
                continue;
            }
            Building building = CompanionVillageBuildings.find(name);
            int tier = CompanionVillageBuildings.HOMES.indexOf(building) + 1;
            if (tier == 1) lines.add(Line.dimensionsHeading("Дома по уровням"));
            if (tier == 0 && !group.equals(building.kind())) {
                group = building.kind();
                String heading = KIND_NAMES.getOrDefault(group, display(group));
                lines.add("дом".equals(group) ? Line.dimensionsHeading(heading) : Line.heading(heading, ACCENT));
            }
            String label = tier == 0 ? display(name) : tier + ". " + building.englishName();
            lines.add(new Line(name, label, dimensions(building), ItemStack.EMPTY, INK, ""));
        }
        return List.copyOf(lines);
    }

    static List<Line> materialLines(List<CompanionBuildSummary.Row> rows, boolean chest) {
        return materialLines(rows, chest, CompanionIdentity.cleanName(OpenRouterConfig.COMPANION_NAME.get()));
    }

    static List<Line> materialLines(List<CompanionBuildSummary.Row> rows, boolean chest, String companion) {
        if (rows == null) return List.of(Line.heading("Материалы недоступны", MUTED));
        List<Line> lines = new ArrayList<>();
        String destination = CompanionIdentity.DEFAULT_NAME.equalsIgnoreCase(companion)
                ? "Положи в сумку Олега" : "Положи в сумку компаньона";
        addMaterials(lines, rows, Who.PLAYER, chest ? "В сундук или в сумку" : destination, PLAYER_MATERIAL, companion, chest);
        addMaterials(lines, rows, Who.COMPANION, companion + " добудет", ACCENT, companion, chest);
        addMaterials(lines, rows, Who.COVERED, chest ? "Уже есть" : "Уже в сумке", MUTED, companion, chest);
        return List.copyOf(lines);
    }

    private static void addMaterials(List<Line> lines, List<CompanionBuildSummary.Row> rows, Who who, String label, int color, String companion, boolean chest) {
        var group = rows.stream().filter(row -> row.who() == who).toList();
        if (group.isEmpty()) return;
        lines.add(Line.heading(label, color));
        for (var row : group) {
            ItemStack icon = new ItemStack(row.item());
            lines.add(new Line(null, icon.getHoverName().getString(), row.have() + " / " + row.need(), icon, INK, row.hint(companion, chest)));
        }
    }

    static String dimensions(Building building) {
        return building.width() + "×" + building.depth() + "×" + building.height();
    }

    static String display(String name) { return name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1); }

    static boolean isFoundation(String name) { return CompanionFoundation.NAME.equals(name); }

    /** A label that fits the room; the trailing number that tells two names apart stays visible. */
    static String fit(String label, int room, ToIntFunction<String> width, BiFunction<String, Integer, String> plainSubstr) {
        if (width.applyAsInt(label) <= room) return label;
        int lastWord = label.lastIndexOf(' ');
        String end = lastWord >= 0 && lastWord + 1 < label.length() && Character.isDigit(label.charAt(lastWord + 1))
                ? "…" + label.substring(lastWord) : "…";
        return plainSubstr.apply(label, Math.max(0, room - width.applyAsInt(end))) + end;
    }
}
