package dev.aicompanion.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionMemoryFlow;
import dev.aicompanion.client.CompanionPlanGenerations;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.OpenAiResponses;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.OpenRouterRetry;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Review 22.10, К3/В10. The game log had single model answers of 64, 69 and 131 seconds despite a «60 s timeout», which only
 * covers the response headers; a body that never ends would hold the request queue for ever («перестал отвечать»).
 * And every request carried up to a dozen old world snapshots in its history. No network is used here.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionModelLinkTests {
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aHangingAnswerEndsWithAPlainMessage(GameTestHelper h) {
        CompletableFuture<String> never = new CompletableFuture<>();
        var bounded = OpenRouterRetry.bounded(never, Duration.ofMillis(20), "Модель не ответила вовремя.");
        var quick = OpenRouterRetry.bounded(CompletableFuture.completedFuture("ответ"), Duration.ofMillis(20), "x");
        h.succeedWhen(() -> {
            h.assertTrue(bounded.isCompletedExceptionally() && never.isCancelled(), "A hanging answer was not ended");
            try { bounded.join(); } catch (Exception error) {
                h.assertTrue(error.getCause() instanceof TimeoutException && "Модель не ответила вовремя.".equals(error.getCause().getMessage()), "Wrong failure: " + error);
            }
            h.assertTrue("ответ".equals(quick.join()), "A quick answer was changed");
        });
    }

    @GameTest(template = "empty")
    public static void onlyTheCurrentMessageCarriesTheWorld(GameTestHelper h) {
        JsonObject system = message("system", "правила"), old = message("user", "добудь камень"), reply = message("assistant", "Ага."),
                current = message("user", "а теперь железо");
        var sent = OpenRouterClient.withContext(List.of(system, old, reply, current), current, "\n\n[Контекст мира: снимок]");
        h.assertTrue(sent.get(1).getAsJsonObject().get("content").getAsString().equals("добудь камень"), "An old message carries a snapshot");
        h.assertTrue(sent.get(3).getAsJsonObject().get("content").getAsString().endsWith("[Контекст мира: снимок]"), "The current message lost the world");
        h.assertTrue(current.get("content").getAsString().equals("а теперь железо"), "The stored history was changed");
        h.succeed();
    }

    /** Issue #2: any OpenAI-compatible server instead of OpenRouter, the address completed as OpenAI clients do; a local one needs no key. */
    @GameTest(template = "empty")
    public static void anyCompatibleServerTakesTheModelRequests(GameTestHelper h) {
        var openRouter = OpenRouterClient.endpoint("");
        var ollama = OpenRouterClient.endpoint(" http://localhost:11434/v1/ ");
        h.assertTrue(openRouter.toString().equals("https://openrouter.ai/api/v1/chat/completions"), "Empty is not OpenRouter: " + openRouter);
        h.assertTrue(ollama.toString().equals("http://localhost:11434/v1/chat/completions"), "Base address not completed: " + ollama);
        h.assertTrue(OpenRouterClient.endpoint("http://127.0.0.1:1234/v1/chat/completions").toString()
                .equals("http://127.0.0.1:1234/v1/chat/completions"), "A full address was changed");
        h.assertTrue(OpenRouterClient.keyRequired(openRouter) && !OpenRouterClient.keyRequired(ollama), "Key required for the wrong server");
        h.assertTrue(OpenRouterClient.service(openRouter).equals("OpenRouter") && OpenRouterClient.service(ollama).equals("localhost:11434"),
                "Errors name the wrong server");
        h.assertTrue(OpenRouterClient.keyRequired(OpenRouterClient.endpoint("https://OpenRouter.ai/api/v1"))
                && OpenRouterClient.endpoint("HTTP://localhost:11434/v1").getHost().equals("localhost"), "The address case matters");
        // The key goes to OpenRouter, any https server and this computer; never over plain http across a network.
        h.assertTrue(OpenRouterClient.sendsKey(openRouter, "sk-or-v1-test") && OpenRouterClient.sendsKey(ollama, "gsk_test")
                && OpenRouterClient.sendsKey(OpenRouterClient.endpoint("https://api.groq.com/openai/v1"), "gsk_test")
                && !OpenRouterClient.sendsKey(OpenRouterClient.endpoint("http://192.168.1.20:11434/v1"), "gsk_test"), "The key goes to the wrong servers");
        h.assertTrue(OpenRouterClient.service(OpenRouterClient.endpoint("http://user:secret@localhost:11434/v1")).equals("localhost:11434"),
                "Credentials from the address reach errors and logs");
        try {
            OpenRouterClient.endpoint("localhost:11434");
            h.fail("An address without http:// was taken");
        } catch (IllegalStateException expected) {
            h.assertTrue(expected.getMessage().startsWith("Адрес сервера модели"), "Unclear message: " + expected.getMessage());
        }
        h.succeed();
    }

    /** Review of PR #7: «127.example.com» is not this computer, and an OpenRouter key left in the settings goes to OpenRouter only. */
    @GameTest(template = "empty")
    public static void keyStaysWithItsServer(GameTestHelper h) {
        Object[][] cases = {
                {"http://127.example.com/v1", "gsk_test", false},
                {"http://127.0.0.1:8317/v1", "gsk_test", true},
                {"http://127.1.2.3:11434/v1", "gsk_test", true},
                {"http://[::1]:11434/v1", "gsk_test", true},
                {"https://api.groq.com/openai/v1", "gsk_test", true},
                {"https://api.groq.com/openai/v1", "sk-or-v1-test", false},
                {"http://localhost:11434/v1", "sk-or-v1-test", false},
                {"", "sk-or-v1-test", true},
                {"https://OpenRouter.ai/api/v1", "sk-or-v1-test", true},
                {"http://openrouter.ai/api/v1", "sk-or-v1-test", false},
                {"https://openrouter.ai@evil.example/v1", "sk-or-v1-test", false},
                {"https://api.groq.com/openai/v1", "Bearer sk-or-v1-test", false},
                {"https://api.groq.com/openai/v1", "SK-OR-V1-TEST", false},
        };
        List<String> wrong = new ArrayList<>();
        for (Object[] c : cases)
            if (OpenRouterClient.sendsKey(OpenRouterClient.endpoint((String) c[0]), (String) c[1]) != (boolean) c[2]) wrong.add(c[0] + " + " + c[1]);
        h.assertTrue(wrong.isEmpty(), "The key goes to the wrong servers: " + wrong);
        // A held-back key is explained, or a 401 from a server that wanted it says nothing to the player.
        String forgotten = OpenRouterClient.withheldKeyNote(OpenRouterClient.endpoint("https://api.groq.com/openai/v1"), "sk-or-v1-test");
        String network = OpenRouterClient.withheldKeyNote(OpenRouterClient.endpoint("http://192.168.1.20:1234/v1"), "lm-key");
        h.assertTrue(forgotten.startsWith("Ключ OpenRouter") && network.contains("https")
                && OpenRouterClient.withheldKeyNote(OpenRouterClient.endpoint("https://api.groq.com/openai/v1"), "gsk_test").isEmpty()
                && OpenRouterClient.withheldKeyNote(OpenRouterClient.endpoint(""), "").isEmpty(),
                "Withheld key not explained: «" + forgotten + "» / «" + network + "»");
        h.succeed();
    }

    /** The model field defaults to an OpenRouter model: with an own server its «model not found» must say what to change. */
    @GameTest(template = "empty")
    public static void ownServerWithTheOpenRouterModelSaysWhatToChange(GameTestHelper h) {
        var ollama = OpenRouterClient.endpoint("http://localhost:11434/v1");
        h.assertTrue(OpenRouterClient.modelNote(ollama, "openrouter/auto").contains("«Модель»")
                && !OpenRouterClient.modelNote(ollama, " ").isEmpty() && !OpenRouterClient.modelNote(ollama, "OpenRouter/free").isEmpty(),
                "The OpenRouter model for an own server is not explained");
        h.assertTrue(OpenRouterClient.modelNote(ollama, "llama3.1:8b").isEmpty()
                && OpenRouterClient.modelNote(OpenRouterClient.endpoint(""), "openrouter/auto").isEmpty(), "A fitting model is questioned");
        h.succeed();
    }

    /**
     * In game 29.10: «Как думаешь, что лучше построить первым делом — дом или шахту?» made a plan obligatory («строить» in «построить»
     * and «дом»); the model answered in words and the player got «не передала команды» instead. A question gets the words, an order still needs a plan.
     */
    @GameTest(template = "empty")
    public static void aQuestionGetsTheWordsAnOrderStillNeedsAPlan(GameTestHelper h) {
        var words = new CompanionReply("Я бы сначала дерево, без него ни дома, ни кирки.", List.of());
        for (String question : new String[]{"Как думаешь, что лучше построить первым делом — дом или шахту?", "Как построить дом?",
                "Можно скрафтить алмазную кирку?", "Ты умеешь строить дом?", "Стоит ли строить дом из камня?"})
            h.assertTrue(!OpenRouterClient.wordsRefused(question, true, words), "A question lost its answer: " + question);
        for (String order : new String[]{"построй дом", "Олег, скрафти мне меч.", "Добудь железа!", "Можешь построить дом?", "Сможешь добыть железо?", "Пожалуйста, сделай кирку?"})
            h.assertTrue(OpenRouterClient.wordsRefused(order, true, words), "An order was answered without a plan: " + order);
        var plan = new CompanionReply("Строю.", List.of(new PlannedAction("build_house", 0, 1, "")));
        h.assertTrue(!OpenRouterClient.wordsRefused("построй дом", true, plan) && !OpenRouterClient.wordsRefused("привет", false, words),
                "A plan or a chat was refused");
        h.succeed();
    }

    /**
     * In game 30.11: «давай скрафтим кирку» was answered that he has one and there is no stone, and the player got «не передала команды» instead. The
     * prompt itself asks for such words («такого нет», «нечем») and no plan: they are heard; a promise or a deed told beside them is refused as before.
     */
    @GameTest(template = "empty")
    public static void anHonestRefusalOfAnOrderIsHeardAnEmptyPromiseIsNot(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        String[][] honest = {{"построй двухэтажный дом", "Такого дома в наборе нет, есть бревенчатый и деревенский."}, {"построй большой каменный дом", "Не умею такие, могу обычный 5×5."},
                {"давай скрафтим кирку", "Ну, кирка у меня уже деревянная есть, но для дела сгодится. Давай скрафтим каменную, раз уж камня вокруг нет — придётся сначала добыть."},
                {"сделай меч", "Нечем, железа не хватает."}, {"добудь железа", "Не вижу тут железа."}, {"построй дом", "Построю, если дашь брёвен, у меня их нет."},
                {"построй двухэтажный дом", "Такого дома нет. Построим бревенчатый?"}, {"добудь булыжник", "У меня сейчас нет кирки, давай накопаем вместе."}, {"построй дом", "Ночью не могу, завтра построю."},
                {"построй двухэтажный дом", "Такого нет. Хочешь, построю бревенчатый?"}, {"построй двухэтажный дом", "Двухэтажный не умею. Построю бревенчатый?"}};
        for (String[] pair : honest)
            if (!OpenRouterClient.requiresAction(pair[0]) || OpenRouterClient.wordsRefused(pair[0], true, new CompanionReply(pair[1], List.of()))) wrong.add("lost: " + pair[1]);
        String[][] empty = {{"построй дом", "Окей, строю."}, {"построй дом", "Строю, дверей только нет."}, {"построй дом", "Нет проблем, будет дом!"}, {"построй дом", "Дерева нет, сейчас нарублю."},
                {"поставь сундук", "Поставил сундук."}, {"поставь сундук", "Сундук стоит, любуйся."}, {"сделай кирку", "Кирку сделал, палок больше нет."},
                {"добудь булыжник", "Ага, глубинный булыжник так глубинный булыжник."}, {"построй дом", "Не знаю."},
                {"добудь булыжник", "Камня нет, щас накопаем."}, {"добудь железа", "Железа не вижу, поищу в пещере."}, {"сделай меч", "Меча нет, ща скую."}, {"сделай топор", "Топора нет, сгоняю за деревом."},
                {"сделай кирку", "Не могу отказать, держи кирку!"}, {"построй дом", "Брёвен не хватает, добуду, потом построю."},
                {"построй дом", "Дерева нет, щас метнусь."}, {"построй дом", "Дерева нет, начну с него."}};
        for (String[] pair : empty)
            if (!OpenRouterClient.requiresAction(pair[0]) || !OpenRouterClient.wordsRefused(pair[0], true, new CompanionReply(pair[1], List.of()))) wrong.add("passed: " + pair[1]);
        h.assertTrue(wrong.isEmpty(), "Words to an order: " + wrong);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aCryForHelpNeedsMoreThanAPromiseOfCover(GameTestHelper h) {
        String request = "Олег, помоги!";
        for (String promise : List.of("Держись рядом, я прикрою.", "Сейчас защищу тебя.", "Спасу, держись!"))
            h.assertTrue(OpenRouterClient.promiseWithoutPlan(request, false, new CompanionReply(promise, List.of()), "Олег"),
                    "Empty combat promise: " + promise);
        for (String answer : List.of("Я не прикрою, я далеко.", "Прикрою, когда спущусь.", "Прикрою?", "Прячься за стеной!"))
            h.assertTrue(!OpenRouterClient.promiseWithoutPlan(request, false, new CompanionReply(answer, List.of()), "Олег"), answer);
        var guard = new CompanionReply("Я прикрою.", List.of(new PlannedAction("protect", 0, 1)));
        h.assertTrue(!OpenRouterClient.promiseWithoutPlan(request, false, guard, "Олег"), "Valid guard asked twice");
        h.assertTrue(!OpenRouterClient.promiseWithoutPlan("Кто что делает в бою?", false,
                new CompanionReply("Я прикрою.", List.of()), "Олег"), "A tactical answer became an order");
        String accepted = CompanionDialogue.acknowledge(guard.actions());
        h.assertTrue(accepted.contains("если") && accepted.contains("прикрою"), "Guaranteed cover before reaching the player: " + accepted);
        for (String words : List.of("Обсудим тактику", "Не помогай мне", "Олег, не прикрывай", "Он сказал помоги"))
            h.assertTrue(!OpenRouterClient.promiseWithoutPlan(words, false, new CompanionReply("Я прикрою.", List.of()), "Олег"),
                    "Not a request for help: " + words);
        h.succeed();
    }

    /**
     * In game 30.11 and the paid run 01.12: «Забери своё железо» got «Щас схожу, заберу», «Отойди на пять блоков и жди» got «Отхожу, жду» —
     * words with no plan, so he stood still. A promise of a deed with no step asks the model once more with the plan required; talk,
     * a refusal, a condition and an answer to a question keep their words.
     */
    @GameTest(template = "empty")
    public static void aPromiseWithoutAPlanAsksTheModelAgain(GameTestHelper h) {
        String[][] promises = {{"Забери своё железо", "Щас схожу, заберу."}, {"Отойди на пять блоков и жди", "Отхожу, жду."},
                {"мне палка нужна", "Сейчас сделаю."}, {"верстак нужен", "К верстаку иду!"}, {"отойди", "Отошёл."},
                {"принеси угля", "Ща принесу, погоди."}, {"иди сюда", "Будет сделано."},
                {"Пошли в деревню", "Ладно, пойдём в деревню."}, {"Веди в деревню", "Сейчас поведу тебя в деревню."},
                {"Проводи до деревни", "Проведу, не отставай."}, {"Заходим в портал", "Захожу за тобой, братан."},
                {"Поешь, бро", "Ага, подкреплюсь, золотая морковь в сумке есть."}, {"Поешь", "Перекушу."}};
        for (String[] pair : promises)
            h.assertTrue(OpenRouterClient.promiseWithoutPlan(pair[0], false, new CompanionReply(pair[1], List.of()), "Олег"),
                    "A promise with no plan reached the player: " + pair[1]);
        String[][] words = {{"Расскажи про Незер", "Незер — огненный мир, там лава и гасты."}, {"забери железо", "Не пойду, там лава."},
                {"построй дом", "Сделаю, если дашь брёвен."}, {"что делаешь", "Рублю деревья, как ты просил."},
                {"Пойдёшь в шахту?", "Пойду, если возьмём факелы."}, {"куда ты идёшь", "Иду к тебе."},
                {"расскажи анекдот", "Крипер говорит: щас возьму и взорвусь."}, {"сделай что-нибудь", "Что сделать?"},
                {"Пошли в деревню", "Не поведу, деревни рядом нет."}, {"Веди", "Пойдём, когда рассветёт."},
                {"Поешь", "Перекушу позже."}, {"Заходим в портал", "Не зайду, тут нет портала."},
                {"Веди", "Пойдём в деревню?"}, {"Как попасть в деревню?", "Я проведу тебя по дороге."},
                {"скучно", "Хочешь, построю башню?"}, {"олег что делаешь", "Рублю дуб, потом принесу брёвна."},
                {"ты что делаешь", "Скоро дострою."}, {"а куда идёшь", "Иду к тебе."}, {"принеси железо", "Не сейчас, потом схожу."},
                {"принеси железо", "Как рассветёт — схожу."}, {"принеси железо", "Не\nпойду."}};
        for (String[] pair : words)
            h.assertTrue(!OpenRouterClient.promiseWithoutPlan(pair[0], false, new CompanionReply(pair[1], List.of()), "Олег"),
                    "Words were taken for an empty promise: " + pair[1]);
        var plan = new CompanionReply("Щас схожу, заберу.", List.of(new PlannedAction("follow_player", 0, 1, "")));
        h.assertTrue(!OpenRouterClient.promiseWithoutPlan("Забери своё железо", false, plan, "Олег"), "A promise with its plan was asked again");
        h.assertTrue(!OpenRouterClient.promiseWithoutPlan("Забери своё железо", true, new CompanionReply("Щас схожу.", List.of()), "Олег"),
                "A request that already required the plan was asked again");
        h.succeed();
    }

    /** The paid run 01.12: deepseek-v4.1-flash made the right plans by the facts in 1.1-1.8 s; openrouter/auto picked models that promised in words. */
    @GameTest(template = "empty")
    public static void theDefaultModelIsTheMeasuredOneAndAnOwnServerIsToldToChangeIt(GameTestHelper h) {
        String model = OpenRouterConfig.MODEL.getDefault();
        h.assertTrue(model.equals("deepseek/deepseek-v4.1-flash"), "The default model is " + model);
        h.assertTrue(!OpenRouterClient.modelNote(OpenRouterClient.endpoint("http://localhost:11434/v1"), model).isEmpty(),
                "An own server with the default OpenRouter model is not told to change it");
        h.assertTrue(OpenRouterClient.modelNote(OpenRouterClient.endpoint(""), model).isEmpty(), "OpenRouter questions its own default");
        h.succeed();
    }

    private static JsonObject message(String role, String content) {
        JsonObject message = new JsonObject();
        message.addProperty("role", role); message.addProperty("content", content);
        return message;
    }

    /** A canned chat completion: the finish reason, the text (null for none) and whether a tool call came with it. */
    private static JsonObject response(String finish, String content, boolean toolCall) {
        JsonObject reply = new JsonObject();
        reply.addProperty("role", "assistant");
        if (content == null) reply.add("content", com.google.gson.JsonNull.INSTANCE); else reply.addProperty("content", content);
        if (toolCall) {
            JsonArray calls = new JsonArray();
            calls.add(new JsonObject());
            reply.add("tool_calls", calls);
        }
        JsonObject choice = new JsonObject();
        choice.addProperty("finish_reason", finish);
        choice.add("message", reply);
        JsonArray choices = new JsonArray();
        choices.add(choice);
        JsonObject response = new JsonObject();
        response.add("choices", choices);
        return response;
    }

    /**
     * Measured 11.2026: with thinking on, the 12 258-token prompt spent 2263 hidden tokens and 180 s; the same prompt with
     * the template switch off answered in 4–12 s. The switch carries the owner's own value, so turning thinking on is not
     * left to a server whose template default is off. Sampling is absent until the owner sets it, then sent as typed.
     */
    @GameTest(template = "empty")
    public static void thinkingIsSentAsConfiguredAndSamplingOnlyWhenSet(GameTestHelper h) {
        JsonArray messages = new JsonArray();
        messages.add(message("system", "правила"));
        JsonObject thinkingOff = OpenRouterClient.requestBody("Dingo", messages, OpenRouterClient.answerBudget(false), false, null, null);
        h.assertTrue(thinkingOff.has("chat_template_kwargs")
                && !thinkingOff.getAsJsonObject("chat_template_kwargs").get("enable_thinking").getAsBoolean(), "Thinking is not switched off by default");
        JsonObject thinkingOn = OpenRouterClient.requestBody("Dingo", messages, OpenRouterClient.answerBudget(true), true, null, null);
        h.assertTrue(thinkingOn.getAsJsonObject("chat_template_kwargs").get("enable_thinking").getAsBoolean(),
                "Thinking on is not sent: a server whose template default is off would ignore the switch");
        h.assertTrue(!thinkingOff.has("temperature") && !thinkingOff.has("top_p"), "Sampling is sent although not set");
        JsonObject tuned = OpenRouterClient.requestBody("Dingo", messages, 1024, false, 0.7, 1.5);
        h.assertTrue(tuned.get("temperature").getAsDouble() == 0.7 && tuned.get("top_p").getAsDouble() == 1.5,
                "A set sampling value was not sent as typed");
        // A refusal of the switch is recognised by name with tools too; a bare phrase is believed only without tools, where a
        // strict gateway's «unknown field max_tokens» cannot silently turn thinking off and restore 100–180 s answers.
        h.assertTrue(OpenRouterClient.refusedUnknownField("llama.cpp: unknown field chat_template_kwargs", true)
                && OpenRouterClient.refusedUnknownField("Unrecognized field \"chat_template_kwargs\"", true)
                && OpenRouterClient.refusedUnknownField("unknown field", false)
                && OpenRouterClient.refusedUnknownField("additional properties are not allowed", false)
                && !OpenRouterClient.refusedUnknownField("unknown field", true)
                && !OpenRouterClient.refusedUnknownField("extra field max_tokens", true)
                && !OpenRouterClient.refusedUnknownField("model not found", true)
                && !OpenRouterClient.refusedUnknownField("model not found", false), "A refusal of the switch is not recognised");
        // The fallback drops only the switch and raises the budget: without it the server thinks by default.
        JsonObject plain = OpenRouterClient.fallbackBody(tuned);
        h.assertTrue(!plain.has("chat_template_kwargs") && plain.get("temperature").getAsDouble() == 0.7
                && plain.get("max_tokens").getAsInt() == OpenRouterClient.answerBudget(true) && tuned.has("chat_template_kwargs"),
                "The fallback changed more than the switch and the budget");
        h.succeed();
    }

    /**
     * OpenRouter does not document the template switch, so the chat body's switch never reaches it: there the thinking
     * switch is reasoning.effort «none», and reasoning tokens count against max_tokens, so the budget follows the same
     * thinking state. A plain chat server keeps the template switch and is never sent a reasoning field.
     */
    @GameTest(template = "empty")
    public static void openRouterGetsItsOwnThinkingFieldAndNoTemplateSwitch(GameTestHelper h) {
        JsonArray messages = new JsonArray();
        messages.add(message("user", "привет"));
        JsonObject off = OpenRouterClient.requestBody("openrouter/auto", messages, OpenRouterClient.answerBudget(false), false, null, null);
        JsonObject sentOff = OpenRouterClient.wireBody(OpenRouterClient.endpoint(""), off);
        h.assertTrue(sentOff.has("reasoning") && sentOff.getAsJsonObject("reasoning").get("effort").getAsString().equals("none"),
                "Thinking off is not sent as reasoning.effort none on OpenRouter");
        h.assertTrue(!sentOff.has("chat_template_kwargs"), "OpenRouter was sent the template switch it does not document");
        h.assertTrue(sentOff.get("max_tokens").getAsInt() == OpenRouterClient.answerBudget(false),
                "The OpenRouter budget does not match the thinking state: " + sentOff.get("max_tokens"));
        JsonObject on = OpenRouterClient.requestBody("openrouter/auto", messages, OpenRouterClient.answerBudget(true), true, null, null);
        JsonObject sentOn = OpenRouterClient.wireBody(OpenRouterClient.endpoint(""), on);
        h.assertTrue(!sentOn.has("reasoning") && !sentOn.has("chat_template_kwargs"),
                "Thinking on imposed an effort of ours on OpenRouter");
        h.assertTrue(sentOn.get("max_tokens").getAsInt() == OpenRouterClient.answerBudget(true),
                "The thinking-on budget was lost on OpenRouter");
        JsonObject tuned = OpenRouterClient.requestBody("openrouter/auto", messages, 1024, false, 0.7, 1.5);
        JsonObject sentTuned = OpenRouterClient.wireBody(OpenRouterClient.endpoint(""), tuned);
        h.assertTrue(sentTuned.get("temperature").getAsDouble() == 0.7 && sentTuned.get("top_p").getAsDouble() == 1.5,
                "The owner's sampling was lost on OpenRouter");
        h.assertTrue(sentOff.get("messages").toString().equals(messages.toString()), "The OpenRouter body lost the prompt");
        JsonObject local = OpenRouterClient.wireBody(OpenRouterClient.endpoint("http://localhost:11434/v1"), off);
        h.assertTrue(local.has("chat_template_kwargs") && !local.has("reasoning")
                && !local.getAsJsonObject("chat_template_kwargs").get("enable_thinking").getAsBoolean(),
                "A plain chat server lost its template switch");
        h.assertTrue(off.has("chat_template_kwargs") && !off.has("reasoning") && !tuned.has("reasoning"),
                "The chat body itself was changed");
        h.succeed();
    }

    /**
     * OpenRouter lists parallel_tool_calls for none of its endpoints, so with provider.require_parameters a body that
     * carries it finds no endpoint at all: 404, read as a refusal of reasoning and then of tools, and every plan went
     * without tools after two wasted requests (live 30.11: the same body without the field got a tool call at once).
     * Another server keeps the field.
     */
    @GameTest(template = "empty")
    public static void openRouterIsNotSentTheParallelToolCallsNoEndpointTakes(GameTestHelper h) {
        JsonArray messages = new JsonArray();
        messages.add(message("user", "принеси дерево"));
        JsonObject chat = OpenRouterClient.requestBody("deepseek/deepseek-v4-flash", messages, 1024, false, null, null);
        chat.addProperty("tool_choice", "required");
        chat.addProperty("parallel_tool_calls", false);
        JsonObject sent = OpenRouterClient.wireBody(OpenRouterClient.endpoint(""), chat);
        h.assertTrue(!sent.has("parallel_tool_calls"), "OpenRouter was sent parallel_tool_calls, which no endpoint takes");
        h.assertTrue(sent.get("tool_choice").getAsString().equals("required"), "OpenRouter lost the tool choice");
        h.assertTrue(OpenRouterClient.wireBody(OpenRouterClient.endpoint("http://localhost:11434/v1"), chat).has("parallel_tool_calls"),
                "A plain chat server lost parallel_tool_calls");
        h.assertTrue(chat.has("parallel_tool_calls"), "The chat body itself was changed");
        h.succeed();
    }

    /** Some vendors drop the count of a step that names an item, and «скрафти 128 досок» was one plank: DeepSeek is not asked of them. */
    @GameTest(template = "empty")
    public static void aDeepSeekPlanIsNotSentToTheProvidersThatDropItsCounts(GameTestHelper h) {
        JsonObject routing = null;
        for (String model : new String[] {"deepseek/deepseek-v4.1-flash", "~deepseek/deepseek-flash-latest", "DeepSeek/deepseek-v4-pro"}) {
            JsonObject chat = OpenRouterClient.requestBody(model, new JsonArray(), 1024, false, null, null);
            chat.add("provider", OpenRouterClient.openRouterRouting(model));
            routing = OpenRouterClient.wireBody(OpenRouterClient.endpoint(""), chat).getAsJsonObject("provider");
            h.assertTrue(routing.has("ignore") && routing.getAsJsonArray("ignore").toString().equals("[\"wafer\",\"relace\",\"alibaba\",\"coreweave\",\"inference-net\",\"modal\",\"siliconflow\",\"anyscale\",\"confidential-ai\",\"particle-ai\",\"sail-research\"]"), model + " may still go to them: " + routing);
        }
        h.assertTrue(routing.get("require_parameters").getAsBoolean() && routing.get("allow_fallbacks").getAsBoolean(), "The rest of the routing changed: " + routing);
        h.assertTrue(!OpenRouterClient.openRouterRouting("openai/gpt-5-mini").has("ignore"), "Another model lost providers nobody measured it on");
        h.succeed();
    }

    /** 2048 was below the measured 2263 reasoning tokens + plan; the budget now fits thinking on, and is small without it. */
    @GameTest(template = "empty")
    public static void theBudgetFitsTheReasoningItAsksFor(GameTestHelper h) {
        h.assertTrue(OpenRouterClient.answerBudget(true) == 4096 && OpenRouterClient.answerBudget(false) == 1024, "The budget does not fit thinking on/off");
        h.assertTrue(OpenRouterClient.ambientBudget(false) == 600 && OpenRouterClient.ambientBudget(true) == 2048,
                "The ambient budget does not fit thinking on/off");
        h.assertTrue(OpenRouterClient.retryBudget(1024) == 2048 && OpenRouterClient.retryBudget(4096) == 8192
                && OpenRouterClient.retryBudget(8192) == 8192, "The retry budget is wrong");
        h.succeed();
    }

    /**
     * The retry doubles the budget of the request that was cut off, capped: a thinking-off plan retries at 2048, a
     * thinking-on one at 8192, never 1024 at 8192. A still empty answer fails honestly after that one retry.
     */
    @GameTest(template = "empty")
    public static void anEmptyCutOffAnswerIsRetriedOnceWithABiggerBudget(GameTestHelper h) {
        JsonObject cut = response("length", null, false), plan = response("stop", "{\"steps\":[]}", false);
        // The budget answer() hands to the retry: the request's own, doubled.
        h.assertTrue(OpenRouterClient.retryBudget(OpenRouterClient.answerBudget(false)) == 2048
                && OpenRouterClient.retryBudget(OpenRouterClient.answerBudget(true)) == 8192,
                "The retry does not double the budget of the request that was cut off");
        List<Integer> budgets = new ArrayList<>();
        var first = OpenRouterClient.ensureAnswer(CompletableFuture.completedFuture(cut), OpenRouterClient.answerBudget(false), budget -> {
            budgets.add(budget);
            return CompletableFuture.completedFuture(plan);
        });
        h.assertTrue(plan == first.join() && budgets.equals(List.of(2048)),
                "The empty cut-off answer was not retried once with 2048: " + budgets);
        budgets.clear();
        var twice = OpenRouterClient.ensureAnswer(CompletableFuture.completedFuture(cut), OpenRouterClient.answerBudget(true), budget -> {
            budgets.add(budget);
            return CompletableFuture.completedFuture(cut);
        });
        boolean honest = false;
        try { twice.join(); } catch (Exception error) {
            Throwable cause = error.getCause() == null ? error : error.getCause();
            honest = cause instanceof IllegalStateException && cause.getMessage().contains("оборвался");
        }
        h.assertTrue(honest && budgets.equals(List.of(8192)), "A still empty answer did not fail honestly once: " + budgets);
        List<Integer> untouched = new ArrayList<>();
        var good = OpenRouterClient.ensureAnswer(CompletableFuture.completedFuture(plan), 1024, budget -> {
            untouched.add(budget);
            return CompletableFuture.completedFuture(cut);
        });
        h.assertTrue(good.join() == plan && untouched.isEmpty(), "A good answer was retried");
        h.assertTrue(OpenRouterClient.truncatedEmpty(cut) && !OpenRouterClient.truncatedEmpty(plan)
                && !OpenRouterClient.truncatedEmpty(response("length", "короткий текст", false))
                && !OpenRouterClient.truncatedEmpty(response("length", null, true)), "A usable answer looks empty");
        h.succeed();
    }

    /** Measured: three 60 s timeouts with two pauses held the queue 183 s; the attempt limit is the 90 s answer cap. */
    @GameTest(template = "empty")
    public static void aTimeoutIsNotRetriedAndTheLimitIsTheAnswerCap(GameTestHelper h) {
        AtomicInteger attempts = new AtomicInteger();
        var timedOut = OpenRouterRetry.execute(() -> {
            attempts.incrementAndGet();
            return CompletableFuture.<Integer>failedFuture(new HttpTimeoutException("timed out"));
        }, value -> value, value -> "", delay -> CompletableFuture.completedFuture(null));
        boolean failed = false;
        try { timedOut.join(); } catch (Exception error) {
            Throwable cause = error.getCause() == null ? error : error.getCause();
            failed = cause instanceof HttpTimeoutException;
        }
        h.assertTrue(failed && attempts.get() == 1, "A timeout was retried: " + attempts.get());
        attempts.set(0);
        var retried = OpenRouterRetry.execute(() -> attempts.incrementAndGet() == 1
                ? CompletableFuture.<Integer>failedFuture(new IOException("offline")) : CompletableFuture.completedFuture(200),
                value -> value, value -> "", delay -> CompletableFuture.completedFuture(null));
        h.assertTrue(retried.join() == 200 && attempts.get() == 2, "A transport failure stopped being retried");
        h.assertTrue(OpenRouterClient.ANSWER_LIMIT.equals(Duration.ofSeconds(90)), "The attempt limit left the 90 s answer cap");
        h.succeed();
    }

    /**
     * Two timers raced on one attempt — the request timeout and the bounded future — so one game run said «Модель не
     * ответила за 90 секунд…» and another a bare «request timed out». The bounded future is now the only limit, and a
     * timeout of any origin is told in the same words: the transport's English line never reaches the player.
     */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aTimeoutGetsOneHonestMessageWhicheverTimerFires(GameTestHelper h) {
        String note = OpenRouterClient.timeoutNote();
        h.assertTrue(note.contains("90") && note.contains("Модель не ответила") && note.contains("модель побыстрее"),
                "The timeout message lost its own words: " + note);
        var bounded = OpenRouterRetry.bounded(new CompletableFuture<>(), Duration.ofMillis(20), note);
        String fromLimit = "";
        try { bounded.join(); } catch (Exception error) {
            Throwable cause = error.getCause() == null ? error : error.getCause();
            fromLimit = cause instanceof TimeoutException ? cause.getMessage() : "";
        }
        h.assertTrue(note.equals(fromLimit), "The bounded limit said something else: " + fromLimit);
        var openRouter = OpenRouterClient.endpoint("");
        Throwable transport = OpenRouterClient.explained(openRouter, new HttpTimeoutException("request timed out"));
        Throwable wrapped = OpenRouterClient.explained(openRouter, new CompletionException(new HttpTimeoutException("request timed out")));
        h.assertTrue(transport instanceof IllegalStateException && note.equals(transport.getMessage()),
                "A transport timeout kept the English words: " + transport.getMessage());
        h.assertTrue(note.equals(wrapped.getMessage()), "A wrapped transport timeout was not given the same words");
        Throwable connect = OpenRouterClient.explained(openRouter, new HttpConnectTimeoutException("HTTP connect timed out"));
        h.assertTrue(connect.getMessage().contains("не отвечает") && !connect.getMessage().contains("request timed out"),
                "A connect timeout was read as a slow model: " + connect.getMessage());
        Throwable other = new IllegalStateException("Модель не нашлась");
        h.assertTrue(OpenRouterClient.explained(openRouter, other) == other, "An ordinary failure was rewritten");
        h.succeed();
    }

    /**
     * The whole 400-to-fallback chain against a local stub server: the first body carries the template switch and the
     * thinking-off budget, the server refuses the field by name, and the retry drops only that field, keeps the prompt and
     * the tools, and raises the budget to fit the thinking the server now does by default.
     */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theRefusedThinkingSwitchFallsBackToTheThinkingOnBudget(GameTestHelper h) {
        HttpServer stub;
        try {
            stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException noPort) {
            h.fail("No local stub server: " + noPort);
            return;
        }
        List<String> bodies = Collections.synchronizedList(new ArrayList<>());
        stub.createContext("/v1/chat/completions", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            bodies.add(body);
            byte[] reply = bodies.size() == 1
                    ? "{\"error\":{\"message\":\"llama.cpp: unknown field chat_template_kwargs\"}}".getBytes(StandardCharsets.UTF_8)
                    : "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"role\":\"assistant\",\"content\":\"{\\\"steps\\\":[]}\"}}]}"
                            .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(bodies.size() == 1 ? 400 : 200, reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        stub.start();
        try {
            URI endpoint = URI.create("http://127.0.0.1:" + stub.getAddress().getPort() + "/v1/chat/completions");
            JsonArray messages = new JsonArray();
            messages.add(message("user", "построй дом"));
            JsonObject body = OpenRouterClient.requestBody("Dingo", messages, OpenRouterClient.answerBudget(false), false, 0.7, 1.5);
            JsonArray tools = new JsonArray();
            tools.add(OpenRouterClient.planTool());
            body.add("tools", tools);
            body.addProperty("tool_choice", "required");
            JsonObject answer = OpenRouterClient.postAdapted(endpoint, body, true, "fallback-chain")
                    .get(15, TimeUnit.SECONDS);
            h.assertTrue(bodies.size() == 2, "The stub saw " + bodies.size() + " requests, not two");
            JsonObject first = JsonParser.parseString(bodies.get(0)).getAsJsonObject();
            JsonObject retry = JsonParser.parseString(bodies.get(1)).getAsJsonObject();
            h.assertTrue(first.get("max_tokens").getAsInt() == OpenRouterClient.answerBudget(false)
                    && !first.getAsJsonObject("chat_template_kwargs").get("enable_thinking").getAsBoolean(),
                    "The first request did not carry the switch and the thinking-off budget");
            h.assertTrue(!retry.has("chat_template_kwargs"), "The retry kept the refused field");
            h.assertTrue(retry.get("max_tokens").getAsInt() == OpenRouterClient.answerBudget(true),
                    "The retry kept a budget too small for the thinking the server now does: " + retry.get("max_tokens"));
            h.assertTrue(retry.get("messages").equals(first.get("messages")), "The retry changed the prompt");
            h.assertTrue(retry.get("tools").equals(first.get("tools")), "The retry lost the tools");
            h.assertTrue(retry.get("temperature").getAsDouble() == 0.7, "The retry lost the owner's sampling");
            h.assertTrue(answer.has("choices"), "The fallback answer was not the server's completion");
        } catch (ExecutionException error) {
            h.fail("The fallback chain failed: " + error.getCause());
        } catch (TimeoutException slow) {
            h.fail("The fallback chain did not finish in 15 s");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            h.fail("Interrupted while waiting for the fallback chain");
        } finally {
            stub.stop(0);
        }
        h.succeed();
    }

    /**
     * «Unknown parameter: 'chat_template_kwargs'.» contains «parameter», which the tools check used to take as a refusal
     * of tools: the request fell to the JSON protocol without them, got a second 400 and only then retried without the
     * field — three requests per reply and no tool calls for good. The thinking field is tested before the tools now:
     * two requests, and the retry keeps the tools, losing only the field it refused.
     */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aRefusedTemplateSwitchKeepsTheTools(GameTestHelper h) {
        HttpServer stub;
        try {
            stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException noPort) {
            h.fail("No local stub server: " + noPort);
            return;
        }
        List<String> bodies = Collections.synchronizedList(new ArrayList<>());
        stub.createContext("/v1/chat/completions", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            bodies.add(body);
            byte[] reply = bodies.size() == 1
                    ? "{\"error\":{\"message\":\"Unknown parameter: 'chat_template_kwargs'.\"}}".getBytes(StandardCharsets.UTF_8)
                    : "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"role\":\"assistant\",\"content\":\"{\\\"steps\\\":[]}\"}}]}"
                            .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(bodies.size() == 1 ? 400 : 200, reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        stub.start();
        try {
            URI endpoint = URI.create("http://127.0.0.1:" + stub.getAddress().getPort() + "/v1/chat/completions");
            JsonArray messages = new JsonArray();
            messages.add(message("user", "построй дом"));
            JsonObject body = OpenRouterClient.requestBody("Dingo", messages, OpenRouterClient.answerBudget(false), false, null, null);
            JsonArray tools = new JsonArray();
            tools.add(OpenRouterClient.planTool());
            body.add("tools", tools);
            body.addProperty("tool_choice", "required");
            JsonObject answer = OpenRouterClient.postAdapted(endpoint, body, true, "refusal-order").get(15, TimeUnit.SECONDS);
            h.assertTrue(bodies.size() == 2, "The stub saw " + bodies.size() + " requests, not two");
            JsonObject first = JsonParser.parseString(bodies.get(0)).getAsJsonObject();
            JsonObject retry = JsonParser.parseString(bodies.get(1)).getAsJsonObject();
            h.assertTrue(first.has("chat_template_kwargs") && first.has("tools"), "The first request lost the switch or the tools");
            h.assertTrue(!retry.has("chat_template_kwargs"), "The retry kept the refused field");
            h.assertTrue(retry.get("tools").equals(first.get("tools")), "The retry lost the tools: " + retry.get("tools"));
            h.assertTrue(retry.get("tool_choice").getAsString().equals("required"), "The retry lost the forced plan");
            h.assertTrue(retry.get("max_tokens").getAsInt() == OpenRouterClient.answerBudget(true),
                    "The retry kept a budget too small for a server that now thinks: " + retry.get("max_tokens"));
            h.assertTrue(retry.get("messages").equals(first.get("messages")), "The retry changed the prompt");
            h.assertTrue(answer.has("choices"), "The fallback answer was not the server's completion");
        } catch (ExecutionException error) {
            h.fail("The refusal chain failed: " + error.getCause());
        } catch (TimeoutException slow) {
            h.fail("The refusal chain did not finish in 15 s");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            h.fail("Interrupted while waiting for the refusal chain");
        } finally {
            stub.stop(0);
        }
        h.succeed();
    }

    /**
     * The owner types the number himself: dot or comma, negative too, and the mod imposes no range — models differ. A
     * non-number is not sent, stays as typed, and the screen says so. Empty means «не задавать».
     */
    @GameTest(template = "empty")
    public static void theSamplingSettingsAreFreeEntryWithoutARangeOfOurs(GameTestHelper h) {
        h.assertTrue(!OpenRouterConfig.THINKING.getDefault() && OpenRouterConfig.TEMPERATURE.getDefault().isEmpty()
                && OpenRouterConfig.TOP_P.getDefault().isEmpty(), "A model setting changed its default");
        h.assertTrue(OpenRouterClient.sampling("") == null && OpenRouterClient.sampling(null) == null
                && OpenRouterClient.sampling(" ") == null && OpenRouterClient.sampling("abc") == null,
                "An unset or non-numeric value became a number");
        h.assertTrue(OpenRouterClient.sampling("0.7") == 0.7 && OpenRouterClient.sampling("1,2") == 1.2
                && OpenRouterClient.sampling("1.5") == 1.5 && OpenRouterClient.sampling("-0.5") == -0.5
                && OpenRouterClient.sampling("3.5") == 3.5, "Sampling is parsed or clamped by the mod");
        h.assertTrue(OpenRouterClient.samplingHint("").isEmpty() && OpenRouterClient.samplingHint("1,2").isEmpty()
                && !OpenRouterClient.samplingHint("abc").isEmpty(), "A typed value is not explained");
        JsonArray messages = new JsonArray();
        messages.add(message("user", "привет"));
        JsonObject typed = OpenRouterClient.requestBody("Dingo", messages, 600, false,
                OpenRouterClient.sampling("-0.5"), OpenRouterClient.sampling("1.5"));
        h.assertTrue(typed.get("temperature").getAsDouble() == -0.5 && typed.get("top_p").getAsDouble() == 1.5,
                "A typed sampling value was not sent as typed");
        JsonObject junk = OpenRouterClient.requestBody("Dingo", messages, 600, false,
                OpenRouterClient.sampling("abc"), OpenRouterClient.sampling(""));
        h.assertTrue(!junk.has("temperature") && !junk.has("top_p"), "A junk value reached the request");
        h.succeed();
    }

    /**
     * Direct OpenAI goes through Responses, which has no chat_template_kwargs: the branch's rules must reach that wire
     * body too. Thinking off is reasoning.effort none, thinking on leaves the provider's own effort rather than one the
     * mod invents, the budget is the same one, sampling is sent only when the owner set it, and the field never goes to a
     * model that does not take it. The 400 fallback drops only the reasoning switch.
     */
    @GameTest(template = "empty")
    public static void theResponsesTransportKeepsTheThinkingSamplingAndBudgetRules(GameTestHelper h) {
        JsonArray messages = new JsonArray();
        messages.add(message("user", "построй дом"));
        JsonObject off = OpenRouterClient.requestBody("gpt-6-luna", messages, OpenRouterClient.answerBudget(false), false, null, null);
        JsonObject sentOff = OpenAiResponses.request(off);
        h.assertTrue(sentOff.getAsJsonObject("reasoning").get("effort").getAsString().equals("none"),
                "Thinking off is not sent on Responses");
        h.assertTrue(!sentOff.has("chat_template_kwargs") && !sentOff.has("messages")
                && sentOff.get("max_output_tokens").getAsInt() == OpenRouterClient.answerBudget(false),
                "A chat-only field or another budget reached Responses");
        JsonObject on = OpenRouterClient.requestBody("gpt-6-luna", messages, OpenRouterClient.answerBudget(true), true, null, null);
        JsonObject sentOn = OpenAiResponses.request(on);
        h.assertTrue(!sentOn.has("reasoning") && sentOn.get("max_output_tokens").getAsInt() == OpenRouterClient.answerBudget(true),
                "Thinking on imposed an effort of ours or kept the thinking-off budget");
        JsonObject tuned = OpenRouterClient.requestBody("gpt-6.1-terra", messages, 1024, false, 0.7, 1.5);
        JsonObject sentTuned = OpenAiResponses.request(tuned);
        h.assertTrue(sentTuned.get("temperature").getAsDouble() == 0.7 && sentTuned.get("top_p").getAsDouble() == 1.5,
                "The owner's sampling was lost on Responses");
        h.assertTrue(!OpenAiResponses.request(OpenRouterClient.requestBody("gpt-4o", messages, 600, false, null, null)).has("reasoning"),
                "A model that does not take effort was sent the field");
        JsonObject plain = OpenAiResponses.withoutReasoning(sentOff);
        h.assertTrue(!plain.has("reasoning") && plain.get("input").equals(sentOff.get("input"))
                && plain.get("max_output_tokens").equals(sentOff.get("max_output_tokens")) && sentOff.has("reasoning"),
                "The Responses fallback changed more than the reasoning switch");
        h.succeed();
    }

    /**
     * OpenRouter with require_parameters and a model without reasoning: «No endpoints found that can handle the requested
     * parameters». It is the reasoning switch that no endpoint takes, not the tools: the request is retried without it.
     */
    @GameTest(template = "empty")
    public static void noOpenRouterEndpointForTheReasoningSwitchDropsTheSwitchNotTheTools(GameTestHelper h) {
        String noEndpoint = "no endpoints found that can handle the requested parameters. to learn more about provider routing, visit: https://openrouter.ai/docs/provider-routing";
        h.assertTrue(OpenRouterClient.refusedReasoning(noEndpoint, true), "OpenRouter's «no endpoints» is not read as a refusal of the reasoning switch");
        h.assertTrue(!OpenRouterClient.refusedReasoning(noEndpoint, false), "Another server's words were taken for OpenRouter's");
        h.assertTrue(OpenRouterClient.refusedReasoning("unrecognized request argument supplied: reasoning", false), "A refusal naming the field is missed");
        h.assertTrue(!OpenRouterClient.refusedReasoning("invalid tool_choice parameter", true), "A refusal of tools was taken for the reasoning switch");
        h.succeed();
    }

    /** «Построй мне башню», «стоп», a new question: it goes to the model at once, not after the answer nobody waits for (up to 90 s). */
    @GameTest(template = "empty", batch = "memory_session", timeoutTicks = 400)
    public static void aStopLetsTheNextMessageGoAtOnce(GameTestHelper h) throws Exception {
        CompanionPlanGenerations plans = new CompanionPlanGenerations();
        theNextMessageGoesAtOnce(h, () -> plans.byPlayer(plans::incrementAndGet));
    }

    /** The same after leaving the world: the first question in the new one does not wait for the last of the old. */
    @GameTest(template = "empty", batch = "memory_session", timeoutTicks = 400)
    public static void anotherWorldLetsTheNextMessageGoAtOnce(GameTestHelper h) throws Exception {
        theNextMessageGoesAtOnce(h, OpenRouterClient::resetSession);
    }

    @GameTest(template = "empty", batch = "memory_session", timeoutTicks = 400)
    public static void forgettingEverythingLetsTheNextMessageGoAtOnce(GameTestHelper h) throws Exception {
        theNextMessageGoesAtOnce(h, CompanionMemoryFlow::forget);
    }

    private static void theNextMessageGoesAtOnce(GameTestHelper h, Runnable callOff) throws Exception {
        try (ModelServer server = new ModelServer(null, answer("\"stop\""))) {
            List<String> ended = Collections.synchronizedList(new ArrayList<>());
            OpenRouterClient.send("построй мне башню у реки", "").whenComplete((reply, error) -> ended.add("tower " + (error != null)));
            h.assertTrue(server.bodies.poll(10, TimeUnit.SECONDS) != null, "The first message did not reach the model");
            OpenRouterClient.send("потом сделай два сундука", "").whenComplete((reply, error) -> ended.add("chests " + (error != null)));
            callOff.run();
            var next = OpenRouterClient.send("как дела?", "");
            String body = server.bodies.poll(5, TimeUnit.SECONDS);
            h.assertTrue(body != null, "The next message waits for an answer that was called off");
            h.assertTrue(body.contains("как дела?") && !body.contains("башню у реки") && !body.contains("два сундука"), "What was called off goes to the model again");
            h.assertTrue(next.get(5, TimeUnit.SECONDS).text().equals("Нормально."), "The next message got another answer: " + next.join());
            h.assertTrue(ended.equals(List.of("tower true", "chests true")), "What was called off did not end in the order it was sent: " + ended);
        }
        h.succeed();
    }

    /** A server that is busy gets the message again in a second, but not one that was called off meanwhile. */
    @GameTest(template = "empty", batch = "memory_session", timeoutTicks = 400)
    public static void aMessageCalledOffIsNotRepeated(GameTestHelper h) throws Exception {
        try (ModelServer server = new ModelServer("503 Busy")) {
            OpenRouterClient.send("построй мне башню у реки", "");
            h.assertTrue(server.bodies.poll(10, TimeUnit.SECONDS) != null, "The message did not reach the model");
            Thread.sleep(300); // the refusal is read, the pause before the next try goes on
            OpenRouterClient.resetSession();
            h.assertTrue(server.bodies.poll(2, TimeUnit.SECONDS) == null, "A message that was called off is sent again");
        }
        h.succeed();
    }

    /** OpenRouter documents finish_reason as «string | null»: such an answer is whole, and was lost with «Не удалось получить ответ: JsonNull». */
    @GameTest(template = "empty", batch = "memory_session", timeoutTicks = 400)
    public static void anAnswerWithNoFinishReasonIsTaken(GameTestHelper h) throws Exception {
        try (ModelServer server = new ModelServer(answer("null"))) {
            String said = OpenRouterClient.send("как дела?", "").handle((reply, error) -> error == null ? reply.text() : "" + error).get(10, TimeUnit.SECONDS);
            h.assertTrue(said.equals("Нормально."), "An answer without a finish reason is thrown away: " + said);
        }
        h.succeed();
    }

    /** The diagnostic journal keeps a safe snapshot summary, never the nick, coordinates or inventory of the player. */
    @GameTest(template = "empty")
    public static void modelDiagnosticsNeverKeepTheWorldSnapshot(GameTestHelper h) {
        String snapshot = "Игровая обстановка (снимок на момент сообщения): измерение=minecraft:overworld, биом=minecraft:plains, "
                + "ник игрока (называть, только если к месту)=ТайныйНик, позиция игрока=123,64,-456, здоровье=20/20, "
                + "сытость=18, предмет в руке=Алмазная кирка, инвентарь: minecraft:diamond x5, сундуки рядом: minecraft:chest, "
                + "память: секрет про арбузы, время мира=1000";
        String safe = dev.aicompanion.CompanionDiagnostics.safeSnapshot(snapshot);
        h.assertTrue(safe.contains("chars=") && safe.contains("dimension=minecraft:overworld") && safe.contains("biome=minecraft:plains"),
                "The safe summary lost its readable fields: " + safe);
        for (String secret : new String[]{"ТайныйНик", "123,64,-456", "20/20", "сытость", "кирка", "diamond", "арбузы", "сундуки"})
            h.assertTrue(!safe.contains(secret), "The diagnostic snapshot kept personal data: " + secret + " in " + safe);
        h.assertTrue(dev.aicompanion.CompanionDiagnostics.safeSnapshot(null).isEmpty()
                && dev.aicompanion.CompanionDiagnostics.safeSnapshot("").isEmpty(), "An empty snapshot was not empty");
        h.succeed();
    }

    private static String answer(String finishReason) {
        return "200 OK\r\n{\"choices\":[{\"finish_reason\":" + finishReason + ",\"message\":{\"role\":\"assistant\",\"content\":\"Нормально.\"}}]}";
    }

    /** A model server of one's own, set in the client settings (a dedicated server has none). It takes one request at a time, as a small local one does. */
    private static final class ModelServer implements AutoCloseable {
        /** The requests it has read. */
        final BlockingQueue<String> bodies = new LinkedBlockingQueue<>();
        private final ServerSocket socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        private volatile Socket caller;

        /** {@code replies}: a status and a body for each request in turn, the last one for all after it; null is silence until the caller hangs up. */
        ModelServer(String... replies) throws IOException {
            Thread thread = new Thread(() -> serve(replies), "gametest-model");
            thread.setDaemon(true);
            thread.start();
            ConfigTracker.acceptSyncedConfig(ModConfigs.getModConfigs(AICompanionMod.MOD_ID).getFirst(), new byte[0]);
            OpenRouterConfig.API_URL.set("http://127.0.0.1:" + socket.getLocalPort() + "/v1");
        }

        private void serve(String[] replies) {
            for (int i = 0; !socket.isClosed(); i++) try (Socket taken = socket.accept()) {
                caller = taken;
                var in = taken.getInputStream();
                StringBuilder head = new StringBuilder();
                for (int c = in.read(); c >= 0; c = in.read()) if (head.append((char) c).indexOf("\r\n\r\n") >= 0) break;
                int length = Integer.parseInt(head.toString().replaceAll("(?is).*content-length: (\\d+).*", "$1"));
                bodies.add(new String(in.readNBytes(length), StandardCharsets.UTF_8));
                String reply = replies[Math.min(i, replies.length - 1)];
                if (reply == null) {
                    while (in.read() >= 0) { }
                    continue;
                }
                String[] parts = (reply + "\r\n").split("\r\n", 2);
                byte[] text = parts[1].getBytes(StandardCharsets.UTF_8);
                taken.getOutputStream().write(("HTTP/1.1 " + parts[0] + "\r\nContent-Length: " + text.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                taken.getOutputStream().write(text);
            } catch (IOException hungUp) {
                // The next request, or the end of the scene.
            }
        }

        @Override public void close() throws IOException {
            OpenRouterClient.resetSession();
            socket.close();
            if (caller != null) caller.close();
            OpenRouterConfig.SPEC.acceptConfig(null);
        }
    }
}
