package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionConversation;
import dev.aicompanion.CompanionJokes;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionActionExecutor;
import dev.aicompanion.client.CompanionClientSession;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionPlanGenerations;
import dev.aicompanion.client.CompanionVoiceAudio;
import dev.aicompanion.client.CompanionSpeech;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.WorkContext;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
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
import net.neoforged.neoforge.client.event.sound.PlayStreamingSourceEvent;
import java.lang.reflect.Field;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/** Opt-in real-client integration probe in its own offline world. Excluded from the release JAR with gametest/. */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID, value = Dist.CLIENT)
public final class CompanionJokeClientProbe {
    private static final CompanionClientSession CLIENT = new CompanionClientSession(
            new CompanionActionExecutor(new CompanionParkLink(), new CompanionPlanGenerations(), Minecraft::getInstance),
            WorkContext.defaults());
    private static boolean started, finished, soundStarted;
    private static int phase, checks, loggedPhase = -1;
    private static long deadline;
    private static long beforeAudio;
    private static final String LONG_STORY = "Проверка длинной байки. " + "Олег вспоминал старую шахту и дорогу домой. ".repeat(12) + "Конец истории номер 145.";
    private static long deliveryStarted;
    private static CompletableFuture<Void> audio;

    @SubscribeEvent public static void sound(PlayStreamingSourceEvent event) {
        if (Boolean.getBoolean("aicompanion.jokeProbe")
                && event.getSound().getClass().getName().endsWith("CompanionVoiceAudio$Voice")) soundStarted = true;
    }

