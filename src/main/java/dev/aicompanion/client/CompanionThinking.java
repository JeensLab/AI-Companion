package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Issue #32: an answer took 58 s on stream, and «думает…» over the hotbar faded in three seconds — the player asked again,
 * opened the tasks, found nothing there and said he had broken. While a request of the player waits for the model, a line
 * of its own above the hotbar says so with the seconds (other notices there stay readable); it goes with the answer or error.
 * Render thread only.
 */
final class CompanionThinking {
    private CompanionThinking() { }

    static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "thinking");

    /**
     * A request in the model queue, with what decides whether its answer will be heard: one asked before leaving the world
     * or «забудь всё», or before «стоп» or another order of the player's that drops pending plans, is thrown away when it comes.
     */
    private record Asked(long at, long session, long sent, CompanionActionExecutor actions) {
        boolean heard() { return session == OpenRouterClient.generation() && actions.stands(sent); }
    }

    private static final ArrayDeque<Asked> ASKED = new ArrayDeque<>();
    private static long answeredAt;

    /** A request of the player joins the model queue. */
    static void asked(CompanionActionExecutor actions) {
        Asked asked = new Asked(Util.getMillis(), OpenRouterClient.generation(), actions.messageSent(), actions);
        ASKED.addLast(asked);
        // Ticket 40: a model answer is ~2 s of silence; when this one is slow, a short «хм» in his voice fills it.
        // The filler is a nicety: whatever goes wrong with it must not keep the request from the model.
        try {
            String voice = CompanionSpeech.prepareFiller();
            if (voice == null) return;
            // Asked again where the sound starts: «стоп» or the switch turned meanwhile must not be answered with a «хм».
            BooleanSupplier stillWaited = () -> waiting() && waitedFor() == asked;
            CompletableFuture.delayedExecutor(FILLER_DELAY_MS, TimeUnit.MILLISECONDS).execute(() -> Minecraft.getInstance().execute(() -> {
                if (stillWaited.getAsBoolean()) CompanionSpeech.sayFiller(voice, stillWaited);
            }));
        } catch (RuntimeException error) {
            // The class only: the text of a speech error may hold the key.
            CompanionDiagnostics.event("", "filler_unavailable", "reason", "prepare_failed", "error", error.getClass().getSimpleName());
        }
    }

    /** A quick answer comes without a filler before it. */
    private static final long FILLER_DELAY_MS = 700;

    /** The oldest request got its answer or error (the queue answers in order); the next one goes to the model now. */
    static void answered() {
        Asked done = ASKED.pollFirst();
        // An answer thrown away was never heard: the count of the request behind it goes on.
        if (done != null && done.heard()) answeredAt = Util.getMillis();
    }

    private static Asked waitedFor() {
        for (Asked asked : ASKED) if (asked.heard()) return asked;
        return null;
    }

    /** The queue itself has the last word: a request that failed before reaching it must not leave the line for ever. */
    static boolean waiting() { return OpenRouterClient.isBusy() && waitedFor() != null; }

    /** « 12 с» once the wait is noticeable; nothing in the first seconds. */
    static String seconds() {
        Asked asked = waitedFor();
        long seconds = asked == null ? 0 : (Util.getMillis() - Math.max(asked.at(), answeredAt)) / 1000;
        return seconds >= 3 ? " " + seconds + " с" : "";
    }

    static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.level == null || !waiting()) return;
        // Above the action bar (guiHeight - 72) and the held item's name (- 59), so neither covers it.
        graphics.drawCenteredString(minecraft.font, CompanionChatScreen.companionName() + " думает…" + seconds(),
                graphics.guiWidth() / 2, graphics.guiHeight() - 84, 0xE0E6EDF5);
    }
}
