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
            checkDelayedTranscript();
            AICompanionMod.LOGGER.info("VOICE_STOP_PASSED");
        } catch (RuntimeException failure) {
            AICompanionMod.LOGGER.error("VOICE_STOP_FAILED: {}", failure.getMessage());
        } finally {
            client.stop();
        }
    }

    private static void checkDelayedTranscript() {
        String order = "добудь камень";
        var pending = new CompletableFuture<String>();
        CompanionChatScreen.processVoiceInBackground(pending, CompanionActivityClient.question());
        stop();
        int afterStop = stoneOrders();
        pending.complete(order);
        if (CompanionAmbientClient.transcribing())
            throw new IllegalStateException("The transcript callback did not finish");
        int afterOld = stoneOrders();

        // Clear any leaked task so the queue's duplicate check cannot hide the positive control.
        stop();
        int beforeFresh = stoneOrders();
        CompanionChatScreen.processVoiceInBackground(CompletableFuture.completedFuture(order), CompanionActivityClient.question());
        int afterFresh = stoneOrders();
        AICompanionMod.LOGGER.info("VOICE_STOP_COUNTS old={} fresh={}", afterOld - afterStop, afterFresh - beforeFresh);
        if (afterFresh != beforeFresh + 1)
            throw new IllegalStateException("The new recording did not queue exactly one stone order");
        if (afterOld != afterStop)
            throw new IllegalStateException("A transcript recorded before stop queued a stone order");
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
