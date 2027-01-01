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
import java.util.List;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionChatLogTests {
    private static final String PRIVATE_PHRASE = "секретное личное сообщение 47";

    @GameTest(template = "empty")
    public static void theChatJournalKeepsOnlyMetadataOfTheWords(GameTestHelper h) throws IOException {
        CompanionDiagnostics.configure(true);
        String trace = CompanionDiagnostics.newTrace();
        CompanionChatLog.playerMessage(trace, "text", PRIVATE_PHRASE);
        CompanionChatLog.playerMessage(trace, "voice_transcript", PRIVATE_PHRASE);
        CompanionChatLog.companionReply(trace, "model", PRIVATE_PHRASE);
        CompanionDiagnostics.flush();
        List<String> rows = journalRows(trace);
        h.assertTrue(rows.size() == 3, "The chat rows are not in the journal: " + rows.size());
        for (String row : rows) {
            var event = JsonParser.parseString(row).getAsJsonObject();
            h.assertTrue(!row.contains(PRIVATE_PHRASE), "The journal holds the words themselves: " + row);
            h.assertTrue(event.has("textLength") && event.get("textLength").getAsInt() == PRIVATE_PHRASE.length(),
                    "The row does not carry the metadata length: " + row);
            h.assertTrue(event.has("source"), "The row lost its source: " + row);
            h.assertTrue(!event.has("text"), "The row still has a raw text field: " + row);
        }
        h.succeed();
    }

    private static List<String> journalRows(String trace) throws IOException {
        var latest = FMLPaths.GAMEDIR.get().resolve("logs").resolve(AICompanionMod.MOD_ID).resolve("companion-latest.jsonl");
        return Files.readAllLines(latest, StandardCharsets.UTF_8).stream().filter(line -> line.contains("\"trace\":\"" + trace + "\"")).toList();
    }
}
