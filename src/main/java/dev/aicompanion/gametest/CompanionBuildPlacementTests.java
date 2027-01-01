package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionBuildPlacement;
import dev.aicompanion.entity.CompanionBuildPlans;
import dev.aicompanion.entity.CompanionBuildStand;
import dev.aicompanion.entity.CompanionBuildSummary;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The player sets a village building down before the companion builds it: nothing is placed or gathered until the placement is
 * confirmed, the server trusts nothing of what comes with the confirmation, and the building stands at the confirmed corner turned
 * the way the game's own placement of the template turns it. The ghost and the keys are client code: their pure placement state is checked in CompanionPlacementStateTests.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBuildPlacementTests {
    private static final String NAME = "пустынный дом", OTHER_NAME = "бревенчатый дом";
    private static final ResourceLocation TEMPLATE = ResourceLocation.withDefaultNamespace("village/desert/houses/desert_small_house_4");
    private static final int GROUND = 1;
    /** Where the building is set down in the arena (relative), clear of the reference at (1, 1, 1), the companion and the player. */
    private static final BlockPos CORNER = new BlockPos(18, GROUND, 14);

    private record Setup(CompanionEntity companion, ServerPlayer player) { }

    @GameTest(template = "tall_tree", timeoutTicks = 6000)
    public static void aConfirmedPlacementBuildsTheTemplateRotatedExactlyThere(GameTestHelper helper) {
        Setup s = setup(helper);
        Rotation turn = Rotation.CLOCKWISE_90;
        Map<Item, Integer> bag = placeReference(helper, turn);
        fill(s.companion, bag);
        clearSite(helper);
        BlockPos corner = helper.absolutePos(CORNER);
        List<BlockState> before = snapshot(helper);
        String bagBefore = s.companion.getStoredItemsSummary();
        helper.assertTrue(s.companion.startWork("build_house", NAME, 1).success(), "Order rejected");
        boolean[] confirmed = {false};
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(NAME.equals(CompanionBuildPlacement.pendingName(s.player)), "The order does not wait for a placement");
            helper.assertTrue(snapshot(helper).equals(before) && bagBefore.equals(s.companion.getStoredItemsSummary()), "Something was placed or taken before the confirmation");
            helper.assertTrue(!saved(s.companion).getCompound("TemplateBuild").contains("Base"), "A site was fixed before the confirmation");
            String refused = CompanionBuildPlacement.confirm(s.player, NAME, turn.ordinal(), corner);
            helper.assertTrue(refused == null, "Confirmation refused: " + refused);
            confirmed[0] = true;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(confirmed[0], "Not confirmed yet");
            helper.assertTrue(!s.companion.isGatheringTask(), s.companion.getLastTaskResult());
            helper.assertTrue(s.companion.didLastTaskSucceed(), s.companion.getLastTaskResult());
            helper.assertTrue(BlockPos.of(saved(s.companion).getCompound("TemplateBuild").getLong("Base")).equals(corner), "Built elsewhere than the confirmed corner");
            assertLooksLikeReference(helper, corner);
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 6000, batch = "cottage_missing_panes")
    public static void cottageSetsItsDoorBeforeWaitingForThreeMissingPanes(GameTestHelper h) {
        Setup s = setup(h);
        clearSite(h);
        var site = new CompanionBuildPlacement.Site("компактный дом", h.absolutePos(CORNER), 0);
        h.assertTrue(CompanionBuildPlacement.settle(s.player, site.name(), site.rotation(), site.corner()).why() == null, "Site refused");
        var summary = CompanionBuildPlacement.summary(s.player, site.name());
        var kit = new LinkedHashMap<Item, Integer>();
        for (var row : summary.rows()) kit.put(row.item(), row.need());
        h.assertTrue(kit.remove(Items.GLASS_PANE) == 3 && kit.get(Items.OAK_DOOR) == 1, "Unexpected cottage materials");
        fill(s.companion, kit);
        h.assertTrue(s.companion.startWork("build_house", site.item(), 1).success(), "Build rejected");
        boolean[] supplied = {false};
        h.onEachTick(() -> {
            if (supplied[0] || s.companion.hasActiveWorkOrder()) return;
            var boards = CompanionBuildPlans.read(s.player, Set.of(site));
            h.assertTrue(boards.size() == 1, "Unfinished build is gone");
            var rows = boards.getFirst().rows();
            h.assertTrue(rows.size() == 1 && rows.getFirst().item() == Items.GLASS_PANE && rows.getFirst().need() == 3,
                    "Expected only the three panes to remain: " + rows);
            var preview = CompanionBuildPlacement.preview(h.getLevel(), site.name(), 0);
            for (var cell : preview.blocks()) {
                var actual = h.getLevel().getBlockState(site.corner().offset(cell.rel()));
                h.assertTrue(cell.state().is(Blocks.GLASS_PANE) ? actual.isAir() : actual.is(cell.state().getBlock()),
                        "Wrong partial build at " + cell.rel() + ": " + actual);
            }
            h.assertTrue(!s.companion.didLastTaskSucceed(), "Incomplete house reported as finished");
            var chest = open(h, s, site);
            chest.setItem(0, new ItemStack(Items.GLASS_PANE, 3));
            s.player.closeContainer();
            h.assertTrue(s.companion.startWork("build_house", site.item(), 1).success(), "Resume rejected");
            supplied[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(supplied[0] && !s.companion.hasActiveWorkOrder(), "Waiting for the panes");
            h.assertTrue(s.companion.didLastTaskSucceed(), s.companion.getLastTaskResult());
            h.assertTrue(CompanionBuildPlans.read(s.player, Set.of(site)).isEmpty(), "Finished site still present");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void cancellingThePlacementLeavesWorldAndBagUntouched(GameTestHelper helper) {
        Setup s = setup(helper);
        clearSite(helper);
        List<BlockState> before = snapshot(helper);
        String bagBefore = s.companion.getStoredItemsSummary();
        helper.assertTrue(s.companion.startWork("build_house", NAME, 1).success(), "Order rejected");
        // With an empty bag he would set out to gather at once: instead the player is told the building and its size in one short line, and the window shows what it takes.
        var size = CompanionBuildPlacement.preview(helper.getLevel(), NAME, 0);
        helper.runAfterDelay(10, () -> {
            String told = s.companion.getLastTaskResult();
            helper.assertTrue(told.equals(CompanionBuildPlacement.summary(s.player, NAME).line()) && told.startsWith("Пустынный дом, " + size.sizeX() + " на " + size.sizeZ() + ". "), "The order was not told in the one short line: " + told);
            helper.assertTrue(!told.contains("×") && !told.contains("Сам добуду") && !told.contains("Принести придётся") && !told.contains("подтверд") && !told.contains("Enter"), "The line still carries the list or the key hints: " + told);
        });
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(NAME.equals(CompanionBuildPlacement.pendingName(s.player)), "The order does not wait for a placement");
            CompanionBuildPlacement.cancel(s.player);
            helper.assertTrue(CompanionBuildPlacement.pendingName(s.player) == null && !s.companion.isGatheringTask(), "The order outlived the cancel: " + s.companion.getLastTaskResult());
            helper.assertTrue(CompanionBuildPlacement.confirm(s.player, NAME, 0, helper.absolutePos(CORNER)) != null, "A confirmation of a dropped order was accepted");
            helper.runAfterDelay(80, () -> {
                helper.assertTrue(snapshot(helper).equals(before), "The world changed");
                helper.assertTrue(bagBefore.equals(s.companion.getStoredItemsSummary()), "The bag changed: " + s.companion.getStoredItemsSummary());
                helper.assertTrue(!saved(s.companion).getCompound("TemplateBuild").contains("Base"), "A site was fixed");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void whatTheServerCannotTrustInAConfirmationIsRefusedAndNothingIsBuilt(GameTestHelper helper) {
        Setup s = setup(helper);
        fill(s.companion, placeReference(helper, Rotation.NONE));
        clearSite(helper);
        BlockPos corner = helper.absolutePos(CORNER);
        String bagBefore = s.companion.getStoredItemsSummary();
        helper.assertTrue(s.companion.startWork("build_house", NAME, 1).success(), "Order rejected");
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(NAME.equals(CompanionBuildPlacement.pendingName(s.player)), "The order does not wait for a placement");
            ServerPlayer stranger = helper.makeMockServerPlayerInLevel();
            helper.assertTrue(CompanionBuildPlacement.confirm(stranger, NAME, 0, corner) != null, "A player who owns no companion placed the building");
            for (String name : new String[]{OTHER_NAME, "замок дракона", "", null})
                helper.assertTrue(CompanionBuildPlacement.confirm(s.player, name, 0, corner) != null, "Building «" + name + "» was accepted for a pending «" + NAME + "»");
            for (int turn : new int[]{4, -1, 1000})
                helper.assertTrue(CompanionBuildPlacement.confirm(s.player, NAME, turn, corner) != null, "Rotation " + turn + " was accepted");
            BlockPos beside = s.player.blockPosition();
            for (BlockPos far : new BlockPos[]{beside.offset(CompanionBuildPlacement.MAX_DISTANCE + 1, 0, 0), beside.offset(0, 0, -CompanionBuildPlacement.MAX_DISTANCE - 1), beside.offset(300, 0, 300)})
                helper.assertTrue(CompanionBuildPlacement.confirm(s.player, NAME, 0, far) != null, "A position " + far.toShortString() + " out of reach was accepted");
            // A chest of the player in the footprint: not his to break, so the site is refused with the reason, and the ghost stays.
            BlockPos chest = corner.offset(1, 1, 1);
            helper.getLevel().setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
            List<BlockState> withChest = snapshot(helper);
            String why = CompanionBuildPlacement.confirm(s.player, NAME, 0, corner);
            helper.assertTrue(why != null && why.contains("Мешает") && why.contains(chest.toShortString()), "The chest was not named: " + why);
            helper.assertTrue(NAME.equals(CompanionBuildPlacement.pendingName(s.player)), "The refusal ended the order");
            helper.assertTrue(snapshot(helper).equals(withChest) && bagBefore.equals(s.companion.getStoredItemsSummary()), "A refused confirmation changed the world or the bag");
            helper.assertTrue(!saved(s.companion).getCompound("TemplateBuild").contains("Base"), "A refused confirmation fixed a site");
            // Moved to a free place (turned), it is accepted, and the turn is saved with the build.
            helper.getLevel().setBlock(chest, Blocks.AIR.defaultBlockState(), 3);
            helper.assertTrue(CompanionBuildPlacement.confirm(s.player, NAME, 2, corner) == null, "The place that was free was refused");
            CompoundTag build = saved(s.companion).getCompound("TemplateBuild");
            helper.assertTrue(BlockPos.of(build.getLong("Base")).equals(corner) && build.getInt("Rotation") == 2, "Corner or turn not saved");
            helper.assertTrue(CompanionBuildPlacement.pendingName(s.player) == null, "Still waiting after the confirmation");
            helper.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void resumeNeverAsksForAPlacementAgain(GameTestHelper helper) {
        Setup s = setup(helper);
        clearSite(helper);
        BlockPos corner = helper.absolutePos(CORNER);
        helper.assertTrue(s.companion.startWork("build_house", NAME, 1).success(), "Order rejected");
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(CompanionBuildPlacement.confirm(s.player, NAME, 1, corner) == null, "Confirmation refused");
            s.companion.stopGathering();
            helper.runAfterDelay(30, () -> {
                helper.assertTrue(s.companion.startWork("build_house", "resume", 1).success(), "Resume rejected");
                helper.assertTrue(CompanionBuildPlacement.pendingName(s.player) == null, "Resume asked for a placement");
                CompoundTag build = saved(s.companion).getCompound("TemplateBuild");
                helper.assertTrue(BlockPos.of(build.getLong("Base")).equals(corner) && build.getInt("Rotation") == 1, "Resume left the confirmed place");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 3200)
    public static void aPlacementNobodyConfirmsEndsAfterTheTimeout(GameTestHelper helper) {
        Setup s = setup(helper);
        clearSite(helper);
        helper.assertTrue(s.companion.startWork("build_house", NAME, 1).success(), "Order rejected");
        helper.runAfterDelay(CompanionBuildPlacement.TIMEOUT_TICKS - 100, () ->
                helper.assertTrue(NAME.equals(CompanionBuildPlacement.pendingName(s.player)), "The placement ended before the timeout"));
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > CompanionBuildPlacement.TIMEOUT_TICKS, "Not yet");
            helper.assertTrue(CompanionBuildPlacement.pendingName(s.player) == null && !s.companion.isGatheringTask(), "Still waiting: " + s.companion.getLastTaskResult());
            helper.assertTrue(!s.companion.didLastTaskSucceed() && s.companion.getLastTaskResult().contains("не выбрано"), s.companion.getLastTaskResult());
        });
    }

    @GameTest(template = "tall_tree")
    public static void rotatedBlocksAreThoseOfTheGamesOwnPlacementForAllFourTurns(GameTestHelper helper) {
        for (String name : new String[]{NAME, "деревенский дом"}) {
            var template = helper.getLevel().getServer().getStructureManager().get(ResourceLocation.withDefaultNamespace(
                    name.equals(NAME) ? "village/desert/houses/desert_small_house_4" : "village/plains/houses/plains_small_house_1")).orElseThrow();
            for (Rotation turn : Rotation.values()) {
                for (BlockPos rel : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(12, 12, 12))) helper.setBlock(rel, Blocks.AIR);
                var settings = new StructurePlaceSettings().setIgnoreEntities(true).setRotation(turn);
                BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
                var box = template.getBoundingBox(settings, at);
                // The game turns about the origin; the corner of the footprint is set to where the unturned one stands.
                BlockPos origin = new BlockPos(2 * at.getX() - box.minX(), at.getY(), 2 * at.getZ() - box.minZ());
                template.placeInWorld(helper.getLevel(), origin, origin, settings, RandomSource.create(1), 2);
                var preview = CompanionBuildPlacement.preview(helper.getLevel(), name, turn.ordinal());
                helper.assertTrue(preview != null, "No preview of «" + name + "»");
                helper.assertTrue(preview.sizeX() == box.getXSpan() && preview.sizeZ() == box.getZSpan() && preview.sizeY() == box.getYSpan(), "Size of «" + name + "» turned " + turn + ": " + preview.sizeX() + "×" + preview.sizeZ());
                Map<BlockPos, BlockState> wanted = new LinkedHashMap<>();
                for (BlockPos pos : BlockPos.betweenClosed(at, at.offset(box.getXSpan() - 1, box.getYSpan() - 1, box.getZSpan() - 1))) {
                    BlockState state = helper.getLevel().getBlockState(pos);
                    if (!state.isAir() && !state.is(Blocks.JIGSAW) && !state.is(Blocks.STRUCTURE_VOID)) wanted.put(pos.subtract(at), state);
                }
                helper.assertTrue(wanted.size() == preview.blocks().size(), "«" + name + "» turned " + turn + ": " + preview.blocks().size() + " blocks, the game places " + wanted.size());
                for (var block : preview.blocks()) {
                    BlockState want = wanted.get(block.rel());
                    helper.assertTrue(want != null && want.is(block.state().getBlock()), "«" + name + "» turned " + turn + ": nothing like " + block.state().getBlock() + " at " + block.rel() + " in the game's placement");
                    for (var property : want.getProperties())
                        if (Set.of("facing", "axis", "half", "part", "hinge").contains(property.getName()))
                            helper.assertTrue(block.state().getValue(property).equals(want.getValue(property)), "«" + name + "» turned " + turn + ": " + property.getName() + " of " + want.getBlock() + " at " + block.rel());
                }
            }
        }
        helper.succeed();
    }

    /** Leaves a player set down and a wall of logs with planks on it are not his to break (a tree and its crown are): the site is refused, with the cell named. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aPlayersHedgeAndLogWallAreNotBrokenButATreeIs(GameTestHelper helper) {
        Setup s = setup(helper);
        clearSite(helper);
        BlockPos corner = helper.absolutePos(CORNER);
        helper.assertTrue(s.companion.startWork("build_house", NAME, 1).success(), "Order rejected");
        helper.runAfterDelay(20, () -> {
            var level = helper.getLevel();
            BlockPos hedge = corner.offset(1, 2, 1);
            level.setBlock(hedge, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), 3);
            String why = CompanionBuildPlacement.confirm(s.player, NAME, 0, corner);
            helper.assertTrue(why != null && why.contains("Мешает") && why.contains(hedge.toShortString()), "A hedge a player set down was not named: " + why);
            helper.assertTrue(level.getBlockState(hedge).is(Blocks.OAK_LEAVES), "The hedge was touched");
            level.setBlock(hedge, Blocks.AIR.defaultBlockState(), 3);
            for (int x = 1; x <= 3; x++) level.setBlock(corner.offset(x, 2, 1), Blocks.OAK_LOG.defaultBlockState(), 3);
            level.setBlock(corner.offset(2, 3, 1), Blocks.OAK_PLANKS.defaultBlockState(), 3);
            why = CompanionBuildPlacement.confirm(s.player, NAME, 0, corner);
            helper.assertTrue(why != null && why.contains("Мешает") && why.contains(corner.offset(1, 2, 1).toShortString()), "A log wall was not named: " + why);
            // The same logs with a living crown and no planks are a tree.
            level.setBlock(corner.offset(2, 3, 1), Blocks.AIR.defaultBlockState(), 3);
            for (int x = 1; x <= 3; x++) level.setBlock(corner.offset(x, 3, 1), Blocks.OAK_LEAVES.defaultBlockState(), 3);
            helper.assertTrue(CompanionBuildPlacement.confirm(s.player, NAME, 0, corner) == null, "A tree with its crown was refused");
            helper.succeed();
        });
    }

    /** A decoration in the footprint refuses the site (nothing is dropped or pushed); a mob, a pet beside the player or the player himself does not: the block waits for it. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aDecorationInTheFootprintRefusesTheSiteButAnAnimalOrAPlayerDoesNot(GameTestHelper helper) {
        Setup s = setup(helper);
        clearSite(helper);
        BlockPos corner = helper.absolutePos(CORNER);
        helper.assertTrue(s.companion.startWork("build_house", NAME, 1).success(), "Order rejected");
        helper.runAfterDelay(20, () -> {
            var stand = helper.spawn(net.minecraft.world.entity.EntityType.ARMOR_STAND, CORNER.offset(2, 1, 2));
            String why = CompanionBuildPlacement.confirm(s.player, NAME, 0, corner);
            helper.assertTrue(why != null && why.contains(stand.blockPosition().toShortString()), "An armor stand in the footprint did not refuse the site: " + why);
            stand.discard();
            // Animals in the box and a wolf sitting in the margin beside it: the build-time rule about occupied cells covers them.
            helper.spawn(net.minecraft.world.entity.EntityType.PIG, CORNER.offset(2, 1, 2));
            var wolf = helper.spawn(net.minecraft.world.entity.EntityType.WOLF, CORNER.offset(-1, 1, 2));
            wolf.setInSittingPose(true);
            s.player.teleportTo(corner.getX() + 2.5, corner.getY() + 1, corner.getZ() + 2.5);
            why = CompanionBuildPlacement.confirm(s.player, NAME, 0, corner);
            helper.assertTrue(why == null, "An animal or the player refused the site: " + why);
            helper.succeed();
        });
    }

    /**
     * The player hovers in a cell of the building (his body covers two cells): no block is put into it while he is there, the building
     * goes on with every other block, and only when nothing else is left it waits and says so (the work does not stop for it). Once he
     * steps aside the block is set down and the building is finished.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 6000)
    public static void aBlockIsNotPutIntoAPlayerItWaitsUntilHeStepsAside(GameTestHelper helper) {
        Setup s = setup(helper);
        Map<Item, Integer> bag = placeReference(helper, Rotation.NONE);
        fill(s.companion, bag);
        clearSite(helper);
        BlockPos corner = helper.absolutePos(CORNER);
        // The highest cell of the building that is no door, no bed and no wall torch: the last one of its blocks, the door excepted.
        BlockPos top = null;
        for (BlockPos rel : BlockPos.betweenClosed(new BlockPos(1, 1, 1), new BlockPos(8, 8, 8))) {
            BlockState state = helper.getBlockState(rel);
            if (state.isAir() || state.getBlock() instanceof DoorBlock || state.getBlock() instanceof BedBlock || state.is(Blocks.WALL_TORCH) || state.is(Blocks.JIGSAW)) continue;
            if (top == null || rel.getY() > top.getY()) top = rel.immutable();
        }
        BlockPos cell = corner.offset(helper.absolutePos(top).subtract(helper.absolutePos(new BlockPos(1, 1, 1))));
        int[] stage = {0};
        long[] since = {0};
        helper.assertTrue(s.companion.startWork("build_house", NAME, 1).success(), "Order rejected");
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(CompanionBuildPlacement.settle(s.player, NAME, 0, corner).why() == null, "Confirmation refused");
            s.player.setNoGravity(true);
            s.player.teleportTo(cell.getX() + .5, cell.getY(), cell.getZ() + .5);
        });
        helper.onEachTick(() -> {
            CompoundTag build = saved(s.companion).getCompound("TemplateBuild");
            int placed = java.util.BitSet.valueOf(build.getLongArray("Placed")).cardinality();
            if (helper.getTick() > 25 && stage[0] < 2)
                helper.assertTrue(helper.getLevel().getBlockState(cell).isAir() && helper.getLevel().getBlockState(cell.above()).isAir(), "A block was put into the player at " + cell.toShortString());
            // He only waits when nothing else is left: the cells of the player's body and the door.
            if (stage[0] == 0 && s.companion.getLastTaskResult().startsWith("Жду, пока освободится")) {
                var site = new CompanionBuildPlacement.Site(NAME, corner, 0);
                helper.assertTrue(site.equals(CompanionBuildPlacement.activeSite(s.player)), "Wrong site for the overlay");
                String before = s.companion.getStoredItemsSummary();
                var remaining = CompanionBuildPlacement.remaining(s.player, site);
                int need = remaining.stream().mapToInt(CompanionBuildSummary.Row::need).sum();
                helper.assertTrue(need > 0 && need == build.getInt("Total") - placed, "The card counted placed blocks");
                var next = new CompanionBuildPlacement.Site(NAME, corner.east(12), 0);
                helper.assertTrue(CompanionBuildPlacement.remaining(s.player, next).stream()
                        .mapToInt(CompanionBuildSummary.Row::need).sum() > need, "Progress leaked into another copy of the house");
                var boards = CompanionBuildPlans.read(s.player, Set.of(site));
                helper.assertTrue(boards.size() == 1 && boards.getFirst().active() && boards.getFirst().rows().equals(remaining),
                        "The world sign lost the current building or its actual remaining materials");
                helper.assertTrue(before.equals(s.companion.getStoredItemsSummary()), "Checking the card changed the bag");
                helper.assertTrue(placed >= build.getInt("Total") - 3, "He waits with " + (build.getInt("Total") - placed) + " blocks left: " + s.companion.getLastTaskResult());
                stage[0] = 1; since[0] = helper.getTick();
            }
            if (stage[0] == 1) {
                if (helper.getTick() - since[0] >= 2400) {
                    helper.assertTrue(s.companion.hasActiveWorkOrder(), "The work ended instead of waiting: " + s.companion.getLastTaskResult());
                    s.player.setNoGravity(false);
                    s.player.teleportTo(corner.getX() - 6, corner.getY() + 1, corner.getZ() - 6);
                    stage[0] = 2;
                }
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stage[0] == 2, "The player has not stepped aside yet");
            helper.assertTrue(!s.companion.isGatheringTask(), s.companion.getLastTaskResult());
            helper.assertTrue(s.companion.didLastTaskSucceed(), s.companion.getLastTaskResult());
            assertLooksLikeReference(helper, corner);
            helper.assertTrue(CompanionBuildPlans.read(s.player, Set.of()).isEmpty(), "Completed sign was not removed");
        });
    }

    // ---- helpers

    @GameTest(template = "tall_tree", timeoutTicks = 6000)
    public static void playerCanReplaceAGhostBlockWhileOlegBuilds(GameTestHelper h) {
        Setup s = setup(h);
        Rotation turn = Rotation.CLOCKWISE_90;
        var bag = placeReference(h, turn);
        fill(s.companion, bag);
        clearSite(h);
        var site = new CompanionBuildPlacement.Site(NAME, h.absolutePos(CORNER), turn.ordinal());
        var roof = CompanionBuildPlacement.preview(h.getLevel(), NAME, site.rotation()).blocks().stream()
                .filter(b -> b.state().isCollisionShapeFullBlock(h.getLevel(), site.corner().offset(b.rel())))
                .max(java.util.Comparator.comparingInt(b -> b.rel().getY())).orElseThrow();
        Item required = roof.state().getBlock().asItem();
        BlockPos pos = site.corner().offset(roof.rel());
        h.assertTrue(CompanionBuildPlacement.settle(s.player, NAME, site.rotation(), site.corner()).why() == null, "Site rejected");
        h.assertTrue(s.companion.startWork("build_house", site.item(), 1).success(), "Order rejected");
        boolean[] changed = {false};
        h.onEachTick(() -> {
            if (changed[0] || java.util.BitSet.valueOf(saved(s.companion).getCompound("TemplateBuild").getLongArray("Placed")).isEmpty()) return;
            int before = needed(s, site, required);
            put(h, s, pos, Blocks.DARK_OAK_PLANKS);
            h.assertTrue(needed(s, site, required) == before - 1, "Player replacement still requested on the board");
            changed[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(changed[0] && !s.companion.isGatheringTask(), s.companion.getLastTaskResult());
            h.assertTrue(s.companion.didLastTaskSucceed(), s.companion.getLastTaskResult());
            h.assertTrue(h.getLevel().getBlockState(pos).is(Blocks.DARK_OAK_PLANKS), "Replacement was removed");
            h.assertTrue(s.companion.countItem(required) == 1, "Paid for the skipped block");
            h.assertTrue(CompanionBuildPlans.read(s.player, Set.of()).isEmpty(), "Finished sign left behind");
        });
    }

    @GameTest(template = "tall_tree")
    public static void playerChangesStayWithTheConfirmedSiteUntilRemoved(GameTestHelper h) {
        Setup s = setup(h);
        clearSite(h);
        var site = new CompanionBuildPlacement.Site(NAME, h.absolutePos(CORNER), 0);
        var second = new CompanionBuildPlacement.Site(NAME, h.absolutePos(new BlockPos(4, GROUND, 4)), 1);
        for (var one : List.of(site, second)) {
            var result = CompanionBuildPlacement.settle(s.player, NAME, one.rotation(), one.corner());
            h.assertTrue(result.why() == null, "Site refused: " + result.why());
        }
        var door = CompanionBuildPlacement.preview(h.getLevel(), NAME, 0).blocks().stream()
                .filter(b -> b.state().getBlock() instanceof DoorBlock && !isSecondHalf(b.state())).findFirst().orElseThrow();
        Item item = door.state().getBlock().asItem();
        BlockPos pos = site.corner().offset(door.rel()).above();
        int count = needed(s, site, item);
        h.assertTrue(count > 0, "Missing door");
        put(h, s, pos, Blocks.DIRT);
        h.assertTrue(needed(s, site, item) == count - 1 && needed(s, second, item) == count, "Replaced door counted on the wrong plan");
        var hidden = CompanionBuildPlans.read(s.player, Set.of()).getFirst().hidden();
        h.assertTrue(hidden.equals(Set.of(door.rel(), door.rel().above())), "A ghost half-door remains");
        var mask = new java.util.HashSet<BlockPos>();
        var preview = CompanionBuildPlacement.preview(h.getLevel(), NAME, 0);
        preview.refreshHidden(h.getLevel(), site.corner(), hidden, mask);
        h.assertTrue(mask.containsAll(hidden), "Only the occupied half of the replacement was hidden");
        s.companion.readAdditionalSaveData(saved(s.companion));
        h.assertTrue(needed(s, site, item) == count - 1, "Queued edit lost across save");
        h.assertTrue(s.companion.startWork("build_house", site.item(), 1).success()
                && site.equals(CompanionBuildPlacement.activeSite(s.player)), "A queued replacement prevented starting the build");
        h.assertTrue(CompanionBuildPlans.pause(s.player, site), "Could not pause the edited site");
        h.getLevel().removeBlock(pos, false);
        h.assertTrue(needed(s, site, item) == count && CompanionBuildPlans.read(s.player, Set.of()).getFirst().hidden().isEmpty(),
                "Removed replacement still counted");
        preview.refreshHidden(h.getLevel(), site.corner(), Set.of(), mask);
        h.assertTrue(java.util.Collections.disjoint(hidden, mask), "Door did not return after removal");
        put(h, s, pos, Blocks.DARK_OAK_PLANKS);
        h.assertTrue(needed(s, site, item) == count - 1, "No update while paused");
        CompanionBuildPlans.acceptPlayerBlocks(s.companion, false);
        h.assertTrue(needed(s, site, item) == count, "Disabled replacements still counted");
        CompanionBuildPlans.acceptPlayerBlocks(s.companion, true);
        h.assertTrue(needed(s, site, item) == count - 1, "Re-enabling discarded the edit");
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void theRotatedGhostFollowsRealStairsAndKeepsTheFullPlan(GameTestHelper h) {
        clearSite(h);
        var corner = h.absolutePos(CORNER);
        var preview = CompanionBuildPlacement.preview(h.getLevel(), OTHER_NAME, 1);
        var roof = preview.blocks().stream().filter(b -> b.rel().getY() > 2 && b.state().is(Blocks.OAK_STAIRS))
                .findFirst().orElseThrow();
        var pos = corner.offset(roof.rel());
        var hidden = new java.util.HashSet<BlockPos>();
        preview.refreshHidden(h.getLevel(), corner, Set.of(), hidden);
        var before = Set.copyOf(hidden);
        h.assertTrue(!hidden.contains(roof.rel()), "Empty roof hidden");
        h.getLevel().setBlock(pos, roof.state(), 3);
        h.assertTrue(preview.refreshHidden(h.getLevel(), corner, Set.of(), hidden) && hidden.contains(roof.rel()), "Overlapping stair");
        h.getLevel().setBlock(pos, Blocks.SPRUCE_STAIRS.defaultBlockState(), 3);
        h.assertTrue(!preview.refreshHidden(h.getLevel(), corner, Set.of(), hidden), "Wood substitution exposed the ghost");
        h.getLevel().removeBlock(pos, false);
        h.assertTrue(preview.refreshHidden(h.getLevel(), corner, Set.of(), hidden) && hidden.equals(before), "Missing roof did not return");
        h.assertTrue(preview.blocks().contains(roof), "Visibility changed the building plan");
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void strictBlueprintDoesNotAcceptThePlayersDifferentBlock(GameTestHelper h) {
        Setup s = setup(h);
        clearSite(h);
        var site = new CompanionBuildPlacement.Site(NAME, h.absolutePos(CORNER), 0);
        CompanionBuildPlans.acceptPlayerBlocks(s.companion, false);
        h.assertTrue(CompanionBuildPlacement.settle(s.player, NAME, 0, site.corner()).why() == null, "Site rejected");
        var wall = CompanionBuildPlacement.preview(h.getLevel(), NAME, 0).blocks().stream()
                .filter(b -> b.rel().getY() == 1 && b.state().isCollisionShapeFullBlock(h.getLevel(), site.corner().offset(b.rel()))).findFirst().orElseThrow();
        BlockPos pos = site.corner().offset(wall.rel());
        Item item = wall.state().getBlock().asItem();
        int count = needed(s, site, item);
        put(h, s, pos, Blocks.DARK_OAK_PLANKS);
        h.assertTrue(needed(s, site, item) == count, "Strict mode credited the replacement");
        s.companion.startWork("build_house", site.item(), 1);
        h.assertTrue(CompanionBuildPlacement.activeSite(s.player) == null && NAME.equals(CompanionBuildPlacement.pendingName(s.player)),
                "Strict mode built over the player's wall");
        h.assertTrue(h.getLevel().getBlockState(pos).is(Blocks.DARK_OAK_PLANKS), "Strict mode broke the player's block");
        h.succeed();
    }

    private static Vec3 chestAt(GameTestHelper h, CompanionBuildPlacement.Site site) {
        var model = CompanionBuildPlacement.preview(h.getLevel(), site.name(), site.rotation());
        var stand = CompanionBuildStand.at(model, site, h.getLevel());
        return CompanionBuildStand.chest(stand.base(), stand.facing()).getCenter();
    }

    private static Container open(GameTestHelper h, Setup s, CompanionBuildPlacement.Site site) {
        Vec3 pos = chestAt(h, site);
        s.player.teleportTo(pos.x, pos.y, pos.z);
        h.assertTrue(CompanionBuildPlans.openChest(s.player, site), "Site chest would not open");
        return ((ChestMenu) s.player.containerMenu).getContainer();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 6000)
    public static void aLiveBuildResumesOnceAtItsTurnedSiteWithTheRemainingKit(GameTestHelper h) {
        Setup s = setup(h);
        var c = s.companion;
        fill(c, placeReference(h, Rotation.CLOCKWISE_90));
        clearSite(h);
        var site = new CompanionBuildPlacement.Site(NAME, h.absolutePos(CORNER), 1);
        h.assertTrue(CompanionBuildPlacement.settle(s.player, NAME, 1, site.corner()).order(), "Site refused");
        h.assertTrue(c.startWork("build_house", site.item(), 1).success(), "Build refused");
        boolean[] rejoined = {false};
        h.onEachTick(() -> {
            if (!rejoined[0]) {
                var data = saved(c);
                var placed = java.util.BitSet.valueOf(data.getCompound("TemplateBuild").getLongArray("Placed"));
                if (placed.cardinality() < 8) return;
                c.readAdditionalSaveData(data);
                // Exit again before the client has had time to sync the building settings.
                c.readAdditionalSaveData(saved(c));
                var next = CompanionBuildPlans.takeInterrupted(c);
                h.assertTrue(site.item().equals(next) && CompanionBuildPlans.takeInterrupted(c) == null, "Missing or duplicate restart");
                // The client took the order but its queue has not started the server work yet.
                c.readAdditionalSaveData(saved(c));
                next = CompanionBuildPlans.takeInterrupted(c);
                h.assertTrue(site.item().equals(next), "Lost the order in transit to the queue");
                h.assertTrue(c.startWork("build_house", next, 1).success()
                        && site.equals(CompanionBuildPlacement.activeSite(s.player)), "Lost the site or requested a new placement");
                rejoined[0] = true;
            }
            if (c.hasActiveWorkOrder()) return;
            h.assertTrue(c.didLastTaskSucceed(), c.getLastTaskResult());
            assertLooksLikeReference(h, site.corner());
            c.readAdditionalSaveData(saved(c));
            h.assertTrue(CompanionBuildPlans.takeInterrupted(c) == null && CompanionBuildPlans.read(s.player, Set.of()).isEmpty(),
                    "A finished order came back");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 6000)
    public static void takesOnlyTheMissingBuildingSuppliesFromTheSiteChest(GameTestHelper h) {
        Setup s = setup(h);
        var needed = placeReference(h, Rotation.CLOCKWISE_90);
        clearSite(h);
        var site = new CompanionBuildPlacement.Site(NAME, h.absolutePos(CORNER), 1);
        h.assertTrue(CompanionBuildPlacement.settle(s.player, NAME, 1, site.corner()).why() == null, "Site refused");
        CompanionBuildPlans.siteChests(s.companion, true, 1);
        Container chest = open(h, s, site);
        int slot = 0;
        for (var entry : needed.entrySet()) {
            int remaining = entry.getValue();
            while (remaining > 0) {
                int amount = Math.min(remaining, entry.getKey().getDefaultMaxStackSize());
                chest.setItem(slot++, new ItemStack(entry.getKey(), amount));
                remaining -= amount;
            }
        }
        Item spare = needed.keySet().stream().filter(item -> item.getDefaultMaxStackSize() >= 4).findFirst().orElseThrow();
        chest.setItem(25, new ItemStack(spare, 4));
        chest.setItem(26, new ItemStack(Items.DIAMOND, 3));
        s.player.closeContainer();
        Vec3 pos = chestAt(h, site);
        s.player.teleportTo(s.companion.getX() - 5, s.companion.getY(), s.companion.getZ() - 5);
        s.companion.setPos(s.companion.getX() - 6, s.companion.getY(), s.companion.getZ());
        h.assertTrue(s.companion.distanceToSqr(pos) > 3.2 * 3.2, "The test must require a walk");
        h.assertTrue(s.companion.startWork("build_house", site.item(), 1).success(), "Build rejected");
        boolean[] collected = {false};
        var bench = BlockPos.containing(pos).west(12);
        h.onEachTick(() -> {
            if (collected[0]) {
                h.assertTrue(s.companion.distanceToSqr(bench.getCenter()) > 16, "Left a fully supplied site for an unrelated bench");
                return;
            }
            if (chest.getItem(0).getCount() > 0) return;
            // A bench remembered from an earlier order must not pull him away after collecting a complete kit.
            h.getLevel().setBlock(bench, Blocks.CRAFTING_TABLE.defaultBlockState(), 3);
            s.companion.rememberPlaced(bench);
            h.assertTrue(s.companion.distanceToSqr(pos) <= 3.5 * 3.5, "Took materials remotely");
            h.assertTrue(chest.countItem(spare) == 4 && chest.countItem(Items.DIAMOND) == 3, "Took spare items");
            collected[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(collected[0] && !s.companion.isGatheringTask(), s.companion.getLastTaskResult());
            h.assertTrue(s.companion.didLastTaskSucceed(), s.companion.getLastTaskResult());
            assertLooksLikeReference(h, site.corner());
            h.assertTrue(CompanionBuildPlans.read(s.player, Set.of()).isEmpty(), "Finished site still present");
            var left = open(h, s, site);
            h.assertTrue(left.countItem(spare) == 4 && left.countItem(Items.DIAMOND) == 3, "Missing leftovers");
            var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(pos, pos).inflate(2));
            h.assertTrue(drops.stream().noneMatch(d -> d.getItem().is(Items.DIAMOND) || d.getItem().is(spare)),
                    "Spare items also dropped on completion");
            s.player.closeContainer();
        });
    }

    @GameTest(template = "tall_tree")
    public static void siteChestSurvivesPauseAndSaveAndOnlyCountsForItsOwnPlan(GameTestHelper h) {
        Setup s = setup(h);
        clearSite(h);
        var site = new CompanionBuildPlacement.Site(NAME, h.absolutePos(CORNER), 0);
        var other = new CompanionBuildPlacement.Site(NAME, h.absolutePos(new BlockPos(4, GROUND, 4)), 1);
        for (var one : List.of(site, other))
            h.assertTrue(CompanionBuildPlacement.settle(s.player, NAME, one.rotation(), one.corner()).why() == null, "Site refused");
        h.assertTrue(!CompanionBuildPlans.openChest(s.player, site), "Opened the container from far away");
        var chest = open(h, s, site);
        Item supply = CompanionBuildPlans.read(s.player, Set.of(site)).stream().filter(b -> b.site().equals(site)).findFirst().orElseThrow()
                .rows().stream().filter(row -> row.item() != Items.DIRT && row.need() >= 7).findFirst().orElseThrow().item();
        chest.setItem(26, new ItemStack(supply, 7));
        s.player.closeContainer();
        h.assertTrue(CompanionBuildPlans.pause(s.player, site), "Could not pause site");
        s.companion.readAdditionalSaveData(saved(s.companion));
        s.companion.setItem(0, new ItemStack(supply, 2));
        h.assertTrue(stock(s, site, supply) == 9 && stock(s, other, supply) == 2, "Stock crossed plans or was lost on load");
        CompanionBuildPlans.siteChests(s.companion, false, CompanionBuildPlans.DEFAULT_CHEST_RADIUS);
        h.assertTrue(!CompanionBuildPlans.openChest(s.player, site) && stock(s, site, supply) == 2, "Disabled chest accessible");
        CompanionBuildPlans.siteChests(s.companion, true, CompanionBuildPlans.DEFAULT_CHEST_RADIUS);
        var restored = open(h, s, site);
        h.assertTrue(restored.getItem(26).getCount() == 7, "Lost material or slot across reload");
        h.assertTrue(CompanionBuildPlans.remove(s.player, site) && !restored.stillValid(s.player), "Stale menu on cancel");
        h.assertTrue(!CompanionBuildPlans.remove(s.player, site) && restored.isEmpty(), "Repeated cancel returned items twice");
        var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, s.player.getBoundingBox().inflate(2));
        h.assertTrue(drops.stream().filter(d -> d.getItem().is(supply)).mapToInt(d -> d.getItem().getCount()).sum() == 7,
                "Spare items lost or duplicated on cancel");
        h.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void disabledSiteChestIsNotUsedByARealOrder(GameTestHelper h) {
        Setup s = setup(h);
        clearSite(h);
        var site = new CompanionBuildPlacement.Site(NAME, h.absolutePos(CORNER), 1);
        h.assertTrue(CompanionBuildPlacement.settle(s.player, NAME, 1, site.corner()).why() == null, "Site refused");
        var chest = open(h, s, site);
        Item supply = CompanionBuildPlans.read(s.player, Set.of()).getFirst().rows().stream()
                .filter(row -> row.item() != Items.DIRT && row.need() >= 7).findFirst().orElseThrow().item();
        chest.setItem(2, new ItemStack(supply, 7));
        s.player.closeContainer();
        CompanionBuildPlans.siteChests(s.companion, false, CompanionBuildPlans.DEFAULT_CHEST_RADIUS);
        var ordinary = stockChest(h, new BlockPos(13, GROUND + 1, 16));
        ordinary.setItem(0, new ItemStack(supply, 9));
        h.assertTrue(s.companion.startWork("build_house", site.item(), 1).success(), "Build rejected");
        h.runAfterDelay(100, () -> {
            h.assertTrue(ordinary.countItem(supply) == 9, "Used ordinary storage with supply chests disabled");
            h.assertTrue(chest.countItem(supply) == 7 && s.companion.countItem(supply) == 0, "Used disabled supplies");
            s.companion.stopGathering();
            CompanionBuildPlans.siteChests(s.companion, true, CompanionBuildPlans.DEFAULT_CHEST_RADIUS);
            h.assertTrue(open(h, s, site).getItem(2).getCount() == 7, "Stock not returned after enabling");
            s.player.closeContainer();
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 9500)
    public static void logHouseUsesNearbyStorageOnlyForWhatIsMissing(GameTestHelper h) {
        Setup s = setup(h);
        clearSite(h);
        var site = new CompanionBuildPlacement.Site(OTHER_NAME, h.absolutePos(CORNER), 0);
        h.assertTrue(CompanionBuildPlacement.settle(s.player, OTHER_NAME, 0, site.corner()).why() == null, "Site refused");
        var supply = open(h, s, site);
        supply.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        s.player.closeContainer();
        s.companion.setItem(0, new ItemStack(Items.COBBLESTONE, 2));
        var first = new BlockPos(9, GROUND + 1, 16);
        var second = new BlockPos(7, GROUND + 1, 16);
        var stone = stockChest(h, first);
        var materials = stockChest(h, second);
        var blocked = stockChest(h, new BlockPos(14, GROUND + 1, 16));
        h.setBlock(new BlockPos(14, GROUND + 2, 16), Blocks.STONE);
        blocked.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        stone.setItem(0, new ItemStack(Items.COBBLESTONE, 12));
        stone.setItem(1, new ItemStack(Items.DIAMOND, 19));
        int slot = 0;
        var rows = CompanionBuildPlacement.summary(s.player, OTHER_NAME).rows();
        for (var row : rows) materials.setItem(slot++, new ItemStack(row.item(), row.item().getDefaultMaxStackSize()));
        int need = rows.stream().filter(row -> row.item() == Items.COBBLESTONE).findFirst().orElseThrow().need();
        h.assertTrue(need == 37, "Unexpected log house");
        boolean[] reached = {false, false};
        h.assertTrue(s.companion.startWork("build_house", site.item(), 1).success(), "Build refused");
        h.onEachTick(() -> {
            if (!reached[0] && stone.countItem(Items.COBBLESTONE) < 12) {
                h.assertTrue(s.companion.distanceToSqr(h.absolutePos(first).getCenter()) <= 11, "Remote stone withdrawal");
                reached[0] = true;
            }
            if (!reached[1] && materials.countItem(Items.COBBLESTONE) < 64) {
                h.assertTrue(s.companion.distanceToSqr(h.absolutePos(second).getCenter()) <= 11, "Remote materials withdrawal");
                reached[1] = true;
            }
            if (s.companion.hasActiveWorkOrder()) return;
            h.assertTrue(s.companion.didLastTaskSucceed() && reached[0] && reached[1], s.companion.getLastTaskResult());
            h.assertTrue(supply.isEmpty() && stone.countItem(Items.COBBLESTONE) == 0
                    && materials.countItem(Items.COBBLESTONE) == 64 - (need - 7 - 12), "Wrong amount of stone taken");
            h.assertTrue(stone.countItem(Items.DIAMOND) == 19 && blocked.countItem(Items.COBBLESTONE) == 64, "Unrelated or blocked stock taken");
            h.assertTrue(CompanionBuildPlans.read(s.player, Set.of()).isEmpty(), "Site not released");
            for (var block : CompanionBuildPlacement.preview(h.getLevel(), OTHER_NAME, 0).blocks())
                h.assertTrue(h.getLevel().getBlockState(site.corner().offset(block.rel())).is(block.state().getBlock()), "Missing " + block.rel());
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 9500)
    public static void resumeFromOneBlockUsesARealChestWithoutOpeningThePlanChest(GameTestHelper h) {
        Setup s = setup(h);
        var corner = new BlockPos(2, GROUND, 6);
        for (var rel : BlockPos.betweenClosed(corner.offset(-2, 1, -2), corner.offset(10, 12, 10))) h.setBlock(rel, Blocks.AIR);
        var site = new CompanionBuildPlacement.Site(OTHER_NAME, h.absolutePos(corner), 0);
        h.assertTrue(CompanionBuildPlacement.settle(s.player, OTHER_NAME, 0, site.corner()).why() == null, "Site refused");
        var c = s.companion;
        c.setItem(0, new ItemStack(Items.COBBLESTONE));
        h.assertTrue(c.startWork("build_house", site.item(), 1).success(), "Build refused");
        // Reproduce the stock row 29.4 blocks from the centre, with the sign above the lid.
        var pos = corner.offset(3 + 24, 1, 3 + 17);
        var storage = stockChest(h, pos);
        h.setBlock(pos.south(), Blocks.SPRUCE_PLANKS);
        h.setBlock(pos.south().above(), Blocks.SPRUCE_PLANKS);
        h.setBlock(pos.above(), Blocks.OAK_WALL_SIGN);
        boolean[] resumed = {false};
        h.onEachTick(() -> {
            if (c.hasActiveWorkOrder()) return;
            if (!resumed[0]) {
                h.assertTrue(!c.didLastTaskSucceed() && needed(s, site, Items.COBBLESTONE) == 36, "Expected one block: " + c.getLastTaskResult());
                int slot = 0;
                for (var row : CompanionBuildPlacement.summary(s.player, OTHER_NAME).rows())
                    storage.setItem(slot++, new ItemStack(row.item(), row.need()));
                c.readAdditionalSaveData(saved(c));
                CompanionBuildPlans.siteChests(c, true, 30);
                resumed[0] = true;
                h.assertTrue(c.startWork("build_house", site.item(), 1).success(), "Resume refused");
                return;
            }
            h.assertTrue(c.didLastTaskSucceed() && CompanionBuildPlans.read(s.player, Set.of()).isEmpty(), c.getLastTaskResult());
            h.assertTrue(storage.countItem(Items.COBBLESTONE) == 1, "Charged twice for the first block");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree")
    public static void aWallRemovedDuringPauseReturnsToTheBoardWithoutRestartingWork(GameTestHelper h) {
        Setup s = setup(h);
        var site = savedHouse(h, s, OTHER_NAME, new BlockPos(4, 0, 4));
        var wall = CompanionBuildPlacement.preview(h.getLevel(), OTHER_NAME, 0).blocks().stream()
                .filter(b -> b.state().is(Blocks.COBBLESTONE) && b.rel().getY() > 0).findFirst().orElseThrow();
        var pos = site.corner().offset(wall.rel());
        h.assertTrue(needed(s, site, Items.COBBLESTONE) == 0, "Unexpected initial deficit");
        s.player.teleportTo(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        h.assertTrue(s.player.gameMode.destroyBlock(pos), "Cannot remove wall");
        h.assertTrue(needed(s, site, Items.COBBLESTONE) == 1, "Paused board still counts a missing block");
        s.companion.readAdditionalSaveData(saved(s.companion));
        h.assertTrue(needed(s, site, Items.COBBLESTONE) == 1 && !s.companion.hasActiveWorkOrder(), "Reload lost demolition");
        h.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1800)
    public static void resumeLogHouseWithLastPlankUnderAStair(GameTestHelper h) {
        finishFloor(h, OTHER_NAME, new BlockPos(4, 0, 4));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1800)
    public static void resumeVillageHouseWithLastPlankUnderAStair(GameTestHelper h) {
        finishFloor(h, "деревенский дом 2", new BlockPos(4, 0, 2));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 2200)
    public static void stairsWaitForMissingFloorMaterial(GameTestHelper h) {
        waitForFloor(h, OTHER_NAME, new BlockPos(4, 0, 4), new ItemStack(Items.OAK_STAIRS, 49));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 2200)
    public static void workbenchWaitsForMissingFloorMaterial(GameTestHelper h) {
        waitForFloor(h, "компактный дом", new BlockPos(1, 0, 2), new ItemStack(Items.CRAFTING_TABLE));
    }

    private static void waitForFloor(GameTestHelper h, String name, BlockPos relative, ItemStack furniture) {
        Setup s = setup(h);
        clearSite(h);
        var site = new CompanionBuildPlacement.Site(name, h.absolutePos(CORNER), 0);
        h.assertTrue(CompanionBuildPlacement.settle(s.player, name, 0, site.corner()).why() == null, "Site refused");
        s.companion.setItem(0, furniture);
        h.assertTrue(s.companion.startWork("build_house", site.item(), 1).success(), "Start rejected");
        var floor = site.corner().offset(relative);
        h.onEachTick(() -> {
            h.assertTrue(h.getLevel().isEmptyBlock(floor.above()), "Sealed the unfinished floor");
            if (s.companion.hasActiveWorkOrder()) return;
            h.assertTrue(!s.companion.didLastTaskSucceed() && needed(s, site, Items.OAK_PLANKS) > 0, "Unfinished plan lost");
            s.companion.readAdditionalSaveData(saved(s.companion));
            h.assertTrue(CompanionBuildPlans.takeInterrupted(s.companion) == null, "Missing materials started a retry loop");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void playerChairIsSafeAndFinishingTheFloorByHandReleasesOnlyThisSite(GameTestHelper h) {
        Setup s = setup(h);
        var floor = new BlockPos(4, 0, 4);
        var site = savedHouse(h, s, OTHER_NAME, floor);
        var pos = site.corner().offset(floor);
        var chair = h.getLevel().getBlockState(pos.above());
        h.getLevel().removeBlock(pos.above(), false);
        put(h, s, pos.above(), Blocks.OAK_STAIRS);
        h.getLevel().setBlock(pos.above(), chair, 2);
        s.companion.setItem(0, new ItemStack(Items.OAK_PLANKS));
        h.assertTrue(s.companion.startWork("build_house", site.item(), 1).success(), "Resume rejected");
        h.onEachTick(() -> {
            if (s.companion.hasActiveWorkOrder()) return;
            h.assertTrue(!s.companion.didLastTaskSucceed() && h.getLevel().getBlockState(pos.above()).equals(chair)
                    && needed(s, site, Items.OAK_PLANKS) == 1, "Disturbed the player's chair or lost the plan");
            var other = new CompanionBuildPlacement.Site(NAME, h.absolutePos(new BlockPos(3, GROUND, 4)), 0);
            h.assertTrue(CompanionBuildPlacement.settle(s.player, NAME, 0, other.corner()).why() == null, "Second site refused");
            var otherFloor = pos.west();
            var original = h.getLevel().getBlockState(otherFloor);
            h.getLevel().removeBlock(otherFloor, false);
            put(h, s, pos, Blocks.OAK_PLANKS);
            h.assertTrue(CompanionBuildPlans.read(s.player, Set.of()).size() == 2, "Retired a damaged house from stale progress");
            put(h, s, otherFloor, original.getBlock());
            var boards = CompanionBuildPlans.read(s.player, Set.of());
            h.assertTrue(boards.size() == 1 && boards.getFirst().site().equals(other), "Only the unfinished site should remain");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree")
    public static void handFinishedHouseKeepsOnlyItsLeftoversUntilCollected(GameTestHelper h) {
        Setup s = setup(h);
        var floor = new BlockPos(4, 0, 4);
        var site = savedHouse(h, s, OTHER_NAME, floor);
        var chest = open(h, s, site);
        chest.setItem(15, new ItemStack(Items.DIAMOND, 9));
        s.player.closeContainer();
        var pos = site.corner().offset(floor);
        put(h, s, pos, Blocks.OAK_PLANKS);
        var view = CompanionBuildPlans.snapshot(s.player, Set.of());
        h.assertTrue(view.boards().isEmpty() && view.leftovers().keySet().equals(Set.of(site)), "Expected just the chest");
        var stand = view.leftovers().get(site);
        h.assertTrue(CompanionBuildStand.chest(stand.base(), stand.facing()).getCenter().equals(chestAt(h, site)), "Chest moved");
        h.assertTrue(!CompanionBuildPlans.remove(s.player, site), "Finished site still cancellable");
        h.getLevel().removeBlock(pos, false);
        s.companion.readAdditionalSaveData(saved(s.companion));
        CompanionBuildPlans.siteChests(s.companion, false, 1);
        var hidden = CompanionBuildPlans.snapshot(s.player, Set.of());
        h.assertTrue(hidden.boards().isEmpty() && hidden.leftovers().isEmpty()
                && !CompanionBuildPlans.openChest(s.player, site), "Disabled chest appeared or finished site revived");
        CompanionBuildPlans.siteChests(s.companion, true, 1);
        h.assertTrue(CompanionBuildPlans.snapshot(s.player, Set.of()).leftovers().containsKey(site), "Lost the chest on load");
        var restored = open(h, s, site);
        h.assertTrue(restored.getItem(15).getCount() == 9 && restored.removeItem(15, 4).getCount() == 4, "Lost the stack");
        s.player.closeContainer();
        s.companion.readAdditionalSaveData(saved(s.companion));
        var last = open(h, s, site);
        h.assertTrue(last.removeItem(15, 64).getCount() == 5 && last.isEmpty(), "Lost or duplicated remaining items");
        h.assertTrue(last.stillValid(s.player), "Closed during the transfer");
        s.player.closeContainer();
        h.assertTrue(!CompanionBuildPlans.openChest(s.player, site)
                && CompanionBuildPlans.snapshot(s.player, Set.of()).leftovers().isEmpty(), "Empty chest survived closing");
        h.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void playerPlacesLastBlockWhileOlegWorksAndEmptyChestDisappears(GameTestHelper h) {
        Setup s = setup(h);
        var floor = new BlockPos(4, 0, 4);
        var site = savedHouse(h, s, OTHER_NAME, floor);
        open(h, s, site);
        s.player.closeContainer();
        h.assertTrue(s.companion.startWork("build_house", site.item(), 1).success(), "Resume rejected");
        put(h, s, site.corner().offset(floor), Blocks.OAK_PLANKS);
        h.onEachTick(() -> {
            if (s.companion.hasActiveWorkOrder()) return;
            h.assertTrue(s.companion.didLastTaskSucceed(), s.companion.getLastTaskResult());
            h.assertTrue(CompanionBuildPlans.read(s.player, Set.of()).isEmpty()
                    && !CompanionBuildPlans.openChest(s.player, site), "Empty chest or board left behind");
            h.succeed();
        });
    }

    private static void finishFloor(GameTestHelper h, String name, BlockPos floor) {
        Setup s = setup(h);
        var site = savedHouse(h, s, name, floor);
        var pos = site.corner().offset(floor);
        var chest = open(h, s, site);
        chest.setItem(0, new ItemStack(Items.OAK_PLANKS, 19));
        s.player.closeContainer();
        s.companion.setItem(0, new ItemStack(Items.OAK_PLANKS));
        h.assertTrue(stock(s, site, Items.OAK_PLANKS) == 20 && needed(s, site, Items.OAK_PLANKS) == 1, "Expected 20/1");
        h.assertTrue(s.companion.startWork("build_house", site.item(), 1).success(), "Resume rejected");
        h.onEachTick(() -> {
            if (s.companion.hasActiveWorkOrder()) return;
            h.assertTrue(s.companion.didLastTaskSucceed(), s.companion.getLastTaskResult());
            h.assertTrue(h.getLevel().getBlockState(pos).is(Blocks.OAK_PLANKS)
                    && h.getLevel().getBlockState(pos.above()).is(Blocks.OAK_STAIRS), "Floor or stair missing");
            h.assertTrue(CompanionBuildPlans.read(s.player, Set.of(site)).isEmpty(), "Site still present");
            h.assertTrue(open(h, s, site).countItem(Items.OAK_PLANKS) == 19, "Missing spare planks");
            s.player.closeContainer();
            var at = chestAt(h, site);
            var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(2));
            h.assertTrue(drops.stream().noneMatch(d -> d.getItem().is(Items.OAK_PLANKS)), "Spare planks also dropped");
            h.succeed();
        });
    }

    private static CompanionBuildPlacement.Site savedHouse(GameTestHelper h, Setup s, String name, BlockPos floor) {
        clearSite(h);
        var site = new CompanionBuildPlacement.Site(name, h.absolutePos(CORNER), 0);
        h.assertTrue(CompanionBuildPlacement.settle(s.player, name, 0, site.corner()).why() == null, "Site refused");
        var blocks = CompanionBuildPlacement.preview(h.getLevel(), name, 0).blocks();
        var placed = new java.util.BitSet();
        int index = 0;
        for (var b : blocks) {
            boolean missing = b.rel().equals(floor);
            h.getLevel().setBlock(site.corner().offset(b.rel()), missing ? Blocks.DIRT.defaultBlockState() : b.state(), 2);
            if (!isSecondHalf(b.state())) placed.set(index++, !missing);
        }
        var data = saved(s.companion);
        var plan = data.getList("ConstructionSites", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        plan.putInt("Total", index);
        plan.putLongArray("Placed", placed.toLongArray());
        s.companion.readAdditionalSaveData(data);
        return site;
    }

    private static Container stockChest(GameTestHelper h, BlockPos pos) {
        h.setBlock(pos, Blocks.CHEST);
        return (Container) h.getLevel().getBlockEntity(h.absolutePos(pos));
    }

    private static int stock(Setup s, CompanionBuildPlacement.Site site, Item supply) {
        return CompanionBuildPlans.read(s.player, Set.of(site)).stream().filter(b -> b.site().equals(site)).findFirst().orElseThrow()
                .rows().stream().filter(row -> row.item() == supply).findFirst().orElseThrow().have();
    }

    private static int needed(Setup s, CompanionBuildPlacement.Site site, Item item) {
        return CompanionBuildPlans.read(s.player, Set.of(site)).stream().filter(b -> b.site().equals(site)).findFirst().orElseThrow()
                .rows().stream().filter(row -> row.item() == item).mapToInt(row -> row.need()).sum();
    }

    private static void put(GameTestHelper h, Setup s, BlockPos pos, net.minecraft.world.level.block.Block block) {
        var level = h.getLevel();
        var old = net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, pos);
        level.setBlock(pos, block.defaultBlockState(), 3);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                old, Blocks.AIR.defaultBlockState(), s.player));
    }

    private static Setup setup(GameTestHelper helper) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            if (helper.getBlockState(new BlockPos(x, GROUND, z)).isAir()) helper.setBlock(new BlockPos(x, GROUND, z), Blocks.RED_SAND);
        }
        CompanionEntity companion = helper.spawn(AICompanionMod.COMPANION.get(), 16, GROUND + 1, 16);
        companion.setItem(companion.getContainerSize() - 2, new ItemStack(Items.IRON_SHOVEL));
        companion.setItem(companion.getContainerSize() - 5, new ItemStack(Items.DIRT, 8));
        var player = helper.makeMockServerPlayerInLevel(); player.teleportTo(companion.getX() - 5, companion.getY(), companion.getZ() - 5);
        companion.setOwnerId(player.getUUID()); player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player); companion.setSearchRadius(16);
        // The client's own signal (CompanionPreferences.sync) that there is a ghost to place the building with.
        CompanionBuildPlacement.clientReady(player);
        return new Setup(companion, player);
    }

    /** Bare ground where the building is set down: the tree of the arena is not in its way. */
    private static void clearSite(GameTestHelper helper) {
        for (BlockPos rel : BlockPos.betweenClosed(CORNER.offset(-2, 1, -2), CORNER.offset(10, 12, 10))) helper.setBlock(rel, Blocks.AIR);
    }

    /** The blocks of the site and its margin: what the building and the clearing would touch. */
    private static List<BlockState> snapshot(GameTestHelper helper) {
        List<BlockState> all = new ArrayList<>();
        for (BlockPos rel : BlockPos.betweenClosed(CORNER.offset(-2, -1, -2), CORNER.offset(10, 12, 10))) all.add(helper.getBlockState(rel));
        return all;
    }

    /** The game's own placement of the template, turned, in the arena corner; returns what the bag needs to build one more like it. */
    private static Map<Item, Integer> placeReference(GameTestHelper helper, Rotation turn) {
        var template = helper.getLevel().getServer().getStructureManager().get(TEMPLATE).orElseThrow();
        for (BlockPos rel : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(9, 9, 9))) helper.setBlock(rel, Blocks.AIR);
        var settings = new StructurePlaceSettings().setIgnoreEntities(true).setRotation(turn);
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        var box = template.getBoundingBox(settings, at);
        BlockPos origin = new BlockPos(2 * at.getX() - box.minX(), at.getY(), 2 * at.getZ() - box.minZ());
        template.placeInWorld(helper.getLevel(), origin, origin, settings, RandomSource.create(1), 2);
        Map<Item, Integer> needed = new LinkedHashMap<>();
        for (BlockPos rel : BlockPos.betweenClosed(new BlockPos(1, 1, 1), new BlockPos(8, 8, 8))) {
            BlockState state = helper.getBlockState(rel);
            if (state.isAir() || state.is(Blocks.JIGSAW) || state.is(Blocks.STRUCTURE_VOID) || isSecondHalf(state)) continue;
            needed.merge(state.getBlock().asItem(), 1, Integer::sum);
        }
        return needed;
    }
    private static boolean isSecondHalf(BlockState state) {
        return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER
                || state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD;
    }
    private static void fill(CompanionEntity companion, Map<Item, Integer> needed) {
        int slot = 0;
        for (var entry : needed.entrySet()) companion.setItem(slot++, new ItemStack(entry.getKey(), entry.getValue()));
    }

    /** Every block of the reference stands at the same place of the building at {@code corner}: the kind, and the properties that turn it. */
    private static void assertLooksLikeReference(GameTestHelper helper, BlockPos corner) {
        int checked = 0;
        BlockPos reference = helper.absolutePos(new BlockPos(1, 1, 1));
        for (BlockPos rel : BlockPos.betweenClosed(new BlockPos(1, 1, 1), new BlockPos(8, 8, 8))) {
            BlockState want = helper.getBlockState(rel);
            if (want.isAir() || want.is(Blocks.JIGSAW) || want.is(Blocks.STRUCTURE_VOID)) continue;
            BlockPos at = corner.offset(helper.absolutePos(rel).subtract(reference));
            BlockState got = helper.getLevel().getBlockState(at);
            helper.assertTrue(got.is(want.getBlock()), "Block " + at.subtract(corner) + " is " + got.getBlock() + ", the placement has " + want.getBlock());
            if (want.is(Blocks.CHEST)) helper.assertTrue(helper.getLevel().getBlockEntity(at) instanceof Container chest && chest.isEmpty(), "Chest is not empty");
            for (var property : want.getProperties())
                if (Set.of("facing", "axis", "half", "part", "hinge").contains(property.getName()))
                    helper.assertTrue(got.getValue(property).equals(want.getValue(property)), "Block " + at.subtract(corner) + " is turned differently: " + property.getName());
            checked++;
        }
        helper.assertTrue(checked > 60, "Reference too small to prove anything: " + checked);
    }

    private static CompoundTag saved(CompanionEntity companion) { CompoundTag tag = new CompoundTag(); companion.addAdditionalSaveData(tag); return tag; }
}
