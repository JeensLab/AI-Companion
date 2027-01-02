package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionChatListener;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** The normal-chat listener's decision: only the local player's own line, and only with the switch on. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionChatListenerTests {
    private static final UUID LOCAL = new UUID(1, 1);
    private static final UUID OTHER = new UUID(2, 2);

    @GameTest(template = "empty")
    public static void onlyTheLocalPlayersLineReachesTheCompanion(GameTestHelper h) {
        h.assertTrue("Олег, принеси воды".equals(forwarded(true, LOCAL, "Олег, принеси воды", "<Аня> Олег, принеси воды", "Аня", true)),
                "The local player's own line is not forwarded");
        h.assertTrue(forwarded(true, OTHER, "Олег, принеси воды", "<Боб> Олег, принеси воды", "Боб", true) == null,
                "Another player's line is forwarded");
        h.assertTrue(forwarded(false, LOCAL, "Олег, принеси воды", "<Аня> Олег, принеси воды", "Аня", true) == null,
                "A non-player chat event is forwarded");
        h.assertTrue(forwarded(true, LOCAL, "Олег, принеси воды", "<Аня> Олег, принеси воды", "Аня", false) == null,
                "With «Слушать обычный чат» off the line is still forwarded");
        h.assertTrue(forwarded(true, LOCAL, "принеси воды", "<Аня> принеси воды", "Аня", true) == null,
                "A line without the companion's name is forwarded");
        h.assertTrue(forwarded(true, null, "Олег, принеси воды", "<Аня> Олег, принеси воды", "Аня", true) == null,
                "A line without a sender is forwarded");
        h.succeed();
    }

    /** The signed text is what the player typed; without it the decorated line is used with its prefix cut. */
    @GameTest(template = "empty")
    public static void signedTextWinsOverTheDecoratedLine(GameTestHelper h) {
        h.assertTrue("Олег, принеси воды".equals(forwarded(true, LOCAL, "Олег, принеси воды", "<Аня> Олег, принеси воды!", "Аня", true)),
                "The signed content is not the forwarded words");
        h.assertTrue("Олег, принеси воды".equals(forwarded(true, LOCAL, null, "<Аня> Олег, принеси воды", "Аня", true)),
                "The decorated line is not read without signed content");
        h.assertTrue("Олег, принеси воды".equals(forwarded(true, LOCAL, "  ", "<Аня> Олег, принеси воды", "Аня", true)),
                "A blank signed content is not replaced by the decorated line");
        h.assertTrue("Олег, приве́т".equals(forwarded(true, LOCAL, "Олег, приве́т", null, "Аня", true)),
                "Signed content is lost when the decorated line is absent");
        h.succeed();
    }

    private static String forwarded(boolean playerChat, UUID sender, String signed, String decorated, String senderName, boolean listen) {
        return CompanionChatListener.forwarded(playerChat, sender, LOCAL, signed, decorated, senderName, "Олег", listen);
    }
}
