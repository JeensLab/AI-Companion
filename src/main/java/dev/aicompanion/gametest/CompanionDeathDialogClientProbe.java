package dev.aicompanion.gametest;

import com.google.gson.JsonObject;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionActionExecutor;
import dev.aicompanion.client.CompanionChatScreen;
import dev.aicompanion.client.CompanionClientSession;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanGenerations;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionTaskQueue;
import dev.aicompanion.client.WorkContext;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionPlayerDeaths;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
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

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Exercises the in-game text field and the voice-transcript handler in a disposable offline client. */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID, value = Dist.CLIENT)
public final class CompanionDeathDialogClientProbe {
    private static final String DIRECT = "Отведи меня на место моей последней смерти";
    private static final String GUIDE_OFFER = "Помню. Хочешь, отведу тебя туда?";
    private static final CompanionClientSession CLIENT = new CompanionClientSession(
            new CompanionActionExecutor(new CompanionParkLink(), new CompanionPlanGenerations(), Minecraft::getInstance),
            WorkContext.defaults());
    private static long deadline;
    private static int stage;
    private static long previousTask;
    private static boolean finished;
    private static CompletableFuture<GlobalPos> death;
    private static CompletableFuture<Boolean> firstRejoin;
    private static CompletableFuture<CompanionActionResult> busyReturn;
    private static boolean askedAboutGuide;
    private static GlobalPos earlier;
    private static LocalPlayer beforeRespawn;
    private static boolean respawnSent;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("aicompanion.deathDialogProbe") || finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (deadline == 0 && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                check(OpenRouterConfig.API_KEY.get().isBlank(), "Client probe requires an offline profile");
                OpenRouterConfig.INWORLD_API_KEY.set("");
                OpenRouterConfig.ELEVENLABS_API_KEY.set("");
                OpenRouterConfig.WINDOWS_VOICE.set(false);
                OpenRouterConfig.MACOS_VOICE.set(false);
                OpenRouterConfig.AUTONOMOUS_SPEECH.set(false);
                OpenRouterConfig.JOKES.set(false);
                mc.options.pauseOnLostFocus = false;
                deadline = System.nanoTime() + Duration.ofSeconds(85).toNanos();
                mc.createWorldOpenFlows().createFreshLevel("DeathDialog-" + System.currentTimeMillis(),
                        new LevelSettings("Death dialog QA", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                                new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(0L, false, false),
                        registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), mc.screen);
            }
            if (deadline == 0) return;
            check(System.nanoTime() < deadline, "Timed out in stage " + stage);
            if (mc.player == null || mc.getSingleplayerServer() == null) return;
            switch (stage) {
                case 0 -> {
                    earlier = killAt(mc, -3);
                    if (earlier == null) return;
                    stage++;
                }
                case 1 -> {
                    if (!respawn(mc)) return;
                    stage++;
                }
                case 2 -> {
                    if (!firstRejoinCompleted(mc)) return;
                    if (killAt(mc, 4) == null) return;
                    stage++;
                }
                case 3 -> {
                    if (!respawn(mc)) return;
                    submit(mc, "олег помнишь где я умер>");
                    stage++;
                }
                case 4 -> {
                    if (chatCount("Какой раз тебя интересует?") < 1) return;
                    submit(mc, "всмысле");
                    stage++;
                }
                case 5 -> {
                    if (chatCount("Я сохранил места твоих смертей.") < 1) return;
                    submit(mc, "ты не запоминаешь где я умер?:");
                    stage++;
                }
                case 6 -> {
                    if (chatCount("Какой раз тебя интересует?") < 2) return;
                    previousTask = lastTask();
                    var voice = CompanionChatScreen.class.getDeclaredMethod("processVoiceInBackground",
                            CompletableFuture.class, long.class, long.class, CompanionClientSession.class);
                    voice.setAccessible(true);
                    voice.invoke(null, CompletableFuture.completedFuture("gjcktlybq"), 0L, CLIENT.actions().beginRecording(), CLIENT);
                    stage++;
                }
                case 7 -> {
                    if (chatCount(GUIDE_OFFER) < 1) return;
                    check(lastTask() == previousTask, "Selecting a death started a guide before confirmation");
                    submit(mc, "Нет, спасибо");
                    stage++;
                }
                case 8 -> {
                    if (chatCount("Хорошо, остаёмся здесь.") < 1) return;
                    check(lastTask() == previousTask, "Declining the offer started a guide");
                    submit(mc, "перед последней");
                    stage++;
                }
                case 9 -> {
                    if (chatCount(GUIDE_OFFER) < 2) return;
                    check(lastTask() == previousTask, "The second offer started a guide before confirmation");
                    if (!busyReturnStarted(mc)) return;
                    submit(mc, "lf");
                    stage++;
                }
                case 10 -> {
                    if (!askedAboutGuide && lastTask() > previousTask) {
                        askedAboutGuide = true;
                        submit(mc, "ну чё отведёшь?");
                    }
                    if (!guideCompleted(1, earlier)) return;
                    check(chatCount("Маршрут к месту смерти уже в задачах.") == 1, "The follow-up did not acknowledge the pending route");
                    previousTask = lastTask();
                    submit(mc, DIRECT);
                    stage++;
                }
                case 11 -> {
                    if (!guideCompleted(1, null)) return;
                    check(chatCount(GUIDE_OFFER) == 2, "A direct guide request asked for confirmation");
                    var mockResponse = new JsonObject();
                    mockResponse.addProperty("content", "{\"reply\":\"Я не запомнил место\",\"steps\":[{\"action\":\"recall_death\"}]}");
                    var turn = CompanionChatScreen.class.getDeclaredField("deathConversationTurn");
                    turn.setAccessible(true);
                    var modelAction = CompanionChatScreen.class.getDeclaredMethod("runDeathModelAction",
                            CompanionReply.class, String.class, long.class);
                    modelAction.setAccessible(true);
                    check((Boolean) modelAction.invoke(null, CompanionPlanCodec.decode(mockResponse), "death-model-stub", turn.getLong(null)),
                            "The model fallback did not use death history");
                    stage++;
                }
                case 12 -> {
                    if (chatCount("Какой раз тебя интересует?") < 3) return;
                    finished = true;
                    AICompanionMod.LOGGER.info("DEATH_DIALOG_CLIENT_PASSED: respawn return, keyboard layout, queued guide, direct guide and offline model fallback");
                    mc.stop();
                }
                default -> throw new AssertionError("Unknown stage " + stage);
            }
        } catch (Throwable error) {
            finished = true;
            AICompanionMod.LOGGER.error("DEATH_DIALOG_CLIENT_FAILED: {}", error.toString());
            mc.stop();
        }
    }

    private static GlobalPos killAt(Minecraft mc, int offset) {
        if (death == null) {
            var server = mc.getSingleplayerServer();
            var owner = mc.player.getUUID();
            beforeRespawn = mc.player;
            var previousDeath = earlier;
            death = server.submit(() -> {
                var player = server.getPlayerList().getPlayer(owner);
                var companion = player == null ? null : CompanionEvents.getOwnedCompanion(player);
                if (companion == null) return null;
                var origin = previousDeath == null ? player.blockPosition() : previousDeath.pos().east(3);
                if (previousDeath == null) {
                    companion.setFollowing(false);
                    companion.setPos(origin.getX() + 7.5, origin.getY(), origin.getZ() + .5);
                }
                player.setRespawnPosition(player.level().dimension(), origin, 0, true, false);
                var target = origin.offset(offset, 0, 0);
                player.teleportTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
                player.kill();
                var point = GlobalPos.of(player.level().dimension(), target);
                var history = CompanionPlayerDeaths.recall(player).choices();
                check(history.equals(previousDeath == null ? List.of(point) : List.of(point, previousDeath)),
                        "Vanilla death did not save the intended position before respawn");
                return point;
            });
        }
        if (!death.isDone()) return null;
        var point = death.join();
        death = null;
        return point;
    }

    private static boolean firstRejoinCompleted(Minecraft mc) {
        if (firstRejoin != null) {
            if (!firstRejoin.isDone()) return false;
            if (firstRejoin.join()) return true;
        }
        var server = mc.getSingleplayerServer();
        var owner = mc.player.getUUID();
        firstRejoin = server.submit(() -> {
            var player = server.getPlayerList().getPlayer(owner);
            var companion = player == null ? null : CompanionEvents.getOwnedCompanion(player);
            return companion != null && companion.isFollowing() && companion.distanceToSqr(player) <= 9;
        });
        return false;
    }

    private static boolean busyReturnStarted(Minecraft mc) {
        if (busyReturn == null) {
            var server = mc.getSingleplayerServer();
            var owner = mc.player.getUUID();
            busyReturn = server.submit(() -> {
                var player = server.getPlayerList().getPlayer(owner);
                var companion = CompanionEvents.getOwnedCompanion(player);
                companion.setPos(player.getX() + 7, player.getY(), player.getZ());
                return CompanionEvents.executeAction(player, "come", "", 1);
            });
            return false;
        }
        if (!busyReturn.isDone()) return false;
        var result = busyReturn.join();
        check(result.status() == CompanionActionResult.Status.ACCEPTED, result.message());
        return true;
    }

    private static boolean respawn(Minecraft mc) {
        if (!respawnSent && mc.screen instanceof DeathScreen) {
            mc.player.respawn();
            respawnSent = true;
        }
        if (!respawnSent || mc.player == beforeRespawn || !mc.player.isAlive()) return false;
        respawnSent = false;
        return true;
    }

    private static void submit(Minecraft mc, String text) {
        var screen = new CompanionChatScreen(CLIENT);
        mc.setScreen(screen);
        var input = screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
        input.setValue(text);
        screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
    }

    private static boolean guideCompleted(int number, GlobalPos selected) throws ReflectiveOperationException {
        check(chatCount("Меток пока нет") == 0, "The chat intercepted death guidance as a named marker");
        var task = CLIENT.actions().tasks().stream().filter(candidate -> candidate.id() > previousTask
                && candidate.steps().getFirst().type().equals("guide_death")).findFirst().orElse(null);
        if (task == null) return false;
        check(task.steps().getFirst().count() == number, "Task selected the wrong death");
        if (selected != null)
            check(task.steps().getFirst().item().equals(CompanionPlayerDeaths.key(selected)), "Task used the wrong saved position");
        check(task.status() != CompanionTaskQueue.Status.BLOCKED, task.report());
        return task.status() == CompanionTaskQueue.Status.COMPLETED && task.report().contains("Вот здесь ты умер.");
    }

    private static long lastTask() {
        return CLIENT.actions().tasks().stream().mapToLong(CompanionTaskQueue.View::id).max().orElse(0);
    }

    private static long chatCount(String text) throws ReflectiveOperationException {
        var field = CompanionChatScreen.class.getDeclaredField("conversation");
        field.setAccessible(true);
        return ((List<?>) field.get(null)).stream().filter(line -> ((Component) line).getString().contains(text)).count();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
