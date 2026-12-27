package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * How much one farm_crops order sows, on which ground first, and the report of the field. A number is that many tiles of one crop. Count 0 is all of it:
 * every seed of the crop in the bag, as far as the ground by the water goes («посади всю пшеницу»). «Посади все семена» and «посади
 * всё» take the kinds the bag holds one after another, each looked for and sown as a field of its own (CompanionFarming). A job
 * cut short outside the field still ends with the field's report.
 */
final class CompanionSowing {
    /** farm_crops' items for several kinds: the seeds of the bag; carrots and potatoes as well. */
    static final String SEEDS = "seeds", EVERYTHING = "all";
    /** A bed tilled already and left empty is filled first when it is this near to where the field would begin. */
    private static final int READY = 8;

    private final CompanionFarming f;
    /** The kinds of the order not begun yet, and what the finished ones have in the ground, in words. */
    private final List<CompanionCrops.Kind> left = new ArrayList<>();
    private final List<String> sown = new ArrayList<>();
    /** The kinds whose seeds ran out on the way, each said by its own name. */
    private final List<String> ranOut = new ArrayList<>();
    /** The tiles given up in this order (no way to them, too dark, changed): the next kind does not try them again. */
    final Set<BlockPos> givenUp = new HashSet<>();
    /** The order is all of it (count 0), not a number of tiles. */
    boolean all;
    private boolean several, crowded;
    /** Planted before the kind in hand, what the finished kinds were short of, and planted when a hoe was last needed. */
    private int before, missed, plantedAtHoe;

    CompanionSowing(CompanionFarming f) { this.f = f; }

