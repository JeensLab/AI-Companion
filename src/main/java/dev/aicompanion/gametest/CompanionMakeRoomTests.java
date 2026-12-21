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
import net.minecraft.world.level.block.Block;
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

    /** On a column of ice with nothing round it he stays; with one cell of ice beside he takes that one, no other, and does not slide off it. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void heDoesNotStepOffAColumn(GameTestHelper h) {
        CompanionEntity c = still(h);
        ServerPlayer player = holding(h, c);
        BlockPos top = new BlockPos(16, 5, 16), safe = top.east();
        for (int y = 1; y < top.getY(); y++) h.setBlock(new BlockPos(16, y, 16), Blocks.PACKED_ICE);
        Vec3 up = Vec3.atBottomCenterOf(h.absolutePos(top));
        c.teleportTo(up.x, up.y, up.z);
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> place(h, player, top.below()))
                .thenIdle(WATCH)
                .thenExecute(() -> {
                    h.assertTrue(c.position().distanceTo(up) < .1, "He left the only floor there was: " + c.position());
                    h.setBlock(safe.below(), Blocks.PACKED_ICE);
                    place(h, player, top.below());
                })
                .thenWaitUntil(() -> h.assertTrue(!in(h, c, top) && c.onGround(), "He did not step to the floor beside: " + c.position()))
                .thenIdle(WATCH)
                .thenExecute(() -> h.assertTrue(c.blockPosition().equals(h.absolutePos(safe)), "He is not on the floor beside: " + c.position()))
                .thenSucceed();
    }

    /** The shortest way is into the player, who stands in the next cell: he takes the longer one, the other way of a passage. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void heStepsAwayFromThePlayerNotIntoHim(GameTestHelper h) {
        CompanionEntity c = still(h);
        ServerPlayer player = holding(h, c);
        for (int x = 14; x <= 18; x++) {
            for (int y = 1; y <= 2; y++) {
                h.setBlock(new BlockPos(x, y, 15), Blocks.STONE);
                h.setBlock(new BlockPos(x, y, 17), Blocks.STONE);
            }
        }
        Vec3 middle = c.position(), near = middle.add(.3, 0, 0), beside = middle.add(1, 0, 0);
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    player.teleportTo(beside.x, beside.y, beside.z);
                    c.teleportTo(near.x, near.y, near.z);
                    place(h, player, CELL.below());
                })
                .thenWaitUntil(() -> h.assertTrue(!in(h, c, CELL), "He did not leave the cell: " + c.position().subtract(middle)))
                .thenIdle(WATCH)
                .thenExecute(() -> {
                    h.assertTrue(c.getX() < middle.x - .5, "He went towards the player: " + c.position().subtract(middle));
                    h.assertTrue(!c.getBoundingBox().intersects(player.getBoundingBox()), "He stands in the player: " + c.position().subtract(middle));
                })
                .thenSucceed();
    }

    /** The only way out is over a path, a carpet or a slab, which the fight's footwork refuses; and beside magma, away from it. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void heStepsOntoAPathACarpetASlabOrAwayFromMagma(GameTestHelper h) {
        CompanionEntity c = still(h);
        ServerPlayer player = holding(h, c);
        BlockPos out = CELL.west(), hot = CELL.east();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                if (x == 0 && z == 0 || x == -1 && z == 0) continue;
                for (int y = 0; y <= 1; y++) h.setBlock(CELL.offset(x, y, z), Blocks.STONE);
            }
        }
        Vec3 middle = c.position();
        var sequence = h.startSequence().thenIdle(10);
        BlockPos[] at = {out.below(), out, out, hot.below()};
        Block[] floors = {Blocks.DIRT_PATH, Blocks.WHITE_CARPET, Blocks.STONE_SLAB, Blocks.MAGMA_BLOCK};
        for (int i = 0; i < floors.length; i++) {
            BlockPos cell = at[i];
            Block floor = floors[i];
            boolean magma = floor == Blocks.MAGMA_BLOCK;
            // By the magma he starts a little towards it, so the nearer way would be onto it.
            Vec3 start = magma ? middle.add(.1, 0, 0) : middle;
            sequence.thenExecute(() -> {
                        if (magma) for (int y = 0; y <= 1; y++) h.setBlock(hot.above(y), Blocks.AIR);
                        h.setBlock(cell, floor);
                        c.teleportTo(start.x, start.y, start.z);
                        c.setDeltaMovement(Vec3.ZERO);
                    })
                    .thenIdle(5)
                    .thenExecute(() -> place(h, player, CELL.below()))
                    .thenIdle(WATCH)
                    .thenExecute(() -> {
                        h.assertTrue(!in(h, c, CELL) && c.blockPosition().getX() == h.absolutePos(out).getX(),
                                "He did not step out by " + floor.getDescriptionId() + ": " + c.position().subtract(middle));
                        h.setBlock(cell, cell.getY() < CELL.getY() ? Blocks.BEDROCK : Blocks.AIR);
                    });
        }
        sequence.thenSucceed();
    }

    /** He hangs a little over the lower cell beside: a fence there stands half a block over its cell, so he has to move back for it. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void heStepsOutOfTheWayOfAFenceBesideAndBelow(GameTestHelper h) {
        CompanionEntity c = still(h);
        ServerPlayer player = holding(h, c);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.OAK_FENCE, 64));
        h.setBlock(CELL, Blocks.STONE);
        BlockPos fence = CELL.east();
        Vec3 over = Vec3.atBottomCenterOf(h.absolutePos(CELL.above())).add(.3, 0, 0);
        h.startSequence()
                .thenExecute(() -> c.teleportTo(over.x, over.y, over.z))
                .thenIdle(10)
                .thenExecute(() -> {
                    place(h, player, fence.below());
                    h.assertTrue(h.getBlockState(fence).isAir(), "The fence went in with him over it, so the test proves nothing");
                })
                .thenIdle(WATCH)
                .thenExecute(() -> {
                    place(h, player, fence.below());
                    h.assertTrue(h.getBlockState(fence).is(Blocks.OAK_FENCE), "The fence is not in: him at " + c.position().subtract(over));
                    h.assertTrue(Math.abs(c.getY() - over.y) < .01, "He left the block he stood on: " + c.position().subtract(over));
                })
                .thenSucceed();
    }

    /**
     * Switched off, busy (his bag open), a bench, an ender chest or a trapdoor clicked without sneaking (it opens, no block is put), or a
     * cactus on bare floor (never put): he stays. Otherwise he steps.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void heStaysWhenSwitchedOffBusyOrNothingIsPut(GameTestHelper h) {
        CompanionEntity c = still(h);
        ServerPlayer player = holding(h, c);
        BlockPos bench = CELL.west();
        Vec3 start = c.position();
        var sequence = h.startSequence();
        sequence.thenIdle(10)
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
                });
        for (Block opened : new Block[]{Blocks.CRAFTING_TABLE, Blocks.ENDER_CHEST, Blocks.OAK_TRAPDOOR}) {
            sequence.thenExecute(() -> {
                        h.setBlock(bench, opened);
                        use(h, player, bench, Direction.EAST);
                    })
                    .thenIdle(WATCH)
                    .thenExecute(() -> {
                        h.assertTrue(c.position().distanceTo(start) < .1, "He stepped for a click on " + opened.getDescriptionId() + ": " + c.position());
                        player.closeContainer();
                    });
        }
        sequence.thenExecute(() -> {
                    h.setBlock(bench, Blocks.AIR);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CACTUS));
                    place(h, player, CELL.below());
                })
                .thenIdle(WATCH)
                .thenExecute(() -> {
                    h.assertTrue(c.position().distanceTo(start) < .1, "He stepped for a cactus that is never put: " + c.position());
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COBBLESTONE, 64));
                    place(h, player, CELL.below());
                })
                .thenWaitUntil(() -> h.assertTrue(!in(h, c, CELL), "He did not step aside at all, so the test proves nothing: " + c.position()))
                .thenSucceed();
    }

    /** Walls on two opposite sides: neither body moves the other. A mob still does; with one wall, or on an open path, the two shove as before. */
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
                .thenExecute(() -> {
                    // A path is a sixteenth low: his feet are in its own cell, between the floor blocks on both sides.
                    for (int x = 14; x <= 18; x++) {
                        for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, 15), Blocks.AIR);
                        h.setBlock(new BlockPos(x, 0, 16), Blocks.DIRT_PATH);
                    }
                    c.teleportTo(start.x, start.y - 1 / 16.0, start.z);
                    c.setDeltaMovement(Vec3.ZERO);
                    against(player, c);
                })
                .thenWaitUntil(() -> h.assertTrue(c.position().distanceTo(start.add(0, -1 / 16.0, 0)) > .1,
                        "On an open path they no longer shove: " + c.position().subtract(start)))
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
