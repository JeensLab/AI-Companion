package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** How an expedition step ends (moved out of {@link CompanionExpedition}): the text it says, the result it finishes with, and the stop kept for the next order. */
final class CompanionExpeditionEnd {
    private final CompanionWork w;

    CompanionExpeditionEnd(CompanionWork w) { this.w = w; }

    /** The report of the step: the ore and the depth, what the cave left, why it stopped, and what he could not take or hold. */
    String text(CompanionExpedition.Ending ending, String why, CompanionOre.Kind kind, int gained, int stairSteps, String caveNotes, boolean missedOrdered,
                boolean unheld, boolean surfaceOnly) {
        String text = CompanionExpeditionReport.of(w, kind, gained, stairSteps) + (caveNotes.isEmpty() ? "" : " " + caveNotes) + " " + why + rememberStop(ending, gained, surfaceOnly);
        if (missedOrdered && gained == 0) text += kind == CompanionOre.Kind.DIAMOND ? " Видел алмазную руду, но взять её нечем: нужна железная кирка." : " Видел руду (" + kind.oreName + "), но взять её нечем: нужна кирка покрепче.";
        if (unheld) text += " Чанки вокруг шахты удержать не удалось.";
        return text.strip();
    }

    static CompanionActionResult result(CompanionExpedition.Ending ending, String text) {
        return switch (ending) {
            case FOUND -> CompanionActionResult.ok(text);
            case SUPPLIES -> CompanionActionResult.shortage(text);
            case BLOCKED -> CompanionActionResult.blocked(text);
            case TIMEOUT -> CompanionActionResult.timeout(text);
            case RETREAT -> CompanionActionResult.blocked(text);
        };
    }

    /** Keeps the stop for the next order, and says so when every way from it was tried. */
    private String rememberStop(CompanionExpedition.Ending ending, int gained, boolean surfaceOnly) {
        if (surfaceOnly || ending == CompanionExpedition.Ending.RETREAT) { w.mine.stopForgotten(); return ""; }
        BlockPos here = w.owner.blockPosition();
        if (ending == CompanionExpedition.Ending.FOUND || gained > 0 || !CompanionExpeditionRecord.deep((ServerLevel) w.owner.level(), w.mine, here)) { w.mine.stopForgotten(); return ""; }
        w.mine.stopped(here, ending.ordinal());
        return w.mine.stopFinal() ? " Лестницу заново отсюда и подъём наверх уже пробовал: сам отсюда не выберусь." : "";
    }
}
