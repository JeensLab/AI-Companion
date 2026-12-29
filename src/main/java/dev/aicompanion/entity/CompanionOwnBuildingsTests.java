package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionWorkCommands;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The watchtower and the walls of the mod's own: how they are said, what their templates hold, and that he builds them out of his bag. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOwnBuildingsTests {
    private static final BlockPos CORNER = new BlockPos(20, 1, 20);

    @GameTest(template = "empty")
    public static void theTowerTheWallAndTheShedAreSaidWithoutTheModel(GameTestHelper h) {
        String[][] orders = {{"построй башню", "башня"}, {"построй сторожевую башню", "башня"}, {"построй небольшую дозорную башню", "башня"},
                {"сделай нам вышку", "башня"}, {"построй стену", "стена"}, {"построй стену 12", "стена 12"}, {"построй стену из 5 блоков", "стена 5"},
                {"построй стенку длиной 16", "стена 16"}, {"построй стену в 2 блока", "стена 2"}, {"построй стену 8 блоков длиной", "стена 8"},
                {"построй небольшой сарай", "сарай"}, {"дострой башню", "resume башня"}, {"дострой стену 12", "resume стена 12"}};
        for (String[] order : orders) {
            var said = CompanionLocalCommands.action(CompanionLocalCommands.route("Олег, " + order[0], "Олег"));
            h.assertTrue("build_house".equals(said.type()) && order[1].equals(said.item()), "«" + order[0] + "» is " + said.type() + " «" + said.item() + "»");
        }
        for (String other : new String[]{"не строй башню", "не надо строить стену", "ты построил башню?", "он построил стену", "построй огромную башню",
                "построй башню из золота", "построй стену 20", "построй стену 1", "построй стену из обсидиана", "построй 2 башни",
                "построй стену и сарай", "построй башню и приходи", "построй большой сарай", "сделай генератор стен"}) {
            var parsed = CompanionWorkCommands.parse("Олег, " + other, "Олег");
            h.assertTrue(parsed == null || !"build_house".equals(parsed.type()), "«" + other + "» was taken: " + parsed);
        }
        var here = h.getLevel().getBiome(h.absolutePos(BlockPos.ZERO));
        h.assertTrue(CompanionVillageBuildings.resolve("стена", here).name().equals("стена 8"), "A wall with no length is not the wall of 8");
        h.assertTrue(CompanionVillageBuildings.resolve("башня", here).name().equals("сторожевая башня"), "The tower is not found by its kind");
        h.assertTrue(CompanionVillageBuildings.find("стена 17") == null && CompanionVillageBuildings.find("стена 1") == null, "A wall out of 2-16");
        for (int length = 2; length <= 16; length++) {
            var read = CompanionTemplates.load(h.getLevel(), CompanionVillageBuildings.find("стена " + length), Rotation.NONE);
            h.assertTrue(read != null && read.sizeX() == length && read.sizeY() == 4 && read.sizeZ() == 1 && read.cells().size() == length * 4
                    && read.cells().stream().allMatch(cell -> cell.state().is(Blocks.COBBLESTONE)), "The wall of " + length + " is wrong: " + read);
            // An ordered length is a row of the catalogue on screen: without one the ghost of the first house opens instead.
            h.assertTrue(CompanionVillageBuildings.menu(false, "стена " + length).contains("стена " + length), "No row for the wall of " + length);
        }
        h.assertTrue(CompanionVillageBuildings.menu(true, null).equals(CompanionVillageBuildings.menu(true)), "The menu changed with nothing asked");
        h.succeed();
    }

    private record Setup(CompanionEntity companion, ServerPlayer player) { }

    private static Setup setup(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK); h.setBlock(new BlockPos(x, 1, z), Blocks.DIRT);
            for (int y = 2; y < 14; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 16, 2, 16);
        var player = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(11, 2, 11));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        oleg.setOwnerId(player.getUUID()); player.getPersistentData().putUUID("aicompanion:canonical_companion", oleg.getUUID());
        CompanionEvents.getOwnedCompanion(player); oleg.setSearchRadius(16);
        oleg.setItem(oleg.getContainerSize() - 1, new ItemStack(Items.IRON_SHOVEL));
        oleg.setItem(oleg.getContainerSize() - 2, new ItemStack(Items.IRON_PICKAXE));
        return new Setup(oleg, player);
    }

    private static void stock(CompanionEntity oleg) {
        ItemStack[] stacks = {new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.OAK_PLANKS, 40),
                new ItemStack(Items.OAK_DOOR), new ItemStack(Items.LADDER, 5), new ItemStack(Items.TORCH, 2), new ItemStack(Items.DIRT, 64)};
        for (int i = 0; i < stacks.length; i++) oleg.setItem(i, stacks[i]);
    }

    /** Every block of the template stands where it was ordered; with a stop half way, «дострой» finishes the same one. */
    private static void builds(GameTestHelper h, String name, boolean stop) {
        Setup s = setup(h);
        stock(s.companion);
        var level = h.getLevel();
        var site = new CompanionBuildPlacement.Site(name, h.absolutePos(CORNER), 0);
        var read = CompanionTemplates.load(level, CompanionVillageBuildings.find(name), Rotation.NONE);
        s.companion.work.buildPlans.confirm(site);
        var order = s.companion.startWork("build_house", site.item(), 1);
        h.assertTrue(order.success(), "Order rejected: " + order.message());
        boolean[] resumed = {!stop};
        h.onEachTick(() -> {
            if (resumed[0] || s.companion.work.templateHouse.placed.cardinality() < read.cells().size() / 2) return;
            resumed[0] = true;
            s.companion.stopGathering();
            var again = s.companion.startWork("build_house", "resume " + name, 1);
            h.assertTrue(again.success(), "«Дострой» refused: " + again.message());
        });
        h.succeedWhen(() -> {
            h.assertTrue(resumed[0] && !s.companion.isWorking(), "Still at it: " + s.companion.getLastTaskResult());
            for (var cell : read.cells()) {
                var actual = level.getBlockState(site.corner().offset(cell.rel()));
                h.assertTrue(actual.is(cell.state().getBlock()), name + " " + cell.rel() + " expected " + cell.state().getBlock() + " got " + actual + ": " + s.companion.getLastTaskResult());
            }
            h.assertTrue(!s.companion.work.templateHouse.scaffold.hasBlocks(), "Scaffolding left");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 12000)
    public static void heBuildsTheWatchtowerWithItsLadderBattlementsAndTorches(GameTestHelper h) { builds(h, "сторожевая башня", false); }

    @GameTest(template = "tall_tree", timeoutTicks = 6000)
    public static void aWallOfTwelveIsStoppedAndFinished(GameTestHelper h) { builds(h, "стена 12", true); }

    /** No bridge of blocks over water: the site check refuses fluid, for the wall as for any building. */
    @GameTest(template = "tall_tree")
    public static void aWallIsRefusedOverWater(GameTestHelper h) {
        Setup s = setup(h);
        h.setBlock(CORNER.offset(3, 0, 0), Blocks.WATER);
        CompanionBuildPlacement.clientReady(s.player);
        var setup = CompanionBuildPlacement.settle(s.player, "стена 12", 0, h.absolutePos(CORNER));
        h.assertTrue(setup.why() != null && setup.why().contains("вода"), "A wall over water was accepted: " + setup.why());
        h.succeed();
    }
}
