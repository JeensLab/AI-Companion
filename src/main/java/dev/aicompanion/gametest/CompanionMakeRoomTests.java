package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMakeRoom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionMultitaskSupport.owner;
import static dev.aicompanion.gametest.CompanionMultitaskSupport.setup;

/**
 * He is not in his owner's way (CompanionMakeRoom): a block put where the free companion stands makes him step aside over safe floor, and
 * in a 1x2 passage the two bodies do not shove each other.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMakeRoomTests {
    /** Where setup stands him. */
    private static final BlockPos CELL = new BlockPos(16, 1, 16);
    /** The player's held button: a use every four ticks, as the game repeats it; how long a man who must not move is watched. */
    private static final int REPEAT = 4, WATCH = 30;

    private CompanionMakeRoomTests() { }

    /** After «стой» too: the player's block is the newer word. The held button puts it in once he is out, and he does not come back. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void heStepsOutOfTheCellThePlayerPutsABlockIn(GameTestHelper h) {
        CompanionEntity c = still(h);
        ServerPlayer player = holding(h, c);
        place(h, player, CELL.below());
        h.assertTrue(h.getBlockState(CELL).isAir() && in(h, c, CELL), "The block went in with him in the cell, so the test proves nothing");
        int[] placed = {0};
        h.onEachTick(() -> {
            if (h.getTick() % REPEAT == 0 && h.getBlockState(CELL).isAir()) place(h, player, CELL.below());
            if (!h.getBlockState(CELL).isAir()) placed[0]++;
        });
        h.succeedWhen(() -> {
            h.assertTrue(placed[0] > WATCH, "The block is not in: him at " + c.position());
            h.assertTrue(!in(h, c, CELL), "He came back into the block: " + c.position());
        });
    }

    /** On a column with nothing round it he stays; with one cell of floor beside he takes that one and no other. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void heDoesNotStepOffAColumn(GameTestHelper h) {
        CompanionEntity c = still(h);
        ServerPlayer player = holding(h, c);
        BlockPos top = new BlockPos(16, 5, 16), safe = top.east();
        for (int y = 1; y < top.getY(); y++) h.setBlock(new BlockPos(16, y, 16), Blocks.STONE);
        Vec3 up = Vec3.atBottomCenterOf(h.absolutePos(top));
        c.teleportTo(up.x, up.y, up.z);
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> place(h, player, top.below()))
                .thenIdle(WATCH)
                .thenExecute(() -> {
                    h.assertTrue(c.position().distanceTo(up) < .1, "He left the only floor there was: " + c.position());
                    h.setBlock(safe.below(), Blocks.STONE);
                    place(h, player, top.below());
                })
                .thenWaitUntil(() -> h.assertTrue(!in(h, c, top) && c.onGround(), "He did not step to the floor beside: " + c.position()))
                .thenIdle(WATCH)
                .thenExecute(() -> h.assertTrue(c.blockPosition().equals(h.absolutePos(safe)), "He is not on the floor beside: " + c.position()))
                .thenSucceed();
    }

    /** Switched off, busy (his bag open), or a bench clicked without sneaking (it opens, no block is put): he stays. Otherwise he steps. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void heStaysWhenSwitchedOffBusyOrNothingIsPut(GameTestHelper h) {
        CompanionEntity c = still(h);
        ServerPlayer player = holding(h, c);
        BlockPos bench = CELL.west();
        Vec3 start = c.position();
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    CompanionMakeRoom.setOn(c, false);
                    place(h, player, CELL.below());
                })
                .thenIdle(WATCH)
                .thenExecute(() -> {
                    h.assertTrue(c.position().distanceTo(start) < .1, "He stepped with the switch off: " + c.position());
                    CompanionMakeRoom.setOn(c, true);
                    c.startOpen(player);
                    place(h, player, CELL.below());
                })
                .thenIdle(WATCH)
                .thenExecute(() -> {
                    h.assertTrue(c.position().distanceTo(start) < .1, "He stepped while busy: " + c.position());
                    c.stopOpen(player);
                    h.setBlock(bench, Blocks.CRAFTING_TABLE);
                    use(h, player, bench, Direction.EAST);
                })
                .thenIdle(WATCH)
                .thenExecute(() -> {
                    h.assertTrue(c.position().distanceTo(start) < .1, "He stepped for a bench that was only opened: " + c.position());
                    player.closeContainer();
                    place(h, player, CELL.below());
                })
                .thenWaitUntil(() -> h.assertTrue(!in(h, c, CELL), "He did not step aside at all, so the test proves nothing: " + c.position()))
                .thenSucceed();
    }

    /** Walls on two opposite sides: neither body moves the other. A mob still does, and with one wall only the two shove as before. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void heDoesNotShoveHisOwnerInATunnel(GameTestHelper h) {
        CompanionEntity c = still(h);
        ServerPlayer player = owner(h, c);
        for (int x = 14; x <= 18; x++) {
            for (int y = 1; y <= 2; y++) {
                h.setBlock(new BlockPos(x, y, 15), Blocks.STONE);
                h.setBlock(new BlockPos(x, y, 17), Blocks.STONE);
            }
        }
        Vec3 start = c.position();
        Pig[] pig = new Pig[1];
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    against(player, c);
                    // The player's own push on him, which the server makes; the other way of the two is his own tick.
                    c.push(player);
                    h.assertTrue(c.getDeltaMovement().horizontalDistanceSqr() < 1.0E-6, "The player's push moved him in the tunnel: " + c.getDeltaMovement());
                })
                .thenIdle(WATCH)
                .thenExecute(() -> {
                    h.assertTrue(c.position().distanceTo(start) < .02, "He was shoved along the tunnel: " + c.position().subtract(start));
                    h.assertTrue(player.getDeltaMovement().horizontalDistanceSqr() < 1.0E-6, "He shoved the player in the tunnel: " + player.getDeltaMovement());
                    player.teleportTo(start.x + 4, start.y, start.z);
                    pig[0] = h.spawnWithNoFreeWill(EntityType.PIG, CELL);
                    against(pig[0], c);
                })
                .thenWaitUntil(() -> h.assertTrue(c.position().distanceTo(start) > .1, "A mob no longer shoves him: " + c.position().subtract(start)))
                .thenExecute(() -> {
                    pig[0].discard();
                    for (int x = 14; x <= 18; x++) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, 17), Blocks.AIR);
                    c.teleportTo(start.x, start.y, start.z);
                    c.setDeltaMovement(Vec3.ZERO);
                    against(player, c);
                })
                .thenWaitUntil(() -> h.assertTrue(c.position().distanceTo(start) > .1, "With one wall they no longer shove: " + c.position().subtract(start)))
                .thenSucceed();
    }

    /** He stands as after «стой»: no stroll of his own moves him. */
    private static CompanionEntity still(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setFollowing(false);
        return c;
    }

    private static ServerPlayer holding(GameTestHelper h, CompanionEntity c) {
        ServerPlayer player = owner(h, c);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COBBLESTONE, 64));
        return player;
    }

    /** Another body overlapping his, a little to the east. */
    private static void against(Entity other, CompanionEntity c) {
        other.teleportTo(c.getX() + .3, c.getY(), c.getZ());
        other.setDeltaMovement(Vec3.ZERO);
    }

    /** A right click on the top of the block at {@code on}, the way the server takes the player's packet. */
    private static void place(GameTestHelper h, ServerPlayer player, BlockPos on) { use(h, player, on, Direction.UP); }

    private static void use(GameTestHelper h, ServerPlayer player, BlockPos on, Direction face) {
        BlockPos at = h.absolutePos(on);
        var hit = new BlockHitResult(Vec3.atCenterOf(at).relative(face, .5), face, at, false);
        player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
    }

    private static boolean in(GameTestHelper h, CompanionEntity c, BlockPos cell) {
        return c.getBoundingBox().intersects(new AABB(h.absolutePos(cell)));
    }
}
