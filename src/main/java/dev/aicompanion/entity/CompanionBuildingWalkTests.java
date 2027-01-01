package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionHeadingCommands;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * «Пойдём в деревню» (walk_heading to_…, CompanionSites): the phrases, the search with the game's map replaced (the world of a GameTest
 * has no buildings), the walk beside the player, «в другую», the cancel, the switch and the arrival.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBuildingWalkTests {
    private static final int START_X = 20, LINE = 64;
    private static final String WALK = "companion work walk_heading 0 ", ASK = "companion where_going building ";

    @GameTest(template = "empty")
    public static void buildingPhrasesAreHeard(GameTestHelper h) {
        // The shared client snapshot can still contain markers from another GameTest.
        List<String> noMarkers = List.of();
        String[][] said = {
                {"Олег, пойдём в деревню", "to_village"}, {"пойдем в деревню, Олег!", "to_village"}, {"отведи меня в деревню", "to_village"},
                {"веди к деревне", "to_village"}, {"найди деревню", "to_village"}, {"ну давай сходим до ближайшей деревни", "to_village"},
                {"пошли к жителям", "to_village"}, {"веди в пустынную деревню", "to_village_desert"}, {"веди в деревню в тайге", "to_village_taiga"},
                {"пойдём в снежную деревню", "to_village_snowy"}, {"веди в равнинную деревню", "to_village_plains"}, {"веди в деревню в саванне", "to_village_savanna"},
                {"веди в саванную деревню", "to_village_savanna"},
                {"отведи меня к хижине ведьмы", "to_swamp_hut"}, {"пойдем к ведьме", "to_swamp_hut"}, {"найди ведьмин домик", "to_swamp_hut"},
                {"веди к пустынной пирамиде", "to_desert_pyramid"}, {"пойдём к пирамиде", "to_desert_pyramid"}, {"веди к храму в джунглях", "to_jungle_pyramid"},
                {"отведи к иглу", "to_igloo"}, {"пойдём в лесной особняк", "to_mansion"}, {"веди к особняку", "to_mansion"}, {"пойдём на аванпост", "to_outpost"},
                {"веди к вышке разбойников", "to_outpost"}, {"веди к океанскому монументу", "to_monument"}, {"пойдём к подводному храму", "to_monument"},
                {"найди затонувший корабль", "to_shipwreck"}, {"веди к подводным руинам", "to_ocean_ruin"}, {"найди клад", "to_treasure"},
                {"пойдём к зарытому сокровищу", "to_treasure"}, {"найди заброшенную шахту", "to_mineshaft"}, {"веди в шахту", "to_mineshaft"},
                {"веди к испытательным камерам", "to_trial_chambers"}, {"найди камеры испытаний", "to_trial_chambers"},
                {"пойдём в древний город", "to_ancient_city"}, {"найди тропу руин", "to_trail_ruins"}, {"веди к разрушенному порталу", "to_ruined_portal"},
                {"пойдём в подземную крепость", "to_stronghold"}, {"веди к городу Края", "to_end_city"},
                {"в другую", "to_other"}, {"веди в другую", "to_other"}, {"пойдём в другую деревню", "to_village_other"}};
        for (String[] pair : said) {
            String routed = CompanionLocalCommands.route(pair[0], "Олег", noMarkers, true);
            h.assertTrue((WALK + pair[1]).equals(routed), "«" + pair[0] + "» routed as " + routed);
        }
        String[][] asked = {{"где ближайшая деревня?", "to_village"}, {"Олег, где деревня", "to_village"}, {"в какой стороне особняк?", "to_mansion"},
                {"далеко до аванпоста?", "to_outpost"}, {"есть тут деревня?", "to_village"}, {"где крепость?", "fortress_here"}};
        for (String[] pair : asked) {
            String routed = CompanionLocalCommands.route(pair[0], "Олег", noMarkers, true);
            h.assertTrue((ASK + pair[1]).equals(routed), "«" + pair[0] + "» routed as " + routed);
        }
        for (String stop : new String[]{"больше не идём", "никуда не идём", "всё, больше не веди", "передумал идти", "стоп"}) {
            String routed = CompanionLocalCommands.route(stop, "Олег", noMarkers, true);
            h.assertTrue("companion stop".equals(routed), "«" + stop + "» routed as " + routed);
        }
        for (String other : new String[]{"не пойдём в деревню", "не веди меня в деревню", "я был в деревне", "в деревне был житель", "построй деревню",
                "где ты видел деревню?", "пойдём со мной в деревню", "пошли в шахту", "пойдём в шахту", "иди в город", "пойдём в деревню и накопай угля", "в деревню не хочу", "найди дерево", "веди в деревню?", "деревня красивая"}) {
            String routed = CompanionLocalCommands.route(other, "Олег", noMarkers, true);
            h.assertTrue(routed == null || !routed.contains(" to_") && !routed.contains("building"), "«" + other + "» routed as " + routed);
        }
        String mine = CompanionLocalCommands.route("найди заброшенную шахту", "Олег", List.of("шахта"), true);
        h.assertTrue(mine == null || !mine.contains("to_mineshaft"), "Past the marker «шахта»: " + mine);
        String marked = CompanionLocalCommands.route("веди в деревню", "Олег", List.of("деревня у реки"), true);
        h.assertTrue(marked == null || !marked.contains("to_village"), "Past the marker of the player: " + marked);
        String own = CompanionLocalCommands.route("веди в село", "Олег", List.of("село"), true);
        h.assertTrue(own == null || !own.contains("to_village"), "Past the marker «село»: " + own);
        // One question for a word of several buildings; the bare answer is taken, and only right after it.
        String[][] ambiguous = {{"веди в храм", "temple", "в пустыне", "to_desert_pyramid"}, {"найди руины", "ruins", "тропа руин", "to_trail_ruins"},
                {"пойдём в город", "city", "древний", "to_ancient_city"}};
        for (String[] row : ambiguous) {
            String question = CompanionLocalCommands.route(row[0], "Олег", noMarkers, true);
            h.assertTrue((ASK + "which " + row[1]).equals(question), "«" + row[0] + "» routed as " + question);
            String answer = CompanionLocalCommands.route(row[2], "Олег", noMarkers, true);
            h.assertTrue((WALK + row[3]).equals(answer), "«" + row[2] + "» routed as " + answer);
            h.assertTrue(CompanionLocalCommands.route(row[2], "Олег", noMarkers, true) == null, "The answer taken twice: " + row[2]);
        }
        h.assertTrue(CompanionCourse.valid("to_village") && CompanionCourse.valid("to_other") && CompanionCourse.valid("to_mansion_other")
                && !CompanionCourse.valid("to_castle") && !CompanionCourse.valid("village") && !CompanionCourse.valid("to_village:cow"), "The items of a plan");
        h.succeed();
    }

    /** The map replaced: the nearest one, «в другую» the next, none left said so with the nearest other building offered; a question moves nobody. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 200)
    public static void theSearchSkipsTheLastOneAndOffersAnotherKind(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        var sites = c.work.course.sites;
        sites.found = List.of(found(h, CompanionSites.Site.VILLAGE, 60), found(h, CompanionSites.Site.VILLAGE, 100), found(h, CompanionSites.Site.OUTPOST, 110));

        var where = CompanionEvents.executeAction(player, CompanionWhereGoing.ACTION, "building to_village", 1);
        h.assertTrue(where.success() && where.message().contains("Деревня на востоке") && where.message().contains("40 блоков") && !c.isWorking(), "Asked: " + where.message());
        var which = CompanionEvents.executeAction(player, CompanionWhereGoing.ACTION, "building which temple", 1);
        h.assertTrue(which.message().startsWith("Какой храм") && !c.isWorking(), "Ambiguous: " + which.message());

        var none = CompanionEvents.executeAction(player, "walk_heading", "to_other", 0);
        h.assertTrue(!none.success() && none.message().contains("никуда не ходили"), "Other with no walk before: " + none.message());
        var end = CompanionEvents.executeAction(player, "walk_heading", "to_end_city", 0);
        h.assertTrue(!end.success() && end.message().contains("портал"), "The End's city: " + end.message());
        CompanionSites.setLeads(c, false);
        var off = CompanionEvents.executeAction(player, "walk_heading", "to_village", 0);
        var offAsked = CompanionEvents.executeAction(player, CompanionWhereGoing.ACTION, "building to_village", 1);
        h.assertTrue(!off.success() && off.message().contains("Водить к постройкам") && !offAsked.success() && !c.isWorking(), "Switched off: " + off.message());
        CompanionSites.setLeads(c, true);

        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_village", 0).success(), "Not accepted: " + c.getLastTaskResult());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(sites.pieces != null && sites.pieces.getFirst().minX() == h.absolutePos(new BlockPos(60, 2, LINE)).getX(), "Not the near village"))
                .thenExecute(() -> {
                    CompanionEvents.executeAction(player, "stop", "", 1);
                    h.assertTrue(!c.isWorking() && !sites.active(), "Not cancelled");
                    var other = CompanionEvents.executeAction(player, "walk_heading", "to_other", 0);
                    h.assertTrue(other.success() && other.message().contains("в другую"), "Other: " + other.message());
                }).thenWaitUntil(() -> h.assertTrue(sites.pieces != null && sites.pieces.getFirst().minX() == h.absolutePos(new BlockPos(100, 2, LINE)).getX(), "Not the other village"))
                .thenExecute(() -> CompanionEvents.executeAction(player, "walk_heading", "to_mansion", 0))
                .thenWaitUntil(() -> {
                    String said = c.getLastTaskResult();
                    h.assertTrue(!c.isWorking() && said.contains("Особняка поблизости нет") && said.contains("деревня") && said.contains("веди в деревню") && said.contains("ни одного"), said);
                }).thenSucceed();
    }

    /** He goes a little ahead and waits while the player stands; followed, he brings them there and says the word about the place. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1600)
    public static void heKeepsBesideThePlayerAndTellsOfThePlace(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        c.work.course.sites.found = List.of(found(h, CompanionSites.Site.VILLAGE, 90));
        double start = player.getX();
        var lines = new ArrayList<String>();
        int[] serial = {c.autonomyLineSerial()};
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_village", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId(), from = h.getTick();
        boolean[] follows = {false};
        h.onEachTick(() -> {
            if (serial[0] != c.autonomyLineSerial()) { serial[0] = c.autonomyLineSerial(); lines.add(c.autonomyLine()); }
            if (follows[0]) player.teleportTo(c.getX() - 3, c.getY(), c.getZ());
        });
        boolean[] sprinted = {false};
        h.onEachTick(() -> sprinted[0] |= !follows[0] && c.isSprinting());
        h.startSequence().thenExecuteAfter(200, () -> {
            h.assertTrue(!sprinted[0], "Ran off ahead of a player who does not run");
            double ahead = c.getX() - start;
            h.assertTrue(ahead > 8 && ahead < 20 && c.isWorking(), "Ahead of a standing player by " + ahead + " after " + (h.getTick() - from));
            h.assertTrue(lines.stream().anyMatch(line -> line.startsWith("Деревня на востоке")) && lines.stream().anyMatch(line -> line.contains("Не отставай")), "Said: " + lines);
            follows[0] = true;
        }).thenWaitUntil(() -> {
            CompanionActionResult result = CompanionFortressTests.finished(h, c, id);
            h.assertTrue(result.success() && result.message().startsWith("Пришли: деревня рядом.") && result.message().contains("изумруды"), result.message());
            h.assertTrue(c.getX() - start > 55, "Not at the village: " + (c.getX() - start));
            // What the chat says when no model retells the end: the word about the place is in it.
            String spoken = dev.aicompanion.client.CompanionDialogue.summarize(List.of(new dev.aicompanion.client.PlannedAction("walk_heading", 0, 1, "to_village")), result.message());
            h.assertTrue(spoken.contains("деревня рядом") && spoken.contains("изумруды"), "Spoken: " + spoken);
        }).thenSucceed();
    }

    /** Ordered from far off, he comes to the player first and only then says the way. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 800)
    public static void orderedFromAfarHeComesToThePlayerFirst(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        c.work.course.sites.found = List.of(found(h, CompanionSites.Site.VILLAGE, 110));
        BlockPos away = h.absolutePos(new BlockPos(START_X + 40, 2, LINE));
        c.teleportTo(away.getX() + .5, away.getY(), away.getZ() + .5);
        int[] serial = {c.autonomyLineSerial()};
        double[] apart = {-1};
        h.onEachTick(() -> {
            if (serial[0] != c.autonomyLineSerial()) {
                serial[0] = c.autonomyLineSerial();
                if (apart[0] < 0 && c.autonomyLine().startsWith("Деревня")) apart[0] = c.distanceTo(player);
            }
        });
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_village", 0).success(), "Not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(apart[0] >= 0, "No way said yet at " + c.distanceTo(player));
            h.assertTrue(apart[0] <= 12, "The way said with the player " + apart[0] + " off");
        });
    }

    /** He stands by the village and the player calls from afar: no «we are there» alone. He comes for the player and leads him back. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 800)
    public static void atThePlaceAlreadyHeStillComesForThePlayer(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        c.work.course.sites.found = List.of(found(h, CompanionSites.Site.VILLAGE, START_X + 40));
        BlockPos there = h.absolutePos(new BlockPos(START_X + 40, 2, LINE));
        c.teleportTo(there.getX() + .5, there.getY(), there.getZ() + .5);
        boolean[] met = {false};
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_village", 0).success(), "Not accepted: " + c.getLastTaskResult());
        h.onEachTick(() -> {
            if (c.distanceTo(player) <= 12) met[0] = true;
            // From then on the player walks at his heels.
            if (met[0] && c.distanceTo(player) > 4) player.teleportTo(c.getX() - 2, c.getY(), c.getZ());
            h.assertTrue(met[0] || c.isWorking(), "Over with the player " + c.distanceTo(player) + " off: " + c.getLastTaskResult());
        });
        h.succeedWhen(() -> h.assertTrue(met[0] && !c.isWorking() && c.didLastTaskSucceed() && c.getLastTaskResult().startsWith("Пришли: деревня")
                && c.distanceToSqr(there.getCenter()) < 32 * 32, "Not led back: " + c.getLastTaskResult() + " at " + c.blockPosition()));
    }

    /** Under the ground: he says it is right under them. By it already: he says so and stays. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 200)
    public static void anUndergroundOneIsLedToFromAbove(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        BlockPos at = c.blockPosition();
        c.work.course.sites.found = List.of(new CompanionMapSearch.Found(1, CompanionSites.Site.ANCIENT_CITY,
                List.of(new BoundingBox(at.getX() - 4, at.getY() - 60, at.getZ() - 4, at.getX() + 4, at.getY() - 40, at.getZ() + 4))));
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_ancient_city", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = CompanionFortressTests.finished(h, c, id);
            h.assertTrue(result.success() && result.message().contains("уже на месте") && result.message().contains("прямо под нами"), result.message());
            h.assertTrue(c.blockPosition().distManhattan(at) <= 2, "He walked: " + c.blockPosition());
        });
    }

    /** The game's own map is read over ticks, not replaced: the flat test world puts villages and strongholds on it, and no other kind. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void theRealMapIsReadOverTicks(GameTestHelper h) {
        var wanted = java.util.EnumSet.noneOf(CompanionSites.Site.class);
        for (var site : CompanionSites.Site.values()) if (site.building() && site.radius > 0) wanted.add(site);
        long began = System.nanoTime();
        var search = new CompanionMapSearch(wanted, java.util.Set.of(), null).around(h.getLevel(), h.absolutePos(BlockPos.ZERO));
        long laid = (System.nanoTime() - began) / 1_000_000;
        long[] worst = {0};
        int[] ticks = {0};
        h.succeedWhen(() -> {
            long from = System.nanoTime();
            var result = search.step(h.getLevel());
            worst[0] = Math.max(worst[0], System.nanoTime() - from);
            ticks[0]++;
            h.assertTrue(result != null, "Still reading");
            AICompanionMod.LOGGER.info("Map search: places laid in {} ms, {} ticks, worst {} ms, found {}", laid, ticks[0], worst[0] / 1_000_000, result.site());
            h.assertTrue(result.site() != null && !result.pieces().isEmpty(), "Nothing found on the map of the flat world");
        });
    }

    /** Words that say nothing of buildings by themselves, the player's own mine, the villagers by here, the switch off. */
    @GameTest(template = "empty", batch = "building_walk_settings")
    public static void onlyAWalkJustOrderedIsTalkedAbout(GameTestHelper h) {
        CompanionLocalCommands.forgetBuildingWalk();
        for (String bare : new String[]{"веди в другой", "к другому", "в следующий", "передумал"}) {
            String routed = CompanionLocalCommands.route(bare, "Олег");
            h.assertTrue(routed == null || !routed.contains(" to_") && !routed.equals("companion stop"), "«" + bare + "» with no walk: " + routed);
        }
        h.assertTrue((WALK + "to_village").equals(CompanionLocalCommands.route("веди в деревню", "Олег")), "The walk");
        h.assertTrue((WALK + "to_other").equals(CompanionLocalCommands.route("веди в другой", "Олег")), "«В другой» after a walk");
        h.assertTrue("companion stop".equals(CompanionLocalCommands.route("передумал", "Олег")), "«Передумал» after a walk");
        for (String own : new String[]{"веди в нашу шахту", "веди в старую шахту", "пойдём к нашей старой шахте", "где наша шахта?", "иди к жителям"}) {
            String routed = CompanionLocalCommands.route(own, "Олег");
            h.assertTrue(routed == null || !routed.contains(" to_") && !routed.contains("building"), "«" + own + "» routed as " + routed);
        }
        String where = CompanionLocalCommands.route("Где ближайшая крепость Края?", "Олег");
        h.assertTrue((ASK + "stronghold").equals(where), "The question of the stronghold: " + where);
        String walk = CompanionLocalCommands.route("веди к крепости Края", "Олег");
        h.assertTrue((WALK + "stronghold").equals(walk), "The walk to the stronghold stays by the eye: " + walk);
        boolean loaded = OpenRouterConfig.SPEC.isLoaded();
        if (!loaded) ConfigTracker.acceptSyncedConfig(ModConfigs.getModConfigs(AICompanionMod.MOD_ID).getFirst(), new byte[0]);
        boolean before = OpenRouterConfig.LEAD_TO_BUILDINGS.get();
        try {
            OpenRouterConfig.LEAD_TO_BUILDINGS.set(false);
            for (String said : new String[]{"веди в деревню", "где ближайшая деревня?", "веди в храм", "в другую"}) {
                String routed = CompanionLocalCommands.route(said, "Олег");
                h.assertTrue(routed == null || !routed.contains(" to_") && !routed.contains("building"), "Switched off «" + said + "»: " + routed);
            }
        } finally {
            OpenRouterConfig.LEAD_TO_BUILDINGS.set(before);
            if (!loaded) OpenRouterConfig.SPEC.acceptConfig(null);
        }
        h.succeed();
    }

    /** Through the queue, as the client gives them: «в другую» takes the place of the walk going on; «продолжай» goes to the other one. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 400)
    public static void aNewBuildingTakesTheWalkPlaceInTheQueue(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        var sites = c.work.course.sites;
        sites.found = List.of(found(h, CompanionSites.Site.VILLAGE, 90), found(h, CompanionSites.Site.VILLAGE, 110));
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), player.getUUID());
        int near = h.absolutePos(new BlockPos(90, 2, LINE)).getX(), far = h.absolutePos(new BlockPos(110, 2, LINE)).getX();
        say(link, c, "веди в деревню");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(sites.pieces != null && sites.pieces.getFirst().minX() == near, "Not the near village"))
                .thenExecute(() -> say(link, c, "в другую"))
                .thenWaitUntil(() -> h.assertTrue(sites.pieces != null && sites.pieces.getFirst().minX() == far, "Still the walk before"))
                .thenExecute(() -> say(link, c, "стоп"))
                .thenWaitUntil(() -> h.assertTrue(!c.isWorking(), "Not stopped"))
                .thenExecute(() -> say(link, c, "продолжай"))
                .thenWaitUntil(() -> h.assertTrue(c.isWorking() && sites.pieces != null && sites.pieces.getFirst().minX() == far, "«Продолжай» not to the other one"))
                .thenExecute(() -> say(link, c, "стоп")).thenSucceed();
    }

    /** A new «веди …» does not wait for the walk that is on to end: compass, building, stronghold, either way round. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 600)
    public static void aNewWalkOrderTakesTheWalkPlace(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        c.work.course.sites.found = List.of(found(h, CompanionSites.Site.VILLAGE, 90), found(h, CompanionSites.Site.STRONGHOLD, 110));
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), player.getUUID());
        var course = c.work.course;
        say(link, c, "веди на север");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(c.isWorking() && course.jobName().equals("путь на север"), "No walk north: " + course.jobName()))
                .thenIdle(5).thenExecute(() -> say(link, c, "веди на восток"))
                .thenWaitUntil(() -> h.assertTrue(course.jobName().equals("путь на восток"), "Still " + course.jobName()))
                .thenIdle(5).thenExecute(() -> say(link, c, "веди в деревню"))
                .thenWaitUntil(() -> h.assertTrue(course.jobName().contains("деревн"), "Still " + course.jobName()))
                .thenIdle(5).thenExecute(() -> say(link, c, "веди к крепости Края"))
                .thenWaitUntil(() -> h.assertTrue(course.jobName().contains("крепости Края"), "Still " + course.jobName()))
                .thenIdle(5).thenExecute(() -> say(link, c, "стоп"))
                .thenWaitUntil(() -> h.assertTrue(!c.isWorking() && !CompanionSites.leading(c), "Not stopped"))
                .thenExecute(() -> CompanionEvents.executeAction(player, "gather_stone", "", 8))
                .thenIdle(5).thenExecute(() -> {
                    h.assertTrue(c.isWorking(), "Not gathering: " + c.getLastTaskResult());
                    h.assertTrue(!CompanionHeadingCommands.leavesTheRound(WALK + "east", c), "A walk order drops a gathering");
                    say(link, c, "стоп");
                }).thenSucceed();
    }

    /** «Садись в лодку» while he leads and a boat stands at hand: the boat now, not after arrival; «продолжай» leads on. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 600)
    public static void aBoatOrderTakesTheWalkPlace(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        for (int x = 26; x <= 75; x++) for (int z = 40; z <= 90; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
        c.work.course.sites.found = List.of(found(h, CompanionSites.Site.VILLAGE, 110));
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), player.getUUID());
        h.assertTrue(!CompanionHeadingCommands.leavesTheRound("companion work row_boat 1 ride:forward", c), "No walk yet");
        say(link, c, "веди в деревню");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(c.isWorking() && c.work.course.sites.active(), "No walk"))
                .thenIdle(15).thenExecute(() -> {
                    h.assertTrue(!CompanionHeadingCommands.leavesTheRound("companion work row_boat 1 ride:forward", c), "No boat anywhere: the walk stays");
                    h.spawn(net.minecraft.world.entity.EntityType.BOAT, new BlockPos(27, 2, LINE));
                })
                .thenIdle(25).thenExecute(() -> say(link, c, "садись в лодку"))
                .thenWaitUntil(() -> h.assertTrue(c.work.rowing != null, "The boat waits for the walk: " + c.work.course.jobName()))
                .thenExecute(() -> say(link, c, "стоп"))
                .thenWaitUntil(() -> h.assertTrue(!c.isWorking(), "Not stopped"))
                .thenExecute(() -> say(link, c, "продолжай"))
                .thenWaitUntil(() -> h.assertTrue(c.isWorking() && c.work.course.sites.active(), "«Продолжай» does not lead on: " + c.getLastTaskResult()))
                .thenExecute(() -> say(link, c, "стоп")).thenSucceed();
    }

    /**
     * With a long goal standing, «продолжай» takes up the walk just broken off, through a boat ride in between too; the goal after other
     * work, after arrival (a save on the way) and when named.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 900)
    public static void continueTakesUpTheWalkBeforeTheGoal(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        var sites = c.work.course.sites;
        sites.found = List.of(found(h, CompanionSites.Site.VILLAGE, 34));
        var goals = CompanionAgendaData.get(h.getLevel().getServer());
        java.util.function.Consumer<String> order = said -> {
            var result = CompanionEvents.executeAction(player, said.split(" ")[0], said.contains(" ") ? said.split(" ")[1] : "", 0);
            h.assertTrue(result.success(), said + ": " + result.message());
        };
        java.util.function.Consumer<Boolean> goal = held -> h.assertTrue((goals.active(player.getUUID()).state == CompanionAgenda.State.HELD) == held,
                "Goal " + goals.active(player.getUUID()).state + ", " + c.getLastTaskResult());
        order.accept("pursue_goal defeat_ender_dragon");
        order.accept("walk_heading to_village");
        h.startSequence().thenIdle(10).thenExecute(() -> {
                    order.accept("stop");
                    order.accept("goal_resume");
                    h.assertTrue(c.isWorking() && sites.active(), "Not the walk: " + c.getLastTaskResult());
                    goal.accept(true);
                    order.accept("stop");
                    order.accept("goal_resume long");
                    goal.accept(false);
                    order.accept("walk_heading to_village");
                    goal.accept(true);
                    order.accept("stop");
                    h.assertTrue(CompanionEvents.executeAction(player, "gather_stone", "", 8).success(), "Not gathering: " + c.getLastTaskResult());
                }).thenIdle(5).thenExecute(() -> {
                    order.accept("stop");
                    order.accept("goal_resume");
                    goal.accept(false);
                    h.assertTrue(!sites.active(), "An old walk over the goal");
                    order.accept("walk_heading to_village");
                    c.addAdditionalSaveData(new net.minecraft.nbt.CompoundTag()); // the world is saved on the way
                    h.onEachTick(() -> { if (sites.active()) player.teleportTo(c.getX() - 3, c.getY(), c.getZ()); });
                }).thenWaitUntil(() -> h.assertTrue(!c.isWorking() && !sites.active(), "Still walking: " + c.getLastTaskResult()))
                .thenExecute(() -> {
                    goal.accept(true);
                    order.accept("goal_resume");
                    goal.accept(false);
                    order.accept("stop");
                }).thenSucceed();
    }

    /** A new walk order does not sweep away an order that waits behind the walk. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 400)
    public static void aNewWalkOrderKeepsTheOrderInLine(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), player.getUUID());
        say(link, c, "веди на север");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(c.isWorking() && CompanionSites.leading(c), "No walk"))
                .thenExecute(() -> say(link, c, "накопай 8 камня"))
                .thenIdle(5).thenExecute(() -> say(link, c, "веди на восток"))
                .thenIdle(5).thenExecute(() -> {
                    h.assertTrue(link.tasks().stream().anyMatch(task -> task.status() == dev.aicompanion.client.CompanionTaskQueue.Status.QUEUED
                            && task.steps().getFirst().type().equals("gather_stone")), "The stone order is gone: " + link.tasks());
                    link.close();
                    say(link, c, "стоп");
                }).thenSucceed();
    }

    /** A ride that will be refused, by the switch or for want of a pointed place, leaves the walk on. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 400)
    public static void aRefusedBoatOrderKeepsTheWalk(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        CompanionFortressTests.owner(h, c);
        String ride = "companion work row_boat 1 ride:";
        h.spawn(net.minecraft.world.entity.EntityType.BOAT, new BlockPos(START_X + 2, 2, LINE + 2));
        h.assertTrue(CompanionEvents.executeAction((ServerPlayer) c.work.owner.getOwnerPlayer(), "walk_heading", "north", 0).success(), "No walk");
        h.startSequence().thenIdle(15).thenExecute(() -> {
                    h.assertTrue(CompanionHeadingCommands.leavesTheRound(ride + "forward", c), "The boat is at hand");
                    h.assertTrue(!CompanionHeadingCommands.leavesTheRound(ride + "landmark", c), "No place pointed at");
                    c.setBoatCrossing(false);
                }).thenIdle(15).thenExecute(() -> {
                    h.assertTrue(!CompanionHeadingCommands.leavesTheRound(ride + "forward", c), "The crossing is switched off");
                    CompanionEvents.executeAction((ServerPlayer) c.work.owner.getOwnerPlayer(), "stop", "", 1);
                }).thenSucceed();
    }

    /** «Продолжай» beside another order, and after a goal chosen by name, means the goal, not the walk broken off. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 400)
    public static void continueBesideAnOrderTakesTheGoal(GameTestHelper h) { goalNotWalk(h, "", PlannedAction.BESIDE); }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 400)
    public static void continueAfterTheNamedGoalTakesTheGoal(GameTestHelper h) { goalNotWalk(h, "long", "auto"); }

    private static void goalNotWalk(GameTestHelper h, String which, String slot) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        c.work.course.sites.found = List.of(found(h, CompanionSites.Site.VILLAGE, 90));
        h.assertTrue(CompanionEvents.executeAction(player, "pursue_goal", "defeat_ender_dragon", 0).success(), "No goal");
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_village", 0).success(), "No walk");
        h.startSequence().thenIdle(10).thenExecute(() -> {
                    CompanionEvents.executeAction(player, "stop", "", 1);
                    var first = CompanionEvents.executeAction(player, "goal_resume", which, 1, slot);
                    h.assertTrue(first.success() && !c.work.course.sites.active(), "Not the goal: " + first.message());
                    CompanionEvents.executeAction(player, "stop", "", 1);
                    var later = CompanionEvents.executeAction(player, "goal_resume", "", 1);
                    h.assertTrue(later.success() && !c.work.course.sites.active(), "The old walk over the goal: " + later.message());
                    CompanionEvents.executeAction(player, "stop", "", 1);
                }).thenSucceed();
    }

    /** CompanionChatScreen: what drops the plans before the order is queued. */
    private static void say(CompanionParkLink link, CompanionEntity c, String text) {
        String command = CompanionLocalCommands.route(text, "Олег");
        if (CompanionLocalCommands.cancelsPlans(command) || CompanionHeadingCommands.leavesTheRound(command, c, link.moreThanAWalk())) link.cancelAll(false, false, false);
        if (!"companion stop".equals(command)) link.submit(CompanionLocalCommands.actions(command), "gametest-building-walk", () -> false);
        else CompanionEvents.executeAction(((net.minecraft.server.level.ServerLevel) c.level()).getServer().getPlayerList().getPlayer(c.getOwnerId()), "stop", "", 1);
    }

    /** Asked before the game's full check: it never turns away a place the game would take, and turns away most of the rest. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aMonumentIsLookedForOnlyInOpenSea(GameTestHelper h) {
        var access = h.getLevel().registryAccess();
        var biomes = MultiNoiseBiomeSource.createFromPreset(access.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        var sampler = RandomState.create(access.asGetterLookup(), NoiseGeneratorSettings.OVERWORLD, 105L).sampler();
        int game = 0, asked = 0, all = 0;
        for (int x = -200; x <= 200; x += 20) for (int z = -200; z <= 200; z += 20) {
            ChunkPos at = new ChunkPos(x, z);
            boolean takes = biomes.getBiomesWithin(at.getBlockX(9), 63, at.getBlockZ(9), 29, sampler).stream()
                    .allMatch(biome -> biome.is(BiomeTags.REQUIRED_OCEAN_MONUMENT_SURROUNDING));
            boolean open = CompanionMapSearch.openSea(at, 63, biomes, sampler);
            h.assertTrue(open || !takes, "A monument of the game's turned away at " + at);
            all++; if (takes) game++; if (open) asked++;
        }
        h.assertTrue(game > 0 && asked < all / 2 && asked <= game * 2, "Places " + all + ", the game takes " + game + ", asked in full " + asked);
        h.succeed();
    }

    /** With no eye the stronghold is led to by the map, the game's own search (a stop of the server) not called. */
    @GameTest(template = "large_search", skyAccess = true)
    public static void withNoEyeTheGameSearchIsNotCalled(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        c.work.course.sites.found = List.of(found(h, CompanionSites.Site.STRONGHOLD, 90));
        var before = CompanionCourse.stronghold;
        int[] called = {0};
        try {
            CompanionCourse.stronghold = (level, from) -> { called[0]++; return from.offset(1000, 0, 0); };
            var order = CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0);
            h.assertTrue(order.success() && c.work.course.sites.active() && called[0] == 0, "Called " + called[0] + ": " + order.message());
        } finally { CompanionCourse.stronghold = before; }
        CompanionEvents.executeAction(player, "stop", "", 1);
        h.succeed();
    }

    /** Treasure is one block: he comes right over it. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 300)
    public static void theTreasureIsComeRightOver(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        BlockPos chest = c.blockPosition().east(7);
        c.work.course.sites.found = List.of(new CompanionMapSearch.Found(1, CompanionSites.Site.TREASURE,
                List.of(new BoundingBox(chest.getX(), chest.getY() - 9, chest.getZ(), chest.getX(), chest.getY() + 9, chest.getZ()))));
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_treasure", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        BoundingBox box = CompanionMapSearch.boxOf(CompanionSites.Site.TREASURE, new ChunkPos(3, 4), -64, 320);
        h.assertTrue(box.minX() == 57 && box.maxX() == 57 && box.minZ() == 73 && box.maxZ() == 73, "The chest's block: " + box);
        h.onEachTick(() -> player.teleportTo(c.getX() - 3, c.getY(), c.getZ()));
        h.succeedWhen(() -> {
            CompanionActionResult result = CompanionFortressTests.finished(h, c, id);
            double off = Math.hypot(c.getX() - chest.getX() - .5, c.getZ() - chest.getZ() - .5);
            h.assertTrue(result.success() && off <= 3, "Stopped " + off + " short: " + result.message());
        });
    }

    /** Wide water on the straight way is told of once; a wreck, which may lie on a beach, is not said to be under anything. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 200)
    public static void wideWaterAheadIsToldOnce(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        for (int x = 35; x <= 75; x++) for (int z = 40; z <= 90; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
        c.work.course.sites.found = List.of(found(h, CompanionSites.Site.SHIPWRECK, 110));
        var lines = new ArrayList<String>();
        int[] serial = {c.autonomyLineSerial()};
        h.onEachTick(() -> { if (serial[0] != c.autonomyLineSerial()) { serial[0] = c.autonomyLineSerial(); lines.add(c.autonomyLine()); } });
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_shipwreck", 0).success(), "Not accepted: " + c.getLastTaskResult());
        h.runAfterDelay(100, () -> {
            h.assertTrue(lines.stream().filter(line -> line.contains("большая вода")).count() == 1, "Said: " + lines);
            h.assertTrue(lines.stream().noneMatch(line -> line.contains("под землёй")), "Said: " + lines);
            CompanionEvents.executeAction(player, "stop", "", 1);
            h.succeed();
        });
    }

    /** Lava far down below the way is not what stopped him. */
    @GameTest(template = "large_search", skyAccess = true)
    public static void lavaFarBelowIsNotTheObstacle(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        for (int x = START_X + 3; x <= START_X + 20; x++) for (int z = LINE - 4; z <= LINE + 4; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.LAVA);
        h.setBlock(new BlockPos(START_X, 14, LINE), Blocks.STONE);
        BlockPos top = h.absolutePos(new BlockPos(START_X, 15, LINE));
        c.setPos(top.getX() + .5, top.getY(), top.getZ() + .5);
        c.work.course.sites.found = List.of(found(h, CompanionSites.Site.VILLAGE, 90));
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_village", 0).success(), "Not accepted: " + c.getLastTaskResult());
        c.work.course.sites.pieces = c.work.course.sites.found.getFirst().pieces();
        c.work.course.sites.closed(h.getLevel());
        h.assertTrue(c.getLastTaskResult().contains("Дальше не пройти") && !c.getLastTaskResult().contains("лава"), c.getLastTaskResult());
        h.succeed();
    }

    /** The cells of the map are a square: nothing farther than the radius told is laid to be read. */
    @GameTest(template = "empty")
    public static void noPlaceBeyondTheRadiusIsRead(GameTestHelper h) {
        BlockPos from = h.absolutePos(BlockPos.ZERO);
        var search = new CompanionMapSearch(java.util.Set.of(CompanionSites.Site.VILLAGE), java.util.Set.of(), null).around(h.getLevel(), from);
        double farthest = search.farthest(from);
        h.assertTrue(farthest > 0 && farthest <= 1600, "Read so far: " + farthest);
        h.succeed();
    }

    private static CompanionMapSearch.Found found(GameTestHelper h, CompanionSites.Site site, int x) {
        BoundingBox box = BoundingBox.fromCorners(h.absolutePos(new BlockPos(x, 2, LINE - 3)), h.absolutePos(new BlockPos(x + 6, 9, LINE + 3)));
        return new CompanionMapSearch.Found(new ChunkPos(box.getCenter()).toLong(), site, List.of(box));
    }
}
