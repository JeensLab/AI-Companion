package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * The obsidian step of a big goal goes by itself to lava he has seen with his own eyes (ticket 277: «Не нашёл лавы рядом — отведи
 * меня к ней» three times in a second and a half, after he had walked past lava). A plain order still names the place and waits.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGoalLavaTests {
    private static final String OBSIDIAN = "minecraft:obsidian";

    @AfterBatch(batch = "goal_lava") public static void after(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** A pool seen thirty blocks off, past his search radius: the goal walks there, and after «стоп» and «продолжай» too. */
    @GameTest(template = "tall_tree", batch = "goal_lava", timeoutTicks = 3000)
    public static void theGoalWalksToTheLavaItHasSeen(GameTestHelper h) {
        floor(h, 1);
        var f = fixture(h, new BlockPos(26, 2, 26));
        pool(h, 2, 1, 2);
        h.assertTrue(f.c.obtainPlan(OBSIDIAN, 10).refused(), "No lava seen yet, and the order is not refused");
        remember(h, f.c, new BlockPos(3, 1, 4), new BlockPos(6, 2, 4), 1);
        f.c.setItem(6, ItemStack.EMPTY);
        String refusal = f.c.obtainPlan(OBSIDIAN, 10).refusal();
        h.assertTrue(refusal != null && refusal.contains("веди туда"), "A plain order must name the place and wait: " + refusal);
        f.c.setItem(6, new ItemStack(Items.OBSIDIAN, 8));
        start(h, f.p);
        int[] phase = {0, 0};
        h.onEachTick(() -> {
            if (phase[0] == 0 && f.c.getX() < h.absolutePos(new BlockPos(20, 2, 4)).getX()) {
                CompanionEvents.executeAction(f.p, "stop", "", 1);
                phase[0] = 1;
            } else if (phase[0] == 1 && ++phase[1] == 40) {
                h.assertTrue(goal(h, f.p).state() == CompanionAgenda.State.HELD && !f.c.hasActiveWorkOrder(), "«Стоп» did not stop the trip");
                CompanionEvents.executeAction(f.p, "goal_resume", "", 1);
                phase[0] = 2;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(phase[0] == 2, "Not stopped on the way: " + state(h, f));
            h.assertTrue(obsidian(f) >= 10, "No obsidian from the pool he saw: " + state(h, f));
        });
    }

    /**
     * The nearest sighting has no way to it: it is left for now, not forgotten, and the next one is down a flight of stairs, reached
     * on foot. One seen to have gone cold is forgotten.
     */
    @GameTest(template = "tall_tree", batch = "goal_lava", timeoutTicks = 3000)
    public static void aPlaceWithNoWayIsKeptAndTheNextOneIsDownHisStairs(GameTestHelper h) {
        floor(h, 6);
        for (int x = 1; x <= 9; x++) for (int z = 1; z <= 7; z++) for (int y = 1; y <= 6; y++) h.setBlock(new BlockPos(x, y, z), y == 1 ? Blocks.STONE : Blocks.AIR);
        // The stairs out of the room, one block a step, towards him.
        for (int step = 0; step < 5; step++) for (int z = 3; z <= 4; z++) for (int y = 2; y <= 6; y++)
            h.setBlock(new BlockPos(10 + step, y, z), y <= 2 + step ? Blocks.STONE : Blocks.AIR);
        var f = fixture(h, new BlockPos(26, 7, 4));
        pool(h, 2, 1, 2);
        remember(h, f.c, new BlockPos(3, 1, 4), new BlockPos(6, 2, 4), 1);
        // Still lava, in a shut box.
        for (int x = 23; x <= 25; x++) for (int z = 23; z <= 25; z++) for (int y = 7; y <= 10; y++)
            h.setBlock(new BlockPos(x, y, z), x == 24 && z == 24 && y == 9 ? Blocks.AIR : x == 24 && z == 24 && y == 8 ? Blocks.LAVA : Blocks.BEDROCK);
        remember(h, f.c, new BlockPos(24, 8, 24), new BlockPos(24, 9, 24), 2);
        remember(h, f.c, new BlockPos(24, 6, 8), new BlockPos(24, 7, 8), 3);
        start(h, f.p);
        h.succeedWhen(() -> {
            h.assertTrue(obsidian(f) >= 10, "No obsidian from the pool below: " + state(h, f));
            h.assertTrue(remembered(h, f, new BlockPos(24, 8, 24)), "A place with no way to it was forgotten");
            h.assertTrue(!remembered(h, f, new BlockPos(24, 6, 8)), "A place seen to be cold is still remembered");
        });
    }

    /** Shut in when the step begins: the goal stops, still names the place, and «продолжай» takes him there once the wall is open. */
    @GameTest(template = "tall_tree", batch = "goal_lava", timeoutTicks = 4000)
    public static void shutInHeKeepsThePlaceAndGoesAfterResume(GameTestHelper h) {
        floor(h, 1);
        var f = fixture(h, new BlockPos(26, 2, 26));
        f.c.setItem(6, ItemStack.EMPTY);
        pool(h, 2, 1, 2);
        for (int x = 22; x <= 30; x++) for (int z = 22; z <= 30; z++) for (int y = 2; y <= 6; y++)
            if (x == 22 || x == 30 || z == 22 || z == 30 || y == 6) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        remember(h, f.c, new BlockPos(3, 1, 4), new BlockPos(6, 2, 4), 1);
        start(h, f.p);
        int[] phase = {0, 0};
        h.onEachTick(() -> {
            if (phase[0] == 0 && goal(h, f.p).state() == CompanionAgenda.State.BLOCKED) {
                String refusal = f.c.obtainPlan(OBSIDIAN, 10).refusal();
                h.assertTrue(refusal != null && refusal.contains("веди туда"), "The place is lost to the player: " + refusal);
                for (int z = 23; z <= 29; z++) for (int y = 2; y <= 5; y++) h.setBlock(new BlockPos(22, y, z), Blocks.AIR);
                phase[0] = 1;
            } else if (phase[0] == 1 && ++phase[1] == 60) {
                f.c.setItem(6, new ItemStack(Items.OBSIDIAN, 8));
                CompanionEvents.executeAction(f.p, "goal_resume", "", 1);
                phase[0] = 2;
            }
        });
        h.succeedWhen(() -> h.assertTrue(phase[0] == 2 && obsidian(f) >= 10, "No obsidian after the way opened: " + state(h, f)));
    }

    /** His bag looked into for thirty-five seconds on the way: standing still is not «no way». */
    @GameTest(template = "tall_tree", batch = "goal_lava", timeoutTicks = 3000)
    public static void aLongLookIntoHisBagDoesNotLoseTheWay(GameTestHelper h) {
        floor(h, 1);
        var f = fixture(h, new BlockPos(26, 2, 26));
        pool(h, 2, 1, 2);
        remember(h, f.c, new BlockPos(3, 1, 4), new BlockPos(6, 2, 4), 1);
        start(h, f.p);
        int[] phase = {0, 0};
        h.onEachTick(() -> {
            if (phase[0] == 0 && f.c.getX() < h.absolutePos(new BlockPos(20, 2, 4)).getX()) {
                f.c.startOpen(f.p);
                phase[0] = 1;
            } else if (phase[0] == 1 && ++phase[1] == 700) {
                f.c.stopOpen(f.p);
                phase[0] = 2;
            }
        });
        h.succeedWhen(() -> h.assertTrue(phase[0] == 2 && obsidian(f) >= 10, "No obsidian after the look into the bag: " + state(h, f)));
    }

    /** More than half a minute of loose obsidian mined on the way, then on to the lava. */
    @GameTest(template = "tall_tree", batch = "goal_lava", timeoutTicks = 4000)
    public static void obsidianMinedOnTheWayDoesNotLoseTheWay(GameTestHelper h) {
        floor(h, 1);
        var f = fixture(h, new BlockPos(28, 2, 28));
        f.c.setItem(6, new ItemStack(Items.OBSIDIAN, 5));
        pool(h, 1, 1, 26);
        for (int x = 21; x <= 22; x++) for (int z = 12; z <= 13; z++) h.setBlock(new BlockPos(x, 2, z), Blocks.OBSIDIAN);
        remember(h, f.c, new BlockPos(2, 1, 28), new BlockPos(6, 2, 28), 1);
        start(h, f.p);
        h.succeedWhen(() -> h.assertTrue(obsidian(f) >= 10, "Not ten obsidian: " + state(h, f)));
    }

    private record Fixture(CompanionEntity c, ServerPlayer p) { }

    private static void floor(GameTestHelper h, int height) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= height; y++)
            h.setBlock(new BlockPos(x, y, z), y == height ? Blocks.STONE : Blocks.BEDROCK);
    }

    private static void pool(GameTestHelper h, int x, int y, int z) {
        for (int dx = 0; dx < 3; dx++) for (int dz = 0; dz < 5; dz++) h.setBlock(new BlockPos(x + dx, y, z + dz), Blocks.LAVA);
    }

    private static int obsidian(Fixture f) { return CompanionAgendaTests.count(f.c, Items.OBSIDIAN); }

    private static boolean remembered(GameTestHelper h, Fixture f, BlockPos lava) {
        return f.c.landmarks().all(dimension(h), "lava").stream().anyMatch(seen -> seen.pos().equals(h.absolutePos(lava)));
    }

    private static String dimension(GameTestHelper h) { return h.getLevel().dimension().location().toString(); }

    private static void remember(GameTestHelper h, CompanionEntity c, BlockPos lava, BlockPos from, long when) {
        c.landmarks().observe(dimension(h), "lava", h.absolutePos(lava), h.absolutePos(from), when);
    }

    /** Everything the dragon goal does before the ten obsidian is done, and eight of those are in the bag. */
    private static Fixture fixture(GameTestHelper h, BlockPos at) {
        var c = h.spawn(AICompanionMod.COMPANION.get(), at.getX(), at.getY(), at.getZ());
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.setInvulnerable(true);
        p.teleportTo(c.getX() + 2, c.getY(), c.getZ());
        c.setOwnerId(p.getUUID());
        c.setSearchRadius(16);
        c.setLifestyle(false, false);
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        ItemStack[] bag = {new ItemStack(Items.NETHERITE_PICKAXE), new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.COBBLESTONE, 64),
                new ItemStack(Items.COOKED_BEEF, 16), new ItemStack(Items.FLINT_AND_STEEL), new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.OBSIDIAN, 8)};
        for (int i = 0; i < bag.length; i++) c.setItem(i, bag[i]);
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        return new Fixture(c, p);
    }

    private static void start(GameTestHelper h, ServerPlayer p) {
        var taken = CompanionEvents.executeAction(p, "pursue_goal", "defeat_ender_dragon", 0);
        h.assertTrue(taken.status() == dev.aicompanion.entity.CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + taken.message());
    }

    private static dev.aicompanion.entity.CompanionAgendaData.Goal goal(GameTestHelper h, ServerPlayer p) {
        return CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
    }

    private static String state(GameTestHelper h, Fixture f) {
        return goal(h, f.p).state() + " " + goal(h, f.p).reason() + " / " + f.c.getLastTaskResult() + " / "
                + h.relativePos(f.c.blockPosition()).toShortString() + " / " + f.c.getStoredItemsSummary();
    }
}
