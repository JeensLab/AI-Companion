package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import dev.aicompanion.entity.CompanionMilestones.Tier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A stage that did not come off without the player (no gravel, no water, no animals) does not stop the goal: it is put aside, said once, and
 * the goal takes the stages that do not wait for it. It is tried once more when what it takes turns up in the bag, or when nothing else is
 * left; with that spent too the goal stops and names everything it lacks. Waits (danger, night, food, a full bag, a furnace) put nothing aside.
 */
final class CompanionAgendaDetour {
    /** The whole line that names what is lacking stays this short. */
    private static final int REASON_LIMIT = 200;
    /** A sentence that asks something of the player. */
    private static final Pattern ASK = Pattern.compile("^(Отведи |Открой |Принеси |Можно и так|Освободи |Забери |Покажи |Дай )");
    private static final Pattern COUNTS = Pattern.compile("^(Добыл|Никого не добыл|Алмазов в сумке|Железа в сумке|Ноги на высоте|Тоннел)");

    /** One stage put aside: why, what the bag held of what it takes, and whether it is being tried again or was. */
    static final class Aside {
        String why = "";
        final Map<Item, Integer> had = new HashMap<>();
        boolean retrying, retried;
        /** Put aside because a trip that did dig brought no iron: its one try does not set out on them again. */
        boolean iron;
    }

    private CompanionAgendaDetour() { }

    /** The keys a stage cannot be begun without. */
    private static List<String> needs(Milestone stage, CompanionFacts facts, boolean fallback) {
        if (!stage.supported()) return List.of("portal");
        return switch (stage.kind()) {
            case PIECE -> CompanionMilestones.atLeast(stage.piece(), CompanionMilestones.effective(stage.tier(), fallback)).stream().anyMatch(item -> facts.carried(item) > 0)
                    ? List.of() : List.of("materials:" + stage.tier().prefix);
            case MATERIALS -> stage.tier() == Tier.DIAMOND ? List.of("piece:iron:pickaxe") : List.of();
            case STOCK -> stage.item() == Items.OBSIDIAN ? List.of("stock:water_bucket", "piece:diamond:pickaxe") : List.of();
            case PORTAL -> List.of("stock:obsidian", "stock:flint_and_steel");
            case EXPEDITION -> List.of("piece:iron:pickaxe");
            case FOOD, BOW, TRIP, PREY, EYES, DRAGON -> List.of();
        };
    }

    /** Unmet stages not to be taken now: the ones put aside, and the ones that wait for them. */
    static Set<String> held(Goal goal, CompanionFacts facts) {
        Set<String> held = new HashSet<>();
        if (goal.aside.isEmpty()) return held;
        List<Milestone> all = goal.book().milestones();
        // The stages of the common road wait for everything made at home: the two of them do not set out without the food or the armour.
        boolean homeHeld = false;
        for (Milestone stage : all) {
            if (stage.satisfied(facts, goal.fallback, all)) continue;
            Aside aside = goal.aside.get(stage.key());
            if (aside != null && !aside.retrying || homeHeld && !stage.supported() || needs(stage, facts, goal.fallback).stream().anyMatch(held::contains)) {
                held.add(stage.key());
                homeHeld |= stage.supported() && !CompanionAgendaTogether.passes(goal, stage, facts);
            }
        }
        return held;
    }

    /** Some stage can be taken now. */
    private static boolean open(Goal goal, CompanionFacts facts) {
        List<Milestone> all = goal.book().milestones();
        Set<String> held = held(goal, facts);
        return all.stream().anyMatch(stage -> !held.contains(stage.key()) && !stage.satisfied(facts, goal.fallback, all) && !CompanionAgendaTogether.passes(goal, stage, facts));
    }

    /** Nothing else can be taken while this stage waits: what is unmet is put aside or needs it. */
    static boolean alone(Goal goal, Milestone waiting, CompanionFacts facts) {
        List<Milestone> all = goal.book().milestones();
        Set<String> held = held(goal, facts);
        held.add(waiting.key());
        for (Milestone stage : all) {
            if (stage.satisfied(facts, goal.fallback, all) || held.contains(stage.key()) || CompanionAgendaTogether.passes(goal, stage, facts)) continue;
            if (stage.supported() && needs(stage, facts, goal.fallback).stream().noneMatch(held::contains)) return false;
            held.add(stage.key());
        }
        return true;
    }

