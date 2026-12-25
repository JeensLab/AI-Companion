package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionContainers;
import dev.aicompanion.entity.CompanionMarkerNames;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * «Сложи 10 камня в бочку», «забери всё из печи», «положи вещи в сундук»: a store or take order, with the container it names
 * and, for «всё» from a furnace or a brewing stand, every cell in its slot.
 * The block id travels in the step's {@code location}; «сундук» names none (the chests, as before) and keeps its old reading.
 */
final class CompanionContainerCommands {
    private static final int MAX_COUNT = 64;
    private static final String CHEST = "chest";
    private static final String ITEMS = "(?<items>все вещи|вещи|все|ресурсы|дерево|бревна|бревен|камень|камня|булыжник|булыжника|землю|земли)";
    private static final String COUNT = "(?:\\s+(?<count>\\d{1,3}))?";
    private static final Map<String, String> KINDS = kinds();
    private static final String PLACES = "(?<place>" + String.join("|", KINDS.keySet()) + ")";
    private static final Pattern TAKE = Pattern.compile("^(?:забери|возьми|достань)" + COUNT + "\\s+" + ITEMS + "\\s+из\\s+" + PLACES + "$");
    private static final String STORE_VERB = "(?:сложи|положи|выгрузи|убери)";
    private static final Pattern STORE = Pattern.compile("^" + STORE_VERB + COUNT + "\\s+" + ITEMS + "\\s+в\\s+" + PLACES + "$");

    private static final Pattern MARKED_CHEST = Pattern.compile("(?U)\\bв\\s+сундук\\s+(?:(?:у|возле)\\s+метки|на\\s+метке|рядом\\s+с\\s+меткой)\\b");
    private static final Pattern QUOTED = Pattern.compile("^[«„\"'“]([^»“”\"']+)[»“”\"']");
    private static final Pattern CONTINUATION = Pattern.compile("(?U)[,;.!?]|\\s+(?:и|а|потом|затем|когда|если|спасибо|пожалуйста|плиз)\\b");

    private CompanionContainerCommands() { }

    private static Map<String, String> kinds() {
        Map<String, String> kinds = new HashMap<>();
        for (String word : new String[] {"сундук", "сундука"}) kinds.put(word, CHEST);
        for (String word : new String[] {"бочку", "бочки"}) kinds.put(word, "minecraft:barrel");
        for (String word : new String[] {"печь", "печку", "печи", "печки"}) kinds.put(word, "minecraft:furnace");
        for (String word : new String[] {"плавильную печь", "плавильной печи"}) kinds.put(word, "minecraft:blast_furnace");
        for (String word : new String[] {"коптильню", "коптильни"}) kinds.put(word, "minecraft:smoker");
        for (String word : new String[] {"варочную стойку", "варочной стойки"}) kinds.put(word, "minecraft:brewing_stand");
        for (String word : new String[] {"воронку", "воронки"}) kinds.put(word, "minecraft:hopper");
        for (String word : new String[] {"раздатчик", "раздатчика"}) kinds.put(word, "minecraft:dispenser");
        for (String word : new String[] {"выбрасыватель", "выбрасывателя"}) kinds.put(word, "minecraft:dropper");
        for (String word : new String[] {"шалкер", "шалкера"}) kinds.put(word, "minecraft:shulker_box");
        return Map.copyOf(kinds);
    }

