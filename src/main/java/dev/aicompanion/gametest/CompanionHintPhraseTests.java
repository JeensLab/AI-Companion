package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.client.WorkContext;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** The phrases he tells the player to say («Скажи «…»») are direct commands: without a model's key they must work as said. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHintPhraseTests {
    private static final Pattern HINT = Pattern.compile("(?iu)скажи(?:те)?[:,]?\\s+«([^»]*)»");
    /** A comment, on its own line or behind code; a string literal is matched first and kept, so «https://» in one is no comment.
     *  Possessive: a plain * over a group recurses once per character, and the longest prompt line overflowed the stack on CI. */
    private static final Pattern COMMENT = Pattern.compile("(\"(?:\\\\.|[^\"\\\\\n])*+\"|'(?:\\\\.|[^'\\\\\n])++')|//[^\n]*|/\\*(?s:.*?)\\*/");
    /** Hints that are no direct command on purpose, each with its reason. */
    private static final Map<String, String> EXCEPTIONS = Map.of(
            "обходим", "the answer to his question about the water, a direct command only while it is open (CompanionRoundTests)");
    /** What the code puts into a hint: each variable part of one, by its expression, with words it can hold. A new one fails the test. */
    private static final Map<String, List<String>> PARTS = Map.ofEntries(
            Map.entry("count + \" \" + word", List.of("3 алмаза")),
            Map.entry("to", List.of("к крепости", "к адской крепости", "к порталу")),
            Map.entry("project.command", java.util.Arrays.stream(dev.aicompanion.dream.DreamProject.values())
                    .map(project -> project.command).toList()),
            Map.entry("site.to", dev.aicompanion.entity.CompanionSites.ways()),
            Map.entry("result.site().to", dev.aicompanion.entity.CompanionSites.ways()),
            Map.entry("like.site().to", dev.aicompanion.entity.CompanionSites.ways()),
            Map.entry("askedSite.to", dev.aicompanion.entity.CompanionSites.ways()),
            Map.entry("piece", List.of("шлем", "нагрудник", "поножи", "ботинки")),
            Map.entry("clean", List.of("дача")),
            // CompanionGrinding: every item it can hold is walked in CompanionGrindingTests.
            Map.entry("phrase(item)", List.of("сними чары с алмазной кирки", "сними чары с кожаных штанов")),
            Map.entry("phrase(named)", List.of("сними чары с деревянной кирки")),
            // CompanionBrewing: the order said again when a long goal would take «продолжай».
            Map.entry("goOnWords(kind, most)", List.of("продолжай", "свари 1 зелье лечения", "свари 3 зелья силы", "свари 2 зелья огнестойкости")),
            Map.entry("goOnWords(potion, wanted)", List.of("продолжай", "свари 1 зелье лечения", "свари 3 зелья силы", "свари 2 зелья огнестойкости")),
            Map.entry("CompanionMarkerNames.clean(said)", List.of("дача")));
    /** The goals of the catalog he names (CompanionRoad of «что дальше?» among others), and the same order in the player's other words. */
    private static final Map<String, String> GOALS = Map.of(
            "Олег, продолжай, победи дракона", "defeat_ender_dragon", "давай победим дракона", "defeat_ender_dragon", "пошли убивать дракона!", "defeat_ender_dragon",
            "победи дракона", "defeat_ender_dragon", "убей дракона", "defeat_ender_dragon", "одолей дракона", "defeat_ender_dragon",
            "Олег, победи дракона Края!", "defeat_ender_dragon", "давай убей эндер-дракона, пожалуйста", "defeat_ender_dragon",
            "подготовься к Незеру", "prepare_nether", "Олег, подготовься к походу в ад.", "prepare_nether");

    private CompanionHintPhraseTests() { }

    @GameTest(template = "empty")
    public static void everyHintedPhraseNeedsNoModel(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        Set<String> hints = hints(wrong);
        h.assertTrue(hints.contains("стоп") && hints.contains("продолжай"), "the sources were not read: " + hints);
        var context = WorkContext.defaults().withDragonFight(() -> false);
        for (String hint : hints) if (!EXCEPTIONS.containsKey(hint) && routed(hint, context) == null) wrong.add("«" + hint + "»");
        GOALS.forEach((phrase, goal) -> {
            String routed = routed(phrase, context);
            if (!("companion work pursue_goal 1 " + goal).equals(routed)) wrong.add("«" + phrase + "» → " + routed);
            // Away from the fight a long goal waits for the plans in the queue, as the model's order of it does.
            else if (CompanionLocalCommands.cancelsPlans(routed, context)) wrong.add("«" + phrase + "» drops the plans in the queue");
        });
        h.assertTrue(wrong.isEmpty(), "left to the model: " + wrong + ". Make the phrase a direct command, or name it in EXCEPTIONS with the reason");
        h.succeed();
    }

    /** A question, a negation, a tale, two things at once, a number, a later time, another's name: the model's, as before. */
    @GameTest(template = "empty")
    public static void moreThanTheOrderStaysTheModels(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        for (String phrase : new String[] {"как победить дракона?", "как убить дракона", "победишь дракона?", "победи дракона?", "сможешь победить дракона",
                "не надо побеждать дракона", "не убивай дракона", "не готовься к Незеру", "мы вчера победили дракона", "я убил дракона", "дракона победи сначала в мечтах",
                "победи дракона и собери опыт", "пошли убивать дракона?", "не продолжай убивать дракона", "продолжай копать, потом победи дракона", "идём к дракону", "продолжай, победи зомби", "подготовься к Незеру, а потом спать", "потом победи дракона", "победи дракона потом", "убей 2 дракона", "победи двух драконов",
                "Боря, победи дракона", "победи дракона, Боря", "скажи, ты подготовился к Незеру?", "подготовься к Незеру без меня", "когда подготовишься, победи дракона"}) {
            String routed = routed(phrase);
            if (routed != null && routed.contains("pursue_goal")) wrong.add("«" + phrase + "» → " + routed);
        }
        h.assertTrue(wrong.isEmpty(), "a goal taken for more than the order: " + wrong);
        h.succeed();
    }

    /** Game 30.12: «давай дальше к дракону» went to the model, which called him to the player. With the dragon's goal begun it is «продолжай». */
    @GameTest(template = "empty")
    public static void onwardToTheDragonIsGoOn(GameTestHelper h) {
        List<String> wrong = new ArrayList<>();
        var goal = WorkContext.defaults().withDragonGoal(() -> true);
        var noGoal = WorkContext.defaults().withDragonGoal(() -> false);
        for (String phrase : new String[] {"Давай дальше к дракону", "идём дальше к дракону", "дальше к дракону", "продолжаем поход к дракону",
                "Олег, давай дальше к дракону!", "пошли дальше к дракону, Олег", "ну, дальше к дракону.", "продолжай поход к дракону", "продолжай путь к дракону",
                "продолжим поход к дракону", "продолжим путь к дракону", "давай продолжим путь к дракону", "дальше к дракону…", "Олег… дальше к дракону, Олег…"}) {
            String routed = routed(phrase, goal);
            if (routed == null || !"goal_resume".equals(CompanionLocalCommands.action(routed).type()) || !"long".equals(CompanionLocalCommands.action(routed).item())) wrong.add("«" + phrase + "» → " + routed);
            if (String.valueOf(routed(phrase, noGoal)).startsWith("companion goal resume")) wrong.add("«" + phrase + "» resumed with no dragon goal");
        }
        for (String phrase : new String[] {"не идём дальше к дракону", "что дальше с драконом?", "дальше к дракону?", "дальше к дракону, Олег?",
                "давай дальше ко мне", "дальше к деревне", "дальше к 2 драконам", "идём к дракону", "дальше к дракону и накопай угля",
                "если что, дальше к дракону", "Боря, дальше к дракону", "не продолжай путь к дракону", "продолжим путь к дракону?", "продолжим путь к дракону и накопай угля"}) {
            String main = routed(phrase, noGoal);
            String routed = routed(phrase, goal);
            if (!java.util.Objects.equals(main, routed) || String.valueOf(routed).startsWith("companion goal resume")) wrong.add("«" + phrase + "» → " + routed);
        }
        h.assertTrue(wrong.isEmpty(), "wrongly routed: " + wrong);
        h.succeed();
    }

    /** The sign the client reads: only a dragon's goal counts, put aside or loaded again as well, a cancelled one and another world's no more. */
    @GameTest(template = "tall_tree")
    public static void theDragonGoalIsSeenUntilCancelled(GameTestHelper h) {
        for (int x = 0; x < 14; x++) for (int z = 0; z < 14; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), new BlockPos(4, 1, 4));
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(6, 1, 4));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        var id = owner.getUUID();
        h.assertTrue(!CompanionAgenda.dragonGoal(id), "a dragon goal out of nothing");
        CompanionEvents.executeAction(owner, "pursue_goal", "find_diamonds", 1);
        h.assertTrue(!CompanionAgenda.dragonGoal(id), "the diamonds taken for the dragon");
        CompanionEvents.executeAction(owner, "goal_cancel", "", 1);
        CompanionEvents.executeAction(owner, "pursue_goal", "defeat_ender_dragon", 1);
        h.assertTrue(CompanionAgenda.dragonGoal(id), "the dragon goal under way is not seen");
        CompanionEvents.executeAction(owner, "goal_defer", "", 1);
        h.assertTrue(CompanionAgenda.dragonGoal(id), "the dragon goal put aside is not seen");
        var data = CompanionAgendaData.get(h.getLevel().getServer());
        var registries = h.getLevel().registryAccess();
        var saved = data.save(new CompoundTag(), registries);
        CompanionAgendaData.forgetPublished();
        h.assertTrue(!CompanionAgenda.dragonGoal(id), "still seen after the world closed");
        CompanionAgendaData.load(saved, registries);
        h.assertTrue(CompanionAgenda.dragonGoal(id), "a live goal is not seen after the data is loaded again");
        CompanionAgendaData.load(new CompoundTag(), registries);
        h.assertTrue(!CompanionAgenda.dragonGoal(id), "seen in a world that has no such goal");
        data.setDirty();
        CompanionEvents.executeAction(owner, "goal_cancel", "", 1);
        h.assertTrue(!CompanionAgenda.dragonGoal(id), "a cancelled goal is still seen");
        // The diamonds under way and the dragon put aside: «продолжай цель» is about the diamonds, so the words are not for him to take.
        CompanionEvents.executeAction(owner, "pursue_goal", "defeat_ender_dragon", 1);
        CompanionEvents.executeAction(owner, "pursue_goal", "find_diamonds", 1);
        h.assertTrue(data.deferred(id) != null && "defeat_ender_dragon".equals(data.deferred(id).playbook()), "the dragon was not put aside");
        var context = WorkContext.defaults().withDragonGoal(() -> CompanionAgenda.dragonGoal(id));
        h.assertTrue(routed("дальше к дракону", context) == null, "taken with the diamonds under way: " + routed("дальше к дракону", context));
        CompanionEvents.executeAction(owner, "goal_cancel", "", 1);
        h.succeed();
    }

    /** A long goal that has to wait in the queue says so; one taken up at once adds nothing to the server's answer. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void aLongGoalInLineSaysSo(GameTestHelper h) {
        for (int x = 0; x < 14; x++) for (int z = 0; z < 14; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int z = 8; z < 12; z++) h.setBlock(new BlockPos(10, 1, z), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), new BlockPos(4, 1, 4));
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(6, 1, 4));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        CompanionParkLink link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), c.getOwnerId());
        List<String> said = new ArrayList<>();
        var goal = CompanionLocalCommands.actions(routed("победи дракона"));
        try {
            link.submit(List.of(new PlannedAction("gather_stone", 0, 4)), "gametest-goal-in-line", () -> false, null, said::add);
            link.submit(goal, "gametest-goal-in-line", () -> false, null, said::add);
            h.assertTrue(said.equals(List.of("Сначала закончу то, что делаю, потом возьмусь за это.")), "said in line: " + said);
            link.cancelAll(true);
        } finally { said.clear(); }
        h.runAfterDelay(40, () -> {
            link.submit(goal, "gametest-goal-at-once", () -> false, null, said::add);
            h.assertTrue(said.isEmpty(), "said with nothing before it: " + said);
            link.cancelAll(true);
            h.succeed();
        });
    }

    /** The lookups of the world are a value of the call: the same phrase answers by the context handed to it, not by a shared field. */
    @GameTest(template = "empty")
    public static void anExplicitWorkContextIsReadWithoutGlobalState(GameTestHelper h) {
        var fight = WorkContext.defaults().withDragonFight(() -> true);
        var action = CompanionWorkCommands.parse("сбей кристаллы", "Олег", fight);
        h.assertTrue(action != null && "pursue_goal".equals(action.type()), "The fight order in its context: " + action);
        h.assertTrue(CompanionWorkCommands.parse("сбей кристаллы", "Олег", WorkContext.defaults()) == null,
                "The fight order without the fight must stay the model's");
        h.succeed();
    }

    /** The recognizers run in their documented order through the public parser: pets and building before numbers, then gathering, animals, crafting and the field. */
    @GameTest(template = "empty")
    public static void theParserChainKeepsItsOrder(GameTestHelper h) {
        var context = WorkContext.defaults();
        h.assertTrue("tame_cat".equals(parsedType("пошли искать кота", context)), "The pet phrase before the numbers: " + parsedType("пошли искать кота", context));
        h.assertTrue("build_house".equals(parsedType("построй дом 7×7", context)), "The building phrase with a size before the numbers: " + parsedType("построй дом 7×7", context));
        h.assertTrue(CompanionWorkCommands.parse("добудь 0 камня", "Олег", context) == null, "An explicit zero passed the numbers gate");
        h.assertTrue("gather_stone".equals(parsedType("добудь 5 камня", context)), "Gathering after the gates: " + parsedType("добудь 5 камня", context));
        h.assertTrue("build_pen".equals(parsedType("построй загон для коров", context)), "Animals after gathering: " + parsedType("построй загон для коров", context));
        h.assertTrue("craft_item".equals(parsedType("сделай каменную кирку", context)), "Crafting after animals: " + parsedType("сделай каменную кирку", context));
        h.assertTrue("farm_crops".equals(parsedType("сделай огород", context)), "The field after crafting: " + parsedType("сделай огород", context));
        var fight = context.withDragonFight(() -> true);
        h.assertTrue("pursue_goal".equals(parsedType("сбей кристаллы", fight)), "The building goals before the numbers read the context");
        h.assertTrue(CompanionWorkCommands.parse("сбей кристаллы", "Олег", context) == null, "The fight goal without its context");
        h.succeed();
    }

    private static String parsedType(String text, WorkContext context) {
        var action = CompanionWorkCommands.parse(text, "Олег", context);
        return action == null ? null : action.type();
    }

    /** With the markers on and none known: the client's copy of them is shared, and a scene beside this one switches it off. */
    private static String routed(String phrase) { return CompanionLocalCommands.route(phrase, "Олег", List.of(), true); }

    private static String routed(String phrase, WorkContext context) { return CompanionLocalCommands.route(phrase, "Олег", List.of(), true, context); }

    private static Set<String> hints(List<String> wrong) {
        Path root = FMLPaths.GAMEDIR.get().toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("src/main/java/dev/aicompanion"))) root = root.getParent();
        if (root == null) throw new IllegalStateException("no sources above " + FMLPaths.GAMEDIR.get());
        Set<String> hints = new LinkedHashSet<>();
        try (var files = Files.walk(root.resolve("src/main/java/dev/aicompanion"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java") && !path.getParent().endsWith("gametest")).sorted().toList()) {
                // Comments aside, and a line cut in two by «"…" + "…"» put together again.
                String code = COMMENT.matcher(Files.readString(file, StandardCharsets.UTF_8)).replaceAll("$1").replaceAll("\"\\s*\\+\\s*\"", "");
                var hint = HINT.matcher(code);
                while (hint.find()) {
                    String said = hint.group(1);
                    int from = said.indexOf("\" + "), to = said.lastIndexOf(" + \"");
                    if (from < 0) { hints.add(said); continue; }
                    String part = said.substring(from + 4, to);
                    List<String> words = PARTS.get(part);
                    if (words == null) wrong.add(file.getFileName() + " puts «" + part + "» into a hint: name its words here");
                    else for (String word : words) hints.add(said.substring(0, from) + word + said.substring(to + 4));
                }
            }
        } catch (IOException error) { throw new java.io.UncheckedIOException(error); }
        return hints;
    }
}
