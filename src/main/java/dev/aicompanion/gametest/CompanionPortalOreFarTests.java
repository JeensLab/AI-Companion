package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * The owner's live scene of 02.12, asked from where he stood: the two portals of his test3 build, their top corners emerald ore,
 * the bottom row level with the ground, and the order «добудь изумруды» given with the companion eighteen blocks away and on the
 * ground — as in his world, where the block was at 17.6–20.2 across and three above him. The corners are in the hand's reach from
 * a cell beside the frame (the portal-corner tests of 30.11 mine all eight from the ground), so the same scene must end with the
 * ore in the bag when the order comes from far off: the walk there is a walk, not a column that finds no safe foot and not a
 * floor across a gap that never reaches its bank. Every row goes through the plan the chat hands the runner, as the player's order
 * does, and a failing row names what the way answered.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPortalOreFarTests {
    /** The field is wider than one search: the owner's eighteen blocks fit, and the box he set is sixty-four. */
    private static final int SIDE = 136, TOP = 48, GROUND = 5, FEET = GROUND + 1;
    private static final int HOME_X = 60, HOME_Z = 60;
    /** The two frames of his build, eighteen blocks off: 15 across x, 10 across z, as his stood from where he gave the order. */
    private static final int PORTAL_X = HOME_X + 15, PORTAL_Z = HOME_Z - 10;
    /** The corners are three above the ground, as his were (the frames' top row, the bottom row level with the ground). */
    private static final int CORNER_Y = FEET + 3;

    /** «Добудь изумруды»: the emerald of a corner eighteen blocks away is taken, no column and no bridge for it. */
    @GameTest(template = "way_wide", timeoutTicks = 4000)
    public static void theOwnersEmeraldCornersAreTakenFromEighteenBlocksAway(GameTestHelper h) {
        scene(h);
        CompanionEntity c = spawn(h);
        int[] supports = {0}, bridges = {0};
        h.onEachTick(() -> {
            supports[0] = Math.max(supports[0], c.getTemporarySupportCount());
            bridges[0] = Math.max(bridges[0], c.getTemporaryBridgeCount());
        });
        var future = sayModel(h, c, "добудь изумруды", obtainPlan("minecraft:emerald"));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            String report = future.join().report();
            int taken = mined(h, corners());
            h.assertTrue(taken >= 1, "Not one of the corners eighteen blocks away was mined: " + report + way(c));
            h.assertTrue(count(c, Items.EMERALD) >= 1, "The emerald of a corner is not in the bag: " + report + way(c));
            h.assertTrue(!report.contains("не нашёл безопасного хода"), "The way refused a corner a player reaches from the ground: "
                    + report + way(c));
            h.assertTrue(supports[0] <= 1, "A column was raised for a corner in reach: " + supports[0] + way(c));
            h.assertTrue(bridges[0] == 0, "A floor was laid for a corner in reach: " + bridges[0] + way(c));
        });
    }

    /** «Добудь изумрудную руду»: the mine's own step for the ore block, eighteen blocks away, takes a corner. */
    @GameTest(template = "way_wide", timeoutTicks = 4000)
    public static void theEmeraldOreEighteenBlocksAwayIsMined(GameTestHelper h) {
        scene(h);
        CompanionEntity c = spawn(h);
        int[] supports = {0};
        h.onEachTick(() -> supports[0] = Math.max(supports[0], c.getTemporarySupportCount()));
        var future = sayModel(h, c, "добудь изумрудную руду", minePlan("minecraft:emerald_ore"));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            String report = future.join().report();
            int taken = mined(h, corners());
            h.assertTrue(taken >= 1, "Not one emerald ore eighteen blocks away was mined: " + report + way(c));
            h.assertTrue(count(c, Items.EMERALD) >= 1, "The emerald of the ore eighteen blocks away is not in the bag: "
                    + report + way(c));
            h.assertTrue(!report.contains("не нашёл безопасного хода"), "The way refused the ore: " + report + way(c));
            h.assertTrue(supports[0] <= 1, "A column was raised for the ore in reach: " + supports[0] + way(c));
        });
    }

    /**
     * A block on the far bank of a three-cell gap, the order given eighteen blocks away: the walk to a cell beside it does not
     * come (a jump clears two cells, not three), so a floor is laid across the gap and the block is taken from it. A floor of a few cells is small and must simply work — the owner's own «не дошёл до берега» over a gap of two.
     */
    @GameTest(template = "way_wide", timeoutTicks = 4000)
    public static void aFloorAcrossASmallGapIsWalkedToAndLaid(GameTestHelper h) {
        flat(h, Blocks.GRASS_BLOCK);
        // A trench three cells wide and deep, from wall to wall: no walk crosses it (a step down and up is no crossing here), a
        // floor of cells does.
        int trenchX = HOME_X + 6;
        for (int dx = 0; dx < 3; dx++) for (int y = 1; y <= FEET + 6; y++) for (int dz = 1; dz < SIDE - 1; dz++)
            h.setBlock(new BlockPos(trenchX + dx, y, dz), Blocks.AIR);
        // The block on the far bank's edge, one cell of it over the gap: a floor of cells is the only walk to it.
        BlockPos target = new BlockPos(trenchX + 3, FEET, HOME_Z);
        h.setBlock(target, Blocks.GOLD_ORE);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.DIRT, 32));
        int[] bridges = {0};
        h.onEachTick(() -> bridges[0] = Math.max(bridges[0], c.getTemporaryBridgeCount()));
        var future = sayModel(h, c, "добудь золотую руду", minePlan("minecraft:gold_ore"));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(c, Items.RAW_GOLD) >= 1, "The gold ore across the three-cell gap is not in the bag: " + report + way(c));
            h.assertBlockPresent(Blocks.AIR, target);
            h.assertTrue(bridges[0] >= 2 && bridges[0] <= 4, "A floor across the gap is not two to four cells: " + bridges[0] + way(c));
            h.assertTrue(!report.contains("не дошёл до берега"), "The way never reached its bank: " + report + way(c));
        });
    }

    // ---- the scene ----

    /** The owner's build: two frames of four by four, their top corners emerald ore, the bottom row level with the ground. */
    private static void scene(GameTestHelper h) {
        flat(h, Blocks.GRASS_BLOCK);
        portal(h, PORTAL_X, FEET, PORTAL_Z);
        portal(h, PORTAL_X, FEET, PORTAL_Z - 3);
    }

    /** The frame: its top corners are the ore, every other cell obsidian but the portal itself — the bottom row is the frame's. */
    private static void portal(GameTestHelper h, int x, int y, int z) {
        for (int dx = 0; dx < 4; dx++) for (int dy = 0; dy < 4; dy++) {
            boolean side = dx == 0 || dx == 3, top = dy == 3, bottom = dy == 0;
            boolean corner = side && top;
            h.setBlock(new BlockPos(x + dx, y + dy, z), corner ? Blocks.EMERALD_ORE : side || top || bottom ? Blocks.OBSIDIAN : Blocks.NETHER_PORTAL);
        }
    }

    /** The eight corners of the two frames, three above the ground. */
    private static List<BlockPos> corners() {
        List<BlockPos> corners = new ArrayList<>();
        for (int z : new int[]{PORTAL_Z, PORTAL_Z - 3}) for (int x : new int[]{PORTAL_X, PORTAL_X + 3})
            corners.add(new BlockPos(x, CORNER_Y, z));
        return corners;
    }

    // ---- helpers ----

    private static CompletableFuture<CompanionPlanRunner.Outcome> sayModel(GameTestHelper h, CompanionEntity c, String phrase, String json) {
        var reply = CompanionPlanRequirements.apply(phrase, new CompanionReply("", CompanionPlanCodec.parsePlan(JsonParser.parseString(json))));
        return CompanionPlanRunner.run(reply.actions(),
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), c.getOwnerId(), "gametest-portal-ore-far", () -> false));
    }

    private static String obtainPlan(String item) {
        return "[{\"action\":\"obtain_item\",\"item\":\"" + item + "\",\"count\":1}]";
    }

    private static String minePlan(String ore) {
        return "[{\"action\":\"mine_ore\",\"item\":\"" + ore + "\",\"count\":1}]";
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), HOME_X, FEET, HOME_Z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(HOME_X - 2, FEET, HOME_Z));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setInvulnerable(true);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        // The owner's own box: sixty-four across, as the line of his search names it.
        c.setSearchRadius(64);
        c.setLifestyle(false, false);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(1, new ItemStack(Items.DIRT, 32));
        return c;
    }

    private static void flat(GameTestHelper h, Block floor) {
        for (int x = 0; x < SIDE; x++) for (int z = 0; z < SIDE; z++) for (int y = 0; y < TOP; y++) {
            boolean border = x == 0 || x == SIDE - 1 || z == 0 || z == SIDE - 1;
            if (y == 0 || border) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
            else if (y == GROUND) h.setBlock(new BlockPos(x, y, z), floor);
            else if (y < GROUND) h.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
            else h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
    }

    private static int mined(GameTestHelper h, List<BlockPos> corners) {
        int taken = 0;
        for (BlockPos pos : corners) if (h.getBlockState(pos).isAir()) taken++;
        return taken;
    }

    /** What the way answered, for a failing row: the search, every decision, every refusal, every foot and every floor. */
    private static String way(CompanionEntity c) {
        StringBuilder text = new StringBuilder();
        for (String event : List.of("way_search", "way_decision", "way_refused", "way_foot", "bridge_failed", "route_outcome"))
            text.append("\n  ").append(event).append(": ").append(journal(c, event));
        return text.toString();
    }

    private static List<String> journal(CompanionEntity c, String event) {
        dev.aicompanion.CompanionDiagnostics.flush();
        var directory = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("logs").resolve("aicompanion");
        List<String> lines = new ArrayList<>();
        for (String name : List.of("companion-3.jsonl", "companion-2.jsonl", "companion-1.jsonl", "companion-latest.jsonl")) {
            try { lines.addAll(java.nio.file.Files.readAllLines(directory.resolve(name))); } catch (java.io.IOException | java.io.UncheckedIOException ignored) { }
        }
        return lines.stream().filter(line -> line.contains(c.getUUID().toString()) && line.contains("\"event\":\"" + event + "\"")).toList();
    }

    private static int count(CompanionEntity c, Item item) {
        int total = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) total += c.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND})
            if (c.getItemBySlot(slot).is(item)) total += c.getItemBySlot(slot).getCount();
        return total;
    }
}
