package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Past the last eye of «веди к крепости» (CompanionStronghold): stairs down to the End's stronghold and the walk to the portal's room. The
 * world of a GameTest has no stronghold: the scene is a hill of stone with rooms of stone brick in it, put in as the game's map tells them.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionStrongholdTests {
    /** The hill: from X0 to X1 along x, Z0 to Z1 along z, its top at TOP; the floor of the rooms at FLOOR. */
    private static final int X0 = 6, X1 = 66, Z0 = 44, Z1 = 84, TOP = 30, FLOOR = 6, LINE = 64;

    /** The eye has gone into the ground: he cuts stairs down to the hall under it, unhurt, and leads on to the portal's room. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 6000)
    public static void fromTheLastEyeHeDigsDownAndLeadsToThePortal(GameTestHelper h) {
        CompanionEntity c = hill(h);
        c.setItem(0, new ItemStack(Items.ENDER_EYE));
        c.setItem(1, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(2, new ItemStack(Items.STONE_PICKAXE));
        c.work.course.under.place = h.absolutePos(new BlockPos(24, 0, LINE));
        c.work.course.under.arena = rooms(h);
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(result.success() && result.message().contains("комната портала"), result.message() + " at " + at(h, c));
            h.assertTrue(at(h, c).getX() >= 47 && at(h, c).getY() == FLOOR + 1, "Not in the portal's room: " + at(h, c).toShortString());
            h.assertTrue(c.getHealth() == c.getMaxHealth(), "Hurt on the way: " + c.getHealth());
            h.assertTrue(!c.work.mine.exists(), "The record of his diamond mine was written over");
        });
    }

    /** «Стой» on the stairs and again in the halls: «продолжай» goes on from there, no eye thrown anew. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void stoppedOnTheStairsAndInTheHallsHeGoesOn(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        long[] id = {lead(h, c, "stronghold")};
        int[] stage = {0};
        h.onEachTick(() -> {
            int y = at(h, c).getY();
            boolean hall = y == FLOOR + 1 && at(h, c).getX() > 30;
            if (stage[0] == 0 && y <= TOP - 8 || stage[0] == 2 && hall) {
                CompanionEvents.executeAction(owner(h, c), "stop", "", 1);
                h.assertTrue(!c.isWorking(), "Still working after «стой»");
                stage[0]++;
            } else if (stage[0] == 1 || stage[0] == 3) {
                var back = CompanionEvents.executeAction(owner(h, c), "goal_resume", "", 1);
                h.assertTrue(back.success(), "«Продолжай» at stage " + stage[0] + ": " + back.message() + " at " + at(h, c).toShortString());
                id[0] = c.activeWorkId();
                stage[0]++;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(stage[0] == 4, "Not stopped twice yet: " + stage[0]);
            arrived(h, c, id[0]);
        });
    }

    /** The world saved and loaded with him half way down and no eye left: «продолжай» goes on from there. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void reloadedOnTheStairsHeGoesOnWithoutAnEye(GameTestHelper h) {
        CompanionEntity[] c = {ready(h, 1)};
        ServerPlayer player = owner(h, c[0]);
        var order = CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0);
        h.assertTrue(order.success(), "Not accepted: " + order.message());
        long[] id = {c[0].activeWorkId()};
        boolean[] reloaded = {false};
        h.onEachTick(() -> {
            player.teleportTo(c[0].getX(), c[0].getY(), c[0].getZ());
            if (reloaded[0] || at(h, c[0]).getY() > TOP - 8) return;
            reloaded[0] = true;
            var tag = c[0].saveWithoutId(new net.minecraft.nbt.CompoundTag());
            var old = c[0];
            old.discard();
            var next = AICompanionMod.COMPANION.get().create(h.getLevel());
            next.load(tag);
            h.getLevel().addFreshEntity(next);
            player.getPersistentData().putUUID("aicompanion:canonical_companion", next.getUUID());
            next.work.course.under.place = old.work.course.under.place;
            next.work.course.under.arena = old.work.course.under.arena;
            c[0] = next;
            var again = CompanionEvents.executeAction(player, "goal_resume", "", 1);
            h.assertTrue(again.success(), "Not accepted after the load: " + again.message() + " at " + at(h, next).toShortString());
            id[0] = next.activeWorkId();
        });
        h.succeedWhen(() -> {
            h.assertTrue(reloaded[0], "Not loaded anew yet");
            arrived(h, c[0], id[0]);
        });
    }

    /** Pockets of lava and water in the rock, a cave under him and gravel: unhurt all the way down. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void lavaWaterACaveAndGravelOnTheWayDownDoNotHurtHim(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        c.setItem(3, new ItemStack(Items.COBBLESTONE, 64));
        for (int x = X0 + 2; x < X1 - 2; x++) for (int z = Z0 + 2; z < Z1 - 2; z++) {
            if (x % 6 == 2 && z % 5 == 1) set(h, x, 25, z, Blocks.LAVA);
            if (x % 6 == 5 && z % 5 == 3) set(h, x, 20, z, Blocks.WATER);
            if (x % 4 == 1 && z % 3 == 0) set(h, x, 15, z, Blocks.GRAVEL);
        }
        for (int x = 25; x <= 31; x++) for (int z = LINE - 3; z <= LINE + 3; z++) for (int y = 14; y <= 22; y++) set(h, x, y, z, Blocks.AIR);
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> arrived(h, c, id));
    }

    /** Silverfish in the rock on the way (the infested stone of the mountains): he gets down all the same, alive. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void silverfishInTheRockDoNotStopHim(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        c.setItem(3, new ItemStack(Items.STONE_SWORD));
        for (int x = X0 + 2; x < X1 - 2; x++) for (int z = Z0 + 2; z < Z1 - 2; z++)
            if ((x + z) % 3 == 0) for (int y : new int[]{24, 18, 12}) set(h, x, y, z, Blocks.INFESTED_STONE);
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(result.success() && result.message().contains("комната портала"), result.message() + " at " + at(h, c));
            h.assertTrue(c.isAlive(), "Died on the way");
        });
    }

    /** In the halls too: a player who falls behind again and again is told about by the model once. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void aPlayerFallingBehindInTheHallsIsToldAboutOnce(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        BlockPos in = h.absolutePos(new BlockPos(20, FLOOR + 1, LINE));
        c.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        ServerPlayer player = owner(h, c);
        player.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0);
        // Model lines, times left behind, ticks waited for, ticks by him.
        int[] heard = {c.socialSequence(), 0, 0, 0, 0};
        h.onEachTick(() -> {
            if (c.socialSequence() != heard[0]) {
                heard[0] = c.socialSequence();
                if (c.socialObservation().contains("отстал")) heard[1]++;
            }
            if (heard[2] >= 3) return;
            if (player.distanceTo(c) > 20) {
                if (++heard[3] < 30) return;
                player.teleportTo(c.getX(), c.getY(), c.getZ());
                heard[4] = 1;
            } else if (heard[4] > 0 && ++heard[4] > 5) {
                player.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
                heard[2]++; heard[3] = heard[4] = 0;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(heard[2] == 3, "Left behind " + heard[2] + " times, at " + at(h, c).toShortString() + " " + c.getLastTaskResult());
            h.assertTrue(heard[1] == 1, "Lines of the model: " + heard[1]);
        });
    }

    /** Ordered with him in the portal's room already: said at once, not stood out. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1500)
    public static void orderedInThePortalRoomHeSaysSo(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        BlockPos in = h.absolutePos(new BlockPos(53, FLOOR + 1, LINE));
        c.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        long id = lead(h, c, "stronghold");
        h.runAfterDelay(20, () -> {
            arrived(h, c, id);
            h.succeed();
        });
    }

    /** No hall leads to the portal's room, which lies lower: stairs through the rock to it. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void aPortalRoomWithNoHallToItIsDugTo(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        var portal = c.work.course.under.arena.get(2);
        for (int x = 18; x <= 45; x++) for (int z = LINE - 4; z <= LINE + 4; z++) for (int y = FLOOR; y <= FLOOR + 5; y++) set(h, x, y, z, Blocks.STONE);
        for (int z = LINE - 1; z <= LINE + 1; z++) for (int y = FLOOR + 1; y <= FLOOR + 4; y++) set(h, 46, y, z, Blocks.STONE_BRICKS);
        var hall = room(h, 18, 30, false, 18);
        c.work.course.under.arena = List.of(hall, portal);
        BlockPos in = h.absolutePos(new BlockPos(24, 19, LINE));
        c.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> arrived(h, c, id));
    }

    /** A lake over the place, he stands on the far shore: the stairs begin where he stands, he is not sent back over the water. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void fromTheShoreOfALakeOverThePlaceHeDigsThere(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        for (int x = 10; x <= 38; x++) for (int z = Z0 + 1; z < Z1; z++) for (int y = TOP - 2; y <= TOP; y++) set(h, x, y, z, Blocks.WATER);
        BlockPos in = h.absolutePos(new BlockPos(63, TOP + 1, LINE));
        c.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        c.work.course.memory.found(h.getLevel(), c.work.course.under.place, true);
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> arrived(h, c, id));
    }

    /**
     * The sea over the place and a desert round it (game 26.12: an island of sand right over the portal's room): he leads to sand far
     * enough from the water and cuts down through sand and sandstone, the sea left where it is.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void underTheSeaOffADesertShoreHeDigsFromDryLand(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        for (int x = X0; x <= X1; x++) for (int z = Z0; z <= Z1; z++) for (int y = TOP - 6; y <= TOP; y++) {
            boolean rim = x == X0 || x == X1 || z == Z0 || z == Z1;
            Block block = y > TOP - 3 ? x < 40 && !rim ? Blocks.WATER : Blocks.SAND : Blocks.SANDSTONE;
            set(h, x, y, z, block);
        }
        BlockPos in = h.absolutePos(new BlockPos(43, TOP + 1, LINE));
        c.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        c.work.course.memory.found(h.getLevel(), c.work.course.under.place, true);
        long water = water(h);
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> {
            arrived(h, c, id);
            h.assertTrue(water(h) >= water, "The sea ran into his way: " + water(h) + " of " + water);
        });
    }

    /** Nowhere to begin anywhere about (a pad of planks high up): he says what ground he needs, not the same words over again. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1500)
    public static void withNowhereToDigHeSaysSo(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        for (int x = 20; x <= 28; x++) for (int z = LINE - 4; z <= LINE + 4; z++) set(h, x, TOP + 40, z, Blocks.OAK_PLANKS);
        BlockPos in = h.absolutePos(new BlockPos(24, TOP + 41, LINE));
        c.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        c.work.course.memory.found(h.getLevel(), c.work.course.under.place, true);
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(!result.success() && result.message().contains("копать неоткуда"), result.message());
        });
    }

    /**
     * Ticket 459: the only pickaxe breaks on the stairs with cobblestone and logs in the bag. He makes a stone one where he stands and goes on,
     * the bench taken up again.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void aPickaxeBrokenOnTheStairsIsMadeAnew(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        ItemStack worn = new ItemStack(Items.STONE_PICKAXE);
        worn.setDamageValue(worn.getMaxDamage() - 6);
        c.setItem(1, worn);
        c.setItem(2, new ItemStack(Items.COBBLESTONE, 16));
        c.setItem(3, new ItemStack(Items.BIRCH_LOG, 4));
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> {
            arrived(h, c, id);
            benchTaken(h, c);
        });
    }

    /** No pickaxe at all and no cell left but for junk: the junk makes room, the pickaxe is made and the stairs begin. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void withAFullBagAndNoPickaxeHeMakesOneFirst(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        c.setItem(1, new ItemStack(Items.COBBLESTONE, 64));
        c.setItem(2, new ItemStack(Items.BIRCH_LOG, 9));
        for (int slot = 3; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.ROTTEN_FLESH, 64));
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> {
            arrived(h, c, id);
            benchTaken(h, c);
        });
    }

    /** Logs and no stone: nothing to make a pickaxe of, so he asks for one and spends nothing. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1500)
    public static void withNothingToMakeAPickaxeOfHeAsksForOne(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        c.setItem(1, new ItemStack(Items.BIRCH_LOG, 9));
        c.setItem(2, ItemStack.EMPTY);
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(result.message().contains("дай каменную кирку"), result.message());
            h.assertTrue(CompanionTools.count(c, net.minecraft.tags.ItemTags.LOGS) == 9, "Logs spent for nothing");
        });
    }

    /** One log is six planks short of nothing: a bench and sticks take six, a log gives four (review of ticket 459). */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1500)
    public static void oneLogIsNoPickaxeSoHeAsksForOne(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        c.setItem(1, new ItemStack(Items.COBBLESTONE, 16));
        c.setItem(2, new ItemStack(Items.BIRCH_LOG));
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(result.message().contains("дай каменную кирку"), result.message());
            h.assertTrue(CompanionTools.count(c, net.minecraft.tags.ItemTags.LOGS) == 1, "The log spent for nothing");
        });
    }

    /** Taken off the bench before it is up (a fight): he walks back for it, then digs. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void takenOffHisBenchHeWalksBackForIt(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        c.setItem(1, new ItemStack(Items.COBBLESTONE, 16));
        c.setItem(2, new ItemStack(Items.BIRCH_LOG, 4));
        long id = lead(h, c, "stronghold");
        boolean[] off = {false};
        h.onEachTick(() -> {
            if (off[0]) return;
            for (BlockPos pos : BlockPos.betweenClosed(c.blockPosition().offset(-4, -2, -4), c.blockPosition().offset(4, 2, 4))) {
                if (!h.getLevel().getBlockState(pos).is(Blocks.CRAFTING_TABLE)) continue;
                off[0] = true;
                BlockPos away = pos.offset(7, 0, 0);
                c.teleportTo(away.getX() + .5, h.absolutePos(new BlockPos(0, TOP + 1, 0)).getY(), away.getZ() + .5);
                return;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(off[0], "No bench yet");
            arrived(h, c, id);
            benchTaken(h, c);
        });
    }

    /** The bench he set down is in his bag again and none stands in the hill. */
    private static void benchTaken(GameTestHelper h, CompanionEntity c) {
        for (int x = X0; x <= X1; x++) for (int z = Z0; z <= Z1; z++) for (int y = 0; y <= TOP + 3; y++)
            h.assertTrue(!h.getLevel().getBlockState(h.absolutePos(new BlockPos(x, y, z))).is(Blocks.CRAFTING_TABLE), "A bench left at " + x + " " + y + " " + z);
        h.assertTrue(c.work.items.countCarried(Items.CRAFTING_TABLE) == 1, "Not one bench in the bag: " + c.getStoredItemsSummary());
    }

    private static long water(GameTestHelper h) {
        long n = 0;
        for (int x = X0; x <= X1; x++) for (int z = Z0; z <= Z1; z++) for (int y = TOP - 2; y <= TOP; y++)
            if (h.getLevel().getBlockState(h.absolutePos(new BlockPos(x, y, z))).is(Blocks.WATER)) n++;
        return n;
    }

    /** Gravel over the way with lava behind it, row by row: what would let the lava in stays. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 9000)
    public static void gravelWithLavaBehindItIsLeft(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        c.setItem(3, new ItemStack(Items.COBBLESTONE, 64));
        for (int x = X0 + 2; x < X1 - 2; x++) for (int z = Z0 + 2; z < Z1 - 2; z++) for (int y : new int[]{26, 22, 18}) {
            if (x % 3 == 0 && z % 9 != 0) set(h, x, y, z, Blocks.GRAVEL);
            if (x % 3 == 1 && z % 9 != 0) set(h, x, y, z, Blocks.LAVA);
        }
        unburnt(h, c, lead(h, c, "stronghold"));
    }

    /** A desert with lava standing in its sand all round the start: not a block taken from beside it. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 9000)
    public static void sandWithLavaBesideItIsLeft(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        c.setItem(3, new ItemStack(Items.COBBLESTONE, 64));
        for (int x = X0; x <= X1; x++) for (int z = Z0; z <= Z1; z++) {
            for (int y = TOP - 7; y <= TOP; y++) set(h, x, y, z, Blocks.SAND);
            int off = Math.max(Math.abs(x - 24), Math.abs(z - LINE));
            if (off == 7 || off == 8) for (int y = TOP - 6; y <= TOP - 1; y++) set(h, x, y, z, (x + z) % 2 == 0 ? Blocks.LAVA : Blocks.SAND);
        }
        unburnt(h, c, lead(h, c, "stronghold"));
    }

    /** Never hurt, whether he gets there or says he cannot. */
    private static void unburnt(GameTestHelper h, CompanionEntity c, long id) {
        float[] least = {c.getMaxHealth()};
        h.onEachTick(() -> least[0] = Math.min(least[0], c.getHealth()));
        h.succeedWhen(() -> {
            finished(h, c, id);
            h.assertTrue(c.isAlive() && least[0] == c.getMaxHealth(), "Hurt: " + least[0] + " at " + at(h, c).toShortString());
        });
    }

    /** Pockets of gravel in the hill: the next step is picked once what was over the last one has come down. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 9000)
    public static void gravelStillFallingIsWaitedFor(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        for (int cy : new int[]{24, 15}) for (int cx = X0 + 8; cx < X1 - 6; cx += 9) for (int cz = Z0 + 6; cz < Z1 - 4; cz += 9)
            for (int dx = -3; dx <= 3; dx++) for (int dy = -2; dy <= 2; dy++) for (int dz = -3; dz <= 3; dz++)
                if (dx * dx + dy * dy + dz * dz <= 9) set(h, cx + dx, cy + dy, cz + dz, Blocks.GRAVEL);
        unburnt(h, c, lead(h, c, "stronghold"));
    }

    /** Water over the whole hill top but where he stands on planks, with rock shelves he cannot climb: one line about leading to dry land. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 12000)
    public static void placesOutOfReachAreSpokenOfOnce(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        for (int x = X0; x <= X1; x++) for (int z = Z0; z <= Z1; z++) {
            boolean rim = x == X0 || x == X1 || z == Z0 || z == Z1;
            set(h, x, TOP, z, rim ? Blocks.STONE_BRICKS : Blocks.WATER);
            if (rim) set(h, x, TOP + 1, z, Blocks.STONE_BRICKS);
        }
        for (int x : new int[]{30, 34, 38, 42, 46, 50, 54}) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            for (int y = TOP; y <= TOP + 9; y++) set(h, x + dx, y, LINE + (x % 8 == 6 ? 8 : -8) + dz, Blocks.STONE);
        for (int x = 9; x <= 11; x++) for (int z = LINE - 1; z <= LINE + 1; z++) set(h, x, TOP, z, Blocks.OAK_PLANKS);
        stand(h, c, 10, TOP + 1);
        int[] seq = {c.socialSequence(), 0};
        h.onEachTick(() -> {
            if (c.socialSequence() == seq[0]) return;
            seq[0] = c.socialSequence();
            if (c.socialObservation().contains("копать начну")) seq[1]++;
        });
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(seq[1] == 1, "Said " + seq[1] + " times: " + result.message());
        });
    }

    /** No dry ground within reach of the sea over the place: led to land farther off and told again, he digs there, not goes back. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 12000)
    public static void ledToLandFarOffHeDigsThere(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        c.setItem(3, new ItemStack(Items.COBBLESTONE, 64));
        for (int x = X0; x <= 112; x++) for (int z = Z0; z <= Z1; z++) {
            boolean rim = x == X0 || x == 112 || z == Z0 || z == Z1;
            for (int y = x > X1 ? 0 : TOP - 1; y <= TOP; y++) set(h, x, y, z, rim ? Blocks.STONE_BRICKS : x < 92 && y > TOP - 2 ? Blocks.WATER : Blocks.STONE);
            if (rim) set(h, x, TOP + 1, z, Blocks.STONE_BRICKS);
        }
        // He is at the place itself, on a plank in the sea: nothing to begin on within sixty-four blocks.
        set(h, 24, TOP, LINE, Blocks.OAK_PLANKS);
        stand(h, c, 24, TOP + 1);
        long[] id = {lead(h, c, "stronghold")};
        boolean[] led = {false};
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id[0]);
            if (!led[0]) {
                h.assertTrue(!result.success() && result.message().contains("на сушу"), result.message());
                led[0] = true;
                stand(h, c, 102, TOP + 1);
                CompanionEvents.executeAction(owner(h, c), "walk_heading", "stronghold", 0);
                id[0] = c.activeWorkId();
                h.fail("Led to land and told again");
            }
            h.assertTrue(result.success() && result.message().contains("комната портала"), result.message() + " at " + at(h, c));
        });
    }

    /** The flat roof of a village house of sandstone is no ground to begin on. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void theRoofOfASandstoneHouseIsNoGround(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        for (int x = X0; x <= X1; x++) for (int z = Z0; z <= Z1; z++) for (int y = TOP - 6; y <= TOP; y++) {
            boolean rim = x == X0 || x == X1 || z == Z0 || z == Z1;
            boolean islet = x >= 42 && x <= 52 && Math.abs(z - LINE) <= 5 || x >= 36 && x < 42 && Math.abs(z - LINE) <= 1;
            set(h, x, y, z, rim ? Blocks.STONE_BRICKS : y > TOP - 3 && !islet ? Blocks.WATER : y > TOP - 3 ? Blocks.SAND : Blocks.SANDSTONE);
        }
        List<BlockPos> house = new java.util.ArrayList<>();
        for (int x = 42; x <= 52; x++) for (int z = LINE - 5; z <= LINE + 5; z++) for (int y = TOP + 1; y <= TOP + 3; y++) {
            if (x != 42 && x != 52 && z != LINE - 5 && z != LINE + 5 && y != TOP + 3) continue;
            set(h, x, y, z, y == TOP + 3 ? Blocks.CUT_SANDSTONE : Blocks.SMOOTH_SANDSTONE);
            house.add(h.absolutePos(new BlockPos(x, y, z)));
        }
        for (int k = 0; k < 3; k++) for (int y = TOP + 1; y <= TOP + 3 - k; y++) for (int z = LINE - 1; z <= LINE + 1; z++) set(h, 41 - k, y, z, Blocks.SAND);
        stand(h, c, 38, TOP + 2);
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            for (BlockPos pos : house) h.assertTrue(!h.getLevel().getBlockState(pos).isAir(), "Cut into the house at " + h.relativePos(pos).toShortString() + ": " + result.message());
        });
    }

    /** The player stays behind: on the way to dry land he waits for him and says which way he is. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void onTheWayToDryLandThePlayerIsWaitedFor(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        for (int x = X0 + 1; x < 46; x++) for (int z = Z0 + 1; z < Z1; z++) for (int y = TOP - 2; y <= TOP; y++) set(h, x, y, z, Blocks.WATER);
        for (int x = 11; x <= 13; x++) for (int z = LINE - 1; z <= LINE + 1; z++) set(h, x, TOP, z, Blocks.OAK_PLANKS);
        stand(h, c, 12, TOP + 1);
        ServerPlayer player = owner(h, c);
        BlockPos left = h.absolutePos(new BlockPos(12, TOP + 1, LINE));
        CompanionEvents.executeAction(player, "walk_heading", "stronghold", 0);
        h.onEachTick(() -> player.teleportTo(left.getX() + .5, left.getY(), left.getZ() + .5));
        h.runAfterDelay(1600, () -> {
            double far = player.distanceTo(c);
            h.assertTrue(far <= 30, "Went " + (int) far + " blocks from the player");
            h.assertTrue(c.getLastTaskResult().contains("-восток от тебя") || c.getLastTaskResult().contains("на восток от тебя"), "Which way he is is not said: " + c.getLastTaskResult());
            h.succeed();
        });
    }

    private static void stand(GameTestHelper h, CompanionEntity c, int x, int y) {
        BlockPos in = h.absolutePos(new BlockPos(x, y, LINE));
        c.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        c.work.course.memory.found(h.getLevel(), c.work.course.under.place, true);
    }

    /** The portal's room far off, its ground not loaded: said so, not «no way to it». */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1500)
    public static void aPortalRoomNotLoadedYetIsSaidSo(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        BlockPos far = h.absolutePos(new BlockPos(5000, FLOOR, LINE));
        var portal = new CompanionStronghold.Room(BoundingBox.fromCorners(far, far.offset(10, 5, 10)), false, true);
        c.work.course.under.arena = List.of(c.work.course.under.arena.get(0), portal);
        BlockPos in = h.absolutePos(new BlockPos(24, FLOOR + 1, LINE));
        c.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(!result.success() && result.message().contains("не прогрузилась"), result.message());
        });
    }

    /** Looking over the floor of a room by the edge of what is loaded loads nothing beyond it. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void aRoomByTheEdgeOfTheLoadedGroundLoadsNothing(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos base = h.absolutePos(BlockPos.ZERO);
        int cx = (base.getX() >> 4) + 4000, cz = base.getZ() >> 4;
        level.getChunk(cx, cz);
        h.assertTrue(level.getChunkSource().getChunkNow(cx + 1, cz) == null, "The next chunk was loaded already");
        int x = (cx << 4) + 15;
        CompanionStronghold.floors(level, new CompanionStronghold.Room(new BoundingBox(x - 6, -62, (cz << 4) + 4, x + 1, -55, (cz << 4) + 10), false, false));
        h.assertTrue(level.getChunkSource().getChunkNow(cx + 1, cz) == null, "Looking over the room loaded the next chunk");
        h.succeed();
    }

    /** A player's cellar under his feet: round it, not a block of it gone. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void aCellarOfThePlayersOnTheWayIsLeftWhole(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        java.util.List<BlockPos> cellar = new java.util.ArrayList<>();
        for (int x = 24; x <= 32; x++) for (int z = LINE - 4; z <= LINE + 4; z++) for (int y = 18; y <= 23; y++) {
            boolean wall = x == 24 || x == 32 || z == LINE - 4 || z == LINE + 4 || y == 18 || y == 23;
            set(h, x, y, z, wall ? Blocks.OAK_PLANKS : Blocks.AIR);
            if (wall) cellar.add(h.absolutePos(new BlockPos(x, y, z)));
        }
        long id = lead(h, c, "stronghold");
        h.succeedWhen(() -> {
            arrived(h, c, id);
            for (BlockPos pos : cellar) h.assertTrue(h.getLevel().getBlockState(pos).is(Blocks.OAK_PLANKS), "Cut into the player's cellar at " + h.relativePos(pos).toShortString());
        });
    }

    /** The player stays on the hill: in the halls he waits for him, then ends the walk, and never takes the portal's room alone. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void thePlayerLeftOnTheHillIsWaitedFor(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        var accepted = CompanionEvents.executeAction(owner(h, c), "walk_heading", "stronghold", 0);
        h.assertTrue(accepted.success(), "Not accepted: " + accepted.message());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(!result.success() && result.message().contains("не спустился"), result.message() + " at " + at(h, c));
        });
    }

    /** Down the stairs he cut he walks back up to the player as they are: not a block more cut. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 8000)
    public static void theStairsHeCutAreWalkedBackUp(GameTestHelper h) {
        CompanionEntity c = ready(h, 1);
        BlockPos top = owner(h, c).blockPosition();
        long id = lead(h, c, "stronghold");
        boolean[] back = {false};
        int[] stone = {0};
        h.onEachTick(() -> {
            if (back[0] || c.workResult(id) == null) return;
            back[0] = true;
            stone[0] = stone(h);
        });
        h.succeedWhen(() -> {
            h.assertTrue(back[0], "Not down yet");
            var player = owner(h, c);
            player.teleportTo(top.getX() + .5, top.getY(), top.getZ() + .5);
            h.assertTrue(c.distanceTo(player) < 5, "Not back up: " + at(h, c).toShortString());
            h.assertTrue(stone(h) == stone[0], "Cut " + (stone[0] - stone(h)) + " more blocks on the way up");
        });
    }

    private static int stone(GameTestHelper h) {
        int n = 0;
        for (int x = X0; x <= X1; x++) for (int z = Z0; z <= Z1; z++) for (int y = 1; y <= TOP; y++)
            if (h.getLevel().getBlockState(h.absolutePos(new BlockPos(x, y, z))).is(Blocks.STONE)) n++;
        return n;
    }

    private static void set(GameTestHelper h, int x, int y, int z, Block block) {
        h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, z)), block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static CompanionEntity ready(GameTestHelper h, int eyes) {
        CompanionEntity c = hill(h);
        c.setItem(0, new ItemStack(Items.ENDER_EYE, eyes));
        c.setItem(1, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(2, new ItemStack(Items.STONE_PICKAXE));
        c.work.course.under.place = h.absolutePos(new BlockPos(24, 0, LINE));
        c.work.course.under.arena = rooms(h);
        return c;
    }

    private static void arrived(GameTestHelper h, CompanionEntity c, long id) {
        CompanionActionResult result = finished(h, c, id);
        h.assertTrue(result.success() && result.message().contains("комната портала"), result.message() + " at " + at(h, c));
        h.assertTrue(at(h, c).getX() >= 47 && at(h, c).getY() == FLOOR + 1, "Not in the portal's room: " + at(h, c).toShortString());
        h.assertTrue(c.getHealth() == c.getMaxHealth(), "Hurt on the way: " + c.getHealth());
    }

    /** Two rooms of stone brick, a hall between them: {x from, x to}. The second is the portal's. */
    private static List<CompanionStronghold.Room> rooms(GameTestHelper h) {
        return List.of(room(h, 18, 30, false), room(h, 31, 45, false), room(h, 46, 60, true));
    }

    private static CompanionStronghold.Room room(GameTestHelper h, int x0, int x1, boolean portal) { return room(h, x0, x1, portal, FLOOR); }

    private static CompanionStronghold.Room room(GameTestHelper h, int x0, int x1, boolean portal, int floor) {
        for (int x = x0; x <= x1; x++) for (int z = LINE - 4; z <= LINE + 4; z++) for (int y = floor; y <= floor + 5; y++) {
            boolean wall = x == x0 || x == x1 || z == LINE - 4 || z == LINE + 4 || y == floor || y == floor + 5, door = z == LINE && y > floor && y <= floor + 3;
            boolean end = door && (x == x0 && x0 != 18 || x == x1 && x1 != 60);
            h.setBlock(new BlockPos(x, y, z), wall && !end ? Blocks.STONE_BRICKS : Blocks.AIR);
        }
        return new CompanionStronghold.Room(BoundingBox.fromCorners(h.absolutePos(new BlockPos(x0, floor, LINE - 4)), h.absolutePos(new BlockPos(x1, floor + 5, LINE + 4))), false, portal);
    }

    /** The hill over bedrock; he stands on it over the first room, the player behind him. */
    private static CompanionEntity hill(GameTestHelper h) {
        for (int x = X0; x <= X1; x++) for (int z = Z0; z <= Z1; z++) for (int y = 0; y <= TOP; y++)
            h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, z)), (y == 0 ? Blocks.BEDROCK : Blocks.STONE).defaultBlockState(), Block.UPDATE_CLIENTS);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 24, TOP + 1, LINE);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(21, TOP + 1, LINE));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(60);
        return companion;
    }

    private static BlockPos at(GameTestHelper h, CompanionEntity c) { return c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)); }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }

    /** The order, with the player by him all the way. */
    private static long lead(GameTestHelper h, CompanionEntity c, String item) {
        ServerPlayer player = owner(h, c);
        var accepted = CompanionEvents.executeAction(player, "walk_heading", item, 0);
        h.assertTrue(accepted.success(), "Not accepted: " + accepted.message());
        h.onEachTick(() -> player.teleportTo(c.getX(), c.getY(), c.getZ()));
        return c.activeWorkId();
    }

    private static CompanionActionResult finished(GameTestHelper h, CompanionEntity c, long id) {
        CompanionActionResult result = c.workResult(id);
        h.assertTrue(result != null && !c.isWorking(), "Still at it: " + c.getLastTaskResult() + " at " + at(h, c).toShortString());
        return result;
    }
}
