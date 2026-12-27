package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.fml.loading.FMLPaths;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Pushed off the way he walks, he goes back to it (CompanionStepWatch, ticket 81). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionStepWatchTests {
    private static final int FEET = 2, MIDDLE = 15;

    /**
     * The door of a house cut from a live game (26.12): water flows along the wall, away from the door. Coming along the wall against it,
     * he passed the cell before the door at its edge and was swept into the wall beside the door, where he stood for 65 s.
     */
    @GameTest(template = "house_door_current", timeoutTicks = 400)
    public static void entersADoorBesideACurrent(GameTestHelper h) {
        CompanionEntity c = spawn(h, new Vec3(10.5, 3, 7.5));
        BlockPos goal = h.absolutePos(new BlockPos(6, 3, 4));
        h.onEachTick(() -> walk(c, goal));
        h.succeedWhen(() -> h.assertTrue(c.blockPosition().equals(goal), "Not in the house, at " + c.position().subtract(h.absoluteVec(Vec3.ZERO))));
    }

    /**
     * Put behind a wall in the middle of a walk, as by a blow: the next node is straight through it. He comes back along the wall, and
     * with that node behind it too, the way is searched again from where he stands.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void searchesAnewFromBehindAWall(GameTestHelper h) {
        lane(h, 2);
        box(h, 6, FEET, MIDDLE, 22, FEET + 3, MIDDLE, Blocks.BEDROCK);
        CompanionEntity c = spawn(h, new Vec3(4.5, FEET, MIDDLE - .5));
        BlockPos goal = h.absolutePos(new BlockPos(24, FEET, MIDDLE - 1));
        boolean[] pushed = {false};
        h.onEachTick(() -> {
            if (!pushed[0] && c.position().x - h.absoluteVec(Vec3.ZERO).x > 14) {
                pushed[0] = true;
                Vec3 behind = h.absoluteVec(new Vec3(14.3, FEET, MIDDLE + 1.5));
                c.setPos(behind.x, behind.y, behind.z);
            }
            walk(c, goal);
        });
        h.succeedWhen(() -> {
            h.assertTrue(pushed[0] && c.blockPosition().equals(goal), "Not there, at " + at(h, c));
            h.assertTrue(!jammed(c).isEmpty(), "No step_jammed in the journal");
        });
    }

    /** A cow stands in the only passage: he waits behind it, the way is not at fault. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void keepsHisWayBehindACow(GameTestHelper h) {
        lane(h, 0);
        Cow cow = h.spawn(EntityType.COW, new BlockPos(12, FEET, MIDDLE));
        cow.setNoAi(true);
        CompanionEntity c = spawn(h, new Vec3(4.5, FEET, MIDDLE + .5));
        BlockPos goal = h.absolutePos(new BlockPos(20, FEET, MIDDLE));
        h.onEachTick(() -> {
            walk(c, goal);
            if (h.getTick() < 200) return;
            h.assertTrue(c.position().x - h.absoluteVec(Vec3.ZERO).x > 10, "Did not come up to the cow, at " + at(h, c));
            h.assertTrue(jammed(c).isEmpty(), "Counted as jammed behind a cow: " + jammed(c));
            h.succeed();
        });
    }

    /** A door, a gate, shallow water, a jump over a pit and a ladder: an ordinary walk is never counted as jammed. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void neverCountsAnOrdinaryWalkAsJammed(GameTestHelper h) {
        int feet = 6;
        box(h, 0, 0, MIDDLE - 2, 31, feet + 8, MIDDLE + 2, Blocks.BEDROCK);
        box(h, 2, feet, MIDDLE, 28, feet + 6, MIDDLE, Blocks.AIR);
        box(h, 6, feet + 2, MIDDLE, 6, feet + 6, MIDDLE, Blocks.BEDROCK);
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        h.setBlock(new BlockPos(6, feet, MIDDLE), door);
        h.setBlock(new BlockPos(6, feet + 1, MIDDLE), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        h.setBlock(new BlockPos(9, feet, MIDDLE), Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.EAST));
        box(h, 12, feet - 1, MIDDLE, 14, feet - 1, MIDDLE, Blocks.WATER);
        box(h, 17, feet - 2, MIDDLE, 17, feet - 1, MIDDLE, Blocks.AIR);
        box(h, 22, feet, MIDDLE, 28, feet + 2, MIDDLE, Blocks.BEDROCK);
        for (int y = feet; y <= feet + 2; y++) h.setBlock(new BlockPos(21, y, MIDDLE), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        CompanionEntity c = spawn(h, new Vec3(3.5, feet, MIDDLE + .5));
        BlockPos goal = h.absolutePos(new BlockPos(26, feet + 3, MIDDLE));
        h.onEachTick(() -> walk(c, goal));
        h.succeedWhen(() -> {
            h.assertTrue(c.blockPosition().equals(goal), "Not there, at " + at(h, c));
            h.assertTrue(jammed(c).isEmpty(), "Counted as jammed: " + jammed(c));
        });
    }

    /** The journal's step_jammed lines of this companion. */
    private static List<String> jammed(CompanionEntity c) {
        CompanionDiagnostics.flush();
        var directory = FMLPaths.GAMEDIR.get().resolve("logs").resolve("aicompanion");
        List<String> lines = new ArrayList<>();
        for (String name : List.of("companion-1.jsonl", "companion-latest.jsonl")) {
            try { lines.addAll(Files.readAllLines(directory.resolve(name))); } catch (java.io.IOException | java.io.UncheckedIOException ignored) { }
        }
        return lines.stream().filter(line -> line.contains("\"step_jammed\"") && line.contains(c.getUUID().toString())).toList();
    }

    private static String at(GameTestHelper h, CompanionEntity c) { return c.position().subtract(h.absoluteVec(Vec3.ZERO)).toString(); }

    /** Bedrock with a lane from x 2 to x 28 cut in it, so many blocks to each side of the middle. */
    private static void lane(GameTestHelper h, int side) {
        box(h, 0, 0, 0, 31, FEET + 5, 31, Blocks.BEDROCK);
        box(h, 2, FEET, MIDDLE - side, 28, FEET + 3, MIDDLE + side, Blocks.AIR);
    }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }

    /** As the work does: the same way is given to him again while it lasts, a new one once it is over. */
    private static void walk(CompanionEntity c, BlockPos goal) {
        if (c.blockPosition().equals(goal)) return;
        Path path = c.getNavigation().createPath(goal, 0);
        if (path != null) c.getNavigation().moveTo(path, 1);
    }

    private static CompanionEntity spawn(GameTestHelper h, Vec3 at) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), BlockPos.containing(at));
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        c.setOwnerId(owner.getUUID());
        Vec3 stand = h.absoluteVec(at);
        owner.teleportTo(stand.x, stand.y, stand.z);
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(32);
        c.moveTo(stand.x, stand.y, stand.z);
        return c;
    }
}
