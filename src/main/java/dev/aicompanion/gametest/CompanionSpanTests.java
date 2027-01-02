package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** In game 30.12, under a Nether fortress: he came up twenty blocks on a column of his own and stood there, eight blocks of air from the player. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSpanTests {
    private static final int FLOOR = 20, DEEP = 8;

    private CompanionSpanTests() { }

    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void fromTheTopOfHisColumnHeLaysABridgeToThePlayer(GameTestHelper h) {
        CompanionEntity c = column(h, true);
        h.succeedWhen(() -> {
            h.assertTrue(c.distanceToSqr(owner(h, c)) <= 16 && c.getY() > h.absolutePos(new BlockPos(0, FLOOR - 1, 0)).getY(), "Not with the player: " + at(h, c) + " | " + c.getLastTaskResult());
            h.assertTrue(c.getHealth() == c.getMaxHealth() && count(c) < 64 && count(c) >= 64 - 10, "Hurt, or not a bridge of a few blocks: " + c.getHealth() + ", " + count(c));
        });
    }

    /** A ghast flies in when the bridge is part laid: back to his column, there while it is in sight, then on over the blocks already laid. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aGhastSendsHimBackAlongHisBridgeTillItIsGone(GameTestHelper h) {
        CompanionEntity c = column(h, true);
        Ghast[] ghast = {null};
        int[] left = {0};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(count(c) <= 61, "No bridge yet: " + at(h, c)))
                .thenExecute(() -> { ghast[0] = h.spawn(EntityType.GHAST, 12, FLOOR + 2, 24); ghast[0].setNoAi(true); ghast[0].setNoGravity(true); })
                .thenWaitUntil(() -> h.assertTrue(h.relativePos(c.blockPosition()).getX() <= 8, "Still on the bridge: " + at(h, c) + " | " + c.getLastTaskResult()))
                .thenExecute(() -> left[0] = count(c))
                .thenExecuteAfter(300, () -> {
                    h.assertTrue(h.relativePos(c.blockPosition()).getX() <= 8 && count(c) == left[0], "Out again under the ghast: " + at(h, c) + ", " + count(c));
                    ghast[0].discard();
                })
                .thenWaitUntil(() -> h.assertTrue(c.distanceToSqr(owner(h, c)) <= 16 && c.getY() > h.absolutePos(new BlockPos(0, FLOOR - 1, 0)).getY()
                        && c.getHealth() == c.getMaxHealth() && count(c) >= 64 - 10, "Not with the player: " + at(h, c) + ", " + count(c) + " | " + c.getLastTaskResult()))
                .thenSucceed();
    }

    /** The same ghast, and he has a bow: shot from where the bridge began, then the bridge goes on. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void withABowHeShootsTheGhastFromTheStartOfHisBridge(GameTestHelper h) {
        CompanionEntity c = column(h, true);
        c.setItem(1, new ItemStack(Items.BOW));
        c.setItem(2, new ItemStack(Items.ARROW, 32));
        Ghast[] ghast = {null};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(count(c) <= 61, "No bridge yet: " + at(h, c)))
                .thenExecute(() -> { ghast[0] = h.spawn(EntityType.GHAST, 12, FLOOR + 2, 24); ghast[0].setNoAi(true); ghast[0].setNoGravity(true); })
                .thenWaitUntil(() -> h.assertTrue(!ghast[0].isAlive(), "The ghast has " + ghast[0].getHealth() + "; he is at " + at(h, c) + ", target " + c.getTarget() + " | " + c.getLastTaskResult()))
                .thenExecute(() -> h.assertTrue(h.relativePos(c.blockPosition()).getX() <= 8, "Shot it from the bridge: " + at(h, c)))
                .thenWaitUntil(() -> h.assertTrue(c.distanceToSqr(owner(h, c)) <= 16 && c.getY() > h.absolutePos(new BlockPos(0, FLOOR - 1, 0)).getY(), "Not with the player: " + at(h, c) + " | " + c.getLastTaskResult()))
                .thenSucceed();
    }

    /** The player over there is farther off than he fights beside them: the ghast that keeps him off the bridge is shot all the same (live 02.01). */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void theGhastBetweenHimAndAFarPlayerIsShotToo(GameTestHelper h) { farOver(h, false); }

    /** The ghast is there before the first block is laid. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aGhastAboutBeforeTheBridgeIsShotFirst(GameTestHelper h) { farOver(h, true); }

    /** Flown off farther than an arrow goes, still in sight: no target to stand with (he neither shot nor laid his bridge). */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aGhastOutOfABowsReachIsLetGo(GameTestHelper h) {
        CompanionEntity c = column(h, true);
        for (int x = 21; x <= 28; x++) for (int z = 13; z <= 17; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.NETHER_BRICKS);
        BlockPos far = h.absolutePos(new BlockPos(28, FLOOR, 15));
        owner(h, c).teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        c.setItem(1, new ItemStack(Items.BOW));
        c.setItem(2, new ItemStack(Items.ARROW, 32));
        Ghast ghast = h.spawn(EntityType.GHAST, 12, FLOOR + 2, 24);
        ghast.setNoAi(true); ghast.setNoGravity(true);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(c.getTarget() == ghast, "Not his target: " + c.getTarget() + " | " + c.getLastTaskResult()))
                .thenExecute(() -> ghast.moveTo(ghast.getX(), ghast.getY() + 38, ghast.getZ()))
                .thenExecuteAfter(60, () -> h.assertTrue(c.hasLineOfSight(ghast) && c.distanceTo(ghast) < 46, "The scene: he does not see it at " + c.distanceTo(ghast)))
                .thenExecuteAfter(1, () -> h.assertTrue(c.getTarget() == null, "Still his target at " + c.distanceTo(ghast)))
                .thenSucceed();
    }

    private static void farOver(GameTestHelper h, boolean before) {
        CompanionEntity c = column(h, true);
        for (int x = 21; x <= 28; x++) for (int z = 13; z <= 17; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.NETHER_BRICKS);
        BlockPos far = h.absolutePos(new BlockPos(28, FLOOR, 15));
        owner(h, c).teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        c.setItem(1, new ItemStack(Items.BOW));
        c.setItem(2, new ItemStack(Items.ARROW, 32));
        Ghast[] ghast = {null};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(before || count(c) <= 61, "No bridge yet: " + at(h, c)))
                .thenExecute(() -> { ghast[0] = h.spawn(EntityType.GHAST, 12, FLOOR + 2, 24); ghast[0].setNoAi(true); ghast[0].setNoGravity(true); })
                .thenWaitUntil(() -> h.assertTrue(!ghast[0].isAlive(), "The ghast has " + ghast[0].getHealth() + "; he is at " + at(h, c) + ", target " + c.getTarget() + " | " + c.getLastTaskResult()))
                .thenExecute(() -> h.assertTrue(h.relativePos(c.blockPosition()).getX() <= 8, "Shot it from the bridge: " + at(h, c)))
                .thenWaitUntil(() -> h.assertTrue(c.distanceToSqr(owner(h, c)) <= 16 && c.getY() > h.absolutePos(new BlockPos(0, FLOOR - 1, 0)).getY(), "Not with the player: " + at(h, c) + " | " + c.getLastTaskResult()))
                .thenSucceed();
    }

    /** From right under the ledge the player stands on: aside, up his own column, then over to him. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void fromTheFloorBelowHeClimbsAndCrosses(GameTestHelper h) {
        CompanionEntity c = column(h, true);
        BlockPos below = h.absolutePos(new BlockPos(18, FLOOR - DEEP, 15));
        c.moveTo(below.getX() + .5, below.getY(), below.getZ() + .5, 0, 0);
        h.succeedWhen(() -> h.assertTrue(c.distanceToSqr(owner(h, c)) <= 16 && c.getY() > h.absolutePos(new BlockPos(0, FLOOR - 1, 0)).getY() && c.getHealth() == c.getMaxHealth(),
                "Not with the player: " + at(h, c) + ", health " + c.getHealth() + " | " + c.getLastTaskResult()));
    }

    /** The switch of the ways he builds is off, or the player hangs in the air: no block of his is laid. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void switchedOffHeLaysNone(GameTestHelper h) {
        CompanionEntity c = column(h, true);
        c.setBuildWay(false);
        stays(h, c);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void toAPlayerInTheAirHeLaysNone(GameTestHelper h) { stays(h, column(h, false)); }

    private static void stays(GameTestHelper h, CompanionEntity c) {
        h.runAtTickTime(500, () -> h.succeedIf(() -> h.assertTrue(count(c) == 64 && c.getHealth() == c.getMaxHealth(), "Laid all the same: " + count(c) + " left, at " + at(h, c))));
    }

    /** A column of stone he stands on, eight blocks over the floor, and the player's ledge as high, eight cells away. */
    private static CompanionEntity column(GameTestHelper h, boolean ledge) {
        for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 31, FLOOR + 10, 31)) {
            boolean wall = pos.getX() % 31 == 0 || pos.getZ() % 31 == 0;
            h.setBlock(pos, pos.getY() < FLOOR - DEEP + (wall ? 4 : 0) ? Blocks.BEDROCK : Blocks.AIR);
        }
        for (int y = FLOOR - DEEP; y < FLOOR; y++) h.setBlock(new BlockPos(8, y, 15), Blocks.OBSIDIAN);
        if (ledge) for (int x = 17; x <= 20; x++) for (int z = 13; z <= 17; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.NETHER_BRICKS);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 8, FLOOR, 15);
        var owner = h.makeMockServerPlayerInLevel();
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        BlockPos stand = h.absolutePos(new BlockPos(18, FLOOR, 15));
        owner.setNoGravity(!ledge);
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setOnGround(ledge);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        c.setFollowing(true);
        return c;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId()); }

    private static String at(GameTestHelper h, CompanionEntity c) { return c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString(); }

    private static int count(CompanionEntity c) {
        int count = c.getMainHandItem().is(Items.COBBLESTONE) ? c.getMainHandItem().getCount() : 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.COBBLESTONE)) count += c.getItem(slot).getCount();
        return count;
    }
}
