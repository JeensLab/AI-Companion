package dev.aicompanion.client;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionChatLogTests {
    private static final String TYPED_PHRASE = "секретное личное сообщение 47";
    private static final String SPOKEN_PHRASE = "секретное личное донесение 47";
    private static final String REPLY = "Хорошо, иду.";

    @GameTest(template = "empty")
    public static void theChatJournalKeepsTheWordsAndSourceOfTheConversation(GameTestHelper h) throws IOException {
        h.assertTrue(TYPED_PHRASE.length() == SPOKEN_PHRASE.length() && !TYPED_PHRASE.equals(SPOKEN_PHRASE),
                "The test phrases must differ at the same length");
        CompanionDiagnostics.configure(true);
        String trace = CompanionDiagnostics.newTrace();
        CompanionChatLog.playerMessage(trace, "text", TYPED_PHRASE);
        CompanionChatLog.playerMessage(trace, "voice_transcript", SPOKEN_PHRASE);
        CompanionChatLog.companionReply(trace, "model", REPLY);
        CompanionDiagnostics.flush();
        List<String> rows = journalRows(trace);
        h.assertTrue(rows.size() == 3, "The chat rows are not in the journal: " + rows.size());
        Map<String, String> texts = new HashMap<>();
        for (String row : rows) {
            var event = JsonParser.parseString(row).getAsJsonObject();
            h.assertTrue(event.has("source") && event.has("text"), "The row lost its source or text: " + row);
            h.assertTrue(event.get("text").isJsonPrimitive() && !event.get("text").getAsString().isEmpty(),
                    "The row has no words to read in a complaint: " + row);
            texts.put(event.get("event").getAsString() + "|" + event.get("source").getAsString(), event.get("text").getAsString());
        }
        h.assertTrue(TYPED_PHRASE.equals(texts.get("player_message|text")), "The typed phrase was lost: " + texts);
        h.assertTrue(SPOKEN_PHRASE.equals(texts.get("player_message|voice_transcript")), "The recognised speech was lost: " + texts);
        h.assertTrue(REPLY.equals(texts.get("companion_reply|model")), "The reply was lost: " + texts);
        h.assertTrue(!texts.get("player_message|text").equals(texts.get("player_message|voice_transcript")),
                "Two different phrases of one length became the same journal text: " + texts);
        h.succeed();
    }

    private static List<String> journalRows(String trace) throws IOException {
        var latest = FMLPaths.GAMEDIR.get().resolve("logs").resolve(AICompanionMod.MOD_ID).resolve("companion-latest.jsonl");
        return Files.readAllLines(latest, StandardCharsets.UTF_8).stream().filter(line -> line.contains("\"trace\":\"" + trace + "\"")).toList();
    }
}
