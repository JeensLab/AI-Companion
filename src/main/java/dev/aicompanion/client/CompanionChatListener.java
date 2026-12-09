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
        if (minecraft.player == null || !chat.getSender().equals(minecraft.player.getUUID())) return;
        // The event's message is the chat line decorated by the chat type («<Player123> Олег, принеси воды»); the
        // signed content is what the player typed, so a work order at the start stays a local command, not the model's.
        var message = chat.getPlayerChatMessage();
        String text = CompanionChatAddress.ownWords(message == null ? null : message.signedContent(),
                chat.getMessage().getString(), minecraft.player.getGameProfile().getName());
        String name = CompanionIdentity.cleanName(OpenRouterConfig.COMPANION_NAME.get());
        if (!CompanionChatAddress.shouldForward(text, name, OpenRouterConfig.LISTEN_NORMAL_CHAT.get())) return;
        CompanionChatScreen.fromNormalChat(text);
    }
}
