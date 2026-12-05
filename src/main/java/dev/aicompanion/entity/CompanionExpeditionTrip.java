package dev.aicompanion.entity;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * A trip for ore (spec 1, 9): an expedition whose order names an ore («iron») or any ore ({@link #ANY}), not the diamond goal's dig. It counts every ore
 * the trip brings, says when it is time to go home (the health, the food) and how the trip went; the agenda reads how the last one ended
 * ({@link #endedHome}).
 */
final class CompanionExpeditionTrip {
    /** The item of an order for any ore: «сходи в шахту». */
    static final String ANY = "any";
    static final String DAY = "Прошёл игровой день с начала похода.", FULL_BAG = "Сумка полна, добытое некуда класть.";

    private final CompanionWork w;
    boolean on, any;
    /** The ore blocks this trip broke, by kind: an order counts ore in blocks (mine_ore), whatever a block drops. */
    private final Map<CompanionOre.Kind, Integer> broken = new EnumMap<>(CompanionOre.Kind.class);
    private long work = -1, endedWork = -1;
    private boolean endedHome;
    private String endedWhy = "";

    CompanionExpeditionTrip(CompanionWork w) { this.w = w; }

    /** {@code item}: the order's item; a trip is an order that names an ore or any, not the diamond dig («») nor the way up. */
    void begin(String item) {
        on = !item.isEmpty() && !CompanionExpedition.SURFACE.equals(item);
        any = ANY.equals(item);
        work = w.owner.activeWorkId();
        broken.clear();
    }

    /** An ore block of the kind is broken (its drop may be lost: the block is what an order counts). */
    void broke(CompanionOre.Kind kind) { if (on && kind != null) broken.merge(kind, 1, Integer::sum); }

    /** The blocks of the ore ({@code kind} null: of any ore) the trip of the order {@code workId} broke; 0 for another order. */
    int broke(long workId, CompanionOre.Kind kind) { return workId != work ? 0 : kind == null ? gainedAll() : gained(kind); }

    int gained(CompanionOre.Kind kind) { return broken.getOrDefault(kind, 0); }

    int gainedAll() {
        int all = 0;
        for (CompanionOre.Kind kind : CompanionOre.Kind.values()) all += gained(kind);
        return all;
    }

    /** Why the trip must end now for his own sake (spec 9: health at half, hungry with no food), or null. {@code bag}: the bag is looked through for food this tick. */
    String home(boolean bag) {
        CompanionEntity c = w.owner;
        if (!on) return null;
        if (c.getHealth() <= c.getMaxHealth() / 2) return "Здоровья осталось половина.";
        if (bag && c.satiety <= 0 && c.eatTicks <= 0 && !CompanionEating.hasFood(c)) return "Голоден, а еды нет.";
        return null;
    }

    /** The trip ended: the agenda that sent him reads it by the order's work id. */
    void ended(long workId, boolean home, String why) { endedWork = workId; endedHome = home; endedWhy = why; }

    /** How the order {@code workId} ended, when it was a trip that went home: its reason; null otherwise. */
    String endedHome(long workId) { return workId == endedWork && endedHome ? endedWhy : null; }

    /** The trip's report: all it brings, why it went home, what it saw and could not take. {@code norm}: the trip ended with the ore it was for. */
    String report(boolean norm, String why, CompanionOre.Kind ordered, Map<CompanionOre.Kind, Integer> unbroken) {
        return gains(gains(), any ? null : ordered, "Добыл за поход: ") + " Ушёл из шахты: " + (norm ? "набрал, сколько нужно (" + CompanionAgendaTrip.norm(w.owner, w.requestedCount) + ")." : why) + unbroken(unbroken);
    }

    /** {@code prefix} and «железа 8, ещё угля 12 и редстоуна 5.» — the ordered ore first; {@code ordered} null for any ore. */
    static String gains(Map<CompanionOre.Kind, Integer> gains, CompanionOre.Kind ordered, String prefix) {
        List<String> parts = new ArrayList<>();
        if (ordered != null) parts.add(ordered.genitive + " " + gains.getOrDefault(ordered, 0));
        for (var entry : gains.entrySet()) if (entry.getKey() != ordered && entry.getValue() > 0) parts.add(entry.getKey().genitive + " " + entry.getValue());
        if (parts.stream().allMatch(part -> part.endsWith(" 0"))) return "Руды за поход не добыл.";
        if (ordered != null && parts.size() > 1) return prefix + parts.getFirst() + ", ещё " + join(parts.subList(1, parts.size())) + ".";
        return prefix + join(parts) + ".";
    }

    Map<CompanionOre.Kind, Integer> gains() {
        Map<CompanionOre.Kind, Integer> gains = new EnumMap<>(CompanionOre.Kind.class);
        for (CompanionOre.Kind kind : CompanionOre.Kind.values()) gains.put(kind, gained(kind));
        return gains;
    }

    /** What he saw and could not take: «Видел, но взять нечем: алмазная руда — 2 (нужна железная кирка). Запомнил, где.» */
    static String unbroken(Map<CompanionOre.Kind, Integer> seen) {
        if (seen.isEmpty()) return "";
        List<String> parts = new ArrayList<>();
        for (var entry : seen.entrySet())
            parts.add(entry.getKey().oreName + " — " + entry.getValue() + " (нужна " + (entry.getKey().pickaxe == net.minecraft.world.item.Items.IRON_PICKAXE ? "железная" : "каменная") + " кирка)");
        return " Видел, но взять нечем: " + join(parts) + ". Запомнил, где.";
    }

    static String join(List<String> parts) {
        if (parts.size() <= 1) return String.join("", parts);
        return String.join(", ", parts.subList(0, parts.size() - 1)) + " и " + parts.getLast();
    }
}
