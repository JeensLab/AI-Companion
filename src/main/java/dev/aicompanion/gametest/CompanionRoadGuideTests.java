package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionMemoryFlow;
import dev.aicompanion.client.CompanionRoadSpeech;
import dev.aicompanion.client.RoadSpeechState;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionBonds;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionHappeningEvents;
import dev.aicompanion.entity.CompanionPlaybooks;
import dev.aicompanion.entity.CompanionRoad;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The talk on the road to the dragon: the game's own places, what is next, and a long goal that is never put off in silence. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionRoadGuideTests {
    private static final String ROAD = "companion where_going road";

    @AfterBatch(batch = "road_guide") public static void afterRoad(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** «Пошли в ад», «идём к дракону»: a place of the game, for the model, with other markers or none; the player's own marker of the name comes first. */
    @GameTest(template = "empty")
    public static void placesOfTheGameAreNoUnknownMarkers(GameTestHelper h) {
        for (List<String> markers : List.of(List.<String>of(), List.of("дача")))
            for (String phrase : List.of("пошли в ад", "Олег, пойдём в Край", "пошли в Энд", "пойдём в Нижний мир", "идём к дракону", "пошли на дракона", "идём к эндер-дракону",
                    "дойдём до края", "иди в ад", "пошли в шахту", "пойдём в пещеру", "Пошли в ад!")) {
                String command = route(phrase, markers);
                // «Иди в край» may be the order to go in first, never a question about markers.
                h.assertTrue(command == null || command.startsWith("companion enter_portal"), "«" + phrase + "» with " + markers + " went to " + command);
            }
        h.assertTrue("companion place lead шахта".equals(route("пошли в шахту", List.of("шахта"))), "His marker «шахта» is lost: " + route("пошли в шахту", List.of("шахта")));
        h.assertTrue("companion place lead Край".equals(route("пойдём в край", List.of("Край"))), "His marker «Край» is lost: " + route("пойдём в край", List.of("Край")));
        for (String phrase : List.of("иди к озеру", "пошли к крайнему столбу", "иди на остров дракона", "иди к шахте 3", "отнеси вещи в шахту")) {
            String command = route(phrase, List.of("дача"));
            h.assertTrue(command != null && command.startsWith(CompanionLocalCommands.PLACE_QUESTION), "«" + phrase + "» is asked about no more: " + command);
        }
        h.succeed();
    }

    /** «Иди за мной» puts a long goal off aloud, once; «продолжай» brings it back; what the player puts off himself is not told twice. */
    @GameTest(template = "tall_tree", batch = "road_guide", timeoutTicks = 200)
    public static void aGoalPutOffByAModeIsSaidOnceAndComesBack(GameTestHelper h) {
        Rig r = rig(h);
        r.start("prepare_nether");
        int before = r.c.autonomyLineSerial();
        r.order("follow");
        String said = r.c.autonomyLine();
        h.assertTrue(r.state() == CompanionAgenda.State.HELD && r.c.autonomyLineSerial() == before + 1, "Not said once: " + r.state() + " «" + said + "»");
        h.assertTrue(said.contains("подготовка к Незеру") && said.contains("«продолжай»"), "Not what was put off, or not how to go on: «" + said + "»");
        r.order("wait"); r.order("stop"); r.order("protect");
        h.assertTrue(r.c.autonomyLineSerial() == before + 1, "Said again while it already waits: «" + r.c.autonomyLine() + "»");
        h.assertTrue(r.order("goal_resume").status() == CompanionActionResult.Status.ACCEPTED && r.state() == CompanionAgenda.State.ACTIVE, "«Продолжай» did not bring it back: " + r.state());
        r.order("wait");
        h.assertTrue(r.state() == CompanionAgenda.State.HELD && r.c.autonomyLineSerial() == before + 2, "The second stop was silent");
        r.order("goal_resume");
        int own = r.c.autonomyLineSerial();
        r.order("goal_defer");
        h.assertTrue(r.c.autonomyLineSerial() == own, "His own «отложи цель» is told twice: «" + r.c.autonomyLine() + "»");
        r.order("goal_resume"); r.order("goal_cancel");
        h.assertTrue(r.state() == CompanionAgenda.State.CANCELLED && r.c.autonomyLineSerial() == own, "«Отмени цель» changed: " + r.state() + " «" + r.c.autonomyLine() + "»");
        h.succeed();
    }

    /** The next day he names the goal they stopped at, once; back within the half hour, or with no goal that stands, he does not. */
    @GameTest(template = "tall_tree", batch = "road_guide", timeoutTicks = 700)
    public static void theNextDayHeNamesTheGoalTheyStoppedAt(GameTestHelper h) {
        Rig r = rig(h);
        r.start("prepare_nether"); r.order("follow");
        long now = System.currentTimeMillis();
        var bonds = CompanionBonds.get(h.getLevel().getServer());
        int[] said = {r.c.autonomyLineSerial()};
        bonds.markSeen(r.p.getUUID(), now - 10 * 60_000L);
        CompanionHappeningEvents.welcome(r.p, now);
        h.runAfterDelay(260, () -> {
            h.assertTrue(r.c.autonomyLineSerial() == said[0], "Told after ten minutes: «" + r.c.autonomyLine() + "»");
            bonds.markSeen(r.p.getUUID(), now - 15 * 60 * 60_000L);
            CompanionHappeningEvents.welcome(r.p, now);
        });
        h.runAfterDelay(600, () -> {
            String line = r.c.autonomyLine();
            h.assertTrue(r.c.autonomyLineSerial() == said[0] + 1, "Not said once the next day: «" + line + "»");
            h.assertTrue(line.contains("остановились") && line.contains("подготовка к Незеру") && line.contains("«продолжай»"), "Not the goal: «" + line + "»");
            h.assertTrue(r.state() == CompanionAgenda.State.HELD, "He went on by himself: " + r.state());
            h.succeed();
        });
    }

    /** «Что делаешь?» beside a goal that stands: he names it, not «ничем особенным»; without one the answer is as it was. */
    @GameTest(template = "tall_tree", batch = "road_guide", timeoutTicks = 100)
    public static void askedWhatHeDoesHeNamesTheGoalThatWaits(GameTestHelper h) {
        Rig r = rig(h);
        r.order("follow");
        h.assertTrue(r.ask("now").equals("Ничем особенным, держусь рядом с тобой."), "Without a goal: " + r.ask("now"));
        r.start("prepare_nether"); r.order("follow");
        h.assertTrue(r.ask("now").contains("подготовка к Незеру") && r.ask("now").contains("«продолжай»"), "Following: " + r.ask("now"));
        r.order("wait");
        h.assertTrue(r.ask("now").contains("подготовка к Незеру"), "Standing: " + r.ask("now"));
        r.order("goal_cancel");
        h.assertTrue(!r.ask("now").contains("Цель"), "A cancelled goal is named: " + r.ask("now"));
        h.succeed();
    }

    /** «Что дальше?», «что нужно для Края?»: the whole message is the question; anything more is the model's. */
    @GameTest(template = "empty")
    public static void theRoadIsAskedAboutInTheWholeMessage(GameTestHelper h) {
        for (String phrase : List.of("что дальше?", "Олег, что дальше", "Ну и что дальше?", "что делать дальше?", "что нам дальше делать", "что теперь делать?", "а дальше что?", "что делаем дальше, Олег?"))
            h.assertTrue(ROAD.equals(route(phrase, List.of())), "«" + phrase + "» went to " + route(phrase, List.of()));
        for (String phrase : List.of("что нужно для Края?", "Олег, что нам нужно для Края?", "что ещё нужно для энда", "чего не хватает для Края?", "что нужно, чтобы попасть в Край?", "что надо чтобы пойти в энд"))
            h.assertTrue((ROAD + " end").equals(route(phrase, List.of())), "«" + phrase + "» went to " + route(phrase, List.of()));
        for (String phrase : List.of("что нужно для Незера?", "что нам надо для похода в ад?", "чего нам не хватает для нижнего мира"))
            h.assertTrue((ROAD + " nether").equals(route(phrase, List.of())), "«" + phrase + "» went to " + route(phrase, List.of()));
        for (String phrase : List.of("что нужно для дракона?", "что осталось до дракона", "что нужно, чтобы убить дракона?", "что нам нужно сделать чтобы победить эндер-дракона"))
            h.assertTrue((ROAD + " dragon").equals(route(phrase, List.of())), "«" + phrase + "» went to " + route(phrase, List.of()));
        for (String phrase : List.of("что дальше по чертежу?", "а что дальше было в том фильме", "дальше что угодно", "не спрашивай, что дальше", "что нужно для портала?", "что нужно взять в незере?",
                "что нужно для края стены?", "что нужно для дракона из лего", "Вася, что дальше?", "что дальше, копай", "зачем нужен край?", "что делать?", "что нужно для зелья?"))
            h.assertTrue(route(phrase, List.of()) == null || !route(phrase, List.of()).startsWith(ROAD), "«" + phrase + "» was swallowed: " + route(phrase, List.of()));
        h.assertTrue(!CompanionLocalCommands.cancelsPlans(ROAD), "The question drops the plans in the queue");
        h.succeed();
    }

    /** A bare «что дальше?» with a plan in the queue, or right after the model's words, is about them; the place named is always the road's. */
    @GameTest(template = "empty")
    public static void whatNextInTheMiddleOfAnotherMatterIsTheModels(GameTestHelper h) {
        var busy = new RoadSpeechState(() -> false, () -> 0L);
        h.assertTrue(CompanionRoadSpeech.parse("что дальше?", busy) == null && (ROAD + " end").equals(route("что нужно для Края?", List.of())), "With a plan in the queue: " + route("что дальше?", List.of()));
        long[] now = {1_000_000_000L * 100};
        var talking = new RoadSpeechState(() -> true, () -> now[0]);
        talking.modelSpoke();
        now[0] += 59 * 1_000_000_000L;
        h.assertTrue(CompanionRoadSpeech.parse("что дальше?", talking) == null, "The minute after the model's words ended one second early");
        now[0] += 1_000_000_000L;
        h.assertTrue(ROAD.equals(CompanionRoadSpeech.parse("что дальше?", talking)), "The minute after the model's words was not kept");
        talking.forgetTalk();
        h.assertTrue(ROAD.equals(CompanionRoadSpeech.parse("что дальше?", talking)), "Forgotten talk still kept the question back");
        h.succeed();
    }

    /** The answer is the nearest stages he and the player lack and his offer, read from the goal's own stages, in a line or two. */
    @GameTest(template = "tall_tree", batch = "road_guide", timeoutTicks = 100)
    public static void theAnswerIsTheNearestStageAndHisOffer(GameTestHelper h) {
        Rig r = rig(h);
        var stages = CompanionPlaybooks.of("defeat_ender_dragon", 0).milestones();
        String first = stages.getFirst().label(false);
        String next = r.ask("road");
        h.assertTrue(next.contains(first) && next.contains("«победи дракона»") && next.length() <= 200, "From nothing: " + next);
        String end = r.ask("road end");
        h.assertTrue(end.startsWith("Для Края") && end.contains(first) && end.contains(CompanionPlaybooks.of("defeat_ender_dragon", 0).milestone("eyes").label(false)) && !end.contains("победить дракона Края") && end.length() <= 260, "For the End: " + end);
        String nether = r.ask("road nether");
        h.assertTrue(nether.startsWith("Для Незера") && nether.contains("портал в Незер") && !nether.contains("очей") && nether.length() <= 260, "For the Nether: " + nether);
        // With his gear made only the small things are left: they are named, and what the player carries is not asked for.
        geared(r.c);
        r.p.getInventory().add(new ItemStack(Items.FLINT_AND_STEEL));
        String small = r.ask("road");
        h.assertTrue(small.contains("запас готовой еды") && !small.contains(first), "With the gear made: " + small);
        r.c.setItem(2, new ItemStack(Items.COOKED_BEEF, 16)); r.c.setItem(3, new ItemStack(Items.COBBLESTONE, 64));
        small = r.ask("road nether");
        h.assertTrue(small.contains("ведро воды") && !small.contains("огниво"), "The player's own flint and steel is asked for: " + small);
        // The goal he is on answers for itself: at work, put off, and gone.
        r.start("prepare_nether");
        String working = r.ask("road");
        h.assertTrue(working.contains("огниво") && working.contains("Уже занимаюсь") && !working.contains("победи"), "At work: " + working);
        r.order("follow");
        String held = r.ask("road");
        h.assertTrue(held.contains("огниво") && held.contains("«продолжай»") && !held.contains("победи"), "Put off: " + held);
        h.succeed();
    }

    /** What is in the two bags and where the player has been counts; where that does not tell, the model is asked. */
    @GameTest(template = "tall_tree", batch = "road_guide", timeoutTicks = 100)
    public static void whatIsDoneInTheNetherIsNotAskedAgain(GameTestHelper h) {
        Rig r = rig(h);
        geared(r.c);
        earn(h, r.p, "story/enter_the_nether");
        String end = r.ask("road end");
        h.assertTrue(!end.contains("поход в Незер") && r.ask("road nether").startsWith("Для Незера"), "Been in the Nether: " + end);
        int enough = CompanionPlaybooks.of("defeat_ender_dragon", 0).milestone("eyes").count();
        for (Item item : List.of(Items.ENDER_EYE, Items.ARROW)) r.p.getInventory().add(new ItemStack(item, item == Items.ARROW ? 64 : enough));
        r.p.getInventory().add(new ItemStack(Items.ARROW, 32));
        r.p.getInventory().add(new ItemStack(Items.BOW));
        String next = r.ask("road"), eyes = r.ask("road end");
        for (String done : List.of("Незера", "портал", "стержней", "жемчужин", "очей", "обсидиан", "стрел"))
            h.assertTrue(!next.contains(done) && !eyes.contains(done), "«" + done + "» with the eyes in the bag: " + next + " / " + eyes);
        r.p.getInventory().clearContent();
        earn(h, r.p, "story/follow_ender_eye");
        for (String asked : List.of("road", "road end", "road dragon"))
            h.assertTrue(r.ask(asked).equals(CompanionRoad.ASK_MODEL), "The eyes may be in the frames, yet «" + asked + "»: " + r.ask(asked));
        h.succeed();
    }

    /** Eyes for the frames without the spare: no way to the Nether is asked for; the spare is, till the stronghold is found. */
    @GameTest(template = "tall_tree", batch = "road_guide", timeoutTicks = 100)
    public static void eyesForTheFramesAloneNeedNoWayToTheNether(GameTestHelper h) {
        Rig r = rig(h);
        geared(r.c);
        List<ItemStack> kit = List.of(new ItemStack(Items.COOKED_BEEF, 16), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.FLINT_AND_STEEL),
                new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.BOW), new ItemStack(Items.ARROW, 64), new ItemStack(Items.ARROW, 32));
        for (int i = 0; i < kit.size(); i++) r.c.setItem(2 + i, kit.get(i));
        r.p.getInventory().add(new ItemStack(Items.ENDER_EYE, 12));
        // Away from him: the goal's own count is of the two side by side, the road's is of both bags anywhere.
        r.p.moveTo(r.p.getX() + 40, r.p.getY(), r.p.getZ());
        String spare = r.ask("road end");
        for (String done : List.of("поход в Незер", "крепость Незера", "портал в Незер", "обсидиан"))
            h.assertTrue(!spare.contains(done), "«" + done + "» for the spare: " + spare);
        h.assertTrue(spare.contains("15 очей") || spare.contains("стержней"), "The spare is not asked for: " + spare);
        earn(h, r.p, "story/follow_ender_eye");
        for (String asked : List.of("road", "road end", "road dragon")) {
            String said = r.ask(asked);
            for (String done : List.of("очей", "стержн", "жемчу", "обсидиан", "Незер"))
                h.assertTrue(!said.contains(done), "«" + done + "» with the stronghold found and the frames' eyes in the bag, «" + asked + "»: " + said);
        }
        h.succeed();
    }

    /** At a step made together neither the answer nor the next day's reminder asks for «продолжай». */
    @GameTest(template = "tall_tree", batch = "road_guide", timeoutTicks = 500)
    public static void aStepMadeTogetherAsksToBeLed(GameTestHelper h) {
        Rig r = rig(h);
        geared(r.c);
        List<ItemStack> kit = List.of(new ItemStack(Items.COOKED_BEEF, 16), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.FLINT_AND_STEEL),
                new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.BOW), new ItemStack(Items.ARROW, 64), new ItemStack(Items.BLAZE_ROD, 6), new ItemStack(Items.ARROW, 32));
        for (int i = 0; i < kit.size(); i++) r.c.setItem(2 + i, kit.get(i));
        r.start("defeat_ender_dragon"); r.order("wait");
        String now = r.ask("now");
        h.assertTrue(r.state() == CompanionAgenda.State.HELD && now.contains("веди, я с тобой") && !now.contains("продолжай"), r.state() + ": " + now);
        long time = System.currentTimeMillis();
        CompanionBonds.get(h.getLevel().getServer()).markSeen(r.p.getUUID(), time - 15 * 60 * 60_000L);
        CompanionHappeningEvents.welcome(r.p, time);
        h.runAfterDelay(300, () -> {
            String line = r.c.autonomyLine();
            h.assertTrue(line.contains("остановились") && line.contains("веди, я с тобой") && !line.contains("продолжай"), "The reminder: «" + line + "»");
            h.succeed();
        });
    }

    /** «И что дальше?» after his own topic, joke, remark or offer goes on with it. */
    @GameTest(template = "empty")
    public static void whatNextAfterHisOwnTalkIsTheModels(GameTestHelper h) {
        var speech = new RoadSpeechState(() -> true, System::nanoTime);
        try {
            for (String source : List.of("topic", "joke", "autonomous", "activity_offer")) {
                speech.forgetTalk();
                CompanionMemoryFlow.companionSaid(source, "Слушай, что было.", speech);
                h.assertTrue(route("и что дальше?", List.of(), speech) == null, "After «" + source + "»: " + route("и что дальше?", List.of(), speech));
            }
        } finally { speech.forgetTalk(); }
        h.succeed();
    }

    /** Markers that have the place in their names: he asks which one, as before; the worlds by their other names are the model's. */
    @GameTest(template = "empty")
    public static void markersNamedAfterThePlaceAreStillAskedAbout(GameTestHelper h) {
        String mine = route("пошли в шахту", List.of("шахта 2", "старая шахта"));
        h.assertTrue(mine != null && mine.startsWith(CompanionLocalCommands.PLACE_QUESTION), "Not asked which: " + mine);
        for (String phrase : List.of("пошли в адский мир", "пошли в эндер мир", "пошли в верхний мир"))
            h.assertTrue(route(phrase, List.of("дача")) == null, "«" + phrase + "» went to " + route(phrase, List.of("дача")));
        h.succeed();
    }

    /** No diamonds were to be had and the goal goes on with iron: what is left is named by iron things, for the goal itself and for a place. */
    @GameTest(template = "tall_tree", batch = "road_guide", timeoutTicks = 100)
    public static void aGoalThatFellBackToIronNamesNoDiamonds(GameTestHelper h) {
        Rig r = rig(h);
        // By the game's own names of the things: the test server speaks English.
        String diamond = Items.DIAMOND_BOOTS.getDescription().getString().split(" ")[0].toLowerCase(), iron = Items.IRON_BOOTS.getDescription().getString().split(" ")[0].toLowerCase();
        for (String goal : List.of("gear_up", "prepare_nether", "defeat_ender_dragon")) {
            r.c.setItem(0, new ItemStack(Items.IRON_PICKAXE)); r.c.setItem(1, new ItemStack(Items.IRON_SWORD));
            r.c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET)); r.c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            r.c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
            h.assertTrue(CompanionEvents.executeAction(r.p, "pursue_goal", goal, goal.equals("gear_up") ? 2 : 1).status() == CompanionActionResult.Status.ACCEPTED, goal + " was not taken");
            h.assertTrue(r.ask("road").toLowerCase().contains(diamond), "Diamonds are not on the road of " + goal + " at all: " + r.ask("road"));
            CompanionAgenda.goal(h.getLevel().getServer(), r.p.getUUID()).settleForIron();
            for (String asked : List.of("road", "road nether", "road end", "road dragon")) {
                String said = r.ask(asked), low = said.toLowerCase();
                h.assertTrue(low.contains(iron) && !low.contains(diamond), goal + ", «" + asked + "»: " + said);
            }
            r.order("goal_cancel");
        }
        h.succeed();
    }

    private static void earn(GameTestHelper h, ServerPlayer p, String id) {
        var advancement = h.getLevel().getServer().getAdvancements().get(ResourceLocation.withDefaultNamespace(id));
        for (String criterion : advancement.value().criteria().keySet()) p.getAdvancements().award(advancement, criterion);
    }

    private static String route(String phrase, List<String> markers) { return CompanionLocalCommands.route(phrase, "Олег", markers, true); }

    private static String route(String phrase, List<String> markers, RoadSpeechState speech) {
        return CompanionLocalCommands.route(phrase, "Олег", markers, true, speech);
    }

    private static void geared(CompanionEntity c) {
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); c.setItem(1, new ItemStack(Items.DIAMOND_SWORD));
        var worn = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
        List<Item> armour = List.of(Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS);
        for (int i = 0; i < worn.size(); i++) c.setItemSlot(worn.get(i), new ItemStack(armour.get(i)));
    }

    private record Rig(GameTestHelper h, CompanionEntity c, ServerPlayer p) {
        void start(String goal) { h.assertTrue(CompanionEvents.executeAction(p, "pursue_goal", goal, 1).status() == CompanionActionResult.Status.ACCEPTED, "The goal was not taken"); }
        CompanionActionResult order(String action) { return CompanionEvents.executeAction(p, action, "", 1); }
        CompanionAgenda.State state() { return CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID()).state(); }
        String ask(String item) {
            var result = CompanionEvents.executeAction(p, "where_going", item, 1);
            h.assertTrue(result.success() && !result.message().isBlank(), "The question was refused: " + result.message());
            return result.message();
        }
    }

    private static Rig rig(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(p.getUUID());
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        c.setLifestyle(false, false); c.setSearchRadius(16);
        return new Rig(h, c, p);
    }
}
