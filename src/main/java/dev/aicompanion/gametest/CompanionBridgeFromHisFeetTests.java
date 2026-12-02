package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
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
import java.util.function.Function;

/**
 * The owner's scene (2.12): two small floating islands, ten to thirty blocks of air between them and nothing walkable under
 * either, the ore of the order on the far one — «добудь лазурит». The bridge across the gap must be laid from him: the first
 * cell set down beside his own feet, then the next, walking onto each new cell as a player walks, until he stands on the far
 * island, mines, and comes back over his own floor. Never from the far bank backwards across the gap, and never after a long
 * stand of «thinking» before the first cell.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBridgeFromHisFeetTests {
    private static final int GROUND = 5, FEET = GROUND + 1, Z = 16;
    /** Island A (his): x 4..10, z 14..18. Island B is the same seven by five, {@code gap} cells of air further east. */
    private static final int A_WEST = 4, A_EAST = 10;
    /** The ticks from the order to the first cell set down: a player walks to the edge and lays it, no long stand. */
    private static final int THINKING = 200;

    /** One cell of floor seen to appear in the gap, and where his feet were on the tick it appeared. */
    private record Laid(long tick, BlockPos cell, BlockPos feet) { }

    @GameTest(template = "way_wide", timeoutTicks = 6000)
    public static void aTenBlockGapIsBridgedFromHisOwnFeetCellByCell(GameTestHelper h) {
        bridged(h, 10, 0, 0, false);
    }

    @GameTest(template = "way_wide", timeoutTicks = 12000)
    public static void aThirtyBlockGapIsBridgedFromHisOwnFeetCellByCell(GameTestHelper h) {
        bridged(h, 30, 0, 0, false);
    }

    /**
     * The same ten-block gap with the ore one block inside the far island, not on its edge: the floor of the far island beside the
     * ore is a bank too, and a floor laid from it would be no floor from him at all — the bridge still comes from his feet.
     */
    @GameTest(template = "way_wide", timeoutTicks = 6000)
    public static void anOreInsideTheFarIslandIsBridgedFromHisOwnFeetToo(GameTestHelper h) {
        bridged(h, 10, 1, 0, false);
    }

    /**
     * The owner's own pause (2.12): the ore at the far island's edge beside a hole in it, so the far island's floor two cells
     * further on is a bank with one cell of floor between — the plan that counts fewest cells takes that bank across the gap, he
     * walks at it, no walk comes, and only then the floor is laid from him. The floor must come from his feet at once, and the
     * first cell must not wait for that walk.
     */
    @GameTest(template = "way_wide", timeoutTicks = 6000)
    public static void anOreBesideAHoleInTheFarIslandsEdgeIsBridgedFromHisFeetAtOnce(GameTestHelper h) {
        bridged(h, 10, 0, -1, true);
    }

    private static void bridged(GameTestHelper h, int gap, int oreDx, int oreDz, boolean farHole) {
        int bWest = A_EAST + 1 + gap, bEast = bWest + 6;
        // Air all round: the two islands are the only ground, nothing walkable between them or below them.
        for (int x = A_WEST - 3; x <= bEast + 3; x++) for (int z = Z - 8; z <= Z + 8; z++) for (int y = 0; y < 20; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = A_WEST; x <= A_EAST; x++) for (int z = Z - 2; z <= Z + 2; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.STONE);
        for (int x = bWest; x <= bEast; x++) for (int z = Z - 2; z <= Z + 2; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.STONE);
        // A hole in the far island's own edge: a bank two cells further on is a shorter floor than the one from him.
        if (farHole) h.setBlock(new BlockPos(bWest, GROUND, Z), Blocks.AIR);
        // The ore of the order on the far island, at its edge, a block inside it, or beside such a hole: its drop rests on the
        // island, and a cell over the gap or on the island beside it is in its reach.
        BlockPos ore = new BlockPos(bWest + oreDx, FEET, Z + oreDz);
        h.setBlock(ore, Blocks.LAPIS_ORE);
        CompanionEntity c = spawn(h);
        // The bag of the owner's scene: a pickaxe and a stack of dirt, and a workbench and a fence he also carries.
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.DIRT, 64));
        c.setItem(2, new ItemStack(Items.CRAFTING_TABLE, 4));
        c.setItem(3, new ItemStack(Items.OAK_FENCE, 8));

        List<Laid> laid = new ArrayList<>();
        boolean[] seen = new boolean[gap];
        long[] started = {-1}, first = {-1};
        h.onEachTick(() -> {
            for (int index = 0; index < gap; index++) {
                if (seen[index]) continue;
                BlockPos cell = new BlockPos(A_EAST + 1 + index, GROUND, Z);
                if (h.getBlockState(cell).isAir()) continue;
                seen[index] = true;
                laid.add(new Laid(h.getTick(), h.absolutePos(cell), c.blockPosition()));
                if (first[0] < 0) first[0] = h.getTick();
            }
        });
        java.util.concurrent.atomic.AtomicReference<CompletableFuture<CompanionPlanRunner.Outcome>> future = new java.util.concurrent.atomic.AtomicReference<>();
        h.runAfterDelay(2, () -> {
            started[0] = h.getTick();
            future.set(say(h, c, "добудь лазурита"));
        });
        h.succeedWhen(() -> {
            CompletableFuture<CompanionPlanRunner.Outcome> answer = future.get();
            h.assertTrue(answer != null && answer.isDone() && !answer.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            String report = answer.join().report();
            h.assertTrue(count(c, Items.LAPIS_LAZULI) >= 1, "The lapis of the far island is not in the bag: " + report);
            h.assertBlockPresent(Blocks.AIR, ore);
            // The floor is laid, every cell of the gap: the way is the floor to the cell he works the ore from, so the drop on
            // the far bank is walked to over his own floor.
            h.assertTrue(laid.size() == gap, "The floor across the gap is " + laid.size() + " cells, not " + gap
                    + ": " + laid + " | " + journal(c, "bridge_planned"));
            h.assertTrue(first[0] - started[0] <= THINKING, "The first cell waited " + (first[0] - started[0]) + " ticks, more than "
                    + THINKING + ": " + journal(c, "bridge_planned") + journal(c, "bridge_failed"));
            // The first cell is beside his own feet, not across the gap.
            Laid one = laid.getFirst();
            h.assertTrue(Math.abs(one.cell().getX() - one.feet().getX()) + Math.abs(one.cell().getZ() - one.feet().getZ()) == 1
                            && one.cell().getY() == one.feet().getY() - 1,
                    "The first cell " + one.cell() + " is not beside his feet " + one.feet() + ": " + journal(c, "bridge_planned"));
            // Cell by cell, each laid from the cell he had just laid: he walks onto his own floor as he makes it.
            for (int index = 1; index < laid.size(); index++) {
                Laid before = laid.get(index - 1), now = laid.get(index);
                h.assertTrue(before.cell().distSqr(now.cell()) == 1 && now.cell().getY() == before.cell().getY(),
                        "The floor does not march from him: " + before.cell() + " then " + now.cell() + ": " + laid);
                h.assertTrue(now.feet().equals(before.cell().above()), "The cell " + now.cell() + " was laid from " + now.feet()
                        + ", not from the cell he had just laid " + before.cell().above() + ": " + laid);
            }
            // He comes back over his own floor to the player, and the floor stays standing: a bridge is a way, not a scaffold.
            var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
            h.assertTrue(c.distanceToSqr(owner) <= 16, "Not back with the player: at " + c.blockPosition() + ", " + report);
            for (int index = 0; index < gap; index++) {
                BlockPos cell = new BlockPos(A_EAST + 1 + index, GROUND, Z);
                h.assertTrue(!h.getBlockState(cell).isAir(), "The cell " + cell + " of his own floor was taken back: " + report);
            }
            h.assertTrue(!report.contains("Полторы минуты"), "A long stand in the report: " + report);
        });
    }

    private static CompletableFuture<CompanionPlanRunner.Outcome> say(GameTestHelper h, CompanionEntity c, String phrase) {
        String command = CompanionLocalCommands.route(phrase, "Олег", RU);
        h.assertTrue(command != null, "«" + phrase + "» went to the model");
        var port = new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-bridge-from-his-feet", () -> false);
        return CompanionPlanRunner.run(CompanionLocalCommands.actions(command), port);
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), A_EAST - 1, FEET, Z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(A_WEST + 2, FEET, Z));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setInvulnerable(true);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(32);
        c.setLifestyle(false, false);
        return c;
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
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND})
            if (c.getItemBySlot(slot).is(item)) count += c.getItemBySlot(slot).getCount();
        return count;
    }

    /** The Russian names a client shows for the things these rows use; the test server runs en_us. */
    private static final java.util.Map<String, String> RU_NAMES = java.util.Map.of(
            "lapis_ore", "Лазуритовая руда", "lapis_lazuli", "Лазурит", "dirt", "Земля");

    private static final Function<Item, String> RU = CompanionBridgeFromHisFeetTests::russianName;

    private static String russianName(Item item) {
        String name = RU_NAMES.get(BuiltInRegistries.ITEM.getKey(item).getPath());
        return name != null ? name : new ItemStack(item).getHoverName().getString();
    }
}
