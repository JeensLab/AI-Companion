package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionBelongings;
import dev.aicompanion.entity.CompanionDeathSpots;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

import static dev.aicompanion.gametest.DeathTestKit.place;
import static dev.aicompanion.gametest.DeathTestKit.put;
import static dev.aicompanion.gametest.DeathTestKit.setOut;
import static dev.aicompanion.gametest.DeathTestKit.settle;
import static dev.aicompanion.gametest.DeathTestKit.spawn;
import static dev.aicompanion.gametest.DeathTestKit.stack;
import static dev.aicompanion.gametest.DeathTestKit.walk;
import static dev.aicompanion.gametest.DeathTestKit.yard;

/** The places of his falls: the manifest of what fell, the saved places, tries and the walk budget. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDeathSpotsTests {
    /** Every stack that fell is recorded with its entity, its exact point and its count. */
    @GameTest(template = "empty")
    public static void theFallRecordsEveryStackWithItsPoint(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIAMOND, 3));
        c.setItem(1, new ItemStack(Items.IRON_INGOT, 7));
        c.setItem(2, new ItemStack(Items.GOLDEN_APPLE, 2));
        BlockPos where = c.blockPosition();
        UUID owner = c.getOwnerId();
        c.hurt(h.getLevel().damageSources().generic(), 1000);
        var spots = CompanionDeathSpots.get(h.getLevel().getServer()).all(owner);
        h.assertTrue(spots.size() == 1, "The fall was not remembered: " + spots.size());
        h.assertTrue(spots.get(0).pos().equals(where), "Remembered the wrong place: " + spots.get(0).pos());
        h.assertTrue(spots.get(0).worth() >= CompanionBelongings.WORTH_GOING, "Remembered it as worthless");
        var manifest = spots.get(0).manifest();
        h.assertTrue(manifest.size() == 3, "The manifest does not hold every stack: " + manifest.size());
        int diamonds = 0, ingots = 0, apples = 0;
        for (var entry : manifest) {
            h.assertTrue(entry.id() != null && entry.count() > 0, "A manifest stack is empty: " + entry);
            h.assertTrue(h.getLevel().getEntity(entry.id()) instanceof ItemEntity,
                    "A manifest stack names an entity that is not there: " + entry.id());
            h.assertTrue(entry.pos().distanceToSqr(where.getCenter()) < 9, "A stack is recorded somewhere else: " + entry.pos());
            if (entry.item().equals("minecraft:diamond")) diamonds += entry.count();
            if (entry.item().equals("minecraft:iron_ingot")) ingots += entry.count();
            if (entry.item().equals("minecraft:golden_apple")) apples += entry.count();
        }
        h.assertTrue(diamonds == 3 && ingots == 7 && apples == 2,
                "The manifest lost counts: " + diamonds + "/" + ingots + "/" + apples + " " + manifest);
        h.succeed();
    }

    /** The player's things he was carrying fell with his own and are in the manifest too. */
    @GameTest(template = "empty")
    public static void thePlayersThingsAreInTheManifestToo(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIAMOND, 2));
        c.playersThings.keep(new ItemStack(Items.IRON_INGOT, 4));
        c.hurt(h.getLevel().damageSources().generic(), 1000);
        var spot = CompanionDeathSpots.get(h.getLevel().getServer()).all(c.getOwnerId()).get(0);
        h.assertTrue(spot.manifest().size() == 2, "The player's things are missing from the manifest: " + spot.manifest());
        boolean ingots = spot.manifest().stream().anyMatch(entry -> entry.item().equals("minecraft:iron_ingot") && entry.count() == 4);
        h.assertTrue(ingots, "The player's ingots are not in the manifest: " + spot.manifest());
        h.succeed();
    }

    /** The manifest outlives a reload: ids, points, items and counts come back the same. */
    @GameTest(template = "empty")
    public static void theManifestSurvivesASaveAndLoad(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var server = h.getLevel().getServer();
        BlockPos place = c.blockPosition().offset(5, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 4));
        UUID spotId = place(h, c, place, 40, item);
        var saved = CompanionDeathSpots.get(server).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess());
        var loaded = CompanionDeathSpots.load(saved, server.registryAccess());
        var spots = loaded.all(c.getOwnerId());
        h.assertTrue(spots.size() == 1, "The place did not survive the save: " + spots.size());
        h.assertTrue(spots.get(0).id().equals(spotId), "The place came back with another id");
        h.assertTrue(spots.get(0).manifest().size() == 1, "The manifest did not survive: " + spots.get(0).manifest());
        var entry = spots.get(0).manifest().get(0);
        h.assertTrue(entry.id().equals(item.getUUID()), "The stack's entity came back wrong");
        h.assertTrue(entry.item().equals("minecraft:diamond") && entry.count() == 4, "The stack came back wrong: " + entry);
        h.assertTrue(entry.pos().distanceToSqr(item.position()) < .01, "The stack's point came back wrong: " + entry.pos());
        h.succeed();
    }

    /** An old save has no manifest: its place is forgotten without a walk, not trusted for ever. */
    @GameTest(template = "empty")
    public static void anOldSaveWithoutAManifestIsForgotten(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var server = h.getLevel().getServer();
        BlockPos place = c.blockPosition().offset(6, 0, 0);
        CompanionDeathSpots.get(server).died(c.getOwnerId(), h.getLevel().dimension(), place, 40, 0);
        h.assertTrue(!c.deathTrip.begin(), "He set out for a place with no manifest");
        h.assertTrue(CompanionDeathSpots.get(server).all(c.getOwnerId()).isEmpty(), "An old place without a manifest stayed");
        h.succeed();
    }

    /** A junk fall is not remembered at all: no manifest, no walk. */
    @GameTest(template = "empty")
    public static void aJunkDeathIsForgotten(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIRT, 32));
        c.setItem(1, new ItemStack(Items.GRAVEL, 16));
        c.hurt(h.getLevel().damageSources().generic(), 1000);
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).all(c.getOwnerId()).isEmpty(), "Junk was remembered");
        h.succeed();
    }

    /** A part taken by the player keeps the rest in the manifest, and the walk fetches only that. */
    @GameTest(template = "empty")
    public static void aPartTakenByThePlayerKeepsTheRest(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(4, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 5));
        UUID spotId = place(h, c, place, 50, item);
        Player player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        ItemStack taken = new ItemStack(Items.DIAMOND, 3);
        item.setItem(new ItemStack(Items.DIAMOND, 2));
        CompanionDeathSpots.onPlayerPickup(new ItemEntityPickupEvent.Post(player, item, taken));
        var manifest = CompanionDeathSpots.get(h.getLevel().getServer()).manifestOf(c.getOwnerId(), spotId);
        h.assertTrue(manifest.size() == 1 && manifest.get(0).count() == 2,
                "The manifest does not hold what the player left: " + manifest);
        h.assertTrue(setOut(h, c), "He did not set out for the rest");
        walk(h, c, 600);
        h.assertTrue(item.isRemoved() || item.getItem().isEmpty(), "The rest was not taken");
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spotId) == null,
                "The place is still remembered after the rest was taken");
        h.succeed();
    }

    /** His own pickup of a part of a stack keeps the rest in the manifest, with what is left. */
    @GameTest(template = "empty")
    public static void hisOwnPartPickupKeepsTheRestInTheManifest(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        for (int slot = 1; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.DIRT, 64));
        c.setItem(0, new ItemStack(Items.DIAMOND, 62));
        BlockPos place = c.blockPosition();
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 4));
        UUID spotId = place(h, c, place, 40, item);
        // No walk: he simply stands on it and the pickup takes what fits (2 of the 4).
        c.setDeathRecovery(false);
        for (int tick = 0; tick < 4; tick++) c.tick();
        var manifest = CompanionDeathSpots.get(h.getLevel().getServer()).manifestOf(c.getOwnerId(), spotId);
        h.assertTrue(manifest.size() == 1, "The partly taken stack left the manifest: " + manifest);
        h.assertTrue(manifest.get(0).count() == 2, "The manifest does not hold what is left: " + manifest);
        h.assertTrue(item.isAlive() && item.getItem().getCount() == 2, "The stack was not taken in part: " + item.getItem());
        h.succeed();
    }

    /** A stack the companion itself picked up outside the walk leaves the manifest, so nobody walks to it again. */
    @GameTest(template = "empty")
    public static void hisOwnPickupPrunesTheManifest(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition();
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        UUID spotId = place(h, c, place, 20, item);
        for (int tick = 0; tick < 4; tick++) c.tick();
        h.assertTrue(item.isRemoved() || item.getItem().isEmpty(), "The pickup did not take the stack at his feet");
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).manifestOf(c.getOwnerId(), spotId).isEmpty(),
                "His own pickup did not prune the manifest");
        h.succeed();
    }

    /** Five tries at one place and he lets it lie, with a word about it. */
    @GameTest(template = "empty")
    public static void fiveAttemptsAndThePlaceIsLeft(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(6, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        var store = CompanionDeathSpots.get(h.getLevel().getServer());
        UUID spotId = place(h, c, place, 20, item);
        for (int i = 0; i < 5; i++) store.attempted(c.getOwnerId(), spotId);
        h.assertTrue(!c.deathTrip.begin(), "He set out a sixth time");
        h.assertTrue(c.deathTrip.lastLine().equals("№1 — бросил."),
                "He did not name the row he dropped: " + c.deathTrip.lastLine());
        h.assertTrue(store.all(c.getOwnerId()).isEmpty(), "The given-up place is still remembered");
        h.succeed();
    }

    /** Ten deaths on the way to one place: it is not worth his life any more. */
    @GameTest(template = "empty")
    public static void tenDeathsOnTheWayAndThePlaceIsLeft(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(6, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        var store = CompanionDeathSpots.get(h.getLevel().getServer());
        UUID spotId = place(h, c, place, 20, item);
        for (int i = 0; i < 10; i++) store.deathOnTheWay(c.getOwnerId(), spotId);
        h.assertTrue(!c.deathTrip.begin(), "He set out an eleventh time");
        h.assertTrue(store.all(c.getOwnerId()).isEmpty(), "The place that cost ten lives is still remembered");
        h.succeed();
    }

    /** The budget is the one in the settings, not a number in the code. */
    @GameTest(template = "empty")
    public static void theBudgetIsWhatTheSettingsSay(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        c.setDeathRecoveryLimits(2, 3);
        BlockPos place = c.blockPosition().offset(6, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        var store = CompanionDeathSpots.get(h.getLevel().getServer());
        UUID spotId = place(h, c, place, 20, item);
        store.attempted(c.getOwnerId(), spotId);
        store.attempted(c.getOwnerId(), spotId);
        h.assertTrue(!c.deathTrip.begin(), "He set out past the attempt budget");
        h.assertTrue(store.all(c.getOwnerId()).isEmpty(), "The place past its budget is still remembered");
        h.succeed();
    }

    /** The switch and the budget live in the save with him, and an old save has the walk on. */
    @GameTest(template = "empty")
    public static void theSwitchAndBudgetAreSaved(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setDeathRecovery(false);
        c.setDeathRecoveryLimits(3, 7);
        var tag = c.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        CompanionEntity other = h.spawn(AICompanionMod.COMPANION.get(), 20, 2, 20);
        other.load(tag);
        h.assertTrue(!other.deathRecovery(), "The switch was not saved");
        h.assertTrue(other.deathRecoveryAttempts() == 3, "The tries were not saved: " + other.deathRecoveryAttempts());
        h.assertTrue(other.deathRecoveryDeaths() == 7, "The deaths were not saved: " + other.deathRecoveryDeaths());
        var old = new net.minecraft.nbt.CompoundTag();
        CompanionEntity third = h.spawn(AICompanionMod.COMPANION.get(), 24, 2, 24);
        third.setDeathRecovery(false);
        third.load(old);
        h.assertTrue(third.deathRecovery(), "An old save loaded with the walk off");
        h.assertTrue(third.deathRecoveryAttempts() == 5 && third.deathRecoveryDeaths() == 10,
                "An old save loaded with a strange budget: " + third.deathRecoveryAttempts() + "/" + third.deathRecoveryDeaths());
        h.succeed();
    }

    /** A death on the way is charged to the record he was walking to, not to another fall at the same place. */
    @GameTest(template = "empty")
    public static void aDeathOnTheWayIsChargedToItsOwnRecord(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(4, 0, 0);
        var one = stack(h, place, new ItemStack(Items.DIAMOND, 4));
        var two = stack(h, place.offset(3, 0, 0), new ItemStack(Items.IRON_INGOT, 8));
        UUID dear = place(h, c, place, 40, one);
        UUID cheap = place(h, c, place, 24, two);
        h.assertTrue(setOut(h, c), "He did not set out");
        c.tick();
        c.hurt(h.getLevel().damageSources().generic(), 1000);
        var store = CompanionDeathSpots.get(h.getLevel().getServer());
        h.assertTrue(store.byId(c.getOwnerId(), dear).deaths() == 1, "The death was not charged to the place walked to");
        h.assertTrue(store.byId(c.getOwnerId(), cheap).deaths() == 0, "The death was charged to another fall at the same place");
        h.succeed();
    }

    /** The last stack taken by the player in the middle of the walk is not claimed, and the place goes. */
    @GameTest(template = "empty")
    public static void theLastStackTakenByAPlayerMidWalkIsNotClaimed(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 12);
        BlockPos place = c.blockPosition().offset(8, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        UUID spotId = place(h, c, place, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out");
        for (int tick = 0; tick < 4; tick++) c.tick();
        Player player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        ItemStack taken = item.getItem().copy();
        item.setItem(ItemStack.EMPTY);
        CompanionDeathSpots.onPlayerPickup(new ItemEntityPickupEvent.Post(player, item, taken));
        item.discard();
        walk(h, c, 400);
        h.assertTrue(c.deathTrip.lastLine().equals("Не смог забрать вещи."),
                "He claimed a stack the player took: " + c.deathTrip.lastLine());
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).byId(c.getOwnerId(), spotId) == null,
                "A place emptied by the player is still remembered");
        h.succeed();
    }

    /** Setting out twice does not spend two tries on one walk. */
    @GameTest(template = "empty")
    public static void beginTwiceDoesNotSpendAnotherTry(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition().offset(6, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        UUID spotId = place(h, c, place, 20, item);
        h.assertTrue(setOut(h, c), "He did not set out");
        h.assertTrue(!c.deathTrip.begin(), "A second begin started another walk");
        var spots = CompanionDeathSpots.get(h.getLevel().getServer()).all(c.getOwnerId());
        h.assertTrue(spots.size() == 1 && spots.get(0).attempts() == 1, "The second begin spent another try: " + spots);
        h.succeed();
    }

    /** A place across dimensions with a manifest is kept, not judged empty from here. */
    @GameTest(template = "empty")
    public static void aPlaceAcrossDimensionsWithAManifestIsKept(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 8);
        BlockPos place = c.blockPosition();
        var dear = stack(h, place, new ItemStack(Items.DIAMOND, 4));
        var store = CompanionDeathSpots.get(h.getLevel().getServer());
        store.died(c.getOwnerId(), UUID.randomUUID(), Level.NETHER, place.atY(64), 40, 0, CompanionDeathSpots.manifestOf(List.of(dear)));
        h.assertTrue(!c.deathTrip.begin(), "He set out across dimensions");
        h.assertTrue(store.all(c.getOwnerId()).size() == 1, "The dear place across dimensions was forgotten");
        h.succeed();
    }

    /** Every stack of a fall taken by the player empties the place before any walk. */
    @GameTest(template = "empty")
    public static void everyStackTakenByThePlayerEmptiesThePlace(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        yard(h, c, 12);
        BlockPos place = c.blockPosition().offset(8, 0, 0);
        var one = stack(h, place, new ItemStack(Items.DIAMOND, 2));
        var two = stack(h, place.offset(1, 0, 0), new ItemStack(Items.IRON_INGOT, 4));
        UUID spotId = place(h, c, place, 30, one, two);
        Player player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        for (ItemEntity item : List.of(one, two)) {
            ItemStack taken = item.getItem().copy();
            item.setItem(ItemStack.EMPTY);
            CompanionDeathSpots.onPlayerPickup(new ItemEntityPickupEvent.Post(player, item, taken));
            item.discard();
        }
        h.assertTrue(CompanionDeathSpots.get(h.getLevel().getServer()).manifestOf(c.getOwnerId(), spotId).isEmpty(),
                "The player's takes did not empty the manifest");
        h.assertTrue(!c.deathTrip.begin(), "He set out for a place the player had already emptied");
        h.succeed();
    }

    /** A stack looked for once and not found is not struck off the manifest: only a second look proves it gone. */
    @GameTest(template = "empty")
    public static void aStackMissedOnceIsNotPrunedAtOnce(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        BlockPos feet = yard(h, c, 8);
        BlockPos place = feet.offset(4, 0, 0);
        var store = CompanionDeathSpots.get(h.getLevel().getServer());
        UUID spotId = UUID.randomUUID();
        UUID phantom = UUID.randomUUID();
        store.died(c.getOwnerId(), spotId, h.getLevel().dimension(), place, 20, h.getLevel().getGameTime(),
                List.of(new CompanionDeathSpots.Entry(phantom, new Vec3(place.getX() + .5, place.getY() + .2, place.getZ() + .5),
                        "minecraft:diamond", 2)));
        h.assertTrue(!c.deathTrip.begin(), "He set out for a stack the first look did not find");
        h.assertTrue(store.manifestOf(c.getOwnerId(), spotId).size() == 1,
                "One look that found nothing struck the stack off: " + store.manifestOf(c.getOwnerId(), spotId));
        // The second look, a few ticks later, is the proof: the place is empty and is forgotten with a word about it.
        for (int tick = 0; tick < 5; tick++) c.tick();
        h.assertTrue(!c.deathTrip.begin(), "He set out for a stack the second look proved gone");
        h.assertTrue(store.byId(c.getOwnerId(), spotId) == null, "A place whose stack was missed twice is still remembered");
        h.assertTrue(c.deathTrip.lastLine().isEmpty(), "He spoke of a place with nothing left: " + c.deathTrip.lastLine());
        h.succeed();
    }

    /** A part taken from an old drop without the owner's mark keeps the rest: the spot's own id finds the place. */
    @GameTest(template = "empty")
    public static void aPartTakenWithoutTheOwnersMarkKeepsTheRest(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        settle(c);
        BlockPos feet = yard(h, c, 8);
        BlockPos place = feet.offset(4, 0, 0);
        var item = stack(h, place, new ItemStack(Items.DIAMOND, 5));
        UUID spotId = UUID.randomUUID();
        // An old drop: the death is marked, the owner's mark is not.
        item.getPersistentData().putUUID("aicompanion:belongings_spot", spotId);
        CompanionDeathSpots.get(h.getLevel().getServer()).died(c.getOwnerId(), spotId, h.getLevel().dimension(), place, 50,
                h.getLevel().getGameTime(), CompanionDeathSpots.manifestOf(List.of(item)));
        Player player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        ItemStack taken = new ItemStack(Items.DIAMOND, 3);
        item.setItem(new ItemStack(Items.DIAMOND, 2));
        CompanionDeathSpots.onPlayerPickup(new ItemEntityPickupEvent.Post(player, item, taken));
        var manifest = CompanionDeathSpots.get(h.getLevel().getServer()).manifestOf(c.getOwnerId(), spotId);
        h.assertTrue(manifest.size() == 1 && manifest.get(0).count() == 2,
                "A part taken without the owner's mark left a stale count: " + manifest);
        h.succeed();
    }

    /** A place saved without its own id gets one, so a walk can charge it and forget it by that id. */
    @GameTest(template = "empty")
    public static void aPlaceSavedWithoutAnIdGetsOne(GameTestHelper h) {
        UUID owner = UUID.randomUUID();
        CompoundTag one = new CompoundTag();
        one.putString("dimension", "minecraft:overworld");
        one.putInt("x", 1);
        one.putInt("y", 2);
        one.putInt("z", 3);
        one.putDouble("worth", 40);
        one.putLong("tick", 0);
        one.putInt("attempts", 1);
        one.putInt("deaths", 0);
        one.put("manifest", new ListTag());
        ListTag list = new ListTag();
        list.add(one);
        CompoundTag owners = new CompoundTag();
        owners.put(owner.toString(), list);
        CompoundTag tag = new CompoundTag();
        tag.put("owners", owners);
        CompanionDeathSpots data = CompanionDeathSpots.load(tag, h.getLevel().registryAccess());
        var spots = data.all(owner);
        h.assertTrue(spots.size() == 1 && spots.get(0).id() != null, "A place saved without an id has none: " + spots);
        data.attempted(owner, spots.get(0).id());
        data.taken(owner, spots.get(0).id());
        h.assertTrue(data.all(owner).isEmpty(), "A place saved without an id could not be forgotten by its id");
        h.succeed();
    }
}
