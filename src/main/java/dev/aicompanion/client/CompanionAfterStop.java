package dev.aicompanion.client;

import java.util.regex.Pattern;

/**
 * «Саня, стоп. А теперь добудь камень»: a stop and an order in one line. The router hears the «стоп» and drops the rest, so the order is cut off
 * here and goes on as the next phrase. Only what is surely a new order counts: a sentence of its own, or «теперь», «лучше», «потом» before it,
 * and words that send him to do something (CompanionOrderForm). «Стоп, не копай», «остановись, хватит», «стоп, ты что делаешь» only stop him.
 * «Стой. А теперь добудь камень» is cut the same way when the whole of it would be heard as a bare «стой».
 */
public final class CompanionAfterStop {
    /** The words up to the order, a «стоп» by themselves, and the order without the «а теперь» that joined them. */
    public record Said(String stop, String order) { }

    private static final String STOP = "companion stop", STAY = "companion stay";
    private static final String SENTENCE = "[.!?…;\\n]+";
    private static final Pattern NEXT = Pattern.compile("(?iuU)" + SENTENCE + "|[\\s,]+(?=(?:(?:а|и|но|ну)\\s+)?(?:теперь|лучше|потом|затем)\\b)");
    /** «Потом» stays: when it is to be done is the order's own business. */
    private static final Pattern JOINT = Pattern.compile("(?iuU)^(?:(?:а|и|но|ну|теперь|лучше)(?![\\p{L}-])[\\s,]*)+");
    /** A stop for later or at a place, not for now: «потом остановись», «когда дойдёшь, остановись», «остановись у реки». */
    private static final Pattern LATER = Pattern.compile("(?iuU)^\\s*и\\b|\\b(?:потом|затем|после|там|когда|если|пока)\\b");
    private static final Pattern AT = Pattern.compile("(?iuU)\\p{L}+\\s+(?:у|возле|около|перед|после|через|когда|если|там|где)\\b");
    /** «Дом потом дострой», «построй дом завтра» are for later; «а потом сделай меч» and «добудь камень потом сделай печь» are not. */
    private static final Pattern PUT_OFF = Pattern.compile("(?iuU)^(?!(?:а|и)\\s+потом\\b)([^,:—–.!?…;\\n]*?)\\b(?:потом|(?:по)?позже|завтра)\\b([^.!?…;\\n]*)");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\d-]+");

    private CompanionAfterStop() { }

    /** Null when the phrase holds no order after its «стоп»: it goes the ordinary way whole, and with a «стоп» in it he only stops. */
    public static Said split(String text, String companionName) {
        return split(text, companionName, new RoadSpeechState(() -> true, System::nanoTime));
    }

    /** The same with the client's road talk state, handed to the router. */
    public static Said split(String text, String companionName, RoadSpeechState speech) {
        return CompanionPickUpCommands.keeping(() -> cut(text, companionName, speech));
    }

    private static Said cut(String text, String name, RoadSpeechState speech) {
        var next = NEXT.matcher(text);
        while (next.find()) {
            String stop = text.substring(0, next.end()).strip(), rest = text.substring(next.end()).strip(), order = JOINT.matcher(rest).replaceFirst("");
            if (!CompanionOrderForm.tells(order.split(SENTENCE, 2)[0])) continue;
            var later = PUT_OFF.matcher(rest);
            if (later.find() && !(CompanionOrderForm.tells(later.group(1)) && CompanionOrderForm.tells(later.group(2)))) continue;
            String said = CompanionLocalCommands.route(stop, name, speech), after = CompanionLocalCommands.route(rest, name, speech);
            // A «стоп» after the order takes it back: «стоп. Копай. Стоп!».
            if (STOP.equals(after) || !STOP.equals(said) && !(STAY.equals(said) && !STAY.equals(after) && STAY.equals(CompanionLocalCommands.route(text, name, speech)))) continue;
            if (forNow(stop, said, name, speech)) return new Said(stop, order);
        }
        return null;
    }

    /** The stop is not the end of another order: after «добудь 10 камня и остановись. Потом построй дом» he only stops, for the first half would be lost. */
    private static boolean forNow(String stop, String command, String name, RoadSpeechState speech) {
        String[] sentences = stop.split(SENTENCE);
        for (int i = sentences.length - 1; i >= 0; i--) {
            if (!command.equals(CompanionLocalCommands.route(sentences[i], name, speech))) continue;
            int at = 0;
            for (var word = WORD.matcher(sentences[i]); word.find(); ) if (command.equals(CompanionLocalCommands.route(sentences[i].substring(word.start()), name, speech))) at = word.start();
            String before = sentences[i].substring(0, at);
            return !CompanionOrderForm.tells(before) && !LATER.matcher(before).find() && !AT.matcher(sentences[i].substring(at)).lookingAt();
        }
        return true;
    }
}
