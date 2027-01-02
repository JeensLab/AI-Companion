package dev.aicompanion.entity;

import dev.aicompanion.client.CompanionFarMarker;
import dev.aicompanion.client.CompanionNumbers;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/**
 * Task 48: where he is and what he waits for, as the task window (J) and «где ты?» tell it. Read on the server thread only when
 * asked (the window while it is open, the question), never every tick.
 */
final class CompanionWhereabouts {
    /** A smaller difference in height is not told, as at the far mark (CompanionFarMarker). */
    private static final double HIGH = 10;

    private CompanionWhereabouts() { }

    /** «Где» of the task window: «X, Y, Z · 140 блоков, ниже на 30 · здоровье 14/20»; another world instead of the distance. */
    static String line(CompanionEntity c, ServerPlayer player) {
        int blocks = blocks(c, player);
        String far = c.level() != player.level() ? CompanionFarMarker.elsewhere(c.getName().getString(), c.level().dimension())
                : blocks + " " + CompanionCourse.blocksWord(blocks) + height(c, player);
        return coordinates(c) + " · " + far + " · здоровье " + CompanionEating.health(c.getHealth()) + "/" + CompanionEating.health(c.getMaxHealth());
    }

    /** The answer to «где ты?». The voice stops before «Координаты:» (CompanionDialogue.speakable), the chat shows them. */
    static String answer(CompanionEntity c, ServerPlayer player) {
        if (c.level() != player.level()) return CompanionFarMarker.elsewhere("Я", c.level().dimension()) + ".";
        if (c.distanceTo(player) <= CompanionWhereGoing.NEAR) return "Рядом с тобой.";
        int blocks = blocks(c, player);
        // «В 21 блоке», «в 11 блоках»: the prepositional case.
        String word = CompanionNumbers.plural(blocks, "блоке", "блоках", "блоках");
        return "В " + blocks + " " + word + " от тебя" + height(c, player) + ". Координаты: " + coordinates(c);
    }

    /**
     * «Нужно» of the task window: the first thing he waits for, empty when nothing. The obstacle of a long goal counts only while the goal
     * stands (stopped, or waiting for food): a working goal keeps the tail of its last step's report there, and that is no need.
     */
    static String needs(CompanionEntity c, CompanionAgendaView.View agenda) {
        if (agenda != null && !agenda.obstacle().isEmpty() && (agenda.state() == CompanionAgenda.State.BLOCKED || waitsForFood(c))) return agenda.obstacle();
        if (c.goals().state() == CompanionGoals.State.BLOCKED) return "кирки — " + c.goals().reason();
        if (CompanionEating.woundedWithoutFood(c)) return "еда — я ранен, а есть нечего";
        return "";
    }

    /** A time to wait to is set only by a goal that waits (CompanionAgendaWaits); its reason then says what for. */
    private static boolean waitsForFood(CompanionEntity c) {
        var goal = CompanionAgendaData.get(c.getServer()).active(c.getOwnerId());
        return goal != null && c.level().getGameTime() < goal.waitUntil;
    }

    private static int blocks(CompanionEntity c, ServerPlayer player) { return Math.round(c.distanceTo(player)); }

    private static String height(CompanionEntity c, ServerPlayer player) {
        double dy = c.getY() - player.getY();
        return Math.abs(dy) < HIGH ? "" : (dy > 0 ? ", выше на " : ", ниже на ") + Math.round(Math.abs(dy));
    }

    private static String coordinates(CompanionEntity c) {
        BlockPos at = c.blockPosition();
        return at.getX() + ", " + at.getY() + ", " + at.getZ();
    }
}
