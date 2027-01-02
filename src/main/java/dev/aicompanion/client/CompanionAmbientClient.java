package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.loading.FMLPaths;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import dev.aicompanion.CompanionConversation;
import dev.aicompanion.CompanionConversation.Delivery;
import dev.aicompanion.CompanionFishingInvitation;
import dev.aicompanion.entity.CompanionActivityOffers;
import dev.aicompanion.entity.CompanionFishing;

/** Nearby comments. Background requests cannot execute actions or interrupt a conversation. */
public final class CompanionAmbientClient {
    private static Object world;
    private static UUID companion;
    private static final CompanionConversation conversation = new CompanionConversation();
    private static final CompanionFishingInvitation fishing = new CompanionFishingInvitation();
    private static UUID fishingSpeaker;
    private static long fishingGeneration;
    private static final dev.aicompanion.CompanionJokes jokes = new dev.aicompanion.CompanionJokes();
    private static final String JOKE_FILE_NAME = AICompanionMod.MOD_ID + "-jokes.txt";
    private static JokeBankRepository jokeFiles;
    private static boolean pending;
    private static int transcriptions;
    private static String urgentText = "";
    private CompanionAmbientClient() { }

    /** The client creates the repository at start; the world check resets its state on entering or leaving a world. */
    static void initJokeFiles() { jokeFiles(); }

