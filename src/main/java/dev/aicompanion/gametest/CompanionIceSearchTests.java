package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.CompletableFuture;

/** «Иди поищи лёд» and the report of a search that found nothing (#105 JQ7ET). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionIceSearchTests {
    private static final int GROUND = 5;

    /** Ice over the water of a frozen pond is cut with Silk Touch and comes to the bag as ice. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void iceOfAFrozenPondIsTakenWithSilkTouch(GameTestHelper h) {
        frozenPond(h);
        CompanionEntity c = spawn(h);
        c.setItem(0, silk(h, Items.IRON_PICKAXE));
        var future = run(h, c, "minecraft:ice", 2);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.ICE) == 2, "Not two ice: " + count(c, Items.ICE) + ", " + future.join().report());
        });
    }

    /** With no Silk Touch the ice stays where it is, and he says why, in the spoken line too. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void iceWithoutSilkTouchIsLeftAndSaidSo(GameTestHelper h) {
        frozenPond(h);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        var future = run(h, c, "minecraft:ice", 2);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone(), "Plan still running");
            String report = future.join().report();
            h.assertTrue(report.contains("Шёлковым касанием") && report.contains("растает"), "Not said why: " + report);
            String said = CompanionDialogue.summarize(plan("minecraft:ice", 2), report);
            h.assertTrue(said.contains("растает"), "The spoken line lost it: " + said);
            h.assertBlockPresent(Blocks.ICE, new BlockPos(16, GROUND, 16));
        });
    }

    /** Packed and blue ice that stand about him are planned as they are with Silk Touch. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void packedAndBlueIceThatStandAreGathered(GameTestHelper h) {
        ground(h);
        h.setBlock(new BlockPos(18, GROUND + 1, 16), Blocks.PACKED_ICE);
        h.setBlock(new BlockPos(18, GROUND + 1, 18), Blocks.BLUE_ICE);
        CompanionEntity c = spawn(h);
        c.setItem(0, silk(h, Items.IRON_PICKAXE));
        h.runAfterDelay(2, () -> {
            for (String item : new String[]{"minecraft:packed_ice", "minecraft:blue_ice"}) {
                var made = c.obtainPlan(item, 1);
                h.assertTrue(!made.refused() && made.steps().getLast().type().equals("gather_block") && made.steps().getLast().item().equals(item), item + ": " + made);
            }
            h.succeed();
        });
    }

    /** Nothing about: where he looked and what he sees; what is sealed in stone is not seen and not told. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void nothingFoundTellsWhereHeLookedAndWhatHeSaw(GameTestHelper h) {
        ground(h);
        for (int x = 14; x <= 22; x++) for (int z = 10; z <= 14; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.SAND);
        for (int x = 17; x <= 19; x++) for (int y = 1; y <= 3; y++) for (int z = 19; z <= 21; z++)
            h.setBlock(new BlockPos(x, y, z), x == 18 && y == 2 && z == 20 ? Blocks.GRAVEL : Blocks.STONE);
        CompanionEntity c = spawn(h);
        var clay = run(h, c, "minecraft:clay_ball", 4);
        h.succeedWhen(() -> {
            h.assertTrue(clay.isDone(), "Plan still running");
            String report = clay.join().report();
            h.assertTrue(report.contains("Искал в радиусе 16 блоков, видел: ") && report.contains("песок"), "No report of the look: " + report);
            h.assertTrue(!report.contains("гравий"), "Saw through the ground: " + report);
            String said = CompanionDialogue.summarize(plan("minecraft:clay_ball", 4), report);
            h.assertTrue(said.contains("Искал в радиусе") && said.contains("песок"), "The spoken line lost it: " + said);
            var ice = c.obtainPlan("minecraft:ice", 1);
            h.assertTrue(ice.refused() && ice.refusal().startsWith("Рядом не вижу льда"), "No ice about: " + ice);
        });
    }

    private static void ground(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 6; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            Block block = y > GROUND ? border ? Blocks.BEDROCK : Blocks.AIR
                    : y == 0 || border ? Blocks.BEDROCK : y == GROUND ? Blocks.GRASS_BLOCK : Blocks.DIRT;
            h.setBlock(new BlockPos(x, y, z), block);
        }
    }

    /** Still water two deep with its top frozen, level with the bank. */
    private static void frozenPond(GameTestHelper h) {
        ground(h);
        for (int x = 15; x <= 20; x++) for (int z = 13; z <= 19; z++) {
            h.setBlock(new BlockPos(x, GROUND - 2, z), Blocks.WATER);
            h.setBlock(new BlockPos(x, GROUND - 1, z), Blocks.WATER);
            h.setBlock(new BlockPos(x, GROUND, z), Blocks.ICE);
        }
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 12, GROUND + 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(10, GROUND + 1, 14));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(16);
        return c;
    }

    private static java.util.List<dev.aicompanion.client.PlannedAction> plan(String item, int count) {
        return CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"obtain_item\",\"item\":\"" + item + "\",\"count\":" + count + "}]"));
    }

    private static CompletableFuture<CompanionPlanRunner.Outcome> run(GameTestHelper h, CompanionEntity c, String item, int count) {
        return CompanionPlanRunner.run(plan(item, count), new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-ice", () -> false));
    }

    private static ItemStack silk(GameTestHelper h, Item item) {
        ItemStack stack = new ItemStack(item);
        stack.enchant(h.getLevel().registryAccess().holderOrThrow(Enchantments.SILK_TOUCH), 1);
        return stack;
    }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }
}
