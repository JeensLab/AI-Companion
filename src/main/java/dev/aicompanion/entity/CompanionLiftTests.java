package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLiftCommands;
import dev.aicompanion.client.CompanionPickUpCommands;
import dev.aicompanion.client.CompanionLocalCommands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * «Подними меня наверх» (CompanionLift): the phrases, the staircase in a pit and up a wall, what it never touches, the refusals, «стоп»
 * and «продолжай», a reload. Walkable is proved twice: the boxes of a player through every jump, and he walks up it himself.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionLiftTests {
    private static final int SIZE = 16, SKY = 14;

    @GameTest(template = "empty")
    public static void liftPhrasesAreHeard(GameTestHelper h) {
        String[] yes = {"подними меня наверх", "Олег, подними меня!", "подними меня отсюда, пожалуйста", "подними меня из ямы", "помоги мне подняться",
                "помоги подняться наверх", "помоги выбраться", "помоги мне выбраться из ямы", "помоги вылезти", "построй мне ступеньки", "построй ступеньки",
                "построй ступеньки наверх", "сделай мне лестницу наверх", "сделай лестницу наверх", "сделай мне ступеньки", "вытащи меня из ямы",
                "вытащи меня отсюда", "ну давай, подними меня", "построй мне лестницу наверх",
                "подними меня наверх, бля", "бля, вытащи меня из ямы", "Олег, сука, подними меня!",
                "построй ступеньки, я в яме", "Олег, я в яме, подними меня", "я застряла, вытащи меня",
                "вытащи меня из ямы, братан", "бро, подними меня наверх", "подними меня наверх, плиз, быстрее", "подсади меня", "подыми меня наверх", "вытяни меня отсюда",
                "достань меня из ямы", "я в яме, помоги", "помоги, я в яме!", "спаси меня, братан, я провалился в яму"};
        for (String said : yes) h.assertTrue(CompanionLiftCommands.COMMAND.equals(CompanionLocalCommands.route(said, "Олег")),
                "«" + said + "» routed as " + CompanionLocalCommands.route(said, "Олег"));
        String[] no = {"не поднимай меня", "не строй мне ступеньки", "подними меня?", "можешь поднять меня наверх?", "ты поднял меня наверх",
                "я построил ступеньки", "подними меня и накопай угля", "помоги выбраться из пещеры", "построй лестницу", "построй лестницу в доме",
                "построй мне лестницу", "сделай лестницу", "пойдём наверх", "поднимись сам", "поднимись наверх", "выведи меня из пещеры",
                "подними камень", "построй 3 ступеньки", "построй мне дом", "помоги мне", "сделай мне лестницу", "сделай ступеньки из досок",
                "достань меня", "я застрял, помоги", "спаси меня", "помоги мне, бля", "вытащи меня из ямы и накорми", "я в яме", "подсади меня в лодку"};
        for (String said : no) h.assertTrue(CompanionLiftCommands.route(said, "Олег") == null
                && !CompanionLiftCommands.COMMAND.equals(CompanionLocalCommands.route(said, "Олег")), "Taken: «" + said + "»");
        // Nor a pickup of things: «подними меня в крепость» got «рядом нет вещей» (game 30.12).
        for (String said : new String[] {"подними меня в крепость", "Олег, подними меня на крышу", "подними нас на стену", "меня наверх в крепость подними"}) h.assertTrue(
                CompanionPickUpCommands.parse(said, "Олег") == null && CompanionPickUpCommands.ask(said, "Олег") == null, "A pickup: «" + said + "»");
        h.assertTrue(CompanionPickUpCommands.parse("подбери вещи возле меня", "Олег") != null, "Things by the player are still picked up");
        h.assertTrue(CompanionLocalCommands.URGENT_ORDER.equals(CompanionLocalCommands.cancelReason("подними меня", CompanionLiftCommands.COMMAND)), "The dig must be put aside");
        h.assertTrue("lift_player".equals(CompanionLocalCommands.action(CompanionLiftCommands.COMMAND).type()), "The step of the plan");
        h.succeed();
    }

    /** A pit three deep with him in it: the stairs, then he is up and out of the way. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 900)
    public static void aPitThreeDeepGetsStairs(GameTestHelper h) {
        CompanionEntity c = pit(h, 3, new BlockPos(7, 2, 7));
        give(c, 16);
        order(h, c, true);
        CompanionLift.Plan plan = c.lift.plan();
        h.succeedWhen(() -> {
            built(h, c, plan);
            h.assertTrue(c.getY() >= plan.top().getY() - .1, "He is not up: " + at(h, c));
            h.assertTrue(used(c, 16) == plan.steps(), "Blocks used: " + used(c, 16));
        });
    }

    /** Five deep, and he is above: the stairs are laid from the top, down to the player. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 1200)
    public static void aDeepPitIsBuiltFromAbove(GameTestHelper h) {
        CompanionEntity c = pit(h, 5, new BlockPos(3, 7, 3));
        give(c, 16);
        order(h, c, true);
        CompanionLift.Plan plan = c.lift.plan();
        h.succeedWhen(() -> built(h, c, plan));
    }

    /** The live game of 29.12: he stood in a tunnel of his own, a block of rock from the pit, and gave up on the player after 15 seconds. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 1600)
    public static void fromHisOwnTunnelHeDigsThroughToThePit(GameTestHelper h) {
        CompanionEntity c = pit(h, 4, new BlockPos(3, 7, 8));
        box(h, 3, 3, 8, 4, 4, 8, Blocks.AIR);
        BlockPos in = h.absolutePos(new BlockPos(3, 3, 8));
        c.setPos(in.getX() + .5, in.getY(), in.getZ() + .5);
        c.setItem(8, new ItemStack(Items.IRON_PICKAXE));
        give(c, 64);
        List<String> lines = lines(h, c);
        order(h, c, true);
        h.succeedWhen(() -> {
            h.assertTrue(c.lift.plan() != null, "Dropped: " + lines);
            built(h, c, c.lift.plan());
            h.assertTrue(lines.stream().noneMatch(line -> line.contains("подобраться")), "Gave up first: " + lines);
        });
    }

    /** Shut in by what he may not dig: the rescues that get him nowhere do not put off the words for ever (ticket 272). */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 1200)
    public static void shutInForGoodHeSaysSo(GameTestHelper h) {
        CompanionEntity c = pit(h, 4, new BlockPos(3, 6, 3));
        box(h, 2, 5, 2, 4, 8, 4, Blocks.BEDROCK);
        box(h, 3, 6, 3, 3, 7, 3, Blocks.AIR);
        BlockPos in = h.absolutePos(new BlockPos(3, 6, 3));
        c.setPos(in.getX() + .5, in.getY(), in.getZ() + .5);
        give(c, 64);
        List<String> lines = lines(h, c);
        order(h, c, true);
        h.succeedWhen(() -> h.assertTrue(lines.stream().anyMatch(line -> line.contains("не спуститься") || line.contains("подобраться")),
                "Silent after " + c.recovery.begun() + " rescues: " + lines));
    }

    /** The player got out by himself while he was still digging his way to the pit: he digs no further. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 600)
    public static void thePlayerUpEndsTheDigToThePit(GameTestHelper h) {
        CompanionEntity c = pit(h, 4, new BlockPos(3, 7, 8));
        box(h, 3, 3, 8, 4, 4, 8, Blocks.AIR);
        BlockPos in = h.absolutePos(new BlockPos(3, 3, 8));
        c.setPos(in.getX() + .5, in.getY(), in.getZ() + .5);
        give(c, 64);
        List<String> lines = lines(h, c);
        order(h, c, true);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(c.recovery.active(), "No rescue yet"))
                .thenExecute(() -> stand(h, owner(h, c), new BlockPos(12, 6, 8), 0))
                .thenExecuteAfter(10, () -> h.assertTrue(!c.recovery.active() && c.lift.plan() == null && lines.stream().anyMatch(line -> line.contains("уже наверху")),
                        "Rescue " + c.recovery.active() + ", plan " + c.lift.plan() + ": " + lines))
                .thenSucceed();
    }

    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 1200)
    public static void aWallFiveHighGetsStairsAlongIt(GameTestHelper h) {
        CompanionEntity c = wall(h, 5, Blocks.STONE);
        give(c, 16);
        order(h, c, true);
        CompanionLift.Plan plan = c.lift.plan();
        h.assertTrue(plan.wall() == Direction.EAST && plan.rise() == 5, "Wall " + plan.wall() + " rise " + plan.rise());
        h.succeedWhen(() -> {
            built(h, c, plan);
            h.assertTrue(c.getY() >= plan.top().getY() - .1 && c.blockPosition().getX() >= plan.top().getX(), "He is not up and aside: " + at(h, c));
        });
    }

    /** A stone lip over the foot of the wall is dug out of the way of heads; the same lip of planks is left alone. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 1600)
    public static void anOverhangOfStoneIsDugAndStillWalkable(GameTestHelper h) {
        CompanionEntity c = wall(h, 4, Blocks.STONE);
        box(h, 7, 5, 0, 7, 5, SIZE - 1, Blocks.STONE);
        give(c, 16);
        c.setItem(8, new ItemStack(Items.IRON_PICKAXE));
        order(h, c, true);
        CompanionLift.Plan plan = c.lift.plan();
        h.succeedWhen(() -> built(h, c, plan));
    }

    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 900)
    public static void someonesPlanksAndDoorStayAsTheyWere(GameTestHelper h) {
        CompanionEntity c = wall(h, 3, Blocks.OAK_PLANKS);
        box(h, 7, 4, 0, 7, 4, SIZE - 1, Blocks.OAK_PLANKS);
        h.setBlock(new BlockPos(8, 2, 8), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST));
        h.setBlock(new BlockPos(8, 3, 8), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        List<net.minecraft.world.level.block.state.BlockState> before = snapshot(h, 7, 2, 0, 9, 5, SIZE - 1);
        give(c, 16);
        var said = order(h, c, null);
        h.runAfterDelay(400, () -> {
            List<net.minecraft.world.level.block.state.BlockState> after = snapshot(h, 7, 2, 0, 9, 5, SIZE - 1);
            for (int i = 0; i < before.size(); i++) if (!before.get(i).isAir()) h.assertTrue(before.get(i) == after.get(i), "Changed: " + before.get(i) + " to " + after.get(i));
            for (int y = 2; y <= 3; y++) for (BlockPos by : new BlockPos[]{new BlockPos(7, y, 8), new BlockPos(7, y, 7), new BlockPos(7, y, 9)})
                h.assertTrue(!h.getBlockState(by).is(Blocks.COBBLESTONE), "A block in the doorway at " + by + " | " + said.message());
            h.succeed();
        });
    }

    @GameTest(template = "empty", skyAccess = true)
    public static void aShaftAndLavaAreRefusedInWords(GameTestHelper h) {
        CompanionEntity c = arena(h, new BlockPos(3, 7, 3), new BlockPos(8, 2, 8));
        box(h, 1, 2, 1, 14, 6, 14, Blocks.STONE);
        box(h, 8, 2, 8, 8, 6, 8, Blocks.AIR);
        give(c, 64);
        ServerPlayer player = owner(h, c);
        CompanionActionResult shaft = CompanionEvents.executeAction(player, CompanionLift.ACTION, "", 1);
        h.assertTrue(!shaft.success() && shaft.message().contains("колодец") && !c.lift.active(), "Shaft: " + shaft.message());
        String heard = CompanionDialogue.summarize(List.of(CompanionLocalCommands.action(CompanionLiftCommands.COMMAND)), "План остановлен: " + shaft.message());
        h.assertTrue(heard.contains("колодец"), "The player hears: " + heard);
        box(h, 8, 2, 8, 9, 6, 9, Blocks.AIR);
        CompanionActionResult narrow = CompanionEvents.executeAction(player, CompanionLift.ACTION, "", 1);
        h.assertTrue(!narrow.success() && narrow.message().contains("Расширь"), "Two by two: " + narrow.message());

        // A lane between walls too high to climb, the one low wall to the east and lava in the floor at its foot.
        box(h, 0, 2, 0, SIZE - 1, SKY, SIZE - 1, Blocks.AIR);
        box(h, 0, 2, 2, SIZE - 1, SKY, 2, Blocks.STONE);
        box(h, 0, 2, 14, SIZE - 1, SKY, 14, Blocks.STONE);
        box(h, 8, 2, 3, SIZE - 1, 5, 13, Blocks.STONE);
        box(h, 6, 1, 0, 6, 1, SIZE - 1, Blocks.LAVA);
        stand(h, player, new BlockPos(7, 2, 8), -90);
        CompanionActionResult lava = CompanionEvents.executeAction(player, CompanionLift.ACTION, "", 1);
        h.assertTrue(!lava.success() && lava.message().contains("лава") && !c.lift.active(), "Lava: " + lava.message() + " " + c.lift.plan());
        h.assertTrue(used(c, 64) == 0, "Blocks placed");

        box(h, 6, 1, 0, 6, 1, SIZE - 1, Blocks.STONE);
        c.lift.setEnabled(false);
        CompanionActionResult off = CompanionEvents.executeAction(player, CompanionLift.ACTION, "", 1);
        h.assertTrue(!off.success() && off.message().contains("выключено") && !c.lift.active(), "Off: " + off.message());
        c.lift.setEnabled(true);
        // Far enough from the barriers round the arena that nothing is within reach of the look.
        box(h, 0, 2, 0, SIZE - 1, SKY, SIZE - 1, Blocks.AIR);
        stand(h, player, new BlockPos(10, 2, 10), -90);
        CompanionActionResult open = CompanionEvents.executeAction(player, CompanionLift.ACTION, "", 1);
        h.assertTrue(!open.success() && open.message().contains("не нужны"), "No wall: " + open.message() + " " + c.lift.plan());
        box(h, 12, 2, 0, 12, SKY, SIZE - 1, Blocks.STONE);
        CompanionActionResult high = CompanionEvents.executeAction(player, CompanionLift.ACTION, "", 1);
        h.assertTrue(!high.success() && high.message().contains("выше десяти"), "Too high: " + high.message() + " " + c.lift.plan());
        h.succeed();
    }

    /** Short of blocks with nothing to dig: the number is said and not one block is placed; given more, «продолжай» builds. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 1600)
    public static void tooFewBlocksAreCountedBeforeTheFirst(GameTestHelper h) {
        CompanionEntity c = wall(h, 5, Blocks.STONE);
        give(c, 1);
        var lines = lines(h, c);
        order(h, c, true);
        CompanionLift.Plan[] plan = {c.lift.plan()};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(lines.stream().anyMatch(l -> l.contains("Не хватает блоков") && l.contains("нужно 4") && l.contains("у меня 1")), "Said: " + lines))
                .thenExecute(() -> {
                    h.assertTrue(used(c, 1) == 0 && !c.lift.running() && c.lift.active(), "Placed or gone");
                    give(c, 16);
                    CompanionActionResult on = CompanionEvents.executeAction(owner(h, c), "goal_resume", "", 1);
                    h.assertTrue(on.success() && c.lift.running(), "Resume: " + on.message());
                }).thenWaitUntil(() -> built(h, c, plan[0])).thenSucceed();
    }

    /** Dirt by the player is dug for the steps he lacks, never under the floor. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 2400)
    public static void theMissingBlocksAreDugNearby(GameTestHelper h) {
        CompanionEntity c = wall(h, 3, Blocks.STONE);
        box(h, 2, 2, 2, 2, 3, 12, Blocks.DIRT);
        order(h, c, true);
        h.succeedWhen(() -> {
            h.assertTrue(c.getY() >= h.absolutePos(new BlockPos(0, 5, 0)).getY() - .1, "Not built: " + c.getLastTaskResult() + " " + at(h, c));
            for (int z = 0; z < SIZE; z++) h.assertTrue(h.getBlockState(new BlockPos(3, 1, z)).is(Blocks.STONE), "Floor dug");
        });
    }

    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 1600)
    public static void stopLeavesWhatStandsAndContinueGoesOn(GameTestHelper h) {
        CompanionEntity c = wall(h, 5, Blocks.STONE);
        give(c, 16);
        order(h, c, true);
        CompanionLift.Plan plan = c.lift.plan();
        int[] stood = {0};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(used(c, 16) == 2, "Not two yet"))
                .thenExecute(() -> {
                    CompanionEvents.executeAction(owner(h, c), "stop", "", 1);
                    h.assertTrue(!c.lift.running() && c.lift.active(), "Not put aside");
                    stood[0] = used(c, 16);
                }).thenIdle(100).thenExecute(() -> {
                    h.assertTrue(used(c, 16) == stood[0], "Went on after «стоп»");
                    // A reload in the middle: the staircase is read back put aside.
                    CompoundTag tag = new CompoundTag();
                    c.lift.save(tag);
                    c.lift.load(tag);
                    h.assertTrue(plan.equals(c.lift.plan()) && !c.lift.running(), "Read back as " + c.lift.plan());
                    CompanionActionResult on = CompanionEvents.executeAction(owner(h, c), "goal_resume", "", 1);
                    h.assertTrue(on.success() && c.lift.running(), "Resume: " + on.message());
                }).thenWaitUntil(() -> {
                    built(h, c, plan);
                    h.assertTrue(used(c, 16) == plan.steps(), "Used " + used(c, 16));
                }).thenSucceed();
    }

    /** Another order ends it, and so do the player gone, up, or dead. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 600)
    public static void anotherOrderOrThePlayerGoneEndsIt(GameTestHelper h) {
        CompanionEntity c = wall(h, 5, Blocks.STONE);
        give(c, 16);
        ServerPlayer player = owner(h, c);
        var lines = lines(h, c);
        order(h, c, true);
        // A gesture that would sit him down waits for «стоп», as with any work.
        c.gestures().ask(player, CompanionGestures.Kind.SIT);
        h.assertTrue(!c.gestures().sits() && c.lift.running(), "Sat down over the stairs");
        CompanionEvents.executeAction(player, "wander", "", 1);
        h.assertTrue(!c.lift.active() && c.lift.plan() == null, "Kept after another order");
        stand(h, player, new BlockPos(7, 2, 8), -90);
        order(h, c, true);
        h.startSequence().thenIdle(5).thenExecute(() -> stand(h, player, new BlockPos(7, 2, 40), 0))
                .thenWaitUntil(() -> h.assertTrue(c.lift.plan() == null && lines.stream().anyMatch(l -> l.contains("Ты ушёл")), "Said: " + lines))
                .thenExecute(() -> {
                    stand(h, player, new BlockPos(7, 2, 8), -90);
                    order(h, c, true);
                }).thenIdle(5).thenExecute(() -> stand(h, player, new BlockPos(9, 7, 8), 0))
                .thenWaitUntil(() -> h.assertTrue(c.lift.plan() == null && lines.stream().anyMatch(l -> l.contains("уже наверху")), "Said: " + lines))
                .thenExecute(() -> {
                    stand(h, player, new BlockPos(7, 2, 8), -90);
                    order(h, c, true);
                    player.setHealth(0);
                }).thenWaitUntil(() -> h.assertTrue(c.lift.plan() == null, "Kept for a dead player")).thenSucceed();
    }

    /** Water on the floor is no obstacle to a step; a player who stands where a step goes is asked to move, and no block goes into him. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 1600)
    public static void waterIsNoObstacleAndNoBlockGoesIntoThePlayer(GameTestHelper h) {
        CompanionEntity c = pit(h, 3, new BlockPos(7, 2, 7));
        box(h, 6, 2, 6, 10, 2, 10, Blocks.WATER);
        give(c, 16);
        order(h, c, true);
        CompanionLift.Plan plan = c.lift.plan();
        ServerPlayer player = owner(h, c);
        BlockPos in = plan.step(2);
        var lines = lines(h, c);
        // Out of his way to the foot of the stairs, in the corner farthest from it (this player is not pushed aside as one in the game is).
        BlockPos foot = plan.approach().subtract(h.absolutePos(BlockPos.ZERO));
        BlockPos corner = new BlockPos(foot.getX() > 8 ? 6 : 10, 2, foot.getZ() > 8 ? 6 : 10);
        stand(h, player, corner, 0);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getLevel().getBlockState(plan.step(1)).is(Blocks.COBBLESTONE), "No first step: " + lines))
                .thenExecute(() -> player.teleportTo(in.getX() + .5, in.getY() - 1, in.getZ() + .5))
                .thenWaitUntil(() -> h.assertTrue(lines.stream().anyMatch(l -> l.contains("Отойди")), "Said: " + lines))
                .thenExecute(() -> {
                    h.assertTrue(!h.getLevel().getBlockState(in).is(Blocks.COBBLESTONE), "A block into the player");
                    stand(h, player, corner, 0);
                }).thenWaitUntil(() -> built(h, c, plan)).thenSucceed();
    }

    /**
     * Pushed onto the place of the first step (game 02.01: by him, on his way to it), the player stays there: the stairs go elsewhere, clear of
     * their body, and nobody is asked to move.
     */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 900)
    public static void onThePlaceOfTheFirstStepTheStairsGoElsewhere(GameTestHelper h) {
        CompanionEntity c = pit(h, 5, new BlockPos(7, 2, 7));
        give(c, 16);
        order(h, c, true);
        CompanionLift.Plan first = c.lift.plan();
        ServerPlayer player = owner(h, c);
        BlockPos in = first.step(1);
        // Over the edge of the cell beside, as in the game.
        h.onEachTick(() -> { player.teleportTo(in.getX() + .76, in.getY(), in.getZ() + .8); player.setOnGround(true); });
        var lines = lines(h, c);
        CompanionLift.Plan[] last = {first};
        h.onEachTick(() -> { if (c.lift.plan() != null) last[0] = c.lift.plan(); });
        h.succeedWhen(() -> {
            h.assertTrue(!last[0].equals(first), "The same stairs: " + lines);
            built(h, c, last[0]);
            h.assertTrue(h.getLevel().getBlockState(in).isAir(), "A block into the player");
            if (lines.stream().anyMatch(l -> l.contains("Отойди") || l.contains("ступенька."))) h.fail("Asked to move: " + lines);
        });
    }

    /** A waterlogged chest where a step goes, and a chest under another: planned anew or ended in words, and both stay. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 1600)
    public static void whatIsPutWhereAStepGoesIsLeftAlone(GameTestHelper h) {
        CompanionEntity c = wall(h, 5, Blocks.STONE);
        give(c, 16);
        order(h, c, true);
        CompanionLift.Plan first = c.lift.plan();
        BlockPos wet = first.step(1), chest = first.step(3).below();
        h.getLevel().setBlockAndUpdate(wet, Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.WATERLOGGED, true));
        h.getLevel().setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        h.runAfterDelay(600, () -> {
            h.assertTrue(h.getLevel().getBlockState(wet).is(Blocks.CHEST) && h.getLevel().getBlockState(chest).is(Blocks.CHEST), "Lost: " + h.getLevel().getBlockState(wet) + " " + h.getLevel().getBlockState(chest));
            h.assertTrue(!h.getLevel().getBlockState(wet.above()).is(Blocks.COBBLESTONE) && !h.getLevel().getBlockState(chest.above()).is(Blocks.COBBLESTONE), "A step on a chest");
            h.assertTrue(c.lift.plan() == null || !first.equals(c.lift.plan()), "The same plan: " + c.lift.plan());
            h.succeed();
        });
    }

    /** In a trench one wide the player still gets to the foot of the stairs from where they stand. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 900)
    public static void aTrenchDoesNotWallThePlayerOff(GameTestHelper h) {
        CompanionEntity c = arena(h, new BlockPos(8, 2, 5), new BlockPos(8, 2, 8));
        box(h, 1, 2, 1, 14, 4, 14, Blocks.STONE);
        box(h, 8, 2, 4, 8, 4, 12, Blocks.AIR);
        BlockPos he = h.absolutePos(new BlockPos(8, 2, 5));
        c.setPos(he.getX() + .5, he.getY(), he.getZ() + .5);
        stand(h, owner(h, c), new BlockPos(8, 2, 8), -90);
        give(c, 16);
        order(h, c, true);
        CompanionLift.Plan plan = c.lift.plan();
        h.succeedWhen(() -> {
            built(h, c, plan);
            BlockPos at = h.absolutePos(new BlockPos(8, 2, 8));
            int way = plan.approach().getZ() > at.getZ() ? 1 : -1;
            for (int i = 0; i < 9 && !at.equals(plan.approach()); i++, at = at.offset(0, 0, way))
                h.assertTrue(h.getLevel().getBlockState(at).isAir() && h.getLevel().getBlockState(at.above()).isAir(), "Walled off at " + h.relativePos(at));
            h.assertTrue(at.equals(plan.approach()), "The foot of the stairs is elsewhere: " + plan);
        });
    }

    /** A two-block lump by the player is not the way up. */
    @GameTest(template = "empty", skyAccess = true)
    public static void aLumpIsNotTheWayUp(GameTestHelper h) {
        CompanionEntity c = pit(h, 5, new BlockPos(7, 2, 7));
        box(h, 8, 2, 10, 8, 3, 10, Blocks.STONE);
        give(c, 32);
        order(h, c, true);
        h.assertTrue(c.lift.plan().rise() == 5, "Rise " + c.lift.plan().rise());
        h.succeed();
    }

    /** On a grass rim with no blocks he digs some and still builds: not from the hole he has just made. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 2400)
    public static void blocksDugOnTheRimStillMakeStairs(GameTestHelper h) {
        CompanionEntity c = pit(h, 5, new BlockPos(3, 7, 3));
        for (int x = 1; x <= 14; x++) for (int z = 1; z <= 14; z++) if (x < 6 || x > 10 || z < 6 || z > 10) h.setBlock(new BlockPos(x, 6, z), Blocks.GRASS_BLOCK);
        order(h, c, true);
        h.succeedWhen(() -> {
            h.assertTrue(c.lift.plan() != null, "Given up: " + c.getLastTaskResult());
            built(h, c, c.lift.plan());
        });
    }

    /** Throwing out rubbish keeps him building, picking blocks up keeps the stairs for «продолжай»; a long goal waits; stale stairs let the word by. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 600)
    public static void otherOrdersAndAGoalLiveWithTheStairs(GameTestHelper h) {
        CompanionEntity c = wall(h, 8, Blocks.STONE);
        give(c, 64);
        c.setItem(1, new ItemStack(Items.ROTTEN_FLESH, 3));
        ServerPlayer player = owner(h, c);
        CompanionEvents.executeAction(player, "pursue_goal", "gear_up", 1);
        order(h, c, true);
        CompanionEvents.executeAction(player, CompanionThrowOut.ACTION, "minecraft:rotten_flesh", 3);
        h.assertTrue(c.lift.running(), "Throwing out ended it");
        var goals = CompanionAgendaData.get(h.getLevel().getServer());
        h.runAfterDelay(130, () -> {
            h.assertTrue(c.lift.running(), "Ended: " + c.getLastTaskResult());
            h.assertTrue(goals.active(player.getUUID()).state() != CompanionAgenda.State.ACTIVE && !CompanionAgenda.running(player.getUUID()), "The goal woke: " + goals.active(player.getUUID()).state());
            CompanionEvents.executeAction(player, "pick_up", "minecraft:cobblestone", 1);
            h.assertTrue(!c.lift.running() && c.lift.active(), "Picking up ended it");
            CompanionEvents.executeAction(player, "stop", "", 1);
            stand(h, player, new BlockPos(7, 2, 60), 0);
            CompanionActionResult on = CompanionEvents.executeAction(player, "goal_resume", "", 1);
            h.assertTrue(c.lift.plan() == null && goals.active(player.getUUID()).state() != CompanionAgenda.State.HELD, "The word swallowed: " + on.message());
            CompanionEvents.executeAction(player, "goal_cancel", "", 1);
            h.succeed();
        });
    }

    /** A refused order leaves the dig put aside, not dropped. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 200)
    public static void aRefusedOrderKeepsTheDig(GameTestHelper h) {
        CompanionEntity c = arena(h, new BlockPos(9, 2, 10), new BlockPos(10, 2, 10));
        box(h, 7, 1, 7, 13, 1, 13, Blocks.DIRT);
        ServerPlayer player = owner(h, c);
        CompanionEvents.executeAction(player, "gather_dirt", "", 16);
        h.runAfterDelay(5, () -> {
            CompanionActionResult refused = CompanionEvents.executeAction(player, CompanionLift.ACTION, "", 1);
            h.assertTrue(!refused.success() && refused.message().contains("попроси вывести из пещеры"), refused.message());
            h.assertTrue(c.parked.hasDig() || c.work.isActive(), "The dig is gone");
            CompanionEvents.executeAction(player, "stop", "", 1);
            h.succeed();
        });
    }

    /** Short of blocks, he goes back to his dig; «продолжай» with the blocks given is the stairs again, and the dig comes after them. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 2400)
    public static void continueAfterShortBlocksKeepsTheDig(GameTestHelper h) {
        CompanionEntity c = wall(h, 5, Blocks.STONE);
        box(h, 1, 1, 1, 3, 1, 14, Blocks.DIRT);
        ServerPlayer player = owner(h, c);
        CompanionLift.Plan[] plan = {null};
        List<String> wrong = new ArrayList<>();
        h.startSequence().thenExecute(() -> CompanionEvents.executeAction(player, "gather_dirt", "", 64))
                .thenIdle(5).thenExecute(() -> { order(h, c, true); plan[0] = c.lift.plan(); })
                .thenWaitUntil(() -> h.assertTrue(!c.lift.running() && c.work.isActive(), "Not back at the dig"))
                .thenExecute(() -> {
                    resumeTheStairs(h, c, wrong);
                    if (!c.parked.hasDig()) wrong.add("The dig is gone");
                })
                .thenWaitUntil(() -> built(h, c, plan[0]))
                .thenWaitUntil(() -> h.assertTrue(!c.lift.running() && c.work.isActive(), "The dig did not come back"))
                .thenExecute(() -> CompanionEvents.executeAction(player, "stop", "", 1))
                .thenExecute(() -> h.assertTrue(wrong.isEmpty(), wrong.toString())).thenSucceed();
    }

    /** The same over a long goal: its step stops for the stairs and the goal is not lost. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 2400, batch = "lift_goal")
    public static void continueAfterShortBlocksKeepsTheGoal(GameTestHelper h) {
        CompanionEntity c = wall(h, 5, Blocks.STONE);
        box(h, 1, 5, 1, 3, 6, 3, Blocks.OAK_LEAVES);
        box(h, 2, 2, 2, 2, 5, 2, Blocks.OAK_LOG);
        ServerPlayer player = owner(h, c);
        CompanionLift.Plan[] plan = {null};
        var goals = CompanionAgendaData.get(h.getLevel().getServer());
        List<String> wrong = new ArrayList<>();
        h.startSequence().thenExecute(() -> { CompanionEvents.executeAction(player, "pursue_goal", "gear_up", 1); order(h, c, true); plan[0] = c.lift.plan(); })
                .thenWaitUntil(() -> h.assertTrue(!c.lift.running() && (c.work.isActive() || c.isGatheringTask()), "Not at a step of the goal"))
                .thenExecute(() -> {
                    resumeTheStairs(h, c, wrong);
                    if (c.work.isActive() || c.isGatheringTask()) wrong.add("The step went on beside the stairs");
                })
                .thenWaitUntil(() -> built(h, c, plan[0]))
                .thenExecute(() -> {
                    if (!goals.active(player.getUUID()).state().outstanding()) wrong.add("The goal is lost");
                    CompanionEvents.executeAction(player, "goal_cancel", "", 1);
                }).thenExecute(() -> h.assertTrue(wrong.isEmpty(), wrong.toString())).thenSucceed();
    }

    /** A walk he led is broken off by the stairs: «продолжай» means the stairs while they are still wanted, and the walk the next time. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 2400)
    public static void aBrokenOffWalkWaitsBehindTheStairs(GameTestHelper h) {
        CompanionEntity c = wall(h, 5, Blocks.STONE);
        give(c, 1);
        ServerPlayer player = owner(h, c);
        CompanionLift.Plan[] plan = {null};
        List<String> wrong = new ArrayList<>();
        h.startSequence().thenExecute(() -> CompanionEvents.executeAction(player, "walk_heading", "west", 40))
                .thenIdle(5).thenExecute(() -> { order(h, c, true); plan[0] = c.lift.plan(); })
                .thenWaitUntil(() -> h.assertTrue(!c.lift.running() && c.lift.active(), "Not short of blocks"))
                .thenExecute(() -> {
                    resumeTheStairs(h, c, wrong);
                    if (c.work.isActive()) wrong.add("He walked on");
                })
                .thenWaitUntil(() -> built(h, c, plan[0]))
                .thenWaitUntil(() -> h.assertTrue(!c.lift.running(), "Still building"))
                .thenExecute(() -> {
                    CompanionActionResult on = CompanionEvents.executeAction(player, "goal_resume", "", 1);
                    if (!c.work.isActive()) wrong.add("The walk is lost: " + on.message());
                    CompanionEvents.executeAction(player, "stop", "", 1);
                }).thenExecute(() -> h.assertTrue(wrong.isEmpty(), wrong.toString())).thenSucceed();
    }

    /** Stairs put aside and no longer wanted do not take «продолжай» from the dig under way. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 200)
    public static void stairsNoLongerWantedLeaveTheDigAlone(GameTestHelper h) {
        CompanionEntity c = wall(h, 5, Blocks.STONE);
        box(h, 1, 1, 1, 3, 1, 14, Blocks.DIRT);
        give(c, 16);
        ServerPlayer player = owner(h, c);
        order(h, c, true);
        CompanionEvents.executeAction(player, "gather_dirt", "", 64);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.lift.active() && c.work.isActive(), "Not set: " + c.getLastTaskResult());
            h.assertTrue(CompanionGoOn.answer(player, false) == null, "Wanted stairs must hear the word");
            stand(h, player, new BlockPos(9, 7, 8), 0);
            String urged = CompanionGoOn.answer(player, false);
            h.assertTrue(urged != null && c.work.isActive(), "The dig would be cancelled");
            stand(h, player, new BlockPos(7, 2, 40), 0);
            h.assertTrue(CompanionGoOn.answer(player, false) != null, "Gone far, the stairs still took the word");
            CompanionEvents.executeAction(player, "stop", "", 1);
            h.succeed();
        });
    }

    private static void resumeTheStairs(GameTestHelper h, CompanionEntity c, List<String> wrong) {
        c.setItem(20, new ItemStack(Items.COBBLESTONE, 16));
        String urged = CompanionGoOn.answer(owner(h, c), false);
        if (urged != null) wrong.add("The word never reached the stairs: " + urged);
        CompanionActionResult on = CompanionEvents.executeAction(owner(h, c), "goal_resume", "", 1);
        if (!on.success() || !c.lift.running()) wrong.add("Resume: " + on.message());
    }

    /** His patience counts standing still, not a walk that takes long. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 2400)
    public static void aLongWalkIsNoGivingUp(GameTestHelper h) {
        CompanionEntity c = wall(h, 3, Blocks.STONE);
        BlockPos from = h.absolutePos(new BlockPos(0, 2, 0));
        c.setPos(from.getX() + .5, from.getY(), from.getZ() + .5);
        var speed = c.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        speed.setBaseValue(speed.getBaseValue() * .3);
        give(c, 16);
        var lines = lines(h, c);
        order(h, c, true);
        CompanionLift.Plan plan = c.lift.plan();
        h.succeedWhen(() -> {
            h.assertTrue(lines.stream().noneMatch(l -> l.contains("Не могу подобраться")), "Gave up on the way: " + at(h, c));
            built(h, c, plan);
        });
    }

    /** Afloat in deep water he either builds or says that he cannot: never silent with the stairs «under way». */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 1200)
    public static void inDeepWaterHeIsNotSilent(GameTestHelper h) {
        CompanionEntity c = pit(h, 5, new BlockPos(7, 2, 7));
        box(h, 6, 2, 6, 10, 4, 10, Blocks.WATER);
        give(c, 64);
        var lines = lines(h, c);
        h.runAfterDelay(10, () -> order(h, c, true));
        h.runAfterDelay(20, () -> h.succeedWhen(() -> h.assertTrue(!c.lift.running() && !lines.isEmpty() || lines.stream().anyMatch(l -> l.contains("Готово")),
                "Silent: running " + c.lift.running() + " " + at(h, c) + " " + lines)));
    }

    /** What may bring the missing blocks, or hands something over, holds the stairs for «продолжай». */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 200)
    public static void gatheringBlocksHoldsTheStairs(GameTestHelper h) {
        CompanionEntity c = wall(h, 5, Blocks.STONE);
        give(c, 16);
        ServerPlayer player = owner(h, c);
        for (String action : new String[]{"gather_dirt", "gather_stone", "give_items"}) {
            order(h, c, true);
            CompanionEvents.executeAction(player, action, action.equals("give_items") ? "minecraft:cobblestone" : "", 1);
            h.assertTrue(c.lift.active() && !c.lift.running(), action + " wiped the stairs");
            CompanionEvents.executeAction(player, "stop", "", 1);
        }
        h.succeed();
    }

    /** A word that is no other work leaves him building. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 200)
    public static void smallOrdersLeaveTheStairsBeingBuilt(GameTestHelper h) {
        CompanionEntity c = wall(h, 5, Blocks.STONE);
        give(c, 16);
        c.setItem(1, new ItemStack(Items.STONE_SWORD));
        ServerPlayer player = owner(h, c);
        for (String[] said : new String[][]{{"equip_item", "minecraft:stone_sword"}, {"unequip_item", "minecraft:stone_sword"}, {"autonomy", "off"}, {"goal_defer", ""}, {"goal_cancel", ""}}) {
            order(h, c, true);
            CompanionEvents.executeAction(player, said[0], said[1], 1);
            h.assertTrue(c.lift.running(), said[0] + " ended the stairs");
        }
        CompanionEvents.executeAction(player, "stop", "", 1);
        h.succeed();
    }

    /** A call or a hold in the middle is answered: the stairs wait for «продолжай». */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 200)
    public static void aCallOrAHoldSaysTheStairsWait(GameTestHelper h) {
        CompanionEntity c = wall(h, 5, Blocks.STONE);
        give(c, 16);
        ServerPlayer player = owner(h, c);
        var server = h.getLevel().getServer();
        for (String said : new String[]{"companion summon", "companion follow", "companion stay", "companion guard", "come"}) {
            stand(h, player, new BlockPos(7, 2, 8), -90);
            order(h, c, true);
            if (said.startsWith("companion ")) server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), said);
            else CompanionEvents.executeAction(player, said, "", 1);
            h.assertTrue(c.lift.active() && !c.lift.running(), said + " did not hold the stairs");
            h.assertTrue(c.autonomyLine().contains("Ступеньки пока оставил"), said + ": " + c.autonomyLine());
            c.autonomySay("…");
        }
        CompanionEvents.executeAction(player, "stop", "", 1);
        h.succeed();
    }

    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 200)
    public static void thePlayerInAnotherWorldIsTold(GameTestHelper h) {
        CompanionEntity c = wall(h, 5, Blocks.STONE);
        give(c, 16);
        ServerPlayer player = owner(h, c);
        var lines = lines(h, c);
        order(h, c, true);
        h.runAfterDelay(3, () -> player.setServerLevel(h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER)));
        h.runAfterDelay(13, () -> {
            player.setServerLevel(h.getLevel());
            h.assertTrue(c.lift.plan() == null && lines.stream().anyMatch(l -> l.contains("в другом мире")), "Said: " + lines);
            h.succeed();
        });
    }

    /** Taken off the stairs in the middle of a swing, he leaves no cracks behind. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 1200)
    public static void aDigTakenFromHimLeavesNoCracks(GameTestHelper h) {
        CompanionEntity c = wall(h, 3, Blocks.STONE);
        box(h, 2, 2, 2, 2, 3, 12, Blocks.DIRT);
        order(h, c, true);
        boolean[] cracked = {false};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(c.dirtBreaking.busy(), "No swing yet"))
                .thenExecute(() -> {
                    c.lift.goal.stop();
                    cracked[0] = c.dirtBreaking.busy();
                }).thenExecute(() -> h.assertTrue(!cracked[0], "The cracks stayed")).thenSucceed();
    }

    /** Building the stairs he neither offers a walk nor comes up with a joke. */
    @GameTest(template = "empty", skyAccess = true, timeoutTicks = 200)
    public static void noOfferNorJokeOverTheStairs(GameTestHelper h) {
        CompanionEntity c = wall(h, 5, Blocks.STONE);
        give(c, 16);
        ServerPlayer player = owner(h, c);
        h.runAfterDelay(10, () -> {
            c.setLifestyle(false, true);
            c.social.jokeWalkUntil = h.getLevel().getGameTime() + 100;
            stand(h, player, new BlockPos(7, 2, 60), 0);
            h.assertTrue(CompanionActivityOffers.free(player, c, 128) && c.social.approachForJoke(), "Not free to begin with: "
                    + CompanionActivityOffers.free(player, c, 128) + " " + c.social.approachForJoke());
            stand(h, player, new BlockPos(7, 2, 8), -90);
            order(h, c, true);
            stand(h, player, new BlockPos(7, 2, 60), 0);
            h.assertTrue(!CompanionActivityOffers.free(player, c, 128), "Offering over the stairs");
            h.assertTrue(!c.social.approachForJoke(), "Joking over the stairs");
            // The client hears of it by this line alone, and keeps its own jokes and offers back.
            h.assertTrue(c.getActivityForAi().startsWith(CompanionLift.DOING) && CompanionLift.building(c), "To the client: " + c.getActivityForAi());
            CompanionEvents.executeAction(player, "stop", "", 1);
            h.succeed();
        });
    }

    /** The stairs stand, and a player's box goes up every jump of them: from the foot to the top. */
    private static void built(GameTestHelper h, CompanionEntity c, CompanionLift.Plan plan) {
        List<BlockPos> way = new ArrayList<>();
        way.add(plan.approach());
        for (int i = 1; i <= plan.steps(); i++) way.add(plan.step(i).above());
        way.add(plan.top());
        var level = h.getLevel();
        for (int i = 1; i < way.size(); i++) {
            BlockPos from = way.get(i - 1), to = way.get(i);
            h.assertTrue(to.getY() - from.getY() == 1 && from.atY(0).distManhattan(to.atY(0)) == 1, "Not a jump: " + from + " to " + to);
            h.assertTrue(Block.isShapeFullBlock(level.getBlockState(to.below()).getCollisionShape(level, to.below())), "No step under " + h.relativePos(to) + " | " + c.getLastTaskResult() + " " + at(h, c));
            // Up in his own column by a jump and a quarter, then over and down onto the next step.
            for (AABB box : new AABB[]{body(from, 0).expandTowards(0, 1.25, 0), body(from, 1.05).minmax(body(to, .05)), body(to, 0)})
                h.assertTrue(level.noBlockCollision(null, box.deflate(1.0e-4)), "Blocked between " + h.relativePos(from) + " and " + h.relativePos(to));
        }
    }

    private static AABB body(BlockPos feet, double lift) {
        return new AABB(feet.getX() + .2, feet.getY() + lift, feet.getZ() + .2, feet.getX() + .8, feet.getY() + lift + 1.8, feet.getZ() + .8);
    }

    private static CompanionActionResult order(GameTestHelper h, CompanionEntity c, Boolean accepted) {
        CompanionActionResult result = CompanionEvents.executeAction(owner(h, c), CompanionLift.ACTION, "", 1);
        if (accepted != null) h.assertTrue(result.success() == accepted, result.message());
        return result;
    }

    private static List<String> lines(GameTestHelper h, CompanionEntity c) {
        List<String> lines = new ArrayList<>();
        int[] serial = {c.autonomyLineSerial()};
        h.onEachTick(() -> { if (serial[0] != c.autonomyLineSerial()) { serial[0] = c.autonomyLineSerial(); lines.add(c.autonomyLine()); } });
        return lines;
    }

    private static CompanionEntity arena(GameTestHelper h, BlockPos he, BlockPos them) {
        box(h, 0, 0, 0, SIZE - 1, 1, SIZE - 1, Blocks.STONE);
        box(h, 0, 2, 0, SIZE - 1, SKY, SIZE - 1, Blocks.AIR);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), he);
        var player = h.makeMockServerPlayerInLevel();
        stand(h, player, them, 0);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        return c;
    }

    /** A pit {@code deep} blocks, five wide, in a block of stone; the player in its middle. */
    private static CompanionEntity pit(GameTestHelper h, int deep, BlockPos he) {
        CompanionEntity c = arena(h, he, new BlockPos(8, 2, 8));
        box(h, 1, 2, 1, 14, deep + 1, 14, Blocks.STONE);
        box(h, 6, 2, 6, 10, deep + 1, 10, Blocks.AIR);
        if (he.getY() == 2) { BlockPos at = h.absolutePos(he); c.setPos(at.getX() + .5, at.getY(), at.getZ() + .5); }
        return c;
    }

    /** A wall {@code high} blocks over the floor, east of the player, who looks at it. */
    private static CompanionEntity wall(GameTestHelper h, int high, Block block) {
        CompanionEntity c = arena(h, new BlockPos(4, 2, 8), new BlockPos(7, 2, 8));
        box(h, 8, 2, 0, SIZE - 1, high + 1, SIZE - 1, block);
        stand(h, owner(h, c), new BlockPos(7, 2, 8), -90);
        return c;
    }

    private static void stand(GameTestHelper h, ServerPlayer player, BlockPos at, float yaw) {
        BlockPos stand = h.absolutePos(at);
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        player.setYRot(yaw);
        player.setOnGround(true);
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }

    private static void box(GameTestHelper h, int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) h.setBlock(new BlockPos(x, y, z), block);
    }

    private static List<net.minecraft.world.level.block.state.BlockState> snapshot(GameTestHelper h, int x0, int y0, int z0, int x1, int y1, int z1) {
        List<net.minecraft.world.level.block.state.BlockState> states = new ArrayList<>();
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) states.add(h.getBlockState(new BlockPos(x, y, z)));
        return states;
    }

    private static void give(CompanionEntity c, int blocks) { c.setItem(0, new ItemStack(Items.COBBLESTONE, blocks)); }

    private static int used(CompanionEntity c, int had) {
        int left = 0;
        for (ItemStack stack : c.companionInventory) if (stack.is(Items.COBBLESTONE)) left += stack.getCount();
        return had - left;
    }

    private static String at(GameTestHelper h, CompanionEntity c) { return h.relativePos(c.blockPosition()).toShortString(); }
}
