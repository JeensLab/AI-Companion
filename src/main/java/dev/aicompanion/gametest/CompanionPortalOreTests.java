package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The owner's live scene of 30.11: lit Nether portals side by side, their frame corners gold ore, the bottom row level with the
 * ground. A player walks up and mines those corners from the ground: the block is in the hand's reach and its face is in sight,
 * and the drop is taken from where he stands (a drop resting on the obsidian three above the ground is reached by a jump, as a
 * player does). Oleg jumped at them for a minute, mined nothing and ended «накопал 0 из 3», swung at a far corner and reset every
 * other tick, or stood over the drop waiting for it to be sucked in. These tests pin every case of that scene: the corners from
 * the ground on a soil floor with soil in the bag (a column is possible, so «no column» means something), all eight, the far
 * portal's corner, a block set on the corner between the portals, the drop of a top corner on the obsidian, every side he can
 * stand on, a portal on a platform, the nearest corner first, and an honest refusal for a corner the hands cannot reach.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPortalOreTests {
    private static final int PORTAL_Y = 1, PORTAL_Z = 6;

    /** Three corners from the ground: no column, no bridge, no jump for the block — on a soil floor with soil in the bag. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void threeCornersAreMinedFromTheGround(GameTestHelper h) {
        scene(h, Blocks.DIRT);
        CompanionEntity c = companion(h, 6, 1, 9, true);
        int[] supports = {0}, bridges = {0};
        h.onEachTick(() -> {
            supports[0] = Math.max(supports[0], c.getTemporarySupportCount());
            bridges[0] = Math.max(bridges[0], c.getTemporaryBridgeCount());
        });
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 3);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            int taken = mined(h, corners());
            h.assertTrue(taken >= 3, "Only " + taken + " of the corners were mined: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.RAW_GOLD) >= 3, "The drops are not in the bag: " + count(c, Items.RAW_GOLD));
            // At most one step up of his own soil (a player's own move onto the frame's edge), never a column per corner.
            h.assertTrue(supports[0] <= 1, "A column was raised for corners in reach: " + supports[0]);
            h.assertTrue(bridges[0] == 0, "A bridge was laid for corners in reach: " + bridges[0]);
        });
    }

    /** All eight corners from the ground, the far portal's too: no column, every drop in the bag. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void allEightCornersAreMinedFromTheGround(GameTestHelper h) {
        scene(h, Blocks.DIRT);
        CompanionEntity c = companion(h, 6, 1, 9, true);
        int[] supports = {0};
        h.onEachTick(() -> supports[0] = Math.max(supports[0], c.getTemporarySupportCount()));
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 8);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            java.util.List<BlockPos> left = new java.util.ArrayList<>();
            for (BlockPos pos : corners()) if (!h.getBlockState(pos).isAir()) left.add(pos);
            h.assertTrue(mined(h, corners()) == 8, "Only " + mined(h, corners()) + " of the eight corners were mined, left "
                    + left + ": " + c.getLastTaskResult() + ", raw gold " + count(c, Items.RAW_GOLD)
                    + ", promise " + c.orePromise("minecraft:gold_ore", 8)
                    + ", how " + (left.isEmpty() ? "-" : dev.aicompanion.entity.CompanionReach.how(c, (net.minecraft.server.level.ServerLevel) h.getLevel(), left.get(0), dev.aicompanion.entity.CompanionReach.WORK_REACH, false, true, 8)));
            h.assertTrue(count(c, Items.RAW_GOLD) >= 8, "The eight drops are not in the bag: " + count(c, Items.RAW_GOLD));
            // At most one step up of his own soil (a player's own move onto the frame's edge), never a column per corner.
            h.assertTrue(supports[0] <= 1, "A column was raised for corners in reach: " + supports[0]);
        });
    }

    /** The far portal's corner is walked to and mined within a few hundred ticks: no reset storm, no column. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void theFarCornerIsWalkedToAndMinedWithoutStalling(GameTestHelper h) {
        scene(h, Blocks.DIRT);
        CompanionEntity c = companion(h, 6, 1, 9, true);
        BlockPos far = new BlockPos(12, 4, PORTAL_Z);
        long[] gone = {-1};
        h.onEachTick(() -> {
            if (gone[0] < 0 && h.getBlockState(far).isAir()) gone[0] = h.getTick();
        });
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 8);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            h.assertTrue(gone[0] >= 0, "The far corner was never mined: " + c.getLastTaskResult());
            h.assertTrue(gone[0] <= 2000, "The far corner took " + gone[0] + " ticks — the swings reset or the walk stalled");
        });
    }

    /** A gold ore set on the corner between the two portals is mined together with a far corner, both gone. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void aBlockOnTheCornerBetweenThePortalsIsMinedToo(GameTestHelper h) {
        scene(h, Blocks.DIRT);
        BlockPos middle = new BlockPos(8, 1, PORTAL_Z);
        h.setBlock(middle, Blocks.GOLD_ORE);
        CompanionEntity c = companion(h, 6, 1, 9, true);
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 9);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            h.assertBlockPresent(Blocks.AIR, middle);
            h.assertTrue(h.getBlockState(new BlockPos(12, 4, PORTAL_Z)).isAir(),
                    "The far corner of the second portal was not mined: " + c.getLastTaskResult());
        });
    }

    /** The drop of a top corner rests on the obsidian three above the ground: it is walked to and taken, not waited for. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void theDropOfATopCornerIsWalkedToAndTaken(GameTestHelper h) {
        // Only the top corners are gold: the bottom ones are the frame's own obsidian, so the order must go for a top corner.
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.DIRT);
        portal(h, 4, PORTAL_Y, PORTAL_Z);
        portal(h, 9, PORTAL_Y, PORTAL_Z);
        for (int x : new int[]{4, 7, 9, 12}) h.setBlock(new BlockPos(x, PORTAL_Y, PORTAL_Z), Blocks.OBSIDIAN);
        CompanionEntity c = companion(h, 6, 1, 9, true);
        int[] supports = {0};
        double[] highest = {0};
        h.onEachTick(() -> {
            supports[0] = Math.max(supports[0], c.getTemporarySupportCount());
            highest[0] = Math.max(highest[0], c.getY());
        });
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 1);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            // The drop rests on the obsidian three over the ground: a player jumps for it from the ground — no column, and he
            // never climbs: his feet stay at the ground or a jump's own height (1.25), never on the frame's wall.
            h.assertTrue(supports[0] == 0, "The drop was taken from a column, not from a jump: " + supports[0]);
            h.assertTrue(highest[0] <= 1.3, "He climbed for the drop instead of jumping: feet reached " + highest[0]);
            h.assertTrue(count(c, Items.RAW_GOLD) >= 1, "The drop of the top corner was not taken: " + c.getLastTaskResult()
                    + ", raw gold " + count(c, Items.RAW_GOLD) + ", at " + c.blockPosition());
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class,
                            new net.minecraft.world.phys.AABB(new BlockPos(4, 4, PORTAL_Z)).inflate(3),
                            item -> item.getItem().is(Items.RAW_GOLD)).isEmpty(),
                    "A raw gold drop still lies by the corner: " + c.getLastTaskResult());
        });
    }

    /** From the front of the frame: the near top corner is mined, no column. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void aTopCornerIsMinedFromTheFront(GameTestHelper h) {
        scene(h, Blocks.DIRT);
        CompanionEntity c = companion(h, 4, 1, 8, true);
        BlockPos corner = new BlockPos(4, 4, PORTAL_Z);
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 8);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            h.assertBlockPresent(Blocks.AIR, corner);
            h.assertTrue(count(c, Items.RAW_GOLD) >= 1, "The corner's drop was not taken: " + c.getLastTaskResult());
        });
    }

    /** From the side of the frame: the near top corner is mined. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void aTopCornerIsMinedFromTheSide(GameTestHelper h) {
        scene(h, Blocks.DIRT);
        CompanionEntity c = companion(h, 2, 1, PORTAL_Z, true);
        BlockPos corner = new BlockPos(4, 4, PORTAL_Z);
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 8);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            h.assertBlockPresent(Blocks.AIR, corner);
            h.assertTrue(count(c, Items.RAW_GOLD) >= 1, "The corner's drop was not taken: " + c.getLastTaskResult());
        });
    }

    /** From between the two portals: the corner of the first one is mined. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void aTopCornerIsMinedFromBetweenThePortals(GameTestHelper h) {
        scene(h, Blocks.DIRT);
        CompanionEntity c = companion(h, 8, 1, PORTAL_Z, true);
        BlockPos corner = new BlockPos(7, 4, PORTAL_Z);
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 8);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            h.assertBlockPresent(Blocks.AIR, corner);
            h.assertTrue(count(c, Items.RAW_GOLD) >= 1, "The corner's drop was not taken: " + c.getLastTaskResult());
        });
    }

    /** A single portal on a platform: its corners are mined from the ground below. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void aPortalOnAPlatformHasItsCornersMined(GameTestHelper h) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.DIRT);
        // The frame stands on its own platform a block above the ground: the bottom row is not hanging in the air.
        for (int dx = 0; dx < 4; dx++) h.setBlock(new BlockPos(4 + dx, PORTAL_Y, PORTAL_Z), Blocks.STONE);
        portal(h, 4, PORTAL_Y + 1, PORTAL_Z);
        CompanionEntity c = companion(h, 6, 1, 9, true);
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 4);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            int taken = mined(h, java.util.List.of(new BlockPos(4, 2, PORTAL_Z), new BlockPos(7, 2, PORTAL_Z),
                    new BlockPos(4, 5, PORTAL_Z), new BlockPos(7, 5, PORTAL_Z)));
            h.assertTrue(taken >= 4, "Only " + taken + " of the platform portal's corners were mined: " + c.getLastTaskResult());
        });
    }

    /** The nearest corner is taken before the far one: he does not walk past a corner in reach. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void theNearestCornerIsTakenFirst(GameTestHelper h) {
        scene(h, Blocks.DIRT);
        CompanionEntity c = companion(h, 4, 1, 9, true);
        BlockPos near = new BlockPos(4, 1, PORTAL_Z), far = new BlockPos(12, 4, PORTAL_Z);
        long[] nearGone = {-1}, farGone = {-1};
        h.onEachTick(() -> {
            if (nearGone[0] < 0 && h.getBlockState(near).isAir()) nearGone[0] = h.getTick();
            if (farGone[0] < 0 && h.getBlockState(far).isAir()) farGone[0] = h.getTick();
        });
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 8);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            h.assertTrue(nearGone[0] >= 0 && farGone[0] >= 0, "A corner was left: " + c.getLastTaskResult());
            h.assertTrue(nearGone[0] < farGone[0], "The far corner was taken before the near one: near " + nearGone[0]
                    + ", far " + farGone[0]);
        });
    }

    /** A corner five above the ground with no soil in the bag: refused honestly, the exact count and the reason named. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void aCornerPastTheHandsIsRefusedWithItsReason(GameTestHelper h) {
        // A bedrock floor: no soil in the bag and nothing to dig for a step, so the block five above really is out of reach.
        scene(h, Blocks.BEDROCK);
        // Seven above the ground, on its own tower: the eye cannot reach it from any stand the ground gives.
        BlockPos high = new BlockPos(4, 8, PORTAL_Z);
        for (int y = 5; y <= 7; y++) h.setBlock(new BlockPos(4, y, PORTAL_Z), Blocks.OBSIDIAN);
        h.setBlock(high, Blocks.GOLD_ORE);
        CompanionEntity c = companion(h, 6, 1, 9, false);
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 9);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            h.assertTrue(!c.hasActiveWorkOrder(), "The order never ended: " + c.getLastTaskResult());
            h.assertBlockPresent(Blocks.GOLD_ORE, high);
            String said = c.getLastTaskResult();
            // The count is what he really got, and the reason is named: a refusal that says a number it did not reach is the
            // owner's own complaint. How many of the eight corners the ground gives is the scene's own business (bedrock leaves
            // nothing to dig a step from), so only the honesty is pinned here.
            int taken = mined(h, corners());
            h.assertTrue(taken >= 4, "Fewer than four corners were mined from the ground: " + taken + ", " + said);
            h.assertTrue(said.contains(taken + " из 9"), "The order does not say the exact count it got: " + said);
            h.assertTrue(said.contains("не нашёл безопасного хода") || said.contains("не хватает земли")
                            || said.contains("Больше доступной руды"),
                    "The refusal does not name the reason: " + said);
        });
    }

    /** One portal on the ground, not two: its four corners are mined from the ground. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void aSinglePortalHasItsCornersMined(GameTestHelper h) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.DIRT);
        portal(h, 4, PORTAL_Y, PORTAL_Z);
        CompanionEntity c = companion(h, 6, 1, 9, true);
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 4);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            int taken = mined(h, java.util.List.of(new BlockPos(4, PORTAL_Y, PORTAL_Z), new BlockPos(7, PORTAL_Y, PORTAL_Z),
                    new BlockPos(4, 4, PORTAL_Z), new BlockPos(7, 4, PORTAL_Z)));
            java.util.List<BlockPos> left = new java.util.ArrayList<>();
            for (BlockPos pos : java.util.List.of(new BlockPos(4, PORTAL_Y, PORTAL_Z), new BlockPos(7, PORTAL_Y, PORTAL_Z),
                    new BlockPos(4, 4, PORTAL_Z), new BlockPos(7, 4, PORTAL_Z)))
                if (!h.getBlockState(pos).isAir()) left.add(pos);
            h.assertTrue(taken == 4, "Only " + taken + " of the single portal's corners were mined, left " + left + ": "
                    + c.getLastTaskResult());
            h.assertTrue(count(c, Items.RAW_GOLD) >= 4, "The four drops are not in the bag: " + count(c, Items.RAW_GOLD));
        });
    }

    /** Standing on a step beside the frame: the ground is a block higher on his side, and the corner is still taken. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void aCornerIsMinedFromAStepBesideTheFrame(GameTestHelper h) {
        scene(h, Blocks.DIRT);
        for (int x = 4; x <= 12; x++) h.setBlock(new BlockPos(x, 1, 8), Blocks.STONE);
        CompanionEntity c = companion(h, 6, 2, 8, true);
        BlockPos corner = new BlockPos(4, 4, PORTAL_Z);
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 8);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            h.assertBlockPresent(Blocks.AIR, corner);
            h.assertTrue(count(c, Items.RAW_GOLD) >= 1, "The corner's drop was not taken: " + c.getLastTaskResult());
        });
    }

    /** From seven blocks off, as the owner stood in his world: the corners are walked to and mined, no column. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void aCornerIsWalkedToFromSevenBlocksAway(GameTestHelper h) {
        scene(h, Blocks.DIRT);
        CompanionEntity c = companion(h, 6, 1, 13, true);
        int[] supports = {0};
        h.onEachTick(() -> supports[0] = Math.max(supports[0], c.getTemporarySupportCount()));
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 8);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            int taken = mined(h, corners());
            h.assertTrue(taken == 8, "Only " + taken + " of the eight corners were mined from seven blocks off: "
                    + c.getLastTaskResult() + ", at " + c.blockPosition());
            h.assertTrue(supports[0] <= 1, "A column was raised for corners in reach: " + supports[0]);
        });
    }

    /** The drop of a broken corner is taken before the next one is broken: he picks up what he cut free first. */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void theDropIsTakenBeforeTheNextBlock(GameTestHelper h) {
        scene(h, Blocks.DIRT);
        CompanionEntity c = companion(h, 6, 1, 9, true);
        long[] firstGone = {-1}, picked = {-1}, secondGone = {-1};
        int[] bag = {0};
        h.onEachTick(() -> {
            int now = count(c, Items.RAW_GOLD);
            if (now > bag[0]) {
                bag[0] = now;
                if (firstGone[0] >= 0 && picked[0] < 0) picked[0] = h.getTick();
            }
            int gone = mined(h, corners());
            if (gone >= 1 && firstGone[0] < 0) firstGone[0] = h.getTick();
            if (gone >= 2 && secondGone[0] < 0) secondGone[0] = h.getTick();
        });
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 8);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            h.assertTrue(secondGone[0] >= 0, "The second corner was never mined: " + c.getLastTaskResult());
            h.assertTrue(picked[0] >= 0, "The first drop was never taken: " + c.getLastTaskResult());
            h.assertTrue(picked[0] < secondGone[0], "He broke the next corner before taking the drop he had cut free: drop "
                    + picked[0] + ", next corner " + secondGone[0]);
        });
    }

    /**
     * The owner's live scene of 1.12: the corners of the frames are gold, and he breaks them from where he stands — a top corner
     * is in the hand's reach from the ground before the frame, and so is the next one. The drop of the corner he has cut free is
     * taken before the next corner goes: he does not swing the next one over it (the owner: «сломал золото и не подбирает его —
     * тупит», «должен как сломает сразу идти подбирать»). The drop rests on the obsidian three above the ground: it is walked to
     * and jumped for.
     */
    @GameTest(template = "empty", timeoutTicks = 3600)
    public static void theDropOfACornerIsTakenBeforeTheNextCornerGoes(GameTestHelper h) {
        // Only the top corners are gold: the bottom ones are the frame's own obsidian.
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.DIRT);
        portal(h, 4, PORTAL_Y, PORTAL_Z);
        portal(h, 9, PORTAL_Y, PORTAL_Z);
        for (int x : new int[]{4, 7, 9, 12}) h.setBlock(new BlockPos(x, PORTAL_Y, PORTAL_Z), Blocks.OBSIDIAN);
        CompanionEntity c = companion(h, 4, 1, 8, true);
        java.util.List<BlockPos> tops = java.util.List.of(new BlockPos(4, 4, PORTAL_Z), new BlockPos(7, 4, PORTAL_Z),
                new BlockPos(9, 4, PORTAL_Z), new BlockPos(12, 4, PORTAL_Z));
        int[] gone = {0}, worst = {0}, supports = {0};
        long[] firstBreak = {-1}, firstTaken = {-1};
        h.onEachTick(() -> {
            supports[0] = Math.max(supports[0], c.getTemporarySupportCount());
            int mined = mined(h, tops);
            if (mined > gone[0]) {
                gone[0] = mined;
                // The corners broken before this one: their drops must already be in the bag — the next block went over the drop.
                worst[0] = Math.max(worst[0], (mined - 1) - count(c, Items.RAW_GOLD));
                if (firstBreak[0] < 0) firstBreak[0] = h.getTick();
            }
            if (firstBreak[0] >= 0 && firstTaken[0] < 0 && count(c, Items.RAW_GOLD) > 0) firstTaken[0] = h.getTick();
        });
        var started = c.startWork("mine_ore", "minecraft:gold_ore", 4);
        h.assertTrue(started.success(), "The ore order was not taken: " + started.message());
        h.succeedWhen(() -> {
            h.assertTrue(mined(h, tops) == 4, "Only " + mined(h, tops) + " of the top corners were mined: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.RAW_GOLD) >= 4, "The four drops are not in the bag: " + count(c, Items.RAW_GOLD));
            h.assertTrue(worst[0] <= 0, "A corner was broken while the drop of the one before still lay on the ground: " + worst[0]
                    + " drop(s) behind at " + c.getLastTaskResult());
            h.assertTrue(firstTaken[0] >= 0 && firstTaken[0] - firstBreak[0] <= 120, "The first drop took "
                    + (firstTaken[0] - firstBreak[0]) + " ticks to be taken after its corner broke (broken " + firstBreak[0]
                    + ", taken " + firstTaken[0] + "): " + c.getLastTaskResult());
            h.assertTrue(supports[0] <= 1, "A column was raised for corners in reach: " + supports[0]);
        });
    }

    private static int mined(GameTestHelper h, java.util.List<BlockPos> corners) {
        int taken = 0;
        for (BlockPos pos : corners) if (h.getBlockState(pos).isAir()) taken++;
        return taken;
    }

    private static void scene(GameTestHelper h, Block floor) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), floor);
        portal(h, 4, PORTAL_Y, PORTAL_Z);
        portal(h, 9, PORTAL_Y, PORTAL_Z);
    }

    private static void portal(GameTestHelper h, int x, int y, int z) {
        for (int dx = 0; dx < 4; dx++) for (int dy = 0; dy < 4; dy++) {
            boolean side = dx == 0 || dx == 3, top = dy == 0 || dy == 3;
            boolean corner = side && top;
            h.setBlock(new BlockPos(x + dx, y + dy, z), corner ? Blocks.GOLD_ORE : side || top ? Blocks.OBSIDIAN : Blocks.NETHER_PORTAL);
        }
    }

    private static java.util.List<BlockPos> corners() {
        return java.util.List.of(new BlockPos(4, PORTAL_Y, PORTAL_Z), new BlockPos(7, PORTAL_Y, PORTAL_Z),
                new BlockPos(4, 4, PORTAL_Z), new BlockPos(7, 4, PORTAL_Z),
                new BlockPos(9, PORTAL_Y, PORTAL_Z), new BlockPos(12, PORTAL_Y, PORTAL_Z),
                new BlockPos(9, 4, PORTAL_Z), new BlockPos(12, 4, PORTAL_Z));
    }

    private static CompanionEntity companion(GameTestHelper h, int x, int y, int z, boolean withSoil) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), x, y, z);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(c.getX() - 2, c.getY(), c.getZ() - 2);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(32);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        if (withSoil) c.setItem(1, new ItemStack(Items.DIRT, 16));
        return c;
    }

    private static int count(CompanionEntity c, Item item) {
        int total = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) total += c.getItem(slot).getCount();
        for (net.minecraft.world.entity.EquipmentSlot slot : new net.minecraft.world.entity.EquipmentSlot[]{
                net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.entity.EquipmentSlot.OFFHAND})
            if (c.getItemBySlot(slot).is(item)) total += c.getItemBySlot(slot).getCount();
        return total;
    }
}