    /** What of a stage's makings can turn up in the bag by itself, from the player or on the way. */
    private static List<Item> makings(Milestone stage, boolean fallback) {
        return switch (stage.kind()) {
            case PIECE, MATERIALS -> CompanionMilestones.effective(stage.tier(), fallback) == Tier.DIAMOND ? List.of(Items.DIAMOND) : List.of(Items.IRON_INGOT, Items.RAW_IRON);
            case STOCK -> stage.item() == Items.FLINT_AND_STEEL ? List.of(Items.FLINT, Items.GRAVEL, Items.IRON_INGOT, Items.RAW_IRON)
                    : stage.item() == Items.WATER_BUCKET ? List.of(Items.WATER_BUCKET, Items.BUCKET, Items.IRON_INGOT, Items.RAW_IRON)
                    : stage.item() == Items.OBSIDIAN ? List.of(Items.OBSIDIAN, Items.LAVA_BUCKET, Items.DIAMOND, Items.DIAMOND_PICKAXE) : List.of(stage.item());
            case FOOD -> food();
            case EXPEDITION -> List.of(Items.DIAMOND, Items.IRON_PICKAXE);
            case PORTAL -> List.of(Items.OBSIDIAN, Items.FLINT_AND_STEEL);
            case BOW -> List.of(Items.BOW, Items.ARROW, Items.STRING, Items.FEATHER, Items.FLINT);
            case TRIP, PREY, EYES, DRAGON -> List.of();
        };
    }

    private static List<Item> food() {
        List<Item> food = new ArrayList<>(CompanionMilestones.READY_FOOD);
        food.addAll(CompanionMilestones.RAW_MEAT);
        return food;
    }

    /** Every mark off with its attempts, and what was put aside or put off named. */
    static String takeBack(Goal goal) {
        Set<String> names = new LinkedHashSet<>();
        for (Milestone stage : goal.book().milestones()) {
            Aside aside = goal.aside.get(stage.key());
            if (aside == null) continue;
            names.add(name(goal, stage, aside));
            goal.counter(stage.key())[0] = 0;
        }
        if (goal.bowPutOff) names.add("лук");
        goal.aside.clear();
        return String.join(", ", names);
    }

    /** The diamond gear turns to iron, or back to diamonds: what was put aside of it for want of the one is another thing now. */
    static void tierChanged(Goal goal) {
        goal.aside.keySet().removeIf(key -> goal.book().milestone(key).tier() == Tier.DIAMOND);
    }

    /**
     * A look at the stages put aside before the next step is chosen: one whose makings turned up is tried again, and with nothing else to take
     * the first not tried again yet is. True when there is none of those either, and the goal has stopped.
     */
    static boolean stopped(CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c, CompanionFacts facts) {
        if (goal.aside.isEmpty()) return false;
        List<Milestone> all = goal.book().milestones();
        goal.aside.keySet().removeIf(key -> goal.book().milestone(key).satisfied(facts, goal.fallback, all));
        for (var entry : goal.aside.entrySet()) {
            Aside aside = entry.getValue();
            boolean turnedUp = false;
            for (var had : aside.had.entrySet()) {
                int now = facts.carried(had.getKey());
                turnedUp |= now > had.getValue();
                had.setValue(Math.min(had.getValue(), now));
            }
            if (turnedUp && !aside.retrying) retry(goal, entry.getKey(), aside);
        }
        if (goal.aside.isEmpty() || open(goal, facts)) return false;
        for (Milestone stage : all) {
            Aside aside = goal.aside.get(stage.key());
            if (aside == null || aside.retried) continue;
            retry(goal, stage.key(), aside);
            if (open(goal, facts)) return false;
        }
        CompanionAgenda.block(data, owner, goal, c, lacking(goal));
        return true;
    }

    /** The one try of a stage put aside for want of iron does not set out on a new round of trips for it. */
    static boolean noIronTrip(Goal goal, Milestone stage) {
        Aside aside = goal.aside.get(stage.key());
        return aside != null && aside.retrying && aside.iron;
    }

    /** Back for one try: the next failure with nothing moved puts it aside again. */
    private static void retry(Goal goal, String key, Aside aside) {
        aside.retrying = true;
        int[] counter = goal.counter(key);
        counter[0] = 0; counter[1] = CompanionAgenda.MAX_FAILURES - 1;
    }

    private static String lacking(Goal goal) {
        String head = "без тебя не выходит: ";
        return head + listed(goal, REASON_LIMIT - head.length(), true);
    }

    /** What is put aside and why, stages of one reason together, no longer than {@code limit}; empty when nothing is. What is being tried now is not. */
    static String listed(Goal goal, int limit) { return listed(goal, limit, false); }

