package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionDreamRoute;
import dev.aicompanion.dream.Dreams;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** «Мечты Олега»: the real switch from the config, the local answer without a model and the stale-client guard. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDreamRouteTests {
    @GameTest(template = "empty", batch = "dream_settings")
    public static void dreamsSwitchKeepsTheJournalAndAnswersWithoutAModel(GameTestHelper h) {
        boolean loaded = OpenRouterConfig.SPEC.isLoaded();
        if (!loaded) ConfigTracker.acceptSyncedConfig(ModConfigs.getModConfigs(AICompanionMod.MOD_ID).getFirst(), new byte[0]);
        try {
            OpenRouterConfig.DREAMS.set(false);
            var player = h.makeMockServerPlayerInLevel();
            CompanionDreamRoute.configure(player, OpenRouterConfig.DREAMS.get(), OpenRouterConfig.DREAM_INTERVAL.get());
            h.assertTrue(!Dreams.enabled(player), "The off switch still left dreams on");
            String off = CompanionDreamRoute.answer(player, Dreams.QUESTION, OpenRouterConfig.DREAMS.get());
            h.assertTrue(off.contains("выключены"), "The off switch answered with " + off);

            OpenRouterConfig.DREAMS.set(true);
            CompanionDreamRoute.configure(player, OpenRouterConfig.DREAMS.get(), OpenRouterConfig.DREAM_INTERVAL.get());
            h.assertTrue(Dreams.enabled(player), "The on switch did not enable dreams");
            var journal = Dreams.read(player);
            h.assertTrue(journal.active() != null, "Turning dreams on left no active dream");
            h.assertTrue(journal.active().equals(Dreams.read(player).active()), "The journal changed on re-enabling");
            String on = CompanionDreamRoute.answer(player, Dreams.QUESTION, OpenRouterConfig.DREAMS.get());
            h.assertTrue(!on.isBlank() && !on.equals(off), "The on answer is " + on);
            String help = CompanionDreamRoute.answer(player, Dreams.QUESTION + " help", OpenRouterConfig.DREAMS.get());
            h.assertTrue(!help.isBlank() && !help.equals(on), "The help answer repeats the question answer: " + help);

            OpenRouterConfig.DREAMS.set(false);
            CompanionDreamRoute.configure(player, OpenRouterConfig.DREAMS.get(), OpenRouterConfig.DREAM_INTERVAL.get());
            h.assertTrue(journal.active() == Dreams.read(player).active() && !Dreams.read(player).received().isEmpty() == !journal.received().isEmpty(),
                    "Turning dreams off erased the journal");
            h.assertTrue(Dreams.read(player).active() != null, "The active dream was lost when dreams were turned off");
        } finally {
            OpenRouterConfig.DREAMS.set(true);
            if (!loaded) OpenRouterConfig.SPEC.acceptConfig(null);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theRouteHandlesOnlyDreamQuestionsAndGuardsAStaleClient(GameTestHelper h) {
        h.assertTrue(CompanionDreamRoute.handles(Dreams.QUESTION) && CompanionDreamRoute.handles(Dreams.QUESTION + " help"),
                "A dream question is not routed locally");
        h.assertTrue(!CompanionDreamRoute.handles(null) && !CompanionDreamRoute.handles("companion dreams extra")
                        && !CompanionDreamRoute.handles("companion memory show"),
                "Another command is taken for a dream question");
        Object server = new Object(), player = new Object(), other = new Object();
        h.assertTrue(!CompanionDreamRoute.available(null, player) && !CompanionDreamRoute.available(server, null),
                "A dream answer is expected without the local world");
        h.assertTrue(CompanionDreamRoute.available(server, player), "The local world is not accepted");
        h.assertTrue(CompanionDreamRoute.current(player, player, server, server), "The same session is refused");
        h.assertTrue(!CompanionDreamRoute.current(player, other, server, server), "Another player's reply is still delivered");
        h.assertTrue(!CompanionDreamRoute.current(player, player, server, other), "A reply from a former server is still delivered");
        h.assertTrue(!CompanionDreamRoute.current(player, null, server, server), "A reply after the player left is still delivered");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theLocalDreamAnswerRecordsTheExchangeAndVoicesIt(GameTestHelper h) {
        List<String> steps = new ArrayList<>();
        CompanionDreamRoute.deliver("как там твоя мечта", "Хочу построить библиотеку.", "trace-1", new CompanionDreamRoute.ReplySink() {
            @Override public void recordExchange(String text, String line) { steps.add("record:" + text + ":" + line); }
            @Override public void reply(String line, String trace, String kind) { steps.add("reply:" + kind + ":" + trace + ":" + line); }
        });
        h.assertTrue(steps.equals(List.of("record:как там твоя мечта:Хочу построить библиотеку.",
                        "reply:local_dream:trace-1:Хочу построить библиотеку.")),
                "The local dream answer order changed: " + steps);
        h.succeed();
    }
}
