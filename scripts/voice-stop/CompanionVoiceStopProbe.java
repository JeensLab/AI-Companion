package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.concurrent.CompletableFuture;

/** Client-only regression test. The transcript future stands in for the speech service. */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID, value = Dist.CLIENT)
public final class CompanionVoiceStopProbe {
    private static boolean started;
    private static int ticks;
    private static long beforeResume;
    private static CompletableFuture<String> haltAfterResume;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("aicompanion.voiceStopProbe")) return;
        var client = Minecraft.getInstance();
        if (!started && client.screen instanceof TitleScreen) {
            started = true;
            client.createWorldOpenFlows().createFreshLevel("VoiceStop-" + System.currentTimeMillis(),
                    new LevelSettings("Voice stop QA", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(0L, false, false), registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), client.screen);
        }
        if (client.player == null || client.level == null || client.getConnection() == null || ++ticks < 40) return;
        try {
            if (ticks == 40) {
                checkDelayedTranscript();
                checkOverlappingTranscripts();
                return;
            }
            if (haltAfterResume == null) {
                // Let the server finish the preceding stop before asking whether anything is paused.
                if (CompanionActionExecutor.tasks().stream().anyMatch(CompanionTaskQueue.View::open)) {
                    if (ticks < 140) return;
                    throw new IllegalStateException("The earlier orders did not finish");
                }
                // The server checks for paused work before the local resume interrupts the queue.
                beforeResume = CompanionActionExecutor.currentPlanGeneration();
                var resume = new CompletableFuture<String>();
                haltAfterResume = new CompletableFuture<>();
                receive(resume, CompanionActionExecutor.beginRecording());
                receive(haltAfterResume, CompanionActionExecutor.beginRecording());
                resume.complete("продолжай работу");
                return;
            }
            long resumed = CompanionActionExecutor.currentPlanGeneration();
            if (resumed == beforeResume) {
                if (ticks < 240) return;
                throw new IllegalStateException("The voice resume never reached the plan queue");
            }
            haltAfterResume.complete("стоп");
            if (CompanionActionExecutor.currentPlanGeneration() == resumed)
                throw new IllegalStateException("Resuming dropped the next spoken stop");
            AICompanionMod.LOGGER.info("VOICE_STOP_RESUME_PASSED");
            AICompanionMod.LOGGER.info("VOICE_STOP_PASSED");
        } catch (RuntimeException failure) {
            AICompanionMod.LOGGER.error("VOICE_STOP_FAILED: {}", failure.getMessage());
        }
        client.stop();
    }

    private static void checkDelayedTranscript() {
        String order = "добудь камень";
        var pending = new CompletableFuture<String>();
        receive(pending, CompanionActionExecutor.beginRecording());
        stop();
        int afterStop = stoneOrders();
        pending.complete(order);
        if (CompanionAmbientClient.transcribing())
            throw new IllegalStateException("The transcript callback did not finish");
        int afterOld = stoneOrders();

        // The player can also stop while push-to-talk is still held, before transcription starts.
        long recordedAt = CompanionActionExecutor.beginRecording();
        stop();
        int beforeRelease = stoneOrders();
        receive(CompletableFuture.completedFuture(order), recordedAt);
        int afterRelease = stoneOrders();

        // Clear any leaked task so the queue's duplicate check cannot hide the positive control.
        stop();
        int beforeFresh = stoneOrders();
        receive(CompletableFuture.completedFuture(order), CompanionActionExecutor.beginRecording());
        int afterFresh = stoneOrders();
        AICompanionMod.LOGGER.info("VOICE_STOP_COUNTS old={} held={} fresh={}",
                afterOld - afterStop, afterRelease - beforeRelease, afterFresh - beforeFresh);
        if (afterFresh != beforeFresh + 1)
            throw new IllegalStateException("The new recording did not queue exactly one stone order");
        if (afterOld != afterStop)
            throw new IllegalStateException("A transcript recorded before stop queued a stone order");
        if (afterRelease != beforeRelease)
            throw new IllegalStateException("Releasing push-to-talk after stop queued a stone order");
    }

    private static void checkOverlappingTranscripts() {
        stop();
        var follow = new CompletableFuture<String>();
        var halt = new CompletableFuture<String>();
        receive(follow, CompanionActionExecutor.beginRecording());
        receive(halt, CompanionActionExecutor.beginRecording());
        follow.complete("за мной");
        long following = CompanionActionExecutor.currentPlanGeneration();
        halt.complete("стоп");
        if (CompanionActionExecutor.currentPlanGeneration() == following)
            throw new IllegalStateException("A second recording saying stop was dropped");

        var first = new CompletableFuture<String>();
        var second = new CompletableFuture<String>();
        receive(first, CompanionActionExecutor.beginRecording());
        receive(second, CompanionActionExecutor.beginRecording());
        first.complete("стоп");
        int before = stoneOrders();
        second.complete("добудь камень");
        if (stoneOrders() != before + 1)
            throw new IllegalStateException("The order spoken after stop was dropped");

        stop();
        var older = new CompletableFuture<String>();
        var newer = new CompletableFuture<String>();
        receive(older, CompanionActionExecutor.beginRecording());
        receive(newer, CompanionActionExecutor.beginRecording());
        newer.complete("стоп");
        before = stoneOrders();
        older.complete("добудь камень");
        if (stoneOrders() != before)
            throw new IllegalStateException("The older order survived a later spoken stop");
        AICompanionMod.LOGGER.info("VOICE_STOP_OVERLAP_PASSED");
    }

    private static void receive(CompletableFuture<String> transcript, long recordedAt) {
        CompanionChatScreen.processVoiceInBackground(transcript, CompanionActivityClient.question(), recordedAt);
    }

    private static void stop() {
        long before = CompanionActionExecutor.currentPlanGeneration();
        CompanionChatScreen.fromNormalChat("стоп");
        if (CompanionActionExecutor.currentPlanGeneration() == before)
            throw new IllegalStateException("The stop did not reach the plan queue");
    }

    private static int stoneOrders() {
        return (int) CompanionActionExecutor.tasks().stream()
                .filter(task -> task.steps().stream().anyMatch(step -> step.type().equals("gather_stone")))
                .count();
    }
}
