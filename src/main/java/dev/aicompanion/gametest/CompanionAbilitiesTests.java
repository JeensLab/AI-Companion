package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.AbilitySettings;
import dev.aicompanion.client.CompanionAbilities;
import dev.aicompanion.client.CompanionBlockOrder;
import dev.aicompanion.client.CompanionLocalAnswers;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.entity.CompanionAutonomy;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * «Что ты умеешь»: the answer is a short list of the abilities the code really has, built from the code's own closed lists —
 * the plan codec's actions and the autonomy deeds — and it never waits for the model. The registry cannot drift: an action
 * or a deed without a phrase, or a phrase without an action or deed, fails at class load and here, naming the constant.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAbilitiesTests {
    @GameTest(template = "empty")
    public static void fiveAbilitiesAnsweredWithoutTheModel(GameTestHelper h) {
        String command = CompanionLocalCommands.route("что ты умеешь", "Олег");
        h.assertTrue("companion abilities 5".equals(command), "«что ты умеешь» -> " + command);
        String answer = CompanionAbilities.answer(command);
        List<String> items = items(answer);
        h.assertTrue(items.size() == 5, "the answer names " + items.size() + " abilities: " + answer);
        // Every line of the answer is one of the registry's phrases, so no line promises what the code has no action for.
        for (String item : items)
            h.assertTrue(CompanionAbilities.phrases().contains(item), "not a registered ability: «" + item + "» in " + answer);
        h.assertTrue(!answer.contains("лета"), "the answer promises flying: " + answer);
        // The five are a sample of a longer list: the player hears how many there are, not that these five are all.
        h.assertTrue(answer.contains("из " + CompanionAbilities.size()),
                "the answer does not say how many abilities there are: " + answer);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theAnswerIsNotAlwaysTheSameFive(GameTestHelper h) {
        // The player's phrase twice, as the screen answers it: a fixed first five reads back the same list on every ask.
        String phrase = "что ты умеешь";
        String command = CompanionLocalCommands.route(phrase, "Олег");
        h.assertTrue("companion abilities 5".equals(command), "«" + phrase + "» -> " + command);
        Set<List<String>> answers = new HashSet<>();
        for (int draw = 0; draw < 20; draw++) {
            String answer = CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT);
            h.assertTrue(answer != null, "the local answer path skipped «" + phrase + "»");
            List<String> items = items(answer);
            h.assertTrue(items.size() == 5, "the answer names " + items.size() + " abilities: " + answer);
            h.assertTrue(new HashSet<>(items).size() == items.size(), "the answer repeats an ability: " + answer);
            answers.add(List.copyOf(items));
        }
        h.assertTrue(answers.size() >= 2, "20 asks all gave the same five: " + answers.iterator().next());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void differentSeedsDrawDifferentAbilities(GameTestHelper h) {
        // The draw is seeded, so this proof does not depend on luck: the same ask with different sources gives
        // different subsets, and no subset ever names an ability twice.
        Set<Set<String>> subsets = new HashSet<>();
        for (int seed = 0; seed < 20; seed++) {
            String answer = CompanionAbilities.answer("companion abilities 5", new java.util.Random(seed));
            List<String> items = items(answer);
            h.assertTrue(items.size() == 5, "seed " + seed + " names " + items.size() + " abilities: " + answer);
            Set<String> subset = new HashSet<>(items);
            h.assertTrue(subset.size() == items.size(), "seed " + seed + " repeats an ability: " + answer);
            subsets.add(subset);
        }
        h.assertTrue(subsets.size() >= 2, "20 seeded asks all gave the same five");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aSelectionNeverRepeatsAnAbility(GameTestHelper h) {
        for (int seed = 0; seed < 50; seed++) {
            for (int count : new int[]{1, 5, 10, CompanionAbilities.size()}) {
                List<CompanionAbilities.Ability> picked = CompanionAbilities.selection(count, new java.util.Random(seed));
                h.assertTrue(picked.size() == count, "seed " + seed + " asked " + count + " and got " + picked.size());
                Set<String> phrases = new HashSet<>();
                for (CompanionAbilities.Ability ability : picked) phrases.add(ability.phrase());
                h.assertTrue(phrases.size() == picked.size(), "seed " + seed + " repeated an ability at count " + count);
            }
        }
        // A count past the list is still the whole list, drawn once each.
        h.assertTrue(CompanionAbilities.selection(999, new java.util.Random(0)).size() == CompanionAbilities.size(),
                "a count beyond the list was not clamped");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theIronDoorsAreNamedOnlyWithTheirSwitchOn(GameTestHelper h) {
        String phrase = "расскажи все умения", command = CompanionLocalCommands.route(phrase, "Олег");
        var enabled = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT)));
        var disabled = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT.with(AbilitySettings.Switch.IRON_DOORS, false))));
        var gone = new HashSet<>(enabled);
        gone.removeAll(disabled);
        h.assertTrue(gone.size() == 1 && gone.iterator().next().contains("железные двери"), "the switch takes out: " + gone);
        h.assertTrue(enabled.containsAll(disabled), "the switch adds a phrase");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void tenAbilitiesOnRequest(GameTestHelper h) {
        String command = CompanionLocalCommands.route("расскажи 10 умений", "Олег");
        h.assertTrue("companion abilities 10".equals(command), "«расскажи 10 умений» -> " + command);
        String answer = CompanionAbilities.answer(command, new java.util.Random(10));
        List<String> items = items(answer);
        h.assertTrue(items.size() == 10, "the answer names " + items.size() + " abilities: " + answer);
        h.assertTrue(new HashSet<>(items).size() == 10, "the answer repeats an ability: " + answer);
        for (String item : items)
            h.assertTrue(CompanionAbilities.phrases().contains(item), "not a registered ability: «" + item + "» in " + answer);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theAskInOtherWordsIsLocalAndOtherQuestionsGoToTheModel(GameTestHelper h) {
        List<String> missed = new ArrayList<>();
        for (String phrase : new String[]{"что ты умеешь", "что умеешь?", "Олег, что ты умеешь", "расскажи, что ты умеешь",
                "перечисли свои умения", "назови 3 умения", "расскажи мне 10 своих умений",
                "расскажи о своих умениях", "что ты умеешь, Олег",
                // The polite word in the middle and the word of repetition: the player says both, and neither is a question
                // about a thing, so the model must not be asked (review 24.11).
                "расскажи, пожалуйста, что ты умеешь", "расскажи пожалуйста свои умения", "что ты ещё умеешь",
                "Олег, что ты еще умеешь?", "расскажи ещё, что ты умеешь",
                // «всё, что ты умеешь», «ещё раз» and the polite word after «мне»: three more ways a player asks the same
                // question, each used to fall through to the model (judge 25.11).
                "расскажи всё, что ты умеешь", "расскажи ещё раз, что ты умеешь", "расскажи мне, пожалуйста, что ты умеешь"}) {
            String command = CompanionLocalCommands.route(phrase, "Олег");
            if (command == null || !command.startsWith("companion abilities ")) missed.add(phrase + " -> " + command);
        }
        h.assertTrue(missed.isEmpty(), "these asks fell through to the model: " + missed);
        for (String phrase : new String[]{"расскажи, пожалуйста, что ты умеешь", "что ты ещё умеешь",
                "расскажи ещё раз, что ты умеешь", "расскажи мне, пожалуйста, что ты умеешь"})
            h.assertTrue("companion abilities 5".equals(CompanionLocalCommands.route(phrase, "Олег")),
                    "mnimar's phrasing «" + phrase + "» -> " + CompanionLocalCommands.route(phrase, "Олег"));
        // «расскажи всё, что ты умеешь» asks for the whole list, not the five of a sample.
        for (String phrase : new String[]{"расскажи всё, что ты умеешь", "расскажи все, что ты умеешь"})
            h.assertTrue(("companion abilities " + CompanionAbilities.size()).equals(CompanionLocalCommands.route(phrase, "Олег")),
                    "«" + phrase + "» -> " + CompanionLocalCommands.route(phrase, "Олег"));
        for (String phrase : new String[]{"что ты умеешь делать с медью", "Ты умеешь строить дом?", "расскажи про лошадь"})
            h.assertTrue(CompanionLocalCommands.route(phrase, "Олег") == null,
                    "«" + phrase + "» -> " + CompanionLocalCommands.route(phrase, "Олег"));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aNumberTooBigToParseStillAnswers(GameTestHelper h) {
        // A player may say any number: «1000000000000 умений» is more than the list, not an error.
        String command = CompanionLocalCommands.route("расскажи 1000000000000 умений", "Олег");
        h.assertTrue(("companion abilities " + CompanionAbilities.size()).equals(command),
                "«расскажи 1000000000000 умений» -> " + command);
        String answer = CompanionAbilities.answer(command);
        h.assertTrue(items(answer).size() == CompanionAbilities.size(),
                "the answer names " + items(answer).size() + " abilities: " + answer);
        // Digits no int can hold either: the answer is still the whole list.
        String longDigits = "9".repeat(30);
        h.assertTrue(("companion abilities " + CompanionAbilities.size()).equals(CompanionLocalCommands.route("расскажи " + longDigits + " умений", "Олег")),
                "«расскажи " + longDigits + " умений» was not answered with the whole list");
        h.succeed();
    }

    /** «Бить Дракона Края мечом» off: only the sword at the sitting dragon leaves the list. */
    @GameTest(template = "empty")
    public static void theSwordAtTheDragonIsListedOnlyWhileEnabled(GameTestHelper h) {
        String phrase = "расскажи все умения";
        String command = CompanionLocalCommands.route(phrase, "Олег");
        Set<String> enabled = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT)));
        Set<String> disabled = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(),
                AbilitySettings.DEFAULT.with(AbilitySettings.Switch.SWORD_AT_DRAGON, false))));
        h.assertTrue(enabled.remove("рублю севшего на портал дракона, когда все кристаллы разбиты") && enabled.equals(disabled),
                "The switch must hide only the sword at the dragon: " + disabled);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theFeaturesOfTheReleasesAreNamedToo(GameTestHelper h) {
        // Features a player asks for by name that shipped before 0.0.5: the snow golem beside the iron one (PR #193),
        // the Nether trip for quartz and netherrack (PR #182), the village buildings (PR #165), and the dragon at the
        // end of the long goal (PR #38). None of them is a new action — they are all already in the codec's list — so
        // only the phrases can leave them out, and «что ты умеешь» would never mention them.
        String all = String.join(" | ", CompanionAbilities.phrases());
        h.assertTrue(all.contains("снеговик"), "the snow golem is not named: " + all);
        h.assertTrue(all.contains("Незер"), "the Nether trip is not named: " + all);
        h.assertTrue(all.contains("кузниц") || all.contains("постройк"), "the village buildings are not named: " + all);
        CompanionAbilities.Ability goal = abilityWithAction("pursue_goal");
        h.assertTrue(goal.phrase().contains("дракон"), "the long goal does not name the dragon: «" + goal.phrase() + "»");
        // Bone meal shipped in 0.0.4 (PR #190: «удобри огород», «удобри две грядки», «вырасти дерево»), and the garden
        // phrase named only «делаю грядки, собираю урожай и компост»: the word «удобряю» never appeared, so «что ты умеешь»
        // never told a player he could do it.
        CompanionAbilities.Ability garden = abilityWithAction("use_bone_meal");
        h.assertTrue(garden.phrase().contains("удобряю"), "bone meal is not named: «" + garden.phrase() + "»");
        // «Подбери» is pick_up, an order of its own; «погуляй» is wander, not the follow the phrase named.
        h.assertTrue(all.contains("подбираю"), "picking up what lies nearby is not named: " + all);
        h.assertTrue(all.contains("гуляю"), "walking about on his own is not named: " + all);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void thePhrasesNameTheWorkTheCodeReallyDoes(GameTestHelper h) {
        // Three phrases did not match what the code does (judge 25.11): the guard follows the player, not a place; a
        // store order may name a barrel, a furnace or a hopper, not only a chest; a stripped log is obtain_item's own
        // chain of gather_wood and strip_log with his axe. Every miss is collected, so one run names all three.
        List<String> wrong = new ArrayList<>();
        CompanionAbilities.Ability guard = abilityWithAction("protect");
        if (!guard.phrase().contains("тебя") || guard.phrase().contains("место"))
            wrong.add("the guard follows the player, not a place: «" + guard.phrase() + "»");
        CompanionAbilities.Ability storage = abilityWithAction("store_items");
        if (!(storage.phrase().contains("бочк") && storage.phrase().contains("печ") && storage.phrase().contains("воронк")))
            wrong.add("the containers the code handles are not named: «" + storage.phrase() + "»");
        CompanionAbilities.Ability wood = abilityWithAction("gather_wood");
        if (!wood.phrase().contains("обтёсываю")) wrong.add("log stripping is not named: «" + wood.phrase() + "»");
        h.assertTrue(wrong.isEmpty(), "the phrases do not match the code: " + wrong);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void phrasesPromiseOnlyWhatTheCodeDelivers(GameTestHelper h) {
        CompanionAbilities.Ability goal = abilityWithAction("pursue_goal");
        h.assertTrue(goal.phrase().contains("смогу"), "the long goal does not say how far he goes: «" + goal.phrase() + "»");
        h.assertTrue(!goal.phrase().contains("до конца"), "the long goal claims to be finished: «" + goal.phrase() + "»");
        CompanionAbilities.Ability home = abilityWithAction("set_home");
        h.assertTrue(home.phrase().contains("запоминаю"), "the home is not named as a memory: «" + home.phrase() + "»");
        h.assertTrue(!home.phrase().contains("ставлю"), "the home reads as building a house: «" + home.phrase() + "»");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theChatPathAnswersTheAbilitiesQuestion(GameTestHelper h) {
        // The phrase as a player says it, routed as the chat screen routes it, then answered through the local path the
        // screen uses: the line it shows and the exchange it records for the model. Deleting the abilities branch of
        // that path leaves the phrase to the model, and this test goes red.
        String phrase = "расскажи 3 умения";
        String action = CompanionLocalCommands.route(phrase, "Олег");
        h.assertTrue(action != null, "«" + phrase + "» was not routed locally");
        String answer = CompanionLocalAnswers.answer(action, phrase, CompanionDiagnostics.newTrace(), new java.util.Random(7), AbilitySettings.DEFAULT);
        h.assertTrue(answer != null, "the local answer path skipped «" + phrase + "»");
        h.assertTrue(answer.equals(CompanionAbilities.answer(action, new java.util.Random(7))), "the chat path answers «" + answer + "», not the registry");
        List<com.google.gson.JsonObject> history = OpenRouterClient.historySnapshot();
        h.assertTrue(history.size() >= 2, "the exchange was not recorded for the model: " + history.size() + " entries");
        var recorded = history.subList(history.size() - 2, history.size());
        h.assertTrue("user".equals(recorded.get(0).get("role").getAsString())
                        && phrase.equals(recorded.get(0).get("content").getAsString()),
                "the player's phrase is not the user turn: " + recorded.get(0));
        h.assertTrue("assistant".equals(recorded.get(1).get("role").getAsString())
                        && answer.equals(recorded.get(1).get("content").getAsString()),
                "his answer is not the assistant turn: " + recorded.get(1));
        h.succeed();
    }

    /** «Копать блок под прицелом» off: «расскажи все умения» does not offer the aimed block, and only that ability goes. */
    @GameTest(template = "empty")
    public static void theAimedBlockIsListedOnlyWhileEnabled(GameTestHelper h) {
        String command = CompanionLocalCommands.route("расскажи все умения", "Олег");
        String aimed = abilityWithAction(CompanionBlockOrder.ACTION).phrase();
        String disabled = CompanionAbilities.answer(command, AbilitySettings.DEFAULT.with(AbilitySettings.Switch.BREAK_TARGET, false));
        List<String> expected = CompanionAbilities.phrases().stream().filter(item -> !item.equals(aimed)).toList();
        h.assertTrue(items(CompanionAbilities.answer(command)).contains(aimed), "Enabled aimed block is missing");
        h.assertTrue(new HashSet<>(items(disabled)).equals(new HashSet<>(expected)), "Switched off, the aimed block is still offered: " + disabled);
        h.succeed();
    }

    private static final List<String> CRYSTALS_FROM_A_COLUMN = List.of("выламываю решётку вокруг кристалла Края", "без лука разбиваю кристаллы Края мечом со столба");

    /** Of the End's crystals he offers what the three switches leave him: the bow always, the cage and the blow only with their own and the column's on. */
    @GameTest(template = "empty")
    public static void theCrystalsAreOfferedOnlyTheWaysSwitchedOn(GameTestHelper h) {
        String phrase = "расскажи все умения";
        String command = CompanionLocalCommands.route(phrase, "Олег");
        for (int bits = 0; bits < 8; bits++) {
            boolean way = (bits & 1) != 0, cages = (bits & 2) != 0, byHand = (bits & 4) != 0;
            AbilitySettings settings = AbilitySettings.DEFAULT.with(AbilitySettings.Switch.BUILD_WAY, way)
                    .with(AbilitySettings.Switch.CRYSTAL_CAGES, cages).with(AbilitySettings.Switch.CRYSTALS_BY_HAND, byHand);
            String answer = CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), settings);
            h.assertTrue(answer.contains("сбиваю кристаллы Края стрелами") && answer.contains(CRYSTALS_FROM_A_COLUMN.get(0)) == (way && cages)
                    && answer.contains(CRYSTALS_FROM_A_COLUMN.get(1)) == (way && byHand), "way=" + way + " cages=" + cages + " byHand=" + byHand + ": " + answer);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyTheBuildWayPhraseDisappearsWhenTheWayIsOff(GameTestHelper h) {
        String phrase = "расскажи все умения";
        String command = CompanionLocalCommands.route(phrase, "Олег");
        String buildWay = "строю себе столб к недоступному блоку";
        var enabled = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT)));
        var disabled = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT.with(AbilitySettings.Switch.BUILD_WAY, false))));
        h.assertTrue(enabled.remove(buildWay) && enabled.removeAll(CRYSTALS_FROM_A_COLUMN) && enabled.equals(disabled),
                "The switch must remove only what he does from a column: " + disabled);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyTheActivityOfferDisappearsWhenErrandsAreOff(GameTestHelper h) {
        String phrase = "расскажи все умения";
        String command = CompanionLocalCommands.route(phrase, "Олег");
        var enabled = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT)));
        var disabled = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT.with(AbilitySettings.Switch.ACTIVITY_OFFERS, false))));
        h.assertTrue(enabled.remove("предлагаю подходящие дела и берусь за них после твоего согласия") && enabled.equals(disabled),
                "The switch must remove only the offer of errands");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theChatListsTheCaveGuideOnlyWhileEnabled(GameTestHelper h) {
        String phrase = "расскажи все умения";
        String command = CompanionLocalCommands.route(phrase, "Олег");
        String caveGuide = abilityWithAction("find_cave_exit").phrase();
        String enabled = CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT);
        String disabled = CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT.with(AbilitySettings.Switch.CAVE_EXIT, false));
        List<String> expected = CompanionAbilities.phrases().stream().filter(item -> !item.equals(caveGuide)).toList();
        h.assertTrue(items(enabled).contains(caveGuide), "Enabled cave guide is missing from the chat reply");
        h.assertTrue(items(disabled).size() == expected.size() && new HashSet<>(items(disabled)).equals(new HashSet<>(expected)),
                "Disabling cave guidance must hide only that ability: " + disabled);
        h.assertTrue(disabled.contains("из " + expected.size()), "The count includes the disabled cave guide: " + disabled);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dreamSwitchHidesOnlyTheDreamQuestion(GameTestHelper h) {
        String command = CompanionLocalCommands.route("расскажи все умения", "Олег");
        var enabled = new HashSet<>(items(CompanionAbilities.answer(command)));
        var disabled = new HashSet<>(items(CompanionAbilities.answer(command, AbilitySettings.DEFAULT.with(AbilitySettings.Switch.DREAMS, false))));
        h.assertTrue(enabled.remove(abilityWithAction(dev.aicompanion.dream.Dreams.QUESTION).phrase())
                && enabled.equals(disabled), "Disabling dreams must hide exactly the question");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void cameraSwitchOnlyHidesTheLocalCameraAbility(GameTestHelper h) {
        String phrase = "расскажи все умения";
        String command = CompanionLocalCommands.route(phrase, "Олег");
        var enabled = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT)));
        var disabled = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT.with(AbilitySettings.Switch.CAMERA, false))));
        h.assertTrue(enabled.remove(abilityWithAction(CompanionAbilities.CAMERA_ACTION).phrase()) && enabled.equals(disabled),
                "Disabling the camera must hide exactly its own ability");
        h.assertTrue(!CompanionPlanCodec.ACTIONS.contains(CompanionAbilities.CAMERA_ACTION), "A model cannot switch the player's camera");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theRegistryMatchesTheActionsAndDeedsOfTheCode(GameTestHelper h) {
        // The same check the class runs at load: the shipped registry passes it in both directions.
        CompanionAbilities.verify(CompanionAbilities.all());
        Set<String> claimedActions = new HashSet<>();
        Set<String> claimedDeeds = new HashSet<>();
        for (CompanionAbilities.Ability ability : CompanionAbilities.all()) {
            h.assertTrue(!ability.phrase().isBlank() && ability.phrase().length() <= CompanionAbilities.MAX_PHRASE,
                    "not a short phrase: «" + ability.phrase() + "»");
            h.assertTrue(!ability.actions().isEmpty() || !ability.deeds().isEmpty(), "no action or deed behind «" + ability.phrase() + "»");
            for (String action : ability.actions()) {
                h.assertTrue(CompanionPlanCodec.ACTIONS.contains(action) || CompanionBlockOrder.ACTION.equals(action) || CompanionAbilities.CAMERA_ACTION.equals(action)
                        || dev.aicompanion.dream.Dreams.QUESTION.equals(action)
                        || CompanionAbilities.KEEP_GIFT_ACTION.equals(action) || CompanionAbilities.BREATH_BET_ACTION.equals(action) || CompanionAbilities.FACT_ACTION.equals(action) || dev.aicompanion.entity.CompanionWorldClock.ACTION.equals(action)
                        || dev.aicompanion.entity.CompanionNewYear.SNOWBALLS.equals(action) || dev.aicompanion.entity.CompanionNewYear.FIREWORKS.equals(action)
                        || dev.aicompanion.entity.CompanionGestures.ACTION.equals(action),
                        "«" + ability.phrase() + "» names an unknown action: " + action);
                claimedActions.add(action);
            }
            for (String deed : ability.deeds()) {
                h.assertTrue(CompanionAutonomy.deedNames().contains(deed),
                        "«" + ability.phrase() + "» names a deed the autonomy does not have: " + deed);
                claimedDeeds.add(deed);
            }
        }
        for (String action : CompanionPlanCodec.ACTIONS)
            h.assertTrue(claimedActions.contains(action), "the codec accepts " + action + ", but no ability names it");
        for (String deed : CompanionAutonomy.deedNames())
            h.assertTrue(claimedDeeds.contains(deed), "the autonomy has the deed " + deed + ", but no ability names it");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aDeedWithoutAPhraseFailsNamingIt(GameTestHelper h) {
        List<CompanionAbilities.Ability> probe = withoutDeed(CompanionAbilities.all(), "COLLECT");
        try {
            CompanionAbilities.verify(probe);
            h.fail("A deed without a phrase was accepted: COLLECT");
        } catch (IllegalStateException refused) {
            h.assertTrue(refused.getMessage().contains("COLLECT"), "the refusal does not name the deed: " + refused.getMessage());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aPhraseAboutADeedThatDoesNotExistFailsNamingIt(GameTestHelper h) {
        List<CompanionAbilities.Ability> probe = new ArrayList<>(CompanionAbilities.all());
        probe.add(new CompanionAbilities.Ability("играю в карты", List.of("obtain_item"), List.of("PLAY_CARDS")));
        try {
            CompanionAbilities.verify(probe);
            h.fail("A phrase about the deed PLAY_CARDS was accepted");
        } catch (IllegalStateException refused) {
            h.assertTrue(refused.getMessage().contains("PLAY_CARDS"), "the refusal does not name the deed: " + refused.getMessage());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aPlanActionWithoutAPhraseFailsNamingIt(GameTestHelper h) {
        List<CompanionAbilities.Ability> probe = withoutAction(CompanionAbilities.all(), "store_items");
        try {
            CompanionAbilities.verify(probe);
            h.fail("A plan action without a phrase was accepted: store_items");
        } catch (IllegalStateException refused) {
            h.assertTrue(refused.getMessage().contains("store_items"), "the refusal does not name the action: " + refused.getMessage());
        }
        h.succeed();
    }

    /**
     * A forgotten phrase is this test's failure, not the player's crash: with the fishing PR merged and no phrase for fish, the class
     * failed to load and «что ты умеешь» took the game down (review 24.11). At load the registry is kept as written.
     */
    @GameTest(template = "empty")
    public static void aForgottenPhraseAtLoadStillLeavesAnAnswer(GameTestHelper h) {
        List<CompanionAbilities.Ability> probe = withoutAction(CompanionAbilities.all(), "store_items");
        List<CompanionAbilities.Ability> loaded = CompanionAbilities.loaded(probe);
        h.assertTrue(loaded.equals(probe), "The registry at load is not the one written: " + loaded.size() + " of " + probe.size());
        h.succeed();
    }

    /** The registry with one deed taken out of every ability that names it, as a new deed without a phrase would look. */
    private static List<CompanionAbilities.Ability> withoutDeed(List<CompanionAbilities.Ability> abilities, String deed) {
        List<CompanionAbilities.Ability> probe = new ArrayList<>();
        for (CompanionAbilities.Ability ability : abilities) {
            List<String> deeds = new ArrayList<>(ability.deeds());
            deeds.remove(deed);
            probe.add(new CompanionAbilities.Ability(ability.phrase(), ability.actions(), deeds));
        }
        return probe;
    }

    /** The registry with one plan action taken out of every ability that names it, as a new action without a phrase would look. */
    private static List<CompanionAbilities.Ability> withoutAction(List<CompanionAbilities.Ability> abilities, String action) {
        List<CompanionAbilities.Ability> probe = new ArrayList<>();
        for (CompanionAbilities.Ability ability : abilities) {
            List<String> actions = new ArrayList<>(ability.actions());
            actions.remove(action);
            probe.add(new CompanionAbilities.Ability(ability.phrase(), actions, ability.deeds()));
        }
        return probe;
    }

    /** The ability that names the given plan action, so a test can check what its phrase promises. */
    private static CompanionAbilities.Ability abilityWithAction(String action) {
        for (CompanionAbilities.Ability ability : CompanionAbilities.all())
            if (ability.actions().contains(action)) return ability;
        throw new IllegalStateException("No ability names the action " + action);
    }

    /** The abilities the answer names, as the player reads them: a numbered line each. */
    private static List<String> items(String answer) {
        int at = answer.indexOf(": ");
        String body = at < 0 ? answer : answer.substring(at + 2);
        List<String> items = new ArrayList<>();
        for (String part : body.split("; ")) {
            String item = part.strip().replaceFirst("^\\d+\\)\\s*", "").replaceFirst("\\.$", "");
            if (!item.isEmpty()) items.add(item);
        }
        return items;
    }

    /** «Помогает рубить» off: the help with chopping leaves the list and its count; felling and giving on a command stay. */
    @GameTest(template = "empty")
    public static void theChopHelpIsListedOnlyWhileEnabled(GameTestHelper h) {
        String phrase = "расскажи все умения";
        String command = CompanionLocalCommands.route(phrase, "Олег");
        String help = CompanionAbilities.all().stream().filter(ability -> ability.deeds().contains("HELP_CHOP")).findFirst().orElseThrow().phrase();
        String enabled = CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT);
        String disabled = CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT.with(AbilitySettings.Switch.CHOP_HELP, false));
        List<String> expected = CompanionAbilities.phrases().stream().filter(item -> !item.equals(help)).toList();
        h.assertTrue(items(enabled).contains(help) && enabled.contains("из " + CompanionAbilities.size()), "Enabled help is missing: " + enabled);
        h.assertTrue(items(disabled).size() == expected.size() && new HashSet<>(items(disabled)).equals(new HashSet<>(expected)),
                "Switched off, only the help must go: " + disabled);
        h.assertTrue(disabled.contains("из " + expected.size()), "The count includes the switched-off help: " + disabled);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void fourSwitchesHideOnlyTheAbilitiesSwitchedOff(GameTestHelper h) {
        String phrase = "расскажи все умения";
        String command = CompanionLocalCommands.route(phrase, "Олег");
        String help = CompanionAbilities.all().stream().filter(ability -> ability.deeds().contains("HELP_CHOP")).findFirst().orElseThrow().phrase();
        String buildWay = "строю себе столб к недоступному блоку";
        for (boolean chop : new boolean[]{false, true}) for (boolean way : new boolean[]{false, true}) {
            String answer = CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT.with(AbilitySettings.Switch.CHOP_HELP, chop).with(AbilitySettings.Switch.BUILD_WAY, way));
            Set<String> expected = new HashSet<>(CompanionAbilities.phrases());
            if (!chop) expected.remove(help);
            if (!way) { expected.remove(buildWay); expected.removeAll(CRYSTALS_FROM_A_COLUMN); }
            Set<String> actual = new HashSet<>(items(answer));
            h.assertTrue(actual.equals(expected), "chop=" + chop + " way=" + way + " listed wrong abilities: " + answer);
            h.assertTrue(actual.size() == expected.size() && answer.contains("из " + expected.size()),
                    "chop=" + chop + " way=" + way + " gave a wrong count: " + answer);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void activityAndBuildingSwitchesOnlyHideTheirOwnAbilities(GameTestHelper h) {
        String phrase = "расскажи все умения";
        String command = CompanionLocalCommands.route(phrase, "Олег");
        var enabled = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT)));
        var disabled = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT.with(AbilitySettings.Switch.ACTIVITY_OFFERS, false))));
        var strict = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT.with(AbilitySettings.Switch.PLAYER_BLOCKS, false))));
        var noChest = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT.with(AbilitySettings.Switch.SITE_CHEST, false))));
        var withChest = new HashSet<>(enabled);
        h.assertTrue(withChest.remove("беру материалы из сундуков на стройке и рядом с ней") && withChest.equals(noChest),
                "Disabling the site chest must only hide its own ability");
        var all = new HashSet<>(enabled);
        h.assertTrue(all.remove("достраиваю дом с учётом твоих замен в чертеже") && all.equals(strict),
                "The player block switch must leave the normal building ability available");
        h.assertTrue(enabled.remove("предлагаю подходящие дела и берусь за них после твоего согласия") && enabled.equals(disabled),
                "The switch must remove only the offer of errands");
        h.succeed();
    }

    /** «Оценивать опасность» off: only the weighing of his strength leaves the list. */
    @GameTest(template = "empty")
    public static void theDangerSenseIsListedOnlyWhileEnabled(GameTestHelper h) {
        String phrase = "расскажи все умения";
        String command = CompanionLocalCommands.route(phrase, "Олег");
        var enabled = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT)));
        var disabled = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT.with(AbilitySettings.Switch.DANGER_SENSE, false))));
        h.assertTrue(enabled.remove("перед боем оцениваю силы: от толпы, которая мне не по силам, отхожу") && enabled.equals(disabled),
                "The switch must hide only the weighing of strength: " + disabled);
        h.succeed();
    }

    /** Every switch off in turn: only the abilities of that switch leave the list, all the others stay. */
    @GameTest(template = "empty")
    public static void everySwitchHidesOnlyItsOwnAbilities(GameTestHelper h) {
        String phrase = "расскажи все умения";
        String command = CompanionLocalCommands.route(phrase, "Олег");
        Set<String> all = new HashSet<>(items(CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT)));
        h.assertTrue(all.equals(new HashSet<>(CompanionAbilities.phrases())), "The list with every switch on is not the registry: " + all);
        Map<AbilitySettings.Switch, Set<String>> hidden = Map.ofEntries(
                Map.entry(AbilitySettings.Switch.CAVE_EXIT, Set.of("помню наш спуск и вывожу из пещеры")),
                Map.entry(AbilitySettings.Switch.SAMPLE_ORDER, Set.of("приношу предметы по образцу из твоей руки")),
                Map.entry(AbilitySettings.Switch.BREAK_TARGET, Set.of("ломаю один блок под твоим прицелом и подбираю добычу")),
                Map.entry(AbilitySettings.Switch.DEATH_PLACES, Set.of("помню твои смерти и что там выпало, вожу к ним")),
                Map.entry(AbilitySettings.Switch.HORSE, Set.of("приручаю лошадь, осла, мула или верблюда и еду за тобой, ламу веду")),
                Map.entry(AbilitySettings.Switch.BOAT_CROSSING, Set.of("сажусь за вёсла, везу тебя по заданному курсу и причаливаю по команде")),
                Map.entry(AbilitySettings.Switch.ACTIVITY_OFFERS, Set.of("предлагаю подходящие дела и берусь за них после твоего согласия")),
                Map.entry(AbilitySettings.Switch.ROOM_ENTRY, Set.of("захожу к тебе в помещение и закрываю за собой дверь")),
                Map.entry(AbilitySettings.Switch.PLAYER_BLOCKS, Set.of("достраиваю дом с учётом твоих замен в чертеже")),
                Map.entry(AbilitySettings.Switch.SITE_CHEST, Set.of("беру материалы из сундуков на стройке и рядом с ней")),
                Map.entry(AbilitySettings.Switch.FOUNDATION, Set.of("расчищаю площадки и кладу фундаменты через меню стройки")),
                Map.entry(AbilitySettings.Switch.CHOP_HELP, Set.of("помогаю тебе рубить: валю соседнее дерево и отдаю брёвна")),
                Map.entry(AbilitySettings.Switch.BUILD_WAY, Set.of("строю себе столб к недоступному блоку",
                        "выламываю решётку вокруг кристалла Края", "без лука разбиваю кристаллы Края мечом со столба")),
                Map.entry(AbilitySettings.Switch.IRON_DOORS, Set.of("прохожу железные двери по кнопке, рычагу или плите")),
                Map.entry(AbilitySettings.Switch.CAMERA, Set.of("могу показать тебе мир своими глазами по клавише камеры")),
                Map.entry(AbilitySettings.Switch.DANGER_SENSE, Set.of("перед боем оцениваю силы: от толпы, которая мне не по силам, отхожу")),
                Map.entry(AbilitySettings.Switch.DREAMS, Set.of("рассказываю о мечте, сам собираю материалы и строю")),
                Map.entry(AbilitySettings.Switch.FINDS_BUILDINGS, Set.of("нахожу в Незере адскую крепость и веду к ней")),
                Map.entry(AbilitySettings.Switch.LEADS_TO_BUILDINGS, Set.of("веду к деревне или особняку, в пустыню или джунгли, говорю, где они")),
                Map.entry(AbilitySettings.Switch.SWORD_AT_DRAGON, Set.of("рублю севшего на портал дракона, когда все кристаллы разбиты")),
                Map.entry(AbilitySettings.Switch.CRYSTAL_CAGES, Set.of("выламываю решётку вокруг кристалла Края")),
                Map.entry(AbilitySettings.Switch.CRYSTALS_BY_HAND, Set.of("без лука разбиваю кристаллы Края мечом со столба")));
        for (AbilitySettings.Switch sw : AbilitySettings.Switch.values()) {
            Set<String> expectedHidden = hidden.get(sw);
            h.assertTrue(expectedHidden != null && !expectedHidden.isEmpty(), "No expected phrases for " + sw);
            String disabled = CompanionLocalAnswers.answer(command, phrase, CompanionDiagnostics.newTrace(), AbilitySettings.DEFAULT.with(sw, false));
            Set<String> actual = new HashSet<>(items(disabled));
            Set<String> gone = new HashSet<>(all);
            gone.removeAll(actual);
            Set<String> expected = new HashSet<>(all);
            expected.removeAll(expectedHidden);
            h.assertTrue(actual.equals(expected) && gone.equals(expectedHidden),
                    "Switch " + sw + " hides " + gone + ", expected only " + expectedHidden + ": " + disabled);
            h.assertTrue(disabled.contains("из " + expected.size()), "Switch " + sw + " gives a wrong count: " + disabled);
        }
        h.succeed();
    }

    /**
     * «Новогодний Олег» off: only the snowballs and the salute leave the list. The client's settings are loaded for this
     * one synchronous call, in a batch of its own.
     */
    @GameTest(template = "empty", batch = "abilities_new_year")
    public static void theNewYearAbilitiesLeaveOnlyWithTheirSwitchOff(GameTestHelper h) {
        boolean loaded = OpenRouterConfig.SPEC.isLoaded();
        if (!loaded) ConfigTracker.acceptSyncedConfig(ModConfigs.getModConfigs(AICompanionMod.MOD_ID).getFirst(), new byte[0]);
        boolean before = OpenRouterConfig.NEW_YEAR.get();
        try {
            String phrase = "расскажи все умения";
            String command = CompanionLocalCommands.route(phrase, "Олег");
            OpenRouterConfig.NEW_YEAR.set(true);
            Set<String> on = new HashSet<>(items(CompanionAbilities.answer(command)));
            OpenRouterConfig.NEW_YEAR.set(false);
            Set<String> off = new HashSet<>(items(CompanionAbilities.answer(command)));
            Set<String> gone = new HashSet<>(on);
            gone.removeAll(off);
            h.assertTrue(on.containsAll(off) && gone.equals(Set.of("играю с тобой в снежки настоящими снежками",
                            "запускаю салют настоящими ракетами и сам их делаю")), "The switch takes out: " + gone);
        } finally {
            OpenRouterConfig.NEW_YEAR.set(before);
            if (!loaded) OpenRouterConfig.SPEC.acceptConfig(null);
        }
        h.succeed();
    }
}
