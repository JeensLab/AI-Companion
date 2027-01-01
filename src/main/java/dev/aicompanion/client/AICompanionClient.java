package dev.aicompanion.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.settings.CompanionSettingsScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import java.util.Optional;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import org.lwjgl.glfw.GLFW;

@Mod(value = AICompanionMod.MOD_ID, dist = Dist.CLIENT)
public final class AICompanionClient {
    private static final KeyMapping OPEN_INTERFACE = new KeyMapping(
            "key.aicompanion.open_interface", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, "key.categories.aicompanion");
    static boolean interfaceKeyMatches(int key, int scan) { return OPEN_INTERFACE.matches(key, scan); }
    private static final KeyMapping OPEN_CHAT = new KeyMapping(
            "key.aicompanion.open_chat",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_C,
            "key.categories.aicompanion"
    );
    public static Component chatKeyName() { return OPEN_CHAT.getTranslatedKeyMessage(); }
    public static boolean hasChatKey() { return !OPEN_CHAT.isUnbound(); }

    private static final KeyMapping PUSH_TO_TALK = new KeyMapping(
            "key.aicompanion.push_to_talk",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.aicompanion"
    );
    public static Component microphoneKeyName() { return PUSH_TO_TALK.getTranslatedKeyMessage(); }

    private static final KeyMapping TOGGLE_MARKER = new KeyMapping(
            "key.aicompanion.toggle_marker",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G,
            "key.categories.aicompanion"
    );
    private static final KeyMapping TOGGLE_MOOD = new KeyMapping(
            "key.aicompanion.toggle_mood",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_N,
            "key.categories.aicompanion"
    );
    private static final Component RECORDING = Component.literal("Запись... отпусти клавишу микрофона, чтобы отправить");
    private boolean wasPushToTalkDown;
    private SpeechListener recordingListener;
    private long recordedActivityQuestion;
    private long recordedAt;
    private String recordingKey = "";
    private int preferenceSyncTicks;
    private Object previousWorld, previousServer;
    private final CompanionClientSession session;
    static boolean recordingSpeech() { return PUSH_TO_TALK.isDown(); }

