package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionChatAddress;
import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.OpenRouterConfig;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;

import java.util.UUID;

/**
 * Idea KRPEW (#105): the normal Minecraft chat. A message the local player writes that addresses the companion by his
 * configured name goes into his own chat as the player's line and is handled by the same pipeline a line typed there
 * takes; a message without the name never reaches him, and with «Слушать обычный чат» off nothing is forwarded.
 * <p>
 * Only the local player's own messages count: every client has its own companion conversation, so another player's
 * «Олег» would otherwise be sent to the model by each client in the world.
 */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID, value = Dist.CLIENT)
public final class CompanionChatListener {
    private CompanionChatListener() { }

    @SubscribeEvent
    public static void received(ClientChatReceivedEvent event) {
        if (!(event instanceof ClientChatReceivedEvent.Player chat)) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        // The event's message is the chat line decorated by the chat type («<Player123> Олег, принеси воды»); the
        // signed content is what the player typed, so a work order at the start stays a local command, not the model's.
        var message = chat.getPlayerChatMessage();
        String text = forwarded(true, chat.getSender(), minecraft.player.getUUID(),
                message == null ? null : message.signedContent(), chat.getMessage().getString(),
                minecraft.player.getGameProfile().getName(), CompanionIdentity.cleanName(OpenRouterConfig.COMPANION_NAME.get()),
                OpenRouterConfig.LISTEN_NORMAL_CHAT.get());
        if (text != null) CompanionChatScreen.fromNormalChat(text);
    }

    /**
     * The words to forward from a chat event, or null when it is not a player line of the local player or does not
     * address the companion. Pure, so the sender filter and the switch are checked without a client.
     */
    public static String forwarded(boolean playerChat, UUID sender, UUID localPlayer, String signedContent, String decorated,
                                   String senderName, String companionName, boolean listen) {
        if (!playerChat || localPlayer == null || !localPlayer.equals(sender)) return null;
        String text = CompanionChatAddress.ownWords(signedContent, decorated, senderName);
        return CompanionChatAddress.shouldForward(text, companionName, listen) ? text : null;
    }
}