    private static String listed(Goal goal, int limit, boolean tried) {
        Map<String, Set<String>> reasons = new LinkedHashMap<>();
        for (Milestone stage : goal.book().milestones()) {
            Aside aside = goal.aside.get(stage.key());
            if (aside != null && (tried || !aside.retrying)) reasons.computeIfAbsent(first(aside.why), unused -> new LinkedHashSet<>()).add(name(goal, stage, aside));
        }
        if (reasons.isEmpty()) return "";
        List<String> parts = new ArrayList<>(), asked = new ArrayList<>();
        reasons.forEach((why, names) -> { parts.add(String.join(", ", names) + " — " + why); asked.add(asks(why)); });
        // The shortest first: what they leave of their share goes to the longer ones.
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) order.add(i);
        order.sort(Comparator.comparingInt(i -> parts.get(i).length()));
        int left = limit;
        for (int at = 0; at < order.size(); at++) {
            int i = order.get(at);
            parts.set(i, cut(parts.get(i), asked.get(i), left / (order.size() - at) - 2));
            left -= parts.get(i).length() + 2;
        }
        String said = cut(String.join("; ", parts), limit - 1);
        return said.endsWith("…") ? said : said + ".";
    }

    private static String name(Goal goal, Milestone stage, Aside aside) { return aside.iron ? "железо" : stage.label(goal.fallback); }

    private static String cut(String text, int room) {
        return text.length() <= room ? text : text.substring(0, Math.max(1, room - 1)).stripTrailing() + "…";
    }

    /** As {@link #cut(String, int)}, with what comes before the ask cut and the ask left whole, when there is room for both. */
    private static String cut(String part, String ask, int room) {
        if (part.length() <= room || ask.isEmpty() || ask.length() + 4 > room) return cut(part, room);
        return cut(part.substring(0, part.length() - ask.length()).stripTrailing(), room - ask.length() - 1) + " " + ask;
    }

    /** The sentences of a {@link #first} reason from the first ask of the player on; empty when it asks nothing. */
    private static String asks(String why) {
        String[] sentences = why.split("(?<=\\.) ");
        for (int at = 1; at < sentences.length; at++)
            if (ASK.matcher(sentences[at]).find()) return String.join(" ", List.of(sentences).subList(at, sentences.length));
        return "";
    }

    /** The first sentence that says what is lacking, with what is asked of the player after it: a mechanics report opens with its counts, and ends with words about asking again. */
    static String first(String why) {
        String[] sentences = why.replaceFirst("^Выпало \\d+ из \\d+ [^:]*: ", "").split("(?<=\\.) ");
        int at = 0;
        while (at < sentences.length && COUNTS.matcher(sentences[at]).find()) at++;
        if (at == sentences.length) at = 0;
        String sentence = sentences[at];
        // What the player can do about it goes with the reason.
        for (int next = at + 1; next < sentences.length; next++)
            if (ASK.matcher(sentences[next]).find()) sentence += " " + sentences[next];
        return sentence.endsWith(".") ? sentence.substring(0, sentence.length() - 1) : sentence;
    }

    /**
     * A stage that would stop the goal is put aside instead. False when there is nothing to go round to and nothing else put aside: the goal
     * stops as it would without this. An empty trip for iron puts aside every stage that is still to be made of iron.
     */
    static boolean setAside(Goal goal, CompanionEntity c, Milestone milestone, String why) {
        // A full bag is a wait for the player: the goal stops on it, and a freed cell takes it up (CompanionAgendaWaits.roomFreed).
        if (CompanionAgendaWaits.fullBag(why)) return false;
        CompanionFacts facts = CompanionFacts.of(c);
        List<Milestone> all = goal.book().milestones();
        List<Milestone> stages = CompanionAgendaMine.ironTrip(milestone)
                ? all.stream().filter(stage -> !stage.satisfied(facts, goal.fallback, all) && (stage.iron(facts, goal.fallback) > 0
                        || stage.kind() == Kind.MATERIALS && CompanionMilestones.effective(stage.tier(), goal.fallback) == Tier.IRON)).toList()
                : List.of(goal.book().milestone(milestone.key()));
        // A trip to the mine made while the stage it waits for is unmet was made for that stage (the ore for a pickaxe): that one goes aside.
        if (milestone.kind() == Kind.EXPEDITION && !CompanionAgendaMine.ironTrip(milestone)) {
            List<String> first = needs(stages.getFirst(), facts, goal.fallback);
            List<Milestone> unmet = all.stream().filter(stage -> first.contains(stage.key()) && !stage.satisfied(facts, goal.fallback, all)).toList();
            if (!unmet.isEmpty()) stages = unmet;
        }
        if (stages.isEmpty()) return false;
        Set<String> added = new HashSet<>();
        for (Milestone stage : stages) {
            Aside aside = goal.aside.get(stage.key());
            if (aside == null) {
                goal.aside.put(stage.key(), aside = new Aside());
                added.add(stage.key());
            } else aside.retried = true;
            aside.why = why;
            aside.retrying = false;
            aside.iron |= CompanionAgendaMine.ironTrip(milestone) && goal.ironDug;
            aside.had.clear();
            for (Item item : makings(stage, goal.fallback)) aside.had.put(item, facts.carried(item));
            // A mine he could not go down to for want of food is taken up again when food turns up.
            if (milestone.kind() == Kind.EXPEDITION && milestone.foodShort(facts)) for (Item item : food()) aside.had.put(item, facts.carried(item));
        }
        if (!open(goal, facts)) {
            if (goal.aside.size() == added.size()) { added.forEach(goal.aside::remove); return false; }
        }
        // The attempts spent are not held against the try to come.
        stages.forEach(stage -> goal.counter(stage.key())[0] = 0);
        // A mine that stood for another stage (the diamonds wait for their pickaxe) starts anew with it.
        if (stages.stream().noneMatch(stage -> stage.key().equals(milestone.key()))) Arrays.fill(goal.counter(milestone.key()), 0);
        // With the mine put aside under the ground he goes up first: what is left is not to be had from a tunnel. Nor is gravel, water or lava not found down there.
        if ((milestone.kind() == Kind.EXPEDITION || milestone.kind() == Kind.STOCK) && facts.belowMine()) goal.ascendForWood = true;
        if (!open(goal, facts)) {
            added.forEach(key -> goal.aside.get(key).retried = true);
            forget(goal);
            return true;
        }
        forget(goal);
        // One reason is said once, however many stages it stops.
        if (added.isEmpty() || goal.aside.entrySet().stream().anyMatch(entry -> !added.contains(entry.getKey()) && first(entry.getValue().why).equals(first(why)))) return true;
        Milestone next = CompanionAgenda.next(goal, facts);
        String names = String.join(", ", stages.stream().map(stage -> name(goal, stage, goal.aside.get(stage.key()))).distinct().toList());
        c.autonomySay("Пока отложу — " + names + ": " + first(why) + ". Тем временем займусь: " + next.label(goal.fallback) + ".");
        goal.announced = next.key();
        return true;
    }

    /** What the failed stage had asked of the next step goes with it. */
    private static void forget(Goal goal) {
        goal.reason = "";
        goal.descendForOre = false;
        CompanionAgendaMine.anew(goal);
        goal.counter("expedition:iron")[0] = 0;
    }

    /** The one flint or stack of gravel a goal's flint and steel is yet to be made of is no rubble. */
    static boolean wanted(CompanionEntity c, ItemStack drop) {
        if (!drop.is(Items.FLINT) && !drop.is(Items.GRAVEL) || carried(c, Items.FLINT) > 0 || drop.is(Items.GRAVEL) && carried(c, Items.GRAVEL) > 0) return false;
        return flintToMake(c);
    }

    /**
     * As {@link #wanted}, for a stack already in the bag: the first of gravel while a flint and steel has no flint, or the goal is short of
     * arrows, whose flint comes of it placed and broken again (ticket 451). A flint is never thrown out anyway.
     */
    static boolean keeps(CompanionEntity c, ItemStack stack) {
        if (!stack.is(Items.GRAVEL)) return false;
        for (int slot = 0; slot < c.getContainerSize(); slot++)
            if (c.getItem(slot).is(Items.GRAVEL))
                return c.getItem(slot) == stack && (carried(c, Items.FLINT) == 0 && flintToMake(c) || arrowsToMake(c));
        return false;
    }

    private static boolean arrowsToMake(CompanionEntity c) {
        if (c.getServer() == null || c.getOwnerId() == null) return false;
        Goal goal = CompanionAgendaData.get(c.getServer()).active(c.getOwnerId());
        Milestone bow = goal == null || !goal.state.outstanding() ? null : goal.book().milestone("bow");
        return bow != null && (carried(c, Items.BOW) == 0 || carried(c, Items.ARROW) < bow.count());
    }

    private static boolean flintToMake(CompanionEntity c) {
        if (c.getServer() == null || c.getOwnerId() == null) return false;
        Goal goal = CompanionAgendaData.get(c.getServer()).active(c.getOwnerId());
        return goal != null && goal.state.outstanding() && goal.book().milestone("stock:flint_and_steel") != null && carried(c, Items.FLINT_AND_STEEL) == 0;
    }

    private static int carried(CompanionEntity c, Item item) {
        int count = c.getMainHandItem().is(item) || c.getOffhandItem().is(item) ? 1 : 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }
}
