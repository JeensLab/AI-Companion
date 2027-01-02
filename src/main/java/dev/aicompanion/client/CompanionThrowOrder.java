package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionGiftKind;
import dev.aicompanion.entity.CompanionThrowOut;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * «Выброси порох», «выкинь землю и перья», «выброси всё лишнее, кроме пороха» without the model (#271). The whole phrase is the
 * order, and every word of it is understood, or it is the model's: a question, a «не», «потом», another name or a second deed
 * is no order. «Выбрось мне X» stays the hand-over (CompanionGiveOrder).
 */
final class CompanionThrowOrder {
    private static final String DROP = "(?:выброси|выбрось|выкинь|выкидывай|выбрасывай)(?:те)?(?:[- ]?ка)?";
    /** Group 1: the things after the verb; 2: before it; 3: after «можешь выбросить», the only one that may be asked. */
    private static final Pattern ORDER = Pattern.compile("(?U)^(?:(?:а|ну|давай)[, ]+)*(?:ты )?(?:" + DROP + " (.+)|(.+?) " + DROP
            + "|(?:можешь|сможешь)(?: ты)? (?:выбросить|выкинуть) (.+))$");
    /** Where from and where to, which change nothing. */
    private static final Pattern PLACE = Pattern.compile("(?U)[,\\s]*\\b(?:из (?:своей )?(?:сумки|инвентаря)|на (?:землю|пол)|прочь|нафиг|пожалуйста|плиз|пж)\\b");
    private static final Pattern TO_PLAYER = Pattern.compile("(?U)\\b(?:мне|нам|под ноги|сюда)\\b");
    private static final Pattern SPARE = Pattern.compile("(?U)^(?:(?:все|весь|всю) )?(?:(?:это|эти|свое|свои|свой) )?(?:(?:лишн|ненужн)(?:ее|ое|ие|ые|ый|ий|юю)(?: (?:вещи|предметы|барахло|хлам|мусор))?"
            + "|(?:всякий )?(?:мусор|хлам)|(?:всякое )?барахло|что[- ](?:нибудь|то) (?:лишнее|ненужное))$");
    /** «Освободи место в сумке»: the spare things. Without «в сумке» the words may ask him to step aside, and that is the model's. */
    private static final Pattern MAKE_ROOM = Pattern.compile("(?U)^(?:(?:а|ну|давай)[, ]+)*освободи(?:те)?(?:[- ]?ка)? (?:себе )?(?:место|ячейку|ячейки) в (?:(?:своей|своем) )?(?:сумке|инвентаре)$");
    private static final Pattern EXCEPT = Pattern.compile("(?U)[,\\s]+(?:кроме|но не|только не)\\s+");
    private static final Pattern PARTS = Pattern.compile("(?U)\\s*,\\s*(?:и\\s+)?|\\s+и\\s+");
    private static final Pattern FILLER = Pattern.compile("(?U)\\b(?:еще|штук[иу]?|(?:тво|сво)(?:й|ю|я|е|и)|эт(?:от|у|и|о)|лишн\\p{L}*|ненужн\\p{L}*|запасн\\p{L}*)\\b");
    private static final Pattern EVERY = Pattern.compile("(?U)\\b(?:все|всю|весь)\\b");
    /** «Лишние кирки», «ненужные мечи»: which of them are spare is not told by the word. */
    private static final Pattern SPARE_ONES = Pattern.compile("(?U)\\b(?:лишн|ненужн|запасн)(?:ые|ие)\\b");
    private static final Pattern NOUN = Pattern.compile("(?U)\\p{L}+(?:[ -]\\p{L}+)*");
    private static final int MOST = CompanionPlanCodec.MAX_CRAFT;

    private CompanionThrowOrder() { }

    /** "companion work drop_items 0 specs" (the specs of {@link CompanionThrowOut}), or null for the model. */
    static String route(String text, String companionName, Function<Item, String> names) {
        boolean question = text.trim().endsWith("?");
        String value = CompanionWorkCommands.plain(text.replaceAll("[?!.\\s]+$", ""), companionName);
        value = squeezed(PLACE.matcher(value).replaceAll(" "));
        if (!question && MAKE_ROOM.matcher(value).find()) return "companion work " + CompanionThrowOut.ACTION + " 0 " + CompanionThrowOut.SPARE;
        var order = ORDER.matcher(value);
        if (!order.matches() || question && order.group(3) == null || TO_PLAYER.matcher(value).find()) return null;
        String things = order.group(1) != null ? order.group(1) : order.group(2) != null ? order.group(2) : order.group(3);
        String[] but = EXCEPT.split(things, 2);
        List<String> specs = new ArrayList<>();
        if (SPARE.matcher(but[0].trim()).matches()) {
            specs.add(CompanionThrowOut.SPARE);
            if (but.length > 1) for (String part : PARTS.split(but[1])) {
                String noun = squeezed(part), kind = CompanionGiftKind.named(noun); // «кроме камня»: every stone he has
                Item item = kind == null ? CompanionGiveOrder.only(noun, names) : null;
                if ("spare".equals(kind) || kind == null && item == null) return null;
                specs.add("-" + (item == null ? kind : BuiltInRegistries.ITEM.getKey(item)));
            }
        } else {
            if (but.length > 1) return null; // «всё, кроме алмазов» would be the whole bag: the model's
            for (String part : PARTS.split(things)) {
                String spec = SPARE.matcher(part.trim()).matches() ? CompanionThrowOut.SPARE : spec(part, names);
                if (spec == null) return null;
                specs.add(spec);
            }
        }
        return "companion work " + CompanionThrowOut.ACTION + " 0 " + String.join(",", specs);
    }

    /** One thing named, with its number as «*N»; null when the words name no one thing. */
    private static String spec(String part, Function<Item, String> names) {
        String wanted = squeezed(FILLER.matcher(part).replaceAll(" "));
        boolean every = EVERY.matcher(wanted).find();
        String rest = squeezed(EVERY.matcher(wanted).replaceAll(" "));
        var said = CompanionNumbers.parse(rest);
        boolean counted = !said.rest().equals(rest);
        if (said.count() == CompanionNumbers.UNCLEAR || counted && (every || said.count() < 1 || said.count() > MOST)) return null;
        String noun = CompanionCraftOrder.furnace(said.rest());
        if (!NOUN.matcher(noun).matches() || CompanionCraftOrder.OTHER_SENSE.contains(noun)) return null;
        String kind = CompanionGiftKind.named(noun);
        if ("spare".equals(kind)) return null; // «выброси вещь»: which one is the talk's
        Item item = kind == null ? CompanionGiveOrder.only(noun, names) : null;
        if (kind == null && item == null) return null;
        boolean food = item == null ? kind.equals("food") : new ItemStack(item).has(DataComponents.FOOD);
        // As a hand-over reads it: «выброси алмаз» is one, «выброси порох» all of it.
        boolean one = !every && CompanionGiveOrder.unsaid(noun, kind, item, food, names) == 1;
        if (!counted && SPARE_ONES.matcher(part).find() && (item == null ? CompanionThrowOut.gear(kind) : new ItemStack(item).getMaxStackSize() == 1)) return null;
        int count = counted ? said.count() : one ? 1 : 0;
        return (item == null ? kind : BuiltInRegistries.ITEM.getKey(item).toString()) + (count > 0 ? "*" + count : "");
    }

    private static String squeezed(String text) { return text.replaceAll("\\s+", " ").trim(); }
}
