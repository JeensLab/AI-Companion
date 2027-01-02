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
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * The owner's own stall (2.12): an ore order's column is no longer his way once he has walked off it. The next ore,
 * broken on the ground, must not wait for that abandoned column's patience — its drop is taken at once, while the
 * abandoned column is brought down on its own. With three gold ores the order finishes with all three in the bag.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPickupWayTests {
    private static final int SIDE = 48, TOP = 32, GROUND = 5, FEET = GROUND + 1;
    private static final int HOME_X = 20, HOME_Z = 16;

    /** The first ore needs a column; the next ores lie on the ground. Their drops are taken at once, not held by the column. */
    @GameTest(template = "way_wide", timeoutTicks = 2400)
    public static void theDropOfTheOreAfterTheColumnIsTakenAtOnce(GameTestHelper h) {
        flat(h, Blocks.GRASS_BLOCK);
        // The first ore of the order: seven above the ground, no stand cell reaching it — the work raises a column to it.
        BlockPos first = new BlockPos(HOME_X, FEET + 7, HOME_Z);
        h.setBlock(first, Blocks.GOLD_ORE);
        // The next ores lie on the ground, far enough that the mine takes the first ore before them.
        BlockPos second = new BlockPos(HOME_X + 14, FEET, HOME_Z);
        h.setBlock(second, Blocks.GOLD_ORE);
        BlockPos third = new BlockPos(HOME_X + 18, FEET, HOME_Z);
        h.setBlock(third, Blocks.GOLD_ORE);
        CompanionEntity c = spawn(h, HOME_X, HOME_Z);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.DIRT, 32));
        BlockPos secondAt = h.absolutePos(second);
        int[] most = {0};
        long[] broke = {-1}, bagged = {-1};
        int[] goldBefore = {0}, lastGold = {0};
        h.onEachTick(() -> {
            most[0] = Math.max(most[0], c.getTemporarySupportCount());
            int gold = count(c, Items.RAW_GOLD);
            if (broke[0] < 0 && h.getLevel().getBlockState(secondAt).isAir()) {
                broke[0] = h.getLevel().getGameTime();
                goldBefore[0] = lastGold[0];
            }
            if (broke[0] >= 0 && bagged[0] < 0 && gold > goldBefore[0]) bagged[0] = h.getLevel().getGameTime();
            lastGold[0] = gold;
        });
        var future = say(h, c, "добудь 3 золотой руды");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            h.assertTrue(most[0] > 0, "No column was raised to the first ore: " + most[0]);
            h.assertTrue(broke[0] >= 0, "The second ore was never broken: " + c.getLastTaskResult());
            h.assertTrue(bagged[0] >= 0, "The second ore's drop never came into the bag: " + journal(c, "harvest_dropped"));
            h.assertTrue(bagged[0] - broke[0] <= 300, "The second ore's drop waited " + (bagged[0] - broke[0])
                    + " ticks after the break: the abandoned column held it");
            h.assertTrue(count(c, Items.RAW_GOLD) == 3, "The order did not finish with three: " + count(c, Items.RAW_GOLD) + " "
                    + future.join().report());
            h.assertTrue(c.getTemporarySupportCount() == 0 && !c.isRecoveringSupports(), "The column still stands: "
                    + c.getTemporarySupportCount());
        });
    }

    private static CompletableFuture<CompanionPlanRunner.Outcome> say(GameTestHelper h, CompanionEntity c, String phrase) {
        String command = CompanionLocalCommands.route(phrase, "Олег", RU);
        h.assertTrue(command != null, "«" + phrase + "» went to the model");
        var result = new CompletableFuture<CompanionPlanRunner.Outcome>();
        // The companion is on the ground only after its first tick: let the scene start standing, as in game.
        h.runAfterDelay(2, () -> CompanionPlanRunner.run(CompanionLocalCommands.actions(command),
                new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-pickup-way", () -> false))
                .whenComplete((outcome, error) -> { if (error != null) result.completeExceptionally(error); else result.complete(outcome); }));
        return result;
    }

    private static CompanionEntity spawn(GameTestHelper h, int x, int z) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), x, FEET, z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(x - 2, FEET, z));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setInvulnerable(true);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(32);
        c.setLifestyle(false, false);
        return c;
    }

    private static void flat(GameTestHelper h, net.minecraft.world.level.block.Block floor) {
        for (int x = 0; x < SIDE; x++) for (int z = 0; z < SIDE; z++) for (int y = 0; y < TOP; y++) {
            boolean border = x == 0 || x == SIDE - 1 || z == 0 || z == SIDE - 1;
            if (y == 0 || border) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
            else if (y == GROUND) h.setBlock(new BlockPos(x, y, z), floor);
            else if (y < GROUND) h.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
            else h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
    }

    private static java.util.List<String> journal(CompanionEntity c, String event) {
        dev.aicompanion.CompanionDiagnostics.flush();
        var directory = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("logs").resolve("aicompanion");
        java.util.List<String> lines = new java.util.ArrayList<>();
        for (String name : java.util.List.of("companion-3.jsonl", "companion-2.jsonl", "companion-1.jsonl", "companion-latest.jsonl")) {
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
    private static final java.util.Map<String, String> RU_NAMES = java.util.Map.ofEntries(
            java.util.Map.entry("pumpkin", "Тыква"),
            java.util.Map.entry("lapis_block", "Лазуритовый блок"),
            java.util.Map.entry("lapis_lazuli", "Лазурит"));

    private static final Function<Item, String> RU = CompanionPickupWayTests::russianName;

    private static String russianName(Item item) {
        String name = RU_NAMES.get(BuiltInRegistries.ITEM.getKey(item).getPath());
        return name != null ? name : new ItemStack(item).getHoverName().getString();
    }
}
