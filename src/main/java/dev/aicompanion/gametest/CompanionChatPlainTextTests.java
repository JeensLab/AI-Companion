package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionChatAddress;
import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionLocalCommands;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.ChatTypeDecoration;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Idea KRPEW (#105): the line the listener reads is the player's own words, not the chat decoration «&lt;Player&gt; …»
 * the client's chat event carries (judge finding P2 of PR #344). A work order that stands at the start of the line
 * must reach the same local route a line typed in his own chat takes, and a line without his name must stay silent.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionChatPlainTextTests {
    /** The vanilla «chat.type.text» decoration: «&lt;%s&gt; %s», the very line NeoForge puts into the event. */
    private static String decorate(String sender, String text) {
        ChatType chat = new ChatType(ChatTypeDecoration.withSender("chat.type.text"),
                ChatTypeDecoration.withSender("chat.type.text.narrate"));
        ChatType.Bound bound = new ChatType.Bound(Holder.direct(chat), Component.literal(sender), java.util.Optional.empty());
        return bound.decorate(Component.literal(text)).getString();
    }

    /** The event's decorated line is cut to the words the player typed, and the signed content is what is read. */
    @GameTest(template = "empty")
    public static void thePlayersOwnWordsComeWithoutTheSenderPrefix(GameTestHelper h) {
        String decorated = decorate("Player123", "Олег, принеси воды");
        h.assertTrue("<Player123> Олег, принеси воды".equals(decorated), "The chat decoration changed: «" + decorated + "»");
        // A real message carries the typed text in its signed content; that is what the listener must forward.
        PlayerChatMessage message = PlayerChatMessage.unsigned(UUID.fromString("00000000-0000-0000-0000-000000000123"), "Олег, принеси воды");
        String own = CompanionChatAddress.ownWords(message.signedContent(), decorated, "Player123");
        h.assertTrue("Олег, принеси воды".equals(own), "The decorated line was not cut to the player's words: «" + own + "»");
        // The signed content wins over a line a server rewrote for the display.
        h.assertTrue("Олег, принеси воды".equals(CompanionChatAddress.ownWords("Олег, принеси воды", "<Player123> [Ранг] Олег, принеси воды", "Player123")),
                "The displayed rewrite was taken instead of the player's words");
        // The fallback without signed content still cuts the sender's prefix, and a nickname holding his name is no address.
        h.assertTrue("Олег, принеси воды".equals(CompanionChatAddress.ownWords(null, decorated, "Player123")),
                "The fallback did not cut the sender prefix");
        h.assertTrue("привет".equals(CompanionChatAddress.ownWords(null, "<Олег_228> привет", "Олег_228")),
                "The fallback did not cut a nickname prefix");
        h.assertTrue(!CompanionChatAddress.addresses(CompanionChatAddress.ownWords(null, "<Олег_228> привет", "Олег_228"), "Олег"),
                "A nickname prefix was read as an address");
        h.succeed();
    }

    /** A work order addressed in the normal chat is the same local command a line typed in his own chat gives. */
    @GameTest(template = "empty")
    public static void aWorkOrderAddressedInTheNormalChatStaysLocal(GameTestHelper h) {
        String name = CompanionIdentity.cleanName(OpenRouterConfig.COMPANION_NAME.getDefault());
        List<String> markers = List.of("колодец");
        // «принеси воды», «построй дом», «иди к колодцу»: the ^-anchored orders the decoration used to push to the model.
        for (String said : new String[]{"Олег, принеси воды", "Олег, построй дом", "Олег, иди к колодцу"}) {
            String decorated = decorate("Player123", said);
            String own = CompanionChatAddress.ownWords(null, decorated, "Player123");
            String typed = CompanionLocalCommands.route(said, name, markers, true);
            String fromChat = CompanionLocalCommands.route(own, name, markers, true);
            h.assertTrue(typed != null, "«" + said + "» is not a local command at all: " + typed);
            h.assertTrue(typed.equals(fromChat), "The normal chat «" + decorated + "» gave " + fromChat + ", his own chat gave " + typed);
            h.assertTrue(CompanionChatAddress.shouldForward(own, name, true), "The line «" + decorated + "» is not forwarded");
        }
        h.assertTrue("companion work obtain_item 1 minecraft:water_bucket give".equals(CompanionLocalCommands.route("принеси воды", name)),
                "«принеси воды» is no longer the water order");
        h.assertTrue(CompanionLocalCommands.route("построй дом", name).startsWith("companion work build_house"),
                "«построй дом» is no longer the house order");
        h.succeed();
    }

    /** A line without his name is never forwarded, so a plain talk line stays away from him and from the model. */
    @GameTest(template = "empty")
    public static void aLineWithoutTheNameNeverReachesHim(GameTestHelper h) {
        String name = CompanionIdentity.cleanName(OpenRouterConfig.COMPANION_NAME.getDefault());
        String decorated = decorate("Player123", "просто болтаю");
        String own = CompanionChatAddress.ownWords(null, decorated, "Player123");
        h.assertTrue("просто болтаю".equals(own), "The plain line was changed: «" + own + "»");
        h.assertTrue(!CompanionChatAddress.addresses(own, name), "A line without his name was heard");
        h.assertTrue(!CompanionChatAddress.shouldForward(own, name, true), "A line without his name was forwarded");
        // With the switch off even an address stays his own chat's business.
        h.assertTrue(!CompanionChatAddress.shouldForward(CompanionChatAddress.ownWords(null, decorate("Player123", "Олег, привет"), "Player123"), name, false),
                "A disabled switch forwarded an address");
        h.succeed();
    }
}
