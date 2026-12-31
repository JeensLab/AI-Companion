package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.EyeOfEnder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * «Веди к крепости» (walk_heading stronghold): he throws an eye of ender of his own, as a player does, and leads the player where
 * it flew. Here beside CompanionCourse, not in gametest/: the flat world of a GameTest has no stronghold, so the tests put a
 * point in the course's own search, and the second throw comes sooner than in a game (the arena is 128 blocks).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionEyeCourseTests {
    private static final int START_X = 20, LINE = 64, FAR = 80;

    /** Three eyes in his bag: one for the heading, one forty blocks on, one over the place, where it goes down; he stands over it. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void theEyeLeadsHimToTheStrongholdInThreeThrows(GameTestHelper h) {
        CompanionEntity c = arena(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 3));
        Set<UUID> thrown = new HashSet<>();
        h.onEachTick(() -> {
            player.teleportTo(c.getX() - 3, c.getY(), c.getZ());
            for (EyeOfEnder eye : h.getLevel().getEntitiesOfClass(EyeOfEnder.class, c.getBoundingBox().inflate(40))) thrown.add(eye.getUUID());
        });
        var accepted = CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0);
        h.assertTrue(accepted.success() && accepted.message().contains("к крепости"), "Not accepted: " + accepted.message());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            BlockPos at = c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO));
            CompanionActionResult result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult() + " at " + at.toShortString() + ", thrown " + thrown.size());
            h.assertTrue(result.success() && result.message().contains("под нами"), result.message());
            h.assertTrue(Math.hypot(at.getX() - (START_X + FAR), at.getZ() - LINE) <= 8, "Not over the place: " + at.toShortString());
            h.assertTrue(thrown.size() == 3, "Eyes thrown: " + thrown.size());
            // Four in five fall back: every one that did is in his bag again, none left lying.
            h.assertTrue(h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, c.getBoundingBox().inflate(100), item -> item.getItem().is(Items.ENDER_EYE)).isEmpty(),
                    "An eye of his was left lying; he carries " + c.work.items.countCarried(Items.ENDER_EYE));
        });
    }

    /** With no eye he does not start. With one that breaks in the air (one in five does) he stops at once and says where it flew. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 600)
    public static void hisOnlyEyeBrokenHeStopsAndSaysWhereItFlew(GameTestHelper h) {
        CompanionEntity c = arena(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var none = CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0);
        h.assertTrue(!none.success() && none.message().contains("Нет ока") && !c.isWorking(), "With no eye: " + none.message());
        c.setItem(0, new ItemStack(Items.ENDER_EYE));
        h.onEachTick(() -> h.getLevel().getEntitiesOfClass(EyeOfEnder.class, c.getBoundingBox().inflate(40), eye -> eye.tickCount > 20).forEach(Entity::discard));
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult());
            h.assertTrue(!result.success() && result.message().contains("разбилось") && result.message().contains("восток"), result.message());
        });
    }

    /**
     * His one eye flew east and broke; off that line and ordered again with none: he says at once he has no eye, leads by
     * what he remembers, and names the side the eye flew, not the side of the point he walks to (from here that is north).
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void withNoEyeLeftHeSaysSoAndNamesWhereItFlew(GameTestHelper h) {
        CompanionEntity c = arena(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.work.course.under.place = h.absolutePos(new BlockPos(START_X + FAR, 0, LINE));
        c.setItem(0, new ItemStack(Items.ENDER_EYE));
        h.onEachTick(() -> {
            player.teleportTo(c.getX() - 3, c.getY(), c.getZ());
            h.getLevel().getEntitiesOfClass(EyeOfEnder.class, c.getBoundingBox().inflate(40), eye -> eye.tickCount > 20).forEach(Entity::discard);
        });
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long[] id = {c.activeWorkId()};
        String[] atOrder = {null};
        h.succeedWhen(() -> {
            CompanionActionResult result = c.workResult(id[0]);
            h.assertTrue(result != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult());
            if (atOrder[0] == null) {
                BlockPos aside = h.absolutePos(new BlockPos(START_X + 36, 2, LINE + 14));
                c.teleportTo(aside.getX() + .5, aside.getY(), aside.getZ() + .5);
                var order = CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0);
                atOrder[0] = order.success() ? c.autonomyLine() : "refused: " + order.message();
                id[0] = c.activeWorkId();
                h.fail("Ordered again");
            }
            h.assertTrue(atOrder[0].contains("Очей Края у меня нет") && atOrder[0].contains("на восток"), "Said at the order: " + atOrder[0]);
            h.assertTrue(!result.success() && result.message().contains("Летело на восток"), result.message());
        });
    }

    /** «Стоп» while his eye is in the air: it is still his, and he picks it up where it falls (four in five do). */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 800)
    public static void hisEyeInTheAirAtStopIsPickedUpAllTheSame(GameTestHelper h) {
        CompanionEntity c = arena(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.setItem(0, new ItemStack(Items.ENDER_EYE));
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0).success(), "Not accepted: " + c.getLastTaskResult());
        boolean[] stopped = {false};
        h.onEachTick(() -> {
            if (stopped[0] || h.getLevel().getEntitiesOfClass(EyeOfEnder.class, c.getBoundingBox().inflate(40), eye -> eye.tickCount > 20).isEmpty()) return;
            stopped[0] = true;
            CompanionEvents.executeAction(player, "stop", "", 1);
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0] && !c.isWorking(), "Not stopped yet: " + c.getLastTaskResult());
            h.assertTrue(h.getLevel().getEntitiesOfClass(EyeOfEnder.class, c.getBoundingBox().inflate(40)).isEmpty(), "The eye is still in the air");
            h.assertTrue(h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, c.getBoundingBox().inflate(100), item -> item.getItem().is(Items.ENDER_EYE)).isEmpty(),
                    "His eye was left lying after «стоп»");
        });
    }

    /** «Стоп» while his eye is in the air and another order at once (he walks north, away from it): the eye is his all the same. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 800)
    public static void hisEyeInTheAirAtStopAndANewOrderIsPickedUpAllTheSame(GameTestHelper h) {
        CompanionEntity c = arena(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.setItem(0, new ItemStack(Items.ENDER_EYE));
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long[] walk = {0};
        h.onEachTick(() -> {
            player.teleportTo(c.getX() - 3, c.getY(), c.getZ());
            if (walk[0] != 0 || h.getLevel().getEntitiesOfClass(EyeOfEnder.class, c.getBoundingBox().inflate(40), eye -> eye.tickCount > 20).isEmpty()) return;
            CompanionEvents.executeAction(player, "stop", "", 1);
            var north = CompanionEvents.executeAction(player, "walk_heading", "north", 30);
            h.assertTrue(north.success(), "The walk north is not accepted: " + north.message());
            walk[0] = c.activeWorkId();
        });
        h.succeedWhen(() -> {
            h.assertTrue(walk[0] != 0 && c.workResult(walk[0]) != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult());
            h.assertTrue(h.getLevel().getEntitiesOfClass(EyeOfEnder.class, c.getBoundingBox().inflate(60)).isEmpty(), "The eye is still in the air");
            h.assertTrue(h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, c.getBoundingBox().inflate(100), item -> item.getItem().is(Items.ENDER_EYE)).isEmpty(),
                    "His eye was left lying after «стоп» and a new order");
        });
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 500)
    public static void hisEyeInTheWaterIsRecoveredBeforeHeWalksOn(GameTestHelper h) {
        eyeByRiver(h, true, false);
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 500)
    public static void hisEyeAcrossTheRiverIsRecoveredBeforeHeWalksOn(GameTestHelper h) {
        eyeByRiver(h, false, false);
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 500)
    public static void aPlayersFreshDropDoesNotReplaceHisEyeInTheRiver(GameTestHelper h) {
        eyeByRiver(h, true, true);
    }

    /** His only eye lands on the riverbed or on the opposite bank. Keep the real throw, take the game's random break out of the scene. */
    private static void eyeByRiver(GameTestHelper h, boolean submerged, boolean otherEye) {
        CompanionEntity c = arena(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        for (int x = START_X - 6; x <= START_X + 18; x++) for (int z = LINE - 12; z <= LINE + 12; z++)
            for (int y = 2; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), x >= START_X + 3 && x <= START_X + 11 ? Blocks.WATER : Blocks.STONE);
        c.setPos(c.getX(), c.getY() + 3, c.getZ());
        player.teleportTo(player.getX(), c.getY(), player.getZ());
        c.setItem(0, new ItemStack(Items.ENDER_EYE));
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        ItemEntity[] drop = {null}, other = {null};
        boolean[] swam = {false};
        h.onEachTick(() -> {
            player.teleportTo(c.getX() - 3, c.getY(), c.getZ());
            if (c.isInWater()) swam[0] = true;
            if (drop[0] != null) return;
            for (EyeOfEnder eye : h.getLevel().getEntitiesOfClass(EyeOfEnder.class, c.getBoundingBox().inflate(40), e -> e.tickCount > 20)) {
                BlockPos at = h.absolutePos(new BlockPos(START_X + (submerged ? 10 : 13), submerged ? 2 : 5, LINE));
                if (otherEye) {
                    // The player's item is born first in the same tick. Keep the two drops from merging.
                    other[0] = new ItemEntity(h.getLevel(), at.getX() + .5, at.getY() + .1, at.getZ() + 1.5,
                            new ItemStack(Items.ENDER_EYE), 0, 0, 0);
                    other[0].setThrower(player);
                    other[0].setNeverPickUp();
                    h.getLevel().addFreshEntity(other[0]);
                }
                eye.setPos(at.getX() + .5, at.getY() + .1, at.getZ() + .5);
                drop[0] = new ItemEntity(h.getLevel(), eye.getX(), eye.getY(), eye.getZ(), eye.getItem().copyWithCount(1), 0, 0, 0);
                h.getLevel().addFreshEntity(drop[0]);
                eye.discard();
                break;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(drop[0] != null, "No throw");
            if (otherEye && (CompanionLoot.harvestedBy(other[0], c) || other[0].isRemoved())) h.fail("Claimed the player's eye");
            if (c.workResult(id) != null) h.fail("Walk ended before pickup: " + c.workResult(id).message());
            h.assertTrue(swam[0] && drop[0].isRemoved() && c.work.items.countCarried(Items.ENDER_EYE) == 1,
                    "Eye not recovered by swimming: " + c.blockPosition() + " " + drop[0].position());
            h.assertTrue(c.activeWorkId() == id && c.getX() > h.absolutePos(new BlockPos(START_X + 15, 5, LINE)).getX(),
                    "Did not resume the same walk after pickup: " + c.blockPosition());
        });
    }

    /**
     * His only eye falls on the leaves of a tree, six blocks over his head: he does not go up for it (nor down a pit:
     * in game he went down a cave after one), it is not claimed as his pickup, and he says he could not take it.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 800)
    public static void anEyeFallenOutOfHandIsLeftWhereItLies(GameTestHelper h) {
        CompanionEntity c = arena(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
        for (int x = START_X + 8; x <= START_X + 16; x++) for (int z = LINE - 4; z <= LINE + 4; z++) h.setBlock(new BlockPos(x, 8, z), leaves);
        c.setItem(0, new ItemStack(Items.ENDER_EYE));
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        boolean[] said = {false};
        h.onEachTick(() -> said[0] |= c.autonomyLine().contains("Моё око упало"));
        h.succeedWhen(() -> {
            CompanionActionResult result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult());
            var lying = h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, c.getBoundingBox().inflate(40), item -> item.getItem().is(Items.ENDER_EYE));
            h.assertTrue(lying.stream().noneMatch(item -> item.getPersistentData().contains("aicompanion:harvester")), "The eye on the leaves was claimed for his pickup");
            h.assertTrue(lying.isEmpty() || said[0], "Said nothing about his eye up on the leaves");
            h.assertTrue(!result.success() && result.message().contains(lying.isEmpty() ? "разбилось" : "подобрать не смог") && result.message().contains("восток"), result.message());
        });
    }

    /** «Стой» on the way after two throws, then «продолжай»: the walk goes on to the place, and no eye is spent on finding it anew. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void stoppedOnTheWayHeGoesOnWithoutThrowingAnew(GameTestHelper h) {
        CompanionEntity c = arena(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        // One place whereever it is asked from, as in the game; on this companion, the finder is shared by the scenes running at once.
        c.work.course.under.place = h.absolutePos(new BlockPos(START_X + FAR, 0, LINE));
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 8));
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long[] id = {c.activeWorkId()};
        int[] left = {-1};
        h.onEachTick(() -> {
            player.teleportTo(c.getX(), c.getY(), c.getZ());
            if (left[0] >= 0 || c.getX() - h.absolutePos(BlockPos.ZERO).getX() < START_X + 60) return;
            CompanionEvents.executeAction(player, "stop", "", 1);
            left[0] = c.work.items.countCarried(Items.ENDER_EYE);
            var again = CompanionEvents.executeAction(player, "goal_resume", "", 1);
            h.assertTrue(again.success(), "«Продолжай»: " + again.message());
            id[0] = c.activeWorkId();
        });
        h.succeedWhen(() -> {
            h.assertTrue(left[0] >= 0, "Not stopped yet");
            CompanionActionResult result = c.workResult(id[0]);
            h.assertTrue(result != null && !c.isWorking() && result.success(), "Still walking: " + c.getLastTaskResult());
            h.assertTrue(c.work.items.countCarried(Items.ENDER_EYE) >= left[0] - 1, "More than the one eye over the place was spent after «продолжай»: " + left[0] + " -> " + c.work.items.countCarried(Items.ENDER_EYE));
        });
    }

    /** «Стой» after one throw, then the order again: the flight is remembered, no eye is thrown anew before the second is due. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void orderedAgainAfterOneThrowHeGoesByItsFlight(GameTestHelper h) {
        CompanionEntity c = arena(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.work.course.under.place = h.absolutePos(new BlockPos(START_X + FAR, 0, LINE));
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 8));
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long[] id = {c.activeWorkId()};
        Set<UUID> thrown = new HashSet<>();
        boolean[] stopped = {false};
        h.onEachTick(() -> {
            player.teleportTo(c.getX() - 3, c.getY(), c.getZ());
            for (EyeOfEnder eye : h.getLevel().getEntitiesOfClass(EyeOfEnder.class, c.getBoundingBox().inflate(40))) thrown.add(eye.getUUID());
            if (stopped[0] || c.getX() - h.absolutePos(BlockPos.ZERO).getX() < START_X + 16) return;
            stopped[0] = true;
            CompanionEvents.executeAction(player, "stop", "", 1);
            var again = CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0);
            h.assertTrue(again.success(), "Not accepted again: " + again.message());
            id[0] = c.activeWorkId();
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0], "Not stopped yet");
            CompanionActionResult result = c.workResult(id[0]);
            h.assertTrue(result != null && !c.isWorking() && result.success(), "Still walking: " + c.getLastTaskResult());
            h.assertTrue(thrown.size() == 3, "Eyes thrown: " + thrown.size());
        });
    }

    /**
     * «Стой» after the first throw and «продолжай», the stronghold nearer to it than the second throw is taken (ticket 308): the
     * second eye is thrown at the place, as without the stop, not past it.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void stoppedShortOfANearPlaceHeThrowsTheSecondEyeThere(GameTestHelper h) {
        CompanionEntity c = arena(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.work.course.under.place = h.absolutePos(new BlockPos(START_X + 24, 0, LINE));
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 8));
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long[] id = {c.activeWorkId()};
        Set<UUID> thrown = new HashSet<>();
        int[] second = {0};
        boolean[] stopped = {false};
        h.onEachTick(() -> {
            player.teleportTo(c.getX() - 3, c.getY(), c.getZ());
            int x = c.blockPosition().getX() - h.absolutePos(BlockPos.ZERO).getX();
            for (EyeOfEnder eye : h.getLevel().getEntitiesOfClass(EyeOfEnder.class, c.getBoundingBox().inflate(40)))
                if (thrown.add(eye.getUUID()) && thrown.size() == 2) second[0] = x;
            if (stopped[0] || x < START_X + 8) return;
            stopped[0] = true;
            CompanionEvents.executeAction(player, "stop", "", 1);
            var again = CompanionEvents.executeAction(player, "goal_resume", "", 1);
            h.assertTrue(again.success(), "«Продолжай»: " + again.message());
            id[0] = c.activeWorkId();
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0], "Not stopped yet");
            CompanionActionResult result = c.workResult(id[0]);
            h.assertTrue(result != null && !c.isWorking() && result.success(), "Still walking: " + c.getLastTaskResult());
            h.assertTrue(second[0] <= START_X + 28 && thrown.size() == 2, "Second eye at x " + second[0] + " of " + (START_X + 24) + ", thrown " + thrown.size());
        });
    }

    /** The same stop with no eye left: he walks on past the place, or the spot he stops at would tell it by one eye. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void withNoEyeLeftHeDoesNotStopAtANearPlace(GameTestHelper h) {
        CompanionEntity c = arena(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.work.course.under.place = h.absolutePos(new BlockPos(START_X + 24, 0, LINE));
        c.setItem(0, new ItemStack(Items.ENDER_EYE, 8));
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0).success(), "Not accepted: " + c.getLastTaskResult());
        long[] id = {c.activeWorkId()};
        boolean[] stopped = {false};
        h.onEachTick(() -> {
            player.teleportTo(c.getX() - 3, c.getY(), c.getZ());
            // He passes that line on his way to the fallen eye too: it is picked up first, then taken from him.
            if (stopped[0] || c.work.course.eyes.flying != null || c.work.course.eyes.picking || c.blockPosition().getX() - h.absolutePos(BlockPos.ZERO).getX() < START_X + 8) return;
            stopped[0] = true;
            CompanionEvents.executeAction(player, "stop", "", 1);
            c.companionInventory.replaceAll(stack -> stack.is(Items.ENDER_EYE) ? ItemStack.EMPTY : stack);
            if (c.getMainHandItem().is(Items.ENDER_EYE)) c.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            var again = CompanionEvents.executeAction(player, "goal_resume", "", 1);
            h.assertTrue(again.success(), "«Продолжай»: " + again.message());
            id[0] = c.activeWorkId();
        });
        h.succeedWhen(() -> {
            CompanionActionResult result = stopped[0] ? c.workResult(id[0]) : null;
            h.assertTrue(result != null && !c.isWorking() && !result.success() && result.message().contains("по одному броску не понять"), "Still walking: " + c.getLastTaskResult());
            int x = c.blockPosition().getX() - h.absolutePos(BlockPos.ZERO).getX();
            h.assertTrue(x > START_X + 32, "He stopped at x " + x + ", the place is at " + (START_X + 24));
        });
    }

    /** His eye fell on a height with steps up to it (game 26.12: a hill by the shore, eleven up): he walks up for it. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1200)
    public static void anEyeUpAHillIsWalkedUpFor(GameTestHelper h) {
        CompanionEntity c = arena(h);
        for (int step = 1; step <= 9; step++) for (int z = LINE + 3; z <= LINE + 7; z++)
            for (int x = START_X + 2 + step; x <= START_X + 16; x++) h.setBlock(new BlockPos(x, 1 + step, z), Blocks.STONE);
        eyeLands(h, c, new BlockPos(START_X + 14, 11, LINE + 5));
    }

    /** His eye sank in deep water and floats up longer than it is waited for on land (game 26.12): he waits and swims for it. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1500)
    public static void anEyeRisingFromDeepWaterIsWaitedFor(GameTestHelper h) {
        CompanionEntity c = arena(h);
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        for (int x = START_X - 6; x <= START_X + 20; x++) for (int z = LINE - 8; z <= LINE + 8; z++)
            for (int y = 2; y <= 8; y++) h.setBlock(new BlockPos(x, y, z), x >= START_X + 3 && x <= START_X + 14 && Math.abs(z - LINE) <= 5 ? Blocks.WATER : Blocks.STONE);
        c.setPos(c.getX(), c.getY() + 7, c.getZ());
        player.teleportTo(player.getX(), c.getY(), player.getZ());
        eyeLands(h, c, new BlockPos(START_X + 12, 2, LINE));
    }

    /** His one eye thrown for real, then put to lie at this place: it must end up in his bag. */
    private static void eyeLands(GameTestHelper h, CompanionEntity c, BlockPos where) {
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.setItem(0, new ItemStack(Items.ENDER_EYE));
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0).success(), "Not accepted: " + c.getLastTaskResult());
        ItemEntity[] drop = {null};
        h.onEachTick(() -> {
            player.teleportTo(c.getX() - 3, c.getY(), c.getZ());
            if (drop[0] != null) return;
            for (EyeOfEnder eye : h.getLevel().getEntitiesOfClass(EyeOfEnder.class, c.getBoundingBox().inflate(40), e -> e.tickCount > 20)) {
                BlockPos at = h.absolutePos(where);
                eye.setPos(at.getX() + .5, at.getY() + .1, at.getZ() + .5);
                drop[0] = new ItemEntity(h.getLevel(), eye.getX(), eye.getY(), eye.getZ(), eye.getItem().copyWithCount(1), 0, 0, 0);
                h.getLevel().addFreshEntity(drop[0]);
                eye.discard();
                break;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(drop[0] != null, "No throw");
            h.assertTrue(drop[0].isRemoved() && c.work.items.countCarried(Items.ENDER_EYE) == 1,
                    "His eye was not picked up: " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)) + ", " + c.getLastTaskResult());
        });
    }

    /** A stone floor over bedrock with a bedrock border; he stands at (START_X, 2, LINE), the player behind him; the stronghold is FAR blocks east of where it is asked for. */
    private static CompanionEntity arena(GameTestHelper h) {
        CompanionCourse.stronghold = (level, from) -> level.dimension() == Level.OVERWORLD ? from.offset(FAR, 0, 0) : null;
        CompanionCourse.secondThrow = 40;
        for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            boolean border = x == 0 || x == 127 || z == 0 || z == 127;
            h.setBlock(new BlockPos(x, 1, z), border ? Blocks.BEDROCK : Blocks.STONE);
            if (border) for (int y = 2; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), START_X, 2, LINE);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(START_X - 3, 2, LINE));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(60);
        return companion;
    }
}
