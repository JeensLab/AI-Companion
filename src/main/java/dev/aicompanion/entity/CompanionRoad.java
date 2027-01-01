package dev.aicompanion.entity;

import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionAgenda.State;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

/**
 * The road to the dragon in his words: what is next on it, read from the stages of the long goal and from no list of its own; and the goal that
 * stands, which he names as it is put off and again when the player is back the next day. Server thread only.
 */
public final class CompanionRoad {
    /** The item of «companion where_going»: «что дальше?» alone, «что нужно для Края?» with the place after it. */
    public static final String ASKED = "road", NETHER = "nether", END = "end", DRAGON = "dragon";
    /** The answer when the server has no data for the question: the client hands it to the model, and nothing is said of its own. */
    public static final String ASK_MODEL = "road:ask_model";
    private static final String DRAGON_GOAL = "defeat_ender_dragon";
    /** More stages than this are not listed: the nearest two and the last two stand for them. */
    private static final int LISTED = 3;
    /** Players back after a long absence, and the game time the goal they stopped at is to be named from. */
    private static final Map<UUID, Long> BACK = new HashMap<>();

    private CompanionRoad() { }

    static void clear() { BACK.clear(); }

    // ---- The goal that stands ----

    /** «Иди за мной», «стой»: said once, as the goal is put off. */
    static void putOff(Goal goal, CompanionEntity c) {
        String line = "Цель «" + goal.book().title() + "» пока на паузе. Скажи «продолжай», и вернусь к ней.";
        ServerPlayer owner = c.getOwnerPlayer();
        // He goes after the player through a portal: what he says in this world is not heard in that one.
        if (owner != null && owner.level() != c.level()) owner.sendSystemMessage(Component.literal(c.getName().getString() + ": " + line));
        else c.autonomySay(line, false);
    }

    /** After «ничем особенным»: the goal that waits for the player's word, or nothing. */
    static String waiting(CompanionEntity c) {
        Goal goal = CompanionAgendaView.shown(c);
        if (goal == null || goal.state != State.HELD && goal.state != State.BLOCKED) return "";
        // One he was told to put off is not led on: only the word brings it back.
        boolean together = goal == CompanionAgendaData.get(c.getServer()).active(c.getOwnerId()) && together(CompanionAgenda.next(goal, CompanionFacts.of(c)));
        return " Цель «" + goal.book().title() + "» ждёт: " + (together ? "это вместе, веди, я с тобой." : "скажи «продолжай».");
    }

    /** A step he does not make alone: «продолжай» would not move it, the player's lead does. */
    private static boolean together(Milestone next) { return next != null && !next.supported(); }

    /** Ticks after the greeting before the goal reminder may be said. */
    static int returnDelayTicks(int seconds) { return 20 * seconds; }

    /** Ticks after the greeting during which the goal reminder may still be said. */
    static int returnWindowTicks(int minutes) { return 20 * 60 * minutes; }

    /** The game time from which the goal reminder may be said. */
    static long reminderFrom(long now, int delayTicks) { return now + delayTicks; }

    /** The reminder still waits: its delay has not run out. */
    static boolean reminderWaits(long now, long from) { return now < from; }

    /** The reminder is too late: only strictly past its window is late. */
    static boolean reminderLate(long now, long from, int windowTicks) { return now > from + windowTicks; }

    static void returned(ServerPlayer player) {
        BACK.put(player.getUUID(), reminderFrom(now(player), returnDelayTicks(OpenRouterConfig.intSetting(OpenRouterConfig.RETURN_REMINDER_DELAY_SECONDS))));
    }

    /** Once a second for a player in the world: the one back from a long absence hears where they stopped, when his companion is beside him and at peace. */
    static void remind(ServerPlayer player) {
        Long from = BACK.get(player.getUUID());
        if (from == null || reminderWaits(now(player), from)) return;
        boolean late = reminderLate(now(player), from, returnWindowTicks(OpenRouterConfig.intSetting(OpenRouterConfig.RETURN_REMINDER_WINDOW_MINUTES)));
        CompanionEntity c = CompanionEvents.getOwnedCompanion(player);
        if (!late && (c == null || c.level() != player.level() || c.fighting())) return;
        BACK.remove(player.getUUID());
        Goal goal = CompanionAgendaData.get(player.server).active(player.getUUID());
        if (late || goal == null || !goal.state.outstanding() || goal.state.suppressesDeeds()) return;
        Milestone next = CompanionAgenda.next(goal, CompanionFacts.of(c));
        c.autonomySay("Мы остановились на цели «" + goal.book().title() + "»" + (next == null ? "" : ", дальше — " + next.label(goal.fallback))
                + (together(next) ? ". Это вместе: веди, я с тобой." : ". Продолжим? Скажи «продолжай»."), false);
    }

