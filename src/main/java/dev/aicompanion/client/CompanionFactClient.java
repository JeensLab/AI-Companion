package dev.aicompanion.client;

import dev.aicompanion.CompanionFacts;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionCampfire;
import dev.aicompanion.entity.CompanionEntity;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;

/** A fact of his own in a quiet moment: rarer than murmurs, under «Олег заговаривает сам» and the facts switch, within earshot only. */
final class CompanionFactClient {
    /** Game time of the next one, 0 before the first. Game time is shared by the dimensions: only leaving the game resets it. */
    private static long next;
    /** So long after the last blow he only talks of the fight, in ticks. */
    private static final int CALM = 20 * 20;

    static void reset() { next = 0; }

    /** {@code quiet}: the conversation's own conditions for a remark of his. */
    static boolean tell(CompanionEntity speaker, BooleanSupplier quiet) {
        var client = Minecraft.getInstance();
        long now = client.level.getGameTime();
        if (next == 0) {
            next = now + gap();
            return false;
        }
        // A lull between two monsters is no quiet moment (game 30.12: a fact about boats between the creeper and the skeleton).
        if (speaker.fighting()) next = Math.max(next, now + CALM);
        if (now % 20 != 0 || now < next || !OpenRouterConfig.FACTS.get() || !CompanionVoiceAudio.audible(speaker)
                || speaker.isGatheringTask() || speaker.isVisiblyBusy() || speaker.fighting()
                || speaker.campfirePose() == CompanionCampfire.PLAYING
                || !client.level.getEntitiesOfClass(net.minecraft.world.entity.boss.enderdragon.EnderDragon.class,
                        client.player.getBoundingBox().inflate(160)).isEmpty()
                || !quiet.getAsBoolean()) return false;
        next = now + gap();
        String fact = CompanionFactCommands.TOLD.poll(System.currentTimeMillis(), CompanionFactCommands.around(client.player),
                OpenRouterConfig.SHORT_MURMURS.get(), ThreadLocalRandom.current());
        if (fact == null) return false;
        CompanionChatScreen.instantLine(fact, dev.aicompanion.CompanionDiagnostics.newTrace(), true);
        return true;
    }

    private static long gap() { return CompanionFacts.gap(OpenRouterConfig.MURMUR_INTERVAL_PERCENT.get(), ThreadLocalRandom.current().nextInt()); }

    private CompanionFactClient() { }
}
