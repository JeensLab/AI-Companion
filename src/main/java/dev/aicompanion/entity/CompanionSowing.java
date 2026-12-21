package dev.aicompanion.entity;

import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * How much one farm_crops order sows, and the report of the field. A number is that many tiles of one crop. Count 0 is all of it:
 * every seed of the crop in the bag, as far as the ground by the water goes («посади всю пшеницу»). «Посади все семена» and «посади
 * всё» take the kinds the bag holds one after another, each looked for and sown as a field of its own (CompanionFarming).
 */
final class CompanionSowing {
    /** farm_crops' items for several kinds: the seeds of the bag; carrots and potatoes as well. */
    static final String SEEDS = "seeds", EVERYTHING = "all";

    private final CompanionFarming f;
    /** The kinds of the order not begun yet, and what the finished ones have in the ground, in words. */
    private final List<CompanionCrops.Kind> left = new ArrayList<>();
    private final List<String> sown = new ArrayList<>();
    private boolean all, several, crowded;
    /** Planted before the kind in hand. */
    private int before;

    CompanionSowing(CompanionFarming f) { this.f = f; }

    /** Sets the kind the order starts with; the problem in words, or null. */
    String begin(String item, int count) {
        all = count == CompanionWork.ALL_CARRIED;
        several = all && (SEEDS.equals(item) || EVERYTHING.equals(item));
        crowded = false;
        before = 0;
        left.clear(); sown.clear();
        if (!several) {
            if (f.kind == null) f.kind = CompanionCrops.Kind.WHEAT;
            return null;
        }
        for (CompanionCrops.Kind kind : CompanionCrops.Kind.values())
            if (EVERYTHING.equals(item) || kind.seed != Items.CARROT && kind.seed != Items.POTATO) left.add(kind);
        f.kind = nextCarried();
        return f.kind != null ? null : EVERYTHING.equals(item) ? "Сажать нечего: в сумке нет ни семян, ни моркови, ни картофеля."
                : "Семян в сумке нет. Дай мне их или попроси посадить пшеницу — наберу с травы.";
    }

    private CompanionCrops.Kind nextCarried() {
        while (!left.isEmpty()) {
            CompanionCrops.Kind kind = left.removeFirst();
            if (f.w.items.countCarried(kind.seed) > 0) return kind;
        }
        return null;
    }

    /** The tiles the order is to have sown once the kind in hand is, on so many tiles of ground found for it. */
    int wanted(int ground) {
        if (!all) return f.wanted;
        int have = f.w.items.countCarried(f.kind.seed);
        // Not a seed of it: the usual field, as with no number said — wheat from the grass, a stem's from the fruit in the bag.
        if (have == 0) return CompanionCrops.DEFAULT_TILES;
        crowded |= have > ground;
        return f.planted + Math.min(have, ground);
    }

    /** No ground for the kind in hand: true when something is sown already and the order goes on, false for the plain refusal. */
    boolean passBy() {
        if (f.planted == 0) return false;
        crowded = true;
        finish();
        return true;
    }

    /** The field of the kind in hand is done: the next kind of the order, else the report of all of it. */
    void finish() {
        if (f.planted > before) sown.add(f.kind.plant + " на " + CompanionFarming.plots(f.planted - before, "грядке", "грядках"));
        CompanionCrops.Kind next = f.bagFull ? null : nextCarried();
        if (next == null) { report(); return; }
        before = f.planted;
        f.again(next);
    }

    private void report() {
        CompanionCrops.Kind kind = f.kind;
        int planted = f.planted, wanted = f.wanted;
        boolean ok = planted >= wanted;
        String text = planted == 0 ? "Ничего не посадил." : (ok ? "Готово: посадил " : "Посадил ") + String.join(", ", sown)
                + (ok ? "" : (several ? ", всего " + planted : "") + " из " + wanted) + (f.tilled > 0 ? " (вскопал " + f.tilled + ")" : "") + ".";
        if (ok) text += " Вырастет не сразу — позови собрать, когда созреет.";
        List<String> why = new ArrayList<>();
        if (f.bagFull) why.add(CompanionFarming.FULL_BAG);
        if (!several && (f.seedShort || f.noSeeds > 0)) why.add(planted == 0 ? cap(kind.lacking) + " не хватило." : cap(kind.lacking) + " хватило только на " + planted + ".");
        String stems = f.byStems > 0 ? " У стеблей тыкв и арбузов не сажаю — там вырастут плоды." : "";
        if (crowded) why.add("Подходящей земли у воды на всё не хватило." + stems);
        else if (!ok && f.found < wanted) why.add("Подходящей земли у воды нашлось только на " + f.found + "." + stems);
        if (f.unreachable > 0) why.add("До " + f.unreachable + " не смог дойти.");
        if (f.unfit > 0) why.add("На " + f.unfit + " слишком темно: там ничего не вырастет.");
        if (f.changed > 0) why.add(f.changed + " изменились по дороге, их пропустил.");
        if (f.grassCut > 0) why.add("Траву рвал ради семян: " + f.grassCut + ".");
        if (f.reused > 0) why.add("Уже вскопанных грядок использовал: " + f.reused + ".");
        if (f.made > 0) why.add("Семян сделал сам: " + f.made + ".");
        f.w.finish(new CompanionActionResult(ok, text + (why.isEmpty() ? "" : " " + String.join(" ", why)) + " В сумке: " + f.w.owner.getStoredItemsSummary() + ".")
                .withEvidence(new CompanionActionResult.Evidence(f.w.taskId, "farm_crops", several ? "" : kind.seedId(), planted, f.w.owner.getUUID(), null, null)));
    }

    private static String cap(String text) { return Character.toUpperCase(text.charAt(0)) + text.substring(1); }
}
