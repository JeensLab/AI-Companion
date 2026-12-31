package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallSignBlock;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * In game 31.12, the End: up his own column against a crystal's tower to the player on top, stopped by the bars of its cage, and there he
 * stood when the player had flown down, till the dragon knocked him into the void. The tower, the bars and the heights are of that place.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOwnColumnTests {
    private static final int GROUND = 2, TOP = 20, STOPPED = TOP - 3;
    /** The corner cell of the tower's square: obsidian on two sides of it, a bar of the cage over it. */
    private static final BlockPos FOOT = new BlockPos(15, GROUND, 18);
    private static final BlockPos ON_TOWER = new BlockPos(13, TOP, 16), BELOW = new BlockPos(23, GROUND, 10);

    private CompanionOwnColumnTests() { }

    @GameTest(template = "tall_tree", timeoutTicks = 1800, skyAccess = true)
    public static void hisColumnByTheTowerIsComeDownToThePlayer(GameTestHelper h) { comesDown(h, false); }

    /** As he had it that day: the bucket catches him, the column stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 1800, skyAccess = true)
    public static void withAWaterBucketHeStepsOffHisColumnByTheTower(GameTestHelper h) { comesDown(h, true); }

    private static void comesDown(GameTestHelper h, boolean bucket) {
        CompanionEntity c = climber(h);
        if (bucket) c.setItem(2, new ItemStack(Items.WATER_BUCKET));
        h.startSequence()
                .thenWaitUntil(() -> up(h, c))
                .thenExecute(() -> {
                    // The world left and entered again on top of it: still his.
                    var saved = new net.minecraft.nbt.CompoundTag();
                    c.recovery.save(saved);
                    c.recovery.load(new net.minecraft.nbt.CompoundTag());
                    h.assertTrue(!c.recovery.raised(c.blockPosition().below()), "Known without the save");
                    c.recovery.load(saved);
                    move(h, c, BELOW);
                })
                .thenWaitUntil(() -> h.assertTrue(c.onGround() && y(h, c) == GROUND && c.distanceToSqr(player(h, c)) <= 20,
                        "Not with the player: " + at(h, c) + " | " + c.watchDetail()))
                // Down for good, not up again.
                .thenExecuteFor(200, () -> h.assertTrue(y(h, c) == GROUND, "Up again: " + at(h, c)))
                .thenExecute(() -> {
                    h.assertTrue(c.getHealth() == c.getMaxHealth(), "Hurt coming down: " + c.getHealth());
                    if (!bucket) h.assertTrue(count(c, Items.COBBLESTONE) == 17, "Not all his blocks are back: " + count(c, Items.COBBLESTONE));
                })
                .thenSucceed();
    }

    /** The player over on another height far off, higher than he is: down all the same, over to him, and no second column by the tower. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, skyAccess = true)
    public static void toAPlayerOnAFarTowerHeComesDownOnce(GameTestHelper h) { farTower(h, TOP); }

    /** On a height like his own, with blocks to spare and open air over him: no column of his goes up to there, so none is waited for (live, 31.12). */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, skyAccess = true)
    public static void toAPlayerAsHighOnAFarTowerHeComesDownWithBlocksLeft(GameTestHelper h) { farTower(h, STOPPED); }

    private static void farTower(GameTestHelper h, int top) {
        BlockPos by = new BlockPos(-8, 0, -11), far = new BlockPos(29, top, 29);
        CompanionEntity c = climber(h, by);
        for (BlockPos pos : BlockPos.betweenClosed(far.offset(-1, GROUND - top, -1), far.offset(1, -1, 1))) h.setBlock(pos, Blocks.OBSIDIAN);
        h.startSequence()
                .thenWaitUntil(() -> up(h, c, by))
                .thenExecute(() -> {
                    if (top == STOPPED) {
                        for (int y = 0; y <= 5; y++) h.setBlock(FOOT.offset(by).atY(STOPPED + y), Blocks.AIR);
                        c.setItem(3, new ItemStack(Items.COBBLESTONE, 64));
                    }
                    move(h, c, far);
                })
                .thenWaitUntil(() -> h.assertTrue(y(h, c) == GROUND, "Still on top: " + at(h, c) + " | " + c.watchDetail()))
                .thenWaitUntil(() -> h.assertTrue(player(h, c).position().subtract(c.position()).horizontalDistance() < 8, "Not over to him: " + at(h, c) + " | " + c.watchDetail()))
                .thenExecuteFor(400, () -> {
                    for (BlockPos pos : BlockPos.betweenClosed(FOOT.offset(by).offset(-1, 0, -1), FOOT.offset(by).offset(2, 3, 2)))
                        h.assertTrue(!h.getBlockState(pos).is(Blocks.COBBLESTONE), "A second column by the tower");
                    h.assertTrue(c.getHealth() == c.getMaxHealth(), "Hurt: " + c.getHealth());
                })
                .thenSucceed();
    }

    /** The player three blocks over him, behind the bars: the column is his way up and stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, skyAccess = true)
    public static void underThePlayerHeKeepsHisColumn(GameTestHelper h) { stays(h, c -> { }); }

    /** Told to stay on top of it, he stays, the player below or not. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, skyAccess = true)
    public static void toldToStayHeKeepsHisColumn(GameTestHelper h) {
        stays(h, c -> { c.setFollowing(false); move(h, c, BELOW); });
    }

    /** With the switch «Слезает со столба» off. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, skyAccess = true)
    public static void switchedOffHeKeepsHisColumn(GameTestHelper h) {
        stays(h, c -> { c.setColumnDescent(false); move(h, c, BELOW); });
    }

    /** The player's own block set into the column: he comes down to it at most, and it is not broken. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500, skyAccess = true)
    public static void thePlayersBlockInHisColumnStays(GameTestHelper h) { downToAtMost(h, (c, pos) -> placed(h, pos, player(h, c))); }

    /** Another player's block there, of the same kind as his, is no more his to break. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500, skyAccess = true)
    public static void anotherPlayersBlockInHisColumnStays(GameTestHelper h) { downToAtMost(h, (c, pos) -> placed(h, pos, h.makeMockServerPlayerInLevel())); }

    /** A sign the player hung on the column would come off with the block it hangs on. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500, skyAccess = true)
    public static void aSignOnHisColumnStays(GameTestHelper h) {
        BlockPos sign = FOOT.above(8).east();
        downToAtMost(h, (c, pos) -> h.setBlock(sign, Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.EAST)),
                () -> h.assertBlockPresent(Blocks.OAK_WALL_SIGN, sign));
    }

    /** So would a frame. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500, skyAccess = true)
    public static void aFrameOnHisColumnStays(GameTestHelper h) {
        BlockPos frame = FOOT.above(8).east();
        downToAtMost(h, (c, pos) -> h.getLevel().addFreshEntity(new ItemFrame(h.getLevel(), h.absolutePos(frame), Direction.EAST)),
                () -> h.assertEntityPresent(EntityType.ITEM_FRAME, frame));
    }

    private static void placed(GameTestHelper h, BlockPos pos, ServerPlayer by) {
        h.setBlock(pos, Blocks.COBBLESTONE);
        NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(pos)),
                Blocks.AIR.defaultBlockState(), by));
    }

    private static void downToAtMost(GameTestHelper h, java.util.function.BiConsumer<CompanionEntity, BlockPos> then) { downToAtMost(h, then, () -> { }); }

    private static void downToAtMost(GameTestHelper h, java.util.function.BiConsumer<CompanionEntity, BlockPos> then, Runnable stays) {
        CompanionEntity c = climber(h);
        BlockPos kept = FOOT.above(8);
        h.startSequence()
                .thenWaitUntil(() -> up(h, c))
                .thenExecute(() -> { then.accept(c, kept); move(h, c, BELOW); })
                .thenExecuteFor(500, () -> {
                    stays.run();
                    h.assertBlockPresent(Blocks.COBBLESTONE, kept);
                    h.assertTrue(y(h, c) > kept.getY() && c.getHealth() == c.getMaxHealth(), "Past the kept block or hurt: " + at(h, c));
                })
                .thenSucceed();
    }

    private static void stays(GameTestHelper h, java.util.function.Consumer<CompanionEntity> then) {
        CompanionEntity c = climber(h);
        h.startSequence()
                .thenWaitUntil(() -> up(h, c))
                .thenExecute(() -> then.accept(c))
                .thenExecuteFor(300, () -> {
                    h.assertTrue(y(h, c) == STOPPED, "Left his place: " + at(h, c) + " | " + c.watchDetail());
                    for (int y = GROUND; y < STOPPED; y++) h.assertBlockPresent(Blocks.COBBLESTONE, FOOT.atY(y));
                })
                .thenSucceed();
    }

    /** At the foot of the tower with the player on it; the blocks he has are his own to climb with, too few for a way aside. */
    private static CompanionEntity climber(GameTestHelper h) { return climber(h, BlockPos.ZERO); }

    private static CompanionEntity climber(GameTestHelper h, BlockPos by) {
        BlockPos foot = FOOT.offset(by), tower = ON_TOWER.offset(by);
        for (BlockPos pos : BlockPos.betweenClosed(1, 1, 1, 30, TOP + 6, 30)) h.setBlock(pos, pos.getY() == 1 ? Blocks.END_STONE : Blocks.AIR);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            if (dx * dx + dz * dz <= 5) for (int y = GROUND; y < TOP; y++) h.setBlock(tower.offset(dx, y - TOP, dz), Blocks.OBSIDIAN);
            if (Math.abs(dx) == 2 || Math.abs(dz) == 2) for (int y = 0; y < 3; y++) h.setBlock(tower.offset(dx, y, dz), Blocks.IRON_BARS);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), foot.getX(), foot.getY(), foot.getZ());
        var player = h.makeMockServerPlayerInLevel();
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        move(h, c, tower);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 17));
        c.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        c.setFollowing(true);
        return c;
    }

    private static void up(GameTestHelper h, CompanionEntity c) { up(h, c, BlockPos.ZERO); }

    private static void up(GameTestHelper h, CompanionEntity c, BlockPos by) {
        h.assertTrue(c.onGround() && y(h, c) == STOPPED && !c.isSelfRescuing(), "Not up his column yet: " + at(h, c) + " | " + c.watchDetail());
        h.assertTrue(Direction.Plane.HORIZONTAL.stream().anyMatch(side -> h.getBlockState(FOOT.offset(by).above(5).relative(side)).is(Blocks.OBSIDIAN)), "The column does not touch the tower");
    }

    private static void move(GameTestHelper h, CompanionEntity c, BlockPos to) {
        var at = h.absolutePos(to).getBottomCenter();
        player(h, c).teleportTo(at.x, at.y, at.z);
        player(h, c).setOnGround(true);
    }

    private static ServerPlayer player(GameTestHelper h, CompanionEntity c) { return (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId()); }
    private static int y(GameTestHelper h, CompanionEntity c) { return h.relativePos(c.blockPosition()).getY(); }
    private static String at(GameTestHelper h, CompanionEntity c) { return h.relativePos(c.blockPosition()).toShortString(); }

    private static int count(CompanionEntity c, Item item) {
        int count = c.getMainHandItem().is(item) ? c.getMainHandItem().getCount() : 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }
}