    /** The order, or null when the text is not one (or says a number the work cannot do). */
    static PlannedAction parse(String value, List<String> markers) {
        Matcher take = TAKE.matcher(value);
        if (take.matches()) {
            int count = take.group("count") == null ? MAX_COUNT : Integer.parseInt(take.group("count"));
            return count >= 1 && count <= MAX_COUNT ? order("take_items", count, take) : null;
        }
        Matcher marked = MARKED_CHEST.matcher(value);
        String marker = null;
        if (marked.find()) {
            String order = value.substring(0, marked.start()).strip();
            boolean itemAfter = order.matches(STORE_VERB);
            Destination target = destination(value.substring(marked.end()).strip(), markers, itemAfter);
            if (!target.single()) return null;
            marker = target.name();
            if (itemAfter) order += " вещи";
            value = order + " в сундук";
        }
        Matcher store = STORE.matcher(value);
        if (!store.matches()) return null;
        String said = store.group("count");
        // A plain chest order still leaves explicit counts to the model. A named destination carries its own quota.
        if (marker == null && CHEST.equals(KINDS.get(store.group("place")))) return said == null ? order("store_items", 1, store) : null;
        int count = said == null ? PlannedAction.ALL_CARRIED : Integer.parseInt(said);
        if (said != null && (count < 1 || count > MAX_COUNT)) return null;
        PlannedAction step = order("store_items", count, store);
        return marker == null ? step : atMarker(step, marker, step.count());
    }

    static boolean mentionsMarkedChest(String text) {
        return MARKED_CHEST.matcher(text).find();
    }

    private record Destination(String name, boolean single) { }

    /** Keep a quoted or known name intact, even when it contains a conjunction («сад и огород»). */
    private static Destination destination(String tail, List<String> markers, boolean itemAfter) {
        Matcher quoted = QUOTED.matcher(tail);
        if (quoted.find()) return new Destination(quoted.group(1), CompanionLocalCommands.oneStep(tail.substring(quoted.end())));
        int last = -1;
        String longest = null;
        for (String marker : markers) {
            int[] span = CompanionMarkerNames.span(marker, tail);
            if (span != null && span[0] == 0 && span[1] > last) {
                last = span[1];
                longest = marker;
            }
        }
        String rest = longest == null ? tail : CompanionMarkerNames.without(longest, tail);
        String prefix = tail.substring(0, tail.length() - rest.length()).stripTrailing();
        if (last >= 0 && CompanionLocalCommands.oneStep(rest)) return new Destination(prefix, true);

        Matcher next = CONTINUATION.matcher(tail);
        int end = next.find(prefix.length()) ? next.start() : tail.length();
        // «Положи в сундук у метки склад камень»: leave the item to the model. A number alone may extend the name («склад 2»).
        String extra = tail.substring(prefix.length(), end).strip();
        if (last >= 0 && itemAfter && !extra.isEmpty() && !extra.matches("\\d+")) return new Destination(prefix, false);
        // The client's list may be stale. Keep unknown names for the server.
        if (end < tail.length()) return new Destination(tail.substring(0, end), CompanionLocalCommands.oneStep(tail.substring(end)));
        return new Destination(tail, last < 0);
    }

    private static final Pattern DEPOSIT = Pattern.compile("(?U)\\b(?:" + STORE_VERB + "|сложить|положить|выгрузить|убрать)\\b");
    static final String WHICH_CHEST = "Скажи, пожалуйста, по отдельности, что в какой сундук сложить.";

    private static boolean chestOrder(PlannedAction step) {
        return "store_items".equals(step.type()) && ("near_player".equals(step.location()) || "minecraft:chest".equals(step.location()));
    }

    /** After the name, «и» or a comma can join two items or start another order. */
    private static String itemsAfterName(String rest, int remaining) {
        Matcher joint = CONTINUATION.matcher(rest);
        while (joint.find()) {
            String separator = joint.group().strip();
            if (--remaining <= 0 || !(separator.equals("и") || separator.equals(","))) return rest.substring(0, joint.start()).strip();
            String next = rest.substring(joint.end()).stripLeading();
            if (DEPOSIT.matcher(next).lookingAt() || CompanionWholeStockOrder.order(next.split("\\s+", 2)[0]))
                return rest.substring(0, joint.start()).strip();
        }
        return rest.strip();
    }

