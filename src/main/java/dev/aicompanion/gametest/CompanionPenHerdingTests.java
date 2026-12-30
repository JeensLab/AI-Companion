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

    /** Six cows and no number said: all six, not the four a new pen is built for. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800, batch = "pen_herding")
    public static void withoutANumberTheWholeHerdIsBroughtIn(GameTestHelper h) {
        ground(h);
        fencedPen(h, X, Z);
        List<Animal> cows = herd(h, EntityType.COW, false, 8, 18, 9, 20, 11, 19, 12, 22, 14, 21, 7, 21);
        CompanionEntity companion = standingPen(h, 14, 18);
        companion.setItem(0, new ItemStack(Items.WHEAT, 16));
        var plan = CompanionWorkCommands.parse("Олег, загони коров", "Олег");
        long id = order(h, companion, plan.type(), plan.item(), plan.count());
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success() && cows.stream().allMatch(cow -> inside(h, cow)) && shut(h), result.message());
        });
    }

    /** Hens get a pen of their own: the cows' gate stays shut. Then the cows' pen is found again, after a reload too, and no third one is built. */
    @GameTest(template = "tall_tree", timeoutTicks = 6000, batch = "pen_herding")
    public static void hensGetTheirOwnPenAndTheCowsAreRemembered(GameTestHelper h) {
        ground(h);
        fencedPen(h, X, Z);
        List<Animal> cows = herd(h, EntityType.COW, false, 19, 7, 21, 7, 20, 9);
        CompanionEntity companion = standingPen(h, 10, 20);
        companion.setItem(0, new ItemStack(Items.OAK_FENCE, 19));
        companion.setItem(1, new ItemStack(Items.OAK_FENCE_GATE));
        long[] id = {order(h, companion, "build_pen", "minecraft:chicken", 4)};
        h.startSequence().thenWaitUntil(() -> {
            CompanionActionResult result = result(h, companion, id[0]);
            h.assertTrue(result.success() && blocks(h, Blocks.OAK_FENCE_GATE) == 2 && cows.stream().allMatch(cow -> inside(h, cow)), result.message());
        }).thenExecute(() -> {
            CompoundTag saved = new CompoundTag();
            companion.addAdditionalSaveData(saved);
            companion.readAdditionalSaveData(saved);
            id[0] = order(h, companion, "build_pen", "minecraft:cow", 8);
        }).thenWaitUntil(() -> {
            CompanionActionResult result = result(h, companion, id[0]);
            h.assertTrue(result.success() && result.message().contains(h.absolutePos(new BlockPos(X, GROUND + 1, Z)).toShortString()) && result.message().contains("Внутри 3 коровы"), result.message());
            h.assertTrue(blocks(h, Blocks.OAK_FENCE_GATE) == 2, "A third pen");
        }).thenSucceed();
    }

    /** «Построй ещё один загон для коров» with one standing: one more is built. */
    @GameTest(template = "tall_tree", timeoutTicks = 3200, batch = "pen_herding")
    public static void oneMoreIsBuiltWhenAskedFor(GameTestHelper h) {
        ground(h);
        fencedPen(h, X, Z);
        CompanionEntity companion = standingPen(h, 10, 20);
        companion.setItem(0, new ItemStack(Items.OAK_FENCE, 19));
        companion.setItem(1, new ItemStack(Items.OAK_FENCE_GATE));
        long id = order(h, companion, "build_pen", CompanionWorkCommands.parse("построй ещё один загон для коров", "Олег").item(), 4);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success() && blocks(h, Blocks.OAK_FENCE_GATE) == 2, result.message());
        });
    }

    /** The gate was left open and nobody has gone yet: there is nobody to lead, but the gate is shut, by hand. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, batch = "pen_herding")
    public static void aGateLeftOpenIsShut(GameTestHelper h) {
        ground(h);
        fencedPen(h, X, Z);
        List<Animal> cows = herd(h, EntityType.COW, true, 19, 7, 21, 7, 20, 8);
        CompanionEntity companion = standingPen(h, 14, 18);
        BlockPos gate = new BlockPos(X + 2, GROUND + 1, Z + 5);
        h.setBlock(gate, h.getBlockState(gate).setValue(FenceGateBlock.OPEN, true));
        boolean[] near = {false};
        h.onEachTick(() -> { if (!near[0] && shut(h)) { near[0] = true; h.assertTrue(companion.distanceToSqr(h.absolutePos(gate).getCenter()) < 4.5 * 4.5, "Shut from afar"); } });
        long id = order(h, companion, "build_pen", "minecraft:cow", 8);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success() && shut(h) && result.message().contains("Калитку закрыл") && cows.stream().allMatch(cow -> inside(h, cow)), result.message());
        });
    }

    /** As many inside as were asked for: the ones left out are named. With «any animals» the other kind near by is named too. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800, batch = "pen_herding")
    public static void thoseLeftOutsideAreNamed(GameTestHelper h) {
        ground(h);
        fencedPen(h, X, Z);
        herd(h, EntityType.COW, false, 19, 7, 21, 7, 14, 18);
        List<Animal> sheep = herd(h, EntityType.SHEEP, false, 9, 20, 11, 22);
        CompanionEntity companion = standingPen(h, 14, 20);
        companion.setItem(0, new ItemStack(Items.WHEAT, 16));
        long[] id = {order(h, companion, "build_pen", "minecraft:cow", 2)};
        h.startSequence().thenWaitUntil(() -> {
            CompanionActionResult result = result(h, companion, id[0]);
            h.assertTrue(result.message().contains("Внутри 2 коровы. Снаружи осталось: 1 корова"), result.message());
        }).thenExecute(() -> id[0] = order(h, companion, "build_pen", "any", 8)).thenWaitUntil(() -> {
            CompanionActionResult result = result(h, companion, id[0]);
            h.assertTrue(result.success() && result.message().contains("Загнал 1 корову") && result.message().contains("Рядом ещё есть: 2 овцы"), result.message());
            h.assertTrue(sheep.stream().noneMatch(animal -> inside(h, animal)), "Sheep led in too");
        }).thenSucceed();
    }

    /** The pen sixty blocks from the cows: he waits for the slow ones on the way, however often they fall behind, and brings all three. */
    @GameTest(template = "large_search", timeoutTicks = 6000, batch = "pen_herding")
    public static void overALongWayNoneIsLost(GameTestHelper h) {
        for (int x = 0; x < 104; x++) for (int z = 0; z < 22; z++) for (int y = 0; y < 5; y++) {
            boolean edge = x == 0 || x == 103 || z == 0 || z == 21;
            h.setBlock(new BlockPos(x, y, z), y == 0 || edge ? Blocks.BEDROCK : y == 1 ? Blocks.GRASS_BLOCK : Blocks.AIR);
        }
        for (int x = 0; x < 6; x++) for (int z = 0; z < 6; z++) {
            if (x != 0 && x != 5 && z != 0 && z != 5) continue;
            h.setBlock(new BlockPos(92 + x, 2, 6 + z), x == 2 && z == 5 ? Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.NORTH) : Blocks.OAK_FENCE.defaultBlockState());
        }
        List<Animal> cows = List.of(h.spawn(EntityType.COW, 26, 2, 10), h.spawn(EntityType.COW, 28, 2, 12), h.spawn(EntityType.COW, 27, 2, 14));
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 47, 2, 11);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(h.absolutePos(new BlockPos(44, 2, 8)).getX() + .5, h.absolutePos(new BlockPos(44, 2, 8)).getY(), h.absolutePos(new BlockPos(44, 2, 8)).getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        dev.aicompanion.entity.CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(64);
        ownPen(h, companion, new BlockPos(92, 2, 6));
        companion.setItem(0, new ItemStack(Items.WHEAT, 16));
        long id = order(h, companion, "build_pen", "minecraft:cow", 8);
        AABB pen = new AABB(h.absolutePos(new BlockPos(93, 2, 7))).expandTowards(3, 1.5, 3);
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success() && cows.stream().allMatch(cow -> pen.contains(cow.position())), result.message());
        });
    }

    /**
     * The player's own pen of spruce, not square, with a cow of his in it: «загони коров» brings the three from outside into it, and
     * nothing is built. «Построй загон» would be a new one all the same.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 3200, batch = "pen_herding")
    public static void intoThePenThePlayerBuilt(GameTestHelper h) {
        ground(h);
        // Seven by six inside but for the corner cut out of the north-east; the gate in the south side.
        for (int x = 17; x <= 25; x++) for (int z = 5; z <= 12; z++) {
            boolean in = x > 17 && x < 25 && z > 5 && z < 12 && !(x > 21 && z < 9);
            boolean near = false;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                int nx = x + dx, nz = z + dz;
                near |= nx > 17 && nx < 25 && nz > 5 && nz < 12 && !(nx > 21 && nz < 9);
            }
            if (!in && near) h.setBlock(new BlockPos(x, GROUND + 1, z), x == 20 && z == 12
                    ? Blocks.SPRUCE_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.SOUTH) : Blocks.SPRUCE_FENCE.defaultBlockState());
        }
        int fences = blocks(h, Blocks.SPRUCE_FENCE);
        herd(h, EntityType.COW, false, 19, 8);
        List<Animal> cows = herd(h, EntityType.COW, false, 8, 18, 9, 20, 11, 19);
        CompanionEntity companion = spawn(h, 14, 18);
        companion.setItem(0, new ItemStack(Items.WHEAT, 16));
        companion.setItem(1, new ItemStack(Items.OAK_FENCE, 19));
        companion.setItem(2, new ItemStack(Items.OAK_FENCE_GATE));
        var plan = CompanionWorkCommands.parse("загони коров", "Олег");
        long id = order(h, companion, plan.type(), plan.item(), plan.count());
        AABB pen = new AABB(h.absolutePos(new BlockPos(18, GROUND + 1, 6))).minmax(new AABB(h.absolutePos(new BlockPos(24, GROUND + 2, 11))));
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.success() && result.message().contains("Готовый загон") && result.message().contains("Загнал 3 коровы"), result.message());
            h.assertTrue(cows.stream().allMatch(cow -> pen.contains(cow.position())), "A cow is outside: " + result.message());
            h.assertTrue(blocks(h, Blocks.OAK_FENCE) == 0 && blocks(h, Blocks.SPRUCE_FENCE) == fences, "Something was built: " + result.message());
            h.assertTrue(!h.getBlockState(new BlockPos(20, GROUND + 1, 12)).getValue(FenceGateBlock.OPEN) && count(companion, Items.WHEAT) == 16, "The gate or the wheat");
        });
    }

    /** The player stands by the cows with wheat in his hand: they are his, and he is told why they do not come. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "pen_herding")
    public static void theFoodIsInThePlayersHand(GameTestHelper h) {
        ground(h);
        for (int x = 17; x <= 23; x++) for (int z = 5; z <= 11; z++) if (x == 17 || x == 23 || z == 5 || z == 11)
            h.setBlock(new BlockPos(x, GROUND + 1, z), x == 20 && z == 11
                    ? Blocks.SPRUCE_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.SOUTH) : Blocks.SPRUCE_FENCE.defaultBlockState());
        List<Animal> cows = herd(h, EntityType.COW, false, 8, 22, 9, 24);
        CompanionEntity companion = spawn(h, 12, 24);
        companion.setItem(0, new ItemStack(Items.WHEAT, 16));
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        BlockPos stand = h.absolutePos(new BlockPos(5, GROUND + 1, 24));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT));
        var plan = CompanionWorkCommands.parse("загони коров", "Олег");
        long id = order(h, companion, plan.type(), plan.item(), plan.count());
        h.succeedWhen(() -> {
            CompanionActionResult result = result(h, companion, id);
            h.assertTrue(result.message().contains("Снаружи осталось: 2 коровы") && result.message().contains("корм у тебя в руке"), result.message() + cows);
        });
    }

    /** Said in the chat, the order goes by the command line: it comes to the pen whole, and not with the animal taken for a place. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "pen_herding")
    public static void theWordsComeThroughTheCommandLine(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h, 14, 18);
        for (String said : new String[]{"загони коров", "построй ещё один загон", "построй загон для овец"}) {
            var step = dev.aicompanion.client.CompanionLocalCommands.action(dev.aicompanion.client.CompanionLocalCommands.route(said, "Олег", List.of(), false));
            var answer = companion.startWork(step.type(), step.item(), step.count(), step.location(), step.slot());
            h.assertTrue(!answer.message().contains("Неизвестн") && "near_player".equals(step.location()), said + " → " + step + ": " + answer.message());
            companion.stopGathering();
        }
        h.succeed();
    }

    /** The words of herding, and the ones that only look like them. */
    @GameTest(template = "empty")
    public static void theWordsOfHerding(GameTestHelper h) {
        String[][] taken = {{"загони коров в загон", "into:minecraft:cow"}, {"загони коров", "into:minecraft:cow"}, {"Олег, загони овец в загон", "into:minecraft:sheep"}, {"заведи свиней в загон", "into:minecraft:pig"},
                {"замани кур в загон", "into:minecraft:chicken"}, {"загони кроликов в загон", "into:minecraft:rabbit"}, {"загони животных в загон", "into:any"}, {"замани коров в загон", "into:minecraft:cow"},
                {"загони всех коров", "into:minecraft:cow"}, {"загони всех коров в загон", "into:minecraft:cow"}, {"загони коров обратно", "into:minecraft:cow"}, {"загони кур обратно в загон", "into:minecraft:chicken"},
                {"загони всех в загон", "into:any"}, {"построй загон для кур", "minecraft:chicken"}, {"построй ещё один загон", "another:any"}, {"построй второй загон для овец", "another:minecraft:sheep"}};
        for (String[] phrase : taken) {
            var plan = CompanionWorkCommands.parse(phrase[0], "Олег");
            h.assertTrue(plan != null && plan.type().equals("build_pen") && plan.item().equals(phrase[1]), phrase[0] + ": " + plan);
        }
        for (String phrase : new String[]{"не загоняй коров в загон", "не загони коров в загон", "загонишь коров в загон?", "ты загнал коров в загон?", "загони овец в шахту",
                "загони лодку", "загони лодку в загон", "заведи коров", "замани свиней", "заведи мотор", "загони коров в загон и иди домой", "загони коров и овец в загон",
                "загони всех", "загони всех домой", "загони коров домой", "построй ещё один дом для загона", "не строй второй загон"}) {
            var plan = CompanionWorkCommands.parse(phrase, "Олег");
            h.assertTrue(plan == null, phrase + ": " + plan);
        }
        h.succeed();
    }

    private static CompanionEntity standingPen(GameTestHelper h, int x, int z) {
        CompanionEntity companion = spawn(h, x, z);
        ownPen(h, companion, new BlockPos(X, GROUND + 1, Z));
        return companion;
    }

    private static void ownPen(GameTestHelper h, CompanionEntity companion, BlockPos base) {
        CompoundTag saved = new CompoundTag(), pen = new CompoundTag();
        companion.addAdditionalSaveData(saved);
        pen.putLong("Base", h.absolutePos(base).asLong());
        pen.putInt("Gate", Direction.SOUTH.get2DDataValue());
        pen.putString("Wood", "oak");
        pen.putString("Kind", "cow");
        pen.putBoolean("Done", true);
        pen.putString("Dimension", h.getLevel().dimension().location().toString());
        saved.put("AnimalPen", pen);
        companion.readAdditionalSaveData(saved);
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
