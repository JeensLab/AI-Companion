package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionDeathSpots;
import dev.aicompanion.entity.CompanionDeathTrip;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionPickUp;
import dev.aicompanion.entity.CompanionTaskBoard;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static dev.aicompanion.gametest.DeathTestKit.place;
import static dev.aicompanion.gametest.DeathTestKit.put;
import static dev.aicompanion.gametest.DeathTestKit.setOut;
import static dev.aicompanion.gametest.DeathTestKit.settle;
import static dev.aicompanion.gametest.DeathTestKit.spawn;
import static dev.aicompanion.gametest.DeathTestKit.stack;
import static dev.aicompanion.gametest.DeathTestKit.walk;
import static dev.aicompanion.gametest.DeathTestKit.yard;

/** The walk to his things: verdicts, orders, posts and the several deaths on the way. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDeathTripTests {
    /** The walk fetches the stack, says so honestly and forgets the place. */
    @GameTest(template = "empty")
    public static void theWalkTakesTheStackAndForgetsThePlace(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(4, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        UUID spotId = place(h, c, place, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out");
        h.assertTrue(c.deathTrip.lastLine().equals("Иду за вещами №1."), "He did not name the place: " + c.deathTrip.lastLine());
        walk(h, c, 600);
        h.assertTrue(!c.deathTrip.active(), "The walk never ended: " + c.deathTrip.describe());
        h.assertTrue(item.isRemoved() || item.getItem().isEmpty(), "The diamond was not taken: " + item.getItem());
        h.assertTrue(c.deathTrip.verdict(item.getUUID()) != null
                        && c.deathTrip.verdict(item.getUUID()).fate() == CompanionDeathTrip.Fate.TAKEN,
                "The ledger does not say taken: " + c.deathTrip.verdict(item.getUUID()));
        h.assertTrue(c.deathTrip.lastLine().equals("Забрал свои вещи."), "He did not say he had them: " + c.deathTrip.lastLine());
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spotId) == null,
                "The place is still remembered");
        h.succeed();
    }

    /** The ledger has one entry for every stack of the fall, and each says what became of it. */
    @GameTest(template = "empty")
    public static void theLedgerHoldsEveryStackOfTheFall(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition();
        var one = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        var two = stack(h, place.offset(1, 0, 0), new ItemStack(Items.IRON_INGOT, 4));
        var three = stack(h, place.offset(-1, 0, 0), new ItemStack(Items.GOLDEN_APPLE, 3));
        UUID spotId = place(h, c, place, 60, one, two, three);
        h.assertTrue(setOut(h, c), "He did not set out");
        walk(h, c, 600);
        var ledger = c.deathTrip.ledger();
        h.assertTrue(ledger.size() == 3, "The ledger does not hold every stack: " + ledger);
        for (ItemEntity item : List.of(one, two, three))
            h.assertTrue(ledger.containsKey(item.getUUID()) && ledger.get(item.getUUID()).fate() == CompanionDeathTrip.Fate.TAKEN,
                    "A stack is not in the ledger as taken: " + item.getItem() + " " + ledger.get(item.getUUID()));
        h.assertTrue(c.deathTrip.lastLine().equals("Забрал свои вещи."), "He did not claim them: " + c.deathTrip.lastLine());
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spotId) == null, "The place is still remembered");
        h.succeed();
    }

    /** A stack that vanished is gone in the ledger and is not claimed as taken. */
    @GameTest(template = "empty")
    public static void aStackThatVanishedIsGoneNotTaken(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 12);
        BlockPos place = c.blockPosition().offset(8, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        place(h, c, place, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out");
        for (int tick = 0; tick < 4; tick++) c.tick();
        item.discard();
        walk(h, c, 600);
        h.assertTrue(!c.deathTrip.active(), "The walk never ended");
        var verdict = c.deathTrip.verdict(item.getUUID());
        h.assertTrue(verdict != null && verdict.fate() == CompanionDeathTrip.Fate.GONE,
                "A stack that vanished was not called gone: " + verdict);
        h.assertTrue(c.deathTrip.lastLine().equals("Не смог забрать вещи."),
                "He claimed what he never had: " + c.deathTrip.lastLine());
        h.succeed();
    }

    /** A stack merged into a neighbour is gone with the game's own reason, and is not claimed. */
    @GameTest(template = "empty")
    public static void aStackMergedIntoANeighbourIsGoneWithItsReason(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(5, 0, 0);
        var mine = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        var neighbour = stack(h, place, new ItemStack(Items.DIAMOND, 3));
        place(h, c, place, 20, mine);
        h.assertTrue(setOut(h, c), "He did not set out");
        // Vanilla's merge: the neighbour grows and the other entity is removed, the same item within half a block.
        neighbour.setItem(new ItemStack(Items.DIAMOND, 5));
        mine.discard();
        walk(h, c, 600);
        var verdict = c.deathTrip.verdict(mine.getUUID());
        h.assertTrue(verdict != null && verdict.fate() == CompanionDeathTrip.Fate.GONE,
                "A merged stack was not called gone: " + verdict);
        h.assertTrue(verdict.reason().equals("слилось с соседней стопкой"), "The reason is not the merge: " + verdict.reason());
        h.assertTrue(c.deathTrip.lastLine().equals("Не смог забрать вещи."), "He claimed the merged stack: " + c.deathTrip.lastLine());
        h.succeed();
    }

    /**
     * Two part stacks of one item of the same fall merge into one: what the game moved into the neighbour is in the bag
     * with it, so the stack it was taken from is not called lost and the place is forgotten, not kept for another walk.
     */
    @GameTest(template = "empty")
    public static void aStackMergedIntoAnotherOfHisIsCreditedWithIt(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 12);
        // Room for sixteen diamonds only: he takes part of the first stack, and the rest is what merges into the second.
        for (int slot = 1; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.DIRT, 64));
        c.setItem(0, new ItemStack(Items.DIAMOND, 48));
        BlockPos place = c.blockPosition().offset(3, 0, 0);
        var first = stack(h, place, new ItemStack(Items.DIAMOND, 40));
        var second = stack(h, place.offset(2, 0, 0), new ItemStack(Items.DIAMOND, 40));
        UUID spotId = place(h, c, place, 80, first, second);
        h.assertTrue(setOut(h, c), "He did not set out");
        for (int tick = 0; tick < 600 && !first.isRemoved() && first.getItem().getCount() == 40; tick++) c.tick();
        h.assertTrue(first.getItem().getCount() == 24, "He did not take what fitted of the first stack: " + first.getItem());
        // Vanilla's merge: the 24 left go into the second stack, which is full at 64, and the first entity is removed.
        second.setItem(new ItemStack(Items.DIAMOND, 64));
        first.discard();
        walk(h, c, 900);
        h.assertTrue(second.isRemoved() || second.getItem().isEmpty(), "The merged stack was not taken: " + second.getItem());
        var firstVerdict = c.deathTrip.verdict(first.getUUID());
        var secondVerdict = c.deathTrip.verdict(second.getUUID());
        h.assertTrue(firstVerdict != null && firstVerdict.fate() == CompanionDeathTrip.Fate.TAKEN,
                "The stack that merged away was called lost though all of it is in the bag: " + firstVerdict);
        h.assertTrue(secondVerdict != null && secondVerdict.fate() == CompanionDeathTrip.Fate.TAKEN,
                "The stack it merged into is not in the ledger as taken: " + secondVerdict);
        h.assertTrue(c.deathTrip.lastLine().equals("Забрал свои вещи."), "He did not claim them: " + c.deathTrip.lastLine());
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spotId) == null,
                "The place is kept although all of it is in the bag");
        h.succeed();
    }

    /** A stack the player emptied by throwing it back is gone, and the place is forgotten without a chase. */
    @GameTest(template = "empty")
    public static void aStackThrownBackIsNotChased(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(6, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        UUID spotId = place(h, c, place, 20, item);
        Player player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        ItemStack taken = item.getItem().copy();
        item.setItem(ItemStack.EMPTY);
        CompanionDeathSpots.onPlayerPickup(new ItemEntityPickupEvent.Post(player, item, taken));
        item.discard();
        // Thrown back: a new entity, no manifest entry of its own.
        var thrown = player.drop(taken, false);
        h.assertTrue(thrown != null, "The player did not throw the stack back");
        h.assertTrue(!c.deathTrip.begin(), "He set out after a stack the player had already handled");
        h.assertTrue(thrown.isAlive() && !thrown.getItem().isEmpty(), "The thrown-back stack vanished");
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spotId) == null,
                "The place of a thrown-back stack is still remembered");
        h.succeed();
    }

    /** A stack aimed at somebody else is left with a real reason, and the place keeps it for the next walk. */
    @GameTest(template = "empty")
    public static void aStackAimedAtAnotherIsLeftWithAReason(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition();
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        item.setTarget(c.getOwnerId());
        UUID spotId = place(h, c, place, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out");
        walk(h, c, 400);
        h.assertTrue(!c.deathTrip.active(), "The walk never ended");
        h.assertTrue(!item.isRemoved() && !item.getItem().isEmpty(), "The stack aimed at another was taken");
        var verdict = c.deathTrip.verdict(item.getUUID());
        h.assertTrue(verdict != null && verdict.fate() == CompanionDeathTrip.Fate.UNREACHABLE,
                "The stack he could not take was not called unreachable: " + verdict);
        h.assertTrue(verdict.reason().equals("метит в другого"), "The reason is not the real one: " + verdict.reason());
        h.assertTrue(c.deathTrip.lastLine().equals("Не смог забрать вещи."), "He claimed more than he took: " + c.deathTrip.lastLine());
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spotId) != null,
                "A place with something left was forgotten");
        h.succeed();
    }

    /** A full bag of things worth having is not made room in: the stack stays with the reason named. */
    @GameTest(template = "empty")
    public static void aBagFullOfGoodsLeavesTheStackWithTheReason(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.DIAMOND, 64));
        BlockPos place = c.blockPosition();
        var item = stack(h, place, new ItemStack(Items.IRON_INGOT, 8));
        UUID spotId = place(h, c, place, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out");
        walk(h, c, 400);
        var verdict = c.deathTrip.verdict(item.getUUID());
        h.assertTrue(verdict != null && verdict.fate() == CompanionDeathTrip.Fate.UNREACHABLE,
                "A stack that did not fit was not called unreachable: " + verdict);
        h.assertTrue(verdict.reason().equals("сумка полна"), "The reason is not the bag: " + verdict.reason());
        h.assertTrue(item.isAlive() && !item.getItem().isEmpty(), "The stack that did not fit was taken anyway");
        h.assertTrue(c.deathTrip.lastLine().equals("Не смог забрать вещи."), "He claimed what did not fit: " + c.deathTrip.lastLine());
        var spot = CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spotId);
        h.assertTrue(spot != null, "The place with a stack left is forgotten");
        h.assertTrue(spot.attempts() == 0, "A walk that ended for a full bag spent a try: " + spot.attempts());
        h.succeed();
    }

    /** A full bag is made room in only for a stack in reach, and the junk let go is marked as junk. */
    @GameTest(template = "empty")
    public static void aFullBagMakesRoomForAStackInReach(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.DIRT, 64));
        BlockPos place = c.blockPosition();
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        place(h, c, place, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out with a full bag");
        walk(h, c, 300);
        int diamonds = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.DIAMOND)) diamonds += c.getItem(slot).getCount();
        h.assertTrue(diamonds == 2, "No room was made in a bag of dirt: " + diamonds);
        h.assertTrue(item.isRemoved() || item.getItem().isEmpty(), "The diamond was not taken from under his feet");
        boolean junkMarked = false;
        for (var entity : h.getLevel().getAllEntities()) {
            if (!(entity instanceof ItemEntity dropped)) continue;
            if (dropped.getItem().is(Items.DIRT) && dropped.getPersistentData().getBoolean("aicompanion:junk")) junkMarked = true;
        }
        h.assertTrue(junkMarked, "The junk he let go was not marked as junk");
        h.succeed();
    }

    /** Nothing is let go for a stack that is still far off: the bag is made room in only in reach. */
    @GameTest(template = "empty")
    public static void aFullBagKeepsItsLoadWhileTheStackIsFar(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 12);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.DIRT, 64));
        BlockPos place = c.blockPosition().offset(8, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        place(h, c, place, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out");
        for (int tick = 0; tick < 4; tick++) c.tick();
        int dirt = 0;
        for (var entity : h.getLevel().getEntitiesOfClass(ItemEntity.class, c.getBoundingBox().inflate(8)))
            if (entity.getItem().is(Items.DIRT)) dirt += entity.getItem().getCount();
        h.assertTrue(dirt == 0, "Junk was let go before he reached the stack: " + dirt);
        h.succeed();
    }

    /** A diamond in a bag of dirt is never the junk that makes room. */
    @GameTest(template = "empty")
    public static void theDiamondIsNeverTheJunkThatMakesRoom(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.DIRT, 64));
        c.setItem(0, new ItemStack(Items.DIAMOND, 3));
        BlockPos place = c.blockPosition();
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        place(h, c, place, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out");
        walk(h, c, 300);
        int diamonds = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.DIAMOND)) diamonds += c.getItem(slot).getCount();
        h.assertTrue(diamonds == 5, "A diamond was let go to make room: " + diamonds);
        h.succeed();
    }

    /** The report never claims a stack the walk did not take: a partly fetched pile says only that a part was taken. */
    @GameTest(template = "empty")
    public static void aPartlyFetchedPileSaysWhatStayed(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition();
        var taken = stack(h, place, new ItemStack(Items.DIAMOND, 4));
        var left = stack(h, place.offset(1, 0, 0), new ItemStack(Items.DIAMOND, 4));
        left.setTarget(c.getOwnerId());
        place(h, c, place, 40, taken, left);
        h.assertTrue(setOut(h, c), "He did not set out");
        walk(h, c, 400);
        h.assertTrue(taken.isRemoved() || taken.getItem().isEmpty(), "The reachable stack was not taken");
        h.assertTrue(!left.isRemoved() && !left.getItem().isEmpty(), "The stack aimed at another was taken");
        h.assertTrue(c.deathTrip.lastLine().equals("Забрал часть вещей."), "He did not say part of it stayed: " + c.deathTrip.lastLine());
        h.succeed();
    }

    /** One stack taken and another lost: he says only that he took a part, never that everything was taken. */
    @GameTest(template = "empty")
    public static void aTakenAndALostStackSaysOnlyAPart(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 12);
        BlockPos place = c.blockPosition().offset(8, 0, 0);
        var taken = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        var lost = stack(h, place.offset(3, 0, 0), new ItemStack(Items.IRON_INGOT, 4));
        place(h, c, place, 30, taken, lost);
        h.assertTrue(setOut(h, c), "He did not set out");
        for (int tick = 0; tick < 4; tick++) c.tick();
        lost.discard();
        walk(h, c, 600);
        h.assertTrue(taken.isRemoved() || taken.getItem().isEmpty(), "The diamond was not taken");
        h.assertTrue(c.deathTrip.lastLine().equals("Забрал часть вещей."),
                "He did not say only a part was taken: " + c.deathTrip.lastLine());
        h.succeed();
    }

    /** Two falls close by: the dearer first, then the other, and one walk takes both. */
    @GameTest(template = "empty")
    public static void theDearerFallGoesFirstAndTheOtherAfter(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 10);
        BlockPos dear = c.blockPosition().offset(-3, 0, 0);
        BlockPos cheap = c.blockPosition().offset(3, 0, 0);
        var dearItems = stack(h, dear, new ItemStack(Items.DIAMOND, 6));
        var cheapItems = stack(h, cheap, new ItemStack(Items.IRON_INGOT, 6));
        UUID dearId = place(h, c, dear, 60, dearItems);
        place(h, c, cheap, 18, cheapItems);
        h.assertTrue(setOut(h, c), "He did not set out");
        h.assertTrue(c.deathTrip.spotId().equals(dearId), "He set out for the cheaper place: " + c.deathTrip.describe());
        for (int tick = 0; tick < 1200 && !CompanionDeathSpots.get(h.getLevel().getServer()).all(c.getOwnerId()).isEmpty(); tick++) {
            if (!c.deathTrip.active()) setOut(h, c);
            c.tick();
        }
        h.assertTrue(dearItems.isRemoved() || dearItems.getItem().isEmpty(), "The dearer place was not fetched");
        h.assertTrue(cheapItems.isRemoved() || cheapItems.getItem().isEmpty(), "The cheaper place was left behind");
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).all(c.getOwnerId()).isEmpty(),
                "A place is still remembered after both walks");
        h.succeed();
    }

    /** A place whose stacks are all gone is skipped and the next one is walked to. */
    @GameTest(template = "empty")
    public static void aPlaceWhoseStacksAreGoneIsSkippedForTheNext(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 10);
        BlockPos dear = c.blockPosition().offset(-3, 0, 0);
        BlockPos cheap = c.blockPosition().offset(3, 0, 0);
        var dearItems = stack(h, dear, new ItemStack(Items.DIAMOND, 6));
        var cheapItems = stack(h, cheap, new ItemStack(Items.IRON_INGOT, 6));
        place(h, c, dear, 60, dearItems);
        UUID cheapId = place(h, c, cheap, 18, cheapItems);
        dearItems.discard();
        h.assertTrue(setOut(h, c), "He did not set out for the place that still had something");
        h.assertTrue(c.deathTrip.spotId().equals(cheapId), "He set out for the emptied place: " + c.deathTrip.describe());
        walk(h, c, 600);
        h.assertTrue(cheapItems.isRemoved() || cheapItems.getItem().isEmpty(), "The cheap place was not fetched");
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).all(c.getOwnerId()).isEmpty(), "A place is still remembered");
        h.succeed();
    }

    /** A place in a chunk nobody has loaded is walked to all the same; it is not judged empty before it can be seen. */
    @GameTest(template = "empty")
    public static void anUnloadedPlaceIsWalkedToNotJudgedEmpty(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 16);
        BlockPos far = c.blockPosition().offset(100000, 0, 0);
        var item = stack(h, far, new ItemStack(Items.DIAMOND, 2));
        place(h, c, far, 40, item);
        h.assertTrue(setOut(h, c), "He gave up on a place he could not look at");
        h.assertTrue(c.deathTrip.active(), "The walk did not start");
        h.assertTrue(c.deathTrip.verdict(item.getUUID()) == null
                        || c.deathTrip.verdict(item.getUUID()).fate() == CompanionDeathTrip.Fate.PENDING,
                "An unloaded stack was judged: " + c.deathTrip.verdict(item.getUUID()));
        c.discard(); // the walk is still on: he does not go on with it after his test is over
        h.succeed();
    }

    /** Things in another dimension: he does not go there alone, he tells the player once where they lie and keeps the place. */
    @GameTest(template = "empty")
    public static void thingsInAnotherDimensionAreToldOfAndNotWalkedTo(GameTestHelper h) {
        var lines = java.util.Map.of(Level.NETHER, "Мои вещи остались в Незере, пойдём — заберу.",
                Level.END, "Мои вещи остались в Крае, пойдём — заберу.");
        for (var dimension : List.of(Level.NETHER, Level.END)) {
            CompanionEntity c = spawn(h);
            settle(c);
            yard(h, c, 8);
            // A portal at his side changes nothing: it is the player's to decide.
            h.getLevel().setBlock(c.blockPosition().offset(3, 0, 0), Blocks.NETHER_PORTAL.defaultBlockState(), 2);
            BlockPos far = new BlockPos(6000, 64, 6000);
            var dear = stack(h, c.blockPosition(), new ItemStack(Items.DIAMOND, 4));
            var store = CompanionDeathSpots.get(h.getLevel().getServer());
            UUID spotId = UUID.randomUUID();
            store.died(c.getOwnerId(), spotId, dimension, far, 40, 0, CompanionDeathSpots.manifestOf(List.of(dear)));
            store.died(c.getOwnerId(), UUID.randomUUID(), dimension, far.offset(0, 0, 2), 8, 1, CompanionDeathSpots.manifestOf(List.of(dear)));
            h.assertTrue(!c.deathTrip.begin(), "He set out for another dimension by himself");
            h.assertTrue(c.deathTrip.lastLine().equals(lines.get(dimension)), "He did not say where his things are: " + c.deathTrip.lastLine());
            h.assertTrue(store.all(c.getOwnerId()).stream().map(CompanionDeathSpots.Spot::id).toList().equals(List.of(spotId)),
                    "Only the dear place is to be kept: " + store.all(c.getOwnerId()));
            h.assertTrue(store.byId(c.getOwnerId(), spotId).attempts() == 0, "Telling of the place spent a try of it");
            int said = c.autonomyLineSerial();
            h.assertTrue(!c.deathTrip.begin() && c.autonomyLineSerial() == said, "He tells of the same place again");
            h.getLevel().setBlock(c.blockPosition().offset(3, 0, 0), Blocks.AIR.defaultBlockState(), 2);
            c.discard();
            dear.discard();
        }
        h.succeed();
    }

    /** In game 31.12: fallen into the End's void, his things are gone for good: he says so once and calls nobody to come for them. */
    @GameTest(template = "empty")
    public static void thingsFallenIntoTheVoidAreToldOfAsLost(GameTestHelper h) {
        String line = "Мои вещи упали в пустоту, их не вернуть.";
        for (var dimension : List.of(Level.END, Level.OVERWORLD)) for (boolean asked : new boolean[] {false, true}) {
            CompanionEntity c = spawn(h);
            settle(c);
            yard(h, c, 8);
            var dear = stack(h, c.blockPosition(), new ItemStack(Items.DIAMOND, 4));
            var store = CompanionDeathSpots.get(h.getLevel().getServer());
            store.died(c.getOwnerId(), UUID.randomUUID(), dimension, new BlockPos(6000, -200, 6000), 40, 0, CompanionDeathSpots.manifestOf(List.of(dear)));
            if (asked) {
                var answer = dev.aicompanion.entity.CompanionEvents.executeAction(h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()), "pick_up", dev.aicompanion.entity.CompanionPickUp.OWN_THINGS, 1);
                h.assertTrue(answer.message().contains(line), "Asked for them he does not say they are lost: " + answer.message());
            }
            h.assertTrue(!c.deathTrip.begin() && !c.deathTrip.active(), "He set out for the void");
            h.assertTrue(c.deathTrip.lastLine().equals(line), "He did not say his things are lost: " + c.deathTrip.lastLine());
            h.assertTrue(store.all(c.getOwnerId()).isEmpty(), "The void stays a place to go to");
            int said = c.autonomyLineSerial();
            h.assertTrue(!c.deathTrip.begin() && c.autonomyLineSerial() == said, "He tells of it again");
            c.discard();
            dear.discard();
        }
        h.succeed();
    }

    /** With things here too he goes for those first; the line about the others waits its turn, and a new body does not repeat it. */
    @GameTest(template = "empty")
    public static void theLineAboutAnotherDimensionIsNotLostNorRepeated(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        var dear = stack(h, c.blockPosition(), new ItemStack(Items.DIAMOND, 4));
        var store = CompanionDeathSpots.get(h.getLevel().getServer());
        UUID far = UUID.randomUUID();
        store.died(c.getOwnerId(), far, Level.NETHER, new BlockPos(6000, 64, 6000), 40, 0, CompanionDeathSpots.manifestOf(List.of(dear)));
        BlockPos place = c.blockPosition().offset(6, 0, 0);
        UUID here = place(h, c, place, 20, stack(h, place, new ItemStack(Items.DIAMOND, 2)));
        h.assertTrue(c.deathTrip.begin() && c.deathTrip.lastLine().equals("Иду за вещами №2."), "He did not go for the things here: " + c.deathTrip.lastLine());
        h.assertTrue(!store.told(far), "The line about the Nether was spent under another one");
        store.taken(c.getOwnerId(), here);
        // What he is after a death, a portal or an unload: a new entity of the same owner.
        for (String line : new String[] {"Мои вещи остались в Незере, пойдём — заберу.", ""}) {
            var again = new CompanionEntity(AICompanionMod.COMPANION.get(), h.getLevel());
            again.moveTo(c.getX(), c.getY(), c.getZ(), 0, 0);
            again.setOwnerId(c.getOwnerId());
            h.assertTrue(!again.deathTrip.begin() && again.deathTrip.lastLine().equals(line), "«" + line + "» expected: " + again.deathTrip.lastLine());
        }
        h.succeed();
    }

    /** A line said out of earshot never reaches the player: it waits for him, and is said once. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aPlayerOutOfEarshotIsToldOnHisReturn(GameTestHelper h) { toldOnce(h, 192); }

    /** The counter-case: a player at his side is told at once, and once. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aPlayerAtHisSideIsToldAtOnce(GameTestHelper h) { toldOnce(h, 4); }

    /** In the Nether without the player: the place in the Overworld is kept, and the line is not spent on nobody. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void withoutThePlayerHeSaysNothing(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(4, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 4));
        UUID spotId = place(h, c, place, 40, item);
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos away = new BlockPos(2000, 64, 2000);
        nether.setBlockAndUpdate(away.below(), Blocks.NETHERRACK.defaultBlockState());
        nether.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(away), 1, away);
        var inNether = new CompanionEntity(AICompanionMod.COMPANION.get(), nether);
        inNether.moveTo(away.getX() + .5, away.getY(), away.getZ() + .5, 0, 0);
        inNether.setOwnerId(c.getOwnerId());
        nether.addFreshEntity(inNether);
        h.assertTrue(!inNether.deathTrip.begin() && inNether.deathTrip.lastLine().isEmpty(),
                "He set out or spoke to nobody: " + inNether.deathTrip.lastLine());
        var store = CompanionDeathSpots.get(h.getLevel().getServer());
        h.assertTrue(store.byId(c.getOwnerId(), spotId) != null && !store.told(spotId),
                "An Overworld place was forgotten, or counted as told of, because he stood in the Nether");
        h.assertTrue(setOut(h, c), "In the world of his things he did not go for them");
        h.succeed();
    }

    /** The player can turn the feature off: no walk starts, and one under way ends. */
    @GameTest(template = "empty")
    public static void theFeatureCanBeTurnedOff(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(6, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        place(h, c, place, 20, item);
        c.setDeathRecovery(false);
        h.assertTrue(!c.deathTrip.begin(), "He set out with the feature turned off");
        c.setDeathRecovery(true);
        h.assertTrue(setOut(h, c), "He did not set out with the feature on");
        String before = c.deathTrip.lastLine();
        c.setDeathRecovery(false);
        c.tick();
        h.assertTrue(!c.deathTrip.active(), "The walk went on after the feature was turned off");
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).all(c.getOwnerId()).size() == 1,
                "Turning the feature off forgot the place");
        // The player switched it off himself: the walk ends without a word about it.
        h.assertTrue(c.deathTrip.lastLine().equals(before), "He spoke of the walk he was told to end: " + c.deathTrip.lastLine());
        h.succeed();
    }

    /** The walk is a task the player can see in the task screen, and cancel from it. */
    @GameTest(template = "empty")
    public static void theWalkIsShownAndCanBeCancelled(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(6, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        UUID spotId = place(h, c, place, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out");
        var shown = CompanionTaskBoard.read(owner);
        h.assertTrue(shown != null && !shown.recovery().isBlank(), "The task screen does not show the walk: " + shown);
        h.assertTrue(shown.recovery().contains("вещами"), "The task does not say what it is: " + shown.recovery());
        CompanionTaskBoard.control(owner, shown, "cancel_recovery");
        h.assertTrue(!c.deathTrip.active(), "The walk survived the cancel");
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spotId) == null,
                "The cancelled place is still remembered");
        h.succeed();
    }

    /**
     * The player's order comes first, the walk too: the first «за мной» is obeyed, not refused, the place and its try are kept,
     * and he does not walk off again the moment he is idle (the walk waits a while after the order).
     */
    @GameTest(template = "empty")
    public static void aPlayersOrderComesBeforeTheWalkAndPutsItOff(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        settle(c);
        yard(h, c, 12);
        BlockPos place = c.blockPosition().offset(8, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        place(h, c, place, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out");
        var order = CompanionEvents.executeAction(owner, "follow", "", 1);
        h.assertTrue(order.status() != dev.aicompanion.entity.CompanionActionResult.Status.BLOCKED,
                "The order was refused: " + order.status() + " " + order.message());
        h.assertTrue(!c.deathTrip.active(), "The walk did not give way to the order");
        var kept = CompanionDeathSpots.get(h.getLevel().getServer()).all(c.getOwnerId());
        h.assertTrue(kept.size() == 1, "The place was forgotten when the player gave an order");
        h.assertTrue(kept.get(0).attempts() == 0, "The order cost the place a try: " + kept.get(0).attempts());
        for (int tick = 0; tick < 200; tick++) c.tick();
        h.assertTrue(!c.deathTrip.active(), "He walked off for his things right after the order");
        h.succeed();
    }

    /** «Стой здесь» said between two walks: he stands there till the next order, and only «за мной» lets him go for his things. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void toldToStayHeDoesNotLeaveForHisThings(GameTestHelper h) { keepsHisPost(h, false, 100, player -> order(h, player, "wait", "")); }

    /** The same for «охраняй меня». */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void guardingHeDoesNotLeaveForHisThings(GameTestHelper h) { keepsHisPost(h, false, 100, player -> order(h, player, "protect", "")); }

    /** Ordered to guard on his way there, he guards for as long as he is told to, not for the two minutes any order puts the walk off. */
    @GameTest(template = "empty", timeoutTicks = 3200)
    public static void guardingOutlastsTheWaitAfterAnOrder(GameTestHelper h) { keepsHisPost(h, true, 2600, player -> order(h, player, "protect", "")); }

    /** «Возьми меч» said to him at his post is an order too, but it moves him nowhere: armed, he stands there still. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void armedAtHisPostHeStaysThere(GameTestHelper h) {
        keepsHisPost(h, false, 100, player -> { order(h, player, "wait", ""); order(h, player, "equip_item", "minecraft:iron_sword"); });
    }

    /** Sent to a marked place he waits there for the next order, and his things wait with him. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void sentToAPlaceHeStaysThere(GameTestHelper h) {
        keepsHisPost(h, false, 200, player -> { order(h, player, "remember_place", "дача"); order(h, player, "go_to_place", "дача"); });
    }

    /** «Иди сюда и стой» is a plan of two steps: he takes no walk up between them, and the wait it ends with is a post. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void calledAndToldToStayHeStays(GameTestHelper h) {
        keepsHisPost(h, false, 200, player -> CompanionPlanRunner.run(List.of(new PlannedAction("come", 0, 1), new PlannedAction("wait", 1, 1)),
                new CompanionServerPlanPort(player.getServer(), player.getUUID(), "come-and-stay", () -> false)));
    }

    /** Out of a fight at nine health he does not turn round for his things at once; healed, he goes. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void halfDeadHeGetsHisBreathBackFirst(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        BlockPos place = yard(h, c, 12).offset(10, 0, 0);
        place(h, c, place, 20, stack(h, place, new ItemStack(Items.DIAMOND, 2)));
        var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(h.getLevel());
        zombie.moveTo(c.getX() + 1, c.getY(), c.getZ());
        c.setHealth(9);
        c.hurt(h.getLevel().damageSources().mobAttack(zombie), 1);
        zombie.discard();
        boolean[] healed = {false};
        h.onEachTick(() -> {
            if (healed[0]) return;
            c.setHealth(8);
            h.assertTrue(!c.deathTrip.active(), "At " + c.getHealth() + " health, just hit, he went for his things");
        });
        h.runAfterDelay(200, () -> { healed[0] = true; c.setHealth(c.getMaxHealth()); });
        h.succeedWhen(() -> h.assertTrue(healed[0] && c.deathTrip.lastLine().equals("Забрал свои вещи."), "Healed, he did not fetch his things: " + c.deathTrip.lastLine()));
    }

    /** The typed command reaches him past the plan's way in: it stops the walk under way as well, and the place and its try are kept. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void theTypedStayStopsTheWalkForHisThings(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        settle(c);
        BlockPos place = yard(h, c, 12).offset(10, 0, 0);
        UUID spotId = place(h, c, place, 20, stack(h, place, new ItemStack(Items.DIAMOND, 2)));
        h.assertTrue(setOut(h, c), "He did not set out");
        owner.getServer().getCommands().performPrefixedCommand(owner.createCommandSourceStack(), "companion stay");
        h.runAfterDelay(100, () -> {
            h.assertTrue(!c.deathTrip.active() && c.distanceToSqr(place.getCenter()) > 8 * 8, "Told to stay, he walked on: " + c.deathTrip.lastLine());
            var kept = CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spotId);
            h.assertTrue(kept != null && kept.attempts() == 0, "The place or its try was lost: " + kept);
            h.succeed();
        });
    }

    /** A step of a goal of his is not the player's order: the walk goes on, and only the player's order takes it away. */
    @GameTest(template = "empty")
    public static void aGoalStepDoesNotTakeTheRefusal(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(6, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        place(h, c, place, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out");
        var step = CompanionEvents.executeGoal(owner, "gather_stone", "", 1, "auto", "test-trace", "near_player");
        h.assertTrue(step.status() != dev.aicompanion.entity.CompanionActionResult.Status.BLOCKED,
                "A goal step was refused: " + step.status());
        h.assertTrue(c.deathTrip.active(), "A goal step cancelled the walk");
        var order = CompanionEvents.executeAction(owner, "gather_stone", "", 1);
        h.assertTrue(order.status() != dev.aicompanion.entity.CompanionActionResult.Status.BLOCKED,
                "The player's order was refused after a goal step: " + order.status());
        h.assertTrue(!c.deathTrip.active(), "The player's order did not take the walk away");
        h.succeed();
    }

    /** Naming the home is a word, not an order: the walk goes on. */
    @GameTest(template = "empty")
    public static void namingTheHomeDoesNotRefuse(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        settle(c);
        yard(h, c, 12);
        BlockPos place = c.blockPosition().offset(8, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        place(h, c, place, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out");
        var home = CompanionEvents.executeAction(owner, "set_home", "", 1);
        h.assertTrue(home.status() != dev.aicompanion.entity.CompanionActionResult.Status.BLOCKED,
                "Naming the home was refused: " + home.status());
        h.assertTrue(c.deathTrip.active(), "Naming the home cancelled the walk");
        h.succeed();
    }

    /** A new fall while he walks to an old one is taken up after the walk he is on, not forgotten. */
    @GameTest(template = "empty")
    public static void aNewFallDuringTheWalkIsTakenUpAfterwards(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 10);
        BlockPos first = c.blockPosition().offset(3, 0, 0);
        BlockPos second = c.blockPosition().offset(-3, 0, 0);
        var firstItems = stack(h, first, new ItemStack(Items.DIAMOND, 4));
        place(h, c, first, 40, firstItems);
        h.assertTrue(setOut(h, c), "He did not set out");
        var secondItems = stack(h, second, new ItemStack(Items.IRON_INGOT, 8));
        place(h, c, second, 24, secondItems);
        for (int tick = 0; tick < 1200 && !CompanionDeathSpots.get(h.getLevel().getServer()).all(c.getOwnerId()).isEmpty(); tick++) {
            if (!c.deathTrip.active()) setOut(h, c);
            c.tick();
        }
        h.assertTrue(firstItems.isRemoved() || firstItems.getItem().isEmpty(), "The first place was not fetched");
        h.assertTrue(secondItems.isRemoved() || secondItems.getItem().isEmpty(), "The new fall was forgotten: " + secondItems.getItem());
        h.succeed();
    }

    /** Dying on the way back with things on him: the walk stops and the new place is remembered for later. */
    @GameTest(template = "empty")
    public static void dyingOnTheWalkRemembersTheNewPlace(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(6, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        UUID spotId = place(h, c, place, 20, item);
        c.setItem(0, new ItemStack(Items.DIAMOND, 3));
        h.assertTrue(setOut(h, c), "He did not set out");
        c.tick();
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spotId) != null,
                "The old place was lost before the death");
        c.hurt(h.getLevel().damageSources().generic(), 1000);
        h.assertTrue(!c.deathTrip.active(), "The walk survived his own death");
        var spots = CompanionDeathSpots.get(h.getLevel().getServer()).all(c.getOwnerId());
        h.assertTrue(spots.size() >= 2, "The new fall was not remembered: " + spots.size() + " " + spots);
        h.succeed();
    }

    /** Two falls at one place are both walked, and taking one does not forget the other. */
    @GameTest(template = "empty")
    public static void twoFallsAtOnePlaceAreBothWalked(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(4, 0, 0);
        var first = stack(h, place, new ItemStack(Items.DIAMOND, 4));
        var second = stack(h, place.offset(3, 0, 0), new ItemStack(Items.IRON_INGOT, 6));
        UUID dear = place(h, c, place, 40, first);
        UUID cheap = place(h, c, place, 24, second);
        var store = CompanionDeathSpots.get(h.getLevel().getServer());
        h.assertTrue(store.manifestOf(c.getOwnerId(), dear).size() == 1
                        && store.manifestOf(c.getOwnerId(), dear).get(0).id().equals(first.getUUID()),
                "The first fall's manifest holds the other's stack");
        h.assertTrue(store.manifestOf(c.getOwnerId(), cheap).size() == 1
                        && store.manifestOf(c.getOwnerId(), cheap).get(0).id().equals(second.getUUID()),
                "The second fall's manifest holds the other's stack");
        h.assertTrue(setOut(h, c), "He did not set out");
        for (int tick = 0; tick < 400 && store.byId(c.getOwnerId(), dear) != null; tick++) c.tick();
        h.assertTrue(first.isRemoved() || first.getItem().isEmpty(), "The dearer fall was not fetched");
        h.assertTrue(store.byId(c.getOwnerId(), dear) == null, "The fetched place is still remembered");
        h.assertTrue(store.byId(c.getOwnerId(), cheap) != null, "The other fall at the same place was forgotten");
        // The companion sets out for the second fall by himself: only the places are driven here.
        for (int tick = 0; tick < 800 && store.byId(c.getOwnerId(), cheap) != null; tick++) c.tick();
        h.assertTrue(second.isRemoved() || second.getItem().isEmpty(), "The second fall was not fetched");
        h.assertTrue(store.all(c.getOwnerId()).isEmpty(), "A place is still remembered");
        h.succeed();
    }

    /** Another fall's stack at the same place is not fetched by this walk. */
    @GameTest(template = "empty")
    public static void anotherFallsStackIsNotFetchedByThisWalk(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(4, 0, 0);
        var mine = stack(h, place, new ItemStack(Items.DIAMOND, 4));
        var other = stack(h, place.offset(6, 0, 0), new ItemStack(Items.IRON_INGOT, 6));
        place(h, c, place, 40, mine);
        place(h, c, place, 24, other);
        h.assertTrue(setOut(h, c), "He did not set out");
        // Only this walk: the companion sets out for the next place on his own afterwards, and that is another test.
        for (int tick = 0; tick < 300 && mine.isAlive() && !mine.getItem().isEmpty(); tick++) c.tick();
        h.assertTrue(mine.isRemoved() || mine.getItem().isEmpty(), "His own stack was not fetched");
        h.assertTrue(!other.isRemoved() && !other.getItem().isEmpty(),
                "Another fall's stack was taken by this walk: removed=" + other.isRemoved() + " " + other.getItem()
                        + " at " + other.blockPosition() + ", he at " + c.blockPosition());
        h.succeed();
    }

    /** A stranger's junk far off is not a reason for a trip: only the manifest is walked to. */
    @GameTest(template = "large_search")
    public static void aStrangersJunkFarOffIsNotFetched(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 20);
        BlockPos place = c.blockPosition().offset(4, 0, 0);
        var mine = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        var junk = new ItemEntity(h.getLevel(), c.getX() + 18.5, c.getY() + .2, c.getZ() + .5, new ItemStack(Items.DIRT, 64));
        h.getLevel().addFreshEntity(junk);
        place(h, c, place, 20, mine);
        h.assertTrue(setOut(h, c), "He did not set out");
        int ticks = walk(h, c, 600);
        boolean junkLeft = junk.isAlive() && junk.getItem().getCount() == 64;
        junk.discard(); // nothing of this test's is left lying for the companion of another test to pick up
        h.assertTrue(mine.isRemoved() || mine.getItem().isEmpty(), "His diamond was not fetched");
        h.assertTrue(junkLeft, "He walked to a stranger's junk");
        h.assertTrue(ticks < 200, "The walk to one stack took too long: " + ticks);
        h.succeed();
    }

    /** A walk to a stack with no way to it ends in bounded time, with the reason and the place kept. */
    @GameTest(template = "empty")
    public static void aWalkWithNoWayEndsInBoundedTime(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        BlockPos feet = yard(h, c, 8);
        BlockPos pocket = feet.offset(3, 0, 0);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            if (dx != 0 || dz != 0) DeathTestKit.put(h, pocket.offset(dx, 0, dz), Blocks.STONE);
        DeathTestKit.put(h, pocket.above(2), Blocks.STONE);
        var item = stack(h, pocket, new ItemStack(Items.DIAMOND, 2));
        UUID spotId = place(h, c, pocket, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out");
        int ticks = walk(h, c, 600);
        h.assertTrue(!c.deathTrip.active(), "The walk never ended: " + c.deathTrip.describe());
        h.assertTrue(ticks < 300, "He stood at the pocket too long: " + ticks);
        var verdict = c.deathTrip.verdict(item.getUUID());
        h.assertTrue(verdict != null && verdict.fate() == CompanionDeathTrip.Fate.UNREACHABLE, "The stack was not called unreachable: " + verdict);
        h.assertTrue(verdict.reason().equals("нет пути"), "The reason is not the way: " + verdict.reason());
        h.assertTrue(c.deathTrip.lastLine().startsWith("К своим вещам отсюда не пройду."), "He did not say he could not take them: " + c.deathTrip.lastLine());
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spotId) != null,
                "A place he could not reach is forgotten");
        h.succeed();
    }

    /** From where there is no way he neither spends his tries on the place nor repeats himself every half a minute; from elsewhere, with a way, he goes and says so. */
    @GameTest(template = "empty", timeoutTicks = 5000)
    public static void aPlaceWithNoWayFromHereWaitsForAnotherSpot(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        BlockPos feet = yard(h, c, 12), pocket = feet.offset(3, 0, 0);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            if (dx != 0 || dz != 0) for (int dy = 0; dy < 2; dy++) DeathTestKit.put(h, pocket.offset(dx, dy, dz), Blocks.STONE);
        DeathTestKit.put(h, pocket.above(2), Blocks.STONE);
        UUID spotId = place(h, c, pocket, 20, stack(h, pocket, new ItemStack(Items.DIAMOND, 2)));
        var spots = CompanionDeathSpots.get(h.getLevel().getServer());
        List<String> said = new java.util.ArrayList<>();
        long[] serial = {c.autonomyLineSerial()};
        boolean[] open = {false};
        h.onEachTick(() -> {
            // He may stroll: from farther off it is another spot, and he looks again.
            if (!open[0] && c.blockPosition().distManhattan(feet) > 5) c.teleportTo(feet.getX() + .5, feet.getY(), feet.getZ() + .5);
            if (c.autonomyLineSerial() != serial[0]) { serial[0] = c.autonomyLineSerial(); if (c.autonomyLine().contains("вещ")) said.add(c.autonomyLine()); }
        });
        h.runAfterDelay(2000, () -> {
            var kept = spots.byId(c.getOwnerId(), spotId);
            // A look under way at this very tick has its try given back at its end.
            h.assertTrue(kept != null && kept.attempts() == (c.deathTrip.active() ? 1 : 0), "Tries went on a place with no way: " + kept);
            h.assertTrue(said.equals(List.of("Иду за вещами №1.", "К своим вещам отсюда не пройду. Подведи ближе — заберу.")), "He said: " + said);
            open[0] = true;
            for (int dy = 0; dy < 2; dy++) DeathTestKit.put(h, pocket.offset(1, dy, 0), Blocks.AIR);
            c.teleportTo(feet.getX() + 10.5, feet.getY(), feet.getZ() + .5);
        });
        h.succeedWhen(() -> h.assertTrue(open[0] && said.size() > 2 && said.getLast().equals("Забрал свои вещи."), "He said: " + said + ", open " + open[0] + ", at " + h.relativePos(c.blockPosition()) + ", " + "following " + c.isFollowing() + ", roaming " + c.isRoaming() + ", target " + c.getTarget() + ", drops " + c.hasPendingLoot() + ", working " + c.isWorking() + ", deed " + c.autonomy().running() + ", place " + spots.byId(c.getOwnerId(), spotId) + ", rider " + c.isPassenger()));
    }

    /** «Забери свои вещи» (the model: pick up the diamonds) with nothing at his feet: he goes to where he fell, though the order before it had put that walk off; for what did not fall there the answer stays the honest one. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void askedForHisThingsHeGoesToWhereHeFell(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        c.setPickUpNearby(true, 4);
        BlockPos place = yard(h, c, 12).offset(10, 0, 0);
        place(h, c, place, 20, stack(h, place, new ItemStack(Items.DIAMOND, 2)));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        h.assertTrue(setOut(h, c), "He did not set out");
        order(h, owner, "follow", "");
        h.assertTrue(!c.deathTrip.active(), "The order did not stop the walk");
        var none = CompanionEvents.executeAction(owner, "pick_up", "minecraft:emerald", 64);
        h.assertTrue(!none.success() && none.message().startsWith("Рядом нет") && !c.deathTrip.active(), "For an emerald: " + none.message());
        var sent = CompanionEvents.executeAction(owner, "pick_up", "minecraft:diamond", 64);
        h.assertTrue(c.deathTrip.active() && sent.message().contains("Иду за вещами №1"), "For the diamonds: " + sent.message());
        var again = CompanionEvents.executeAction(owner, "pick_up", CompanionPickUp.OWN_THINGS, 64);
        h.assertTrue(c.deathTrip.active() && again.message().equals("Уже иду за ними."), "Asked on the way: " + again.message());
        h.succeedWhen(() -> h.assertTrue(c.deathTrip.lastLine().equals("Забрал свои вещи."), "He did not fetch them: " + c.deathTrip.lastLine()));
    }

    /** The very phrase is understood without the model; what lies at his feet is not his things while some lie where he fell, and with none there it is taken. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void hisOwnThingsAreThoseWhereHeFell(GameTestHelper h) {
        String order = "companion work pick_up 64 " + CompanionPickUp.OWN_THINGS;
        for (String phrase : new String[] {"Олег, забери свои вещи", "забери все свои вещи обратно", "Олег, подбери своё!", "иди забери свой шмот", "сходи за своими вещами",
                "ну вернись за своим лутом, пожалуйста", "сходи подбери свое барахло"})
            h.assertTrue(order.equals(dev.aicompanion.client.CompanionLocalCommands.route(phrase, "Олег")), phrase + " → " + dev.aicompanion.client.CompanionLocalCommands.route(phrase, "Олег"));
        for (String phrase : new String[] {"не забирай свои вещи", "забери мои вещи", "забери свои вещи из сундука", "забрал свои вещи?", "забери свои вещи?", "забери 2 свои вещи",
                "забери свои вещи и сложи в сундук", "сходи за моими вещами", "отдай свои вещи", "забери вещи у него", "забери свои слова обратно"})
            h.assertTrue(!order.equals(dev.aicompanion.client.CompanionLocalCommands.route(phrase, "Олег")), phrase + " is no order for his own things");
        CompanionEntity c = spawn(h);
        settle(c);
        c.setPickUpNearby(true, 4);
        BlockPos place = yard(h, c, 12).offset(10, 0, 0);
        place(h, c, place, 20, stack(h, place, new ItemStack(Items.DIAMOND, 2)));
        var near = stack(h, c.blockPosition().offset(3, 0, 0), new ItemStack(Items.EMERALD));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var sent = CompanionEvents.executeAction(owner, "pick_up", CompanionPickUp.OWN_THINGS, 64);
        h.assertTrue(c.deathTrip.active(), "With his things where he fell: " + sent.message());
        order(h, owner, "follow", "");
        var fallen = CompanionDeathSpots.get(h.getLevel().getServer());
        for (var spot : fallen.ranked(c.getOwnerId())) fallen.taken(c.getOwnerId(), spot.id());
        var taken = CompanionEvents.executeAction(owner, "pick_up", CompanionPickUp.OWN_THINGS, 64);
        h.assertTrue(taken.success() && !c.deathTrip.active(), "With none left there: " + taken.message());
        h.succeedWhen(() -> h.assertTrue(near.isRemoved(), "He did not take what lies beside him: " + c.deathTrip.lastLine()));
    }

    /** A stack of another fall taken on the way is not a claim of this walk. */
    @GameTest(template = "empty")
    public static void aStackOfAnotherFallTakenOnTheWayIsNoClaim(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 12);
        BlockPos walked = c.blockPosition().offset(8, 0, 0);
        var target = stack(h, walked, new ItemStack(Items.DIAMOND, 2));
        place(h, c, walked, 20, target);
        BlockPos onTheWay = c.blockPosition().offset(2, 0, 0);
        var other = stack(h, onTheWay, new ItemStack(Items.IRON_INGOT, 4));
        place(h, c, onTheWay, 12, other);
        h.assertTrue(setOut(h, c), "He did not set out");
        walk(h, c, 600);
        h.assertTrue(other.isRemoved() || other.getItem().isEmpty(), "The stack on the way was not picked up");
        h.assertTrue(c.deathTrip.verdict(other.getUUID()) == null, "Another fall's stack is in this walk's ledger");
        h.succeed();
    }

    /** One ingot out of a dear pile is still his: he fetches it. */
    @GameTest(template = "empty")
    public static void oneLeftIngotIsFetched(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(4, 0, 0);
        var ingot = stack(h, place, new ItemStack(Items.IRON_INGOT, 1));
        place(h, c, place, 40, ingot);
        h.assertTrue(setOut(h, c), "He did not set out for the ingot");
        walk(h, c, 400);
        h.assertTrue(ingot.isRemoved() || ingot.getItem().isEmpty(), "The ingot was left lying");
        h.succeed();
    }

    /** A monster on him does not stop the walk: he grabs his things and never swings at it. */
    @GameTest(template = "empty")
    public static void aMonsterOnHimIsNotFought(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        // Six blocks to walk, the monster beside the way: a stack in his own cell is in the bag before a blow could start.
        BlockPos place = c.blockPosition().offset(6, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        var foe = new Zombie(h.getLevel());
        foe.moveTo(c.getX() + 3, c.getY(), c.getZ() + 1.5);
        h.getLevel().addFreshEntity(foe);
        place(h, c, place, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out");
        c.setTarget(foe);
        // The foe is not ticked: its own hits and knockback would only add noise.
        for (int tick = 0; tick < 200 && c.deathTrip.active(); tick++) {
            c.tick();
            h.assertTrue(!c.swinging, "He stopped to swing at the monster");
        }
        h.assertTrue(item.isRemoved() || item.getItem().isEmpty(), "The pile was not taken with a monster on him");
        foe.discard();
        h.succeed();
    }

    /** A foreign drop beside him does not make him claim his own: only his stacks count. */
    @GameTest(template = "empty")
    public static void aForeignDropIsNotHis(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition();
        var mine = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        mine.setPickUpDelay(32767);
        var foreign = stack(h, place, new ItemStack(Items.IRON_INGOT, 8));
        place(h, c, place, 20, mine);
        h.assertTrue(setOut(h, c), "He did not set out");
        walk(h, c, 400);
        h.assertTrue(c.deathTrip.lastLine().equals("Не смог забрать вещи."),
                "A foreign drop made him claim his own: " + c.deathTrip.lastLine());
        h.assertTrue(c.deathTrip.verdict(foreign.getUUID()) == null, "A foreign drop is in the walk's ledger");
        h.succeed();
    }

    /** A manifest with only one stack still lying there is walked for that one, and the claim is exact. */
    @GameTest(template = "empty")
    public static void aManifestWithOneLiveStackIsWalkedForIt(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(4, 0, 0);
        var kept = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        var goneOne = stack(h, place.offset(1, 0, 0), new ItemStack(Items.IRON_INGOT, 4));
        var goneTwo = stack(h, place.offset(2, 0, 0), new ItemStack(Items.GOLDEN_APPLE, 3));
        place(h, c, place, 40, kept, goneOne, goneTwo);
        goneOne.discard();
        goneTwo.discard();
        h.assertTrue(setOut(h, c), "He did not set out for the stack still lying there");
        walk(h, c, 600);
        h.assertTrue(kept.isRemoved() || kept.getItem().isEmpty(), "The live stack was not taken");
        h.assertTrue(c.deathTrip.lastLine().equals("Забрал свои вещи."), "He did not claim what he took: " + c.deathTrip.lastLine());
        h.succeed();
    }

    /** Two stacks that stayed are not named: the notice is bare, and the ledger keeps the details. */
    @GameTest(template = "empty")
    public static void theNoticeNamesNoStackThatStayed(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition();
        var one = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        var two = stack(h, place.offset(1, 0, 0), new ItemStack(Items.IRON_INGOT, 4));
        one.setTarget(c.getOwnerId());
        two.setTarget(c.getOwnerId());
        place(h, c, place, 40, one, two);
        h.assertTrue(setOut(h, c), "He did not set out");
        walk(h, c, 400);
        h.assertTrue(c.deathTrip.lastLine().equals("Не смог забрать вещи."), "The notice names what stayed: " + c.deathTrip.lastLine());
        h.assertTrue(c.deathTrip.verdict(one.getUUID()).fate() == CompanionDeathTrip.Fate.UNREACHABLE
                        && c.deathTrip.verdict(two.getUUID()).fate() == CompanionDeathTrip.Fate.UNREACHABLE,
                "The ledger lost what stayed: " + c.deathTrip.ledger());
        h.succeed();
    }

    /** Junk that fell with the rest is part of the manifest and is fetched: the mark is the truth, not the price. */
    @GameTest(template = "empty")
    public static void junkInTheManifestIsFetchedWithTheRest(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition();
        var diamonds = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        var dirt = stack(h, place.offset(1, 0, 0), new ItemStack(Items.DIRT, 12));
        place(h, c, place, 40, diamonds, dirt);
        h.assertTrue(setOut(h, c), "He did not set out");
        walk(h, c, 400);
        h.assertTrue(diamonds.isRemoved() || diamonds.getItem().isEmpty(), "The diamonds were not taken");
        h.assertTrue(dirt.isRemoved() || dirt.getItem().isEmpty(), "The junk of the same fall was left");
        h.succeed();
    }

    /** Junk he let go to make room stays on the ground: taken back, it would fill the slot it was dropped for. */
    @GameTest(template = "empty")
    public static void junkHeLetGoIsNotPickedUpAgain(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 4);
        var junk = stack(h, c.blockPosition(), new ItemStack(Items.DIRT, 64));
        junk.getPersistentData().putBoolean("aicompanion:junk", true);
        for (int tick = 0; tick < 20; tick++) c.tick();
        h.assertTrue(junk.isAlive() && junk.getItem().getCount() == 64, "The junk he let go was taken up again: " + junk.getItem());
        int dirt = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.DIRT)) dirt += c.getItem(slot).getCount();
        h.assertTrue(dirt == 0, "The junk went back into the bag: " + dirt);
        h.succeed();
    }

    private static void toldOnce(GameTestHelper h, int away) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        c.setNoAi(true); // he does not follow the player off; told to stay, he would not speak of his things at all
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        Vec3 home = c.position().add(-4, 0, 0);
        owner.teleportTo(home.x + 4 - away, home.y, home.z);
        var dear = stack(h, c.blockPosition(), new ItemStack(Items.DIAMOND, 4));
        var store = CompanionDeathSpots.get(h.getLevel().getServer());
        UUID far = UUID.randomUUID();
        store.died(c.getOwnerId(), far, Level.NETHER, new BlockPos(6000, 64, 6000), 40, 0, CompanionDeathSpots.manifestOf(List.of(dear)));
        String line = "Мои вещи остались в Незере, пойдём — заберу.";
        int[] heard = {0, 0}; // in earshot, out of it
        int[] serial = {c.autonomyLineSerial()};
        Runnable listen = () -> {
            if (c.autonomyLineSerial() == serial[0]) return;
            serial[0] = c.autonomyLineSerial();
            if (c.autonomyLine().equals(line)) heard[c.distanceTo(owner) <= 32 ? 0 : 1]++;
        };
        h.onEachTick(() -> { c.deathTrip.begin(); listen.run(); });
        h.startSequence()
                .thenExecuteAfter(225, () -> {
                    owner.teleportTo(home.x, home.y, home.z);
                })
                .thenExecuteAfter(50, () -> {
                    h.assertTrue(heard[0] == 1 && heard[1] == 0, "Lines in earshot " + heard[0] + ", out of it " + heard[1]);
                    h.assertTrue(store.told(far), "The place is not marked as told of");
                    store.taken(c.getOwnerId(), far);
                    h.assertTrue(!store.told(far), "The mark outlived the place");
                    c.discard();
                    dear.discard();
                })
                .thenSucceed();
    }

    private static void order(GameTestHelper h, ServerPlayer player, String action, String item) {
        var result = CompanionEvents.executeAction(player, action, item, 1);
        h.assertTrue(result.success(), "The order was refused: " + action + ", " + result.message());
    }

    private static void keepsHisPost(GameTestHelper h, boolean onTheWay, int ticks, Consumer<ServerPlayer> orders) {
        CompanionEntity c = spawn(h);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        settle(c);
        BlockPos place = yard(h, c, 12).offset(10, 0, 0);
        owner.teleportTo(c.getX() - 4, c.getY(), c.getZ() - 4); // on the ground, where he can be come to
        place(h, c, place, 20, stack(h, place, new ItemStack(Items.DIAMOND, 2)));
        c.setItem(0, new ItemStack(Items.IRON_SWORD));
        if (onTheWay) h.assertTrue(setOut(h, c), "He did not set out");
        orders.accept(owner);
        boolean[] released = {false};
        // The game's own ticks: he looks for a walk once a second of his own clock, and the wait after an order goes by the game's.
        h.onEachTick(() -> h.assertTrue(released[0] || !c.deathTrip.active(), "He left his post for his things: " + c.deathTrip.lastLine()));
        h.runAfterDelay(ticks, () -> {
            h.assertTrue(!c.isFollowing() && !c.isWorking(), "He is not at his post");
            released[0] = CompanionEvents.executeAction(owner, "follow", "", 1).success();
        });
        h.succeedWhen(() -> h.assertTrue(released[0] && c.deathTrip.lastLine().equals("Забрал свои вещи."),
                "Let go, he did not fetch his things: " + c.deathTrip.lastLine()));
    }
}
