package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionConversation;
import dev.aicompanion.CompanionFacts;
import dev.aicompanion.client.CompanionFactCommands;
import dev.aicompanion.client.CompanionLocalCommands;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Facts without the model (idea 26DKY): the phrase, the history, what stands around the player. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFactTests {
    @GameTest(template = "empty")
    public static void theWholeAskForAFactIsLocal(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        for (String phrase : new String[]{"расскажи что-нибудь интересное про Minecraft", "Расскажи что нибудь интересное про майнкрафт!",
                "расскажи факт", "Олег, расскажи факт", "расскажи мне какой-нибудь интересный факт о майнкрафте", "расскажи ещё факт",
                "расскажи факт, Олег", "давай расскажи факт из майнкрафта, пожалуйста", "расскажешь интересный факт?", "а ты знал?", "Олег, а ты знал?"})
            if (!CompanionFactCommands.COMMAND.equals(CompanionLocalCommands.route(phrase, "Олег"))) wrong.add("missed: " + phrase);
        for (String phrase : new String[]{"не рассказывай факт", "не надо, расскажи лучше не факт", "ты рассказал факт?", "ты знал?",
                "а ты знал, что криперы боятся кошек?", "расскажи 5 фактов", "расскажи факт про криперов", "расскажи факт и иди за мной",
                "расскажи факт, а потом копай", "расскажи что-нибудь интересное", "расскажи что-нибудь интересное про себя", "это факт",
                "факт?", "расскажи анекдот", "расскажи о своих умениях"})
            if (CompanionFactCommands.COMMAND.equals(CompanionLocalCommands.route(phrase, "Олег"))) wrong.add("taken: " + phrase);
        h.assertTrue(wrong.isEmpty(), wrong.toString());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theSwitchOffLeavesThePhraseToTheModel(GameTestHelper h) {
        var was = CompanionFactCommands.on;
        try {
            CompanionFactCommands.on = () -> false;
            h.assertTrue(CompanionLocalCommands.route("расскажи факт", "Олег") == null, "switched off, yet taken");
            h.assertTrue(!dev.aicompanion.client.CompanionAbilities.answer(
                    CompanionLocalCommands.route("расскажи все умения", "Олег"), new Random(1)).contains("расскажи факт"),
                    "switched off, yet listed among the abilities");
        } finally {
            CompanionFactCommands.on = was;
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void noFactComesAgainWithinTheHourNorAmongTheLastTwenty(GameTestHelper h) {
        h.assertTrue(CompanionFacts.ALL.size() >= 60, "facts: " + CompanionFacts.ALL.size());
        var facts = new CompanionFacts();
        var random = new Random(3);
        List<String> told = new ArrayList<>();
        for (int i = 0; i < CompanionFacts.ALL.size(); i++) told.add(facts.poll(i, Set.of("nether"), false, random));
        h.assertTrue(!told.contains(null) && new HashSet<>(told).size() == told.size(), "a repeat within the hour");
        h.assertTrue(facts.poll(CompanionFacts.HOUR - 1, Set.of(), false, random) == null, "a repeat within the hour once all are told");
        // Long after the hour the last twenty still wait.
        var later = new HashSet<String>();
        for (int i = 0; i < CompanionFacts.ALL.size() - CompanionFacts.RECENT; i++)
            later.add(facts.poll(2 * CompanionFacts.HOUR, Set.of(), false, random));
        for (String last : told.subList(told.size() - CompanionFacts.RECENT, told.size()))
            h.assertTrue(!later.stream().limit(1).toList().contains(last), "one of the last twenty came first: " + last);
        var fresh = new CompanionFacts();
        List<String> order = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            String fact = fresh.poll(i * CompanionFacts.HOUR, Set.of(), false, random);
            h.assertTrue(!order.subList(Math.max(0, order.size() - CompanionFacts.RECENT), order.size()).contains(fact), "among the last twenty: " + fact);
            order.add(fact);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void everyFactIsSpokenTextWithKnownTags(GameTestHelper h) {
        var texts = new HashSet<String>();
        for (var fact : CompanionFacts.ALL) {
            h.assertTrue(texts.add(fact.text()), "twice: " + fact.text());
            h.assertTrue(fact.text().length() <= 200 && !fact.text().contains("?") && !fact.text().matches(".*\\p{N}.*"), "not spoken text: " + fact.text());
            for (String tag : fact.tags()) {
                var id = tag.contains(":") ? ResourceLocation.withDefaultNamespace(tag.substring(tag.indexOf(':') + 1)) : null;
                boolean known = tag.startsWith("item:") ? BuiltInRegistries.ITEM.containsKey(id)
                        : tag.startsWith("mob:") ? BuiltInRegistries.ENTITY_TYPE.containsKey(id)
                        : tag.startsWith("biome:") ? h.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME).containsKey(id)
                        : Set.of("nether", "end", "night", "cave", "mountain", "badlands").contains(tag);
                h.assertTrue(known, "unknown tag " + tag + " of " + fact.text());
            }
        }
        long shortOnes = CompanionFacts.ALL.stream().filter(fact -> CompanionConversation.fitsMurmur(fact.text())).count();
        h.assertTrue(shortOnes >= 60, "facts short enough for his own remarks: " + shortOnes);
        var facts = new CompanionFacts();
        for (long i = 0; i < shortOnes; i++)
            h.assertTrue(CompanionConversation.fitsMurmur(facts.poll(i, Set.of(), true, new Random(i))), "a long one on his own");
        h.assertTrue(facts.poll(shortOnes, Set.of(), true, new Random()) == null, "a long one once the short ones are told");
        // Rarer than murmurs at any setting of the pause.
        for (int percent : new int[]{25, 100, 400})
            for (int jitter : new int[]{0, 12345, -1})
                h.assertTrue(CompanionFacts.gap(percent, jitter) > 2L * CompanionConversation.gap(jitter, percent), "not rarer than murmurs");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theFactsUseTheNamesOfTheRussianGame(GameTestHelper h) {
        var foreign = java.util.regex.Pattern.compile("(?iu)(?<!\\p{L})(?:блейз|страйдер|бриз|варочн|бородавк|неловк|ферментиров|спавнер|знамени"
                + "|ядро|стержень бриза|жител|зомби-жител|красн(?:ая|ой|ую) пыл|кра(?:й|я|е|ю)(?!\\p{L})|водоросл|шкаф|тропического дерева"
                + "|комочк|стол[уа]? зачарован|ослизнен|оплетени|ветряного|медленное падение)");
        List<String> wrong = CompanionFacts.ALL.stream().map(CompanionFacts.Fact::text).filter(text -> foreign.matcher(text).find()).toList();
        h.assertTrue(wrong.isEmpty(), wrong.toString());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void inAFightTheChattyAskIsHushed(GameTestHelper h) {
        for (String phrase : new String[]{"а ты знал?", "расскажешь интересный факт?"})
            h.assertTrue(CompanionLocalCommands.FIGHT_HUSH.equals(CompanionFactCommands.reply(null, phrase, true)), "chats in a fight: " + phrase);
        h.assertTrue(!CompanionLocalCommands.FIGHT_HUSH.equals(CompanionFactCommands.reply(null, "расскажешь интересный факт?", false)), "hushed in peace");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theFactFitsWhatStandsAround(GameTestHelper h) {
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        BlockPos at = h.absolutePos(new BlockPos(1, 2, 1));
        player.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        var cow = h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 2, 1));
        Set<String> around = CompanionFactCommands.around(player);
        h.assertTrue(around.contains("item:water_bucket") && around.contains("mob:cow"), "around: " + around);
        h.assertTrue(around.stream().anyMatch(tag -> tag.startsWith("biome:")), "no biome: " + around);
        cow.discard();
        var facts = new CompanionFacts();
        String told = facts.poll(0, Set.of("item:water_bucket"), false, new Random(5));
        h.assertTrue(told.contains("вода из ведра"), "not the fact of the thing in hand: " + told);
        h.assertTrue(facts.poll(1, Set.of("item:water_bucket"), false, new Random(5)) != null, "silent once the fitting one is told");
        h.succeed();
    }
}
