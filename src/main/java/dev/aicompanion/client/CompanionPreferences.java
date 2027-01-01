package dev.aicompanion.client;

import net.minecraft.client.Minecraft;

public final class CompanionPreferences {
    private CompanionPreferences() { }
    /** Same integrated-server bridge as preferences/actions, no extra network/model request. */
    static void speechExpression(String text) {
        var client = Minecraft.getInstance(); var server = client.getSingleplayerServer();
        var speaker = CompanionVoiceAudio.speaker();
        if (server == null || client.player == null || speaker == null) return;
        var playerId = client.player.getUUID(); var speakerId = speaker.getUUID();
        var dimension = speaker.level().dimension();
        server.execute(() -> {
            var level = server.getLevel(dimension);
            if (level != null && level.getEntity(speakerId) instanceof dev.aicompanion.entity.CompanionEntity companion
                    && playerId.equals(companion.getOwnerId())) companion.reactToSpeech(text);
        });
    }

    public static void sync() {
        Minecraft client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null) { CompanionMarkerView.clear(); return; }
        new PreferenceSync(client, server, PreferencesSnapshot.capture()).sync();
    }
}
