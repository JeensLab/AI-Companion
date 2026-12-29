package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionPenComfort;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionPenTests.*;

/** Water, light and clearing of a pen, and the words for its animals. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPenComfortTests {
    private static final int GROUND = 5;

    @net.minecraft.gametest.framework.AfterBatch(batch = "pen_comfort")
    public static void after(net.minecraft.server.level.ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** A roofed meadow, a torch and a bucket of water in the bag: one source sunk in the floor, one torch, the bucket kept. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "pen_comfort")
    public static void aDarkPenGetsATorchAndWaterThatDoesNotRun(GameTestHelper h) {
        CompanionEntity companion = dark(h);
        long id = order(h, companion, "build_pen", "minecraft:cow", 2);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success() && closedRing(h), result.message());
            h.assertTrue(water(h) == 1 && blocks(h, Blocks.WATER) == 0, "Water in the floor " + water(h) + ", over it " + blocks(h, Blocks.WATER) + ": " + result.message());
            h.assertTrue(blocks(h, Blocks.LANTERN) == 1 && count(companion, Items.LANTERN) == 1, "Lanterns " + blocks(h, Blocks.LANTERN) + ": " + result.message());
            h.assertTrue(count(companion, Items.WATER_BUCKET) == 0 && count(companion, Items.BUCKET) == 1, "The bucket is gone");
            h.assertTrue(result.message().contains("воды для питья") && result.message().contains("фонарь"), result.message());
        });
    }

    /** The switch off: fences and gate only, the bag keeps its torch and water. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "pen_comfort")
    public static void switchedOffThePenIsFencesOnly(GameTestHelper h) {
        CompanionEntity companion = dark(h);
        CompanionPenComfort.setOn(companion, false);
        long id = order(h, companion, "build_pen", "minecraft:cow", 2);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success() && closedRing(h), result.message());
            h.assertTrue(water(h) == 0 && blocks(h, Blocks.LANTERN) == 0 && count(companion, Items.LANTERN) == 2 && count(companion, Items.WATER_BUCKET) == 1, result.message());
        });
    }

    /** Stopped with the hole or the water made and asked again: still one source and one torch. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800, batch = "pen_comfort")
    public static void stoppedAtTheHoleAndAskedAgainHePoursOnce(GameTestHelper h) {
        CompanionEntity companion = dark(h);
        order(h, companion, "build_pen", "minecraft:cow", 2);
        long[] id = {0};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(floor(h, Blocks.AIR) + water(h) == 1, "No hole yet")).thenExecute(companion::stopGathering)
                .thenExecuteAfter(20, () -> id[0] = order(h, companion, "build_pen", "minecraft:cow", 2)).thenWaitUntil(() -> {
                    CompanionActionResult result = result(h, companion, id[0]);
                    h.assertTrue(result.success() && closedRing(h), result.message());
                    h.assertTrue(water(h) == 1 && floor(h, Blocks.AIR) == 0 && blocks(h, Blocks.LANTERN) == 1, "Water " + water(h) + ": " + result.message());
                }).thenSucceed();
    }

    /** Poppies all over the meadow leave no clean site: the ones on the ring are picked, the rest stand. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800, batch = "pen_comfort")
    public static void inAMeadowOfFlowersTheRingIsCleared(GameTestHelper h) {
        ground(h);
        for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) h.setBlock(new BlockPos(x, GROUND + 1, z), Blocks.POPPY);
        // With the fences made: a meadow full of flowers has no room for a bench.
        CompanionEntity companion = spawn(h, 16, 24);
        companion.setItem(0, new ItemStack(Items.OAK_FENCE, 19));
        companion.setItem(1, new ItemStack(Items.OAK_FENCE_GATE));
        long id = order(h, companion, "build_pen", "minecraft:cow", 2);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success() && closedRing(h), result.message());
            h.assertTrue(blocks(h, Blocks.POPPY) >= 900 - 20, "Poppies left " + blocks(h, Blocks.POPPY));
        });
    }

    /** The animal of the phrase; any other word, and anything else said around it, is not taken. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "pen_comfort")
    public static void theWordsOfAPen(GameTestHelper h) {
        String[][] taken = {{"построй загон для овечек", "minecraft:sheep"}, {"сделай загон для курей", "minecraft:chicken"}, {"построй загон для свинок", "minecraft:pig"},
                {"построй загон для кроликов", "minecraft:rabbit"}, {"построй загон для животных", "any"}};
        for (String[] phrase : taken) {
            var plan = CompanionWorkCommands.parse(phrase[0], "Олег");
            h.assertTrue(plan != null && plan.type().equals("build_pen") && plan.item().equals(phrase[1]), phrase[0] + ": " + plan);
        }
        // A word he is not sure of goes to the model, which has the talk before it.
        for (String phrase : new String[]{"построй загон для лам", "построй загон для них", "построй загон для овечки", "построй загон для цыплят", "не строй загон для лам", "построил загон для лам?", "построй загон для лам и иди домой", "построй загон для коров и овец"}) {
            var plan = CompanionWorkCommands.parse(phrase, "Олег");
            h.assertTrue(plan == null, phrase + ": " + plan);
        }
        h.succeed();
    }

    /** Poppies wherever he could put the light: one wild one is picked for it. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800, batch = "pen_comfort")
    public static void inADarkMeadowOneFlowerGivesWayToTheLight(GameTestHelper h) {
        CompanionEntity companion = dark(h);
        poppies(h);
        fences(companion);
        long id = order(h, companion, "build_pen", "minecraft:cow", 2);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success() && closedRing(h), result.message());
            h.assertTrue(blocks(h, Blocks.LANTERN) == 1 && water(h) == 1, "Lanterns " + blocks(h, Blocks.LANTERN) + ", water " + water(h) + ": " + result.message());
        });
    }

    /** Stopped with the lantern hung and the hole not dug: asked again, he goes on with that pen and hangs no second one. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800, batch = "pen_comfort")
    public static void stoppedAtTheLanternAndAskedAgainHeKeepsThePlace(GameTestHelper h) {
        CompanionEntity companion = dark(h);
        order(h, companion, "build_pen", "minecraft:cow", 2);
        long[] id = {0};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(blocks(h, Blocks.LANTERN) == 1, "No lantern yet")).thenExecute(() -> {
            h.assertTrue(floor(h, Blocks.AIR) + water(h) == 0, "The hole is dug already");
            companion.stopGathering();
        }).thenExecuteAfter(20, () -> id[0] = order(h, companion, "build_pen", "minecraft:cow", 2)).thenWaitUntil(() -> {
            CompanionActionResult result = result(h, companion, id[0]);
            h.assertTrue(result.success() && closedRing(h), result.message());
            h.assertTrue(blocks(h, Blocks.LANTERN) == 1 && count(companion, Items.LANTERN) == 1, "Lanterns " + blocks(h, Blocks.LANTERN) + ": " + result.message());
        }).thenSucceed();
    }

    /** Flowers by the player's chest are his bed: none is picked for the ring, and there is no room. */
    @GameTest(template = "tall_tree", timeoutTicks = 3200, batch = "pen_comfort")
    public static void flowersByThePlayersHomeAreLeftAlone(GameTestHelper h) {
        ground(h);
        poppies(h);
        CompanionEntity companion = spawn(h, 16, 24);
        fences(companion);
        // A chest that stands: the record forgets one that is gone.
        h.setBlock(new BlockPos(16, GROUND + 1, 16), Blocks.CHEST);
        dev.aicompanion.entity.CompanionPlayerBuilds.get(h.getLevel().getServer()).record(companion.getOwnerId(), h.getLevel(),
                h.absolutePos(new BlockPos(16, GROUND + 1, 16)), Blocks.CHEST.defaultBlockState());
        int planted = blocks(h, Blocks.POPPY);
        long id = order(h, companion, "build_pen", "minecraft:cow", 2);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(!result.success() && blocks(h, Blocks.POPPY) == planted, "Poppies " + blocks(h, Blocks.POPPY) + " of " + planted + ": " + result.message());
        });
    }

    /** A chicken swimming in the hole it now has is inside the pen. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "pen_comfort")
    public static void aChickenInTheWaterIsInsideThePen(GameTestHelper h) {
        ground(h);
        var chicken = herd(h, EntityType.CHICKEN, true, 15, 15).getFirst();
        CompanionEntity companion = spawn(h, 16, 24);
        companion.setItem(0, new ItemStack(Items.OAK_PLANKS, 64));
        companion.setItem(1, new ItemStack(Items.WATER_BUCKET));
        long id = order(h, companion, "build_pen", "minecraft:chicken", 1);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(water(h) == 1, "No water yet")).thenExecute(() -> {
            for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) if (h.getBlockState(new BlockPos(x, GROUND, z)).is(Blocks.WATER)) {
                BlockPos hole = h.absolutePos(new BlockPos(x, GROUND, z));
                chicken.setPos(hole.getX() + .5, hole.getY() + .4, hole.getZ() + .5);
            }
        }).thenWaitUntil(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success() && result.message().contains("Внутри 1 курица"), result.message());
        }).thenSucceed();
    }

    private static void poppies(GameTestHelper h) {
        for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) h.setBlock(new BlockPos(x, GROUND + 1, z), Blocks.POPPY);
    }

    private static void fences(CompanionEntity companion) {
        companion.setItem(0, new ItemStack(Items.OAK_FENCE, 19));
        companion.setItem(3, new ItemStack(Items.OAK_FENCE_GATE));
    }

    private static CompanionEntity dark(GameTestHelper h) {
        ground(h);
        for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) h.setBlock(new BlockPos(x, GROUND + 5, z), Blocks.STONE);
        herd(h, EntityType.COW, true, 15, 15, 16, 16);
        CompanionEntity companion = spawn(h, 16, 24);
        companion.setItem(0, new ItemStack(Items.OAK_PLANKS, 64));
        companion.setItem(1, new ItemStack(Items.LANTERN, 2));
        companion.setItem(2, new ItemStack(Items.WATER_BUCKET));
        return companion;
    }

    private static int water(GameTestHelper h) { return floor(h, Blocks.WATER); }

    /** Cells of the floor layer, inside the walls, that are of the block. */
    private static int floor(GameTestHelper h, net.minecraft.world.level.block.Block block) {
        int count = 0;
        for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) if (h.getBlockState(new BlockPos(x, GROUND, z)).is(block)) count++;
        return count;
    }
}
