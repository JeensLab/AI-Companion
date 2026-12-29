package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionAgendaDiamonds;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A long goal taken up again: what it remembers of a death, of the diamonds given up, and of itself once put aside. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAgendaContinueTests {
    private CompanionAgendaContinueTests() { }

    @AfterBatch(batch = "agenda_continue") public static void after(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** He fetched his things while the goal was held: the goal taken up again does not say they are still lying there. */
    @GameTest(template = "tall_tree", batch = "agenda_continue", timeoutTicks = 3000)
    public static void thingsFetchedWhileHeldAreNotReportedLost(GameTestHelper h) {
        var player = CompanionAgendaDeathTests.survivalPlayer(h);
        var first = bench(h, player);
        first.setItem(0, new ItemStack(Items.IRON_INGOT, 29)); first.setItem(1, new ItemStack(Items.STICK, 3));
        CompanionAgendaDeathTests.start(h, player);
        order(h, player, "follow");
        first.kill();
        boolean[] resumed = {false};
        h.onEachTick(() -> {
            var c = CompanionEvents.getOwnedCompanion(player);
            if (resumed[0] || c == null || c == first || !"Забрал свои вещи.".equals(c.deathTrip.lastLine())) return;
            order(h, player, "goal_resume");
            resumed[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(resumed[0], "He never fetched his things");
            var goal = goal(h, player);
            h.assertTrue(goal.state() == CompanionAgenda.State.COMPLETED, "Goal incomplete: " + goal.state() + " " + goal.reason());
            var said = CompanionEvents.getOwnedCompanion(player).autonomy().said();
            h.assertTrue(said.stream().noneMatch(line -> line.contains("Мои вещи остались там")), "Said lost after he had them: " + said);
        });
    }

    /** Settled for iron, then given the diamonds: the gear is made of them with no word said. */
    @GameTest(template = "tall_tree", batch = "agenda_continue", timeoutTicks = 3000)
    public static void diamondsGivenAfterTheFallbackAreUsed(GameTestHelper h) {
        var player = CompanionAgendaDeathTests.survivalPlayer(h);
        var c = bench(h, player);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE)); c.setItem(1, new ItemStack(Items.DIAMOND, 29)); c.setItem(2, new ItemStack(Items.STICK, 3));
        start(h, player, "gear_up", 2);
        goal(h, player).settleForIron();
        h.succeedWhen(() -> {
            var goal = goal(h, player);
            h.assertTrue(goal.state() == CompanionAgenda.State.COMPLETED, "Goal incomplete: " + goal.state() + " " + goal.reason());
            Item[] armor = {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS};
            EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
            for (int i = 0; i < slots.length; i++) h.assertTrue(c.getItemBySlot(slots[i]).is(armor[i]), "Not worn: " + armor[i]);
            h.assertTrue(!goal.fallback(), "Still called iron");
        });
    }

    /** Asked for again, the goal put aside is that goal and not a second one, with another goal under way or without. */
    @GameTest(template = "tall_tree", batch = "agenda_continue", timeoutTicks = 100)
    public static void askingForTheDeferredGoalTakesItUp(GameTestHelper h) {
        var player = CompanionAgendaDeathTests.survivalPlayer(h);
        bench(h, player);
        var server = h.getLevel().getServer();
        CompanionAgendaDeathTests.start(h, player);
        var parked = goal(h, player);
        order(h, player, "goal_defer");
        CompanionAgendaDeathTests.start(h, player);
        h.assertTrue(goal(h, player) == parked && CompanionAgendaData.get(server).deferred(player.getUUID()) == null, "A second copy of the deferred goal");
        order(h, player, "goal_defer");
        start(h, player, "defeat_ender_dragon", 1);
        var taken = CompanionEvents.executeAction(player, "pursue_goal", "gear_up", 1);
        var deferred = CompanionAgendaData.get(server).deferred(player.getUUID());
        h.assertTrue(goal(h, player) == parked && parked.state() == CompanionAgenda.State.ACTIVE, "The deferred goal was not taken up: " + taken.message());
        h.assertTrue(deferred != null && deferred.playbook().equals("defeat_ender_dragon") && !taken.message().contains("больше не помню"), "The other goal was not put aside: " + taken.message());
        h.succeed();
    }

    /** Three diamonds are not the gear: the iron almost made is finished, with no diamond pickaxe and no second search. */
    @GameTest(template = "tall_tree", batch = "agenda_continue", timeoutTicks = 3000)
    public static void aFewDiamondsDoNotDropTheIronAlmostMade(GameTestHelper h) {
        var player = CompanionAgendaDeathTests.survivalPlayer(h);
        var c = ironBut(h, bench(h, player), 3);
        c.setItem(2, new ItemStack(Items.IRON_INGOT, 4)); c.setItem(3, new ItemStack(Items.DIAMOND, 3));
        start(h, player, "gear_up", 2);
        goal(h, player).settleForIron();
        h.succeedWhen(() -> {
            var goal = goal(h, player);
            h.assertTrue(goal.state() == CompanionAgenda.State.COMPLETED, "Goal incomplete: " + goal.state() + " " + goal.reason());
            h.assertTrue(goal.fallback() && CompanionAgendaTests.count(c, Items.DIAMOND) == 3, "The diamonds were taken for a part of the gear");
            h.assertTrue(c.autonomy().said().stream().noneMatch(line -> line.contains("Алмазов добыть не вышло")), "Searched again: " + c.autonomy().said());
        });
    }

    /** The obsidian of the dragon goal: three diamonds make the pickaxe it wants, and the rest of the gear stays iron. */
    @GameTest(template = "tall_tree", batch = "agenda_continue", timeoutTicks = 3000)
    public static void threeDiamondsMakeThePickaxeForTheObsidian(GameTestHelper h) {
        var player = CompanionAgendaDeathTests.survivalPlayer(h);
        var c = ironBut(h, bench(h, player), 4);
        ItemStack[] bag = {new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.COOKED_BEEF, 16), new ItemStack(Items.COBBLESTONE, 64),
                new ItemStack(Items.FLINT_AND_STEEL), new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.OBSIDIAN, 9)};
        for (int i = 0; i < bag.length; i++) c.setItem(2 + i, bag[i]);
        for (int z = 15; z <= 17; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.OBSIDIAN);
        start(h, player, "defeat_ender_dragon", 1);
        goal(h, player).settleForIron();
        h.succeedWhen(() -> {
            h.assertTrue(CompanionAgendaTests.count(c, Items.OBSIDIAN) >= 10, "No obsidian: " + goal(h, player).state() + " " + goal(h, player).reason());
            h.assertTrue(CompanionAgendaTests.count(c, Items.DIAMOND_PICKAXE) == 1 && goal(h, player).fallback(), "Not the pickaxe alone");
        });
    }

    /** The diamonds of the deferred goal are with the player already: asked again, they are mined again. */
    @GameTest(template = "tall_tree", batch = "agenda_continue", timeoutTicks = 100)
    public static void aDeliveredDeferredGoalIsNotTakenForANewRequest(GameTestHelper h) {
        var player = CompanionAgendaDeathTests.survivalPlayer(h);
        var c = bench(h, player);
        start(h, player, "find_diamonds", 3);
        var old = goal(h, player);
        order(h, player, "follow");
        c.setItem(0, ItemStack.EMPTY);
        CompanionAgendaDiamonds.takenByHand(c, player.getUUID(), 3);
        order(h, player, "goal_defer");
        start(h, player, "find_diamonds", 3);
        h.assertTrue(goal(h, player) != old && goal(h, player).state() == CompanionAgenda.State.ACTIVE, "The delivered goal was taken up again");
        h.assertTrue(CompanionAgendaData.get(h.getLevel().getServer()).deferred(player.getUUID()) == null, "The delivered goal is still put aside");
        h.succeed();
    }

    /** The iron pickaxe and sword in the bag, the sticks of one more pickaxe, and the first {@code pieces} of armour on. */
    private static CompanionEntity ironBut(GameTestHelper h, CompanionEntity c, int pieces) {
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE)); c.setItem(1, new ItemStack(Items.IRON_SWORD)); c.setItem(9, new ItemStack(Items.STICK, 2));
        Item[] armor = {Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS};
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < pieces; i++) c.setItemSlot(slots[i], new ItemStack(armor[i]));
        return c;
    }

    private static CompanionEntity bench(GameTestHelper h, ServerPlayer player) {
        var c = CompanionAgendaDeathTests.body(h, player);
        h.setBlock(new BlockPos(17, 1, 16), Blocks.CRAFTING_TABLE);
        return c;
    }

    private static CompanionAgendaData.Goal goal(GameTestHelper h, ServerPlayer player) {
        return CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
    }

    private static void start(GameTestHelper h, ServerPlayer player, String id, int tier) {
        var result = CompanionEvents.executeAction(player, "pursue_goal", id, tier);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
    }

    private static void order(GameTestHelper h, ServerPlayer player, String action) {
        var result = CompanionEvents.executeAction(player, action, "", 1);
        h.assertTrue(result.success(), action + " refused: " + result.message());
    }
}
