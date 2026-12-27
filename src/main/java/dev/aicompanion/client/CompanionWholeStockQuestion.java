package dev.aicompanion.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * «Сколько именно?» and its answer (PR #471): once the player has heard the question, the plan asked about waits, and «всё»
 * or a number said next runs it, whatever the model made of those words. Anything else is a new talk and forgets it; so do
 * a stop, another world, a failed request and a minute of silence, so that a cancelled order is never run.
 */
public final class CompanionWholeStockQuestion {
    private static final String END = " — всё или числом? Пока ничего не трогаю.";
    /** Words that leave an answer an answer: «да, всё», «всё отдай мне», «5 хватит», «всё что есть», «Олег, только 5». */
    private static final Pattern FILLER = Pattern.compile("(?U)все|всю|весь|целиком|полностью|что|есть|да|ну|а|и|из|всех|всего|всей|мне|пожалуйста|тогда"
            + "|только|хватит|штук[уи]?|шт|олег\\p{L}*|\\d+");
    private static final Pattern EVERY = Pattern.compile("(?U)\\b(?:все|всю|весь|всех|всего|всей|целиком|полностью)\\b");
    /** «Всё отдай» answers; «отдай всё железо», a verb with its thing, is an order of its own. */
    private static final Pattern VERB = Pattern.compile("(?U)отда\\p{L}*|дай|давай|сделай|делай|забери|возьми|скрафти");
    private static final Pattern WORD = Pattern.compile("(?U)\\d+|\\p{L}+");
    private static final long WAIT = java.time.Duration.ofMinutes(1).toNanos();

    /** {@code open}: the places in {@code steps} the answer is said of; every other step keeps its own amount. */
    private record Waiting(List<PlannedAction> steps, Set<Integer> open, List<String> items, String question) { }
    /** {@code proposed}: asked in a reply not yet shown; a reply dropped as cancelled or late leaves it unheard. */
    private static Waiting proposed, waiting;
    private static String name = "";
    private static long since;
    /** The player has answered and the model is still reading it: a later line is no longer a reason to drop the question. */
    private static boolean answered;

    private CompanionWholeStockQuestion() { }

    /** The reply was shown to the player: if it is the question, its answer is awaited from now. */
    public static void delivered(String text) { delivered(text, name, System.nanoTime()); }

    public static synchronized void delivered(String text, String companion, long now) {
        name = companion.toLowerCase(Locale.ROOT).replace('ё', 'е');
        if (proposed == null || !proposed.question.equals(text)) return;
        waiting = proposed;
        proposed = null;
        since = now;
        answered = false;
    }

    /** Every line of the player, before anything reads it: true for an answer to the waiting question, else it is forgotten. */
    public static boolean heard(String text, String companion) { return heard(text, companion, System.nanoTime()); }

    public static synchronized boolean heard(String text, String companion, long now) {
        name = companion.toLowerCase(Locale.ROOT).replace('ё', 'е');
        boolean answer = waiting != null && now - since <= WAIT
                && resolve(waiting, CompanionWholeStockOrder.amounts(text.toLowerCase(Locale.ROOT).replace('ё', 'е'))) != null;
        if (answer) {
            answered = true;
            since = now; // the minute is for the player to answer, not for the model to read it
        } else talked();
        return answer;
    }

    /** Other talk: the question is forgotten, unless its answer is already on the way. */
    static synchronized void talked() {
        if (!answered) forget();
    }

    /** A stop, another world, an order obeyed, a failed request: nothing waits any more. */
    static synchronized void forget() {
        waiting = proposed = null;
        answered = false;
    }

    /** Whether the reply is this question, not the model's words. */
    static boolean isOne(String text) { return text.startsWith("Сколько ") && text.endsWith(END); }

    /**
     * Asks about the {@code open} steps of the plan, the operation {@code type} of them; the plan is kept for the answer once
     * the question is {@link #delivered}.
     */
    static synchronized CompanionReply ask(List<PlannedAction> steps, Set<Integer> open, String type) {
        var items = open.stream().sorted().map(at -> steps.get(at).item()).distinct().toList();
        String verb = "craft_item".equals(type) ? "сделать" : "take_items".equals(type) ? "забрать" : "отдать";
        String names = items.stream().map(item -> "«" + CompanionDialogue.itemName(item) + "»").collect(java.util.stream.Collectors.joining(" и "));
        String question = "Сколько " + verb + ": " + names + END;
        waiting = null;
        answered = false;
        proposed = new Waiting(List.copyOf(steps), Set.copyOf(open), items, question);
        return new CompanionReply(question, List.of());
    }

    /**
     * The waiting plan with the amounts of {@code words} (lower case, amounts as digits) in place of the doubtful ones; null
     * when nothing waits or the words are no answer. A part still in doubt is asked again.
     */
    static synchronized CompanionReply answer(String words) {
        if (waiting == null || System.nanoTime() - since > WAIT) return null;
        Resolved resolved = resolve(waiting, words);
        if (resolved == null) return null;
        if (!resolved.still.isEmpty()) return ask(resolved.steps, resolved.still, resolved.steps.get(java.util.Collections.min(resolved.still)).type());
        if (resolved.steps.size() > CompanionPlanCodec.MAX_STEPS)
            return ask(waiting.steps, waiting.open, waiting.steps.get(java.util.Collections.min(waiting.open)).type());
        forget();
        return new CompanionReply("Понял.", List.copyOf(resolved.steps));
    }

    /** {@code still}: the places in {@code steps} still in doubt. */
    private record Resolved(List<PlannedAction> steps, Set<Integer> still) { }

    /** The plan of {@code asked} with what the words say; null when they are no answer to it. */
    private static Resolved resolve(Waiting asked, String words) {
        var mentions = CompanionThingAmounts.mentions(words, false);
        var numbers = Pattern.compile("\\d+").matcher(words).results().map(match -> Integer.parseInt(match.group())).toList();
        boolean every = EVERY.matcher(words).find();
        boolean named = mentions.stream().anyMatch(mention -> mention.noun() >= 0 || mention.noun() == -1);
        var said = WORD.matcher(words).results().map(MatchResult::group).filter(word -> !word.equals(name)).toList();
        // Not an answer: a zero or a fraction, another thing, or any word that says more than how much.
        boolean other = words.matches("(?s).*(\\d[.,]\\d|%|\\b0\\b).*")
                || said.stream().anyMatch(word -> !FILLER.matcher(word).matches() && !VERB.matcher(word).matches() && !CompanionThingAmounts.names(word))
                || named && (said.stream().anyMatch(word -> VERB.matcher(word).matches()) || mentions.stream().filter(mention -> mention.noun() != -2)
                        .anyMatch(mention -> asked.items.stream().noneMatch(item -> mention.fits(item) > 0)));
        // «Хватит» without a number calls it off, and a bare «ну всё» ends a talk, not answers it.
        boolean off = numbers.isEmpty() && (said.contains("хватит") || said.contains("ну") && said.stream().allMatch(word -> word.matches("ну|все|олег\\p{L}*")));
        if (other || off || !every && numbers.isEmpty()) return null;
        List<PlannedAction> result = new ArrayList<>();
        Set<Integer> still = new HashSet<>();
        List<String> done = new ArrayList<>();
        for (int at = 0; at < asked.steps.size(); at++) {
            PlannedAction step = asked.steps.get(at);
            if (!asked.open.contains(at)) { result.add(step); continue; }
            var own = named ? CompanionThingAmounts.said(mentions, step.item()) : List.<Integer>of();
            Integer amount = own.size() == 1 && own.getFirst() != CompanionThingAmounts.NONE ? own.getFirst()
                    : named ? null : numbers.isEmpty() ? Integer.valueOf(CompanionThingAmounts.ALL)
                    : numbers.size() == 1 && asked.items.size() == 1 ? Integer.valueOf(Math.max(1, Math.min(numbers.getFirst(), CompanionPlanCodec.MAX_CRAFT))) : null;
            if (amount == null) {
                still.add(result.size());
                result.add(step);
            } else if (!done.contains(step.type() + step.item())) { // the stacks of one order are one answer, its hand-over another
                done.add(step.type() + step.item());
                var changed = new PlannedAction(step.type(), step.seconds(), amount, step.item(), step.slot(), step.location());
                if ("give_items".equals(step.type())) result.add(changed);
                else CompanionPlanCodec.addStacks(result, changed);
            }
        }
        return new Resolved(result, still);
    }
}
