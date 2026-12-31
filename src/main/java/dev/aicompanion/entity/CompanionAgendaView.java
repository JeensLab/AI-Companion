package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionAgenda.State;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.entity.CompanionMilestones.Milestone;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What the player (task screen) and the model (the context line) are told of the long goals: one reading of the milestones
 * against the facts, immutable, so neither side holds the live goal. Only a goal that is not over is shown.
 */
public final class CompanionAgendaView {
    private static final int OBSTACLE_LIMIT = 200;
    /** TOGETHER: made with the player, not by him alone. */
    public enum Mark { DONE, CURRENT, LATER, TOGETHER, OBSTACLE }

    public record Line(String label, Mark mark) { }

    /**
     * @param goal          the goal the lines tell about: the working one, or the deferred one when none works
     * @param deferredOnly  no goal works; {@code goal} waits in the deferred slot
     * @param now           what he does, or why he does not
     * @param obstacle      why the goal does not advance; empty when nothing stands in its way
     * @param deferredTitle the other goal in the deferred slot; empty when there is none
     * @param pickaxesFirst an outstanding pickaxe order takes «продолжай» first, so the long goal cannot be resumed yet
     */
    public record View(UUID goal, String title, State state, boolean deferredOnly, String now, String obstacle,
                       List<Line> lines, String deferredTitle, boolean pickaxesFirst) {
        /** «Продолжай» changes something: a paused, held or blocked goal goes on, a deferred one comes back. */
        public boolean canResume() {
            return !pickaxesFirst && (deferredOnly || state == State.HELD || state == State.INTERRUPTED || state == State.BLOCKED);
        }

        /** The deferred slot holds one goal; a working goal can step aside only into an empty one. */
        public boolean canDefer() { return !deferredOnly && deferredTitle.isEmpty(); }

        /** The line of the model's context: «Долгая цель: …; сейчас: …; сделано: …; дальше: …; вместе с игроком: …; помеха: …; отложена: …». */
        public String contextLine() {
            if (deferredOnly) return "Долгая цель: нет; отложена: «" + title + "»";
            StringBuilder text = new StringBuilder("Долгая цель: «").append(title).append("»; сейчас: ").append(now);
            section(text, "сделано", Mark.DONE);
            section(text, "дальше", Mark.LATER);
            section(text, "вместе с игроком", Mark.TOGETHER);
            if (!obstacle.isEmpty()) text.append("; помеха: ").append(obstacle);
            if (!deferredTitle.isEmpty()) text.append("; отложена: «").append(deferredTitle).append('»');
            return text.toString();
        }

        private void section(StringBuilder text, String name, Mark mark) {
            List<String> labels = lines.stream().filter(line -> line.mark() == mark).map(Line::label).toList();
            if (!labels.isEmpty()) text.append("; ").append(name).append(": ").append(String.join(", ", labels));
        }
    }

    private CompanionAgendaView() { }

    /** The answer to «что делаешь» and «как там цель». */
    static String statusText(CompanionAgendaData data, UUID owner, CompanionEntity c) {
        Goal goal = data.active(owner), deferred = data.deferred(owner);
        if (goal == null) return deferred == null ? "Долгой цели нет." : "Отложена цель «" + deferred.book().title() + "».";
        var book = goal.book();
        CompanionFacts facts = CompanionFacts.of(c);
        Milestone next = CompanionAgenda.next(goal, facts);
        String title = "«" + goal.title() + "»";
        StringBuilder text = new StringBuilder(switch (goal.state) {
            case ACTIVE -> "Цель " + title + ". Сейчас: " + CompanionAgendaSaid.current(owner, goal, facts) + ".";
            case INTERRUPTED -> "Цель " + title + ": отвлёкся на твою просьбу, потом сам вернусь к ней.";
            case HELD -> "Цель " + title + " на паузе: скажи «продолжай».";
            case PAUSED_DANGER -> "Цель " + title + ": сначала разберусь с опасностью.";
            case BLOCKED -> "Цель " + title + " стоит: " + goal.reason;
            case COMPLETED -> "Цель " + title + " выполнена.";
            case CANCELLED -> "Цель " + title + " отменена.";
            case TOGETHER -> "Цель " + title + ". " + (next == null ? "" : CompanionAgendaTogether.words(next, facts));
        });
        if (goal.state.outstanding()) {
            List<String> done = new ArrayList<>(), later = new ArrayList<>(), together = new ArrayList<>();
            String at = goal.state == State.ACTIVE ? CompanionAgendaSaid.currentKey(owner, goal, facts) : next == null ? null : next.key();
            for (Milestone milestone : book.milestones()) {
                if (milestone.satisfied(facts, goal.fallback, book.milestones())) done.add(milestone.label(goal.fallback));
                else if (!milestone.key().equals(at) && (facts.home() || !CompanionAgendaTogether.passes(goal, milestone, facts))) (milestone.supported() ? later : together).add(milestone.label(goal.fallback));
            }
            if (!done.isEmpty()) text.append(" Сделано: ").append(String.join(", ", done)).append('.');
            if (!later.isEmpty()) text.append(CompanionAgendaTogether.before(goal, facts)).append(String.join(", ", later)).append('.');
            if (!together.isEmpty()) text.append(" Вместе с тобой: ").append(String.join(", ", together)).append('.');
        }
        String aside = goal.state.outstanding() && goal.state != State.BLOCKED ? CompanionAgendaDetour.listed(goal, OBSTACLE_LIMIT) : "";
        if (!aside.isEmpty()) text.append(" Отложил — ").append(aside);
        if (deferred != null) text.append(" Отложена цель «").append(deferred.book().title()).append("».");
        return text.toString();
    }

