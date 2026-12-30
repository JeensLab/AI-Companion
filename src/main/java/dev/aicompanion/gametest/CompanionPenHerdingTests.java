package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionPenTests.*;

/** «Загони коров в загон»: with their food in his hand he leads them through the gate as a player does, and shuts it behind him. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPenHerdingTests {
    private static final int GROUND = 5;
    /** The north-west cell of the standing pen; its gate is in the middle of the south side. */
    private static final int X = 18, Z = 6;

    @net.minecraft.gametest.framework.AfterBatch(batch = "pen_herding")
    public static void after(net.minecraft.server.level.ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Three cows walking about outside his pen, wheat in the bag: all three are inside, the gate shut, not an ear of wheat spent. */
    @GameTest(template = "tall_tree", timeoutTicks = 3200, batch = "pen_herding")
    public static void cowsAreLedIntoTheStandingPen(GameTestHelper h) {
        ground(h);
        fencedPen(h, X, Z);
        List<Animal> cows = herd(h, EntityType.COW, false, 8, 18, 9, 20, 11, 19);
        CompanionEntity companion = standingPen(h, 14, 18);
        companion.setItem(0, new ItemStack(Items.WHEAT, 16));
        long id = order(h, companion, "build_pen", "minecraft:cow", 4);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success() && result.message().contains("Загнал 3 коровы"), result.message());
            h.assertTrue(cows.stream().allMatch(cow -> inside(h, cow)), "A cow is outside: " + result.message());
            h.assertTrue(shut(h) && fences(h) == 20, "Gate open or fences " + fences(h));
            h.assertTrue(count(companion, Items.WHEAT) == 16 && !companion.getMainHandItem().is(Items.WHEAT), "Wheat " + count(companion, Items.WHEAT) + ", in hand " + companion.getMainHandItem());
        });
    }

    /** No pen yet: he builds one, the cows walk off meanwhile, and in the same order he brings them in. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800, batch = "pen_herding")
    public static void aNewPenIsFilledInTheSameOrder(GameTestHelper h) {
        ground(h);
        List<Animal> cows = herd(h, EntityType.COW, false, 15, 15, 16, 16);
        CompanionEntity companion = spawn(h, 16, 24);
        companion.setItem(0, new ItemStack(Items.OAK_FENCE, 19));
        companion.setItem(1, new ItemStack(Items.OAK_FENCE_GATE));
        companion.setItem(2, new ItemStack(Items.WHEAT, 16));
        boolean[] moved = {false};
        h.onEachTick(() -> {
            if (moved[0] || blocks(h, Blocks.OAK_FENCE) < 6) return;
            moved[0] = true;
            for (Animal cow : cows) cow.setPos(h.absolutePos(new BlockPos(5, GROUND + 1, 26)).getCenter());
        });
        long id = order(h, companion, "build_pen", "minecraft:cow", 4);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success() && result.message().contains("Загон готов") && result.message().contains("Загнал "), result.message());
            AABB pen = interior(h);
            h.assertTrue(cows.stream().allMatch(cow -> pen.contains(cow.position())), "A cow is outside: " + result.message());
            h.assertTrue(closedRing(h) && gateShut(h) && count(companion, Items.WHEAT) == 16, "Gate or wheat: " + result.message());
        });
    }

    /** A pen, cows outside and nothing to tempt them with: said so, the gate is not touched. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, batch = "pen_herding")
    public static void withoutFoodHeSaysWhatIsNeeded(GameTestHelper h) {
        ground(h);
        fencedPen(h, X, Z);
        List<Animal> cows = herd(h, EntityType.COW, false, 8, 18, 9, 20);
        CompanionEntity companion = standingPen(h, 14, 18);
        long id = order(h, companion, "build_pen", "minecraft:cow", 4);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(!result.success() && result.message().contains("пшеница"), result.message());
            h.assertTrue(shut(h) && fences(h) == 20 && cows.stream().noneMatch(cow -> inside(h, cow)), result.message());
        });
    }

    /** Stopped with the gate open: the wheat goes back to the bag and the gate is shut; asked again, he finishes the job. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800, batch = "pen_herding")
    public static void stoppedHalfwayHePutsTheFoodAwayAndGoesOnWhenAsked(GameTestHelper h) {
        ground(h);
        fencedPen(h, X, Z);
        List<Animal> cows = herd(h, EntityType.COW, false, 8, 18, 9, 20, 11, 19);
        CompanionEntity companion = standingPen(h, 14, 18);
        companion.setItem(0, new ItemStack(Items.WHEAT, 16));
        order(h, companion, "build_pen", "minecraft:cow", 4);
        long[] id = {0};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(!shut(h), "The gate is not open yet")).thenExecute(() -> {
            companion.stopGathering();
            h.assertTrue(!companion.getMainHandItem().is(Items.WHEAT) && count(companion, Items.WHEAT) == 16, "Wheat still in hand");
            h.assertTrue(shut(h), "The gate is left open");
        }).thenExecuteAfter(40, () -> id[0] = order(h, companion, "build_pen", "minecraft:cow", 4)).thenWaitUntil(() -> {
            CompanionActionResult result = result(h, companion, id[0]);
            h.assertTrue(result.success() && cows.stream().allMatch(cow -> inside(h, cow)) && shut(h), result.message());
            h.assertTrue(fences(h) == 20 && count(companion, Items.WHEAT) == 16, "Fences " + fences(h));
        }).thenSucceed();
    }

    /** A leashed cow is somebody's: it is left where it is, the other one is brought in. */
    @GameTest(template = "tall_tree", timeoutTicks = 3200, batch = "pen_herding")
    public static void aLeashedCowIsLeftAlone(GameTestHelper h) {
        ground(h);
        fencedPen(h, X, Z);
        List<Animal> cows = herd(h, EntityType.COW, false, 9, 18, 9, 22);
        CompanionEntity companion = standingPen(h, 14, 18);
        companion.setItem(0, new ItemStack(Items.WHEAT, 16));
        Animal leashed = cows.get(1);
        h.setBlock(new BlockPos(7, GROUND + 1, 23), Blocks.OAK_FENCE);
        leashed.setLeashedTo(net.minecraft.world.entity.decoration.LeashFenceKnotEntity.getOrCreateKnot(h.getLevel(), h.absolutePos(new BlockPos(7, GROUND + 1, 23))), true);
        long id = order(h, companion, "build_pen", "minecraft:cow", 4);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success() && result.message().contains("Загнал 1 корову"), result.message());
            h.assertTrue(inside(h, cows.get(0)) && !inside(h, leashed) && leashed.isLeashed(), result.message());
        });
    }

    /** The switch off: nobody is tempted, the order puts up a pen round the cows where they stand, as before. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600, batch = "pen_herding")
    public static void switchedOffNobodyIsLured(GameTestHelper h) {
        ground(h);
        fencedPen(h, X, Z);
        herd(h, EntityType.COW, true, 15, 15, 16, 16);
        CompanionEntity companion = standingPen(h, 16, 24);
        dev.aicompanion.entity.CompanionPenHerding.setOn(companion, false);
        companion.setItem(0, new ItemStack(Items.OAK_FENCE, 19));
        companion.setItem(1, new ItemStack(Items.OAK_FENCE_GATE));
        companion.setItem(2, new ItemStack(Items.WHEAT, 16));
        long id = order(h, companion, "build_pen", "minecraft:cow", 4);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success() && blocks(h, Blocks.OAK_FENCE_GATE) == 2 && shut(h), result.message());
            h.assertTrue(!result.message().contains("Загнал") && !result.message().contains("Заманить") && !companion.getMainHandItem().is(Items.WHEAT), result.message());
        });
    }

    /** The words of herding, and the ones that only look like them. */
    @GameTest(template = "empty")
    public static void theWordsOfHerding(GameTestHelper h) {
        String[][] taken = {{"загони коров в загон", "minecraft:cow"}, {"загони коров", "minecraft:cow"}, {"Олег, загони овец в загон", "minecraft:sheep"}, {"заведи свиней в загон", "minecraft:pig"},
                {"замани кур в загон", "minecraft:chicken"}, {"загони кроликов в загон", "minecraft:rabbit"}, {"загони животных в загон", "any"}, {"замани коров в загон", "minecraft:cow"}};
        for (String[] phrase : taken) {
            var plan = CompanionWorkCommands.parse(phrase[0], "Олег");
            h.assertTrue(plan != null && plan.type().equals("build_pen") && plan.item().equals(phrase[1]), phrase[0] + ": " + plan);
        }
        for (String phrase : new String[]{"не загоняй коров в загон", "не загони коров в загон", "загонишь коров в загон?", "ты загнал коров в загон?", "загони овец в шахту",
                "загони лодку", "загони лодку в загон", "заведи коров", "замани свиней", "заведи мотор", "загони коров в загон и иди домой", "загони коров и овец в загон"}) {
            var plan = CompanionWorkCommands.parse(phrase, "Олег");
            h.assertTrue(plan == null, phrase + ": " + plan);
        }
        h.succeed();
    }

    private static CompanionEntity standingPen(GameTestHelper h, int x, int z) {
        CompanionEntity companion = spawn(h, x, z);
        CompoundTag saved = new CompoundTag(), pen = new CompoundTag();
        companion.addAdditionalSaveData(saved);
        pen.putLong("Base", h.absolutePos(new BlockPos(X, GROUND + 1, Z)).asLong());
        pen.putInt("Gate", Direction.SOUTH.get2DDataValue());
        pen.putString("Wood", "oak");
        pen.putString("Kind", "cow");
        pen.putBoolean("Done", true);
        pen.putString("Dimension", h.getLevel().dimension().location().toString());
        saved.put("AnimalPen", pen);
        companion.readAdditionalSaveData(saved);
        return companion;
    }

    private static boolean inside(GameTestHelper h, Animal animal) {
        return new AABB(h.absolutePos(new BlockPos(X + 1, GROUND + 1, Z + 1))).expandTowards(3, 1.5, 3).contains(animal.position());
    }
    private static boolean shut(GameTestHelper h) { return !h.getBlockState(new BlockPos(X + 2, GROUND + 1, Z + 5)).getValue(FenceGateBlock.OPEN); }
    private static int fences(GameTestHelper h) { return blocks(h, Blocks.OAK_FENCE) + blocks(h, Blocks.OAK_FENCE_GATE); }
    private static boolean gateShut(GameTestHelper h) {
        for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) {
            var state = h.getBlockState(new BlockPos(x, GROUND + 1, z));
            if (state.is(Blocks.OAK_FENCE_GATE) && state.getValue(FenceGateBlock.OPEN)) return false;
        }
        return true;
    }
}
