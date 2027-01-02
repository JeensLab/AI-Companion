package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionBuildingCommands;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.resources.ResourceKey;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * «Пойдём в пустыню» (walk_heading to_biome_…): the phrases, the search over a sampler of biomes (the world of a GameTest is one
 * biome), its time a tick with the overworld's real biomes, and the walk into a biome filled into the arena.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBiomeWalkTests {
    private static final int LINE = 64;
    private static final String WALK = "companion work walk_heading 0 ", ASK = "companion where_going building ";

    @GameTest(template = "empty")
    public static void biomePhrasesAreHeard(GameTestHelper h) {
        CompanionBuildingCommands.forget();
        String[][] said = {
                {"Олег, пойдём в снежный биом", "snowy"}, {"веди к снегам", "snowy"}, {"пошли в зимний биом, Олег", "snowy"},
                {"отведи меня в джунгли", "jungle"}, {"веди в пустыню", "desert"}, {"найди пустыню", "desert"}, {"пошли в болото", "swamp"},
                {"пойдём на болото", "swamp"}, {"пойдём в саванну", "savanna"}, {"пошли в тайгу", "taiga"}, {"веди в холодный лес", "taiga"},
                {"пойдём в горы", "mountains"}, {"веди на равнину", "plains"}, {"пойдём к океану", "ocean"}, {"пойдём к морю", "ocean"},
                {"пойдём в грибной биом", "mushroom"}, {"веди на грибной остров", "mushroom"}, {"пойдём в вишнёвую рощу", "cherry"},
                {"веди в тёмный лес", "dark_forest"}, {"пойдём в бедлендс", "badlands"}, {"веди в месу", "badlands"},
                {"отведи меня в жаркое место", "hot"}};
        for (String[] pair : said) {
            String routed = CompanionLocalCommands.route(pair[0], "Олег");
            h.assertTrue((WALK + "to_biome_" + pair[1]).equals(routed), "«" + pair[0] + "» routed as " + routed);
        }
        for (CompanionSites.Site site : CompanionSites.Site.values()) if (site.biome != null) {
            String routed = CompanionLocalCommands.route("веди " + site.to, "Олег");
            h.assertTrue((WALK + site.item).equals(routed), "«веди " + site.to + "» routed as " + routed);
            h.assertTrue(CompanionCourse.valid(site.item) && CompanionCourse.valid(site.item + "_other"), "Not of a plan: " + site.item);
        }
        String[][] asked = {{"где ближайшая пустыня?", "desert"}, {"Олег, в какой стороне океан?", "ocean"}, {"есть тут тайга?", "taiga"},
                {"далеко до джунглей?", "jungle"}};
        for (String[] pair : asked) {
            String routed = CompanionLocalCommands.route(pair[0], "Олег");
            h.assertTrue((ASK + "to_biome_" + pair[1]).equals(routed), "«" + pair[0] + "» routed as " + routed);
        }
        for (String[] pair : new String[][]{{"пойдём в другую пустыню", "to_biome_desert_other"}, {"веди в другой снежный биом", "to_biome_snowy_other"},
                {"веди в другое болото", "to_biome_swamp_other"}, {"в другую", "to_other"}}) {
            String routed = CompanionLocalCommands.route(pair[0], "Олег");
            h.assertTrue((WALK + pair[1]).equals(routed), "«" + pair[0] + "» routed as " + routed);
        }
        for (String other : new String[]{"не пойдём в пустыню", "не веди меня в джунгли", "был в пустыне", "принеси песка из пустыни",
                "построй дом в лесу", "пойдём в лес за деревом", "пойдём в лес", "пойдём в шахту", "иди в горы", "иди к океану",
                "пойдём в пустыню и накопай песка", "пойдём в пустыню?", "пойдём в 2 пустыни", "в пустыне жарко", "пойдём со мной в тайгу",
                "пойдём в ад", "найди снега", "найди мне снега", "поищи снега", "есть снега?", "веди в снега", "веди в мангры",
                "веди в мангровое болото", "пошли на снежную равнину", "веди в тундру", "веди в пышные пещеры", "веди в пещеры", "пойдём на гору", "где ты видел джунгли?", "вчера ходили в тайгу"}) {
            String routed = CompanionLocalCommands.route(other, "Олег");
            h.assertTrue(routed == null || !routed.contains("to_biome_") && !routed.contains("building"), "«" + other + "» routed as " + routed);
        }
        String village = CompanionLocalCommands.route("веди в деревню в пустыне", "Олег");
        h.assertTrue((WALK + "to_village_desert").equals(village), "The village in the desert: " + village);
        String temple = CompanionLocalCommands.route("веди к храму в джунглях", "Олег");
        h.assertTrue((WALK + "to_jungle_pyramid").equals(temple), "The temple: " + temple);
        for (String[] own : new String[][]{{"веди в пустыню", "пустыня"}, {"веди в джунгли", "дом в джунглях"}, {"пойдём к морю", "море"},
                {"веди к хвойному лесу", "хвойный лес"}, {"веди к горному биому", "горный биом"}, {"веди к бесплодным землям", "бесплодные земли"}}) {
            String routed = CompanionLocalCommands.route(own[0], "Олег", List.of(own[1]), true);
            h.assertTrue(routed == null || !routed.contains("to_biome_"), "Past the marker «" + own[1] + "»: " + routed);
        }
        String cold = CompanionLocalCommands.route("веди в тёмный лес", "Олег", List.of("лес"), true);
        h.assertTrue((WALK + "to_biome_dark_forest").equals(cold), "The marker «лес» is another place: " + cold);
        for (String[] row : new String[][]{{"веди в храм", "веди в джунгли", "to_jungle_pyramid"}, {"веди в храм", "пойдём в пустыню", "to_desert_pyramid"},
                {"веди в храм", "найди пустыню", "to_desert_pyramid"}, {"веди в храм", "веди к океану", "to_monument"},
                {"веди в храм", "иди в пустыню", "to_desert_pyramid"}, {"найди руины", "веди к океану", "to_ocean_ruin"},
                {"веди в храм", "веди в саванну", "to_biome_savanna"}}) {
            CompanionBuildingCommands.forget();
            CompanionLocalCommands.route(row[0], "Олег");
            String routed = CompanionLocalCommands.route(row[1], "Олег");
            h.assertTrue((WALK + row[2]).equals(routed), "«" + row[1] + "» after «" + row[0] + "» routed as " + routed);
        }
        var before = CompanionBuildingCommands.on;
        try {
            CompanionBuildingCommands.on = () -> false;
            for (String off : new String[]{"веди в пустыню", "где ближайшая пустыня?", "пойдём в другую тайгу"}) {
                String routed = CompanionLocalCommands.route(off, "Олег");
                h.assertTrue(routed == null || !routed.contains("to_biome_") && !routed.contains("building"), "Switched off «" + off + "»: " + routed);
            }
        } finally { CompanionBuildingCommands.on = before; }
        h.succeed();
    }

    /** Patches of desert over plains: the nearest place well inside, the other patch for «в другую», the one underfoot, none and a like one. */
    @GameTest(template = "empty")
    public static void theBiomeSearchOverASampler(GameTestHelper h) {
        Holder<Biome> plains = biome(h, Biomes.PLAINS), desert = biome(h, Biomes.DESERT), badlands = biome(h, Biomes.BADLANDS), ocean = biome(h, Biomes.OCEAN);
        var site = CompanionSites.Site.BIOME_DESERT;
        // A big patch east (x 200..600) and another west; a sliver near by, too thin to stand in.
        CompanionBiomeSearch.At two = (x, z) -> Math.abs(z) < 200 && (x >= 200 && x < 600 || x <= -900 && x > -1200) || x >= 60 && x < 70 ? desert : plains;
        var found = read(h, site, BlockPos.ZERO, List.of(), false, two);
        BoundingBox first = found.pieces().getFirst();
        h.assertTrue(first.minX() >= 212 && first.minX() <= 260 && Math.abs(first.minZ()) <= 32, "Nearest, inside: " + first);
        var other = read(h, site, new BlockPos(300, 70, 0), List.of(found.at()), true, two);
        h.assertTrue(!other.pieces().isEmpty() && other.pieces().getFirst().minX() <= -912, "The other patch: " + other.pieces());
        var again = read(h, site, new BlockPos(-1000, 70, 0), List.of(found.at(), other.at()), true, two);
        h.assertTrue(again.pieces().isEmpty(), "A third one out of two: " + again.pieces());
        // A gap wider than the grid's step: the patch beyond it, near as it is, is another one.
        CompanionBiomeSearch.At close = (x, z) -> Math.abs(z) < 200 && (x >= 20 && x < 46 || x >= 80 && x < 200) ? desert : plains;
        var left = read(h, site, BlockPos.ZERO, List.of(), false, close);
        var next = read(h, site, BlockPos.ZERO, List.of(left.at()), true, close);
        h.assertTrue(!next.pieces().isEmpty() && next.pieces().getFirst().minX() >= 92, "Past a narrow gap: " + next.pieces());
        // Underfoot: «в другую» with no walk before leaves it out too; a plain order says he is there.
        var under = read(h, site, new BlockPos(300, 70, 0), List.of(), true, two);
        h.assertTrue(under.pieces().getFirst().minX() < -900, "The patch underfoot: " + under.pieces());
        var here = new CompanionBiomeSearch(site, site.similar(), new BlockPos(300, 70, 0), List.of(), false, two, -64, 320);
        h.assertTrue(here.step(h.getLevel()) != null && here.here(), "Already there");
        // None within the radius; the like one seen on the way.
        CompanionBiomeSearch.At red = (x, z) -> x > 400 && x < 700 ? badlands : x > CompanionBiomeSearch.RADIUS + 40 ? desert : plains;
        var search = new CompanionBiomeSearch(site, site.similar(), BlockPos.ZERO, List.of(), false, red, -64, 320);
        var none = read(h, search);
        h.assertTrue(none.pieces().isEmpty() && search.similar() != null && search.similar().site() == CompanionSites.Site.BIOME_BADLANDS, "Like one: " + search.similar());
        // The ocean: the shore on the side come from, on land.
        CompanionBiomeSearch.At sea = (x, z) -> x >= 500 ? ocean : plains;
        var shore = read(h, CompanionSites.Site.BIOME_OCEAN, BlockPos.ZERO, List.of(), false, sea).pieces().getFirst();
        h.assertTrue(shore.minX() < 500 && shore.minX() >= 484, "The shore: " + shore);
        var beside = new CompanionBiomeSearch(CompanionSites.Site.BIOME_OCEAN, null, new BlockPos(490, 70, 0), List.of(), false, sea, -64, 320);
        h.assertTrue(beside.here(), "By the ocean already");
        h.succeed();
    }

    /**
     * The overworld's real biomes: a rare one makes the whole radius be read, a few milliseconds a tick, and no cave's biome is told at
     * the height asked. The worst tick is logged for the PR.
     */
    @GameTest(template = "empty", timeoutTicks = 2000)
    public static void theRealBiomesAreReadOverTicks(GameTestHelper h) {
        var access = h.getLevel().registryAccess();
        var source = MultiNoiseBiomeSource.createFromPreset(access.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        var sampler = RandomState.create(access.asGetterLookup(), NoiseGeneratorSettings.OVERWORLD, 105L).sampler();
        CompanionBiomeSearch.At real = (x, z) -> source.getNoiseBiome(x >> 2, 64, z >> 2, sampler);
        for (int x = -3000; x <= 3000; x += 100) for (int z = -3000; z <= 3000; z += 100)
            h.assertTrue(!real.at(x, z).is(Tags.Biomes.IS_CAVE), "A cave's biome at " + x + " " + z);
        var kinds = java.util.Arrays.stream(CompanionSites.Site.values()).filter(one -> one.biome != null && one.world == net.minecraft.world.level.Level.OVERWORLD).toList();
        CompanionBiomeSearch[] search = {null};
        int[] kind = {0}, ticks = {0}, found = {0};
        long[] worst = {0}, total = {0}, busiest = {0};
        var threads = java.lang.management.ManagementFactory.getThreadMXBean();
        h.succeedWhen(() -> {
            if (kind[0] < kinds.size()) {
            var site = kinds.get(kind[0]);
            long began = System.nanoTime(), busy = threads.getCurrentThreadCpuTime();
            if (search[0] == null) search[0] = new CompanionBiomeSearch(site, site.similar(), BlockPos.ZERO, List.of(), false, real, -64, 320);
            var result = search[0].step(h.getLevel());
            long took = System.nanoTime() - began;
            worst[0] = Math.max(worst[0], took); total[0] += took; ticks[0]++;
            busiest[0] = Math.max(busiest[0], threads.getCurrentThreadCpuTime() - busy);
            if (result != null) {
                if (!result.pieces().isEmpty()) found[0]++;
                AICompanionMod.LOGGER.info("Biome search {}: {} ticks, {} ms, found {}", site.item, ticks[0], total[0] / 1_000_000, !result.pieces().isEmpty());
                search[0] = null; kind[0]++; ticks[0] = 0; total[0] = 0;
            }
            }
            h.assertTrue(kind[0] == kinds.size(), "Still reading");
            // The clock of the wall also counts the time a busy machine keeps the thread waiting; the bound is on its own.
            AICompanionMod.LOGGER.info("Biome search: worst tick {} ms, of the thread's own time {} ms, found {} of {}",
                    worst[0] / 1_000_000.0, busiest[0] / 1_000_000.0, found[0], kinds.size());
            h.assertTrue(found[0] >= 12 && busiest[0] < 100_000_000, "Found " + found[0] + ", busiest " + busiest[0] / 1_000_000 + " ms");
        });
    }

    /** Into the desert filled into the arena: asked first, led beside the player, well inside at the end, and «уже здесь» the next time. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1600)
    public static void heLeadsWellIntoTheBiome(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        var sites = c.work.course.sites;
        fill(h, 30, 76, biome(h, Biomes.DESERT));
        sites.biomes = sampler(h);

        var where = CompanionEvents.executeAction(player, CompanionWhereGoing.ACTION, "building to_biome_desert", 1);
        h.assertTrue((where.message().startsWith("Пустыня на востоке, примерно") || where.message().startsWith("Сейчас гляну")) && !c.isWorking(), "Asked: " + where.message());
        var snow = CompanionEvents.executeAction(player, CompanionWhereGoing.ACTION, "building to_biome_snowy", 1);
        h.assertTrue(snow.message().startsWith("Сейчас гляну") || snow.message().startsWith("Снежного биома поблизости нет"), "None: " + snow.message());
        CompanionSites.setLeads(c, false);
        var off = CompanionEvents.executeAction(player, "walk_heading", "to_biome_desert", 0);
        h.assertTrue(!off.success() && off.message().contains("Водить к постройкам") && !c.isWorking(), "Switched off: " + off.message());
        CompanionSites.setLeads(c, true);

        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_biome_desert", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        boolean[] follows = {true};
        h.onEachTick(() -> { if (follows[0]) player.teleportTo(c.getX() - 3, c.getY(), c.getZ()); });
        h.startSequence().thenWaitUntil(() -> {
            CompanionActionResult result = CompanionFortressTests.finished(h, c, id);
            h.assertTrue(result.success() && result.message().startsWith("Пришли: вот пустыня.") && result.message().contains("шезлонга"), result.message());
            h.assertTrue(CompanionBiomeSearch.deep(h.getLevel(), c.blockPosition(), CompanionSites.Site.BIOME_DESERT), "At the edge: " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)));
        }).thenExecute(() -> {
            follows[0] = false;
            h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_biome_desert", 0).success(), "Not accepted: " + c.getLastTaskResult());
        }).thenWaitUntil(() -> h.assertTrue(!c.isWorking() && c.getLastTaskResult().startsWith("Мы уже здесь: пустыня") && c.getLastTaskResult().contains("веди в другую"),
                c.getLastTaskResult())).thenExecute(() -> fill(h, 30, 76, biome(h, Biomes.PLAINS))).thenSucceed();
    }

    /** The warped forest of the Nether: the order and its likes, the question, what is no order, and the hint of the wait for pearls. */
    @GameTest(template = "large_search", skyAccess = true)
    public static void theWarpedForestIsAskedFor(GameTestHelper h) {
        CompanionBuildingCommands.forget();
        for (String said : new String[]{"веди в искажённый лес", "Олег, пойдём в искажённый биом", "веди в лес эндерменов", "найди бирюзовый лес",
                "отведи меня в бирюзовый лес", "веди в искажённый лес в Незере", "найди лес эндерменов в незере"}) {
            String routed = CompanionLocalCommands.route(said, "Олег");
            h.assertTrue((WALK + "to_biome_warped").equals(routed), "«" + said + "» routed as " + routed);
        }
        String other = CompanionLocalCommands.route("веди в другой искажённый лес", "Олег");
        h.assertTrue((WALK + "to_biome_warped_other").equals(other), "Another one: " + other);
        String asked = CompanionLocalCommands.route("а где искажённый лес?", "Олег");
        h.assertTrue((ASK + "to_biome_warped").equals(asked), "Asked: " + asked);
        String askedThere = CompanionLocalCommands.route("где искажённый лес в незере?", "Олег");
        h.assertTrue((ASK + "to_biome_warped").equals(askedThere), "Asked of the Nether: " + askedThere);
        String own = CompanionLocalCommands.route("веди в искажённый лес", "Олег", List.of("искажённый лес"), true);
        h.assertTrue(own == null || !own.contains("to_biome_"), "Past the player's marker: " + own);
        var before = CompanionBuildingCommands.on;
        try {
            CompanionBuildingCommands.on = () -> false;
            String off = CompanionLocalCommands.route("веди в искажённый лес", "Олег");
            h.assertTrue(off == null || !off.contains("to_biome_"), "Switched off: " + off);
        } finally { CompanionBuildingCommands.on = before; }
        for (String not : new String[]{"не веди в искажённый лес", "не веди меня в лес эндерменов", "не пойдём в бирюзовый лес", "был в искажённом лесу",
                "принеси стебель из искажённого леса", "построй дом в искажённом лесу", "веди в искажённый лес и накопай там", "в искажённом лесу красиво"}) {
            String routed = CompanionLocalCommands.route(not, "Олег");
            h.assertTrue(routed == null || !routed.contains("to_biome_"), "«" + not + "» routed as " + routed);
        }
        // Said in the overworld: it is in the Nether, through a portal first; nothing is walked.
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        for (var said : List.of(CompanionEvents.executeAction(player, "walk_heading", "to_biome_warped", 0),
                CompanionEvents.executeAction(player, CompanionWhereGoing.ACTION, "building to_biome_warped", 1)))
            h.assertTrue(said.message().contains("в Незере") && said.message().contains("портал") && !c.isWorking(), "From the overworld: " + said.message());
        h.succeed();
    }

    /** The hint of the wait for pearls goes by where the player is: the overworld, the Nether out of the forest or in it, the End, the switch. */
    @GameTest(template = "large_search", skyAccess = true)
    public static void theWaitForPearlsGoesByWhereThePlayerIs(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        String home = pearls(c);
        h.assertTrue(home.contains("эндермена — возьмусь") && home.contains("в портал и скажи «веди в искажённый лес»"), "From the overworld: " + home);
        CompanionSites.setLeads(c, false);
        h.assertTrue(!pearls(c).contains("«веди"), "Switched off: " + pearls(c));
        CompanionSites.setLeads(c, true);
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos at = new BlockPos(6016, 70, 3616);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) nether.getChunk((at.getX() >> 4) + x, (at.getZ() >> 4) + z);
        player.teleportTo(nether, at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
        paint(h, nether, at, Biomes.CRIMSON_FOREST);
        String out = pearls(c);
        h.assertTrue(out.contains("скажи «веди в искажённый лес»") && !out.contains("портал"), "In the Nether: " + out);
        paint(h, nether, at, Biomes.WARPED_FOREST);
        h.assertTrue(!pearls(c).contains("«веди") && pearls(c).contains("возьмусь"), "In the forest already: " + pearls(c));
        paint(h, nether, at, Biomes.NETHER_WASTES);
        var end = h.getLevel().getServer().getLevel(Level.END);
        end.getChunkAt(at);
        player.teleportTo(end, at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
        h.assertTrue(!pearls(c).contains("«веди"), "In the End: " + pearls(c));
        BlockPos back = h.absolutePos(new BlockPos(1, 2, 1));
        player.teleportTo(h.getLevel(), back.getX() + .5, back.getY(), back.getZ() + .5, 0, 0);
        h.succeed();
    }

    /** The biome begins over lava with the shore past it: he bridges on and has come on the shore, not in the middle of the bridge. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void heHasNotComeInTheMiddleOfHisBridge(GameTestHelper h) {
        overTheLavaStrip(h, 44, "Пришли: вот искажённый лес.", 45);
    }

    /** The place picked is itself over the lava: he comes to it on his bridge and says what is under them. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void thePlaceOverLavaIsToldSo(GameTestHelper h) {
        overTheLavaStrip(h, 55, "Пришли: искажённый лес вокруг, но под нами лава.", 40);
    }

    /** Lava across the arena from x 30 to {@code shore}, the warped forest from 34 to 76: the walk ends with {@code said}, at x {@code from} or farther. */
    private static void overTheLavaStrip(GameTestHelper h, int shore, String said, int from) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.NETHERRACK, 64));
        c.setItem(2, new ItemStack(Items.NETHERRACK, 64));
        for (int x = 30; x <= shore; x++) for (int z = 1; z <= 126; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.LAVA);
        fill(h, 34, 76, biome(h, Biomes.WARPED_FOREST));
        c.work.course.sites.biomes = sampler(h);
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_biome_warped", 0).success(), c.getLastTaskResult());
        long id = c.activeWorkId();
        h.onEachTick(() -> { if (c.isWorking()) player.teleportTo(c.getX() - 2, c.getY(), c.getZ()); });
        h.succeedWhen(() -> {
            CompanionActionResult result = CompanionFortressTests.finished(h, c, id);
            BlockPos at = c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO));
            h.assertTrue(result.success() && result.message().startsWith(said) && at.getX() >= from, result.message() + " at " + at.toShortString());
        });
    }

    /** On the bedrock roof of the Nether the forest is under them, and that is said. */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void onTheRoofTheForestIsUnderThem(GameTestHelper h) {
        inTheForest(h, new BlockPos(6144, 127, 3616), false, "прямо под нами, под крышей из бедрока");
    }

    /** On a bridge over the lava in the forest already: it is all round, and the lava is said. */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void overTheLavaOfTheForestTheLavaIsSaid(GameTestHelper h) {
        inTheForest(h, new BlockPos(6272, 60, 3616), true, "но под нами лава");
    }

    /** In a box of the Nether's own, whose biome is told to be the warped forest: «веди в искажённый лес», and the words of the end. */
    private static void inTheForest(GameTestHelper h, BlockPos base, boolean lava, String said) {
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        var home = new net.minecraft.world.level.ChunkPos(base);
        nether.setChunkForced(home.x, home.z, true);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) nether.getChunk(home.x + x, home.z + z);
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y <= 6; y++) {
            var block = y == 0 ? Blocks.BEDROCK : lava && y == 1 ? Blocks.LAVA : lava && y == 2 && z == 8 ? Blocks.NETHERRACK : Blocks.AIR;
            nether.setBlock(base.offset(x, y, z), block.defaultBlockState(), 2);
        }
        CompanionEntity[] him = {null};
        ServerPlayer[] them = {null};
        long[] id = {0};
        h.onEachTick(() -> {
            if (him[0] != null || !nether.isPositionEntityTicking(base) || !nether.areEntitiesLoaded(home.toLong())) return;
            var c = him[0] = new CompanionEntity(AICompanionMod.COMPANION.get(), nether);
            var player = them[0] = h.makeMockServerPlayerInLevel();
            int up = lava ? 3 : 1;
            c.moveTo(base.getX() + 6.5, base.getY() + up, base.getZ() + 8.5, 0, 0);
            nether.addFreshEntity(c);
            player.teleportTo(nether, base.getX() + 4.5, base.getY() + up, base.getZ() + 8.5, 0, 0);
            c.setOwnerId(player.getUUID());
            player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
            CompanionEvents.getOwnedCompanion(player);
            var warped = biome(h, Biomes.WARPED_FOREST);
            c.work.course.sites.biomes = (x, z) -> warped;
            var accepted = CompanionEvents.executeAction(player, "walk_heading", "to_biome_warped", 0);
            h.assertTrue(accepted.success(), accepted.message());
            id[0] = c.activeWorkId();
        });
        h.succeedWhen(() -> {
            h.assertTrue(him[0] != null, "Not loaded");
            CompanionActionResult result = him[0].workResult(id[0]);
            h.assertTrue(result != null && !him[0].isWorking(), "Still walking");
            h.assertTrue(result.success() && result.message().contains(said), result.message());
            him[0].discard();
            BlockPos back = h.absolutePos(new BlockPos(0, 1, 0));
            them[0].teleportTo(h.getLevel(), back.getX() + .5, back.getY(), back.getZ() + .5, 0, 0);
            nether.setChunkForced(home.x, home.z, false);
        });
    }

    private static String pearls(CompanionEntity c) {
        var pearls = new CompanionMilestones.Milestone("prey:ender_pearl", CompanionMilestones.Kind.PREY, null, null, Items.ENDER_PEARL, 15, "", false);
        return CompanionAgendaTogether.words(pearls, CompanionFacts.of(c));
    }

    private static void paint(GameTestHelper h, net.minecraft.server.level.ServerLevel level, BlockPos at, ResourceKey<Biome> biome) {
        h.assertTrue(FillBiomeCommand.fill(level, at.offset(-8, -8, -8), at.offset(8, 8, 8), biome(h, biome)).left().isPresent(), "Could not fill the biome");
    }

    /** None near is said so; then into the warped forest filled into the arena, well inside it. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1600)
    public static void heLeadsIntoTheWarpedForest(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        var sites = c.work.course.sites;
        sites.biomes = sampler(h);
        CompanionSites.setLeads(c, false);
        var off = CompanionEvents.executeAction(player, "walk_heading", "to_biome_warped", 0);
        h.assertTrue(!off.success() && off.message().contains("Водить к постройкам") && !c.isWorking(), "Switched off: " + off.message());
        CompanionSites.setLeads(c, true);
        var none = CompanionEvents.executeAction(player, "walk_heading", "to_biome_warped", 0);
        h.assertTrue(none.success(), "Not accepted: " + none.message());
        boolean[] follows = {true};
        h.onEachTick(() -> { if (follows[0]) player.teleportTo(c.getX() - 3, c.getY(), c.getZ()); });
        long[] id = {0};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(!c.isWorking() && c.getLastTaskResult().contains("Искажённого леса поблизости нет"), c.getLastTaskResult()))
                .thenExecute(() -> {
                    fill(h, 30, 76, biome(h, Biomes.WARPED_FOREST));
                    h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_biome_warped", 0).success(), c.getLastTaskResult());
                    id[0] = c.activeWorkId();
                }).thenWaitUntil(() -> {
                    CompanionActionResult result = CompanionFortressTests.finished(h, c, id[0]);
                    h.assertTrue(result.success() && result.message().startsWith("Пришли: вот искажённый лес."), result.message());
                    h.assertTrue(CompanionBiomeSearch.deep(h.getLevel(), c.blockPosition(), CompanionSites.Site.of("to_biome_warped")), "At the edge");
                }).thenExecute(() -> { follows[0] = false; fill(h, 30, 76, biome(h, Biomes.PLAINS)); }).thenSucceed();
    }

    /** The Nether's own biomes at the height of a player there: found within the radius, a few milliseconds a tick, no chunk asked. */
    @GameTest(template = "empty", timeoutTicks = 2000)
    public static void theNetherBiomesAreReadOverTicks(GameTestHelper h) {
        var access = h.getLevel().registryAccess();
        var source = MultiNoiseBiomeSource.createFromPreset(access.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(MultiNoiseBiomeSourceParameterLists.NETHER));
        var sampler = RandomState.create(access.asGetterLookup(), NoiseGeneratorSettings.NETHER, 105L).sampler();
        CompanionBiomeSearch.At real = (x, z) -> source.getNoiseBiome(x >> 2, 64 >> 2, z >> 2, sampler);
        var site = CompanionSites.Site.of("to_biome_warped");
        var search = new CompanionBiomeSearch(site, site.similar(), BlockPos.ZERO, List.of(), false, real, 0, 128);
        var threads = java.lang.management.ManagementFactory.getThreadMXBean();
        long[] worst = {0}, busiest = {0};
        h.succeedWhen(() -> {
            long began = System.nanoTime(), busy = threads.getCurrentThreadCpuTime();
            var result = search.step(h.getLevel());
            worst[0] = Math.max(worst[0], System.nanoTime() - began);
            busiest[0] = Math.max(busiest[0], threads.getCurrentThreadCpuTime() - busy);
            h.assertTrue(result != null, "Still reading");
            AICompanionMod.LOGGER.info("Nether biome search: worst tick {} ms, of the thread's own time {} ms", worst[0] / 1_000_000.0, busiest[0] / 1_000_000.0);
            h.assertTrue(busiest[0] < 100_000_000, "Busiest " + busiest[0] / 1_000_000 + " ms");
            var at = result.pieces().isEmpty() ? null : result.pieces().getFirst();
            h.assertTrue(at != null && real.at(at.minX(), at.minZ()).is(Biomes.WARPED_FOREST), "Warped forest not found: " + at);
        });
    }

    /** Through the queue: «в другую» goes to the other patch, «стоп» and «продолжай» keep to it; none left is said so. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 600)
    public static void anotherPatchStopAndGoOn(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        var sites = c.work.course.sites;
        fill(h, 30, 66, biome(h, Biomes.DESERT));
        fill(h, 94, 132, biome(h, Biomes.DESERT));
        sites.biomes = sampler(h);
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), player.getUUID());
        int near = h.absolutePos(new BlockPos(64, 2, LINE)).getX(), far = h.absolutePos(new BlockPos(94, 2, LINE)).getX();
        say(link, c, "веди в пустыню");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(sites.pieces != null && !sites.pieces.isEmpty() && sites.pieces.getFirst().minX() < near, "Not the near patch"))
                .thenExecute(() -> say(link, c, "в другую"))
                .thenWaitUntil(() -> h.assertTrue(sites.pieces != null && !sites.pieces.isEmpty() && sites.pieces.getFirst().minX() > far, "Not the other patch"))
                .thenExecute(() -> say(link, c, "стоп"))
                .thenWaitUntil(() -> h.assertTrue(!c.isWorking() && !sites.active(), "Not stopped"))
                .thenExecute(() -> say(link, c, "продолжай"))
                .thenWaitUntil(() -> h.assertTrue(c.isWorking() && sites.pieces != null && !sites.pieces.isEmpty() && sites.pieces.getFirst().minX() > far, "«Продолжай» not to the other one"))
                .thenExecute(() -> say(link, c, "веди в другую"))
                .thenWaitUntil(() -> h.assertTrue(!c.isWorking() && c.getLastTaskResult().contains("Другой пустыни поблизости нет"), c.getLastTaskResult()))
                .thenExecute(() -> { fill(h, 30, 66, biome(h, Biomes.PLAINS)); fill(h, 94, 132, biome(h, Biomes.PLAINS)); }).thenSucceed();
    }

    /**
     * «Веди в другую» as the first order, a patch underfoot and one a gap wider than the grid's step off: he does not say he is there in the one he stands
     * in, and «стоп» and «продолжай» keep to the other.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1600)
    public static void theFirstAnotherLeavesThePatchUnderfoot(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        var sites = c.work.course.sites;
        fill(h, 30, 48, biome(h, Biomes.DESERT));
        fill(h, 82, 132, biome(h, Biomes.DESERT));
        sites.biomes = sampler(h);
        BlockPos start = h.absolutePos(new BlockPos(40, 2, LINE));
        c.teleportTo(start.getX() + .5, start.getY(), start.getZ() + .5);
        player.teleportTo(start.getX() - 2.5, start.getY(), start.getZ() + .5);
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), player.getUUID());
        int past = h.absolutePos(new BlockPos(82, 2, LINE)).getX();
        boolean[] follows = {false};
        h.onEachTick(() -> { if (follows[0]) player.teleportTo(c.getX() - 3, c.getY(), c.getZ()); });
        say(link, c, "веди в другую пустыню");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(sites.pieces != null && !sites.pieces.isEmpty() && sites.pieces.getFirst().minX() > past, "Not the other patch: " + c.getLastTaskResult()))
                .thenExecuteAfter(5, () -> {
                    h.assertTrue(c.isWorking(), "Come already: " + c.getLastTaskResult());
                    say(link, c, "стоп");
                }).thenWaitUntil(() -> h.assertTrue(!c.isWorking() && !sites.active(), "Not stopped"))
                .thenExecute(() -> say(link, c, "продолжай"))
                .thenWaitUntil(() -> h.assertTrue(c.isWorking() && sites.pieces != null && !sites.pieces.isEmpty() && sites.pieces.getFirst().minX() > past, "«Продолжай»: " + c.getLastTaskResult()))
                .thenExecute(() -> follows[0] = true)
                .thenWaitUntil(() -> h.assertTrue(!c.isWorking() && c.getLastTaskResult().startsWith("Пришли: вот пустыня") && c.getX() > past,
                        c.getLastTaskResult() + " at " + (c.getX() - h.absolutePos(BlockPos.ZERO).getX())))
                .thenExecute(() -> { fill(h, 30, 48, biome(h, Biomes.PLAINS)); fill(h, 82, 132, biome(h, Biomes.PLAINS)); }).thenSucceed();
    }

    /** Stopped on the way well inside the patch led to, far short of the place itself: he is there all the same. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 200)
    public static void stoppedInsideThePatchHeIsThere(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        var sites = c.work.course.sites;
        fill(h, 30, 48, biome(h, Biomes.DESERT));
        fill(h, 82, 132, biome(h, Biomes.DESERT));
        sites.biomes = sampler(h);
        BlockPos start = h.absolutePos(new BlockPos(40, 2, LINE));
        c.teleportTo(start.getX() + .5, start.getY(), start.getZ() + .5);
        player.teleportTo(start.getX() - 2.5, start.getY(), start.getZ() + .5);
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_biome_desert_other", 0).success(), "Not accepted: " + c.getLastTaskResult());
        BlockPos in = h.absolutePos(new BlockPos(95, 2, LINE));
        c.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        sites.pieces = List.of(new BoundingBox(in.getX() + 25, in.getY(), in.getZ(), in.getX() + 25, in.getY(), in.getZ()));
        sites.closed(h.getLevel());
        h.assertTrue(c.getLastTaskResult().startsWith("Пришли: вот пустыня"), c.getLastTaskResult());
        fill(h, 30, 48, biome(h, Biomes.PLAINS));
        fill(h, 82, 132, biome(h, Biomes.PLAINS));
        h.succeed();
    }

    /** The water begins well short of the ocean's biome, as off a shallow coast: he stops before it, dry. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1200)
    public static void theOceanIsNotSwumInto(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        for (int x = 60; x <= 126; x++) for (int z = 1; z <= 126; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
        fill(h, 76, 132, biome(h, Biomes.OCEAN));
        c.work.course.sites.biomes = sampler(h);
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_biome_ocean", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.onEachTick(() -> player.teleportTo(c.getX() - 3, c.getY(), c.getZ()));
        h.startSequence().thenWaitUntil(() -> {
            CompanionActionResult result = CompanionFortressTests.finished(h, c, id);
            double x = c.getX() - h.absolutePos(BlockPos.ZERO).getX();
            h.assertTrue(result.success() && result.message().startsWith("Пришли: вот океан.") && x > 48 && x < 60 && !c.isInWater(), x + " " + result.message());
        }).thenExecute(() -> fill(h, 76, 132, biome(h, Biomes.PLAINS))).thenSucceed();
    }

    /** The ocean: he stops on its shore, dry. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1200)
    public static void theOceanIsItsShore(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        for (int x = 76; x <= 126; x++) for (int z = 1; z <= 126; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
        fill(h, 76, 132, biome(h, Biomes.OCEAN));
        c.work.course.sites.biomes = sampler(h);
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_biome_ocean", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.onEachTick(() -> player.teleportTo(c.getX() - 3, c.getY(), c.getZ()));
        h.startSequence().thenWaitUntil(() -> {
            CompanionActionResult result = CompanionFortressTests.finished(h, c, id);
            double x = c.getX() - h.absolutePos(BlockPos.ZERO).getX();
            h.assertTrue(result.success() && result.message().startsWith("Пришли: вот океан.") && x > 56 && x < 76 && !c.isInWater(), x + " " + result.message());
        }).thenExecute(() -> fill(h, 76, 132, biome(h, Biomes.PLAINS))).thenSucceed();
    }

    /** «В другую» from a shore: the water ahead is of the ocean left out, so he goes on to the shore of the one chosen. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void theOtherOceanIsNotTheShoreHeStartsFrom(GameTestHelper h) {
        CompanionEntity c = CompanionFortressTests.arena(h);
        ServerPlayer player = CompanionFortressTests.owner(h, c);
        for (int x = 22; x <= 126; x++) if (x <= 54 || x >= 94)
            for (int z = 1; z <= 126; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
        fill(h, 22, 54, biome(h, Biomes.OCEAN));
        fill(h, 94, 132, biome(h, Biomes.OCEAN));
        c.work.course.sites.biomes = sampler(h);
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "to_biome_ocean_other", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        int zero = h.absolutePos(BlockPos.ZERO).getX();
        // A patch nearer than the sampling reaches is another one too.
        Holder<Biome> plains = biome(h, Biomes.PLAINS), ocean = biome(h, Biomes.OCEAN);
        CompanionBiomeSearch.At close = (x, z) -> x - zero >= 22 && x - zero < 40 || x - zero >= 56 ? ocean : plains;
        BlockPos shore = c.blockPosition();
        h.assertTrue(!CompanionBiomeSearch.atShore(h.getLevel(), close, CompanionSites.Site.BIOME_OCEAN, shore, shore.offset(32, 0, 0)),
                "The patch before the chosen one taken for it, from " + (shore.getX() - zero));
        h.onEachTick(() -> {
            player.teleportTo(c.getX() - 3, c.getY(), c.getZ());
            h.assertTrue(c.getX() - zero > 54 || c.isWorking() && !c.getLastTaskResult().startsWith("Пришли"),
                    "Done on the first shore, at " + (c.getX() - zero) + ": " + c.getLastTaskResult());
        });
        h.startSequence().thenWaitUntil(() -> {
            CompanionActionResult result = CompanionFortressTests.finished(h, c, id);
            double x = c.getX() - zero;
            h.assertTrue(result.success() && result.message().startsWith("Пришли: вот океан.") && x > 70 && x < 94 && !c.isInWater(), x + " " + result.message());
        }).thenExecute(() -> { fill(h, 22, 54, plains); fill(h, 94, 132, plains); }).thenSucceed();
    }

    private static void say(CompanionParkLink link, CompanionEntity c, String text) {
        String command = CompanionLocalCommands.route(text, "Олег");
        if (CompanionLocalCommands.cancelsPlans(command) || dev.aicompanion.client.CompanionHeadingCommands.leavesTheRound(command, c)) link.cancelAll(false, false, false);
        if (!"companion stop".equals(command)) link.submit(CompanionLocalCommands.actions(command), "gametest-biome-walk", () -> false);
        else CompanionEvents.executeAction(((net.minecraft.server.level.ServerLevel) c.level()).getServer().getPlayerList().getPlayer(c.getOwnerId()), "stop", "", 1);
    }

    private static Holder<Biome> biome(GameTestHelper h, ResourceKey<Biome> key) {
        return h.getLevel().registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(key);
    }

    /** A strip of the arena across its whole width turned into the biome; its edges are fuzzed a few blocks, so it is made wide. */
    private static void fill(GameTestHelper h, int x0, int x1, Holder<Biome> biome) {
        h.assertTrue(FillBiomeCommand.fill(h.getLevel(), h.absolutePos(new BlockPos(x0, 0, 40)), h.absolutePos(new BlockPos(x1, 7, 90)), biome)
                .left().isPresent(), "Could not fill the biome");
    }

    private static CompanionBiomeSearch.At sampler(GameTestHelper h) {
        BlockPos corner = h.absolutePos(new BlockPos(0, 2, 0));
        Holder<Biome> plains = biome(h, Biomes.PLAINS);
        // Plains beyond the arena, no look at the world there: a search for one that is not reads tens of thousands of columns.
        return (x, z) -> Math.abs(x - corner.getX() - 64) > 80 || Math.abs(z - corner.getZ() - 64) > 80 ? plains
                : h.getLevel().getBiome(new BlockPos(x, corner.getY(), z));
    }

    private static CompanionMapSearch.Found read(GameTestHelper h, CompanionSites.Site site, BlockPos from, List<Long> before, boolean again,
            CompanionBiomeSearch.At at) {
        return read(h, new CompanionBiomeSearch(site, site.similar(), from, before, again, at, -64, 320));
    }

    private static CompanionMapSearch.Found read(GameTestHelper h, CompanionBiomeSearch search) {
        for (int tick = 0; tick < 1000; tick++) {
            var result = search.step(h.getLevel());
            if (result != null) return result;
        }
        h.fail("The search never ends");
        return null;
    }
}
