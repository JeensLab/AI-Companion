package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What the one who comes back does about his things at the death place: only a healed body goes for them; and a long fight on the way of a goal. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAgendaDeathTests {
    /** Above the health at which a goal pauses for danger (6), below the fit health he goes for his things with. */
    private static final float HURT = 10;

    /** Foes that fall one after another, and the ticks he needs for each: more than the minute of danger together, less than it one by one. */
    private static final int FOES = 5, FOE_TICKS = 300;

    private CompanionAgendaDeathTests() { }

    @AfterBatch(batch = "agenda_recover_sunk") public static void afterSunk(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_turn") public static void afterTurn(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_reload") public static void afterReload(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_gone") public static void afterGone(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_dig") public static void afterDig(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_hurt") public static void afterHurt(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_no_wood") public static void afterNoWood(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_mend") public static void afterMend(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_cave") public static void afterCave(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_no_go") public static void afterNoGo(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_long_fight") public static void afterLongFight(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_long_fight_switch") public static void afterSwitchFight(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_two_foes") public static void afterTwoFoes(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_swept_foe") public static void afterSweptFoe(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_over") public static void afterDangerOver(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_again") public static void afterDangerAgain(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_hurt") public static void afterDangerHurt(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_danger_stopped") public static void afterDangerStopped(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_descend") public static void afterDescend(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_foe_bare") public static void afterFoeBare(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_foe_armed") public static void afterFoeArmed(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Hurt, with nothing to eat and nothing to heal him: the try for the things is spent at once, with the reason, and he does not set out. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_hurt", timeoutTicks = 600)
    public static void aHurtBodyWithNothingToMendHimDoesNotGoForHisThings(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        c.setHealth(HURT);
        BlockPos place = lieAt(h, player);
        start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.deathPlace() == null, "The try for the things was not made");
            h.assertTrue(c.autonomy().said().stream().noneMatch(line -> line.contains("Иду за своими вещами")),
                    "He set out for his things hurt: " + c.autonomy().said());
            h.assertTrue(c.autonomy().said().stream().anyMatch(line -> line.contains("ранен")), "The reason was not said: " + c.autonomy().said());
        });
    }

    /** Hurt, with food: he waits and mends, and goes for his things only at fit health. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_mend", timeoutTicks = 3000)
    public static void aHurtBodyWithFoodMendsBeforeGoingForHisThings(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        c.setItem(0, new ItemStack(Items.COOKED_BEEF, 16));
        c.setHealth(HURT);
        BlockPos place = lieAt(h, player);
        start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        float[] healthAtTheTry = {-1};
        h.onEachTick(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            if (healthAtTheTry[0] < 0 && goal != null && goal.deathPlace() == null) healthAtTheTry[0] = c.getHealth();
        });
        h.succeedWhen(() -> {
            h.assertTrue(healthAtTheTry[0] >= 0, "The try for the things was never made: " + c.getHealth());
            h.assertTrue(healthAtTheTry[0] >= 18, "He went for his things at health " + healthAtTheTry[0]);
        });
    }

    /** His things lie in a cave the mine remembers as dangerous: he does not walk into it, the try is spent and the reason is said, so the things are not lost silently. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_cave", timeoutTicks = 600)
    public static void hisThingsInACaveTheMineShunsAreNotFetched(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        c.setHealth(c.getMaxHealth());
        BlockPos place = lieAt(h, player);
        c.mineSite().start(place, net.minecraft.core.Direction.NORTH);
        c.mineSite().shun(java.util.List.of(place));
        start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.deathPlace() == null, "The try for the things was not made");
            h.assertTrue(c.autonomy().said().stream().noneMatch(line -> line.contains("Иду за своими вещами")),
                    "He set out into the cave for his things: " + c.autonomy().said());
            // Issue 61: the reason is said aloud without the place.
            h.assertTrue(c.autonomy().said().stream().anyMatch(line -> line.contains("пещер") && !line.contains(place.toShortString())), "The reason was not said, or said with the place: " + c.autonomy().said());
        });
    }

    /** He died in the Nether and came back here: the same spot of this world, with things of his on it, is not the place. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_no_go", timeoutTicks = 600)
    public static void thingsInAnotherDimensionAreNotFetched(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        staysAndSaysWhy(h, player, c, Level.NETHER, lieAt(h, player), "другое измерение");
    }

    /** Nothing can be seen of a place in a chunk nobody has loaded: it is not taken for an empty one, nor for a mere long way. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_no_go", timeoutTicks = 600)
    public static void thingsInAPlaceNotLoadedAreNotFetched(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        BlockPos place = c.blockPosition().offset(10_000, 0, 0);
        h.assertTrue(!h.getLevel().isLoaded(place), "The far place is loaded: the scene proves nothing");
        staysAndSaysWhy(h, player, c, h.getLevel().dimension(), place, "не загружено");
    }

    /** Farther than the 96 blocks of the trip, straight up: the chunk is his own, so it is loaded. Two blocks over, for a jump of his. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_no_go", timeoutTicks = 600)
    public static void thingsFartherThanTheTripAreNotFetched(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        BlockPos place = c.blockPosition().above(98);
        h.assertTrue(h.getLevel().isLoaded(place), "The place overhead is not loaded: the scene proves nothing");
        staysAndSaysWhy(h, player, c, h.getLevel().dimension(), place, "слишком далеко");
    }

    /** The fourth block from the bottom of the world is still the void; below the bottom the place would count as not loaded. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_no_go", timeoutTicks = 600)
    public static void thingsInTheVoidAreNotFetched(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        BlockPos place = c.blockPosition().atY(h.getLevel().getMinBuildHeight() + 3);
        h.assertTrue(h.getLevel().isLoaded(place), "The bottom of the world is not loaded: the scene proves nothing");
        staysAndSaysWhy(h, player, c, h.getLevel().dimension(), place, "там пустота");
    }

    /** Healthy, with a death at a place he does not go to: the one try is spent, he does not set out, the reason is said and the place is not. */
    private static void staysAndSaysWhy(GameTestHelper h, ServerPlayer player, CompanionEntity c, ResourceKey<Level> dimension, BlockPos place, String reason) {
        c.setHealth(c.getMaxHealth());
        start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), dimension, place);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.deathPlace() == null, "The try for the things was not made");
            h.assertTrue(c.autonomy().said().stream().noneMatch(line -> line.contains("Иду за своими вещами")), "He set out for his things: " + c.autonomy().said());
            h.assertTrue(c.autonomy().said().stream().anyMatch(line -> line.contains(reason) && !line.contains(place.toShortString())), "The reason was not said, or said with the place: " + c.autonomy().said());
        });
    }

    /**
     * He died in flooded ground with no way to what fell out of him (issue 194): stack after stack got its own tries and the goal stood
     * for minutes. The pickup gives the rest up after two minutes; what lies in reach is still taken, what is left lies on, is not gone
     * for again by the loaded body (which does pick its harvest up), and goes into the bag if it comes within reach.
     */
    @GameTest(template = "tall_tree", batch = "agenda_recover_sunk", timeoutTicks = 3600)
    public static void thingsWithNoWayToThemAreGivenUp(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = new CompanionEntity[] {body(h, player)};
        ItemEntity[] sunk = dieOverAFloodedHoard(h, player, c[0]);
        boolean[] set = {false};
        long[] given = {-1};
        ItemEntity[] harvest = {null};
        boolean[] went = {false};
        h.onEachTick(() -> {
            set[0] |= c[0].isCollectingDrops();
            if (given[0] < 0 && set[0] && !c[0].isCollectingDrops()) {
                given[0] = h.getTick();
                c[0] = loadedAgain(h, c[0]);
            }
            if (given[0] < 0) return;
            // A fresh drop of his own harvest: the loaded body's pickup is on, so leaving the rest is not for want of looking.
            if (h.getTick() == given[0] + 20) {
                harvest[0] = lie(h, player, new BlockPos(13, 1, 12), Items.NETHER_STAR);
                harvest[0].getPersistentData().remove("aicompanion:belongings");
                harvest[0].getPersistentData().putUUID("aicompanion:harvester", c[0].getUUID());
            }
            if (harvest[0] != null) went[0] |= harvest[0].isAlive() && c[0].isCollectingDrops();
            if (h.getTick() == given[0] + 300) sunk[0].teleportTo(c[0].getX(), c[0].getY() + .2, c[0].getZ());
        });
        h.succeedWhen(() -> {
            h.assertTrue(set[0], "He did not set out for his things");
            h.assertTrue(given[0] >= 0, "Still after things with no way to them at tick " + h.getTick() + ": " + c[0].getLastTaskResult());
            h.assertTrue(h.getTick() >= given[0] + 360, "Watching what follows");
            h.assertTrue(went[0] && !harvest[0].isAlive(), "The loaded body does not pick its harvest up: the check after the reload proves nothing");
            h.assertTrue(c[0].getStoredItemsSummary().contains("Diamond"), "The thing in reach was not taken: " + c[0].getStoredItemsSummary());
            h.assertTrue(!c[0].isCollectingDrops(), "Went for the given up things again");
            h.assertTrue(!sunk[0].isAlive(), "The given up thing brought within reach was not taken");
            for (int i = 1; i < sunk.length; i++) h.assertTrue(sunk[i].isAlive() && sunk[i].getItem().getCount() == 1, "A stack left behind is gone: " + sunk[i].getItem());
        });
    }

    /** A thing on the open floor farther off than the tank: its turn had not come when the wait ran out. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_turn", timeoutTicks = 6000)
    public static void aThingInReachWaitingItsTurnIsTaken(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        dieOverAFloodedHoard(h, player, c);
        lie(h, player, new BlockPos(14, 1, 1), Items.NETHER_STAR);
        boolean[] set = {false};
        h.onEachTick(() -> set[0] |= c.isCollectingDrops());
        h.succeedWhen(() -> {
            h.assertTrue(set[0] && !c.isCollectingDrops(), "Still at the pickup at tick " + h.getTick());
            h.assertTrue(c.getStoredItemsSummary().contains("Nether Star"), "The thing on the open floor was left: " + c.getStoredItemsSummary());
        });
    }

    /** A world loaded in the middle of the two minutes: the loaded body takes the pickup up again and the count goes on, not anew. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_reload", timeoutTicks = 3600)
    public static void aReloadInTheWaitDoesNotStartItOver(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = new CompanionEntity[] {body(h, player)};
        ItemEntity[] sunk = dieOverAFloodedHoard(h, player, c[0]);
        long[] given = {-1};
        boolean[] resumed = {false};
        int[] waited = {-1};
        h.onEachTick(() -> {
            if (h.getTick() == 1400) {
                h.assertTrue(c[0].isCollectingDrops(), "Not after his things any more at the reload");
                waited[0] = waitedFor(c[0]);
                c[0] = loadedAgain(h, c[0]);
            }
            if (h.getTick() == 1410) h.assertTrue(waited[0] > 600 && waitedFor(c[0]) >= waited[0], "The wait started over with the reload: " + waited[0] + " then " + waitedFor(c[0]));
            if (h.getTick() > 1400 && given[0] < 0) {
                if (c[0].isCollectingDrops()) resumed[0] = true;
                else if (resumed[0]) given[0] = h.getTick();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(resumed[0], "The loaded body did not take the pickup up again");
            h.assertTrue(given[0] >= 0, "Still after the things at tick " + h.getTick());
            // Neither the reload nor shuffling about the tank starts the two minutes over.
            h.assertTrue(given[0] <= 3100, "The wait started over: given up at " + given[0]);
            for (ItemEntity item : sunk) h.assertTrue(item.isAlive(), "A stack left behind is gone: " + item.getItem());
        });
    }

    /** What he waited for is gone (burnt, despawned, its chunk let go): the pickup ends at once, with nothing said about leaving it. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_gone", timeoutTicks = 600)
    public static void thingsThatAreGoneHoldNothing(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        ItemEntity[] sunk = dieOverAFloodedHoard(h, player, c);
        long[] removed = {-1};
        h.onEachTick(() -> {
            if (removed[0] < 0 && c.isCollectingDrops() && h.getTick() > 60) {
                for (ItemEntity item : sunk) item.discard();
                removed[0] = h.getTick();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(removed[0] >= 0 && h.getTick() >= removed[0] + 20, "Waiting");
            h.assertTrue(!c.isCollectingDrops(), "Gone things still hold the pickup at tick " + h.getTick());
            h.assertTrue(c.autonomy().said().stream().noneMatch(line -> line.contains("оставляю их лежать")), "Said it left things: " + c.autonomy().said());
        });
    }

    /** A flooded tank of bedrock with 27 stacks of his in it and no way in, a diamond of his beside it; the death is told to the goal. */
    private static ItemEntity[] dieOverAFloodedHoard(GameTestHelper h, ServerPlayer player, CompanionEntity c) {
        c.setHealth(c.getMaxHealth());
        for (int x = 3; x <= 9; x++) for (int z = 3; z <= 9; z++) for (int y = 1; y <= 4; y++)
            h.setBlock(new BlockPos(x, y, z), x == 3 || x == 9 || z == 3 || z == 9 || y == 4 ? Blocks.BEDROCK : Blocks.WATER);
        var lost = new net.minecraft.world.item.Item[] {Items.IRON_INGOT, Items.GOLD_INGOT, Items.COAL, Items.STICK, Items.BONE, Items.STRING,
                Items.FLINT, Items.LEATHER, Items.PAPER, Items.BOOK, Items.BRICK, Items.FEATHER, Items.SUGAR, Items.WHEAT, Items.EGG,
                Items.CLAY_BALL, Items.GUNPOWDER, Items.ARROW, Items.BOWL, Items.APPLE, Items.EMERALD, Items.QUARTZ, Items.SLIME_BALL,
                Items.INK_SAC, Items.REDSTONE, Items.GLOWSTONE_DUST, Items.CHARCOAL};
        ItemEntity[] sunk = new ItemEntity[lost.length];
        for (int i = 0; i < lost.length; i++) sunk[i] = lie(h, player, new BlockPos(4 + i % 5, 1 + i / 25, 4 + i / 5 % 5), lost[i]);
        lie(h, player, new BlockPos(11, 1, 6), Items.DIAMOND);
        BlockPos place = h.absolutePos(new BlockPos(7, 1, 6));
        start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        return sunk;
    }

    private static int waitedFor(CompanionEntity c) { return c.saveWithoutId(new net.minecraft.nbt.CompoundTag()).getInt("LootBarren"); }

    /** The world is loaded again: the same body from its saved form. */
    private static CompanionEntity loadedAgain(GameTestHelper h, CompanionEntity old) {
        var saved = old.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        old.discard();
        var again = AICompanionMod.COMPANION.get().create(h.getLevel());
        again.load(saved);
        h.getLevel().addFreshEntity(again);
        return again;
    }

    /**
     * He comes back naked and his things lie high over him in the rock: the way up is cut by hand, well over two minutes with nothing
     * taken. That is a way being made, not a wait for drops out of reach: he gets there and takes them.
     */
    @GameTest(template = "tall_tree", batch = "agenda_recover_dig", timeoutTicks = 12000)
    public static void aNakedBodyDigsItsWayToItsThingsByHand(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        c.setHealth(c.getMaxHealth());
        for (int x = 4; x <= 18; x++) for (int z = 4; z <= 18; z++) for (int y = 1; y <= 9; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(9, y, 11), Blocks.AIR);
        for (int x = 14; x <= 15; x++) for (int z = 11; z <= 13; z++) h.setBlock(new BlockPos(x, 9, z), Blocks.WATER);
        BlockPos stand = h.absolutePos(new BlockPos(9, 1, 11));
        c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        player.teleportTo(stand.getX() + .5, stand.getY() + 9, stand.getZ() - 3.5);
        var lost = new net.minecraft.world.item.Item[] {Items.IRON_PICKAXE, Items.DIAMOND, Items.IRON_INGOT, Items.GOLD_INGOT, Items.COAL, Items.STICK};
        for (int i = 0; i < lost.length; i++) lie(h, player, new BlockPos(14 + i % 2, 9, 11 + i / 2), lost[i]);
        BlockPos place = h.absolutePos(new BlockPos(14, 9, 12));
        start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        h.succeedWhen(() -> h.assertTrue(c.getStoredItemsSummary().contains("Diamond") && c.getStoredItemsSummary().contains("Pickaxe"),
                "His things are not taken by tick " + h.getTick() + ": " + c.getLastTaskResult()));
    }

    private static ItemEntity lie(GameTestHelper h, ServerPlayer player, BlockPos at, net.minecraft.world.item.Item kind) {
        BlockPos pos = h.absolutePos(at);
        ItemEntity item = new ItemEntity(h.getLevel(), pos.getX() + .5, pos.getY() + .2, pos.getZ() + .5, new ItemStack(kind));
        item.setDeltaMovement(0, 0, 0);
        item.setUnlimitedLifetime(); // as the things of a death are
        item.getPersistentData().putUUID("aicompanion:belongings", player.getUUID());
        h.getLevel().addFreshEntity(item);
        return item;
    }

    /** A zombie stands by his things and he has no weapon: going there is a second death, so the try is spent and the reason is said. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_foe_bare", timeoutTicks = 600)
    public static void withoutAWeaponHeDoesNotGoForThingsGuardedByAZombie(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        c.setHealth(c.getMaxHealth());
        BlockPos place = lieAt(h, player);
        guardWithAZombie(h);
        start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.deathPlace() == null, "The try for the things was not made");
            h.assertTrue(c.autonomy().said().stream().noneMatch(line -> line.contains("Иду за своими вещами")),
                    "He set out for his things with no weapon: " + c.autonomy().said());
            h.assertTrue(c.autonomy().said().stream().anyMatch(line -> line.contains("мобы") && !line.contains(place.toShortString())), "The reason was not said, or said with the place: " + c.autonomy().said());
        });
    }

    /** The same zombie and a sword in the bag: he goes, the sword is what the fight is done with. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_foe_armed", timeoutTicks = 600)
    public static void withASwordHeGoesForThingsGuardedByAZombie(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        c.setItem(0, new ItemStack(Items.IRON_SWORD));
        c.setHealth(c.getMaxHealth());
        BlockPos place = lieAt(h, player);
        guardWithAZombie(h);
        start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.deathPlace() == null, "The try for the things was not made");
            h.assertTrue(c.autonomy().said().stream().anyMatch(line -> line.contains("Иду за своими вещами")), "He did not set out: " + c.autonomy().said());
        });
    }

    /** No bench in the bag and no tree in reach: the mine goal stops at the first search that finds no tree and says so (about 600 ticks here; one more search for each part and each step took about 1700). */
    @GameTest(template = "tall_tree", batch = "agenda_no_wood", timeoutTicks = 1200)
    public static void aGoalWithNoBenchAndNoTreeStopsWithTheReason(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 1; y <= 40; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        c.setHealth(c.getMaxHealth());
        // The only tree is walled up in bedrock: he sees it and has no way to it.
        for (int x = 22; x <= 26; x++) for (int z = 22; z <= 26; z++) for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        for (int y = 2; y <= 4; y++) { h.setBlock(new BlockPos(24, y, 24), Blocks.OAK_LOG); h.setBlock(new BlockPos(24, y, 23), Blocks.AIR); }
        h.setBlock(new BlockPos(24, 5, 24), Blocks.OAK_LEAVES);
        var result = CompanionEvents.executeAction(player, "pursue_goal", "find_diamonds", 1);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.state() == CompanionAgenda.State.BLOCKED, "The goal did not stop by tick " + h.getTick() + ": " + (goal == null ? null : goal.state()));
            h.assertTrue(goal.reason().contains("дерев"), "Stopped for another reason: " + goal.reason());
        });
    }

    /** The iron lies deep in the rock, out of his sight, and the iron pickaxe is gone (a death): no iron seen means the way is down his mine, so he digs down with the stone pickaxe and looks again, instead of standing and stopping the goal. */
    @GameTest(template = "tall_tree", batch = "agenda_descend", timeoutTicks = 6000)
    public static void ironOutOfSightIsSoughtByDiggingDown(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 1; y <= 14; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int x = 15; x <= 17; x++) for (int z = 15; z <= 17; z++) h.setBlock(new BlockPos(x, 2, z), Blocks.IRON_ORE);
        BlockPos stand = h.absolutePos(new BlockPos(16, 15, 16));
        c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setHealth(c.getMaxHealth());
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE, 2)); c.setItem(1, new ItemStack(Items.COBBLESTONE, 40)); c.setItem(2, new ItemStack(Items.TORCH, 24));
        c.setItem(3, new ItemStack(Items.STONE_SWORD)); c.setItem(4, new ItemStack(Items.CRAFTING_TABLE)); c.setItem(5, new ItemStack(Items.STICK, 8));
        c.setItem(6, new ItemStack(Items.BREAD, 8)); c.setItem(7, new ItemStack(Items.COAL, 8));
        var result = CompanionEvents.executeAction(player, "pursue_goal", "find_diamonds", 1);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
        double[] lowest = {c.getY()};
        h.onEachTick(() -> lowest[0] = Math.min(lowest[0], c.getY()));
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.state() != CompanionAgenda.State.BLOCKED, "The goal stopped on the surface: " + (goal == null ? null : goal.reason()));
            h.assertTrue(lowest[0] <= stand.getY() - 6, "He did not go down: lowest " + lowest[0] + ", started at " + stand.getY());
        });
    }

    /** Iron gear with no iron in sight: this goal digs no mine to look for it from, so the same answer stops it after three tries. It used to ask all twelve times, standing on the spot. */
    @GameTest(template = "tall_tree", batch = "agenda_descend", timeoutTicks = 1200)
    public static void ironGearWithNoIronInSightStopsAfterThreeTries(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        c.setHealth(c.getMaxHealth());
        h.setBlock(new BlockPos(17, 1, 16), Blocks.CRAFTING_TABLE); h.setBlock(new BlockPos(19, 1, 16), Blocks.FURNACE);
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE)); c.setItem(1, new ItemStack(Items.COAL, 8)); c.setItem(2, new ItemStack(Items.STICK, 8));
        start(h, player);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            int tries = goal.counter("materials:iron")[0];
            h.assertTrue(goal.state() == CompanionAgenda.State.BLOCKED, "The goal still runs after " + tries + " tries: " + goal.state());
            h.assertTrue(tries == 3, "Stopped after " + tries + " tries: " + goal.reason());
        });
    }

    /**
     * A crowd he cuts down one by one is a fight he wins, however long (series b1712b and n166c, mobs): the minute counts from the last foe
     * that fell, and after the fight the goal goes on by itself. A foe that never falls: CompanionAgendaTests.dangerThatNeverPassesBlocksTheGoal.
     */
    @GameTest(template = "tall_tree", batch = "agenda_long_fight", timeoutTicks = 2400)
    public static void aLongFightWithFoesFallingDoesNotStopTheGoal(GameTestHelper h) { longFight(h, 0); }

    /** The same when he turns to the next one before the one he fought falls: that one's death still counts. */
    @GameTest(template = "tall_tree", batch = "agenda_long_fight_switch", timeoutTicks = 2400)
    public static void aFoeLeftJustBeforeItFallsStillCounts(GameTestHelper h) { longFight(h, 40); }

    /** Turning from one living foe to another and back is no progress: the minute runs out as with one. */
    @GameTest(template = "tall_tree", batch = "agenda_two_foes", timeoutTicks = 1600)
    public static void turningBetweenLivingFoesDoesNotHoldOffTheStop(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        start(h, player);
        var first = standingFoe(h, 25);
        var second = standingFoe(h, 23);
        h.onEachTick(() -> c.setTarget(h.getTick() / 100 % 2 == 0 ? first : second));
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.state() == CompanionAgenda.State.BLOCKED, "The goal still waits: " + (goal == null ? null : goal.state()));
            h.assertTrue(goal.reason().contains("опасность не отступает"), "Stopped for another reason: " + goal.reason());
        });
    }

    /** A foe that falls by his hand and was never the one he was on (his sweep, or between two looks) starts the minute over too. */
    @GameTest(template = "tall_tree", batch = "agenda_swept_foe", timeoutTicks = 1800)
    public static void aFoeHeKilledInPassingCounts(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        start(h, player);
        var held = standingFoe(h, 25);
        h.onEachTick(() -> {
            c.setTarget(held);
            if (h.getTick() != 900) return;
            var passed = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, 23, 1, 25);
            passed.setNoAi(true);
            passed.hurt(c.damageSources().mobAttack(c), 1000);
            h.assertTrue(!passed.isAlive(), "The foe did not fall");
        });
        h.runAtTickTime(1600, () -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.state() == CompanionAgenda.State.PAUSED_DANGER, "Stopped in spite of the kill: " + (goal == null ? null : goal.reason()));
            h.succeed();
        });
    }

    /**
     * Ticket 279: a goal stopped by a danger that lasted the minute goes on by itself once it is gone, and says so once; the next such
     * stop and its end are silent. The record of the stop is saved; a save without it means «no».
     */
    @GameTest(template = "tall_tree", batch = "agenda_danger_over", timeoutTicks = 4000)
    public static void aDangerStopEndsByItself(GameTestHelper h) { twoDangerStops(h, false); }

    /** The repeated stop is said after all when he is hurt with nothing to eat: that one waits for the player. */
    @GameTest(template = "tall_tree", batch = "agenda_danger_again", timeoutTicks = 4000)
    public static void aRepeatedStopOfAHurtManIsSaid(GameTestHelper h) { twoDangerStops(h, true); }

    private static void twoDangerStops(GameTestHelper h, boolean hurtAtTheSecond) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        ironFor(h, c);
        start(h, player);
        var server = h.getLevel().getServer();
        net.minecraft.world.entity.monster.Zombie[] foe = {standingFoe(h, 25)}; int[] stops = {0}, serial = {0}; boolean[] saved = {false};
        var lines = new java.util.ArrayList<String>();
        h.onEachTick(() -> {
            if (serial[0] != c.autonomyLineSerial()) { serial[0] = c.autonomyLineSerial(); lines.add(c.autonomyLine()); }
            var goal = CompanionAgenda.goal(server, player.getUUID());
            if (foe[0] != null) {
                c.setTarget(foe[0]);
                if (hurtAtTheSecond && stops[0] == 1) c.setHealth(4);
                if (goal.state() != CompanionAgenda.State.BLOCKED) return;
                stops[0]++;
                var list = CompanionAgendaData.get(server).save(new net.minecraft.nbt.CompoundTag(), h.getLevel().registryAccess())
                        .getList("Active", net.minecraft.nbt.Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) saved[0] |= list.getCompound(i).getBoolean("DangerStop");
                foe[0].discard(); foe[0] = null; c.setTarget(null);
            } else if (stops[0] == 1 && goal.state() == CompanionAgenda.State.ACTIVE) {
                h.assertTrue(said(lines, "Опасность прошла") == 1, "Going on was not said once: " + lines);
                foe[0] = standingFoe(h, 23);
            }
        });
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(server, player.getUUID());
            if (hurtAtTheSecond) {
                h.assertTrue(stops[0] == 2, "No second stop: " + stops[0] + ", " + goal.state());
                h.assertTrue(goal.state() == CompanionAgenda.State.BLOCKED, "Hurt, he went on: " + goal.state());
                h.assertTrue(said(lines, "нужна твоя помощь. Скажи «продолжай»") == 1, "The hurt man did not ask: " + lines);
                return;
            }
            h.assertTrue(stops[0] == 2 && (goal.state() == CompanionAgenda.State.ACTIVE || goal.state() == CompanionAgenda.State.COMPLETED),
                    "The goal did not go on by itself: stops " + stops[0] + ", " + goal.state() + " " + goal.reason());
            h.assertTrue(saved[0], "The reason of the stop is not saved");
            h.assertTrue(said(lines, "пережидаю — отступит, продолжу сам") == 1 && said(lines, "Опасность прошла") == 1, "The chat repeats itself: " + lines);
            h.assertTrue(said(lines, "Скажи «продолжай»") == 0, "He asks for a word he does not need: " + lines);
        });
    }

    /** Hurt with nothing to eat, the quiet after a danger stop is no leave to go on: that stays until «продолжай». */
    @GameTest(template = "tall_tree", batch = "agenda_danger_hurt", timeoutTicks = 2400)
    public static void aHurtManWithNoFoodStaysStoppedUntilTold(GameTestHelper h) {
        afterDangerStop(h, c -> c.setHealth(4), player -> { });
    }

    /** «Стой» after a danger stop is never taken back by the quiet that follows. */
    @GameTest(template = "tall_tree", batch = "agenda_danger_stopped", timeoutTicks = 2400)
    public static void stopAfterADangerStopIsKept(GameTestHelper h) {
        afterDangerStop(h, c -> { }, player -> CompanionEvents.executeAction(player, "stop", "", 1));
    }

    /** A foe until the goal stops, then the order and twenty quiet seconds; «продолжай» takes the goal up again. */
    private static void afterDangerStop(GameTestHelper h, java.util.function.Consumer<CompanionEntity> eachTick, java.util.function.Consumer<ServerPlayer> order) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        ironFor(h, c);
        start(h, player);
        var server = h.getLevel().getServer();
        var foe = standingFoe(h, 25);
        long[] stopped = {-1};
        h.onEachTick(() -> {
            eachTick.accept(c);
            var goal = CompanionAgenda.goal(server, player.getUUID());
            if (stopped[0] < 0) {
                c.setTarget(foe);
                if (goal.state() != CompanionAgenda.State.BLOCKED) return;
                stopped[0] = h.getTick();
                order.accept(player);
                foe.discard(); c.setTarget(null);
                return;
            }
            if (h.getTick() < stopped[0] + 400) {
                h.assertTrue(goal.state() == CompanionAgenda.State.BLOCKED, "The goal went on unasked: " + goal.state());
                h.assertTrue(!goal.reason().contains("продолжу сам"), "The status promises what he will not do: " + goal.reason());
                return;
            }
            var result = CompanionEvents.executeAction(player, "goal_resume", "", 1);
            h.assertTrue(result.success() && CompanionAgenda.goal(server, player.getUUID()).state() == CompanionAgenda.State.ACTIVE, "Not resumed: " + result.message());
            h.succeed();
        });
    }

    /** Ingots and a bench: the goal has work it can do on the spot, so nothing but the danger stops it. */
    private static void ironFor(GameTestHelper h, CompanionEntity c) {
        h.setBlock(new BlockPos(17, 1, 16), Blocks.CRAFTING_TABLE);
        c.setItem(0, new ItemStack(Items.IRON_INGOT, 29)); c.setItem(1, new ItemStack(Items.STICK, 3));
    }

    private static long said(List<String> lines, String words) { return lines.stream().filter(line -> line.contains(words)).count(); }

    private static net.minecraft.world.entity.monster.Zombie standingFoe(GameTestHelper h, int x) {
        var foe = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, x, 1, 25);
        foe.setNoAi(true);
        foe.setInvulnerable(true);
        return foe;
    }

    /** {@link #FOES} foes, each falls after {@link #FOE_TICKS}; he turns to the next {@code early} ticks before that. */
    private static void longFight(GameTestHelper h, int early) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        start(h, player);
        net.minecraft.world.entity.monster.Zombie[] foe = {null, null}; int[] fallen = {0}; boolean[] paused = {false};
        h.onEachTick(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.state() != CompanionAgenda.State.BLOCKED, "The goal stopped after " + fallen[0] + " foes: " + (goal == null ? null : goal.reason()));
            paused[0] |= goal.state() == CompanionAgenda.State.PAUSED_DANGER;
            if (fallen[0] == FOES) return;
            if (foe[0] == null) foe[0] = standingFoe(h, 25);
            long left = (long) FOE_TICKS * (fallen[0] + 1) - h.getTick();
            if (left <= early && foe[1] == null && fallen[0] < FOES - 1) foe[1] = standingFoe(h, 23);
            c.setTarget(foe[1] != null ? foe[1] : foe[0]);
            if (left > 0) return;
            foe[0].kill(); foe[0] = foe[1]; foe[1] = null; fallen[0]++;
            if (foe[0] == null) c.setTarget(null);
        });
        h.succeedWhen(() -> {
            h.assertTrue(fallen[0] == FOES && paused[0], "No long fight: " + fallen[0] + " foes, paused " + paused[0]);
            h.assertTrue(CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID()).state() == CompanionAgenda.State.ACTIVE, "The goal does not go on after the fight");
        });
    }

    private static void start(GameTestHelper h, ServerPlayer player) {
        var result = CompanionEvents.executeAction(player, "pursue_goal", "gear_up", 1);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
    }

    /** His things at the death place, tagged as the owner's, as they fall from a dead body. */
    private static BlockPos lieAt(GameTestHelper h, ServerPlayer player) {
        BlockPos place = h.absolutePos(new BlockPos(3, 1, 3));
        ItemEntity item = new ItemEntity(h.getLevel(), place.getX() + .5, place.getY(), place.getZ() + .5, new ItemStack(Items.IRON_INGOT, 3));
        item.getPersistentData().putUUID("aicompanion:belongings", player.getUUID());
        h.getLevel().addFreshEntity(item);
        return place;
    }

    /** A helmeted zombie beside the place, so the sun does not take it before the try is made. */
    private static void guardWithAZombie(GameTestHelper h) {
        var zombie = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, 4, 1, 3);
        zombie.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        zombie.setPersistenceRequired();
    }

    private static CompanionEntity body(GameTestHelper h, ServerPlayer player) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        player.teleportTo(c.getX() - 5, c.getY(), c.getZ() - 5);
        c.setOwnerId(player.getUUID()); c.setSearchRadius(16); c.setLifestyle(false, false);
        c.setDiamondMine(true);
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        return c;
    }

    private static ServerPlayer survivalPlayer(GameTestHelper h) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.setInvulnerable(true);
        return p;
    }
}
