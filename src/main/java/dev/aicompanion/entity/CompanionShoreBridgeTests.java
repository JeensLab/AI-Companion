package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * In game 02.01, on the End's arrival platform with 55 cobblestone and the player on the island: «Не могу пройти к тебе» over and over, the near
 * shore nineteen blocks of bridge away. Here: the platform, the shore that far aside, and the player up the island's slope, farther than a bridge is long.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionShoreBridgeTests {
    private static final int FLOOR = 20, DEEP = 8, TOP = 8, ALL = 55;

    private CompanionShoreBridgeTests() { }

    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void fromThePlatformHeBridgesToTheNearShoreAndWalksUp(GameTestHelper h) {
        CompanionEntity c = platform(h, ALL);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getLevel().getBlockState(c.getOnPos()).is(Blocks.END_STONE), "Not over: " + at(h, c) + " | " + c.getLastTaskResult()))
                // On the island the legs are the follow's again, not a rescue's walk to where the player stood.
                .thenExecuteAfter(10, () -> h.assertTrue(!c.isSelfRescuing(), "Still in the rescue on the island"))
                .thenWaitUntil(() -> {
                    there(h, c);
                    h.assertTrue(count(c) >= ALL - 24, "A longer bridge than the limit: " + count(c));
                    platformWhole(h);
                })
                .thenSucceed();
    }

    /** Stopped on the bridge (a blow, a fight, the walk failing) with a foe about: no column from its end over the void; then on. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void brokenOffOnTheBridgeHeRaisesNoColumn(GameTestHelper h) {
        CompanionEntity c = platform(h, ALL);
        var husk = new net.minecraft.world.entity.monster.Husk[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(count(c) <= ALL - 8, "No bridge yet: " + at(h, c)))
                .thenExecute(() -> {
                    husk[0] = h.spawn(net.minecraft.world.entity.EntityType.HUSK, 2, FLOOR, 21);
                    husk[0].setNoAi(true); husk[0].setInvulnerable(true);
                    c.setTarget(husk[0]); c.getNavigation().stop();
                })
                .thenExecuteFor(200, () -> noColumn(h))
                .thenExecute(() -> { husk[0].discard(); c.setTarget(null); })
                .thenWaitUntil(() -> { noColumn(h); there(h, c); })
                .thenSucceed();
    }

    /** The player in a jump as the rescue begins: waited with, not answered by a column. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void toAPlayerInAJumpHeRaisesNoColumn(GameTestHelper h) {
        CompanionEntity c = platform(h, ALL);
        var owner = owner(h, c);
        owner.setOnGround(false);
        h.startSequence().thenExecuteFor(300, () -> {
                    owner.setOnGround(false);
                    noColumn(h);
                    h.assertTrue(count(c) == ALL, "Laid while he was in the air: " + count(c));
                })
                .thenExecute(() -> owner.setOnGround(true))
                .thenWaitUntil(() -> { noColumn(h); there(h, c); })
                .thenSucceed();
    }

    /** Short of blocks and the player walking about the island: one line of it, no other «не могу», a look now and then. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void toAPlayerWalkingAboutHeSaysItOnce(GameTestHelper h) {
        CompanionEntity c = platform(h, 10);
        var owner = owner(h, c);
        int[] said = {0}, other = {0}, serial = {c.autonomyLineSerial()};
        h.onEachTick(() -> {
            long t = h.getTick();
            if (t % 30 == 0) {
                BlockPos to = h.absolutePos(new BlockPos(30, FLOOR, 3 + (int) (t / 30 % 2) * 9));
                owner.teleportTo(to.getX() + .5, to.getY(), to.getZ() + .5);
                owner.setOnGround(true);
            }
            if (c.autonomyLineSerial() == serial[0]) return;
            serial[0] = c.autonomyLineSerial();
            if (c.autonomyLine().contains("нужно ещё")) said[0]++;
            if (c.autonomyLine().startsWith("Не могу пройти")) other[0]++;
        });
        h.runAtTickTime(1100, () -> h.succeedIf(() -> h.assertTrue(said[0] == 1 && other[0] == 0 && c.recovery.span.looks <= 5 && count(c) == 10,
                "Told " + said[0] + ", «не могу» " + other[0] + ", looks " + c.recovery.span.looks + ", blocks " + count(c))));
    }

    /** The player comes back while he is on the bridge: he comes back too, the rest of the bridge left unlaid. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aPlayerComeBackIsMetAndTheBridgeLeft(GameTestHelper h) {
        CompanionEntity c = platform(h, ALL);
        var owner = owner(h, c);
        int[] left = {0};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(count(c) <= ALL - 8, "No bridge yet: " + at(h, c)))
                .thenExecute(() -> {
                    BlockPos to = h.absolutePos(new BlockPos(1, FLOOR, 20));
                    owner.teleportTo(to.getX() + .5, to.getY(), to.getZ() + .5);
                    owner.setOnGround(true);
                })
                .thenExecuteAfter(10, () -> left[0] = count(c))
                .thenWaitUntil(() -> { noColumn(h); there(h, c); h.assertTrue(count(c) >= left[0], "Laid on to where the player was: " + count(c) + " of " + left[0]); })
                .thenSucceed();
    }

    /** By a wall he can cut steps into, short of blocks for the bridge: he cuts them, as without it. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void byAWallHeCutsStepsAsBefore(GameTestHelper h) {
        CompanionEntity c = platform(h, 3);
        for (int z = 20; z <= 24; z++) for (int y = FLOOR; y < FLOOR + 4; y++) h.setBlock(new BlockPos(4, y, z), Blocks.STONE);
        c.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        h.succeedWhen(() -> {
            int dug = 0;
            for (int z = 20; z <= 24; z++) for (int y = FLOOR; y < FLOOR + 4; y++) if (h.getBlockState(new BlockPos(4, y, z)).isAir()) dug++;
            h.assertTrue(dug > 0, "No step cut: " + at(h, c) + " | " + c.getLastTaskResult() + " | " + c.autonomyLine());
        });
    }

    /** The player running ten blocks to and fro on the island and hopping all the while: the bridge is laid through without a halt. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500)
    public static void toAPlayerRunningAndJumpingHeLaysItThrough(GameTestHelper h) {
        CompanionEntity c = platform(h, ALL);
        var owner = owner(h, c);
        int[] laid = {ALL};
        long[] last = {0}, halt = {0};
        boolean[] over = {false};
        h.onEachTick(() -> {
            long t = h.getTick(), step = t / 4 % 20;
            boolean up = t % 12 < 10;
            BlockPos to = h.absolutePos(new BlockPos(30, FLOOR, 2 + (int) (step < 10 ? step : 20 - step)));
            owner.teleportTo(to.getX() + .5, to.getY() + (up ? 1 : 0), to.getZ() + .5);
            owner.setOnGround(!up);
            over[0] |= h.getLevel().getBlockState(c.getOnPos()).is(Blocks.END_STONE);
            if (count(c) == laid[0]) return;
            if (laid[0] < ALL && !over[0]) halt[0] = Math.max(halt[0], t - last[0]);
            laid[0] = count(c); last[0] = t;
        });
        h.succeedWhen(() -> {
            noColumn(h);
            h.assertTrue(over[0] && halt[0] < 60, "Over: " + over[0] + ", longest halt " + halt[0] + ", blocks " + count(c) + " at " + at(h, c));
        });
    }

    /** A bench and a block of his own on the platform are no wall to cut steps into: the bridge all the same. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aBenchAndHisOwnBlockDoNotStopTheBridge(GameTestHelper h) {
        CompanionEntity c = platform(h, ALL);
        h.setBlock(new BlockPos(1, FLOOR, 20), Blocks.CRAFTING_TABLE);
        h.setBlock(new BlockPos(4, FLOOR, 23), Blocks.COBBLESTONE);
        c.rememberPlaced(h.absolutePos(new BlockPos(4, FLOOR, 23)));
        h.succeedWhen(() -> there(h, c));
    }

    /** The shore gone while he is out on the bridge: no column from its end over the void. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void withTheShoreGoneHeRaisesNoColumnOnTheBridge(GameTestHelper h) {
        CompanionEntity c = platform(h, ALL);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(count(c) <= ALL - 8, "No bridge yet: " + at(h, c)))
                .thenExecute(() -> {
                    for (BlockPos pos : BlockPos.betweenClosed(18, FLOOR - 2, 2, 30, FLOOR + TOP, 26))
                        if (!pos.equals(new BlockPos(30, FLOOR + TOP - 1, 22))) h.setBlock(pos, Blocks.AIR);
                    c.getNavigation().stop();
                })
                .thenExecuteFor(700, () -> noColumn(h))
                .thenSucceed();
    }

    /**
     * The shore round about: a strip north of the platform and down the far side to the player, who stands nearer to where the bridge is begun
     * than to the bank it goes to. He has not come back: laid through.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void byAShoreRoundAboutHeLaysItThrough(GameTestHelper h) {
        CompanionEntity c = round(h, new BlockPos(31, FLOOR, 28));
        h.succeedWhen(() -> {
            there(h, c);
            h.assertTrue(count(c) >= ALL - 24, "A longer bridge than the limit: " + count(c));
        });
    }

    /** The player walks off along the island, away from the bank and no nearer than a bridge is long: laid through all the same. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void toAPlayerWalkedOffAsideHeLaysItThrough(GameTestHelper h) {
        CompanionEntity c = round(h, new BlockPos(31, FLOOR, 6));
        var owner = owner(h, c);
        int[] left = {0};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(count(c) < ALL, "No bridge yet: " + at(h, c) + " | " + c.getLastTaskResult()))
                .thenExecute(() -> {
                    BlockPos to = h.absolutePos(new BlockPos(31, FLOOR, 28));
                    owner.teleportTo(to.getX() + .5, to.getY(), to.getZ() + .5);
                    owner.setOnGround(true);
                    left[0] = count(c);
                })
                // Not stopped to wait for the next look: the next blocks follow at once.
                .thenExecuteAfter(60, () -> h.assertTrue(count(c) <= left[0] - 2, "Stopped: " + count(c) + " of " + left[0] + " at " + at(h, c)))
                .thenWaitUntil(() -> there(h, c))
                .thenSucceed();
    }

    private static CompanionEntity round(GameTestHelper h, BlockPos at) {
        CompanionEntity c = scene(h, ALL);
        for (int x = 1; x <= 31; x++) for (int z = 4; z <= 6; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.END_STONE);
        for (int z = 7; z <= 30; z++) {
            h.setBlock(new BlockPos(31, FLOOR - 1, z), Blocks.END_STONE);
            // No bridge straight across to this side: the way to him is the one round.
            for (int y = FLOOR; y <= FLOOR + 1; y++) h.setBlock(new BlockPos(30, y, z), Blocks.BEDROCK);
        }
        player(h, c, at);
        return c;
    }

    /** A block set where no search of his looked (a player building high over the gap): the bridge is walked on, not searched as a walk. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aBlockSetFarOverheadLeavesHisBridgeAlone(GameTestHelper h) {
        CompanionEntity c = platform(h, ALL);
        int[] left = {0};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(count(c) <= ALL - 3, "No bridge yet: " + at(h, c)))
                .thenExecute(() -> { h.setBlock(new BlockPos(15, FLOOR + 30, 15), Blocks.STONE); left[0] = count(c); })
                .thenExecuteAfter(60, () -> h.assertTrue(count(c) <= left[0] - 2, "Stopped: " + count(c) + " of " + left[0] + " at " + at(h, c)))
                .thenWaitUntil(() -> there(h, c))
                .thenSucceed();
    }

    /**
     * The island as it stood in game 02.01: its top eight above the platform, a sheer face under it, twenty-one cells of air between. No bank at his
     * own height: a column on the spot and the bridge from its top. He had just taken a column down there; the player walks about the while.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void underASheerShoreHeRaisesAColumnAndBridgesFromIt(GameTestHelper h) {
        CompanionEntity c = cliff(h, 62);
        var owner = owner(h, c);
        BlockPos first = new BlockPos(5, FLOOR, 22);
        boolean[] raised = {false}, over = {false};
        h.onEachTick(() -> {
            if (h.getTick() % 30 == 0 && !over[0]) {
                BlockPos to = h.absolutePos(new BlockPos(30, FLOOR + 9, 21 + (int) (h.getTick() / 30 % 3)));
                owner.teleportTo(to.getX() + .5, to.getY(), to.getZ() + .5);
                owner.setOnGround(true);
            }
            over[0] |= h.getLevel().getBlockState(c.getOnPos()).is(Blocks.END_STONE);
            raised[0] |= h.getBlockState(first).is(Blocks.COBBLESTONE);
            if (raised[0] && !over[0]) h.assertTrue(h.getBlockState(first).is(Blocks.COBBLESTONE), "The column taken down at " + at(h, c) + " " + c.getLastTaskResult() + " " + c.isSelfRescuing() + " " + count(c));
        });
        h.succeedWhen(() -> {
            there(h, c);
            h.assertTrue(count(c) >= 62 - 9 - 24, "A longer bridge than the limit: " + count(c));
            platformWhole(h);
        });
    }

    /** Blocks for the bridge and not for the column under it too: the whole number said before anything is set, nothing spent. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void underASheerShoreHeCountsTheColumnIn(GameTestHelper h) {
        CompanionEntity c = cliff(h, 24);
        String[] said = {""};
        h.onEachTick(() -> { if (c.autonomyLine().contains("нужно ещё")) said[0] = c.autonomyLine(); });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(!said[0].isEmpty(), "Not told how many: " + at(h, c) + " | " + c.autonomyLine() + " | " + count(c)))
                // Nine of column and twenty-one or two of bridge.
                .thenExecute(() -> h.assertTrue(said[0].matches(".*нужно ещё [67]\\."), said[0]))
                .thenExecuteAfter(600, () -> {
                    h.assertTrue(count(c) == 24, "Spent: " + count(c) + " at " + at(h, c));
                    c.setItem(1, new ItemStack(Items.COBBLESTONE, Integer.parseInt(said[0].replaceAll("\\D", ""))));
                })
                .thenWaitUntil(() -> there(h, c))
                .thenSucceed();
    }

    /** The player in the air as he reaches the top, and long after: the column waits for its bridge, not taken down and raised again. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void onTheColumnHeWaitsForAPlayerInAJump(GameTestHelper h) {
        CompanionEntity c = cliff(h, 62);
        var owner = owner(h, c);
        boolean[] air = {false};
        h.onEachTick(() -> { if (air[0]) owner.setOnGround(false); });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(count(c) < 62, "No column yet: " + at(h, c)))
                .thenExecute(() -> air[0] = true)
                .thenExecuteAfter(1200, () -> {
                    h.assertTrue(h.relativePos(c.blockPosition()).getY() == FLOOR + 9 && count(c) == 62 - 9, "Not waiting on top: " + at(h, c) + " " + count(c));
                    air[0] = false;
                    owner.setOnGround(true);
                })
                .thenWaitUntil(() -> there(h, c))
                .thenSucceed();
    }

    private static CompanionEntity cliff(GameTestHelper h, int blocks) {
        CompanionEntity c = scene(h, blocks);
        for (int z = 14; z <= 28; z++) {
            for (int x = 29; x <= 30; x++) for (int y = FLOOR - 3; y < FLOOR + 8; y++) h.setBlock(new BlockPos(x, y, z), Blocks.END_STONE);
            for (int x = 27; x <= 28; x++) for (int y = FLOOR + 4; y < FLOOR + 8; y++) h.setBlock(new BlockPos(x, y, z), Blocks.END_STONE);
        }
        // The player a step above the shore, as on the island's hills.
        for (int z = 20; z <= 24; z++) h.setBlock(new BlockPos(30, FLOOR + 8, z), Blocks.END_STONE);
        player(h, c, new BlockPos(30, FLOOR + 9, 22));
        // At the edge nearest the island, as he waited in the game.
        BlockPos edge = h.absolutePos(new BlockPos(5, FLOOR, 22));
        c.teleportTo(edge.getX() + .5, edge.getY(), edge.getZ() + .5);
        c.recovery.leftColumn(c.blockPosition(), null);
        return c;
    }

    private static void noColumn(GameTestHelper h) {
        for (BlockPos pos : BlockPos.betweenClosed(0, FLOOR, 0, 31, FLOOR + 12, 31))
            h.assertTrue(!h.getBlockState(pos).is(Blocks.COBBLESTONE), "A column at " + pos.toShortString());
    }

    /** Ten blocks for a bridge of nineteen: said once how many more, none laid, no column raised of them; with the rest given he crosses. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void shortOfBlocksHeSaysHowManyOnceAndKeepsThem(GameTestHelper h) {
        CompanionEntity c = platform(h, 10);
        int[] said = {0}, serial = {c.autonomyLineSerial()};
        h.onEachTick(() -> {
            if (c.autonomyLineSerial() == serial[0]) return;
            serial[0] = c.autonomyLineSerial();
            if (c.autonomyLine().contains("нужно ещё")) said[0]++;
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(said[0] > 0, "Not told how many: " + c.autonomyLine() + " | " + c.getLastTaskResult()))
                .thenExecuteAfter(1500, () -> {
                    h.assertTrue(said[0] == 1, "Told " + said[0] + " times");
                    h.assertTrue(count(c) == 10 && h.relativePos(c.blockPosition()).getX() <= 5, "Spent or walked off: " + count(c) + " at " + at(h, c));
                    c.setItem(1, new ItemStack(Items.COBBLESTONE, 20));
                })
                .thenWaitUntil(() -> there(h, c))
                .thenSucceed();
    }

    /** The player's own bridge stands to the shore: over it, none of his blocks laid. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void overThePlayersBridgeHeLaysNone(GameTestHelper h) {
        CompanionEntity c = platform(h, ALL);
        for (int x = 6; x <= 17; x++) h.setBlock(new BlockPos(x, FLOOR - 1, 20), Blocks.OAK_PLANKS);
        for (int z = 14; z < 20; z++) h.setBlock(new BlockPos(17, FLOOR - 1, z), Blocks.OAK_PLANKS);
        h.succeedWhen(() -> {
            there(h, c);
            h.assertTrue(count(c) == ALL, "Laid his own all the same: " + count(c));
        });
    }

    /** «Стой» in the middle of the bridge: he stands and lays nothing; following again, the same bridge goes on. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void stoppedOnTheBridgeHeGoesOnWithItWhenCalled(GameTestHelper h) {
        CompanionEntity c = platform(h, ALL);
        int[] left = {0};
        BlockPos[] stood = {null};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(count(c) <= ALL - 8, "No bridge yet: " + at(h, c) + " | " + c.getLastTaskResult()))
                .thenExecute(() -> { c.stopGatheringForPlayer(); c.setFollowing(false); })
                .thenExecuteAfter(20, () -> { left[0] = count(c); stood[0] = c.blockPosition(); })
                .thenExecuteAfter(300, () -> {
                    h.assertTrue(count(c) == left[0] && c.blockPosition().equals(stood[0]), "Went on after «стой»: " + count(c) + " at " + at(h, c));
                    c.setFollowing(true);
                })
                .thenWaitUntil(() -> { there(h, c); h.assertTrue(count(c) >= ALL - 24, "Laid anew: " + count(c)); })
                .thenSucceed();
    }

    /** No shore within a bridge's length: as before, he says there is no way and lays nothing. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void withNoShoreWithinABridgeHeSaysSoAndLaysNone(GameTestHelper h) {
        CompanionEntity c = scene(h, ALL);
        // Twenty-five cells of air between: one more than a bridge is long.
        for (int z = 20; z <= 24; z++) h.setBlock(new BlockPos(31, FLOOR - 1, z), Blocks.END_STONE);
        player(h, c, new BlockPos(31, FLOOR, 22));
        stays(h, c);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void switchedOffHeLaysNoBridgeToTheShore(GameTestHelper h) {
        CompanionEntity c = scene(h, ALL);
        for (int x = 18; x <= 30; x++) for (int z = 2; z <= 14; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.END_STONE);
        player(h, c, new BlockPos(30, FLOOR, 8));
        c.setBuildWay(false);
        stays(h, c);
    }

    private static void stays(GameTestHelper h, CompanionEntity c) {
        boolean[] told = {false};
        h.onEachTick(() -> told[0] |= c.autonomyLine().startsWith("Не могу пройти к тебе"));
        h.runAtTickTime(800, () -> h.succeedIf(() -> h.assertTrue(told[0] && count(c) == ALL && h.relativePos(c.blockPosition()).getX() <= 5,
                "Told: " + told[0] + ", blocks " + count(c) + ", at " + at(h, c) + " | " + c.autonomyLine())));
    }

    private static void there(GameTestHelper h, CompanionEntity c) {
        h.assertTrue(c.distanceToSqr(owner(h, c)) <= 25 && c.getHealth() == c.getMaxHealth(),
                "Not with the player: " + at(h, c) + ", " + count(c) + " blocks, health " + c.getHealth() + " | " + c.getLastTaskResult());
    }

    private static void platformWhole(GameTestHelper h) {
        for (int x = 1; x <= 5; x++) for (int z = 20; z <= 24; z++) h.assertBlockPresent(Blocks.OBSIDIAN, new BlockPos(x, FLOOR - 1, z));
    }

    /** The platform and the island: its shore level with the platform at x 18, a slope up to the south, and a sheer side straight across from him. */
    private static CompanionEntity platform(GameTestHelper h, int blocks) {
        CompanionEntity c = scene(h, blocks);
        for (int x = 18; x <= 30; x++) for (int z = 2; z <= 14; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.END_STONE);
        for (int x = 26; x <= 30; x++) for (int z = 15; z <= 26; z++)
            for (int y = FLOOR - 2; y < FLOOR + Math.min(z - 14, TOP); y++) h.setBlock(new BlockPos(x, y, z), Blocks.END_STONE);
        player(h, c, new BlockPos(30, FLOOR + TOP, 22));
        return c;
    }

    private static CompanionEntity scene(GameTestHelper h, int blocks) {
        for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 31, FLOOR + 12, 31)) {
            boolean wall = pos.getX() % 31 == 0 || pos.getZ() % 31 == 0;
            h.setBlock(pos, pos.getY() < FLOOR - DEEP + (wall ? 4 : 0) ? Blocks.BEDROCK : Blocks.AIR);
        }
        for (int x = 1; x <= 5; x++) for (int z = 20; z <= 24; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.OBSIDIAN);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 3, FLOOR, 22);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, blocks));
        return c;
    }

    private static void player(GameTestHelper h, CompanionEntity c, BlockPos at) {
        var owner = h.makeMockServerPlayerInLevel();
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        BlockPos stand = h.absolutePos(at);
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setOnGround(true);
        c.setFollowing(true);
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId()); }

    private static String at(GameTestHelper h, CompanionEntity c) { return c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString(); }

    private static int count(CompanionEntity c) {
        int count = c.getMainHandItem().is(Items.COBBLESTONE) ? c.getMainHandItem().getCount() : 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.COBBLESTONE)) count += c.getItem(slot).getCount();
        return count;
    }
}
