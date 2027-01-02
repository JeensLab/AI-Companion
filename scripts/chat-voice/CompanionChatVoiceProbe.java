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
import org.lwjgl.glfw.GLFW;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Exercise both client entry points in an offline world and compare the resulting tasks. */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID, value = Dist.CLIENT)
public final class CompanionChatVoiceProbe {
    private static final CompanionClientSession CLIENT = new CompanionClientSession(
            new CompanionActionExecutor(new CompanionParkLink(), new CompanionPlanGenerations(), Minecraft::getInstance),
            WorkContext.defaults());
    private record Scenario(String text, List<String> steps) {}
    private record Result(List<PlannedAction> steps, int replacements, boolean previousCancelled) {}
    private static final List<Scenario> CASES = List.of(
            new Scenario("стоп", List.of("stop")),
            new Scenario("иди за мной", List.of("follow")),
            new Scenario("стоп, а теперь добудь камень", List.of("stop", "gather_stone")),
            // The short phrase goes to the model. The offline fixture has no provider key.
            new Scenario("за мной", List.of()));
    private static boolean started, finished;
    private static int ticks, index;
    private static long firstId, generation, sentBeforeInput;
    private static boolean sent;
    private static Result chat;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (finished || !Boolean.getBoolean("aicompanion.chatVoiceProbe")) return;
        var client = Minecraft.getInstance();
        if (!started && client.screen instanceof TitleScreen) {
            started = true;
            client.createWorldOpenFlows().createFreshLevel("ChatVoice-" + System.currentTimeMillis(),
                    new LevelSettings("Chat and voice QA", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(0L, false, false), registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), client.screen);
        }
        if (client.player == null || client.level == null || client.getConnection() == null) return;
        try {
            if (++ticks == 400) throw new IllegalStateException("Timed out at case " + index + " with " + tasks());
            if (index == 0 && !sent && ticks < 40) return;
            if (!advance(client)) return;
            AICompanionMod.LOGGER.info("CHAT_VOICE_PASSED");
        } catch (RuntimeException failure) {
            AICompanionMod.LOGGER.error("CHAT_VOICE_FAILED: {}", failure.getMessage());
        }
        finished = true;
        client.stop();
    }

    private static boolean advance(Minecraft client) {
        Scenario scenario = CASES.get(index / 2);
        boolean voice = index % 2 == 1;
        if (!sent) {
            CLIENT.actions().cancelPendingPlans("", "world_changed");
            if (scenario.steps().contains("stop")) {
                // Start an order before the stop so a no-op cannot pass as a cancellation.
                CLIENT.actions().execute(List.of(new PlannedAction("gather_stone", 0, 64)));
            }
            firstId = CLIENT.actions().tasks().stream().mapToLong(CompanionTaskQueue.View::id).max().orElse(0);
            generation = CLIENT.actions().currentPlanGeneration();
            sentBeforeInput = CLIENT.actions().messageSent();
            if (voice) {
                CompanionChatScreen.processVoiceInBackground(CompletableFuture.completedFuture(scenario.text()),
                        CompanionActivityClient.question(CLIENT), CLIENT.actions().beginRecording(), CLIENT);
            } else {
                var screen = new CompanionChatScreen(CLIENT);
                client.setScreen(screen);
                for (char letter : scenario.text().toCharArray()) screen.charTyped(letter, 0);
                if (!screen.typing()) throw new IllegalStateException("Chat input was empty");
                screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                client.setScreen(null);
            }
            sent = true;
            return false;
        }
        var tasks = tasks();
        if (scenario.steps().isEmpty() && OpenRouterClient.isBusy()) return false;
        if (tasks.size() < scenario.steps().size()) return false;
        var steps = tasks.stream().flatMap(task -> task.steps().stream()).toList();
        var types = steps.stream().map(PlannedAction::type).toList();
        if (!types.equals(scenario.steps())) throw new IllegalStateException(scenario.text() + " queued " + types);
        if (!tasks.isEmpty() && tasks.getFirst().status() != CompanionTaskQueue.Status.COMPLETED) return false;
        if (types.contains("gather_stone") && steps.getLast().count() != 8)
            throw new IllegalStateException("Unexpected stone count: " + steps.getLast().count());
        boolean cancelled = CLIENT.actions().tasks().stream()
                .anyMatch(task -> task.id() == firstId && task.status() == CompanionTaskQueue.Status.CANCELLED);
        if (scenario.steps().contains("stop") && !cancelled) throw new IllegalStateException("Stop did not cancel the old order");
        if (!scenario.steps().isEmpty() && CLIENT.actions().stands(sentBeforeInput))
            throw new IllegalStateException("An earlier request survived " + scenario.text());
        var result = new Result(steps, (int) (CLIENT.actions().currentPlanGeneration() - generation), cancelled);
        if (!voice) chat = result;
        else {
            if (!result.equals(chat)) throw new IllegalStateException(scenario.text() + " chat=" + chat + " voice=" + result);
            AICompanionMod.LOGGER.info("CHAT_VOICE_MATCH {} steps={} cancelled={}", scenario.text(), types, cancelled);
        }
        ticks = 0;
        sent = false;
        return ++index == CASES.size() * 2;
    }

    private static List<CompanionTaskQueue.View> tasks() {
        return CLIENT.actions().tasks().stream().filter(task -> task.id() > firstId)
                .sorted(Comparator.comparingLong(CompanionTaskQueue.View::id)).toList();
    }
}