    private static long now(ServerPlayer player) { return player.server.overworld().getGameTime(); }

    // ---- What is next ----

    /** {@code to}: the place asked about, empty for «что дальше?». */
    static String answer(CompanionEntity c, ServerPlayer player, String to) {
        CompanionFacts facts = CompanionFacts.of(c);
        Goal goal = CompanionAgendaView.shown(c);
        if (to.isEmpty() && goal != null) return ofGoal(goal, facts);
        // After the dragon the way into the Nether or the End is another matter, not this road's.
        if (facts.dragonDead()) return to.isEmpty() || to.equals(DRAGON) ? "Дракона мы уже победили, дорога пройдена. Дальше — что сам захочешь." : ASK_MODEL;
        String here = player.level().dimension() == Level.NETHER ? NETHER : player.level().dimension() == Level.END ? END : "";
        if (!to.isEmpty() && to.equals(here)) return "Так мы уже здесь.";
        // Seen the stronghold, not the End: the eyes not in the bags may be in the frames, which nobody here has counted.
        if (!to.equals(NETHER) && got(player, "story/follow_ender_eye") && !got(player, "story/enter_the_end")
                && have(facts, player, Items.ENDER_EYE) < CompanionMilestones.FRAMES) return ASK_MODEL;
        boolean mine = goal != null && goal.playbook.equals(DRAGON_GOAL);
        // No diamonds were to be had: iron will do for the road too, whatever goal has found that out.
        boolean fallback = goal != null && goal.fallback;
        // As in the goal: the eyes to spare are for finding the stronghold, and are not asked for once it is found.
        int eyes = CompanionMilestones.eyesWanted(got(player, "story/follow_ender_eye") ? Set.of("trip:stronghold") : Set.of());
        List<Milestone> ahead = ahead(mine ? goal.book().milestones()
                : CompanionPlaybooks.of(DRAGON_GOAL, 0).milestones().stream().map(stage -> stage.wanting(eyes)).toList(), fallback, facts, player, here, to);
        if (to.isEmpty()) return next(ahead, fallback) + offer(ahead.getFirst(), goal, to, facts);
        String place = to.equals(NETHER) ? "Для Незера" : to.equals(END) ? "Для Края" : "Для дракона";
        if (ahead.isEmpty()) return place + " всё готово. Веди, я с тобой.";
        int size = ahead.size();
        return place + (size <= LISTED ? " не хватает: " + labels(ahead, fallback) : " сперва нужно: " + labels(ahead.subList(0, 2), fallback) + ". А под конец: " + labels(ahead.subList(size - 2, size), fallback))
                + "." + offer(ahead.getFirst(), goal, to, facts);
    }

    private static String ofGoal(Goal goal, CompanionFacts facts) {
        List<Milestone> all = goal.book().milestones();
        Milestone next = CompanionAgenda.next(goal, facts);
        if (next == null) return "Дальше — закончить цель «" + goal.book().title() + "»." + offer(all.getLast(), goal, "", facts);
        if (goal.state == State.BLOCKED && next.supported()) return "Цель «" + goal.book().title() + "» стоит: " + goal.reason + " Скажи «продолжай», когда можно будет.";
        List<Milestone> ahead = all.subList(all.indexOf(next), all.size()).stream().filter(stage -> !stage.satisfied(facts, goal.fallback, all)).toList();
        return next(ahead, goal.fallback) + offer(next, goal, "", facts);
    }

