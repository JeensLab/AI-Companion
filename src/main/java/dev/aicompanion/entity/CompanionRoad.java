package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionAgenda.State;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The road to the dragon in his words: what is next on it, read from the stages of the long goal and from no list of its own; and the goal that
 * stands, which he names as it is put off and again when the player is back the next day. Server thread only.
 */
public final class CompanionRoad {
    /** The item of «companion where_going»: «что дальше?» alone, «что нужно для Края?» with the place after it. */
    public static final String ASKED = "road", NETHER = "nether", END = "end", DRAGON = "dragon";
    private static final String DRAGON_GOAL = "defeat_ender_dragon";
    /** More stages than this are not listed: the nearest two and the last two stand for them. */
    private static final int LISTED = 3;
    /** After the greeting; and how long he may be away or in a fight before the reminder is no longer worth saying. */
    private static final int BACK_DELAY_TICKS = 20 * 10, BACK_LIMIT_TICKS = 20 * 60 * 5;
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
        return goal == null || goal.state != State.HELD && goal.state != State.BLOCKED ? "" : " Цель «" + goal.book().title() + "» ждёт: скажи «продолжай».";
    }

    static void returned(ServerPlayer player) { BACK.put(player.getUUID(), now(player) + BACK_DELAY_TICKS); }

    /** Once a second for a player in the world: the one back from a long absence hears where they stopped, when his companion is beside him and at peace. */
    static void remind(ServerPlayer player) {
        Long from = BACK.get(player.getUUID());
        if (from == null || now(player) < from) return;
        boolean late = now(player) > from + BACK_LIMIT_TICKS;
        CompanionEntity c = CompanionEvents.getOwnedCompanion(player);
        if (!late && (c == null || c.level() != player.level() || c.fighting())) return;
        BACK.remove(player.getUUID());
        Goal goal = CompanionAgendaData.get(player.server).active(player.getUUID());
        if (late || goal == null || !goal.state.outstanding() || goal.state.suppressesDeeds()) return;
        Milestone next = CompanionAgenda.next(goal, CompanionFacts.of(c));
        c.autonomySay("Мы остановились на цели «" + goal.book().title() + "»" + (next == null ? "" : ", дальше — " + next.label(goal.fallback))
                + ". Продолжим? Скажи «продолжай».", false);
    }

    private static long now(ServerPlayer player) { return player.server.overworld().getGameTime(); }

    // ---- What is next ----

    /** {@code to}: the place asked about, empty for «что дальше?». */
    static String answer(CompanionEntity c, ServerPlayer player, String to) {
        CompanionFacts facts = CompanionFacts.of(c);
        Goal goal = CompanionAgendaView.shown(c);
        if (to.isEmpty() && goal != null) return ofGoal(goal, facts);
        if (facts.dragonDead()) return "Дракона мы уже победили, дорога пройдена. Дальше — что сам захочешь.";
        String here = player.level().dimension() == Level.NETHER ? NETHER : player.level().dimension() == Level.END ? END : "";
        if (!to.isEmpty() && to.equals(here)) return "Так мы уже здесь.";
        boolean mine = goal != null && goal.playbook.equals(DRAGON_GOAL);
        List<Milestone> ahead = ahead(mine ? goal.book().milestones() : CompanionPlaybooks.of(DRAGON_GOAL, 0).milestones(), mine && goal.fallback, facts, player, here, to);
        if (to.isEmpty()) return next(ahead) + offer(ahead.getFirst(), goal, to);
        String place = to.equals(NETHER) ? "Для Незера" : to.equals(END) ? "Для Края" : "Для дракона";
        if (ahead.isEmpty()) return place + " всё готово. Веди, я с тобой.";
        int size = ahead.size();
        return place + (size <= LISTED ? " не хватает: " + labels(ahead) : " сперва нужно: " + labels(ahead.subList(0, 2)) + ". А под конец: " + labels(ahead.subList(size - 2, size)))
                + "." + offer(ahead.getFirst(), goal, to);
    }

    private static String ofGoal(Goal goal, CompanionFacts facts) {
        List<Milestone> all = goal.book().milestones();
        Milestone next = CompanionAgenda.next(goal, facts);
        if (next == null) return "Дальше — закончить цель «" + goal.book().title() + "»." + offer(all.getLast(), goal, "");
        if (goal.state == State.BLOCKED && next.supported()) return "Цель «" + goal.book().title() + "» стоит: " + goal.reason + " Скажи «продолжай», когда можно будет.";
        List<Milestone> ahead = all.subList(all.indexOf(next), all.size()).stream().filter(stage -> !stage.satisfied(facts, goal.fallback, all)).toList();
        return next(ahead) + offer(next, goal, "");
    }

    /**
     * The stages not made yet, up to the place asked about. In the Nether and in the End what comes before them is behind; what the player
     * carries himself is not asked of him.
     */
    private static List<Milestone> ahead(List<Milestone> all, boolean fallback, CompanionFacts facts, ServerPlayer player, String here, String to) {
        List<Milestone> ahead = new ArrayList<>();
        for (Milestone stage : all) {
            if (at(stage, to)) break;
            if (at(stage, here)) { ahead.clear(); continue; }
            boolean carried = stage.kind() == Kind.STOCK && player.getInventory().countItem(stage.item()) + facts.carried(stage.item()) >= stage.count();
            if (!carried && !stage.satisfied(facts, fallback, all)) ahead.add(stage);
        }
        return ahead;
    }

    /** By the last word of its key: the stage of the journey into the place, or the dragon itself. */
    private static boolean at(Milestone stage, String place) { return !place.isEmpty() && (stage.key().equals(place) || stage.key().endsWith(":" + place)); }

    private static String next(List<Milestone> ahead) {
        return "Дальше — " + ahead.getFirst().label(false) + (ahead.size() > 1 ? ", потом — " + ahead.get(1).label(false) : "") + ".";
    }

    private static String labels(List<Milestone> stages) { return stages.stream().map(stage -> stage.label(false)).collect(Collectors.joining(", ")); }

    /** What he does about the stage: the goal it belongs to is at work or waits for the word, or there is none yet and the player hears how to set it. */
    private static String offer(Milestone stage, Goal goal, String to) {
        if (!stage.supported()) return " Это вместе: веди, я с тобой.";
        if (goal == null || goal.book().milestone(stage.key()) == null)
            return to.equals(NETHER) && CompanionPlaybooks.of("prepare_nether", 0).milestone(stage.key()) != null ? " Скажи «подготовься к Незеру», и займусь." : " Скажи «победи дракона», и займусь.";
        return goal.state == State.ACTIVE || goal.state == State.PAUSED_DANGER ? " Уже занимаюсь."
                : goal.state == State.INTERRUPTED ? " Закончу с твоей просьбой и займусь." : " Скажи «продолжай», и займусь.";
    }
}