    /** Sets the kind the order starts with; the problem in words, or null. */
    String begin(String item, int count) {
        all = count == CompanionWork.ALL_CARRIED;
        several = all && (SEEDS.equals(item) || EVERYTHING.equals(item));
        crowded = false;
        before = missed = plantedAtHoe = 0;
        left.clear(); sown.clear(); ranOut.clear(); givenUp.clear();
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

    /** The ground as he takes it from this tile on: the farmland that waits for a crop, then what he has to till, the nearest first in both. */
    List<BlockPos> order(ServerLevel level, List<BlockPos> soil, BlockPos from) {
        return soil.stream().sorted(Comparator.comparing((BlockPos tile) -> CompanionFarming.spread(tile, from) > READY * READY || !level.getBlockState(tile).is(Blocks.FARMLAND))
                .thenComparingDouble(tile -> CompanionFarming.spread(tile, from))).toList();
    }

    /** The tiles the order is to have sown once the kind in hand is, on so many tiles of ground found for it. */
    int wanted(int ground) {
        if (!all) return f.wanted;
        int have = f.w.items.countCarried(f.kind.seed);
        // «Всю тыкву» with the fruit only: all of it is what the fruit gives in seeds.
        if (have == 0 && f.kind.stem()) have = f.w.items.countCarried(f.kind.produce) * f.kind.seedsOfOne;
        // Nothing of it: the usual field, as with no number said — wheat from the grass.
        if (have == 0) return CompanionCrops.DEFAULT_TILES;
        crowded |= have > ground;
        return f.planted + Math.min(have, ground);
    }

    /** The seeds of a kind of several went from the bag after it was chosen (eaten, taken): the order goes on to the next one. */
    boolean gone() { return several && f.w.items.countCarried(f.kind.seed) == 0; }

    /** The wood trips an order may make are for a field of one hoe; all of it may wear many, so tiles sown since start the count again. */
    void needHoe() {
        if (!all || f.planted <= plantedAtHoe) return;
        f.w.woodAttempts = 0;
        plantedAtHoe = f.planted;
    }

    /** No ground for the kind in hand: true when something is sown or tried already and the order goes on, false for the plain refusal. */
    boolean passBy() {
        if (f.planted == 0 && givenUp.isEmpty()) return false;
        crowded = true;
        finish();
        return true;
    }

    /** Not a tile of soil left: no kind after this one could find any, so none is looked for and the report comes after this one scan. */
    boolean noSoil() {
        left.clear();
        return passBy();
    }

    /** The field of the kind in hand is done: the next kind of the order, else the report of all of it. */
    void finish() {
        if (several && f.noSeeds > 0) {
            ranOut.add(cap(f.kind.lacking) + (f.planted > before ? " хватило только на " + (f.planted - before) + "." : " не хватило."));
            f.noSeeds = 0;
        }
        CompanionCrops.Kind next = f.bagFull ? null : nextCarried();
        if (next == null) { f.w.finish(report(null)); return; }
        if (f.planted > before) sown.add(inHand());
        missed += Math.max(0, f.wanted - f.planted);
        before = f.wanted = f.planted;
        f.again(next);
    }

    /** A job ended outside the field (no wood for a new hoe, the deadline, a stall) still says what is sown, and gives the count. */
    CompanionActionResult ended(CompanionActionResult result) {
        return result.success() || result.evidence() != null || f.planted == 0 ? result : report(result);
    }

    private String inHand() { return f.kind.plant + " на " + CompanionFarming.plots(f.planted - before, "грядке", "грядках"); }

    /** The report of the order; {@code cut} is the failure that ended the job before the field was done, or null. */
    private CompanionActionResult report(CompanionActionResult cut) {
        CompanionCrops.Kind kind = f.kind;
        int planted = f.planted, wanted = f.wanted + missed;
        boolean ok = cut == null && planted > 0 && planted >= wanted;
        List<String> fields = new ArrayList<>(sown);
        if (planted > before) fields.add(inHand());
        String text = planted == 0 ? "Ничего не посадил." : (ok ? "Готово: посадил " : "Посадил ") + String.join(", ", fields)
                + (ok ? "" : (several ? ", всего " + planted : "") + " из " + wanted) + (f.tilled > 0 ? " (вскопал " + f.tilled + ")" : "") + ".";
        if (ok) text += " Вырастет не сразу — позови собрать, когда созреет.";
        List<String> why = new ArrayList<>();
        if (f.bagFull) why.add(CompanionFarming.FULL_BAG);
        if (planted == 0 && wanted == 0) why.add("Сажать стало нечего: в сумке этого больше нет.");
        why.addAll(ranOut);
        if (cut == null && !several && (f.seedShort || f.noSeeds > 0)) why.add(planted == 0 ? cap(kind.lacking) + " не хватило." : cap(kind.lacking) + " хватило только на " + planted + ".");
        String stems = f.byStems > 0 ? " У стеблей тыкв и арбузов не сажаю — там вырастут плоды." : "";
        if (crowded) why.add("Подходящей земли у воды на всё не хватило." + stems);
        else if (!several && !ok && f.found < wanted) why.add("Подходящей земли у воды нашлось только на " + f.found + "." + stems);
        if (f.unreachable > 0) why.add("До " + f.unreachable + " не смог дойти.");
        if (f.unfit > 0) why.add("На " + f.unfit + " слишком темно: там ничего не вырастет.");
        if (f.changed > 0) why.add(f.changed + " изменились по дороге, их пропустил.");
        if (f.grassCut > 0) why.add("Траву рвал ради семян: " + f.grassCut + ".");
        if (f.reused > 0) why.add("Уже вскопанных грядок использовал: " + f.reused + ".");
        if (f.made > 0) why.add("Семян сделал сам: " + f.made + ".");
        if (cut != null && f.tilled > 0 && f.w.items.carriedItems().stream().noneMatch(stack -> stack.is(ItemTags.HOES))) why.add("Мотыга сломалась.");
        // Kinds never begun are left by a job cut short and by a full bag; every other end has been through them.
        List<String> untried = left.stream().filter(next -> f.w.items.countCarried(next.seed) > 0).map(next -> next.plant).toList();
        if (!untried.isEmpty()) why.add("Ещё не посадил " + String.join(", ", untried) + ".");
        if (cut != null) why.add(cut.message());
        String full = text + (why.isEmpty() ? "" : " " + String.join(" ", why)) + " В сумке: " + f.w.owner.getStoredItemsSummary() + ".";
        return (cut == null ? new CompanionActionResult(ok, full) : new CompanionActionResult(false, full, cut.status()))
                .withEvidence(new CompanionActionResult.Evidence(f.w.taskId, "farm_crops", several ? "" : kind.seedId(), planted, f.w.owner.getUUID(), null, null));
    }

    private static String cap(String text) { return Character.toUpperCase(text.charAt(0)) + text.substring(1); }
}