    /** The goal a button of the screen or a phrase acts on: the working one, else the deferred one. Null when there is none. */
    static UUID target(CompanionEntity c) {
        Goal goal = shown(c);
        return goal == null ? null : goal.id;
    }

    static Goal shown(CompanionEntity c) {
        if (c.getServer() == null || c.getOwnerId() == null) return null;
        CompanionAgendaData data = CompanionAgendaData.get(c.getServer());
        Goal active = data.active(c.getOwnerId());
        return active != null && active.state.outstanding() ? active : data.deferred(c.getOwnerId());
    }

    /** Null when the player has no long goal that is not over. Server thread only. */
    public static View of(CompanionEntity c) {
        Goal goal = shown(c);
        if (goal == null) return null;
        CompanionAgendaData data = CompanionAgendaData.get(c.getServer());
        boolean deferredOnly = data.active(c.getOwnerId()) != goal;
        Goal other = deferredOnly ? null : data.deferred(c.getOwnerId());
        CompanionFacts facts = CompanionFacts.of(c);
        List<Milestone> all = goal.book().milestones();
        boolean hindered = goal.state == State.BLOCKED || goal.state == State.ACTIVE && !goal.reason.isBlank();
        List<Line> lines = new ArrayList<>();
        Milestone next = CompanionAgenda.next(goal, facts);
        UUID owner = c.getOwnerId();
        String stage = next == null ? "" : goal.state == State.TOGETHER ? CompanionAgendaTogether.words(next, facts) : CompanionAgendaSaid.current(owner, goal, facts);
        String at = CompanionAgendaSaid.currentKey(owner, goal, facts);
        // What he is at may be no line of the list (a batch, a stow): then the next one is marked.
        String marked = all.stream().anyMatch(milestone -> milestone.key().equals(at)) ? at : next == null ? null : next.key();
        for (Milestone milestone : all) {
            // Away from home what is made there is not ahead of them.
            if (!facts.home() && CompanionAgendaTogether.passes(goal, milestone, facts) && !milestone.satisfied(facts, goal.fallback, all)) continue;
            Mark mark = milestone.satisfied(facts, goal.fallback, all) ? Mark.DONE
                    : milestone.key().equals(marked) ? hindered ? Mark.OBSTACLE : Mark.CURRENT
                    : milestone.supported() ? Mark.LATER : Mark.TOGETHER;
            lines.add(new Line(milestone.label(goal.fallback), mark));
        }
        String aside = CompanionAgendaDetour.listed(goal, OBSTACLE_LIMIT - "отложено: ".length());
        String obstacle = hindered && !stage.isEmpty() ? goal.reason.strip() : aside.isEmpty() ? "" : "отложено: " + aside;
        // The reason is the tail of a mechanics report: kept short, it goes into every prompt and into synced entity data.
        if (obstacle.length() > OBSTACLE_LIMIT) obstacle = obstacle.substring(0, OBSTACLE_LIMIT - 1) + "…";
        return new View(goal.id, goal.book().title(), goal.state, deferredOnly, now(goal.state, deferredOnly, stage),
                obstacle, List.copyOf(lines), other == null ? "" : other.book().title(), c.goals().outstanding());
    }

    /** The context line for the entity's synced data; empty when there is no long goal. */
    public static String line(CompanionEntity c) {
        View view = of(c);
        return view == null ? "" : view.contextLine();
    }

    private static String now(State state, boolean deferredOnly, String stage) {
        if (deferredOnly) return "отложена, вернусь к ней по слову «продолжай»";
        String at = stage.isEmpty() ? "" : " (этап: " + stage + ")";
        return switch (state) {
            case ACTIVE, TOGETHER -> stage.isEmpty() ? "проверяю, что осталось" : stage;
            case INTERRUPTED -> "отвлёкся на просьбу игрока, потом сам вернусь к цели" + at;
            case HELD -> "на паузе, жду слова «продолжай»" + at;
            case PAUSED_DANGER -> "пауза, сначала разберусь с опасностью" + at;
            case BLOCKED -> "стою, нужна помощь игрока" + at;
            case COMPLETED, CANCELLED -> "";
        };
    }
}
