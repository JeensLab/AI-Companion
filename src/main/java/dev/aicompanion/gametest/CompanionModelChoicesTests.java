package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionModelChoices;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The «Выбрать» list next to «Модель»: what of OpenRouter's catalogue reaches the player, read from a saved reply, no network. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionModelChoicesTests {
    private static String model(String id, long created, String prompt, String completion, String params) {
        return "{\"id\":\"" + id + "\",\"name\":\"" + id + "\",\"created\":" + created + ",\"context_length\":131072,"
                + "\"pricing\":{\"prompt\":\"" + prompt + "\",\"completion\":\"" + completion + "\"},"
                + "\"supported_parameters\":[" + params + "]}";
    }

    @GameTest(template = "empty")
    public static void theLiveListKeepsCheapToolModelsNewestFirst(GameTestHelper h) {
        String tools = "\"temperature\",\"tools\",\"tool_choice\"";
        String json = "{\"data\":[" + String.join(",",
                model("old/cheap", 100, "0.0000001", "0.0000002", tools),
                model("new/cheap", 300, "0.0000001", "0.0000002", tools),
                model("mid/cheap", 200, "0.0000002", "0.0000005", tools),
                model("no/tools", 400, "0.0000001", "0.0000001", "\"temperature\""),
                model("dear/output", 500, "0.0000001", "0.00002", tools),
                model("dear/input", 500, "0.000003", "0.0000001", tools),
                model("free/one:free", 600, "0", "0", tools),
                model("batch/one:batch", 600, "0.0000001", "0.0000001", tools),
                model("~alias/latest", 600, "0.0000001", "0.0000001", tools),
                model("openrouter/auto", 600, "-1", "-1", tools),
                model("nan/price", 600, "NaN", "0.0000001", tools),
                model("new/cheap", 300, "0.0000001", "0.0000002", tools),
                model("bad§cid/x", 600, "0.0000001", "0.0000001", tools),
                model(CompanionModelChoices.VERIFIED.get(0).id(), 700, "0.0000001", "0.0000001", tools),
                "{\"id\":\"broken/entry\",\"created\":800,\"supported_parameters\":[\"tools\"]}",
                "\"not an object\"") + "]}";
        List<CompanionModelChoices.Choice> live = CompanionModelChoices.live(json);
        List<String> ids = live.stream().map(CompanionModelChoices.Choice::id).toList();
        h.assertTrue(ids.equals(List.of("new/cheap", "mid/cheap", "old/cheap")),
                "Wanted the cheap tool models newest first, without free, batch, aliases, the router, dear ones or the verified one: " + ids);
        h.assertTrue(live.get(1).note().equals("не проверено, $0.20 / $0.50 за 1M"), "A live model is not marked unverified with its price per million tokens: " + live.get(1).note());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theLiveListIsCappedAndABrokenReplyGivesNoLiveModels(GameTestHelper h) {
        StringBuilder json = new StringBuilder("{\"data\":[");
        for (int i = 0; i < 30; i++) json.append(i == 0 ? "" : ",").append(model("m/" + i, i, "0.0000001", "0.0000001", "\"tools\""));
        List<CompanionModelChoices.Choice> live = CompanionModelChoices.live(json.append("]}").toString());
        h.assertTrue(live.size() == CompanionModelChoices.LIVE_LIMIT && live.get(0).id().equals("m/29"),
                "The live list is not the newest " + CompanionModelChoices.LIVE_LIMIT + ": " + live.size());
        for (String broken : new String[]{"", "not json", "[]", "{\"data\":{}}", "{\"error\":{\"code\":502}}"}) {
            h.assertTrue(CompanionModelChoices.live(broken).isEmpty(), "A broken reply produced models: " + broken);
        }
        h.assertTrue(!CompanionModelChoices.VERIFIED.isEmpty() && CompanionModelChoices.VERIFIED.stream()
                        .allMatch(c -> c.id().contains("/") && c.note().startsWith("проверено")),
                "The verified models must be OpenRouter IDs marked «проверено»");
        h.succeed();
    }
}
