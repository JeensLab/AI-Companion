package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.entity.CompanionAutonomy;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionSortGroups;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * «Порядок и запас» (the player 23.10): with the mode on and nothing asked, Oleg takes up a deed of his own by the player — his bag
 * in order, wood and stone up to his stock, the raw meat cooked. Arena «долина» (a recorded terrain fixture), the player in the
 * forest by the quarry (x 48, z 40): trees and stone both within 24 blocks of him.
 * The clock: the whole test server shares it; every batch starts at the same morning and the day goes on from there
 * (CompanionTestSelection). These tests take up to thirteen minutes: each starts by day and sets the clock back at its end; the night
 * test has a batch of its own.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAutonomyTests {
    static final int X = CompanionMarathonValleyTests.X, Y = CompanionMarathonValleyTests.Y, Z = CompanionMarathonValleyTests.Z;
    static final int PLAYER_X = 48, PLAYER_Z = 40;

    /** The clock when each test began, set back at its end (all tests of a batch begin on the same tick). */
    private static final java.util.Map<MarathonArena, Long> CLOCK = new java.util.concurrent.ConcurrentHashMap<>();

    private static MarathonArena arena(GameTestHelper h) {
        CompanionMarathonValleyTests.valley(h);
        long clock = h.getLevel().getDayTime();
        // Morning for the long day tests: night is a rule of its own.
        h.getLevel().setDayTime(clock - Math.floorMod(clock, 24000L) + 1000);
        var a = new MarathonArena(h, X, Y, Z, PLAYER_X - 2, PLAYER_Z + 1, PLAYER_X, PLAYER_Z, 40);
        a.oleg.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_AXE));
        a.oleg.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        CLOCK.put(a, clock);
        return a;
    }

    private static void finish(MarathonArena a, String name) {
        // These companions used to stop at a tiny bag stock. Continuous mode must be shut down after its assertions,
        // otherwise completed arenas keep running autonomous mining throughout the thirty-minute session tests.
        a.script.check("end the test's autonomy session", () -> a.oleg.autonomy().setEnabled(false));
        a.script.check("the clock as it was", () -> a.h.getLevel().setDayTime(CLOCK.remove(a)));
        a.script.run(name, a.watch::summary);
    }

    private static int stone(MarathonArena a) { return a.countTag(ItemTags.STONE_TOOL_MATERIALS); }
    private static int logs(MarathonArena a) { return a.countTag(ItemTags.LOGS); }
    private static boolean saidSomething(MarathonArena a, String part) { return a.oleg.autonomy().said().stream().anyMatch(line -> line.contains(part)); }
    private static int freeSlots(CompanionEntity oleg) {
        int free = 0;
        for (int slot = 0; slot < oleg.getContainerSize(); slot++) if (oleg.getItem(slot).isEmpty()) free++;
        return free;
    }

    /** On, the player stands by for ten minutes: wood and stone up to his stock, within 24 blocks, nothing left lying. */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 13)
    public static void standingByHeKeepsWoodAndStone(GameTestHelper h) {
        var a = arena(h);
        var watch = a.watch;
        a.script
                .order("Будь самостоятельным")
                .check("the mode is on", () -> a.expect(a.oleg.autonomy().enabled(), "Mode not on: " + a.chat.history()))
                .waitUntil("wood up to the stock", () -> logs(a) >= CompanionAutonomy.WOOD_STOCK && !a.oleg.autonomy().running(), 20 * 60 * 5)
                .waitUntil("stone up to the stock", () -> stone(a) >= CompanionAutonomy.STONE_STOCK && !a.oleg.autonomy().running(), 20 * 60 * 6)
                .check("like a friend who keeps stock", () -> {
                    a.expect(a.oleg.autonomy().said().size() <= 1, "Routine work is too chatty: " + a.oleg.autonomy().said());
                    a.expect(a.oleg.getDeedsForAi().contains("Сам, без просьбы"), "Deeds not in the journal as his own: " + a.oleg.getDeedsForAi());
                    a.expect(freeSlots(a.oleg) > 0, "Bag overfull: " + a.oleg.getStoredItemsSummary());
                    // Targets within 24 of the player; standing by one at 24, he is a few blocks farther at most.
                    watch.assertStayedNear(CompanionAutonomy.LEASH + 4);
                    watch.assertNoLongIdle(15);
                    watch.assertNoCircling(40);
                    watch.assertNoRescue();
                    watch.assertNoTeleport();
                    watch.assertNothingLeft();
                })
                .order("Стоп")
                .pause(20 * 90)
                .check("the session stops when asked", () -> {
                    a.expect(!a.oleg.autonomy().running() && !a.oleg.hasActiveWorkOrder(), "Took up a deed after stop: " + a.oleg.getLastTaskResult());
                    watch.assertNoRescue();
                    watch.assertNothingLeft();
                });
        finish(a, "autonomy-stock");
    }

    /**
     * Game 23.10: «делай что хочешь» sent him for a walk, then «займись чем нибудь» twice — and he only ran about: walking, he never
     * took up a deed, and every «займись» started the minute of waiting anew. Asked in words, he comes back and starts at once.
     */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 4)
    public static void askedAfterAWalkHeTakesUpADeedAtOnce(GameTestHelper h) {
        var a = arena(h);
        long[] asked = {0};
        a.script
                .order("Погуляй")
                .check("out for a walk", () -> a.expect(a.oleg.isRoaming(), "Not roaming after «погуляй»"))
                .pause(20 * 20)
                .then("«займись чем нибудь», twice", () -> { asked[0] = h.getTick(); a.chat.say("Займись чем нибудь"); h.runAfterDelay(60, () -> a.chat.say("Займись чем нибудь, че ты просто бегаешь?")); },
                        () -> a.oleg.autonomy().running(), 20 * 45)
                .check("at once, not a minute later", () -> {
                    a.expect(h.getTick() - asked[0] <= 20 * 30, "His deed came " + (h.getTick() - asked[0]) / 20 + " s after the request");
                    a.expect(!a.oleg.isRoaming(), "Still out for a walk");
                    a.expect(a.oleg.autonomy().staysAtWork(), "No independent work area");
                });
        finish(a, "autonomy-after-walk");
    }

    /** Off (as by default): three minutes by the player, he only keeps near. */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 5)
    public static void offHeOnlyKeepsNear(GameTestHelper h) {
        var a = arena(h);
        boolean[] worked = {false};
        h.onEachTick(() -> worked[0] |= a.oleg.hasActiveWorkOrder() || a.oleg.autonomy().running());
        int logsBefore = logs(a);
        a.script
                .pause(20 * 180)
                .check("nothing on his own", () -> {
                    a.expect(!a.oleg.autonomy().enabled(), "The mode is on by default");
                    a.expect(!worked[0], "Worked on his own with the mode off: " + a.oleg.getLastTaskResult());
                    a.expect(logs(a) == logsBefore, "Logs changed: " + logsBefore + " -> " + logs(a));
                    // He only starts after the player past 8 blocks, so at this one tick he may be just beyond them.
                    a.watch.assertWithPlayer(12);
                });
        finish(a, "autonomy-off");
    }

    /** A request in the middle of his deed: the deed ends at once, the request is done, the logs stay with him. */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 8)
    public static void aRequestInTheMiddleComesFirst(GameTestHelper h) {
        var a = arena(h);
        int[] logsAtOrder = {0}, stoneAtOrder = {0};
        long[] orderTick = {0};
        MarathonChat.Said[] said = {null};
        a.script
                .order("Займись чем-нибудь")
                .waitUntil("his deed: two logs in", () -> a.oleg.autonomy().running() && logs(a) >= 2, 20 * 60 * 3)
                .then("«добудь 6 камня»", () -> {
                    logsAtOrder[0] = logs(a); stoneAtOrder[0] = stone(a); orderTick[0] = h.getTick();
                    said[0] = a.chat.say("Олег, добудь 6 камня");
                }, () -> !a.oleg.autonomy().running(), 20 * 3)
                .check("dropped at once", () -> a.expect(h.getTick() - orderTick[0] <= 20, "His deed went on " + (h.getTick() - orderTick[0]) + " ticks after the request"))
                .then("the request done", () -> { }, () -> said[0].done(), 20 * 60 * 4)
                .check("the request done, nothing lost", () -> {
                    a.expect(stone(a) >= stoneAtOrder[0] + 6, "Stone not got: " + stoneAtOrder[0] + " -> " + stone(a) + " || " + a.chat.history());
                    a.expect(logs(a) >= logsAtOrder[0], "Logs lost: " + logsAtOrder[0] + " -> " + logs(a));
                    a.expect(!a.chat.said.getLast().report().contains("Сначала нужно завершить"), "The request waited for his deed: " + a.chat.history());
                })
                // Continuous mode now resumes after five seconds. Check the interrupted job's drops, not a new harvest in flight.
                .order("Выключи самостоятельность")
                .pause(20 * 20)
                .check("nothing left lying", () -> a.watch.assertNothingLeft());
        finish(a, "autonomy-request-first");
    }

    /** Issue 260: after a refused plan no new deed begins for a while; a running one is named and goes on, an order is not held. */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 8)
    public static void afterARefusedPlanHeStartsNothingNew(GameTestHelper h) {
        var a = arena(h);
        long[] quietEnd = {0};
        MarathonChat.Said[] said = {null};
        int[] stoneAtOrder = {0};
        a.script
                .order("Займись чем-нибудь")
                .then("the plan refused before his first deed", () -> {
                    String own = a.oleg.autonomy().planRefused();
                    a.expect(own.isEmpty(), "A deed named with none running: " + own);
                    quietEnd[0] = h.getTick() + CompanionAutonomy.REFUSED_QUIET_TICKS - 20;
                }, () -> a.oleg.autonomy().running() || h.getTick() >= quietEnd[0], CompanionAutonomy.REFUSED_QUIET_TICKS)
                .check("nothing new of his own", () -> a.expect(!a.oleg.autonomy().running(), "A deed right after the refusal: " + a.oleg.autonomy().deedName()))
                .waitUntil("his deed after the quiet", () -> a.oleg.autonomy().running(), 20 * 30)
                .check("the running one named", () -> {
                    String deed = a.oleg.autonomy().deedName(), own = a.oleg.autonomy().planRefused();
                    a.expect(own.contains(deed), "Running «" + deed + "», said: " + own);
                })
                .pause(20)
                .check("and not dropped", () -> a.expect(a.oleg.autonomy().running(), "The refusal ended his running deed"))
                .then("«добудь 6 камня» in the quiet", () -> { stoneAtOrder[0] = stone(a); said[0] = a.chat.say("Олег, добудь 6 камня"); },
                        () -> said[0].done(), 20 * 60 * 4)
                .check("the order done", () -> a.expect(stone(a) >= stoneAtOrder[0] + 6, "Stone not got: " + a.chat.history()));
        finish(a, "autonomy-plan-refused");
    }

    /** «Стоп», then «стой», in the middle of his deed: he stops, and does not take up anything by himself afterwards. */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 12)
    public static void stopAndStayKeepHimFromStartingAgain(GameTestHelper h) {
        var a = arena(h);
        boolean[] started = {false};
        h.onEachTick(() -> started[0] |= a.oleg.autonomy().running());
        a.script
                .order("Будь самостоятельным")
                .waitUntil("his deed", () -> a.oleg.autonomy().running() && logs(a) >= 1, 20 * 60 * 3)
                .then("«стоп»", () -> a.chat.say("Стоп"), () -> !a.oleg.autonomy().running() && !a.oleg.isWorking(), 20 * 3)
                .check("from here on", () -> started[0] = false)
                .pause(20 * 150)
                .check("nothing new after «стоп»", () -> {
                    a.expect(!started[0], "Took up a deed after «стоп»: " + a.oleg.autonomy().said());
                    a.expect(a.oleg.autonomy().held(), "Not held after «стоп»");
                })
                .order("Иди за мной")
                .pause(20 * 10)
                .check("following remains the player's order", () -> a.expect(a.oleg.autonomy().held() && !a.oleg.autonomy().running(), "Autonomy overrode following"))
                .order("Будь самостоятельным")
                .waitUntil("after an order he may again", () -> a.oleg.autonomy().running(), 20 * 60 * 3)
                .then("«стой»", () -> a.chat.say("Стой"), () -> !a.oleg.autonomy().running() && !a.oleg.isWorking(), 20 * 3)
                .check("from here on", () -> started[0] = false)
                .pause(20 * 150)
                .check("nothing new after «стой»", () -> {
                    a.expect(!started[0], "Took up a deed after «стой»: " + a.oleg.autonomy().said());
                    a.expect(!a.oleg.isFollowing(), "«Стой» did not keep him in place");
                    a.watch.assertNothingLeft();
                });
        finish(a, "autonomy-stop-stay");
    }

    /** The player leaves: finish the batch and keep working in the original area, until explicitly called. */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 7)
    public static void thePlayerWalksAwayInTheMiddleOfChopping(GameTestHelper h) {
        var a = arena(h);
        var watch = a.watch;
        long[] workAtLeave = {0};
        BlockPos[] area = {null};
        a.script
                .order("Будь самостоятельным")
                .waitUntil("his chopping", () -> a.oleg.autonomy().running() && a.oleg.autonomy().deedName().contains("дров") && logs(a) >= 1, 20 * 60 * 3)
                .then("the player walks off to the east", () -> { workAtLeave[0] = a.oleg.activeWorkId(); area[0] = a.oleg.autonomy().workArea(); a.walkPlayer(.2, 60, 44, 74, 50, 86, 60); }, a::playerArrived, 20 * 60)
                .waitUntil("the original batch actually succeeds", () -> a.oleg.workResult(workAtLeave[0]) != null, 20 * 180)
                .check("work succeeds while the owner is far away", () -> {
                    a.expect(a.oleg.workResult(workAtLeave[0]) != null && a.oleg.workResult(workAtLeave[0]).success(), "Batch abandoned: " + a.oleg.getLastTaskResult());
                    a.expect(a.toPlayer() > 24, "Chased the owner: " + a.toPlayer());
                    a.expect(area[0].equals(a.oleg.autonomy().workArea()), "Work area moved with the owner");
                    a.expect(!saidSomething(a, "ушёл далеко"), "Still announces abandoning work");
                    watch.assertNoTeleport();
                })
                .waitUntil("another job without being asked", () -> a.oleg.activeWorkId() > workAtLeave[0], 20 * 90)
                .order("Иди за мной")
                .waitUntil("comes when explicitly called", () -> a.toPlayer() < 8, 20 * 120)
                .check("the call pauses independent work", () -> a.expect(a.oleg.autonomy().held(), "Did not keep the follow order"));
        finish(a, "autonomy-player-leaves");
    }

    /**
     * The player's log hut and his chests by him: the bag almost full, he puts his stone with the player's stone (the diamond
     * chest is no home for it), the rest in a chest of his own, then chops for wood — not the hut. Persistent leaves on a log
     * the player set are left alone too.
     */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 12)
    public static void thePlayersHutAndChestAreLeftAlone(GameTestHelper h) {
        var a = arena(h);
        List<BlockPos> hut = hut(a, 51, 43);
        BlockPos planted = planted(a, 45, 36);
        BlockPos playerChest = a.cell(50, a.ground(50, 38), 38);
        h.setBlock(playerChest, Blocks.CHEST);
        var chest = (ChestBlockEntity) h.getBlockEntity(playerChest);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
        // A player's chest that already holds stone takes his surplus stone (#268); the diamond chest does not.
        BlockPos stoneChestPos = a.cell(48, a.ground(48, 38), 38);
        h.setBlock(stoneChestPos, Blocks.CHEST);
        var stoneChest = (ChestBlockEntity) h.getBlockEntity(stoneChestPos);
        stoneChest.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        // Almost full (four slots free): resources over his stock, 4 logs for a chest of his own, his tools.
        a.oleg.setItem(1, new ItemStack(Items.OAK_LOG, 4));
        Item[] junk = {Items.COBBLESTONE, Items.DIRT, Items.GRAVEL, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.FLINT, Items.SAND};
        for (int slot = 2; slot < 27 - CompanionAutonomy.BAG_FREE_SLOTS; slot++) a.oleg.setItem(slot, new ItemStack(junk[slot % junk.length], 64));
        a.script
                .order("Будь самостоятельным")
                .waitUntil("the surplus put away", () -> freeSlots(a.oleg) > CompanionAutonomy.BAG_FREE_SLOTS && !a.oleg.autonomy().running(), 20 * 60 * 5)
                .check("stone with the player's stone, the diamond chest untouched", () -> {
                    a.expect(chest.getItem(0).is(Items.DIAMOND) && chest.getItem(0).getCount() == 3, "The player's chest changed: " + chest.getItem(0));
                    for (int slot = 1; slot < chest.getContainerSize(); slot++) a.expect(chest.getItem(slot).isEmpty(), "Put into the player's chest: " + chest.getItem(slot));
                    var stoneGroup = CompanionSortGroups.of(new ItemStack(Items.COBBLESTONE));
                    int cobble = 0;
                    for (int slot = 0; slot < stoneChest.getContainerSize(); slot++) {
                        ItemStack in = stoneChest.getItem(slot);
                        a.expect(in.isEmpty() || CompanionSortGroups.of(in) == stoneGroup, "Not of the stone group in the player's stone chest: " + in);
                        if (in.is(Items.COBBLESTONE)) cobble += in.getCount();
                    }
                    a.expect(cobble > 5, "His surplus stone not put with the player's stone: " + cobble);
                    a.expect(freeSlots(a.oleg) > CompanionAutonomy.BAG_FREE_SLOTS, "Bag still full: " + a.oleg.getStoredItemsSummary());
                    a.expect(stone(a) >= CompanionAutonomy.STONE_STOCK, "Kept stone not kept: " + stone(a));
                })
                .waitUntil("wood chopped", () -> logs(a) >= 16 && !a.oleg.autonomy().running(), 20 * 60 * 5)
                .check("the hut and the planted log stand", () -> {
                    for (BlockPos pos : hut) a.expect(!h.getBlockState(pos).isAir(), "The player's hut was broken at " + pos);
                    a.expect(h.getBlockState(planted).is(net.minecraft.tags.BlockTags.LOGS), "The player's planted log was chopped");
                    a.watch.assertNothingLeft();
                });
        finish(a, "autonomy-players-things");
    }

    /**
     * #268, «и сундук»: on his own he puts his surplus stone with the player's stone, not in a new chest. The player's chest
     * that already keeps the group is the home; it is remembered as seen, not as his own, and no new chest is placed.
     */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 5)
    public static void onHisOwnHeStoresWithThePlayersChestOfTheSameGroup(GameTestHelper h) {
        var a = arena(h);
        BlockPos playerChestPos = a.cell(50, a.ground(50, 38), 38);
        h.setBlock(playerChestPos, Blocks.CHEST);
        var playerChest = (ChestBlockEntity) h.getBlockEntity(playerChestPos);
        playerChest.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        fillBag(a.oleg, Items.COBBLESTONE, Items.DIRT, Items.GRAVEL, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.SAND);
        int chestsBefore = chestsNear(h, playerChestPos, 12);
        a.script
                .order("Будь самостоятельным")
                .waitUntil("the surplus put away", () -> freeSlots(a.oleg) > CompanionAutonomy.BAG_FREE_SLOTS && !a.oleg.autonomy().running(), 20 * 60 * 4)
                .check("in the player's chest of the stone group, no new chest", () -> {
                    int cobble = inChest(playerChest, Items.COBBLESTONE);
                    a.expect(cobble > 5, "His surplus stone not put with the player's stone: " + cobble);
                    for (int slot = 0; slot < playerChest.getContainerSize(); slot++) {
                        ItemStack in = playerChest.getItem(slot);
                        a.expect(in.isEmpty() || CompanionSortGroups.of(in) == CompanionSortGroups.Group.STONE,
                                "Not of the stone group in the player's chest: " + in);
                    }
                    a.expect(chestsNear(h, playerChestPos, 12) == chestsBefore, "A new chest was placed: " + chestsNear(h, playerChestPos, 12));
                    a.expect(freeSlots(a.oleg) > CompanionAutonomy.BAG_FREE_SLOTS, "Bag still full: " + a.oleg.getStoredItemsSummary());
                    String places = a.oleg.getPlacesForAi();
                    String dim = h.getLevel().dimension().location().toString();
                    BlockPos world = h.absolutePos(playerChestPos);
                    a.expect(places.contains("minecraft:chest на " + world.toShortString() + " в " + dim + " (видел)"),
                            "The player's chest is not remembered as seen: " + places);
                    a.expect(!places.contains("minecraft:chest на " + world.toShortString() + " в " + dim + " (поставил)"),
                            "The player's chest became his own: " + places);
                });
        finish(a, "autonomy-store-player-stone");
    }

    /**
     * «Класть в сундуки игрока» off: his things go into his own chests only, as before #268; the player's chest of the same
     * group is left as it was.
     */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 5)
    public static void switchedOffHeLeavesThePlayersChestOfTheSameGroup(GameTestHelper h) {
        var a = arena(h);
        a.oleg.autonomy().setStoresInPlayersChests(false);
        BlockPos playerChestPos = a.cell(50, a.ground(50, 38), 38);
        h.setBlock(playerChestPos, Blocks.CHEST);
        var playerChest = (ChestBlockEntity) h.getBlockEntity(playerChestPos);
        playerChest.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        fillBag(a.oleg, Items.COBBLESTONE, Items.DIRT, Items.GRAVEL, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.SAND);
        a.script
                .order("Будь самостоятельным")
                .waitUntil("the surplus put away", () -> freeSlots(a.oleg) > CompanionAutonomy.BAG_FREE_SLOTS && !a.oleg.autonomy().running(), 20 * 60 * 4)
                .check("the player's chest untouched", () -> {
                    a.expect(playerChest.getItem(0).is(Items.COBBLESTONE) && playerChest.getItem(0).getCount() == 5,
                            "The player's chest changed: " + playerChest.getItem(0));
                    for (int slot = 1; slot < playerChest.getContainerSize(); slot++)
                        a.expect(playerChest.getItem(slot).isEmpty(), "Put into the player's chest: " + playerChest.getItem(slot));
                });
        finish(a, "autonomy-store-players-chest-off");
    }

    /**
     * #268: the player's diamond chest is no home for his coal, copper and redstone — the ore group is the same, but precious
     * stones are kept apart from bulk ore. He uses his own chest, and the diamond chest is untouched.
     */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 5)
    public static void thePlayersDiamondChestIsNoHomeForBulkOre(GameTestHelper h) {
        var a = arena(h);
        BlockPos playerChestPos = a.cell(48, a.ground(48, 38), 38);
        h.setBlock(playerChestPos, Blocks.CHEST);
        var playerChest = (ChestBlockEntity) h.getBlockEntity(playerChestPos);
        playerChest.setItem(0, new ItemStack(Items.DIAMOND, 3));
        BlockPos ownChestPos = a.cell(52, a.ground(52, 38), 38);
        h.setBlock(ownChestPos, Blocks.CHEST);
        var ownChest = (ChestBlockEntity) h.getBlockEntity(ownChestPos);
        a.oleg.rememberPlaced(h.absolutePos(ownChestPos));
        fillBag(a.oleg, Items.COAL, Items.COPPER_INGOT, Items.REDSTONE, Items.COBBLESTONE, Items.DIRT, Items.GRAVEL, Items.ANDESITE);
        int chestsBefore = chestsNear(h, playerChestPos, 12);
        a.script
                .order("Будь самостоятельным")
                .waitUntil("the surplus put away", () -> freeSlots(a.oleg) > CompanionAutonomy.BAG_FREE_SLOTS && !a.oleg.autonomy().running(), 20 * 60 * 4)
                .check("bulk ore in his own chest, the diamond chest untouched", () -> {
                    a.expect(playerChest.getItem(0).is(Items.DIAMOND) && playerChest.getItem(0).getCount() == 3,
                            "The player's diamond chest changed: " + playerChest.getItem(0));
                    for (int slot = 1; slot < playerChest.getContainerSize(); slot++)
                        a.expect(playerChest.getItem(slot).isEmpty(), "Put into the player's diamond chest: " + playerChest.getItem(slot));
                    a.expect(inChest(ownChest, Items.COAL) > 0, "Coal not in his own chest");
                    a.expect(inChest(ownChest, Items.COPPER_INGOT) > 0, "Copper not in his own chest");
                    a.expect(inChest(ownChest, Items.REDSTONE) > 0, "Redstone not in his own chest");
                    a.expect(chestsNear(h, playerChestPos, 12) == chestsBefore, "A new chest was placed: " + chestsNear(h, playerChestPos, 12));
                    a.expect(freeSlots(a.oleg) > CompanionAutonomy.BAG_FREE_SLOTS, "Bag still full: " + a.oleg.getStoredItemsSummary());
                });
        finish(a, "autonomy-store-own-ore");
    }

    /** No player's chest by him: the old way, his surplus goes into his own chest, and no new chest is placed. */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 5)
    public static void withoutAPlayersChestHeStoresInHisOwn(GameTestHelper h) {
        var a = arena(h);
        BlockPos ownChestPos = a.cell(50, a.ground(50, 38), 38);
        h.setBlock(ownChestPos, Blocks.CHEST);
        var ownChest = (ChestBlockEntity) h.getBlockEntity(ownChestPos);
        a.oleg.rememberPlaced(h.absolutePos(ownChestPos));
        fillBag(a.oleg, Items.COBBLESTONE, Items.DIRT, Items.GRAVEL, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.SAND);
        int chestsBefore = chestsNear(h, ownChestPos, 12);
        a.script
                .order("Будь самостоятельным")
                .waitUntil("the surplus put away", () -> freeSlots(a.oleg) > CompanionAutonomy.BAG_FREE_SLOTS && !a.oleg.autonomy().running(), 20 * 60 * 4)
                .check("in his own chest as before", () -> {
                    a.expect(inChest(ownChest, Items.COBBLESTONE) > 0, "Stone not in his own chest");
                    a.expect(chestsNear(h, ownChestPos, 12) == chestsBefore, "A new chest was placed: " + chestsNear(h, ownChestPos, 12));
                    a.expect(freeSlots(a.oleg) > CompanionAutonomy.BAG_FREE_SLOTS, "Bag still full: " + a.oleg.getStoredItemsSummary());
                });
        finish(a, "autonomy-store-own-only");
    }

    /**
     * #328 bug 1 guard: the player's full chests are no supply. With an empty bag he still chops wood, and their counts do not change.
     */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 5)
    public static void aFullPlayersChestDoesNotStopHisGathering(GameTestHelper h) {
        var a = arena(h);
        BlockPos stockPos = a.cell(50, a.ground(50, 38), 38);
        h.setBlock(stockPos, Blocks.CHEST);
        var stock = (ChestBlockEntity) h.getBlockEntity(stockPos);
        for (int slot = 0; slot < CompanionAutonomy.STONE_RESERVE / 64; slot++) stock.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        for (int slot = 0; slot < CompanionAutonomy.WOOD_RESERVE / 64; slot++) stock.setItem(CompanionAutonomy.STONE_RESERVE / 64 + slot, new ItemStack(Items.OAK_LOG, 64));
        int stoneBefore = inChest(stock, Items.COBBLESTONE), logsBefore = inChest(stock, Items.OAK_LOG);
        int collectedBefore = a.oleg.planProgress("gather_wood");
        a.script
                .order("Будь самостоятельным")
                .waitUntil("he still chops", () -> logs(a) > 0 && !a.oleg.autonomy().running(), 20 * 60 * 4)
                .check("the player's stock did not stop him", () -> {
                    a.expect(a.oleg.planProgress("gather_wood") > collectedBefore,
                            "Wood not gathered over the player's stock: " + a.oleg.planProgress("gather_wood"));
                    a.expect(logs(a) > 0, "No logs with him: " + a.oleg.getStoredItemsSummary());
                    a.expect(inChest(stock, Items.COBBLESTONE) == stoneBefore, "The player's stone changed: " + inChest(stock, Items.COBBLESTONE));
                    a.expect(inChest(stock, Items.OAK_LOG) == logsBefore, "The player's logs changed: " + inChest(stock, Items.OAK_LOG));
                });
        finish(a, "autonomy-reserve-own-only");
    }

    /** #268: taking on his own still reads only his own chests; the player's chest of logs is not touched though it is nearer. */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 5)
    public static void takingOnHisOwnIgnoresThePlayersChest(GameTestHelper h) {
        var a = arena(h);
        BlockPos playerChestPos = a.cell(48, a.ground(48, 38), 38);
        h.setBlock(playerChestPos, Blocks.CHEST);
        var playerChest = (ChestBlockEntity) h.getBlockEntity(playerChestPos);
        playerChest.setItem(0, new ItemStack(Items.OAK_LOG, 16));
        BlockPos ownChestPos = a.cell(52, a.ground(52, 38), 38);
        h.setBlock(ownChestPos, Blocks.CHEST);
        var ownChest = (ChestBlockEntity) h.getBlockEntity(ownChestPos);
        ownChest.setItem(0, new ItemStack(Items.OAK_LOG, 16));
        a.oleg.rememberPlaced(h.absolutePos(ownChestPos));
        a.script
                .order("Будь самостоятельным")
                .waitUntil("his own logs taken", () -> logs(a) >= 8 && !a.oleg.autonomy().running(), 20 * 60 * 4)
                .check("the player's chest untouched", () -> {
                    a.expect(inChest(playerChest, Items.OAK_LOG) == 16, "Took from the player's chest: " + inChest(playerChest, Items.OAK_LOG));
                    a.expect(inChest(ownChest, Items.OAK_LOG) == 8, "Not taken from his own chest: " + inChest(ownChest, Items.OAK_LOG));
                    a.expect(logs(a) == 8, "Logs with him: " + logs(a));
                });
        finish(a, "autonomy-take-own-only");
    }

    private static int chestsNear(GameTestHelper h, BlockPos center, int radius) {
        int count = 0;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-radius, -4, -radius), center.offset(radius, 4, radius)))
            if (h.getBlockState(pos).is(Blocks.CHEST)) count++;
        return count;
    }

    private static int inChest(ChestBlockEntity chest, Item item) {
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++)
            if (chest.getItem(slot).is(item)) count += chest.getItem(slot).getCount();
        return count;
    }

    /** A nearly full bag (four slots free), all of the given kinds: a surplus store is the next deed. */
    private static void fillBag(CompanionEntity oleg, Item... items) {
        for (int slot = 1; slot < 27 - CompanionAutonomy.BAG_FREE_SLOTS; slot++)
            oleg.setItem(slot, new ItemStack(items[slot % items.length], 64));
    }

    /** A log hut of the player: oak log corners three high, planks between, a plank roof (on a levelled floor). */
    private static List<BlockPos> hut(MarathonArena a, int x0, int z0) {
        int y = a.ground(x0 + 1, z0 + 1);
        List<BlockPos> blocks = new ArrayList<>();
        for (int x = x0; x <= x0 + 3; x++) for (int z = z0; z <= z0 + 3; z++) {
            for (int dy = -3; dy < 0; dy++) a.h.setBlock(a.cell(x, y + dy, z), Blocks.DIRT);
            for (int dy = 0; dy <= 5; dy++) a.h.setBlock(a.cell(x, y + dy, z), Blocks.AIR);
            boolean corner = (x == x0 || x == x0 + 3) && (z == z0 || z == z0 + 3), wall = x == x0 || x == x0 + 3 || z == z0 || z == z0 + 3;
            for (int dy = 0; dy < 3; dy++) if (wall) { BlockPos pos = a.cell(x, y + dy, z); a.h.setBlock(pos, corner ? Blocks.OAK_LOG : Blocks.OAK_PLANKS); blocks.add(pos); }
            BlockPos roof = a.cell(x, y + 3, z); a.h.setBlock(roof, Blocks.OAK_PLANKS); blocks.add(roof);
        }
        return blocks;
    }

    /** A log the player set among leaves he placed (persistent), nothing crafted by it. */
    private static BlockPos planted(MarathonArena a, int x, int z) {
        int y = a.ground(x, z);
        BlockPos log = a.cell(x, y, z);
        a.h.setBlock(log, Blocks.OAK_LOG);
        var leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
        a.h.setBlock(a.cell(x, y + 1, z), leaves);
        a.h.setBlock(a.cell(x + 1, y, z), leaves);
        return log;
    }

    @GameTest(template = "marathon_valley", batch = "autonomy_cover_now", timeoutTicks = 100)
    public static void heDescribesTheCoverHeIsGivingNow(GameTestHelper h) {
        var a = arena(h);
        a.script.check("cover while a deed waits", () -> {
            var zombie = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, a.at(PLAYER_X + 4, PLAYER_Z));
            zombie.setNoAi(true);
            zombie.setTarget(a.player);
            var mode = a.oleg.autonomy();
            mode.setEnabled(true);
            String nearby = mode.setEnabled(true).message();
            a.expect(nearby.equals("Рядом монстры — прикрываю тебя, делом займусь потом."), "Nearby: " + nearby);
            a.player.setLastHurtByMob(zombie);
            String fighting = mode.setEnabled(true).message();
            a.expect(fighting.equals("Ты в бою — прикрываю тебя, делом займусь потом."), "Fighting: " + fighting);
            a.expect(!mode.running(), "Started a deed during the fight");
            zombie.discard();
        });
        finish(a, "autonomy-cover-now");
    }

    /** Safe work can continue through the night; an actual nearby monster pauses it. */
    @GameTest(template = "marathon_valley", batch = "autonomy_night", timeoutTicks = 20 * 60 * 8)
    public static void nightOrAMonsterKeepsHimByThePlayer(GameTestHelper h) {
        var a = arena(h);
        boolean[] started = {false};
        h.onEachTick(() -> started[0] |= a.oleg.autonomy().running());
        net.minecraft.world.entity.monster.Zombie[] zombie = {null};
        // The whole test server shares the clock: set back at the end, as the marathon's night test does.
        long clock = h.getLevel().getDayTime();
        a.script
                .then("night, a zombie in a glass cage by the player", () -> {
                    h.getLevel().setDayTime(18000);
                    int x = PLAYER_X + 9, z = PLAYER_Z, y = a.ground(x, z);
                    zombie[0] = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, a.at(x, z));
                    zombie[0].setNoAi(true); zombie[0].setPersistenceRequired();
                    zombie[0].setInvulnerable(true); zombie[0].setTarget(a.player);
                    zombie[0].setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
                }, () -> true, 20)
                .order("Будь самостоятельным")
                .waitUntil("he explains the actual danger", () -> saidSomething(a, "Рядом монстры"), 20 * 10)
                .pause(20 * 100)
                .check("no deed with a monster by the player", () -> a.expect(!started[0], "Took up a deed with a zombie by the player: " + a.oleg.autonomy().said()))
                .then("the zombie gone", () -> zombie[0].discard(), () -> true, 20)
                .waitUntil("then his deed, still at night", () -> started[0], 20 * 60 * 2)
                .then("another monster interrupts his deed", () -> {
                    zombie[0] = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, a.at(PLAYER_X + 9, PLAYER_Z));
                    zombie[0].setNoAi(true); zombie[0].setPersistenceRequired();
                    zombie[0].setInvulnerable(true); zombie[0].setTarget(a.player);
                }, () -> !a.oleg.autonomy().running(), 20 * 3)
                .check("protection takes priority", () -> a.expect(saidSomething(a, "Рядом монстры"), "Did not explain the interruption"))
                .then("safe again", () -> zombie[0].discard(), () -> true, 20)
                .waitUntil("work resumes without a request", () -> a.oleg.autonomy().running(), 20 * 90)
                .order("Стоп")
                .check("all the while by the player", () -> { a.watch.assertNothingLeft(); h.getLevel().setDayTime(clock); });
        finish(a, "autonomy-night-monster");
    }

    /**
     * PEACE: an enderman and a zombified piglin that leave the player alone are no danger he would fight, so his deed starts and goes on
     * with them five blocks off; once the piglin turns on the player it is a danger again, and the deed waits. Nor is a zombie villager
     * held in a boat for a cure, though it is always after the player: he does not fight that one, and would wait for ever.
     */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 5)
    public static void peacefulMobsDoNotKeepHimFromHisDeed(GameTestHelper h) {
        var a = arena(h);
        boolean[] started = {false};
        h.onEachTick(() -> started[0] |= a.oleg.autonomy().running());
        net.minecraft.world.entity.Mob[] calm = new net.minecraft.world.entity.Mob[3];
        a.script
                .then("an enderman and a zombified piglin by the player", () -> {
                    calm[0] = h.spawn(net.minecraft.world.entity.EntityType.ENDERMAN, a.at(PLAYER_X + 5, PLAYER_Z));
                    calm[1] = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIFIED_PIGLIN, a.at(PLAYER_X, PLAYER_Z + 5));
                    calm[2] = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE_VILLAGER, a.at(PLAYER_X - 5, PLAYER_Z));
                    calm[2].startRiding(h.spawn(net.minecraft.world.entity.EntityType.BOAT, a.at(PLAYER_X - 5, PLAYER_Z)), true);
                    calm[2].setTarget(a.player);
                    for (var mob : calm) { mob.setNoAi(true); mob.setPersistenceRequired(); mob.setInvulnerable(true); }
                }, () -> true, 20)
                .order("Будь самостоятельным")
                .waitUntil("his deed starts beside them", () -> started[0], 20 * 60 * 2)
                .check("no word of monsters", () -> a.expect(!saidSomething(a, "Рядом монстры"), "Peaceful mobs were a danger: " + a.oleg.autonomy().said()))
                .then("the piglin turns on the player", () -> calm[1].setTarget(a.player), () -> !a.oleg.autonomy().running(), 20 * 5)
                .check("a provoked one is a danger", () -> a.expect(saidSomething(a, "Рядом монстры"), "Did not explain the interruption"))
                .then("gone", () -> { calm[2].getVehicle().discard(); for (var mob : calm) mob.discard(); }, () -> true, 20)
                .order("Стоп")
                .check("all the while by the player", () -> a.watch.assertNothingLeft());
        finish(a, "autonomy-peaceful-mobs");
    }

    /** Leaving the world in the middle of his deed: the mode is remembered, the same Oleg with the logs, no second one. */
    @GameTest(template = "marathon_valley", batch = "autonomy", timeoutTicks = 20 * 60 * 9)
    public static void leavingTheWorldInTheMiddleOfHisDeed(GameTestHelper h) {
        var a = arena(h);
        int[] logsBefore = {0};
        java.util.UUID id = a.oleg.getUUID();
        a.script
                .order("Будь самостоятельным")
                .waitUntil("his deed: three logs in", () -> a.oleg.autonomy().running() && logs(a) >= 3, 20 * 60 * 3)
                .then("leave and come back", () -> { logsBefore[0] = logs(a); a.reload(() -> { }); },
                        () -> a.oleg.getUUID().equals(id) && !a.oleg.isRemoved() && a.oleg.tickCount > 5, 20 * 5)
                .check("the same Oleg, the mode on", () -> {
                    a.expect(a.oleg.autonomy().enabled(), "The mode was forgotten");
                    a.expect(logs(a) >= logsBefore[0], "Logs after reload: " + logsBefore[0] + " -> " + logs(a));
                    long companions = h.getLevel().getEntitiesOfClass(CompanionEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(BlockPos.ZERO)).inflate(200)).stream()
                            .filter(c -> c.isAlive() && a.player.getUUID().equals(c.getOwnerId())).count();
                    a.expect(companions == 1, "Companions after reload: " + companions);
                })
                .waitUntil("his deed again after a while", () -> a.oleg.autonomy().running(), 20 * 60 * 3)
                .waitUntil("wood up to the stock", () -> logs(a) >= CompanionAutonomy.WOOD_STOCK && !a.oleg.autonomy().running(), 20 * 60 * 3)
                .check("nothing of it lying", () -> a.watch.assertNothingLeft());
        finish(a, "autonomy-reload");
    }

    /** A world from before the mode: no field in his save — he loads, everything with him, the mode off. The phrases switch it. */
    @GameTest(template = "empty")
    public static void anOldWorldLoadsWithTheModeOff(GameTestHelper h) {
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 2, 2, 2);
        oleg.setItem(0, new ItemStack(Items.OAK_LOG, 5));
        oleg.autonomy().setEnabled(true);
        CompoundTag saved = new CompoundTag();
        oleg.saveWithoutId(saved);
        h.assertTrue(saved.getBoolean("Autonomy"), "The mode is not saved");
        BlockPos workArea = oleg.autonomy().workArea();
        saved.remove("Autonomy"); saved.remove("AutonomyHeld");
        saved.remove("AutonomyArea"); saved.remove("AutonomyDimension");
        CompanionEntity old = AICompanionMod.COMPANION.get().create(h.getLevel());
        old.load(saved);
        h.assertTrue(!old.autonomy().enabled() && !old.autonomy().held(), "An old world without the field is not off");
        h.assertTrue(MarathonArena.count(old, Items.OAK_LOG) == 5, "The bag of an old world not loaded");
        CompoundTag on = new CompoundTag();
        oleg.saveWithoutId(on);
        CompanionEntity again = AICompanionMod.COMPANION.get().create(h.getLevel());
        again.load(on);
        h.assertTrue(again.autonomy().enabled(), "The mode is not loaded");
        h.assertTrue(workArea.equals(again.autonomy().workArea()), "Workplace not loaded");
        on.remove("AutonomyArea"); on.remove("AutonomyDimension");
        again.load(on);
        h.assertTrue(again.autonomy().enabled() && again.autonomy().workArea() == null, "Previous autonomy save is incompatible");
        h.assertTrue(!CompanionLocalCommands.cancelsPlans("companion autonomy on"), "The mode switch drops the player's plans");
        h.assertTrue(!dev.aicompanion.client.CompanionPlanCodec.ACTIONS.contains("autonomy"), "The model's plan got a new action");
        h.succeed();
    }
}
