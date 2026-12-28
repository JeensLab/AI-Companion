package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionContainers;
import dev.aicompanion.entity.CompanionMarkerNames;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

    private static final Pattern MARKED_CHEST = Pattern.compile("(?U)\\bв\\s+сундук\\s+(?:(?:у|возле|около)\\s+метки|на\\s+метке|рядом\\s+с\\s+меткой)\\b");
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
            String order = value.substring(0, marked.start()).strip().replaceFirst("(?U)^отнеси\\b", "сложи");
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

    private static final Pattern DEPOSIT = Pattern.compile("(?U)\\b(?:" + STORE_VERB + "|сложить|положить|выгрузить|убрать|отнеси|отнести)\\b");
    static final String WHICH_CHEST = "Скажи, пожалуйста, по отдельности, что в какой сундук сложить.";

    static final String HOW_MANY = "Скажи, пожалуйста, сколько именно и каких вещей сложить в сундук у метки.";

    private static boolean chestOrder(PlannedAction step) {
        return "store_items".equals(step.type()) && ("near_player".equals(step.location()) || "inside_house".equals(step.location()) || "minecraft:chest".equals(step.location()));
    }

    /** A comma and an «и» may both join the same pair of things. Stop at a new instruction, not a separator count. */
    private static String itemsAfterName(String rest) {
        Matcher joint = CONTINUATION.matcher(rest);
        while (joint.find()) {
            String separator = joint.group().strip();
            String next = rest.substring(joint.end()).stripLeading();
            if (!(separator.equals("и") || separator.equals(",")) || DEPOSIT.matcher(next).lookingAt()
                    || CompanionWholeStockOrder.order(next.split("\\s+", 2)[0]))
                return rest.substring(0, joint.start()).strip();
        }
        return rest.strip();
    }

    /** Match numbers to things rather than step positions. The codec's default one is not a quantity the player said. */
    private static int quantity(PlannedAction step, List<CompanionThingAmounts.Mention> mentions, List<PlannedAction> deposits) {
        var amounts = CompanionThingAmounts.said(mentions, step.item());
        if (amounts.isEmpty()) {
            // «Камень и один фонарь»: the only unmatched number goes with the only unfamiliar item.
            amounts = mentions.stream().filter(m -> m.amount() != CompanionThingAmounts.NONE
                            && deposits.stream().noneMatch(s -> m.fits(s.item()) > 0))
                    .map(CompanionThingAmounts.Mention::amount).distinct().toList();
            if (!amounts.isEmpty() && deposits.stream().filter(s -> CompanionThingAmounts.said(mentions, s.item()).isEmpty()).count() > 1)
                return CompanionNumbers.UNCLEAR;
        }
        if (amounts.size() > 1) return CompanionNumbers.UNCLEAR;
        if (!amounts.isEmpty() && amounts.getFirst() != CompanionThingAmounts.NONE) return amounts.getFirst();
        // A singular tool is one tool. Resources go as a whole unless the player gave a number.
        return CompanionPlanRequirements.single(step.item()) ? 1 : PlannedAction.ALL_CARRIED;
    }

    /** Only the player's words can name the marker. Preserve every other validated action in its original order. */
    static CompanionReply storeAtMarker(String text, CompanionReply decoded) {
        Matcher marked = MARKED_CHEST.matcher(text);
        if (!marked.find()) return decoded;
        var deposits = decoded.actions().stream().filter(CompanionContainerCommands::chestOrder).toList();
        if (deposits.isEmpty()) return decoded;
        if (text.replaceFirst("(?U)\\bне\\s+мог(?:ла)?\\s+бы\\b", "").matches(CompanionPlanRequirements.UNCERTAIN)
                || MARKED_CHEST.matcher(text).replaceAll(" ").matches("(?sU).*\\bв\\s+сундук\\b.*"))
            return new CompanionReply(WHICH_CHEST, List.of());
        if (text.matches("(?sU).*\\b(оставь|оставляй|оставить|кроме|без|за вычетом)\\b.*"))
            return new CompanionReply(HOW_MANY, List.of());
        List<String> names = CompanionMarkerView.names();
        String name = null;
        List<String> items = new ArrayList<>();
        int start = 0;
        do {
            Matcher verb = DEPOSIT.matcher(text).region(start, marked.start());
            int from = -1;
            while (verb.find()) from = verb.end();
            String what = from < 0 ? "" : text.substring(from, marked.start()).strip();
            String tail = text.substring(marked.end()).strip();
            String rest;
            Destination target;
            if (from < 0 && name == null) {
                // «В сундук у метки склад сложи камень».
                Matcher after = DEPOSIT.matcher(tail);
                if (!after.find()) return new CompanionReply(WHICH_CHEST, List.of());
                target = destination(tail.substring(0, after.start()).strip(), names, false);
                rest = tail.substring(after.end());
            } else {
                target = destination(tail, names, what.isEmpty());
                Matcher quoted = QUOTED.matcher(tail);
                rest = tail.substring(quoted.find() ? quoted.end() : target.name().length());
            }
            if (target.name().isBlank() || name != null && !name.equals(target.name())) return new CompanionReply(WHICH_CHEST, List.of());
            name = target.name();
            // «Камень в сундук у метки склад и 5 железа», «…склад, 10 штук». The marker's own number is out.
            items.add(what + " " + itemsAfterName(rest));
            start = marked.end();
        } while (marked.find());

        String words = CompanionWholeStockOrder.amounts(String.join(", ", items));
        if (words.matches("(?sU).*\\b(?:0+|ноль|нуль|несколько|половину|часть)\\b.*")) return new CompanionReply(HOW_MANY, List.of());
        var mentions = CompanionThingAmounts.mentions(words, false);
        var actions = new ArrayList<>(decoded.actions());
        for (int i = 0; i < actions.size(); i++) {
            PlannedAction step = actions.get(i);
            if (!chestOrder(step)) continue;
            int count = quantity(step, mentions, deposits);
            if (count < 0 || count > MAX_COUNT) return new CompanionReply(HOW_MANY, List.of());
            actions.set(i, atMarker(step, name, count));
        }
        return new CompanionReply("", List.copyOf(actions), decoded.repeat());
    }

    private static PlannedAction atMarker(PlannedAction step, String name, int count) {
        String marker = CompanionMarkerNames.clean(name.strip().replaceFirst("[.,;:!?]+$", ""));
        return new PlannedAction(step.type(), step.seconds(), count, step.item(), step.slot(), CompanionContainers.MARKER + marker, step.interrupted(), step.continuation());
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
