package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** #274: a stage of a long goal that does not come off without the player is put aside, and the goal goes on with what does not wait for it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGoalDetourTests {
    private static final String FLINT = "stock:flint_and_steel", BUCKET = "stock:water_bucket";

    @AfterBatch(batch = "goal_detour")
    public static void after(ServerLevel level) {
        for (var owner : CompanionAgendaData.get(level.getServer()).owners()) CompanionAgendaData.get(level.getServer()).setActive(owner, null);
        CompanionAgenda.stop();
    }

    /** The scene of the ticket: no gravel anywhere. The bucket does not wait for the flint and steel, and one phrase says so. */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 3000)
    public static void noGravelPutsTheFlintAsideAndTheBucketIsMade(GameTestHelper h) {
        var f = scene(h); water(h);
        f.start("defeat_ender_dragon", 0);
        h.succeedWhen(() -> {
            h.assertTrue(f.count(Items.WATER_BUCKET) == 1, "No bucket: " + f.state());
            h.assertTrue(f.goal().state() != CompanionAgenda.State.BLOCKED, "The goal stopped: " + f.state());
            h.assertTrue(f.count(Items.FLINT_AND_STEEL) == 0, "A flint and steel out of nothing");
            h.assertTrue(f.said("Пока отложу") == 1, "Not said once: " + f.lines);
            h.assertTrue(f.said("загвоздка") == 0, "Stopped for the player: " + f.lines);
        });
    }

    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 3000)
    public static void flintInTheBagBringsBackThePutAsideStage(GameTestHelper h) {
        var f = scene(h); water(h);
        f.start("defeat_ender_dragon", 0);
        boolean[] given = {false};
        h.onEachTick(() -> {
            if (!given[0] && f.said("Пока отложу") == 1) { given[0] = true; f.c.setItem(10, new ItemStack(Items.FLINT)); }
        });
        h.succeedWhen(() -> {
            h.assertTrue(given[0] && f.count(Items.FLINT_AND_STEEL) == 1, "The flint and steel was not made: " + f.state());
            h.assertTrue(f.said("Пока отложу") == 1, "Said twice: " + f.lines);
        });
    }

    /** Neither gravel nor water: each is tried again once, and only then the goal stops and names both. «Продолжай» starts over. */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 4000)
    public static void whenNothingElseIsLeftTheGoalNamesWhatItLacks(GameTestHelper h) {
        var f = scene(h);
        f.c.setItem(8, new ItemStack(Items.BOW)); f.c.setItem(9, new ItemStack(Items.ARROW, 64));
        f.start("defeat_ender_dragon", 0);
        h.succeedWhen(() -> {
            var goal = f.goal();
            h.assertTrue(goal.state() == CompanionAgenda.State.BLOCKED, "Still going: " + f.state());
            h.assertTrue(goal.reason().contains("огниво") && goal.reason().contains("ведро воды"), "Not both named: " + goal.reason());
            h.assertTrue(goal.reason().length() <= 200, "Too long: " + goal.reason().length());
            h.assertTrue(f.said("загвоздка") == 1, "Not said once: " + f.lines);
            h.assertTrue(CompanionEvents.executeAction(f.p, "goal_resume", "", 1).success(), "Not resumed");
            h.assertTrue(goal.state() == CompanionAgenda.State.ACTIVE && goal.aside.isEmpty() && goal.counter(FLINT)[1] == 0 && goal.counter(BUCKET)[1] == 0,
                    "The marks stayed: " + goal.aside.keySet());
        });
    }

    /** The portal wants the flint and steel: it is not begun without one, though everything else it takes is in the bag. */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 2000)
    public static void thePortalIsNotBegunWithoutTheFlintAndSteel(GameTestHelper h) {
        var f = scene(h);
        f.c.setItem(8, new ItemStack(Items.BOW)); f.c.setItem(9, new ItemStack(Items.ARROW, 64));
        f.c.setItem(10, new ItemStack(Items.WATER_BUCKET)); f.c.setItem(11, new ItemStack(Items.OBSIDIAN, 10));
        f.start("defeat_ender_dragon", 0);
        h.succeedWhen(() -> {
            h.assertTrue(f.goal().state() == CompanionAgenda.State.BLOCKED && f.goal().reason().contains("огниво"), "Not stopped on the flint: " + f.state());
            h.assertTrue(f.count(Items.OBSIDIAN) == 10, "The portal was begun");
        });
    }

    /** The only gravel he has stays through a full bag while the goal has no flint and steel yet; dirt goes. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theGravelForTheFlintIsNotThrownOut(GameTestHelper h) {
        var f = scene(h);
        f.start("prepare_nether", 0);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        for (int slot = 0; slot < f.c.getContainerSize(); slot++) f.c.setItem(slot, ItemStack.EMPTY);
        f.c.setItem(0, new ItemStack(Items.GRAVEL, 3)); f.c.setItem(1, new ItemStack(Items.DIRT, 3)); f.c.setItem(2, new ItemStack(Items.COBBLESTONE, 40));
        h.assertTrue(CompanionExpeditionDig.tossSpare(f.c, h.getLevel()) && f.count(Items.DIRT) == 0, "The dirt was not thrown");
        h.assertTrue(!CompanionExpeditionDig.tossSpare(f.c, h.getLevel()) && f.count(Items.GRAVEL) == 3, "The gravel was thrown");
        f.c.setItem(3, new ItemStack(Items.FLINT));
        h.assertTrue(CompanionExpeditionDig.tossSpare(f.c, h.getLevel()) && f.count(Items.GRAVEL) == 0, "With a flint in the bag the gravel is rubble");
        h.succeed();
    }

    private static void water(GameTestHelper h) {
        for (int x = 11; x <= 14; x++) for (int z = 11; z <= 14; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.WATER);
    }

    private static Scene scene(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        h.setBlock(new BlockPos(17, 1, 16), Blocks.CRAFTING_TABLE);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, p, cookie); p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); p.setInvulnerable(true);
        p.teleportTo(c.getX() - 5, c.getY(), c.getZ() - 5); c.setOwnerId(p.getUUID()); c.setSearchRadius(16); c.setLifestyle(false, false);
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID()); CompanionEvents.getOwnedCompanion(p);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); c.setItem(1, new ItemStack(Items.DIAMOND_SWORD));
        Item[] armor = {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS};
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < slots.length; i++) c.setItemSlot(slots[i], new ItemStack(armor[i]));
        c.setItem(2, new ItemStack(Items.COOKED_BEEF, 16)); c.setItem(3, new ItemStack(Items.COBBLESTONE, 64)); c.setItem(12, new ItemStack(Items.COBBLESTONE, 64));
        c.setItem(4, new ItemStack(Items.IRON_INGOT, 4)); c.setItem(5, new ItemStack(Items.STICK, 4));
        var f = new Scene(h, c, p, new ArrayList<>(), new int[1]);
        h.onEachTick(f::listen);
        return f;
    }

    private record Scene(GameTestHelper h, CompanionEntity c, ServerPlayer p, List<String> lines, int[] serial) {
        void start(String goal, int tier) {
            var result = CompanionEvents.executeAction(p, "pursue_goal", goal, tier);
            h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
        }
        CompanionAgendaData.Goal goal() { return CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID()); }
        void listen() {
            if (c.autonomyLineSerial() != serial[0]) { serial[0] = c.autonomyLineSerial(); lines.add(c.autonomyLine()); }
        }
        long said(String words) { return lines.stream().filter(line -> line.contains(words)).count(); }
        String state() { return goal().state() + " " + goal().reason() + " / " + c.getStoredItemsSummary() + " / " + lines; }
        int count(Item item) {
            int count = 0;
            for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
            return count;
        }
    }
}
