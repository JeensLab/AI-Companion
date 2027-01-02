package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionClimbToPlayerTests.PIT_DEPTH;
import static dev.aicompanion.gametest.CompanionClimbToPlayerTests.PLAYER_EAST;
import static dev.aicompanion.gametest.CompanionClimbToPlayerTests.pit;
import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.ended;
import static dev.aicompanion.gametest.CompanionMineArena.report;

/** Ticket 459: out of a pit with no pickaxe, cobblestone and logs in the bag. He makes one where he stands and takes the bench back. */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSpotPickaxeTests {
    private CompanionSpotPickaxeTests() { }

    /** No pickaxe, but cobblestone and logs in the bag. He makes one and cuts the stairs. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void makesAPickaxeForTheStairsOutOfAPit(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        h.assertTrue(c.startWork("come", "", 1).success(), "«Ко мне» not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success(), "He said «" + result.message() + "» in the pit | " + report(c));
            h.assertTrue(c.getBlockY() >= h.absolutePos(new BlockPos(0, GROUND + 1, 0)).getY(), "He came from below the surface | " + report(c));
            oneBenchInTheBag(h, c);
        });
    }

    /** «Стой» with the bench standing in the pit, then «ко мне» again: his own bench is no house, he takes it back and climbs out. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void comesOutOfThePitAfterAStopWithHisBenchStanding(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        h.assertTrue(c.startWork("come", "", 1).success(), "«Ко мне» not accepted: " + c.getLastTaskResult());
        long[] id = {c.activeWorkId()};
        int[] stopped = {-1};
        h.onEachTick(() -> {
            if (stopped[0] < 0 && benches(h) > 0) {
                var player = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
                dev.aicompanion.entity.CompanionEvents.executeAction(player, "stop", "", 1);
                stopped[0] = (int) h.getTick();
            } else if (stopped[0] >= 0 && h.getTick() == stopped[0] + 40) {
                c.startWork("come", "", 1);
                id[0] = c.activeWorkId();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0] >= 0 && h.getTick() > stopped[0] + 40, "Not stopped with a bench standing yet");
            CompanionActionResult result = ended(h, c, id[0]);
            h.assertTrue(result.success(), "He said «" + result.message() + "» | " + report(c));
            h.assertTrue(c.getBlockY() >= h.absolutePos(new BlockPos(0, GROUND + 1, 0)).getY(), "He came from below the surface | " + report(c));
            oneBenchInTheBag(h, c);
        });
    }

    /** The world saved and loaded with the bench standing: it is still known as his, «ко мне» takes it back and climbs out. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void comesOutOfThePitAfterALoadWithHisBenchStanding(GameTestHelper h) {
        CompanionEntity[] c = {withMaterials(h)};
        h.assertTrue(c[0].startWork("come", "", 1).success(), "«Ко мне» not accepted: " + c[0].getLastTaskResult());
        long[] id = {c[0].activeWorkId()};
        boolean[] loaded = {false};
        h.onEachTick(() -> {
            if (loaded[0] || benches(h) == 0) return;
            loaded[0] = true;
            var tag = c[0].saveWithoutId(new net.minecraft.nbt.CompoundTag());
            c[0].discard();
            var next = dev.aicompanion.AICompanionMod.COMPANION.get().create(h.getLevel());
            next.load(tag);
            h.getLevel().addFreshEntity(next);
            h.getLevel().getPlayerByUUID(next.getOwnerId()).getPersistentData().putUUID("aicompanion:canonical_companion", next.getUUID());
            c[0] = next;
            next.startWork("come", "", 1);
            id[0] = next.activeWorkId();
        });
        h.succeedWhen(() -> {
            h.assertTrue(loaded[0], "No bench standing yet");
            CompanionActionResult result = ended(h, c[0], id[0]);
            h.assertTrue(result.success(), "He said «" + result.message() + "» | " + report(c[0]));
            h.assertTrue(c[0].getBlockY() >= h.absolutePos(new BlockPos(0, GROUND + 1, 0)).getY(), "He came from below the surface | " + report(c[0]));
            oneBenchInTheBag(h, c[0]);
        });
    }

    /** The stone he is bringing is not made into a pickaxe. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void makesNoPickaxeOfTheStoneHeIsBringing(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        h.assertTrue(c.startWork("give_items", "minecraft:cobblestone", 32).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(!result.success(), "He said «" + result.message() + "» | " + report(c));
            h.assertTrue(count(c, Items.COBBLESTONE) == 32 && count(c, Items.STONE_PICKAXE) == 0, "Spent: " + report(c));
        });
    }

    /** Half of the one stack is asked for: the other half makes the pickaxe. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void makesAPickaxeOfTheFreeHalfOfAStack(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        givesWithAPickaxeOfTheRest(h, c, "minecraft:cobblestone", 32, () -> count(c, Items.COBBLESTONE) <= 29);
    }

    /** One stack is what was asked for, the other is free. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void makesAPickaxeOfTheStackNotAskedFor(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        c.setItem(2, new ItemStack(Items.COBBLESTONE, 32));
        givesWithAPickaxeOfTheRest(h, c, "minecraft:cobblestone", 32, () -> count(c, Items.COBBLESTONE) <= 29);
    }

    /** Five free: two go into the way up before the pickaxe is wanted, three are just enough for it. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void makesAPickaxeOfTheLastFreeCobblestones(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 37));
        givesWithAPickaxeOfTheRest(h, c, "minecraft:cobblestone", 32, () -> count(c, Items.COBBLESTONE) == 0);
    }

    /** One free cobblestone is no pickaxe: the 32 asked for are not touched. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void makesNoPickaxeWithOneFreeCobblestone(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 33));
        refusesAndKeeps(h, c, "minecraft:cobblestone", 32, Items.COBBLESTONE);
    }

    /** The logs asked for are all the wood there is. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void makesNoPickaxeOfTheLogsHeIsBringing(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        refusesAndKeeps(h, c, "minecraft:oak_log", 4, Items.OAK_LOG);
    }

    /** The oak asked for lies before the birch: the craft takes the birch. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void craftsOfTheLogsNotAskedFor(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        c.setItem(2, new ItemStack(Items.BIRCH_LOG, 4));
        givesWithAPickaxeOfTheRest(h, c, "minecraft:oak_log", 4, () -> count(c, Items.BIRCH_LOG) < 4);
    }

    private static void givesWithAPickaxeOfTheRest(GameTestHelper h, CompanionEntity c, String item, int asked, java.util.function.BooleanSupplier spent) {
        h.assertTrue(c.startWork("give_items", item, asked).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success(), "He said «" + result.message() + "» | " + report(c));
            h.assertTrue(count(c, Items.STONE_PICKAXE) == 1 && spent.getAsBoolean(), "Not of the rest: " + report(c));
        });
    }

    private static void refusesAndKeeps(GameTestHelper h, CompanionEntity c, String item, int asked, net.minecraft.world.item.Item kept) {
        h.assertTrue(c.startWork("give_items", item, asked).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(!result.success(), "He said «" + result.message() + "» | " + report(c));
            h.assertTrue(count(c, kept) >= asked && count(c, Items.STONE_PICKAXE) == 0, "Spent: " + report(c));
        });
    }

    /** Asked for every stone pickaxe, the new one is his to give too: one is made, not one after another. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void makesOnePickaxeOnlyWhenTheNewOneIsAskedForToo(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        c.setItem(2, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(c.startWork("give_items", "minecraft:stone_pickaxe", 16).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(count(c, Items.STONE_PICKAXE) == 2, "He said «" + result.message() + "» | " + report(c));
        });
    }

    /**
     * A bag full of what he does not throw away: the bench has nowhere to go and stays by the foot of the stairs. It is his own, so the
     * stairs go by it all the same.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void climbsPastHisBenchWithNoCellToTakeItBack(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        fillOnceTheBenchStands(h, c, Items.DIAMOND);
        h.assertTrue(c.startWork("come", "", 1).success(), "«Ко мне» not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success(), "He said «" + result.message() + "» | " + report(c));
            h.assertTrue(c.getBlockY() >= h.absolutePos(new BlockPos(0, GROUND + 1, 0)).getY(), "He came from below the surface | " + report(c));
            h.assertTrue(benches(h) + count(c, Items.CRAFTING_TABLE) == 1, "The bench is lost | " + report(c));
        });
    }

    /** Asked for bread with a bag of rotten flesh: the junk not asked for makes room for the bench, the bread is not thrown. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void bringsTheBreadOutOfThePitThroughABagOfJunk(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        c.setItem(4, new ItemStack(Items.BREAD, 8));
        fillOnceTheBenchStands(h, c, Items.ROTTEN_FLESH);
        h.assertTrue(c.startWork("give_items", "minecraft:bread", 8).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success(), "He said «" + result.message() + "» | " + report(c));
            oneBenchInTheBag(h, c);
        });
    }

    /** The player comes down to him while he takes the bench up: «Я рядом» ends the order, and the bench is not left behind. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void takesTheBenchThoughThePlayerCameDownToHim(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        h.assertTrue(c.startWork("come", "", 1).success(), "«Ко мне» not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        boolean[] down = {false};
        h.onEachTick(() -> {
            if (down[0] || benches(h) == 0) return;
            down[0] = true;
            h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(c.getX(), c.getY(), c.getZ());
        });
        h.succeedWhen(() -> {
            h.assertTrue(down[0], "No bench standing yet");
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success(), "He said «" + result.message() + "» | " + report(c));
            oneBenchInTheBag(h, c);
        });
    }

    /** Every free cell filled as soon as the bench is down: none is left to take it back into. */
    private static void fillOnceTheBenchStands(GameTestHelper h, CompanionEntity c, net.minecraft.world.item.Item filler) {
        boolean[] full = {false};
        h.onEachTick(() -> {
            if (full[0] || benches(h) == 0) return;
            full[0] = true;
            for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).isEmpty()) c.setItem(slot, new ItemStack(filler, 64));
        });
    }

    /** In the pit with cobblestone and logs and no pickaxe. */
    private static CompanionEntity withMaterials(GameTestHelper h) {
        CompanionEntity c = pit(h);
        for (int slot = 0; slot < 6; slot++) c.setItem(slot, ItemStack.EMPTY);
        c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 32));
        c.setItem(1, new ItemStack(Items.OAK_LOG, 4));
        return c;
    }

    private static int benches(GameTestHelper h) {
        int n = 0;
        for (int x = CENTER - 4; x <= CENTER + PLAYER_EAST + 2; x++) for (int z = CENTER - 4; z <= CENTER + 4; z++) for (int y = GROUND - PIT_DEPTH; y <= GROUND + 3; y++)
            if (h.getBlockState(new BlockPos(x, y, z)).is(Blocks.CRAFTING_TABLE)) n++;
        return n;
    }

    private static void oneBenchInTheBag(GameTestHelper h, CompanionEntity c) {
        h.assertTrue(benches(h) == 0 && count(c, Items.CRAFTING_TABLE) == 1, benches(h) + " benches standing | " + report(c));
    }
}