    public AICompanionClient(IEventBus modEventBus, ModContainer modContainer) {
        WorkContext work = WorkContext.defaults()
                // The dragon's bar is the only one of the game's with the fog, and hangs from its fight to its death.
                .withDragonFight(() -> Minecraft.getInstance().gui.getBossOverlay().shouldCreateWorldFog())
                .withDragonGoal(() -> {
                    var player = Minecraft.getInstance().player;
                    return player != null && dev.aicompanion.entity.CompanionAgenda.dragonGoal(player.getUUID());
                })
                .withGuardingNear(() -> {
                    Minecraft client = Minecraft.getInstance();
                    return client.level != null && client.player != null && CompanionWorkCommands.guards(client.level, client.player.position());
                })
                // The router asks only on a bare «активируй портал»: the client's world round the player, once per such phrase.
                .withEndFrameNear(() -> {
                    Minecraft client = Minecraft.getInstance();
                    return client.level != null && client.player != null
                            && dev.aicompanion.entity.CompanionEndPortal.frameNear(client.level, client.player.blockPosition());
                })
                .withOutsideNether(() -> {
                    Minecraft client = Minecraft.getInstance();
                    return client.level != null && client.level.dimension() != net.minecraft.world.level.Level.NETHER;
                })
                .withPortalNear(() -> {
                    Minecraft client = Minecraft.getInstance();
                    return client.level != null && client.player != null
                            && dev.aicompanion.entity.CompanionEndPortal.portalNear(client.level, client.player.blockPosition());
                })
                .withGiftOpen(() -> {
                    var player = Minecraft.getInstance().player;
                    return player != null && dev.aicompanion.OpenRouterConfig.RETURN_SPARE_TOOLS.get() && dev.aicompanion.entity.CompanionToolGift.open(player.getUUID());
                });
        CompanionClientSession clientSession = new CompanionClientSession(
                new CompanionActionExecutor(new CompanionParkLink(), new CompanionPlanGenerations(), Minecraft::getInstance), work);
        session = clientSession;
        modContainer.registerExtensionPoint(IConfigScreenFactory.class,
                (minecraft, parent) -> new CompanionSettingsScreen(parent, clientSession));
        modEventBus.addListener(this::registerKeyMappings);
        modEventBus.addListener(this::registerEntityRenderers);
        modEventBus.addListener(this::registerMenuScreens);
        modEventBus.addListener(this::registerGuiLayers);
        modEventBus.addListener(this::addPackFinders);
        CompanionMarker.init();
        NeoForge.EVENT_BUS.addListener(CompanionHealthPlate::place);
        NeoForge.EVENT_BUS.addListener(CompanionHealthPlate::draw);
        NeoForge.EVENT_BUS.addListener(CompanionDreamHearts::render);
        CompanionGestureCommands.playerInBoat = () -> {
            var player = Minecraft.getInstance().player;
            return player != null && player.getVehicle() instanceof net.minecraft.world.entity.vehicle.Boat;
        };
        NeoForge.EVENT_BUS.addListener(this::onClientTick);
        NeoForge.EVENT_BUS.addListener(this::onLoggingIn);
        NeoForge.EVENT_BUS.addListener(this::onLoggingOut);
        NeoForge.EVENT_BUS.addListener((ClientChatReceivedEvent event) -> CompanionChatListener.received(event, clientSession));
        CompanionRoadSpeech.idle = () -> !OpenRouterClient.isBusy() && clientSession.actions().tasks().stream().noneMatch(CompanionTaskQueue.View::open);
        // What the sound engine really streams for the evening: the ground truth behind the tune's log lines.
        NeoForge.EVENT_BUS.addListener(CompanionCampfireAudio::streamed);
        // The game's own music is refused while the guitar sounds, not only the track it started with.
        NeoForge.EVENT_BUS.addListener(CompanionCampfireAudio::selectMusic);
        NeoForge.EVENT_BUS.addListener(CompanionGhostPlacement::render);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre event) -> CompanionGhostPlacement.tick(event, clientSession));
        NeoForge.EVENT_BUS.addListener(CompanionGhostPlacement::scroll);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.InputEvent.MouseButton.Pre event) -> CompanionBuildSites.click(event, clientSession));
        NeoForge.EVENT_BUS.addListener(CompanionGhostPlacement::keyInput);
    }

    /**
     * Joining a world: the guitar folder is read again. A recording put there since the last resource reload needs the sound engine
     * to see it, so the resources are reloaded once — only when the folder differs from what the sound engine read last, so an
     * unchanged folder costs nothing.
     */
    private void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        // The seed too: a deleted world and a new one of the same name share the folder.
        CompanionChatScreen.enterWorld(server == null ? null : server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                + "|" + server.getWorldData().worldGenOptions().seed());
        if (!CompanionMusicPack.folderChanged()) return;
        Minecraft.getInstance().reloadResourcePacks();
    }

    private void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        OpenRouterClient.resetSession();
        CompanionMemoryFlow.unbind();
        CompanionAmbientClient.forgetWorld();
        CompanionCampfireAudio.forget();
        GameContext.forgetWorld();
        CompanionMoodPanel.forgetWorld();
        CompanionCamera.forgetWorld();
        CompanionGhostPlacement.forgetWorld();
    }

    private void registerKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_CHAT);
        event.register(OPEN_INTERFACE);
        event.register(PUSH_TO_TALK);
        event.register(TOGGLE_MARKER);
        event.register(TOGGLE_MOOD);
        event.register(CompanionCamera.KEY);
        CompanionGhostPlacement.KEYS.forEach(event::register);
    }

    /**
     * The guitar folder as a resource pack (CompanionMusicPack): the sound engine reads sounds.json only from packs, and this one is
     * rebuilt from the folder on every resource reload. Always active, above the mod's own resources.
     */
    private void addPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
        event.addRepositorySource(packs -> {
            PackLocationInfo location = new PackLocationInfo(CompanionMusicPack.ID,
                    Component.literal("AI Companion: музыка из папки"), PackSource.BUILT_IN, Optional.empty());
            Pack pack = Pack.readMetaAndCreate(location, new Pack.ResourcesSupplier() {
                @Override public PackResources openPrimary(PackLocationInfo info) { return new CompanionMusicPack(info); }
                @Override public PackResources openFull(PackLocationInfo info, Pack.Metadata metadata) { return new CompanionMusicPack(info); }
            }, PackType.CLIENT_RESOURCES, new PackSelectionConfig(true, Pack.Position.TOP, true));
            if (pack != null) packs.accept(pack);
        });
    }

    private void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(CompanionMoodPanel.ID, CompanionMoodPanel::render);
        event.registerAboveAll(CompanionThinking.ID, CompanionThinking::render);
        event.registerBelow(VanillaGuiLayers.CHAT, CompanionMarker.ID, CompanionMarker::render);
        event.registerBelow(VanillaGuiLayers.CHAT, CompanionGhostPanel.ID, CompanionGhostPanel::render);
    }

    private void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(dev.aicompanion.AICompanionMod.COMPANION.get(), CompanionRenderer::new);
        event.registerEntityRenderer(dev.aicompanion.AICompanionMod.SEAT.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
        event.registerEntityRenderer(dev.aicompanion.AICompanionMod.BOBBER.get(), CompanionBobberRenderer::new);
    }

    private void registerMenuScreens(RegisterMenuScreensEvent event) {
        event.register(AICompanionMod.COMPANION_MENU.get(),
                (net.minecraft.client.gui.screens.MenuScreens.ScreenConstructor<dev.aicompanion.inventory.CompanionMenu, CompanionInventoryScreen>)
                        (menu, inventory, title) -> new CompanionInventoryScreen(menu, inventory, title, session));
    }

    private void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (preferenceSyncTicks <= 0) dev.aicompanion.CompanionDiagnostics.configure(OpenRouterConfig.DIAGNOSTICS.get(),
                OpenRouterConfig.API_KEY.get(), OpenRouterConfig.INWORLD_API_KEY.get(), OpenRouterConfig.ELEVENLABS_API_KEY.get());
        if (previousWorld != minecraft.level) {
            previousWorld = minecraft.level; preferenceSyncTicks = 0;
            dev.aicompanion.CompanionDiagnostics.event("", "world_changed", "dimension",
                    minecraft.level == null ? "disconnected" : minecraft.level.dimension().location());
            var server = minecraft.getSingleplayerServer();
            // Through a portal the orders go on (the server works on with the player elsewhere); only leaving the world drops them.
            if (CompanionParkLink.leavesWorld(previousServer, server, minecraft.level != null))
                session.actions().cancelPendingPlans("", "world_changed");
            previousServer = server;
            CompanionSpeech.resetPlaybackQueue();
            CompanionCampfireAudio.forget();
            if (recordingListener != null) {
                MicrophoneRecorder.stop();
                recordingListener = null;
            }
        }
        CompanionVoiceAudio.tick();
        CompanionCampfireAudio.tick();
        CompanionAmbientClient.tick(session);
        CompanionAmbientClient.autonomyLines();
        CompanionMarker.tick();
        if (minecraft.level != null && preferenceSyncTicks-- <= 0) { preferenceSyncTicks = 40; CompanionPreferences.sync(session); }
        boolean gameplay = minecraft.level != null && minecraft.screen == null;
        boolean pushToTalkDown = gameplay && PUSH_TO_TALK.isDown();
        CompanionVoiceAudio.hush(pushToTalkDown);
        if (pushToTalkDown && !wasPushToTalkDown) {
            CompanionAmbientClient.conversationActivity();
            SpeechProvider provider = OpenRouterConfig.SPEECH_PROVIDER.get();
            String speechKey = OpenRouterConfig.speechKey(provider).get().trim();
            String openRouterKey = OpenRouterClient.openRouterKey();
            boolean viaOpenRouter = OpenRouterConfig.OPENROUTER_MICROPHONE.get();
            SpeechListener listener = SpeechListener.choose(provider, speechKey, openRouterKey, viaOpenRouter);
            if (listener == SpeechListener.NONE) {
                minecraft.gui.setOverlayMessage(Component.literal(viaOpenRouter
                        ? "Чтобы говорить голосом, нужен ключ API OpenRouter (поле «Адрес сервера модели» пустое) или ключ " + provider.displayName()
                        : "Добавь ключ " + provider.displayName() + " в настройках мода: микрофон через OpenRouter выключен в разделе «Голос и микрофон»"), false);
            } else {
                recordingListener = listener;
                recordingKey = listener == SpeechListener.OPENROUTER ? openRouterKey : speechKey;
                recordedActivityQuestion = CompanionActivityClient.question(session);
                recordedAt = session.actions().beginRecording();
                MicrophoneRecorder.start();
            }
        } else if (!pushToTalkDown && recordingListener != null) {
            SpeechListener listener = recordingListener;
            String key = recordingKey;
            recordingListener = null;
            recordingKey = "";
            var recording = MicrophoneRecorder.stop();
            if (gameplay) {
                CompanionChatScreen.processVoiceInBackground(recording.thenCompose(audio -> {
                    CompanionSpeech.logLevel(audio, listener);
                    return CompanionSpeech.transcribe(audio, listener, key);
                }), recordedActivityQuestion, recordedAt, session);
            }
        }
        // The game drops a line over the hotbar in three seconds; this one stays while the microphone listens.
        if (MicrophoneRecorder.recording()) minecraft.gui.setOverlayMessage(RECORDING, false);
        wasPushToTalkDown = pushToTalkDown;

        while (TOGGLE_MARKER.consumeClick()) if (minecraft.level != null && minecraft.screen == null) CompanionMarker.toggle();
        while (TOGGLE_MOOD.consumeClick()) if (minecraft.level != null && minecraft.screen == null) CompanionMoodPanel.toggle();
        while (OPEN_INTERFACE.consumeClick()) if (minecraft.level != null && minecraft.screen == null)
            minecraft.setScreen(new CompanionTasksScreen(session));
        while (OPEN_CHAT.consumeClick()) {
            if (minecraft.level != null && minecraft.screen == null) {
                minecraft.setScreen(new CompanionChatScreen(session));
            }
        }
    }
}
