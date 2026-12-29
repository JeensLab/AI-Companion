package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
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
            String routed = CompanionLocalCommands.route(pair[0], "Олег");
            h.assertTrue((WALK + pair[1]).equals(routed), "«" + pair[0] + "» routed as " + routed);
        }
        String[][] asked = {{"где ближайшая деревня?", "to_village"}, {"Олег, где деревня", "to_village"}, {"в какой стороне особняк?", "to_mansion"},
                {"далеко до аванпоста?", "to_outpost"}, {"есть тут деревня?", "to_village"}, {"где крепость?", "fortress_here"}};
        for (String[] pair : asked) {
            String routed = CompanionLocalCommands.route(pair[0], "Олег");
            h.assertTrue((ASK + pair[1]).equals(routed), "«" + pair[0] + "» routed as " + routed);
        }
        for (String stop : new String[]{"больше не идём", "никуда не идём", "всё, больше не веди", "передумал идти", "стоп"}) {
            String routed = CompanionLocalCommands.route(stop, "Олег");
            h.assertTrue("companion stop".equals(routed), "«" + stop + "» routed as " + routed);
        }
        for (String other : new String[]{"не пойдём в деревню", "не веди меня в деревню", "я был в деревне", "в деревне был житель", "построй деревню",
                "где ты видел деревню?", "пойдём со мной в деревню", "пошли в шахту", "пойдём в шахту", "иди в город", "пойдём в деревню и накопай угля", "в деревню не хочу", "найди дерево", "веди в деревню?", "деревня красивая"}) {
            String routed = CompanionLocalCommands.route(other, "Олег");
            h.assertTrue(routed == null || !routed.contains(" to_") && !routed.contains("building"), "«" + other + "» routed as " + routed);
        }
        String marked = CompanionLocalCommands.route("веди в деревню", "Олег", List.of("деревня у реки"), true);
        h.assertTrue(marked == null || !marked.contains("to_village"), "Past the marker of the player: " + marked);
        String own = CompanionLocalCommands.route("веди в село", "Олег", List.of("село"), true);
        h.assertTrue(own == null || !own.contains("to_village"), "Past the marker «село»: " + own);
        // One question for a word of several buildings; the bare answer is taken, and only right after it.
        String[][] ambiguous = {{"веди в храм", "temple", "в пустыне", "to_desert_pyramid"}, {"найди руины", "ruins", "тропа руин", "to_trail_ruins"},
                {"пойдём в город", "city", "древний", "to_ancient_city"}};
        for (String[] row : ambiguous) {
            String question = CompanionLocalCommands.route(row[0], "Олег");
            h.assertTrue((ASK + "which " + row[1]).equals(question), "«" + row[0] + "» routed as " + question);
            String answer = CompanionLocalCommands.route(row[2], "Олег");
            h.assertTrue((WALK + row[3]).equals(answer), "«" + row[2] + "» routed as " + answer);
            h.assertTrue(CompanionLocalCommands.route(row[2], "Олег") == null, "The answer taken twice: " + row[2]);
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
                    h.assertTrue(!c.isWorking() && said.contains("Особняка поблизости нет") && said.contains("деревня") && said.contains("веди в деревню"), said);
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
        h.startSequence().thenExecuteAfter(200, () -> {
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

    private static CompanionMapSearch.Found found(GameTestHelper h, CompanionSites.Site site, int x) {
        BoundingBox box = BoundingBox.fromCorners(h.absolutePos(new BlockPos(x, 2, LINE - 3)), h.absolutePos(new BlockPos(x + 6, 9, LINE + 3)));
        return new CompanionMapSearch.Found(new ChunkPos(box.getCenter()).toLong(), site, List.of(box));
    }
}
