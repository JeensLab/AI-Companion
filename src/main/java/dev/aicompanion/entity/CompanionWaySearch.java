package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The one search for a block the player asked for (idea PATH7, #105: «для любой цели в мире, а не для отдельных предметов»):
 * what lies about him that is the item or gives it when broken, wherever it is in the loaded area about him — hanging in the
 * air exactly like lying on the ground, under his feet or over his head, and never a list of names. The blocks are the game's
 * own: a block whose item is the item itself, and a block whose drop is the item (CompanionPickable's own tables). The nearest
 * are asked of the one geometry answer (CompanionReach): walked to, taken from under his feet, up a column of his own soil or
 * across a floor he lays — so a block no walk reaches is still his when a column or a bridge is there.
 *
 * The box is the loaded area about him: the player's own search distance («Дальность поиска») across and the same above and
 * below, every section of it, not a small box at his feet — a cylinder, so a block far to the side and high up is in it as one
 * at his own level is. What he sees is the horizon he set, and the way reaches as far as it is set (the owner, 28.11). One line
 * per search goes to the game log as well as the journal, and it says where the search died: how many kinds of block give the
 * item, how many cells held one, how many of those the player set down himself and were taken anyway (they ARE the order), and
 * how many were refused and by which rule — his errand's bounds, a portal's frame, lava beside it, anything else. Then the box,
 * how many blocks survived, the nearest three with their distance up and across and the way's answer for each, which one was
 * chosen and, when none, the reason with its numbers — «искал в радиусе 32, ничего». A block of the item that exists but lies
 * outside the box is said as its own line: that is the difference between «нет блока» and «блок есть, но не вижу».
 */
public final class CompanionWaySearch {
    /** The largest box the player's setting allows: the search distance's own ceiling, so the box never exceeds «Дальность поиска». */
    static final int MAX_SPAN = CompanionEntity.MAX_SEARCH_RADIUS;
    /** The smallest box the setting may be: its own floor, so a save with a lower number is no box at all. */
    private static final int MIN_SPAN = 16;
    /** How many of the nearest blocks the way is asked about when one of them answers at all: a few dozen is every order's, and a scan of all is not. */
    private static final int LOOK = 24;
    /**
     * How many the way is asked about while none of them answers at all: the asks go on past {@link #LOOK} so a reachable block
     * behind a ledge of unreachable ones is still asked — the 25th pumpkin on even ground was never asked (the review, 409).
     */
    private static final int ASK_LIMIT = 96;
    /** How many of the nearest are named in the line: enough to read why each was refused, few enough for one line. */
    private static final int SHOWN = 3;
    /**
     * The least the wider box reaches when the box holds nothing: a block just past a small box is still named as seen-outside,
     * not as absent — sixty-four was the owner's own world, and a smaller setting does not hide it (24.11).
     */
    private static final int BEYOND_MIN = 64;
    /** The rule the search itself keeps a cell by: outside the errand's bounds. */
    private static final String ERRAND = "поручение";

    /**
     * The box about him, in blocks: the player's own search distance, across and above and below, 16..128 — the horizon he set
     * is the one the way works in (the owner, 28.11: «сколько он видит» is the setting, not sixty-four).
     */
    public static int span(CompanionEntity c) { return Math.clamp(c.getSearchRadius(), MIN_SPAN, MAX_SPAN); }

    /** A block that gives the item: where it lies, how much one of it gives, and the way to it. */
    public record Found(BlockPos pos, int yield, CompanionReach.How how) { }

    /** One block the way was asked about, as the line names it: where it lies and what the answer was. */
    private record Examined(BlockPos pos, CompanionReach.How how) { }

    /**
     * Whether a cell is his to take, and by which rule it is not: the caller's own rule, named, so the line can say where the
     * search died. {@code why} null means the block there is his.
     */
    public interface Mine {
        /** A cell on a site of the player's, or a block he set down himself: taken anyway when the order named the item. */
        String OWN = "свой дом", STONE = "свой камень", PORTAL = "портал", LAVA = "лава", OTHER = "прочее";

        String why(BlockPos pos);

        /**
         * Whether the cell lies on the player's own build though the order asked for the item: it is taken — «do not break the
         * player's build» governs the soil a way lays, never the block the order names — and the line says how many were his.
         */
        default boolean own(BlockPos pos) { return false; }
    }

    /**
     * What the search found: how many blocks about him give the item and are seen, how many of them a way was asked about, how
     * much they give, the soil a column still asks, and the nearest block with its way (null when no way reaches any of them).
     * {@code pending}: an answer is not known yet, the search that asks it still going on — no «no way». {@code more}: blocks
     * beyond {@code looked} were not asked at all — no «no way» either (the review, 409).
     */
    public record Result(int candidates, int looked, int count, int soil, boolean pending, boolean more, Found nearest) {
        public boolean some() { return count > 0; }
        /** Nothing was found and nothing was left unasked or unanswered: a real «no way» (or none of the item about him). */
        public boolean settled() { return !pending && !more; }
    }

    /** The stages of one scan: the kinds of block that give the item, the cells holding one, his own among them, and the refusals. */
    private static final class Tally {
        final int kinds;
        int cells, own, errand, site, stone, portal, lava, other, hidden;

        Tally(int kinds) { this.kinds = kinds; }

        /** One cell a rule kept: counted under the rule's own name. */
        void kept(String why) {
            if (why == null) return;
            if (why.equals(ERRAND)) errand++;
            else if (why.equals(Mine.OWN)) site++;
            else if (why.equals(Mine.STONE)) stone++;
            else if (why.equals(Mine.PORTAL)) portal++;
            else if (why.equals(Mine.LAVA)) lava++;
            else other++;
        }

        /** «поручение 2, свой дом 3»: only the rules that kept something, so the line stays short. */
        String refused() {
            StringBuilder text = new StringBuilder();
            append(text, ERRAND, errand);
            append(text, Mine.OWN, site);
            append(text, Mine.STONE, stone);
            append(text, Mine.PORTAL, portal);
            append(text, Mine.LAVA, lava);
            append(text, Mine.OTHER, other);
            append(text, "не видно", hidden);
            return text.isEmpty() ? "нет" : text.toString();
        }

        private static void append(StringBuilder text, String rule, int count) {
            if (count == 0) return;
            if (!text.isEmpty()) text.append(", ");
            text.append(rule).append(' ').append(count);
        }
    }

    /** The last search line said for a companion: a search asked again with the same answer is one line, not one per tick. */
    private static final Map<java.util.UUID, String> SAID = java.util.Collections.synchronizedMap(
            new LinkedHashMap<java.util.UUID, String>(64, .75F, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<java.util.UUID, String> eldest) { return size() > 64; }
            });
    /** The last «за коробкой» line said: its own slot, so a search said again does not repeat that line either. */
    private static final Map<java.util.UUID, String> SAID_OUTSIDE = java.util.Collections.synchronizedMap(
            new LinkedHashMap<java.util.UUID, String>(64, .75F, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<java.util.UUID, String> eldest) { return size() > 64; }
            });
    /** A ready answer between ticks: the search does not spend its cells on the same nearest blocks again. */
    private record Answer(CompanionReach.How how, long at, long changes, int span, boolean way, BlockPos from, int soil) { }
    private static final int ANSWER_TTL = 60;
    private static final Map<java.util.UUID, Map<BlockPos, Answer>> ANSWERS = java.util.Collections.synchronizedMap(
            new LinkedHashMap<java.util.UUID, Map<BlockPos, Answer>>(64, .75F, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<java.util.UUID, Map<BlockPos, Answer>> eldest) { return size() > 64; }
            });

    private static CompanionReach.How answer(CompanionEntity c, ServerLevel level, BlockPos pos) {
        long now = level.getGameTime();
        BlockPos from = c.blockPosition().immutable();
        long changes = c.work.route.changes();
        int span = c.temporaryPillar.waySpan();
        boolean way = c.buildWay();
        int soil = c.temporaryPillar.soilCarried();
        Map<BlockPos, Answer> answers = ANSWERS.computeIfAbsent(c.getUUID(), id -> new java.util.HashMap<>());
        Answer cached = answers.get(pos);
        if (cached != null && now - cached.at() <= ANSWER_TTL && cached.from().equals(from) && cached.changes() == changes
                && cached.span() == span && cached.way() == way && cached.soil() == soil) return cached.how();
        CompanionReach.How how = CompanionReach.how(c, level, pos, CompanionReach.WORK_REACH, true, true, span);
        if (!how.pending()) {
            if (answers.size() > 256 || now % 100 == 0) answers.values().removeIf(old -> now - old.at() > ANSWER_TTL);
            answers.put(pos.immutable(), new Answer(how, now, changes, span, way, from, soil));
        }
        return how;
    }

    private CompanionWaySearch() { }

    /**
     * Every block about him that gives this item and is seen, nearest first, and how much of it the ones a way reaches give.
     * {@code mine}: whether a block there is his to take at all (a portal's frame, lava beside it, the caller's own rule), and
     * whether the player set it down himself — an explicit order takes those too.
     *
     * An answer that is not known yet (a search still going on) is said as pending, never as «no way»; the asks go on past
     * {@link #LOOK} while nothing answers, and how many were not asked at all is said with them (the review, 409).
     */
    public static Result search(CompanionEntity c, ServerLevel level, Item item, Mine mine) {
        Map<Block, Integer> gives = giving(level, item);
        Tally tally = new Tally(gives.size());
        if (gives.isEmpty()) return journal(c, level, item, List.<Found>of(), List.<Examined>of(), tally, 0, 0, 0, 0, false, false, List.<BlockPos>of());
        int span = span(c);
        List<BlockPos> found = scan(c, level, gives, mine, span, span, tally);
        found.sort(Comparator.comparingDouble(pos -> c.distanceToSqr(pos.getCenter())));
        List<Found> reached = new ArrayList<>();
        List<Examined> examined = new ArrayList<>();
        int count = 0, soil = 0, looked = 0;
        boolean pending = false;
        for (int index = 0; index < found.size() && looked < ASK_LIMIT; index++) {
            // The nearest with a way is what an order takes: past LOOK the asks go on only while none has answered at all.
            if (looked >= LOOK && !reached.isEmpty()) break;
            BlockPos pos = found.get(index);
            CompanionReach.How how = answer(c, level, pos);
            looked++;
            if (examined.size() < SHOWN) examined.add(new Examined(pos, how));
            // «Ещё ищу» is no «пути нет»: the block is counted as neither, and the line says the search is not finished.
            if (how.pending()) { pending = true; continue; }
            if (!how.yes()) continue;
            int yield = gives.getOrDefault(level.getBlockState(pos).getBlock(), 1);
            reached.add(new Found(pos, yield, how));
            count += yield;
            if (how.up()) soil = Math.max(soil, Math.max(0, how.steps() - c.temporaryPillar.soilCarried()));
            if (how.bridge()) soil = Math.max(soil, Math.max(0, how.gap() - CompanionReach.bridgeBlocks(c)));
        }
        if (soil > 0 && !CompanionReach.soilAbout(c, level)) soil = 0;
        // Nothing in the box: a block of the item farther out is said as its own line — the block exists, it is just not seen.
        List<BlockPos> beyond = found.isEmpty() ? beyond(c, level, gives, mine) : List.of();
        boolean more = looked < found.size();
        return journal(c, level, item, reached, examined, tally, found.size(), looked, count, soil, pending, more, beyond);
    }

    /**
     * The nearest block about him that is the item or gives it and is seen, no way asked: the real distance a refusal names. The
     * nearest in sight from where he stands comes first, so a block behind a wall is not named over one he can see, and a block
     * walled in on every side is no candidate at all (the review, 409: the search was an X-ray).
     */
    public static BlockPos nearestBlock(CompanionEntity c, ServerLevel level, Item item, Mine mine) {
        Map<Block, Integer> gives = giving(level, item);
        if (gives.isEmpty()) return null;
        int span = span(c);
        List<BlockPos> found = scan(c, level, gives, mine, span, span, new Tally(gives.size()));
        found.sort(Comparator.comparingDouble(pos -> c.distanceToSqr(pos.getCenter())));
        for (BlockPos pos : found)
            if (CompanionMiningNavigation.visible(c, c.getEyePosition(), pos)) return pos;
        // Nothing among the blocks that face the open is in sight from here: name none, never a walled-in block (the review, 409).
        return null;
    }

    /** How much of the item the world about him really gives by the one geometry answer: the count, the soil a column asks, and whether it is still searching. */
    public static CompanionReach.Available available(CompanionEntity c, ServerLevel level, Item item, Mine mine) {
        Result result = search(c, level, item, mine);
        return new CompanionReach.Available(result.count(), result.soil(), false, result.pending(), result.more());
    }

    /**
     * The line for a path that never asks the search: why the order went to its own skill instead — «листва — своё дело
     * листвы», «обсидиан — своя работа». One line per order, as the search's own.
     */
    static void skipped(String trace, Item item, String why) {
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        dev.aicompanion.CompanionDiagnostics.say(trace, "way_search", "«" + id + "»: поиск не спрошен — " + why,
                "item", id, "asked", false, "why", why);
    }

    /** The blocks about him that are the item or give it: the game's own block-to-item and drop tables, never a list of names. */
    private static Map<Block, Integer> giving(ServerLevel level, Item item) {
        Map<Block, Integer> gives = new LinkedHashMap<>();
        // What a block gives when broken (sugar cane, a flower, clay: the picking's own table), and the blocks that ARE the
        // item (a planks block, a lapis block, a pumpkin), counted once each.
        for (CompanionPickable.Source source : CompanionPicking.allowed(level, CompanionPickable.sources(level, item)))
            gives.put(source.block(), source.yield());
        for (CompanionPickable.Source source : CompanionPickable.identity(level, item))
            gives.putIfAbsent(source.block(), source.yield());
        // An item no block gives by breaking, but a block makes (a lapis block is nine lapis, a gold block nine ingots): the block
        // is what lies about him, and its drop is the item — «лазурит» beside a lapis block is no ore to dig for (PATH7).
        if (gives.isEmpty()) for (CompanionPickable.Source source : CompanionPickable.storage(level, item))
            gives.putIfAbsent(source.block(), source.yield());
        return gives;
    }

    /**
     * Every block of these kinds in the box about him: the loaded chunks only, each section's palette saying which hold one.
     * The box is the one the line names — {@code radius} across, measured flat, so a block far to the side and high up is in
     * it as one at his own level is, and {@code depth} above and below his feet. Every cell holding one is counted, and every
     * refusal under the rule that made it, so the line can say where the search died.
     */
    private static List<BlockPos> scan(CompanionEntity c, ServerLevel level, Map<Block, Integer> gives, Mine mine,
                                       int radius, int depth, Tally tally) {
        BlockPos center = c.blockPosition();
        Predicate<BlockState> kind = state -> gives.containsKey(state.getBlock());
        List<BlockPos> found = new ArrayList<>();
        for (CompanionSectionScan.Section section : CompanionSectionScan.sections(level, center, radius, depth, kind))
            for (BlockPos cell : CompanionSectionScan.cells(level, section, center, radius, depth, kind)) {
                tally.cells++;
                if (!c.errand.within(cell)) { tally.kept(ERRAND); continue; }
                String why = mine.why(cell);
                if (why != null) { tally.kept(why); continue; }
                // A block walled in on every side is not seen: a face of it shows, as the ore's own search asks (CompanionOre),
                // and the count and the name are of what he sees, never an X-ray through the rock (the review, 409).
                if (!CompanionPicking.shows(level, cell)) { tally.hidden++; continue; }
                // His own build, and the order named it: taken, and counted so the line says so.
                if (mine.own(cell)) tally.own++;
                found.add(cell);
            }
        return found;
    }

    /** The nearest blocks of the item outside the box, nearest first, at most the three the line names: the box held none. */
    private static List<BlockPos> beyond(CompanionEntity c, ServerLevel level, Map<Block, Integer> gives, Mine mine) {
        BlockPos center = c.blockPosition();
        int span = span(c);
        // The wider box reaches a block just past the horizon, and never less than the owner's sixty-four, up to the setting's
        // own ceiling: a block outside the box is named as seen-outside, not as absent.
        int wider = Math.min(MAX_SPAN, Math.max(BEYOND_MIN, span + 1));
        int widerDepth = Math.max(BEYOND_MIN, span);
        List<BlockPos> outside = scan(c, level, gives, mine, wider, widerDepth, new Tally(gives.size()));
        outside.removeIf(pos -> {
            long dx = pos.getX() - center.getX(), dz = pos.getZ() - center.getZ();
            return dx * dx + dz * dz <= (long) span * span && Math.abs(pos.getY() - center.getY()) <= span;
        });
        outside.sort(Comparator.comparingDouble(pos -> c.distanceToSqr(pos.getCenter())));
        return outside.size() > SHOWN ? List.copyOf(outside.subList(0, SHOWN)) : List.copyOf(outside);
    }

    /**
     * One line per search, written to the game log as well as the journal: the box, the kinds and cells it looked through and
     * the rules that kept them, what survived, the nearest three with their distance up and across and the way's answer, the one
     * chosen, or the reason with its numbers — and, when the box held nothing, whether a block of the item exists just outside.
     * «Ещё ищу» and «не смотрел» are said as such, never as «пути нет» (the review, 409).
     */
    private static Result journal(CompanionEntity c, ServerLevel level, Item item, List<Found> reached, List<Examined> examined,
                                  Tally tally, int candidates, int looked, int count, int soil, boolean pending, boolean more,
                                  List<BlockPos> beyond) {
        Found nearest = reached.isEmpty() ? null : reached.getFirst();
        int span = span(c);
        String why = count > 0 ? ""
                : candidates == 0 ? "искал в радиусе " + span + ", ничего"
                : pending ? "ещё ищу: ответа пока нет"
                : more ? "смотрел " + looked + " из " + candidates + ", ни к одному нет пути; остальные не смотрел"
                : "нашёл " + candidates + ", ни к одному нет пути";
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        StringBuilder text = new StringBuilder("«").append(id).append("»: коробка ").append(span).append(" вбок, ")
                .append(span).append(" вверх и ").append(span).append(" вниз")
                .append("; ")
                .append("видов ").append(tally.kinds).append(", клеток ").append(tally.cells);
        if (tally.cells > 0) text.append(", своих ").append(tally.own).append("; отсеяно: ").append(tally.refused());
        if (candidates == 0) text.append("; блоков не нашёл");
        else {
            text.append("; нашёл ").append(candidates).append(", осмотрел ").append(looked)
                    .append(", с путём ").append(reached.size()).append(" (даёт ").append(count).append("), земля ").append(soil);
            if (more) text.append("; остальные ").append(candidates - looked).append(" не смотрел");
            if (pending) text.append("; ответа ещё нет — поиск не закончен");
            if (!examined.isEmpty()) {
                text.append("; ближайшие: ");
                for (int index = 0; index < examined.size(); index++) {
                    if (index > 0) text.append("; ");
                    text.append(describe(c, examined.get(index).pos(), examined.get(index).how()));
                }
            }
        }
        if (nearest == null) text.append("; выбран: нет — ").append(why.isEmpty() ? "блоков этого предмета нет" : why);
        else text.append("; выбран ").append(describe(c, nearest.pos(), nearest.how()));
        Object[] fields = {"entity", c.getUUID(), "item", id, "radius", span, "depth", span,
                "kinds", tally.kinds, "cells", tally.cells, "own", tally.own,
                "refusedErrand", tally.errand, "refusedSite", tally.site, "refusedStone", tally.stone,
                "refusedPortal", tally.portal, "refusedLava", tally.lava, "refusedOther", tally.other,
                "hidden", tally.hidden,
                "candidates", candidates, "looked", looked, "count", count, "soil", soil,
                "pending", pending, "unlooked", candidates - looked,
                "chosen", nearest == null ? "" : nearest.pos().toShortString(),
                "id", nearest == null ? "" : BuiltInRegistries.BLOCK.getKey(level.getBlockState(nearest.pos()).getBlock()),
                "shape", nearest == null ? "none" : nearest.how().shape(), "why", why};
        String key = id + "|" + span + "|" + tally.kinds + "|" + tally.cells + "|" + tally.own + "|" + candidates + "|" + count + "|" + soil + "|"
                + pending + "|" + looked + "|" + (nearest == null ? "" : nearest.pos().toShortString()) + "|" + why;
        sayOnce(c, key, text.toString(), fields);
        if (!beyond.isEmpty()) {
            BlockPos first = beyond.getFirst();
            String out = "«" + id + "»: за коробкой " + span + " вбок есть " + beyond.size() + ", ближайший "
                    + describe(c, first, CompanionReach.how(c, level, first, CompanionReach.WORK_REACH, true, true, c.temporaryPillar.waySpan()))
                    + " — он вне коробки, отсюда не вижу его; подойди ближе или скажи искать дальше";
            // One line per changed answer: the same block outside the same box said once, not once per tick of the search.
            sayOnce(c, SAID_OUTSIDE, "outside|" + id + "|" + span + "|" + beyond.size() + "|" + first.toShortString(), out,
                    "entity", c.getUUID(), "item", id, "radius", span, "outside", beyond.size(),
                    "outPos", first.toShortString(), "outRise", first.getY() - c.blockPosition().getY(),
                    "outAcross", Math.round(Math.hypot(first.getX() + .5D - c.getX(), first.getZ() + .5D - c.getZ()) * 10) / 10D);
        }
        return new Result(candidates, looked, count, soil, pending, more, nearest);
    }

    /** One line per search, once: the same search asked again with the same answer is no new line (a plan asks many times a tick). */
    private static void sayOnce(CompanionEntity c, String key, String text, Object... fields) {
        sayOnce(c, SAID, key, text, fields);
    }

    /** The same, in the slot this kind of line keeps: the search's own and the «за коробкой» one never overwrite each other. */
    private static void sayOnce(CompanionEntity c, Map<java.util.UUID, String> said, String key, String text, Object... fields) {
        String previous = said.get(c.getUUID());
        if (key.equals(previous)) return;
        said.put(c.getUUID(), key);
        dev.aicompanion.CompanionDiagnostics.say(c.diagnosticTrace(), "way_search", text, fields);
    }

    /** «(20, 11, 16) +10 вверх/20.0 вбок → column 7 шагов земли»: where a block lies and what the way answered, as one reads it. */
    private static String describe(CompanionEntity c, BlockPos pos, CompanionReach.How how) {
        BlockPos feet = c.blockPosition();
        int rise = pos.getY() - feet.getY();
        double across = Math.hypot(pos.getX() + .5D - c.getX(), pos.getZ() + .5D - c.getZ());
        String where = pos.toShortString() + " " + (rise >= 0 ? "+" + rise : String.valueOf(rise)) + " вверх/"
                + Math.round(across * 10) / 10D + " вбок";
        if (how.pending()) return where + " → ещё ищу (" + how.why() + ")";
        if (!how.yes()) return where + " → нет (" + how.why() + ")";
        return where + " → " + how.shape()
                + (how.steps() > 0 ? " " + how.steps() + " шагов земли" : how.gap() > 0 ? " " + how.gap() + " клеток пола" : "");
    }
}
