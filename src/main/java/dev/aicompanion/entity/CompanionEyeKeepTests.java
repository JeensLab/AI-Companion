package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.EyeOfEnder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.BuriedTreasurePieces;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Ticket 460: the eyes the frames need are not thrown away. A place known is walked to with no throw, a death of the companion does
 * not forget it; under a roof no eye is thrown; the last eyes go only on the player's word said again.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionEyeKeepTests {
    private static final int START_X = 20, LINE = 64, FAR = 80;

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void afterADeathHeStillKnowsThePlaceAndThrowsNothing(GameTestHelper h) {
        CompanionEntity first = CompanionEyeCourseTests.arena(h);
        ServerPlayer player = player(h, first);
        first.work.course.memory.found(h.getLevel(), h.absolutePos(new BlockPos(START_X + FAR, 0, LINE)), true);
        CompanionEntity c = next(h, player, first);
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 12));
        walksWithNoThrow(h, player, c, 12);
    }

    /** Two eyes showed the place on an earlier walk: none over it either, with eyes to spare or not. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void aKnownPlaceIsWalkedToWithNoThrow(GameTestHelper h) {
        CompanionEntity c = CompanionEyeCourseTests.arena(h);
        c.work.course.memory.found(h.getLevel(), h.absolutePos(new BlockPos(START_X + FAR, 0, LINE)), false);
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 15));
        walksWithNoThrow(h, player(h, c), c, 15);
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 200)
    public static void underARoofNoEyeIsThrownAndHeSaysWhy(GameTestHelper h) {
        CompanionEntity c = CompanionEyeCourseTests.arena(h);
        roof(h, START_X - 5, START_X + 5);
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 20));
        for (int order = 0; order < 2; order++) {
            var answer = order(player(h, c));
            h.assertTrue(!answer.success() && answer.message().contains("Над головой крыша или камень") && !c.isWorking(), "Said: " + answer.message());
        }
        h.runAtTickTime(100, () -> h.succeedIf(() -> h.assertTrue(c.work.items.countCarried(Items.ENDER_EYE) == 20, "An eye was thrown")));
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 400)
    public static void theLastEyesAreThrownOnlyOnTheWordSaidAgain(GameTestHelper h) {
        CompanionEntity c = CompanionEyeCourseTests.arena(h);
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 12));
        var answer = order(player(h, c));
        h.assertTrue(!answer.success() && answer.message().contains("берегу") && answer.message().contains("ещё раз") && !c.isWorking(), "Said: " + answer.message());
        Set<UUID> thrown = watch(h, c);
        h.runAtTickTime(40, () -> {
            h.assertTrue(thrown.isEmpty(), "Thrown at the first word");
            var again = order(player(h, c));
            h.assertTrue(again.success(), "Refused again: " + again.message());
        });
        h.succeedWhen(() -> h.assertTrue(thrown.size() == 1, "Thrown " + thrown.size()));
    }

    /** With empty frames counted at the portal, an eye over that count is one to spare. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 400)
    public static void eyesOverTheFramesCountedAreThrown(GameTestHelper h) {
        CompanionEntity c = CompanionEyeCourseTests.arena(h);
        ServerPlayer player = player(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "pursue_goal", "defeat_ender_dragon", 1).success(), "No goal");
        CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID()).reached.add(CompanionMilestones.FRAMES_LEFT + 2);
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 3));
        var answer = order(player);
        h.assertTrue(answer.success(), "Refused: " + answer.message());
        Set<UUID> thrown = watch(h, c);
        h.succeedWhen(() -> h.assertTrue(thrown.size() == 1, "Thrown " + thrown.size()));
    }

    /** One flight is a direction, not a place: led along it, and at its end the last eyes wait for the word. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void byOneFlightTheLastEyesAreNotThrownAtItsEnd(GameTestHelper h) {
        CompanionEntity c = CompanionEyeCourseTests.arena(h);
        ServerPlayer player = player(h, c);
        BlockPos place = h.absolutePos(new BlockPos(START_X + FAR, 0, LINE));
        c.work.course.memory.flew(h.getLevel(), h.absolutePos(new BlockPos(START_X, 2, LINE)), place);
        c.work.course.under.place = place;
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 12));
        h.assertTrue(order(player).success(), "Not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        Set<UUID> thrown = watch(h, c);
        h.succeedWhen(() -> {
            CompanionActionResult result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult());
            h.assertTrue(!result.success() && result.message().contains("берегу") && thrown.isEmpty(), "Thrown " + thrown.size() + ": " + result.message());
        });
    }

    /** The second eye is due under a roof: he walks on till the sky is open and throws it there. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void theSecondEyeWaitsForOpenSky(GameTestHelper h) {
        CompanionEntity c = CompanionEyeCourseTests.arena(h);
        roof(h, START_X + 34, START_X + 52);
        c.work.course.under.place = h.absolutePos(new BlockPos(START_X + FAR, 0, LINE));
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 20));
        h.assertTrue(order(player(h, c)).success(), "Not accepted: " + c.getLastTaskResult());
        Set<UUID> thrown = new HashSet<>();
        int[] second = {0};
        h.onEachTick(() -> {
            player(h, c).teleportTo(c.getX() - 3, c.getY(), c.getZ());
            for (EyeOfEnder eye : h.getLevel().getEntitiesOfClass(EyeOfEnder.class, c.getBoundingBox().inflate(40)))
                if (thrown.add(eye.getUUID()) && thrown.size() == 2) second[0] = c.blockPosition().getX() - h.absolutePos(BlockPos.ZERO).getX();
        });
        h.succeedWhen(() -> h.assertTrue(second[0] > START_X + 52, "Second eye at x " + second[0] + ", thrown " + thrown.size()));
    }

    /** Led into a stronghold on foot and set to its frames, he knows the place from then on. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 100)
    public static void byTheFramesHeRemembersTheStronghold(GameTestHelper h) {
        CompanionEntity c = CompanionEyeCourseTests.arena(h);
        var structure = h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.STRONGHOLD);
        var chunk = h.getLevel().getChunkAt(c.blockPosition());
        chunk.setStartForStructure(structure, new StructureStart(structure, chunk.getPos(), 0, new PiecesContainer(List.of(new BuriedTreasurePieces.BuriedTreasurePiece(c.blockPosition())))));
        chunk.addReferenceForStructure(structure, chunk.getPos().toLong());
        h.setBlock(new BlockPos(START_X + 2, 2, LINE), Blocks.END_PORTAL_FRAME);
        CompanionEvents.executeAction(player(h, c), "open_end_portal", "", 1);
        boolean known = c.work.course.memory.recalls(h.getLevel());
        chunk.setStartForStructure(structure, StructureStart.INVALID_START);
        h.assertTrue(known, "The stronghold is not remembered");
        h.succeed();
    }

    /** The place is nearer than the second throw is taken, and that throw is due under a roof: no «it went into the ground» without a throw. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void underARoofOverANearPlaceNothingIsSaidToHaveSunk(GameTestHelper h) {
        CompanionEntity c = CompanionEyeCourseTests.arena(h);
        roof(h, START_X + 15, START_X + 40);
        c.work.course.under.place = h.absolutePos(new BlockPos(START_X + 30, 0, LINE));
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 20));
        h.assertTrue(order(player(h, c)).success(), "Not accepted: " + c.getLastTaskResult());
        Set<UUID> thrown = watch(h, c);
        // «Ушло в землю» marks the place as one an eye sank over; the walk on for open sky must not.
        h.onEachTick(() -> h.assertTrue(thrown.size() >= 2 || c.work.course.memory.sunkPlace(h.getLevel()) == null,
                "The place is taken as sunk with " + thrown.size() + " eye thrown: " + c.getLastTaskResult()));
        h.succeedWhen(() -> h.assertTrue(thrown.size() >= 2, "Thrown " + thrown.size()));
    }

    /** «Ещё раз» lets the eyes the frames need be thrown to find the place, not over a place already found. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void afterTheWordSaidAgainNoThirdEyeGoesOverThePlace(GameTestHelper h) {
        CompanionEntity c = CompanionEyeCourseTests.arena(h);
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 12));
        ServerPlayer player = player(h, c);
        h.assertTrue(!order(player).success() && order(player).success(), "Not accepted on the second word: " + c.getLastTaskResult());
        Set<UUID> thrown = watch(h, c);
        int[] there = {0};
        h.onEachTick(() -> {
            h.assertTrue(thrown.size() <= 2, "A third eye thrown at x " + (c.blockPosition().getX() - h.absolutePos(BlockPos.ZERO).getX()));
            if (c.blockPosition().getX() - h.absolutePos(BlockPos.ZERO).getX() >= START_X + FAR - 3) there[0]++;
        });
        h.succeedWhen(() -> h.assertTrue(there[0] > 100 && thrown.size() == 2, "Not at the place yet, thrown " + thrown.size()));
    }

    /** One flight is no place: a new companion with no eye leads by the map, not along a flight he never saw. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 100)
    public static void deadWithNoEyeAndOneFlightKeptHeGoesByTheMap(GameTestHelper h) {
        CompanionEntity first = CompanionEyeCourseTests.arena(h);
        ServerPlayer player = player(h, first);
        first.work.course.memory.flew(h.getLevel(), h.absolutePos(new BlockPos(START_X, 2, LINE)), first.blockPosition().offset(FAR, 0, 0));
        CompanionEntity c = next(h, player, first);
        c.work.course.sites.found = List.of();
        var answer = order(player);
        h.assertTrue(answer.success() && c.work.course.sites.active() && !c.work.course.seeking(), "Said: " + answer.message() + " / " + c.autonomyLine());
        h.succeed();
    }

    /** A world saved before the way was kept for the player: the next order keeps it. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 100)
    public static void theWayOfAnOldSaveIsKeptForThePlayerAtTheOrder(GameTestHelper h) {
        CompanionEntity c = CompanionEyeCourseTests.arena(h);
        BlockPos place = h.absolutePos(new BlockPos(START_X + FAR, 0, LINE));
        c.work.course.memory.load(way(place, h.getLevel().dimension().location().toString()));
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 15));
        h.assertTrue(order(player(h, c)).success(), "Not accepted: " + c.getLastTaskResult());
        var kept = CompanionBonds.get(h.getLevel().getServer()).way(c.getOwnerId());
        h.assertTrue(kept.getLong("Place") == place.asLong(), "Kept for the player: " + kept);
        h.succeed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 100)
    public static void aBrokenWorldInTheKeptWayIsNoWay(GameTestHelper h) {
        CompanionEntity c = CompanionEyeCourseTests.arena(h);
        c.work.course.memory.load(way(h.absolutePos(new BlockPos(START_X + FAR, 0, LINE)), "no such world!"));
        h.assertTrue(!c.work.course.memory.recalls(h.getLevel()), "Remembered");
        h.succeed();
    }

    private static CompoundTag way(BlockPos place, String world) {
        CompoundTag kept = new CompoundTag(), tag = new CompoundTag();
        kept.putLong("Place", place.asLong()); kept.putString("PlaceWorld", world);
        tag.put("CourseMemory", kept);
        return tag;
    }

    /** The companion who comes after {@code first} is gone. */
    private static CompanionEntity next(GameTestHelper h, ServerPlayer player, CompanionEntity first) {
        first.discard();
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), START_X, 2, LINE);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setSearchRadius(60);
        return c;
    }

    private static ServerPlayer player(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }

    private static CompanionActionResult order(ServerPlayer player) { return CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0); }

    private static void roof(GameTestHelper h, int from, int to) {
        for (int x = from; x <= to; x++) for (int z = LINE - 8; z <= LINE + 8; z++) h.setBlock(new BlockPos(x, 7, z), Blocks.STONE);
    }

    private static Set<UUID> watch(GameTestHelper h, CompanionEntity c) {
        Set<UUID> thrown = new HashSet<>();
        h.onEachTick(() -> {
            player(h, c).teleportTo(c.getX() - 3, c.getY(), c.getZ());
            for (EyeOfEnder eye : h.getLevel().getEntitiesOfClass(EyeOfEnder.class, c.getBoundingBox().inflate(40))) thrown.add(eye.getUUID());
        });
        return thrown;
    }

    private static void walksWithNoThrow(GameTestHelper h, ServerPlayer player, CompanionEntity c, int eyes) {
        var answer = order(player);
        h.assertTrue(answer.success(), "Refused: " + answer.message());
        long id = c.activeWorkId();
        Set<UUID> thrown = watch(h, c);
        h.succeedWhen(() -> {
            CompanionActionResult result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult() + ", thrown " + thrown.size());
            int x = c.blockPosition().getX() - h.absolutePos(BlockPos.ZERO).getX();
            h.assertTrue(result.success() && Math.abs(x - START_X - FAR) <= 8 && thrown.isEmpty() && c.work.items.countCarried(Items.ENDER_EYE) == eyes,
                    "At x " + x + ", thrown " + thrown.size() + ": " + result.message());
        });
    }
}