    @SuppressWarnings("unchecked")
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) throws Exception {
        if (!Boolean.getBoolean("aicompanion.jokeProbe") || finished) return;
        var mc = Minecraft.getInstance();
        if (!started && mc.screen instanceof TitleScreen) {
            started = true; deadline = System.nanoTime() + 240_000_000_000L;
            // Fail before any config mutation: the UI checks call save() on the entire config specification.
            if (!java.nio.file.Files.isRegularFile(mc.gameDirectory.toPath().resolve(".jokes-probe-disposable"))
                    || !OpenRouterConfig.API_KEY.get().isBlank() || !OpenRouterConfig.API_URL.get().isBlank()
                    || !OpenRouterConfig.INWORLD_API_KEY.get().isBlank()) {
                fail(mc, "Dedicated disposable directory with empty credentials is required"); return;
            }
            OpenRouterConfig.LONG_TERM_MEMORY.set(false);
            OpenRouterConfig.WINDOWS_VOICE.set(false); OpenRouterConfig.MACOS_VOICE.set(false);
            mc.createWorldOpenFlows().createFreshLevel("JokesQA-" + System.currentTimeMillis(),
                    new LevelSettings("Offline jokes QA", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(0L, false, false),
                    registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions(), mc.screen);
        }
        if (!started) return;
        if (phase != loggedPhase) { AICompanionMod.LOGGER.info("JOKE_PROBE_PHASE: {}", phase); loggedPhase = phase; }
        if (System.nanoTime() > deadline) { fail(mc, "Probe timed out at phase " + phase); return; }
        if (mc.level == null || mc.player == null) return;
        // Menus pause world time: asynchronous file phases must still advance on client ticks.
        if ((phase == 0 || phase == 1) && mc.level.getGameTime() % 20 != 0) return;
        var speaker = CompanionVoiceAudio.speaker();
        if (speaker == null) return;
        try {
            if (phase == 0) {
                prepare(mc, speaker);
                blocked(mc, speaker, "feature switch", () -> OpenRouterConfig.JOKES.set(false));
                blocked(mc, speaker, "global speech switch", () -> OpenRouterConfig.AUTONOMOUS_SPEECH.set(false));
                blocked(mc, speaker, "work", () -> flag(speaker, "DATA_GATHERING_LOGS", true));
                blocked(mc, speaker, "combat", () -> flag(speaker, "DATA_FIGHTING", true));
                blocked(mc, speaker, "his guitar", () -> pose(speaker, dev.aicompanion.entity.CompanionCampfire.PLAYING));
                blocked(mc, speaker, "unsafe scene", () -> flag(speaker, "DATA_SOCIAL_SAFE", false));
                blocked(mc, speaker, "transcription", () -> field(ambient(), "transcriptions").setInt(null, 1));
                blocked(mc, speaker, "pending response", () -> field(ambient(), "pending").setBoolean(null, true));
                blocked(mc, speaker, "player conversation", () -> conversation().playerMessage(mc.level.getGameTime(), 0));
                blocked(mc, speaker, "open menu", () -> mc.setScreen(new TitleScreen()));
                // #262: a timed joke is for the voice; short murmurs must not carry it to chat from afar.
                var home = mc.player.position();
                blocked(mc, speaker, "player out of earshot", () -> mc.player.setPos(home.add(60, 0, 0)));
                check(!CompanionVoiceAudio.audible(speaker), "Probe player was not out of earshot");
                mc.player.setPos(home);
                OpenRouterConfig.JOKES.set(false);
                testWalk(mc, speaker, true);
                phase = 8;
            } else if (phase == 8 && speaker.isRoaming() && speaker.distanceTo(mc.player) > 16 && !filesLoading()) {
                prepare(mc, speaker);
                OpenRouterConfig.SHORT_MURMURS.set(false);
                OpenRouterConfig.VOICE_DISTANCE.set(8);
                check(!CompanionVoiceAudio.audible(speaker), "Expected a distant walker");
                deliveryStarted = mc.level.getGameTime();
                dev.aicompanion.client.CompanionPreferences.sync(CLIENT);
                phase = 2;
            } else if (phase == 2 && historyContainsJoke()) {
                check(CompanionVoiceAudio.audible(speaker) && speaker.isRoaming(), "Joke told too far away or roaming was cancelled");
                check(lastJoke() >= deliveryStarted, "Quiet scene did not deliver a joke: " + lastJoke() + " < " + deliveryStarted);
                check(historyContainsJoke(), "Joke did not reach the actual conversation history");
                check(!conversation().ready(mc.level.getGameTime()), "Joke did not reserve the conversation pause");
                check(conversation().nextOpportunity() >= mc.level.getGameTime() + CompanionConversation.MIN_GAP,
                        "Joke did not reserve the full initiative interval");
                testWalk(mc, speaker, false);
                checkSettings(mc);
                AICompanionMod.LOGGER.info("JOKE_APPROACH_PASSED: entered voice range before telling the joke and kept roaming");
                prepare(mc, speaker);
                var wav = CompanionFaceRenderProbe.class.getDeclaredMethod("wav", int.class, boolean.class);
                wav.setAccessible(true);
                audio = CompanionVoiceAudio.play((byte[]) wav.invoke(null, 6, false), speaker.getUUID(), mc.level);
                field(CompanionSpeech.class, "playbackQueue").set(null, audio);
                beforeAudio = lastJoke();
                phase = 1;
            } else if (phase == 1 && soundStarted) {
                check(!audio.isDone(), "Playback ended before the speaking guard was tested");
                check(lastJoke() == beforeAudio, "Joke interrupted playback before the probe observed it");
                invokeTick();
                check(lastJoke() == beforeAudio, "Joke interrupted actual local audio playback");
                audio.cancel(false); CompanionSpeech.resetPlaybackQueue();
                java.util.Locale.setDefault(java.util.Locale.ENGLISH);
                mc.getLanguageManager().setSelected("en_us");
                var files = Class.forName("dev.aicompanion.client.CompanionJokeFiles");
                field(files, "russianPlayer").setBoolean(null, false);
                java.nio.file.Files.writeString(net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("aicompanion-jokes.txt"),
                        "# format: blocks\n" + LONG_STORY + "\n");
                openFileScreen(mc); press(mc, "Перезагрузить"); phase = 3;
            } else if (phase == 3 && !filesLoading()) {
                check(fileStatus().contains("Из файла: 1"), "File was not loaded through UI");
                prepare(mc, speaker);
                var voice = net.minecraft.Util.getPlatform() == net.minecraft.Util.OS.WINDOWS ? OpenRouterConfig.WINDOWS_VOICE : OpenRouterConfig.MACOS_VOICE;
                voice.set(true); voice.save();
                deliveryStarted = mc.level.getGameTime(); soundStarted = false; invokeTick(); phase = 4;
            } else if (phase == 4 && lastJoke() >= deliveryStarted) {
                check(field(OpenRouterClient.class, "HISTORY").get(null).toString().contains(CompanionSpeech.JOKE_INTRO + LONG_STORY), "Custom story announcement or full text missing from history");
                audio = (CompletableFuture<Void>) field(CompanionSpeech.class, "playbackQueue").get(null);
                phase = 5;
            } else if (phase == 5 && audio.isDone()) {
                audio.join(); check(soundStarted, "Long story did not reach actual local speech playback");
                java.nio.file.Files.write(net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("aicompanion-jokes.txt"), new byte[]{(byte)0xc3,0x28});
                openFileScreen(mc); press(mc, "Перезагрузить"); phase = 6;
            } else if (phase == 6 && !filesLoading()) {
                check(fileStatus().contains("Прежний набор сохранён"), "Read error was not reported");
                var bank = (java.util.List<?>) field(CompanionJokes.class, "bank").get(field(ambient(), "jokes").get(null));
                check(bank.size() == 1 && bank.toString().contains(LONG_STORY), "Read error destroyed last working bank");
                // An abandoned future must not be installed after leaving a world.
                var files = Class.forName("dev.aicompanion.client.CompanionJokeFiles");
                var abandoned = new CompletableFuture<dev.aicompanion.CompanionJokeBank.Bank>();
                field(files,"loading").set(null,abandoned);
                var reset = files.getDeclaredMethod("reset", boolean.class); reset.setAccessible(true); reset.invoke(null,false);
                abandoned.complete(new dev.aicompanion.CompanionJokeBank.Bank(java.util.List.of(), dev.aicompanion.CompanionJokeBank.parse("")));
                check(!filesLoading(), "Old world load survived reset");
                mc.getLanguageManager().setSelected("ru_ru");
                ((CompanionJokes) field(ambient(), "jokes").get(null)).reloadBank(java.util.List.of());
                reset.invoke(null,true); phase = 7;
            } else if (phase == 7 && !filesLoading()) {
                var bank = (java.util.List<?>) field(CompanionJokes.class, "bank").get(field(ambient(), "jokes").get(null));
                check(bank.size() == 40, "Invalid file on world entry lost Russian bundled fallback");
                finished = true;
                AICompanionMod.LOGGER.info("JOKE_CLIENT_PROBE_PASSED: {} checks; async file/UI reload, long local speech, error preservation, world reset; no provider requests", checks);
                mc.stop();
            }
        } catch (Exception | AssertionError error) { fail(mc, error.toString()); }
    }

    /** Set up a distant walker in the disposable world, then restore following for the audio checks. */
    private static void testWalk(Minecraft mc, CompanionEntity speaker, boolean start) {
        var server = mc.getSingleplayerServer();
        var playerId = mc.player.getUUID();
        var speakerId = speaker.getUUID();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player == null || !(player.serverLevel().getEntity(speakerId) instanceof CompanionEntity walker)) return;
            if (!start) { walker.setFollowing(true); return; }
            walker.teleportTo(player.getX() + 24, player.getY(), player.getZ());
            walker.startRoaming();
        });
    }

    private static void prepare(Minecraft mc, CompanionEntity speaker) throws Exception {
        mc.setScreen(null); OpenRouterConfig.JOKES.set(true); OpenRouterConfig.AUTONOMOUS_SPEECH.set(true);
        OpenRouterConfig.SHORT_MURMURS.set(true); OpenRouterConfig.JOKE_INTERVAL_MINUTES.set(5);
        field(ambient(), "pending").setBoolean(null, false); field(ambient(), "transcriptions").setInt(null, 0);
        flag(speaker, "DATA_SOCIAL_SAFE", true); flag(speaker, "DATA_GATHERING_LOGS", false);
        flag(speaker, "DATA_FIGHTING", false); pose(speaker, dev.aicompanion.entity.CompanionCampfire.STANDING);
        OpenRouterConfig.VOICE_DISTANCE.set(32);
        long now = mc.level.getGameTime();
        conversation().reset(now - 100_000, 0); conversation().trackObservation(speaker.socialSequence());
        field(ambient(), "world").set(null, mc.level); field(ambient(), "companion").set(null, speaker.getUUID());
        ((CompanionJokes) field(ambient(), "jokes").get(null)).reset(now - 100_000, 0);
    }
    private static boolean filesLoading() throws Exception { return field(Class.forName("dev.aicompanion.client.CompanionJokeFiles"), "loading").get(null) != null; }
    private static String fileStatus() throws Exception { return (String) field(Class.forName("dev.aicompanion.client.CompanionJokeFiles"), "status").get(null); }
    private static void openFileScreen(Minecraft mc) throws Exception {
        var constructor = Class.forName("dev.aicompanion.client.CompanionJokeScreen").getDeclaredConstructor(Screen.class);
        constructor.setAccessible(true); mc.setScreen((Screen) constructor.newInstance((Screen)null));
    }
    // The controls of a settings group live in the rows of a scrolling list.
    private static Stream<GuiEventListener> controls(GuiEventListener element) {
        return element instanceof ContainerEventHandler group
                ? group.children().stream().flatMap(CompanionJokeClientProbe::controls) : Stream.of(element);
    }
    private static void press(Minecraft mc, String text) {
        controls(mc.screen).filter(c -> c instanceof Button b && b.getMessage().getString().equalsIgnoreCase(text))
                .map(Button.class::cast).findFirst().orElseThrow(() -> new AssertionError("Missing button: " + text)).onPress();
    }
    private interface Change { void run() throws Exception; }
    private static void blocked(Minecraft mc, CompanionEntity speaker, String label, Change change) throws Exception {
        prepare(mc, speaker); long before = lastJoke(); change.run();
        boolean pending = field(ambient(), "pending").getBoolean(null);
        invokeTick();
        check(lastJoke() == before, "Joke was not blocked by " + label);
        // The joke itself arrives a few ticks later; a started request is the synchronous sign that the gate let it through.
        check(field(ambient(), "pending").getBoolean(null) == pending, "Joke request was started despite " + label);
    }
    private static void checkSettings(Minecraft mc) throws Exception {
        mc.setScreen(new dev.aicompanion.client.settings.CompanionSettingsScreen(null, CLIENT));
        press(mc, "Все настройки");
        press(mc, "Общение");
        press(mc, "Реплики и анекдоты");
        press(mc, "Рассказывать анекдоты"); check(!OpenRouterConfig.JOKES.get(), "UI did not disable jokes");
        press(mc, "Рассказывать анекдоты"); check(OpenRouterConfig.JOKES.get(), "UI did not enable jokes");
        // The pause is a number field (idea NUMIN): a number in range is kept as typed, a wrong one brings back the opening value.
        int opened = OpenRouterConfig.JOKE_INTERVAL_MINUTES.get();
        EditBox interval = controls(mc.screen).filter(c -> c instanceof EditBox e && e.getMessage().getString().equals("Пауза между анекдотами, мин."))
                .map(EditBox.class::cast).findFirst().orElseThrow();
        interval.setValue("10"); check(OpenRouterConfig.JOKE_INTERVAL_MINUTES.get() == 10, "UI did not change interval");
        interval.setValue("60"); check(OpenRouterConfig.JOKE_INTERVAL_MINUTES.get() == 60, "UI did not take the maximum interval");
        interval.setValue("0"); check(OpenRouterConfig.JOKE_INTERVAL_MINUTES.get() == opened, "UI kept an interval below its range");
        interval.setValue("abc"); check(OpenRouterConfig.JOKE_INTERVAL_MINUTES.get() == opened, "UI kept an interval that is not a number");
        mc.setScreen(null);
    }
    private static Class<?> ambient() throws ClassNotFoundException { return Class.forName("dev.aicompanion.client.CompanionAmbientClient"); }
    private static Field field(Class<?> type, String name) throws Exception { var f = type.getDeclaredField(name); f.setAccessible(true); return f; }
    private static CompanionConversation conversation() throws Exception { return (CompanionConversation) field(ambient(), "conversation").get(null); }
    private static long lastJoke() throws Exception { return field(CompanionJokes.class, "lastJoke").getLong(field(ambient(), "jokes").get(null)); }
    private static void invokeTick() throws Exception { var method = ambient().getDeclaredMethod("tick", CompanionClientSession.class); method.setAccessible(true); method.invoke(null, CLIENT); }
    private static boolean historyContainsJoke() throws Exception {
        String history = field(OpenRouterClient.class, "HISTORY").get(null).toString();
        return CompanionJokes.ALL.stream().anyMatch(joke -> history.contains(CompanionSpeech.JOKE_INTRO + joke));
    }
    @SuppressWarnings("unchecked") private static void flag(CompanionEntity speaker, String name, boolean value) throws Exception {
        speaker.getEntityData().set((EntityDataAccessor<Boolean>) field(CompanionEntity.class, name).get(null), value);
    }
    @SuppressWarnings("unchecked") private static void pose(CompanionEntity speaker, int pose) throws Exception {
        speaker.getEntityData().set((EntityDataAccessor<Integer>) field(CompanionEntity.class, "DATA_CAMPFIRE").get(null), pose);
    }
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); checks++; }
    private static void fail(Minecraft mc, String message) {
        finished = true; if (audio != null) audio.cancel(false);
        AICompanionMod.LOGGER.error("JOKE_CLIENT_PROBE_FAILED: {}", message); mc.stop();
    }
}
