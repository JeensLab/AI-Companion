package dev.aicompanion.client;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * «Сколько именно?» and its answer (PR #471): the plan asked about waits, and «всё» or a number said next runs it, whatever
 * the model made of those words. Anything else is a new talk and forgets it.
 */
final class CompanionWholeStockQuestion {
    private static final String END = " — всё или числом? Пока ничего не трогаю.";
    /** Words that leave an answer an answer: «да, всё», «всё отдай мне», «5 штук». */
    private static final Pattern FILLER = Pattern.compile("(?U)все|всю|весь|да|ну|а|и|из|всех|всего|всей|мне|пожалуйста|тогда|штук[уи]?|шт|\\d+");
    /** «Всё отдай» answers; «отдай всё железо», a verb with its thing, is an order of its own. */
    private static final Pattern VERB = Pattern.compile("(?U)отда\\p{L}*|дай|давай|сделай|делай|забери|возьми|скрафти");
    private static final Pattern WORD = Pattern.compile("(?U)\\d+|\\p{L}+");

    private record Waiting(List<PlannedAction> steps, List<String> items) { }
    private static Waiting waiting;

    private CompanionWholeStockQuestion() { }

    static synchronized void forget() { waiting = null; }

    /** Whether the reply is this question, not the model's words. */
    static boolean isOne(String text) { return text.startsWith("Сколько ") && text.endsWith(END); }

    /** Asks about {@code items} of the plan and keeps it for the answer. */
    static synchronized CompanionReply ask(List<PlannedAction> steps, List<String> items) {
        waiting = new Waiting(List.copyOf(steps), List.copyOf(items));
        String type = steps.stream().filter(step -> items.contains(step.item())).map(PlannedAction::type).findFirst().orElse("");
        String verb = "craft_item".equals(type) ? "сделать" : "take_items".equals(type) ? "забрать" : "отдать";
        String names = items.stream().map(item -> "«" + CompanionDialogue.itemName(item) + "»").collect(java.util.stream.Collectors.joining(" и "));
        return new CompanionReply("Сколько " + verb + ": " + names + END, List.of());
    }

    /**
     * The waiting plan with the amounts of {@code words} (lower case, amounts as digits) in place of the doubtful ones; null
     * when nothing waits or the words are no answer. A part still in doubt is asked again.
     */
    static synchronized CompanionReply answer(String words) {
        Waiting asked = waiting;
        if (asked == null) return null;
        var mentions = CompanionThingAmounts.mentions(words, false);
        var numbers = Pattern.compile("\\d+").matcher(words).results().map(match -> Integer.parseInt(match.group())).toList();
        boolean every = words.matches("(?sU).*\\b(?:все|всю|весь|всех|всего|всей)\\b.*");
        boolean named = mentions.stream().anyMatch(mention -> mention.noun() >= 0 || mention.noun() == -1);
        var words0 = WORD.matcher(words).results().map(MatchResult::group).toList();
        // Not an answer: a zero or a fraction, another thing, or any word that says more than how much.
        boolean other = words.matches("(?s).*(\\d[.,]\\d|%|\\b0\\b).*")
                || words0.stream().anyMatch(word -> !FILLER.matcher(word).matches() && !VERB.matcher(word).matches()
                        && CompanionThingAmounts.mentions(word + " 1", false).getFirst().noun() == -2)
                || named && (words0.stream().anyMatch(word -> VERB.matcher(word).matches()) || mentions.stream().filter(mention -> mention.noun() != -2)
                        .anyMatch(mention -> asked.items.stream().noneMatch(item -> mention.fits(item) > 0)));
        if (other || !every && numbers.isEmpty()) return null;
        List<PlannedAction> result = new ArrayList<>();
        List<String> still = new ArrayList<>(), done = new ArrayList<>();
        for (PlannedAction step : asked.steps) {
            if (!asked.items.contains(step.item())) { result.add(step); continue; }
            var said = named ? CompanionThingAmounts.said(mentions, step.item()) : List.<Integer>of();
            Integer amount = said.size() == 1 && said.getFirst() != CompanionThingAmounts.NONE ? said.getFirst()
                    : named ? null : numbers.isEmpty() ? Integer.valueOf(CompanionThingAmounts.ALL)
                    : numbers.size() == 1 && asked.items.size() == 1 ? Integer.valueOf(Math.max(1, Math.min(numbers.getFirst(), CompanionPlanCodec.MAX_CRAFT))) : null;
            if (amount == null) { still.add(step.item()); result.add(step); }
            else if (!done.contains(step.item())) { // the stacks of one thing are one answer
                done.add(step.item());
                var changed = new PlannedAction(step.type(), step.seconds(), amount, step.item(), step.slot(), step.location());
                if ("give_items".equals(step.type())) result.add(changed);
                else CompanionPlanCodec.addStacks(result, changed);
            }
        }
        if (!still.isEmpty()) return ask(result, still);
        waiting = null;
        return result.size() > CompanionPlanCodec.MAX_STEPS ? ask(asked.steps, asked.items) : new CompanionReply("Понял.", List.copyOf(result));
    }
}
