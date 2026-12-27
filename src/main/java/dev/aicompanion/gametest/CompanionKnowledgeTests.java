package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionKnowledge;
import dev.aicompanion.client.GameVersion;
import dev.aicompanion.client.OpenRouterClient;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Local knowledge lookup; no cloud calls. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionKnowledgeTests {
    @GameTest(template = "empty")
    public static void questionsFindTheirArticleAndSmallTalkFindsNone(GameTestHelper h) {
        h.assertTrue(CompanionKnowledge.match("Привет, как дела?").isEmpty(), "Small talk pulled an article");
        h.assertTrue(CompanionKnowledge.match("Иди за мной").isEmpty(), "A command pulled an article");
        String enchant = CompanionKnowledge.contextFor(CompanionKnowledge.match("Как зачаровать меч на остроту?"));
        h.assertTrue(enchant.contains("Справка") && enchant.length() < 7000, "Enchanting article missing or too long");
        assertFinds(h, "Расскажи, как пройти майнкрафт спидраном", "guide-speedrun.md");
        assertFinds(h, "Как убить эндер-дракона?", "end-dragon.md");
        assertFinds(h, "Через сколько снова откроется хранилище в камере испытаний?", "trial-chambers.md");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void oreQuestionsInAnyCaseFindOresButCraftAndBuildOrdersDoNot(GameTestHelper h) {
        for (String question : List.of("Где найти железо?", "Добудь 10 железа", "Накопай угля", "Добудь руду", "Где найти медь?")) {
            assertFinds(h, question, "ores-heights.md");
        }
        for (String order : List.of("Сделай железную кирку", "Дай мне золотое яблоко",
                "Построй башню высотой 10 блоков", "Подожди у входа в шахту")) {
            h.assertTrue(!names(order).contains("ores-heights.md"), "Ore article pulled by: " + order);
        }
        for (String order : List.of("Можешь быстро пройти к дому?", "Построй крепость", "Можешь убить эндермена?",
                "Положи вещи в хранилище", "Иди в деревню", "Убей зомби", "Бей монстров", "Принеси морковь",
                "Дерни рычаг", "Поставь воронку", "Наруби дерева", "Обменяй со мной вещи", "Убей животное")) {
            h.assertTrue(CompanionKnowledge.match(order).isEmpty(), "Everyday order pulled an article: " + order);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void everyArticleLoadsWithKeywordsAndBoundedVerifiedBody(GameTestHelper h) {
        h.assertTrue(!CompanionKnowledge.match("зелье незер дракон жители редстоун руда").isEmpty(), "Topic words matched nothing");
        for (var a : CompanionKnowledge.loaded()) {
            h.assertTrue(!a.keywords().isEmpty(), "No keywords in " + a.name());
            h.assertTrue(!a.body().isEmpty() && a.body().length() <= 3200, "Body empty or too long in " + a.name());
            // The model repeats remembered numbers as facts, so an article carries only what the wiki confirms.
            String body = a.body().toLowerCase(Locale.ROOT);
            h.assertTrue(!body.contains("по памяти") && !body.contains("не подтвержд"), "Unverified line in " + a.name());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void promptAndHelpNameTheRunningVersionAndBanNewerMechanics(GameTestHelper h) {
        // Built from the running game, not from a literal, so a build for another release fails here.
        SharedConstants.tryDetectVersion();
        String minecraft = SharedConstants.getCurrentVersion().getName();
        String neoforge = FMLLoader.versionInfo().neoForgeVersion();
        h.assertTrue(minecraft.equals(GameVersion.minecraft()), "GameVersion reports " + GameVersion.minecraft() + ", game reports " + minecraft);
        h.assertTrue(neoforge.equals(GameVersion.neoforge()), "GameVersion reports NeoForge " + GameVersion.neoforge() + ", loader reports " + neoforge);
        String prompt = OpenRouterClient.buildSystemPrompt(OpenRouterClient.buildPersona("Весёлый напарник.", "Гоша", Map.of()), true, "лучший друг");
        h.assertTrue(prompt.contains("Игра — Minecraft " + minecraft + " (NeoForge " + neoforge + "), и это единственная версия"),
                "System prompt does not name the running game version");
        h.assertTrue(prompt.contains("более новых версий"), "System prompt does not ban advice from newer versions");
        // «Что нового в майнкрафте?» pulls no article, so the version must reach the model from the prompt alone.
        h.assertTrue(CompanionKnowledge.match("Что нового в майнкрафте?").isEmpty(), "Small talk pulled an article");
        String help = CompanionKnowledge.contextFor(CompanionKnowledge.match("Как убить эндер-дракона?"));
        h.assertTrue(help.contains("[Справка по Minecraft " + minecraft + " (NeoForge " + neoforge + ")"),
                "Help block does not name the running game version");
        h.assertTrue(help.contains("более новых версий"), "Help block does not ban advice from newer versions");
        h.succeed();
    }

    /** The article called the villager of the blast furnace a weaponsmith who sells armour: the player paid iron for the wrong one. The jobs are asked of the game. */
    @GameTest(template = "empty")
    public static void theTradeArticleGivesEachSmithHisOwnBlockAndGoods(GameTestHelper h) {
        String article = CompanionKnowledge.contextFor(CompanionKnowledge.match("Как сделать жителя оружейником?"));
        h.assertTrue(PoiTypes.forState(Blocks.BLAST_FURNACE.defaultBlockState()).orElseThrow().is(PoiTypes.ARMORER)
                && PoiTypes.forState(Blocks.GRINDSTONE.defaultBlockState()).orElseThrow().is(PoiTypes.WEAPONSMITH), "The game changed the smiths' blocks");
        h.assertTrue(article.contains("бронник (плавильная печь)") && article.contains("оружейник (точило)") && !article.contains("доменная"), "Wrong block for a smith: " + article);
        h.assertTrue(article.contains("Бронник продаёт зачарованную алмазную броню") && !article.contains("Оружейник продаёт зачарованную алмазную броню"), "Armour is not a weaponsmith's: " + article);
        h.succeed();
    }

    /** He shoots a bow and fights a creeper that comes for them (CompanionArchery, CompanionCreeperGuard), and the prompt denied both. */
    @GameTest(template = "empty")
    public static void thePromptDoesNotDenyHisBowAndHisFightWithCreepers(GameTestHelper h) {
        String prompt = OpenRouterClient.buildSystemPrompt(OpenRouterClient.buildPersona("Весёлый напарник.", "Гоша", Map.of()), true, "лучший друг");
        h.assertTrue(prompt.contains("Лук и стрелы из сумки ты пускаешь в ход сам") && !prompt.contains("Стрельба и сложные боевые манёвры пока не реализованы"), "The prompt says he cannot shoot");
        h.assertTrue(!prompt.contains("крипера сам не бьёшь") && prompt.contains("крипера бьёшь с отбегом и только когда он идёт на вас"), "The prompt says he does not fight creepers");
        h.succeed();
    }

    private static void assertFinds(GameTestHelper h, String question, String article) {
        h.assertTrue(names(question).contains(article), article + " not found for: " + question);
    }

    private static List<String> names(String text) {
        return CompanionKnowledge.match(text).stream().map(CompanionKnowledge.Article::name).toList();
    }

    /** «Край» is the game's own Russian name of the End: the road's questions carry the article, a nether one goes with «ад», and everyday talk of what is next none. */
    @GameTest(template = "empty")
    public static void theRoadToTheEndIsAskedAboutByItsRussianName(GameTestHelper h) {
        for (String question : List.of("Как попасть в Край?", "Что нужно для Края?", "Сколько нужно очей Края?", "Как сделать око Края?", "Пошли в Край", "Где взять жемчужины Края?", "Далеко нам до Края?"))
            assertFinds(h, question, "end-dragon.md");
        for (String question : List.of("Как нам пройти игру?", "Давай пройдём игру", "Пройдём майнкрафт вместе?", "Как дойти до дракона?")) assertFinds(h, question, "guide-speedrun.md");
        assertFinds(h, "Пошли в ад", "nether.md");
        for (String talk : List.of("Что дальше?", "Встань с краю", "Подойди к краю", "Поставь блок с края крыши", "Строй дальше"))
            h.assertTrue(CompanionKnowledge.match(talk).isEmpty(), "Everyday talk pulled an article: " + talk);
        h.succeed();
    }
}