    /**
     * The stages not made yet, up to the place asked about, by what is in the two bags and where the player has been. In the Nether and in the
     * End what comes before them is behind, but for a place asked about the gear for the fight is still counted.
     */
    private static List<Milestone> ahead(List<Milestone> all, boolean fallback, CompanionFacts facts, ServerPlayer player, String here, String to) {
        List<Milestone> ahead = new ArrayList<>();
        for (Milestone stage : all) {
            if (at(stage, to)) break;
            if (at(stage, here)) { ahead.removeIf(before -> to.isEmpty() || !forTheFight(before)); continue; }
            if (!made(stage, fallback, all, facts, player)) ahead.add(stage);
            // With the eyes in the bags, or the End seen, the Nether and its portal are behind.
            else if (stage.kind() == Kind.EYES || stage.key().equals("trip:end"))
                ahead.removeIf(before -> !before.supported() || before.kind() == Kind.PORTAL || before.item() == Items.OBSIDIAN);
        }
        return ahead;
    }

    private static boolean forTheFight(Milestone stage) {
        return stage.kind() == Kind.PIECE || stage.kind() == Kind.FOOD || stage.kind() == Kind.BOW || stage.item() == Items.WATER_BUCKET;
    }

    private static boolean made(Milestone stage, boolean fallback, List<Milestone> all, CompanionFacts facts, ServerPlayer player) {
        if (stage.satisfied(facts, fallback, all)) return true;
        ToIntFunction<Item> have = item -> have(facts, player, item);
        return switch (stage.kind()) {
            case STOCK -> have.applyAsInt(stage.item()) >= stage.count() || stage.item() == Items.OBSIDIAN && CompanionMilestones.rodsForFrames(have, all);
            case BOW -> have.applyAsInt(Items.BOW) > 0 && have.applyAsInt(Items.ARROW) >= stage.count();
            // As in the goal: the way to the Nether is for the frames only, the spare is no reason to go.
            case PORTAL -> CompanionMilestones.rodsForFrames(have, all);
            case TRIP -> stage.item() != null && CompanionMilestones.rodsForFrames(have, all) || got(player, switch (stage.key()) {
                case "trip:nether" -> "story/enter_the_nether";
                case "trip:fortress" -> "nether/find_fortress";
                case "trip:stronghold" -> "story/follow_ender_eye";
                default -> "story/enter_the_end";
            });
            case PREY -> CompanionMilestones.toGet(have, stage.item(), stage.count()) == 0;
            case EYES -> have.applyAsInt(Items.ENDER_EYE) >= stage.count();
            case PIECE, MATERIALS, FOOD, EXPEDITION, DRAGON -> false;
        };
    }

    /** In his bag and the player's, wherever the player stands. */
    private static int have(CompanionFacts facts, ServerPlayer player, Item item) { return facts.carried(item) + player.getInventory().countItem(item); }

    private static boolean got(ServerPlayer player, String advancement) {
        var known = player.server.getAdvancements().get(ResourceLocation.withDefaultNamespace(advancement));
        return known != null && player.getAdvancements().getOrStartProgress(known).isDone();
    }

    /** By the last word of its key: the stage of the journey into the place, or the dragon itself. */
    private static boolean at(Milestone stage, String place) { return !place.isEmpty() && (stage.key().equals(place) || stage.key().endsWith(":" + place)); }

    private static String next(List<Milestone> ahead, boolean fallback) {
        return "Дальше — " + ahead.getFirst().label(fallback) + (ahead.size() > 1 ? ", потом — " + ahead.get(1).label(fallback) : "") + ".";
    }

    private static String labels(List<Milestone> stages, boolean fallback) { return stages.stream().map(stage -> stage.label(fallback)).collect(Collectors.joining(", ")); }

    /** What he does about the stage: the goal it belongs to is at work or waits for the word, or there is none yet and the player hears how to set it. */
    private static String offer(Milestone stage, Goal goal, String to, CompanionFacts facts) {
        if (!stage.supported()) return " Это вместе: веди, я с тобой.";
        if (!facts.home()) return " Это делается дома, в обычном мире.";
        if (goal == null || goal.book().milestone(stage.key()) == null)
            return to.equals(NETHER) && CompanionPlaybooks.of("prepare_nether", 0).milestone(stage.key()) != null ? " Скажи «подготовься к Незеру», и займусь." : " Скажи «победи дракона», и займусь.";
        return goal.state == State.ACTIVE || goal.state == State.PAUSED_DANGER ? " Уже занимаюсь."
                : goal.state == State.INTERRUPTED ? " Закончу с твоей просьбой и займусь." : " Скажи «продолжай», и займусь.";
    }
}
