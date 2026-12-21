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

    private static final Pattern MARKED_CHEST = Pattern.compile("(?U)\\bв\\s+сундук\\s+(?:(?:у|возле)\\s+метки|на\\s+метке|рядом\\s+с\\s+меткой)\\b");
    private static final Pattern QUOTED = Pattern.compile("^[«„\"'“]([^»“”\"']+)[»“”\"']");
    private static final Pattern CONTINUATION = Pattern.compile("(?U)[,;.!?]|\\s+(?:и|потом|затем|когда|если|спасибо|пожалуйста|плиз)\\b");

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
            Destination target = destination(value.substring(marked.end()).strip(), markers);
            if (!target.single()) return null;
            marker = target.name();
            String order = value.substring(0, marked.start()).strip();
            if (order.matches(STORE_VERB)) order += " вещи";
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
        return marker == null ? step : atMarker(step, marker);
    }

    static boolean mentionsMarkedChest(String text) {
        return MARKED_CHEST.matcher(text).find();
    }

    private record Destination(String name, boolean single) { }

    /** Keep a quoted or known name intact, even when it contains a conjunction («сад и огород»). */
    private static Destination destination(String tail, List<String> markers) {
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

        // The client's list may be stale. Keep unknown names for the server, never redirect to a shorter prefix.
        Matcher next = CONTINUATION.matcher(tail);
        if (next.find(prefix.length()))
            return new Destination(tail.substring(0, next.start()), CompanionLocalCommands.oneStep(tail.substring(next.start())));
        return new Destination(tail, last < 0);
    }

    /** Only the player's words can narrow a validated chest order. Preserve the other steps in their original order. */
    static CompanionReply storeAtMarker(String text, CompanionReply decoded) {
        Matcher marked = MARKED_CHEST.matcher(text);
        if (!marked.find() || !text.substring(0, marked.start()).matches("(?sU).*\\b(?:" + STORE_VERB
                + "|сложить|положить|выгрузить|убрать)\\b.*")) return decoded;
        int index = -1;
        for (int i = 0; i < decoded.actions().size(); i++) {
            var step = decoded.actions().get(i);
            if (!"store_items".equals(step.type()) || !("near_player".equals(step.location()) || "minecraft:chest".equals(step.location()))) continue;
            if (index >= 0) return clarifyDeposit();
            index = i;
        }
        if (index < 0) return decoded;
        String tail = text.substring(marked.end()).strip();
        if (marked.find()) return clarifyDeposit();
        var target = destination(tail, CompanionMarkerView.names());
        var actions = new ArrayList<>(decoded.actions());
        actions.set(index, atMarker(actions.get(index), target.name()));
        return new CompanionReply("", List.copyOf(actions), decoded.repeat());
    }

    private static CompanionReply clarifyDeposit() {
        return new CompanionReply("Скажи, пожалуйста, по отдельности, что в какой сундук сложить.", List.of());
    }

    private static PlannedAction atMarker(PlannedAction step, String name) {
        String marker = CompanionMarkerNames.clean(name.strip().replaceFirst("[.,;:!?]+$", ""));
        return new PlannedAction(step.type(), step.seconds(), step.count(), step.item(), step.slot(), CompanionContainers.MARKER + marker);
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