    /** Match amounts to things, not step positions: the model may put «3 бревна» before «камень». */
    private static Set<String> countedItems(List<String> items, List<PlannedAction> deposits) {
        var counted = new HashSet<String>();
        var unmentioned = new HashSet<String>();
        for (var step : deposits) unmentioned.add(step.item());
        boolean unmatchedCount = false;
        for (String words : items) {
            var said = CompanionNumbers.parse(words);
            boolean limited = said.count() > 0 || said.count() == CompanionNumbers.UNCLEAR
                    || words.matches(CompanionPlanRequirements.NUMBER);
            var mentions = CompanionThingAmounts.mentions(said.rest(), false);
            boolean matched = false;
            for (var step : deposits) {
                if (CompanionThingAmounts.said(mentions, step.item()).isEmpty()) continue;
                matched = true;
                unmentioned.remove(step.item());
                if (limited) counted.add(step.item());
            }
            if (limited && !matched) unmatchedCount = true;
        }
        // For unfamiliar names, keep the validated limits rather than emptying the bag on a guess.
        if (unmatchedCount) counted.addAll(unmentioned);
        return counted;
    }

    /** Only the player's words can narrow a validated chest order. Preserve the other steps in their original order. */
    static CompanionReply storeAtMarker(String text, CompanionReply decoded) {
        Matcher marked = MARKED_CHEST.matcher(text);
        if (!marked.find()) return decoded;
        var deposits = decoded.actions().stream().filter(CompanionContainerCommands::chestOrder).toList();
        if (deposits.isEmpty()) return decoded;
        List<String> names = CompanionMarkerView.names();
        String name = null;
        List<String> items = new ArrayList<>();
        int start = 0;
        do {
            Matcher verb = DEPOSIT.matcher(text).region(start, marked.start());
            int from = -1;
            while (verb.find()) from = verb.end();
            if (from < 0 && name == null) return decoded;
            String what = from < 0 ? "" : text.substring(from, marked.start()).strip();
            String tail = text.substring(marked.end()).strip();
            Destination target = destination(tail, names, what.isEmpty());
            if (name != null && !name.equals(target.name())) return new CompanionReply(WHICH_CHEST, List.of());
            name = target.name();
            // Count only the items of this order, never a number in the name or the next instruction.
            if (what.isEmpty()) {
                Matcher quoted = QUOTED.matcher(tail);
                String rest = tail.substring(quoted.find() ? quoted.end() : name.length());
                what = itemsAfterName(rest, deposits.size() - items.size());
            }
            items.addAll(List.of(what.split("(?U)\\s+и\\s+|,\\s*")));
            start = marked.end();
        } while (marked.find());

        var actions = new ArrayList<>(decoded.actions());
        var counted = countedItems(items, deposits);
        for (int i = 0; i < actions.size(); i++) {
            PlannedAction step = actions.get(i);
            if (!chestOrder(step)) continue;
            actions.set(i, atMarker(step, name, counted.contains(step.item()) ? step.count() : PlannedAction.ALL_CARRIED));
        }
        return new CompanionReply("", List.copyOf(actions), decoded.repeat());
    }

    private static PlannedAction atMarker(PlannedAction step, String name, int count) {
        String marker = CompanionMarkerNames.clean(name.strip().replaceFirst("[.,;:!?]+$", ""));
        return new PlannedAction(step.type(), step.seconds(), count, step.item(), step.slot(), CompanionContainers.MARKER + marker);
    }

    private static PlannedAction order(String type, int count, Matcher words) {
        String filter = switch (words.group("items")) {
            case "все", "все вещи" -> "all";
            case "вещи" -> "take_items".equals(type) ? "all" : "resources";
            case "дерево", "бревна", "бревен" -> "logs";
            case "камень", "камня", "булыжник", "булыжника" -> "stone";
            case "землю", "земли" -> "minecraft:dirt";
            default -> "resources";
        };
        String kind = KINDS.get(words.group("place"));
        // «Забери всё из печи» empties every cell, the input and the fuel too; «забери вещи из печи» only what is done (SLOTX).
        boolean everything = "take_items".equals(type) && "all".equals(filter) && !"вещи".equals(words.group("items"));
        String cell = everything && CompanionContainers.cellOk(kind, CompanionContainers.ANY, true) ? CompanionContainers.ANY : "auto";
        return new PlannedAction(type, 0, count, filter, cell, CHEST.equals(kind) ? "near_player" : kind);
    }
}