    static JokeBankRepository jokeFiles() {
        if (jokeFiles == null) {
            Path file = FMLPaths.CONFIGDIR.get().resolve(JOKE_FILE_NAME);
            jokeFiles = new JokeBankRepository(file,
                    () -> Locale.forLanguageTag(Minecraft.getInstance().getLanguageManager().getSelected().replace('_', '-')),
                    Locale::getDefault, Util.ioPool(), path -> Util.getPlatform().openFile(path.toFile()));
        }
        return jokeFiles;
    }
    private static long now() { var level = Minecraft.getInstance().level; return level == null ? 0 : level.getGameTime(); }
    private static int jitter() { return java.util.concurrent.ThreadLocalRandom.current().nextInt(CompanionConversation.MAX_GAP - CompanionConversation.MIN_GAP + 1); }
    static void conversationActivity() { conversation.activity(now(), jitter()); }
    static void transcriptionStarted() { transcriptions++; conversationActivity(); }
    static void transcriptionFinished() { transcriptions = Math.max(0, transcriptions - 1); conversationActivity(); }
    static boolean transcribing() { return transcriptions > 0; }
    private static boolean busy() { return pending || transcriptions > 0 || AICompanionClient.recordingSpeech() || OpenRouterClient.isBusy(); }
    static void playerMessage(String text) {
        conversation.playerMessage(now(), jitter());
        if (jokeFiles != null) jokeFiles.playerMessage(text);
    }
    static void replyDelivered(String text) {
        CompanionActivityClient.superseded();
        fishing.cancel();
        CompanionBreathBetClient.cancel();
        conversation.delivered(text, now(), jitter()); CompanionPreferences.speechExpression(text);
    }
    static void initiativeDelivered(String text) {
        CompanionActivityClient.superseded();
        fishing.cancel();
        CompanionBreathBetClient.cancel();
        conversation.initiativeDelivered(text, now(), jitter()); CompanionPreferences.speechExpression(text);
    }
    static void activityOffered(String text) {
        fishing.cancel();
        CompanionBreathBetClient.cancel();
        conversation.activityOffered(text, now(), jitter());
        CompanionPreferences.speechExpression(text);
    }
    static boolean availableForObservation() {
        var client = Minecraft.getInstance();
        return client.level == world && companion != null && conversation.ready(now()) && !CompanionActivityClient.waiting(now()) && !busy()
                && !client.isPaused() && client.screen == null;
    }
    private static boolean safe(dev.aicompanion.entity.CompanionEntity speaker) {
        var client = Minecraft.getInstance(); var player = client.player;
        return speaker.sociallySafe() && player != null && client.level != null && player.getHealth() > 8
                && player.hurtTime == 0 && !player.isOnFire() && !player.isInLava()
                && client.level.getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, player.getBoundingBox().inflate(12),
                        monster -> dev.aicompanion.entity.CompanionHostiles.observed(player, monster, 12)).isEmpty();
    }
    private static Object lineWorld;
    /** The level must not outlive the world the player left. */
    static void forgetWorld() { world = null; lineWorld = null; fishing.reset(); fishingSpeaker = null; CompanionBreathBetClient.reset(); CompanionActivityClient.reset(); CompanionDangerAnswer.reset(); CompanionFactClient.reset(); }
    private static UUID lineCompanion;
    private static int lineSerial;
    /** His lines about deeds of his own, shown and voiced once each; old ones are not replayed after entering the world. */
    static void autonomyLines() {
        var client = Minecraft.getInstance();
        if (client.level == null || client.player == null) return;
        var speaker = CompanionVoiceAudio.speaker();
        if (speaker == null) return;
        int serial = speaker.autonomyLineSerial();
        if (client.level != lineWorld || !speaker.getUUID().equals(lineCompanion)) { lineWorld = client.level; lineCompanion = speaker.getUUID(); lineSerial = serial; return; }
        if (serial == lineSerial) return;
        lineSerial = serial;
        String text = speaker.autonomyLine();
        if (text.isBlank() || client.level.getGameTime() - speaker.autonomyLineTime() > 200) return;
        if (speaker.isPetLine()) {
            // A question about the pet's bait can arrive while the acknowledgement is still playing.
            CompanionChatScreen.petReport(text, !client.isPaused() && CompanionVoiceAudio.audible(speaker));
        } else if (speaker.sampleCraftQuestion() != 0)
            CompanionChatScreen.autonomousReply(text, dev.aicompanion.CompanionDiagnostics.newTrace(), !client.isPaused() && CompanionVoiceAudio.audible(speaker));
        else CompanionChatScreen.autonomyLine(text);
    }
    private static net.minecraft.world.phys.Vec3 lastSpot;
    private static long sampledAt, travelUntil, idleSince;
    /** What is going on, as the client sees it: a fight, a mine, the road together, a long idle spell or work. */
    private static CompanionConversation.Scene scene(dev.aicompanion.entity.CompanionEntity speaker) {
        var client = Minecraft.getInstance(); var player = client.player; long now = now();
        if (lastSpot == null || now - sampledAt >= 100 || now < sampledAt) {
            // Eight blocks in five seconds: walking or riding somewhere, not pottering about one spot.
            if (lastSpot != null && player.position().subtract(lastSpot).horizontalDistanceSqr() > 8 * 8) travelUntil = now + 300;
            lastSpot = player.position(); sampledAt = now;
        }
        boolean travelling = now < travelUntil, working = speaker.isGatheringTask();
        if (travelling || working || idleSince > now) idleSince = now;
        boolean underground = player.getY() < client.level.getSeaLevel() - 4 && !client.level.canSeeSky(player.blockPosition());
        return CompanionConversation.scene(speaker.fighting() || CompanionWorkCommands.dragonFight.getAsBoolean(), underground, travelling, working, now - idleSince);
    }
    /**
     * His own topic, word for word, no model request to start talking. The topics are his memory of the player, kept in the world:
     * the server picks one and marks it raised, and it is said if nothing has happened in the meantime.
     */
    private static void raiseTopic(CompanionConversation.Scene scene) {
        var client = Minecraft.getInstance(); var server = client.getSingleplayerServer();
        if (server == null) return;
        pending = true;
        Object capturedWorld = world; UUID capturedCompanion = companion, owner = client.player.getUUID(); long activity = conversation.revision();
        // Over a question left unanswered he does not ask again (main), he shares a thought instead.
        boolean questions = conversation.canAskQuestion();
        server.execute(() -> {
            if (!server.isRunning()) return;
            var topic = dev.aicompanion.entity.CompanionBonds.get(server).raiseTopic(owner, java.util.concurrent.ThreadLocalRandom.current(), questions);
            client.execute(() -> {
                if (world != capturedWorld || client.level != capturedWorld) return;
                pending = false;
                String trace = dev.aicompanion.CompanionDiagnostics.newTrace();
                var speaker = CompanionVoiceAudio.speaker();
                if (conversation.revision() != activity || speaker == null || !capturedCompanion.equals(speaker.getUUID())) {
                    dev.aicompanion.CompanionDiagnostics.event(trace, "soul_topic_dropped", "topic", topic.key()); return;
                }
                boolean shortMurmurs = OpenRouterConfig.SHORT_MURMURS.get();
                var delivery = CompanionConversation.decide(safe(speaker), CompanionVoiceAudio.audible(speaker), client.screen != null, client.isPaused(), shortMurmurs);
                String murmur = delivery == Delivery.DROP ? null : CompanionConversation.fitMurmur(topic.text(), shortMurmurs);
                if (murmur == null) {
                    dev.aicompanion.CompanionDiagnostics.event(trace, "soul_topic_dropped", "topic", topic.key(),
                            "reason", delivery == Delivery.DROP ? "not_allowed" : "too_long"); return;
                }
                conversation.talked(now(), jitter());
                dev.aicompanion.CompanionDiagnostics.event(trace, "soul_topic", "scene", scene.name(), "topic", topic.key());
                CompanionChatScreen.ownTopic(murmur, trace, delivery == Delivery.VOICE);
            });
        });
    }
    /** A joke uses a free initiative slot; no model request and no scan while its slower timer is waiting. */
    private static boolean tellJoke(dev.aicompanion.entity.CompanionEntity speaker, CompanionConversation.Scene scene) {
        int minutes = OpenRouterConfig.JOKE_INTERVAL_MINUTES.get();
        if (now() % 20 != 0 || !jokes.due(now(), minutes) || !jokeAllowed(speaker)) return false;
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null) return false;
        Object capturedWorld = world; UUID capturedCompanion = speaker.getUUID(), owner = client.player.getUUID();
        long revision = conversation.revision();
        int serial = speaker.socialSequence();
        pending = true;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(owner);
            // By the fire the story goes into the pause between songs, and the next song waits for it (holdForStory).
            var teller = player != null && player.serverLevel().getEntity(capturedCompanion) instanceof dev.aicompanion.entity.CompanionEntity it ? it : null;
            var context = teller == null || !teller.campfire().holdForStory("") ? null
                    : dev.aicompanion.entity.CompanionJokeContext.capture(player, scene == CompanionConversation.Scene.TRAVEL);
            client.execute(() -> {
                if (client.level != capturedWorld || world != capturedWorld) return;
                pending = false;
                var current = CompanionVoiceAudio.speaker();
                if (context == null || current == null || !current.getUUID().equals(capturedCompanion)
                        || conversation.revision() != revision || current.socialSequence() != serial
                        || conversation.urgentPending(now()) != 0 || !jokeAllowed(current)) return;
                String joke = jokes.poll(now(), minutes, true, java.util.concurrent.ThreadLocalRandom.current().nextInt(),
                        context.surroundings(), context.recent(), java.util.concurrent.ThreadLocalRandom.current());
                if (joke == null) return;
                server.execute(() -> teller.campfire().holdForStory(joke));
                CompanionChatScreen.jokeReply(joke, dev.aicompanion.CompanionDiagnostics.newTrace());
            });
        });
        return true;
    }
    /** Sampled by the ordinary preference sync. The server only gets the identity, never a story to play later. */
    static UUID approachForJoke() {
        if (!OpenRouterConfig.JOKES.get() || !jokes.available(now(), OpenRouterConfig.JOKE_INTERVAL_MINUTES.get())
                || conversation.urgentPending(now()) != 0 || CompanionActionExecutor.hasPendingRequests()) return null;
        var speaker = CompanionVoiceAudio.speaker();
        if (speaker == null || !speaker.getUUID().equals(companion) || CompanionVoiceAudio.audible(speaker)
                || !speaker.isRoaming() && !speaker.isFollowing() || !quietForJoke(speaker)) return null;
        if (conversation.newObservation(speaker.socialSequence()) && CompanionConversation.isUrgent(speaker.socialObservation())) return null;
        return speaker.getUUID();
    }

    private static boolean jokeAllowed(dev.aicompanion.entity.CompanionEntity speaker) {
        return CompanionVoiceAudio.audible(speaker) && quietForJoke(speaker);
    }

    private static boolean quietForJoke(dev.aicompanion.entity.CompanionEntity speaker) {
        var client = Minecraft.getInstance();
        return !jokeFiles().loading() && OpenRouterConfig.JOKES.get() && OpenRouterConfig.AUTONOMOUS_SPEECH.get()
                && client.player != null && !client.isPaused() && client.screen == null
                && conversation.ready(now()) && !busy() && !CompanionSpeech.isSpeaking() && safe(speaker)
                && !speaker.isGatheringTask() && !speaker.isVisiblyBusy() && !speaker.fighting()
                // #262 (owner, stream 29.11): no timed joke over his own guitar; by the fire between tunes it is told.
                && speaker.campfirePose() != dev.aicompanion.entity.CompanionCampfire.PLAYING;
    }
    static void updateJokeFiles() { jokeFiles().tick(jokes); }

    public static void resetFishingInvitations() { fishing.reset(); fishingSpeaker = null; }

    static CompanionFishingInvitation.Answer fishingAnswer(String text) {
        var client = Minecraft.getInstance();
        var speaker = CompanionVoiceAudio.speaker();
        if (client.level != world || speaker == null || !speaker.getUUID().equals(fishingSpeaker)
                || fishingGeneration != CompanionActionExecutor.currentPlanGeneration()) fishing.cancel();
        fishingSpeaker = null;
        return fishing.answer(text, now());
    }

    static boolean offerFishing(String text) {
        var speaker = CompanionVoiceAudio.speaker();
        if (speaker == null || Minecraft.getInstance().level != world) return false;
        CompanionChatScreen.autonomousReply(text, dev.aicompanion.CompanionDiagnostics.newTrace(), CompanionVoiceAudio.audible(speaker));
        fishing.offered(now(), OpenRouterConfig.FISHING_INVITE_MINUTES.get(), java.util.concurrent.ThreadLocalRandom.current().nextInt());
        fishingSpeaker = speaker.getUUID();
        fishingGeneration = CompanionActionExecutor.currentPlanGeneration();
        return true;
    }

    private static boolean inviteFishing(dev.aicompanion.entity.CompanionEntity speaker) {
        if (!OpenRouterConfig.FISHING_INVITATIONS.get() || now() % 20 != 0
                || !fishing.due(now(), OpenRouterConfig.FISHING_INVITE_MINUTES.get(), java.util.concurrent.ThreadLocalRandom.current().nextInt())
                || !conversation.ready(now()) || !conversation.canAskQuestion() || busy() || CompanionSpeech.isSpeaking()
                || speaker.distanceToSqr(Minecraft.getInstance().player) > 12 * 12 || !safe(speaker)
                || speaker.isVisiblyBusy() || speaker.isGatheringTask() || speaker.fighting()) return false;
        fishing.checked(now());
        return CompanionFishing.hasRod(speaker) && CompanionFishing.waterNearby(speaker.level(), speaker.blockPosition())
                && offerFishing("Эх, сейчас бы порыбачить. Составишь компанию?");
    }

    static boolean activityAllowed(dev.aicompanion.entity.CompanionEntity speaker, long revision) {
        var client = Minecraft.getInstance();
        int range = CompanionActivityOffers.PLAYER_RANGE;
        return client.level == world && client.player != null && client.screen == null && !client.isPaused()
                && now() >= travelUntil
                && conversation.revision() == revision && conversation.ready(now()) && conversation.canAskQuestion()
                && conversation.urgentPending(now()) == 0 && !conversation.newObservation(speaker.socialSequence())
                && !busy() && !CompanionSpeech.isSpeaking() && !CompanionActionExecutor.hasPendingRequests()
                && speaker.distanceToSqr(client.player) <= range * range && !speaker.isGatheringTask()
                && !speaker.isVisiblyBusy() && !speaker.fighting() && safe(speaker);
    }

    static void tick() {
        var client = Minecraft.getInstance();
        if (client.level != world) {
            world = client.level; companion = null; pending = false; lastSpot = null; travelUntil = 0; idleSince = now();
            conversation.reset(now(), jitter());
            resetFishingInvitations();
            CompanionBreathBetClient.reset();
            CompanionActivityClient.reset();
            jokes.reset(now(), java.util.concurrent.ThreadLocalRandom.current().nextInt());
            jokes.reloadBank(java.util.List.of());
            jokeFiles().reset(client.level != null);
        }
        if (client.level != null) jokeFiles().tick(jokes);
        if (client.level == null || client.player == null || client.isPaused()) return;
        boolean talk = OpenRouterConfig.AUTONOMOUS_SPEECH.get();
        // With his own talk switched off only his proposal to leave is watched, twice a second: the speaker is looked for in the world, not every tick.
        if (!talk && client.player.tickCount % 10 != 0) return;
        var speaker = CompanionVoiceAudio.speaker();
        // His proposal to leave is kept for the player's yes whatever he said after it, and with his own talk switched off it is still shown and voiced.
        boolean proposal = speaker != null && CompanionDangerAnswer.spoken(speaker.socialObservation(), speaker.socialTime());
        if (!talk) {
            if (proposal && CompanionVoiceAudio.audible(speaker)) CompanionChatScreen.warning(CompanionConversation.stripLine(speaker.socialObservation()), dev.aicompanion.CompanionDiagnostics.newTrace());
            return;
        }
        if (speaker != null && speaker.getUUID().equals(companion) && conversation.newObservation(speaker.socialSequence())) {
            var shout = dev.aicompanion.CompanionShoutLines.parse(speaker.socialObservation());
            // Taken at once, said or lost: a shout is never for later.
            if (shout != null) {
                conversation.trackObservation(speaker.socialSequence());
                if (now() - speaker.socialTime() <= CompanionConversation.WARNING_FRESH && !busy()) CompanionShoutClient.say(speaker, shout);
                return;
            }
        }
        // A warning comes over an open screen too: the chat stays open while the player waits for his answer.
        if (speaker != null && speaker.getUUID().equals(companion) && conversation.newObservation(speaker.socialSequence())
                && CompanionConversation.isWarning(speaker.socialObservation())) { warn(speaker, speaker.socialSequence()); return; }
        if (client.screen != null) return;
        boolean shortMurmurs = OpenRouterConfig.SHORT_MURMURS.get();
        conversation.setIntervalPercent(OpenRouterConfig.MURMUR_INTERVAL_PERCENT.get());
        if (speaker == null) return;
        // Initial tracking data is a snapshot, not a new event, except an urgent line still fresh.
        if (!speaker.getUUID().equals(companion)) {
            CompanionActivityClient.reset();
            companion = speaker.getUUID();
            String first = speaker.socialObservation();
            if (dev.aicompanion.CompanionShoutLines.parse(first) != null) { conversation.trackObservation(speaker.socialSequence()); return; }
            // A warning is for the moment it is heard, never replayed on entering the world.
            boolean firstUrgent = CompanionConversation.isUrgent(first) && !CompanionConversation.isWarning(first);
            conversation.firstSight(speaker.socialSequence(), now() - speaker.socialTime(), now(), firstUrgent);
            urgentText = firstUrgent ? CompanionConversation.stripUrgent(first) : "";
            return;
        }
        // Track him even with short murmurs off so he can approach, without speaking from afar.
        if (!shortMurmurs && !CompanionVoiceAudio.audible(speaker)) return;
        var scene = scene(speaker);
        int current = speaker.socialSequence();
        boolean fresh = conversation.newObservation(current);
        // An urgent remark waits until the player can hear it; only idle murmurs go on in chat out of earshot.
        boolean urgentNow = conversation.urgentPending(now()) != 0 || fresh && CompanionConversation.isUrgent(speaker.socialObservation());
        if (!urgentNow && CompanionActivityClient.waiting(now())) return;
        if (urgentNow && !CompanionVoiceAudio.audible(speaker)) return;
        if (!fresh && conversation.urgentPending() == 0) {
            if (CompanionActivityClient.poll(speaker, conversation.revision())) return;
            if (inviteFishing(speaker)) return;
            if (CompanionBreathBetClient.invite(speaker, () -> conversation.ready(now()) && conversation.canAskQuestion() && !busy()
                    && !CompanionSpeech.isSpeaking() && safe(speaker))) return;
            if (tellJoke(speaker, scene)) return;
            if (CompanionFactClient.tell(speaker, () -> conversation.ready(now()) && !busy() && !CompanionSpeech.isSpeaking() && safe(speaker))) return;
            // A topic needs the model to go on talking, and the memory of the player to know which topics he has raised.
            if (conversation.topicReady(now(), scene) && !busy() && safe(speaker) && OpenRouterConfig.LONG_TERM_MEMORY.get()
                    && OpenRouterClient.modelConfigured()) raiseTopic(scene);
            return;
        }
        boolean safe = safe(speaker);
        String latest = speaker.socialObservation(), observation = CompanionConversation.stripUrgent(latest);
        boolean urgent = fresh && CompanionConversation.isUrgent(latest);
        if (urgent) {
            boolean taken = conversation.takeObservation(current, now() - speaker.socialTime(), now(), safe, busy(), jitter(), true);
            // Kept once taken as well: a lost reply is retried with the text of this same event.
            if (taken || conversation.urgentPending() == current) urgentText = observation;
            if (!taken) return;
        } else if (conversation.takePendingUrgent(now(), safe, busy(), jitter())) {
            urgent = true; observation = urgentText;
        } else if (!fresh || !conversation.takeObservation(current, now() - speaker.socialTime(), now(), safe, busy(), jitter())) {
            return;
        }
        // A kept urgent line is not the line of this serial: it confirms nothing.
        if (CompanionConversation.isLine(observation)) { sayLine(speaker, CompanionConversation.stripLine(observation), urgent ? 0 : current, shortMurmurs); return; }
        pending = true;
        Object capturedWorld = world; UUID capturedCompanion = companion;
        long activity = conversation.revision(); boolean wasUrgent = urgent;
        String trace = dev.aicompanion.CompanionDiagnostics.newTrace();
        OpenRouterClient.react(observation, GameContext.ambientSnapshot(speaker), trace, wasUrgent, conversation.canAskQuestion()).whenComplete((text, error) -> client.execute(() -> {
            if (world != capturedWorld || client.level != capturedWorld) {
                dev.aicompanion.CompanionDiagnostics.event(trace, "ambient_discarded", "reason", "world_changed"); return;
            }
            pending = false;
            if (error != null) {
                dev.aicompanion.CompanionDiagnostics.failure(trace, "ambient_request", error); conversation.activity(now(), jitter());
                if (wasUrgent) conversation.retryUrgent(now());
                return;
            }
            String rejection = conversation.rejection(activity, text, OpenRouterConfig.AUTONOMOUS_SPEECH.get(),
                    client.screen != null || client.isPaused() || busy(), wasUrgent);
            if (!rejection.isEmpty()) { discarded(trace, rejection, text, wasUrgent); return; }
            var currentSpeaker = CompanionVoiceAudio.speaker();
            if (currentSpeaker == null || !capturedCompanion.equals(currentSpeaker.getUUID())) { discarded(trace, "not_heard", text, wasUrgent); return; }
            var delivery = CompanionConversation.decide(safe(currentSpeaker), CompanionVoiceAudio.audible(currentSpeaker),
                    client.screen != null, client.isPaused(), shortMurmurs);
            if (delivery == Delivery.DROP || wasUrgent && delivery != Delivery.VOICE) {
                discarded(trace, "not_heard", text, wasUrgent); return;
            }
            // Urgent (HIGH) remarks are exempt from the murmur cap on purpose: a warning must not be cut or dropped.
            String murmur = wasUrgent ? text : CompanionConversation.fitMurmur(text, shortMurmurs);
            if (murmur == null) { discarded(trace, "too_long", text, false); return; }
            CompanionChatScreen.autonomousReply(murmur, trace, delivery == Delivery.VOICE);
        }));
    }
    /** A warning in his voice at once, over a fight, a model request and an open question; stale or out of earshot it is lost. */
    private static void warn(dev.aicompanion.entity.CompanionEntity speaker, int serial) {
        String trace = dev.aicompanion.CompanionDiagnostics.newTrace(), text = CompanionConversation.stripLine(speaker.socialObservation());
        if (!conversation.takeWarning(serial, now() - speaker.socialTime()) || !CompanionVoiceAudio.audible(speaker)) {
            dev.aicompanion.CompanionDiagnostics.event(trace, "ambient_discarded", "reason", "warning_late", "text", text); return;
        }
        CompanionChatScreen.warning(text, trace);
    }
    /** His ready remark, taken like any remark on an event, said as it is: no model request. */
    private static void sayLine(dev.aicompanion.entity.CompanionEntity speaker, String text, int serial, boolean shortMurmurs) {
        var client = Minecraft.getInstance();
        String trace = dev.aicompanion.CompanionDiagnostics.newTrace();
        String rejection = conversation.rejection(conversation.revision(), text, true, false, false);
        if (!rejection.isEmpty()) { discarded(trace, rejection, text, false); return; }
        var delivery = CompanionConversation.decide(safe(speaker), CompanionVoiceAudio.audible(speaker), client.screen != null, client.isPaused(), shortMurmurs);
        String murmur = delivery == Delivery.DROP ? null : CompanionConversation.fitMurmur(text, shortMurmurs);
        if (murmur == null) { discarded(trace, delivery == Delivery.DROP ? "not_heard" : "too_long", text, false); return; }
        CompanionChatScreen.instantLine(murmur, trace, delivery == Delivery.VOICE);
        // A line the server counts as said only from here (a building first seen).
        var server = client.getSingleplayerServer();
        if (server == null) return;
        var dimension = speaker.level().dimension();
        UUID id = speaker.getUUID();
        server.execute(() -> {
            var level = server.getLevel(dimension);
            if (level != null && level.getEntity(id) instanceof dev.aicompanion.entity.CompanionEntity there)
                dev.aicompanion.entity.CompanionBuildingSight.heard(there, serial);
        });
    }
    /** A dropped urgent remark waits for its one retry; an ordinary one is simply lost. */
    private static void discarded(String trace, String reason, String text, boolean urgent) {
        dev.aicompanion.CompanionDiagnostics.event(trace, "ambient_discarded", "reason", reason, "text", text);
        if (urgent) conversation.retryUrgent(now());
    }
}
