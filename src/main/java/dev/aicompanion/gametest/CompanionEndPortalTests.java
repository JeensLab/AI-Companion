package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndPortalFrameBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * «Открой портал Края»: he puts eyes of ender of his own into the empty frames of an End portal near him, as a player does,
 * standing outside the ring. The ring is built here block by block (no stronghold in the flat world of a GameTest).
 * And the End's own exit, open once the dragon is dead: he goes in only after the player.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionEndPortalTests {
    /**
     * The ring's corner of least x and z; the frames stand on the border of the five by five from here. In the middle of the
     * widest arena: he looks for frames 32 blocks round, and the rings of the tests beside this one are farther off than that.
     */
    private static final int X = 66, Z = 62;
    /** The floor of the arenas with the End's exit, whose player and Oleg are CompanionPortalTests' (they stand on it). */
    private static final int GROUND = 5;
    /** The corner of a stronghold's portal room in such an arena: its door at the least z, the steps and the ring behind them. */
    private static final int ROOM_X = 10, ROOM_Z = 8;

    /**
     * A stronghold's portal room as the game builds it (the live case of 26.12): the ring two blocks over the floor, lava under it,
     * stairs on one side. The player drops into the middle cell, two blocks from any place to stand, and Oleg on the stairs follows.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "portal")
    public static void fromTheStairsOfAPortalRoomHeFollowsThePlayer(GameTestHelper h) { followFromTheRoom(h, 5, 3, 5); }

    /** The same from the floor on the far side: by the stairs, at once, and none of the soil in his bag is put down. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "portal")
    public static void fromTheFarFloorOfAPortalRoomHeTakesTheStairs(GameTestHelper h) { followFromTheRoom(h, 5, 1, 14); }

    /** A block below the frames, at the ring's far corner: no jump takes him over a frame from there, he goes round. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "portal")
    public static void fromBelowTheFramesHeGoesRoundToTheStairs(GameTestHelper h) { followFromTheRoom(h, 3, 2, 12); }

    /** The place is given from the room's corner, as CompanionFirstThroughTests builds it: the ring at x 3..7, y 3, z 8..12. */
    private static void followFromTheRoom(GameTestHelper h, int x, int y, int z) {
        CompanionPortalTests.ground(h);
        CompanionFirstThroughTests.portalRoom(h);
        BlockPos room = new BlockPos(10, 5, 8), middle = room.offset(5, 3, 10);
        h.assertBlockPresent(Blocks.END_PORTAL, middle);
        CompanionEntity companion = CompanionPortalTests.spawn(h, room.getX() + x, room.getY() + y, room.getZ() + z);
        companion.setItem(0, new ItemStack(Items.DIRT, 64));
        var start = companion.position();
        var id = companion.getUUID();
        var end = h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.END);
        h.assertTrue(end != null, "No End to test with");
        var owner = CompanionPortalTests.stepInto(h, companion, middle);
        CompanionPortalTests.leaveFor(h, owner, end, 100, 50, 0);
        h.onEachTick(() -> h.assertTrue(companion.isRemoved() || !companion.isInLava() && companion.getHealth() == companion.getMaxHealth(),
                "Harmed at " + companion.blockPosition().subtract(h.absolutePos(room)) + ", health " + companion.getHealth()));
        // Sixty ticks of standing is where his self-rescue takes over and builds a column.
        h.runAtTickTime(50, () -> h.assertTrue(companion.isRemoved() || companion.position().distanceTo(start) > 1, "Still standing at tick 50"));
        h.succeedWhen(() -> {
            h.assertTrue(end.getEntity(id) instanceof CompanionEntity, "Still at "
                    + companion.blockPosition().subtract(h.absolutePos(room)) + ": " + companion.getLastTaskResult());
            h.assertTrue(h.getLevel().getEntity(id) == null, "He is in two worlds");
            CompanionEntity over = (CompanionEntity) end.getEntity(id);
            // His health is watched in the room only: on the End's one platform the copies of a repeated run crush each other.
            h.assertTrue(over.getItem(0).is(Items.DIRT) && over.getItem(0).getCount() == 64, "Put soil down: " + over.getItem(0));
        });
    }

    /** Through a gateway of the End the player is a thousand blocks off in the same world, over the void: he says at once that he cannot come and how to call him. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "end_gateway")
    public static void thePlayerGoneThroughAGatewayHeSaysHowToCallHim(GameTestHelper h) {
        CompanionPortalTests.ground(h);
        var heard = CompanionPortalTests.heard(h);
        var id = heard.companion().getUUID();
        var end = h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.END);
        heard.owner().teleportTo(end, 30.5, 80, .5, 0, 0);
        heard.companion().teleportTo(end, 30.5, 80, .5, java.util.Set.of(), 0, 0);
        int[] ticks = {-1};
        h.onEachTick(() -> {
            if (!(end.getEntity(id) instanceof CompanionEntity there) || ticks[0] == Integer.MAX_VALUE) return;
            if (ticks[0] < 0) ticks[0] = there.tickCount;
            if (there.tickCount < ticks[0] + 20) return;
            h.assertTrue(heard.lines("/companion summon") == 0, "Said beside the player: " + heard.lines());
            ticks[0] = Integer.MAX_VALUE;
            heard.owner().teleportTo(end, 1030.5, 80, .5, 0, 0);
        });
        h.succeedWhen(() -> h.assertTrue(heard.lines("Врата") == 1 && heard.lines("/companion summon") == 1, "At " + ticks[0] + ", said " + heard.lines()));
    }

    /** The room of a stronghold: the frames hang two blocks over a pool of lava. Twelve eyes: every frame gets one, the portal opens. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void twelveEyesOfHisOpenThePortalOverTheLava(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        List<BlockPos> frames = ring(h, 3, true);
        companion.setItem(0, new ItemStack(Items.ENDER_EYE, 12));
        CompanionActionResult started = CompanionEvents.executeAction(owner(h, companion), "open_end_portal", "", 1);
        h.assertTrue(started.success(), "Order refused: " + started.message());
        h.onEachTick(() -> h.assertTrue(outside(h, companion), "He stands in the ring: " + companion.blockPosition()));
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("Вставил 12 очей") && companion.getLastTaskResult().contains("Портал Края открыт"), companion.getLastTaskResult());
            h.assertTrue(eyes(h, frames) == 12 && portal(h, 3) == 9, "Eyes in the frames " + eyes(h, frames) + ", portal blocks " + portal(h, 3));
            h.assertTrue(count(companion) == 0, "Eyes left in the bag: " + count(companion));
        });
    }

    /**
     * Live game 26.12: every cell of the bag taken, twelve eyes in one of them and a sword in his hand. Taking an eye in hand is a
     * trade: the eyes go into the hand and the sword into their cell, nothing is lost.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void withAFullBagTheSwordTradesPlacesWithTheEyes(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        List<BlockPos> frames = ring(h, 1, false);
        for (int slot = 0; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.PAPER, 64));
        companion.setItem(0, new ItemStack(Items.ENDER_EYE, 12));
        companion.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        CompanionActionResult started = CompanionEvents.executeAction(owner(h, companion), "open_end_portal", "", 1);
        h.assertTrue(started.success(), "Order refused: " + started.message());
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && eyes(h, frames) == 12 && portal(h, 1) == 9, "Eyes in the frames " + eyes(h, frames) + ": " + companion.getLastTaskResult());
            h.assertTrue(count(companion) == 0, "Eyes left: " + count(companion));
            int swords = companion.getMainHandItem().is(Items.IRON_SWORD) ? 1 : 0, paper = 0;
            for (int slot = 0; slot < companion.getContainerSize(); slot++) {
                ItemStack stack = companion.getItem(slot);
                if (stack.is(Items.IRON_SWORD)) swords += stack.getCount();
                if (stack.is(Items.PAPER)) paper += stack.getCount();
            }
            h.assertTrue(swords == 1 && paper == 64 * (companion.getContainerSize() - 1), "Swords " + swords + ", paper " + paper);
        });
    }

    /**
     * A stronghold's spawner stands on the top step before the ring, two blocks off its frames: as long as a player is near, it lets
     * out silverfish. He breaks it with the pickaxe of his bag before the first eye, then opens the portal; the experience it
     * drops for a pickaxe lies by it (the player is away: a spawner near him would let silverfish out into the test).
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void theSpawnerBeforeTheRingIsBrokenFirst(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        List<BlockPos> frames = ring(h, 3, true);
        BlockPos spawner = spawner(h, 3);
        away(h, companion);
        companion.setItem(0, new ItemStack(Items.ENDER_EYE, 12));
        companion.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "open_end_portal", "", 1).success(), "Order refused: " + companion.getLastTaskResult());
        h.onEachTick(() -> h.assertTrue(eyes(h, frames) == 0 || !h.getBlockState(spawner).is(Blocks.SPAWNER), "An eye was put in with the spawner standing"));
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("Сломал спаунер") && companion.getLastTaskResult().contains("Портал Края открыт"), companion.getLastTaskResult());
            h.assertTrue(h.getBlockState(spawner).isAir() && eyes(h, frames) == 12 && portal(h, 3) == 9, "Spawner " + h.getBlockState(spawner) + ", eyes in the frames " + eyes(h, frames));
            h.assertTrue(experience(h) >= 15, "Experience by the spawner: " + experience(h));
        });
    }

    /**
     * No pickaxe: the spawner is broken by hand, as slowly as a player breaks it (25 seconds), and drops no experience, as for a
     * player. A spawner of another mob nearer the ring (a dungeon's under a stronghold) is not his to break.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void withNoPickaxeTheSpawnerIsBrokenByHand(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        List<BlockPos> frames = ring(h, 1, false);
        BlockPos spawner = spawner(h, 1), other = new BlockPos(X + 2, 1, Z + 5);
        h.setBlock(other, Blocks.SPAWNER);
        if (h.getBlockEntity(other) instanceof net.minecraft.world.level.block.entity.SpawnerBlockEntity block)
            block.setEntityId(net.minecraft.world.entity.EntityType.ZOMBIE, h.getLevel().random);
        away(h, companion);
        companion.setItem(0, new ItemStack(Items.ENDER_EYE, 12));
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "open_end_portal", "", 1).success(), "Order refused: " + companion.getLastTaskResult());
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("Сломал спаунер") && companion.getLastTaskResult().contains("Портал Края открыт"), companion.getLastTaskResult());
            h.assertTrue(h.getBlockState(spawner).isAir() && eyes(h, frames) == 12 && portal(h, 1) == 9, "Spawner " + h.getBlockState(spawner) + ", eyes in the frames " + eyes(h, frames));
            h.assertTrue(h.getBlockState(other).is(Blocks.SPAWNER) && experience(h) == 0, "The other spawner " + h.getBlockState(other) + ", experience " + experience(h));
        });
    }

    /**
     * Lava let out on the floor by the ring's south side: he stands on no cell with lava in it or beside it. Every frame he can come
     * to from a dry cell gets its eye, the east, west and north ones at least; the rest are left and he says why (in game 24.11 he
     * gave up at the first frame he could not come to, the others empty).
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void lavaOnTheFloorItsSideIsLeftAndTheOthersAreFilled(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        List<BlockPos> frames = ring(h, 1, false);
        for (int x = 1; x <= 3; x++) h.setBlock(new BlockPos(X + x, 1, Z + 6), Blocks.LAVA);
        companion.setItem(0, new ItemStack(Items.ENDER_EYE, 12));
        int[] seen = {0};
        h.onEachTick(() -> {
            BlockPos feet = companion.blockPosition();
            boolean wet = companion.level().getFluidState(feet).is(net.minecraft.tags.FluidTags.LAVA);
            for (Direction side : Direction.Plane.HORIZONTAL) wet |= companion.level().getFluidState(feet.relative(side)).is(net.minecraft.tags.FluidTags.LAVA);
            h.assertTrue(eyes(h, frames) == seen[0] || !wet, "An eye was put in from a cell by lava: " + feet);
            seen[0] = eyes(h, frames);
        });
        // The lava runs its three blocks first.
        h.runAfterDelay(100, () -> h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "open_end_portal", "", 1).success(), "Order refused: " + companion.getLastTaskResult()));
        h.succeedWhen(() -> {
            h.assertTrue(seen[0] > 0, "Not begun");
            done(h, companion);
            int in = eyes(h, frames);
            h.assertTrue(in >= 9 && in < 12 && count(companion) == 12 - in, "Eyes in the frames " + in + ", in the bag " + count(companion));
            h.assertTrue(!companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("У рамки лава — не подойти. Вставил " + in + " ")
                    && companion.getLastTaskResult().contains("пустых рамок ещё " + (12 - in)), companion.getLastTaskResult());
        });
    }

    /**
     * A ring a player set on the ground, two eyes in it already; five in his bag: he puts in the five and says how many are
     * missing. Given five more and told again he goes on with the empty ones. The order finds him standing in the ring: he
     * steps out of it first and puts no eye in from there, or the portal that opens in the ring would take him to the End.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void tooFewEyesHeSaysHowManyAreMissingAndGoesOnWhenGivenMore(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        List<BlockPos> frames = ring(h, 1, false);
        for (int i = 0; i < 2; i++) h.setBlock(frames.get(i), h.getBlockState(frames.get(i)).setValue(EndPortalFrameBlock.HAS_EYE, true));
        companion.setItem(0, new ItemStack(Items.ENDER_EYE, 5));
        BlockPos middle = h.absolutePos(new BlockPos(X + 2, 1, Z + 2));
        companion.teleportTo(middle.getX() + .5, middle.getY(), middle.getZ() + .5);
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "open_end_portal", "", 1).success(), "Order refused: " + companion.getLastTaskResult());
        boolean[] again = {false};
        int[] seen = {2};
        h.onEachTick(() -> {
            h.assertTrue(eyes(h, frames) == seen[0] || outside(h, companion), "An eye was put in from inside the ring: he stands at " + companion.blockPosition());
            seen[0] = eyes(h, frames);
        });
        h.succeedWhen(() -> {
            done(h, companion);
            if (!again[0]) {
                h.assertTrue(!companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("Вставил 5 очей, не хватает ещё 5"), companion.getLastTaskResult());
                h.assertTrue(eyes(h, frames) == 7 && portal(h, 1) == 0 && count(companion) == 0, "Eyes in the frames " + eyes(h, frames));
                companion.setItem(0, new ItemStack(Items.ENDER_EYE, 6));
                again[0] = true;
                h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "open_end_portal", "", 1).success(), "The second order refused: " + companion.getLastTaskResult());
            }
            h.assertTrue(companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("Вставил 5 очей") && companion.getLastTaskResult().contains("Портал Края открыт"), companion.getLastTaskResult());
            h.assertTrue(eyes(h, frames) == 12 && portal(h, 1) == 9 && count(companion) == 1, "Eyes in the frames " + eyes(h, frames) + ", in the bag " + count(companion));
            h.assertTrue(companion.isAlive() && companion.level() == h.getLevel(), "The portal took him");
        });
    }

    /** «Стоп» with three eyes in: he stops, the eyes stay in the frames and the rest in his bag; told again he fills the empty ones. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void stoppedHalfWayTheEyesStayAndTheNextOrderGoesOn(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        List<BlockPos> frames = ring(h, 3, true);
        companion.setItem(0, new ItemStack(Items.ENDER_EYE, 12));
        ServerPlayer player = owner(h, companion);
        h.assertTrue(CompanionEvents.executeAction(player, "open_end_portal", "", 1).success(), "Order refused: " + companion.getLastTaskResult());
        int[] stoppedAt = {-1};
        h.onEachTick(() -> {
            if (stoppedAt[0] >= 0 || eyes(h, frames) < 3) return;
            CompanionEvents.executeAction(player, "stop", "", 1);
            stoppedAt[0] = eyes(h, frames);
            h.assertTrue(!companion.isWorking() && stoppedAt[0] < 12 && count(companion) == 12 - stoppedAt[0], "At «стоп»: in the frames " + stoppedAt[0] + ", in the bag " + count(companion));
            h.assertTrue(CompanionEvents.executeAction(player, "open_end_portal", "", 1).success(), "The second order refused: " + companion.getLastTaskResult());
        });
        h.succeedWhen(() -> {
            h.assertTrue(stoppedAt[0] >= 0, "Not stopped yet");
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("Портал Края открыт"), companion.getLastTaskResult());
            h.assertTrue(eyes(h, frames) == 12 && portal(h, 3) == 9 && count(companion) == 0, "Eyes in the frames " + eyes(h, frames) + ", in the bag " + count(companion));
        });
    }

    /**
     * One frame is empty and the player stands in the ring: the last eye would open the portal under him. He is told to step out,
     * the eye stays in the bag; with the player out of the ring the next order opens the portal.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1200)
    public static void theLastEyeWaitsForThePlayerToLeaveTheRing(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        List<BlockPos> frames = ring(h, 1, false);
        for (int i = 1; i < 12; i++) h.setBlock(frames.get(i), h.getBlockState(frames.get(i)).setValue(EndPortalFrameBlock.HAS_EYE, true));
        companion.setItem(0, new ItemStack(Items.ENDER_EYE, 2));
        ServerPlayer player = owner(h, companion);
        BlockPos middle = h.absolutePos(new BlockPos(X + 2, 1, Z + 2)), away = h.absolutePos(new BlockPos(X - 6, 1, Z - 6));
        player.teleportTo(middle.getX() + .5, middle.getY(), middle.getZ() + .5);
        h.assertTrue(CompanionEvents.executeAction(player, "open_end_portal", "", 1).success(), "Order refused: " + companion.getLastTaskResult());
        boolean[] again = {false};
        h.succeedWhen(() -> {
            done(h, companion);
            if (!again[0]) {
                h.assertTrue(!companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("Выйди из кольца"), companion.getLastTaskResult());
                h.assertTrue(eyes(h, frames) == 11 && portal(h, 1) == 0 && count(companion) == 2, "Eyes in the frames " + eyes(h, frames) + ", in the bag " + count(companion));
                h.assertTrue(player.level() == h.getLevel(), "The player was sent to the End");
                player.teleportTo(away.getX() + .5, away.getY(), away.getZ() + .5);
                again[0] = true;
                h.assertTrue(CompanionEvents.executeAction(player, "open_end_portal", "", 1).success(), "The second order refused: " + companion.getLastTaskResult());
            }
            h.assertTrue(companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("Портал Края открыт"), companion.getLastTaskResult());
            h.assertTrue(eyes(h, frames) == 12 && portal(h, 1) == 9 && count(companion) == 1, "Eyes in the frames " + eyes(h, frames) + ", in the bag " + count(companion));
        });
    }

    /** No frame near, no eye, a portal that is open already: said at the order, nothing is spent. The phrases and the plan's schema. */
    @GameTest(template = "large_search", skyAccess = true)
    public static void refusalsAndPhrases(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        ServerPlayer player = owner(h, companion);
        companion.setItem(0, new ItemStack(Items.ENDER_EYE, 12));
        CompanionActionResult none = CompanionEvents.executeAction(player, "open_end_portal", "", 1);
        h.assertTrue(!none.success() && none.message().contains("Не вижу рядом рамки портала Края"), "With no frame: " + none.message());
        List<BlockPos> frames = ring(h, 1, false);
        companion.setItem(0, ItemStack.EMPTY);
        CompanionActionResult noEye = CompanionEvents.executeAction(player, "open_end_portal", "", 1);
        h.assertTrue(!noEye.success() && noEye.message().contains("Нет ока Края") && !companion.isWorking(), "With no eye: " + noEye.message());
        // Every frame with an eye and no portal (a ring set wrong): no success is said, no eye is spent.
        for (BlockPos frame : frames) h.setBlock(frame, h.getBlockState(frame).setValue(EndPortalFrameBlock.HAS_EYE, true));
        companion.setItem(0, new ItemStack(Items.ENDER_EYE, 3));
        CompanionActionResult wrong = CompanionEvents.executeAction(player, "open_end_portal", "", 1);
        h.assertTrue(!wrong.success() && wrong.message().contains("рамка собрана не так") && !companion.isWorking() && count(companion) == 3, "With a ring full of eyes and no portal: " + wrong.message());
        // A portal of the End near and none of the Nether: «зайди в портал» sends him into it, «зайди в незер» does not (CompanionFirstThroughTests).
        for (int x = 1; x <= 3; x++) for (int z = 1; z <= 3; z++) h.setBlock(new BlockPos(X + x, 1, Z + z), Blocks.END_PORTAL);
        CompanionActionResult open = CompanionEvents.executeAction(player, "open_end_portal", "", 1);
        h.assertTrue(open.success() && open.message().contains("уже открыт") && !companion.isWorking() && count(companion) == 3, "With the portal open: " + open.message());
        BlockPos beside = h.absolutePos(new BlockPos(X - 2, 1, Z + 2));
        companion.teleportTo(beside.getX() + .5, beside.getY(), beside.getZ() + .5);
        CompanionActionResult nether = CompanionEvents.executeAction(player, "enter_portal", "nether", 1), enter = CompanionEvents.executeAction(player, "enter_portal", "", 1);
        h.assertTrue(!nether.success() && nether.message().contains("нет портала в Незер"), "«Зайди в незер» by the End portal: " + nether.message());
        h.assertTrue(enter.success(), "«Зайди в портал» by the End portal: " + enter.message());

        for (String phrase : List.of("Олег, открой портал Края", "активируй портал в Энд", "вставь очи", "поставь очи в рамки", "вставь очи края в портал")) {
            String routed = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue(routed != null && routed.contains("open_end_portal"), "«" + phrase + "» → " + routed);
        }
        // A frame of the Nether's may stand by unlit: the bare phrase is the model's to read.
        for (String phrase : List.of("открой портал", "открой портал в незер", "вставь очи и иди за мной")) {
            String routed = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue(routed == null || !routed.contains("open_end_portal"), "«" + phrase + "» → " + routed);
        }
        h.assertTrue("open_end_portal".equals(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"open_end_portal\"}]")).getFirst().type()), "The plan's step is not read");
        boolean refused;
        try { CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"open_end_portal\",\"item\":\"minecraft:ender_eye\",\"count\":3}]")); refused = false; } catch (IllegalStateException invalid) { refused = true; }
        h.assertTrue(refused, "A count and an item are taken");
        // What the player hears of the eyes that are missing is the number, not a general «не хватает материалов».
        String heard = dev.aicompanion.client.CompanionDialogue.summarize(List.of(new dev.aicompanion.client.PlannedAction("open_end_portal", 0, 1)),
                "План остановлен: Вставил 5 очей, не хватает ещё 5 — дай мне или скажи сделать.");
        h.assertTrue(heard.contains("Вставил 5 очей") && heard.contains("ещё 5"), "The player hears: " + heard);
        h.succeed();
    }

    /**
     * «Активируй портал» with no «Края» said (stream 29.11: the model refused, «рамок рядом нет»): by a frame of the End within
     * 32 blocks of the player it is his eyes into the frames, at once and with no model; with none near it stays the model's.
     */
    @GameTest(template = "large_search", skyAccess = true)
    public static void aBarePortalPhraseByTheEndsFramesOpensIt(GameTestHelper h) {
        ring(h, 1, false);
        var level = h.getLevel();
        var previous = dev.aicompanion.client.CompanionWorkCommands.workContext();
        try {
            // The player by the ring, beside it, a block above it and 30 blocks off: the client's look round him finds a frame.
            for (BlockPos at : List.of(new BlockPos(X + 2, 1, Z - 1), new BlockPos(X - 3, 1, Z + 2), new BlockPos(X + 2, 2, Z + 2), new BlockPos(X + 30, 1, Z + 2))) {
                BlockPos player = h.absolutePos(at);
                dev.aicompanion.client.CompanionWorkCommands.useWorkContext(dev.aicompanion.client.CompanionWorkCommands.workContext().withEndFrameNear(() -> dev.aicompanion.entity.CompanionEndPortal.frameNear(level, player)));
                for (String phrase : List.of("активируй портал", "Олег, открой портал", "зажги портал")) {
                    String routed = CompanionLocalCommands.route(phrase, "Олег");
                    h.assertTrue(routed != null && routed.contains("open_end_portal"), "«" + phrase + "» at " + at.toShortString() + " → " + routed);
                }
            }
            // 20 blocks above the ring (it looks 16 up and down) no frame is near: the bare phrase is the model's, as by a frame of the Nether.
            BlockPos far = h.absolutePos(new BlockPos(X + 2, 21, Z + 2));
            dev.aicompanion.client.CompanionWorkCommands.useWorkContext(dev.aicompanion.client.CompanionWorkCommands.workContext().withEndFrameNear(() -> dev.aicompanion.entity.CompanionEndPortal.frameNear(level, far)));
            String routed = CompanionLocalCommands.route("активируй портал", "Олег");
            h.assertTrue(routed == null || !routed.contains("open_end_portal"), "Far from the frames → " + routed);
        } finally { dev.aicompanion.client.CompanionWorkCommands.useWorkContext(previous); }
        h.succeed();
    }

    /**
     * A hit silverfish wakes the infested blocks round it (ten blocks across, five up and down) and they crumble: in a stronghold's
     * portal room that lets the pool's lava out on the floor (twice his death in game, 24.11). By the player, with lava six blocks
     * off, he leaves it alone (it goes for no one who did not hit it); the lava gone, he meets it as any monster at the player's side;
     * lava by it again in the fight, he strikes no more and lets it go.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 600)
    public static void aSilverfishByLavaIsLeftAloneAndOneAwayFromItIsFought(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        var silverfish = h.spawn(net.minecraft.world.entity.EntityType.SILVERFISH, 54, 1, 62);
        silverfish.setNoAi(true);
        BlockPos lava = new BlockPos(60, 1, 62);
        h.setBlock(lava, Blocks.LAVA);
        for (Direction side : Direction.Plane.HORIZONTAL) h.setBlock(lava.relative(side), Blocks.BEDROCK);
        // Not killed in the blows of the fight before the lava comes back.
        float whole = 200;
        silverfish.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(whole);
        silverfish.setHealth(whole);
        float[] hit = {0};
        long[] back = {0};
        h.onEachTick(() -> {
            if (back[0] == 0 && h.getBlockState(lava).is(Blocks.LAVA))
                h.assertTrue(companion.getTarget() != silverfish && silverfish.getHealth() == whole, "A silverfish by lava was fought: health " + silverfish.getHealth());
            if (back[0] == 0 && silverfish.getHealth() < whole) { hit[0] = silverfish.getHealth(); back[0] = h.getTick(); h.setBlock(lava, Blocks.LAVA); }
            if (back[0] != 0) h.assertTrue(silverfish.getHealth() == hit[0], "Struck again with lava by it: health " + silverfish.getHealth() + " after " + hit[0]);
        });
        h.runAfterDelay(120, () -> h.setBlock(lava, Blocks.BEDROCK));
        h.succeedWhen(() -> {
            h.assertTrue(back[0] != 0, "The silverfish with no lava near is not fought");
            h.assertTrue(h.getTick() > back[0] + 60 && companion.getTarget() != silverfish, "Still his target with lava by it");
        });
    }

    /**
     * A silverfish that bit him, away from lava, is his to hit back; lava by it then, he lets it go and is free for the next
     * monster: the game's «hit back whoever hurt me» must not hand it back to him every tick and keep a husk by the player off his
     * hands. The silverfish stands still (no AI) and its bite is set, so it never runs off from the lava.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 900)
    public static void aSilverfishThatBitHimIsLetGoByLavaAndTheNextMonsterIsMet(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        var silverfish = h.spawn(net.minecraft.world.entity.EntityType.SILVERFISH, 54, 1, 62);
        silverfish.setNoAi(true);
        silverfish.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(200);
        silverfish.setHealth(200);
        BlockPos lava = new BlockPos(60, 1, 62);
        for (Direction side : Direction.Plane.HORIZONTAL) h.setBlock(lava.relative(side), Blocks.BEDROCK);
        h.runAfterDelay(5, () -> companion.setLastHurtByMob(silverfish));
        net.minecraft.world.entity.monster.Husk[] husk = {null};
        h.onEachTick(() -> {
            if (husk[0] != null || silverfish.getHealth() == 200) return;
            h.setBlock(lava, Blocks.LAVA);
            husk[0] = h.spawn(net.minecraft.world.entity.EntityType.HUSK, 52, 1, 60);
            husk[0].setNoAi(true);
        });
        h.succeedWhen(() -> {
            h.assertTrue(husk[0] != null, "The silverfish that bit him is not hit back");
            h.assertTrue(husk[0].getHealth() < husk[0].getMaxHealth(), "The husk by the player is not met: his target " + companion.getTarget());
        });
    }

    /** The dragon is dead and the fountain full of portal, level with the ground: to the player on its far rim he goes round it, not through. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "portal")
    public static void heWalksRoundTheOpenFountainToThePlayer(GameTestHelper h) {
        fountain(h);
        CompanionEntity companion = CompanionPortalTests.spawn(h, 10, 16);
        Player owner = CompanionPortalTests.stepInto(h, companion, new BlockPos(19, GROUND + 1, 16));
        h.onEachTick(() -> h.assertTrue(h.getLevel().getEntity(companion.getUUID()) == companion, "He went into the portal, last at " + h.relativePos(companion.blockPosition())));
        h.succeedWhen(() -> h.assertTrue(companion.distanceTo(owner) <= 4.5, "Not by the player: " + h.relativePos(companion.blockPosition())));
    }

    /** The player ran in and was last seen deep in the fountain, a wall to his routes: he steps in from the rim on his own side. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "portal")
    public static void heStepsIntoTheFountainAfterThePlayer(GameTestHelper h) {
        fountain(h);
        goesAfter(h, 21, 16, new BlockPos(17, GROUND + 1, 16));
    }

    /** The player stepped in from the far side of the fountain: he goes in from his own, not round to that one. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "portal")
    public static void heStepsIntoTheFountainFromTheOtherSide(GameTestHelper h) {
        fountain(h);
        goesAfter(h, 12, 16, new BlockPos(18, GROUND + 1, 16));
    }

    /**
     * A stronghold's portal room, the game's own: the ring hangs two blocks over the floor, with steps on one side of it only. The player stepped in
     * off a frame at the back, Oleg stands on the floor right behind it: he goes round to the steps and in from them.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "portal")
    public static void intoAStrongholdsPortalHeGoesUpItsSteps(GameTestHelper h) {
        portalRoom(h);
        goesAfter(h, ROOM_X + 5, ROOM_Z + 13, new BlockPos(ROOM_X + 5, GROUND + 4, ROOM_Z + 11));
    }

    /** The player is taken by the portal from his last cell; Oleg, standing at x, z, comes to the End after him. */
    private static void goesAfter(GameTestHelper h, int x, int z, BlockPos last) {
        CompanionEntity companion = CompanionPortalTests.spawn(h, x, z);
        UUID id = companion.getUUID();
        var end = h.getLevel().getServer().getLevel(Level.END);
        CompanionPortalTests.leaveFor(h, CompanionPortalTests.stepInto(h, companion, last), end, 100, 50, 0);
        h.succeedWhen(() -> h.assertTrue(end.getEntity(id) instanceof CompanionEntity, "Still at " + h.relativePos(companion.blockPosition())));
    }

    /** Out of the End the player wakes at his bed and Oleg comes out at the world's spawn point: with the two far apart he says so. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, batch = "portal")
    public static void outOfTheEndHeTellsThatHeComesOutElsewhere(GameTestHelper h) { outOfTheEnd(h, true); }

    @GameTest(template = "tall_tree", timeoutTicks = 1200, batch = "portal")
    public static void outOfTheEndToABedByTheSpawnPointHeSaysNoMore(GameTestHelper h) { outOfTheEnd(h, false); }

    private static void outOfTheEnd(GameTestHelper h, boolean farBed) {
        var server = h.getLevel().getServer();
        var end = server.getLevel(Level.END);
        BlockPos portal = h.absolutePos(new BlockPos(16, 0, 16)).atY(200);
        // Made here and kept: a test server's ticks outrun a fresh chunk, and he would stand in it unticked (CompanionPortalTests.prepareLanding).
        var chunk = new net.minecraft.world.level.ChunkPos(portal);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) end.getChunk(chunk.x + x, chunk.z + z);
        end.getChunkSource().addRegionTicket(net.minecraft.server.level.TicketType.PORTAL, chunk, 3, portal);
        for (BlockPos pos : BlockPos.betweenClosed(portal.offset(-7, -1, -7), portal.offset(7, -1, 7))) end.setBlockAndUpdate(pos, Blocks.BEDROCK.defaultBlockState());
        end.setBlockAndUpdate(portal, Blocks.END_PORTAL.defaultBlockState());
        CompanionEntity companion = CompanionPortalTests.spawn(h, 6, 16);
        UUID id = companion.getUUID();
        var owner = server.getPlayerList().getPlayer(companion.getOwnerId());
        owner.setRespawnPosition(Level.OVERWORLD, farBed ? h.absolutePos(new BlockPos(20, GROUND + 1, 20)) : server.overworld().getSharedSpawnPos(), 0, true, false);
        owner.teleportTo(end, portal.getX() + 5.5, portal.getY(), portal.getZ() + .5, 0, 0);
        companion.teleportTo(end, portal.getX() + 6.5, portal.getY(), portal.getZ() + .5, Set.of(), 0, 0);
        long[] leftAt = {0};
        h.onEachTick(() -> {
            if (leftAt[0] == 0 && end.getEntity(id) instanceof CompanionEntity there && there.tickCount > 5) {
                leftAt[0] = h.getTick();
                owner.teleportTo(portal.getX() + 1.5, portal.getY(), portal.getZ() + .5);
            }
            if (leftAt[0] > 0 && h.getTick() == leftAt[0] + 3) owner.teleportTo(h.getLevel(), h.absolutePos(BlockPos.ZERO).getX(), 100, h.absolutePos(BlockPos.ZERO).getZ(), 0, 0);
        });
        h.succeedWhen(() -> {
            var heard = new ArrayList<String>();
            for (Object packet : ((io.netty.channel.embedded.EmbeddedChannel) owner.connection.getConnection().channel()).outboundMessages())
                if (packet instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat) heard.add(chat.content().getString());
            var line = heard.stream().filter(one -> one.contains("Иду за тобой через портал.")).findFirst();
            h.assertTrue(line.isPresent(), "He did not set off, the player left at tick " + leftAt[0]);
            h.assertTrue(line.get().contains("на точке появления мира") == farBed && line.get().contains("/companion summon") == farBed, "Said " + line.get());
            if (end.getEntity(id) instanceof CompanionEntity there) there.discard();
        });
    }

    /** The End's exit as the dead dragon leaves it, round x 16, z 16: the game's own, its portal level with the ground. Walls round the arena. */
    private static void fountain(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 8; y++)
            h.setBlock(new BlockPos(x, y, z), y <= GROUND || x == 0 || x == 31 || z == 0 || z == 31 ? Blocks.BEDROCK : Blocks.AIR);
        new net.minecraft.world.level.levelgen.feature.EndPodiumFeature(true).place(net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration.NONE,
                h.getLevel(), h.getLevel().getChunkSource().getGenerator(), h.getLevel().getRandom(), h.absolutePos(new BlockPos(16, GROUND, 16)));
        h.assertBlockPresent(Blocks.END_PORTAL, new BlockPos(18, GROUND, 16));
    }

    /** The portal of the room open: an eye in every frame, the spawner broken. */
    private static void portalRoom(GameTestHelper h) {
        BlockPos corner = h.absolutePos(new BlockPos(ROOM_X, GROUND, ROOM_Z));
        var box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(corner, corner.offset(10, 7, 15));
        new net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces.PortalRoom(0, box, Direction.SOUTH).postProcess(h.getLevel(), h.getLevel().structureManager(),
                h.getLevel().getChunkSource().getGenerator(), h.getLevel().getRandom(), box, new net.minecraft.world.level.ChunkPos(corner), corner);
        h.setBlock(new BlockPos(ROOM_X + 5, GROUND + 3, ROOM_Z + 6), Blocks.AIR);
        for (int x = 3; x <= 7; x++) for (int z = 8; z <= 12; z++) {
            BlockPos pos = new BlockPos(ROOM_X + x, GROUND + 3, ROOM_Z + z);
            if (h.getBlockState(pos).is(Blocks.END_PORTAL_FRAME)) h.setBlock(pos, h.getBlockState(pos).setValue(EndPortalFrameBlock.HAS_EYE, true));
            else if (x > 3 && x < 7 && z > 8 && z < 12) h.setBlock(pos, Blocks.END_PORTAL);
        }
        h.assertBlockPresent(Blocks.END_PORTAL_FRAME, new BlockPos(ROOM_X + 5, GROUND + 3, ROOM_Z + 12));
    }

    /**
     * The twelve frames at this height, turned inward as a player sets them, none with an eye. Over lava they are a stronghold's:
     * a ring of stone with a pool in it on the floor, the frames two blocks over it. On the ground the floor under the ring is whole.
     */
    private static List<BlockPos> ring(GameTestHelper h, int y, boolean lava) {
        List<BlockPos> frames = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            frames.add(frame(h, X + i, y, Z, Direction.SOUTH)); frames.add(frame(h, X + i, y, Z + 4, Direction.NORTH));
            frames.add(frame(h, X, y, Z + i, Direction.EAST)); frames.add(frame(h, X + 4, y, Z + i, Direction.WEST));
        }
        if (lava) for (int x = 0; x <= 4; x++) for (int z = 0; z <= 4; z++)
            h.setBlock(new BlockPos(X + x, 1, Z + z), x == 0 || x == 4 || z == 0 || z == 4 ? Blocks.STONE_BRICKS : Blocks.LAVA);
        return frames;
    }

    /** A silverfish spawner where a stronghold has it: in the middle before the ring's north side, two blocks off, at the frames' height, on stone. */
    private static BlockPos spawner(GameTestHelper h, int y) {
        BlockPos spawner = new BlockPos(X + 2, y, Z - 2);
        for (int below = 1; below < y; below++) h.setBlock(spawner.atY(below), Blocks.STONE_BRICKS);
        h.setBlock(spawner, Blocks.SPAWNER);
        if (h.getBlockEntity(spawner) instanceof net.minecraft.world.level.block.entity.SpawnerBlockEntity block)
            block.setEntityId(net.minecraft.world.entity.EntityType.SILVERFISH, h.getLevel().random);
        return spawner;
    }

    /** The player farther than 16 blocks from the spawner: it lets no silverfish out, the experience is not picked up. */
    private static void away(GameTestHelper h, CompanionEntity companion) {
        BlockPos corner = h.absolutePos(new BlockPos(45, 1, 45));
        owner(h, companion).teleportTo(corner.getX() + .5, corner.getY(), corner.getZ() + .5);
    }

    private static int experience(GameTestHelper h) {
        return h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, new net.minecraft.world.phys.AABB(h.absolutePos(new BlockPos(44, 0, 44))).inflate(40))
                .stream().mapToInt(net.minecraft.world.entity.ExperienceOrb::getValue).sum();
    }

    private static BlockPos frame(GameTestHelper h, int x, int y, int z, Direction facing) {
        BlockPos pos = new BlockPos(x, y, z);
        h.setBlock(pos, Blocks.END_PORTAL_FRAME.defaultBlockState().setValue(EndPortalFrameBlock.FACING, facing));
        return pos;
    }

    private static int eyes(GameTestHelper h, List<BlockPos> frames) {
        return (int) frames.stream().filter(frame -> h.getBlockState(frame).is(Blocks.END_PORTAL_FRAME) && h.getBlockState(frame).getValue(EndPortalFrameBlock.HAS_EYE)).count();
    }

    private static int portal(GameTestHelper h, int y) {
        int result = 0;
        for (int x = 1; x <= 3; x++) for (int z = 1; z <= 3; z++) if (h.getBlockState(new BlockPos(X + x, y, Z + z)).is(Blocks.END_PORTAL)) result++;
        return result;
    }

    /** Not over the five by five of the ring, at any height. */
    private static boolean outside(GameTestHelper h, CompanionEntity companion) {
        BlockPos at = companion.blockPosition().subtract(h.absolutePos(BlockPos.ZERO));
        return at.getX() < X || at.getX() > X + 4 || at.getZ() < Z || at.getZ() > Z + 4;
    }

    private static CompanionEntity setup(GameTestHelper h) {
        for (int x = 44; x < 84; x++) for (int z = 44; z < 84; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 56, 1, 64);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setSearchRadius(16);
        return companion;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity companion) {
        return h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
    }

    private static void done(GameTestHelper h, CompanionEntity companion) {
        h.assertTrue(!companion.isGatheringTask() && !companion.isWorking(), "Work still active: " + companion.getLastTaskResult());
    }

    private static int count(CompanionEntity companion) {
        int result = 0;
        boolean inBag = false;
        ItemStack held = companion.getMainHandItem();
        for (int slot = 0; slot < companion.getContainerSize(); slot++) {
            if (companion.getItem(slot).is(Items.ENDER_EYE)) result += companion.getItem(slot).getCount();
            inBag |= companion.getItem(slot) == held;
        }
        // The stack he holds may have left the bag for his hand.
        return result + (!inBag && held.is(Items.ENDER_EYE) ? held.getCount() : 0);
    }
}
