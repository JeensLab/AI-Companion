package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAutonomy;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFacts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Ore like a player: the right pickaxe, only ore he can see, the whole vein, back up, nothing lost. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOreTests {
    private static final int SURFACE = 6; // feet level above the top layer of the buried arena

    /** Iron in a stone wall in sight: mined with the stone pickaxe, the raw iron picked up, the pickaxe worn. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void ironInAWallIsMinedWithAStonePickaxe(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && result.success() && result.message().contains("прибавилось 1"), report(companion));
            h.assertTrue(h.getBlockState(ore).isAir() && count(companion, Items.RAW_IRON) == 1, "No real raw iron: " + companion.getStoredItemsSummary());
            h.assertTrue(companion.getMainHandItem().is(Items.STONE_PICKAXE) && companion.getMainHandItem().getDamageValue() >= 1, "Pickaxe not used");
        });
    }

    /** Three iron blocks in a row into the wall, only the first one in sight: the whole vein is taken. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void theWholeVeinIsMined(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int x = 20; x <= 22; x++) h.setBlock(new BlockPos(x, 1, 16), Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", 3).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.RAW_IRON) == 3, report(companion));
            for (int x = 20; x <= 22; x++) h.assertTrue(h.getBlockState(new BlockPos(x, 1, 16)).isAir(), "Vein block left at x=" + x);
        });
    }

    /**
     * Iron buried in the ground, no cave, in sight over a thin peephole to its top face (one he cannot walk, running over the heads of his
     * steps): a player's tunnel, stairs down and then straight, never a shaft. The stone of the tunnel is picked up too, and Oleg walks back
     * up his own stairs.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void buriedOreIsReachedByATunnelNotAShaft(GameTestHelper h) {
        CompanionEntity companion = buried(h);
        BlockPos ore = new BlockPos(16, 3, 23); h.setBlock(ore, Blocks.IRON_ORE);
        var cut = CompanionOreSight.peep(h, companion, ore, Direction.UP);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.RAW_IRON) == 1, report(companion));
            h.assertTrue(h.getBlockState(ore).isAir(), "Ore still there");
            Integer stand = CompanionOreSight.firstStandY(h, companion);
            h.assertTrue(stand != null && stand >= SURFACE - 1, "His stairs began in a pit: stand at " + stand + CompanionOreSight.cells(h, cut, new BlockPos(10, 1, 14), new BlockPos(22, SURFACE - 1, 26)));
            int deepestColumn = 0;
            for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) {
                int column = 0;
                for (int y = 1; y < SURFACE; y++) if (h.getBlockState(new BlockPos(x, y, z)).isAir()) column++;
                deepestColumn = Math.max(deepestColumn, column);
            }
            h.assertTrue(deepestColumn <= 3, "Dug a shaft: deepest column " + deepestColumn);
            // The line runs over the heads of his steps and opens most of their cells; he digs the rest, three at least, and the ore.
            int own = CompanionOreSight.dug(h, cut, new BlockPos(1, 1, 1), new BlockPos(30, SURFACE - 1, 30));
            h.assertTrue(own >= 4, "Only " + own + " cells dug of his own: not his stairs:" + CompanionOreSight.cells(h, cut, new BlockPos(10, 1, 14), new BlockPos(22, SURFACE - 1, 26)));
            h.assertTrue(count(companion, Items.COBBLESTONE) + count(companion, Items.DIRT) > 0, "Tunnel blocks not picked up");
            h.assertTrue(companion.getY() >= h.absolutePos(new BlockPos(0, SURFACE, 0)).getY() - .01, "Did not climb back out: " + companion.position());
        });
    }

    /** Iron buried in the ground, no cave, no way to see it: he does not know of it. No tunnel, no shaft, nothing dug; the refusal says so. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void buriedOreIsNotFoundAndNothingIsDug(GameTestHelper h) {
        CompanionEntity companion = buried(h);
        BlockPos ore = new BlockPos(16, 3, 23); h.setBlock(ore, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && !result.success() && result.message().contains("Не вижу рядом руды"), report(companion) + " | " + result);
            h.assertTrue(h.getBlockState(ore).is(Blocks.IRON_ORE) && count(companion, Items.RAW_IRON) == 0, "Ore taken: " + report(companion));
            for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) for (int y = 1; y < SURFACE; y++)
                h.assertTrue(!h.getBlockState(new BlockPos(x, y, z)).isAir(), "Dug at " + x + "," + y + "," + z);
        });
    }

    /**
     * The coal lies on the wall of a pit three deep: he drops into it, mines it, and cannot walk out. The order must not end with him
     * in the pit: he digs a stair up and reports from the surface.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void anOreOrderLeavesThePitItEndedIn(GameTestHelper h) {
        int top = 7;
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int x = 8; x <= 24; x++) for (int z = 8; z <= 24; z++) for (int y = 1; y < top; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        // Two blocks wide: from the lip the coal on the far wall is in sight with room to spare (a one-wide shaft hides it at a hair's breadth).
        for (int x = 20; x <= 21; x++) for (int y = 4; y < top; y++) h.setBlock(new BlockPos(x, y, 20), Blocks.AIR);
        h.setBlock(new BlockPos(22, 4, 20), Blocks.COAL_ORE);
        // At the lip of the pit: the coal on its wall is in his sight from there.
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 19, top, 20);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        bind(h, companion);
        // He stands where he was put: his eyes are where the test aimed them, not wherever following the far player has taken him by the first look.
        companion.setFollowing(false);
        // The player is away: an order that ends beside the player ends where it stands, and this one is about the way out of a pit.
        BlockPos away = h.absolutePos(new BlockPos(2, top, 2));
        h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId()).teleportTo(away.getX() + .5, away.getY(), away.getZ() + .5);
        h.assertTrue(companion.startWork("mine_ore", "coal", 1).success(), "Ore order not accepted");
        boolean[] started = {false};
        h.onEachTick(() -> {
            if (companion.hasActiveWorkOrder()) { started[0] = true; return; }
            if (!started[0]) return;
            int y = companion.blockPosition().getY() - h.absolutePos(BlockPos.ZERO).getY();
            h.assertTrue(count(companion, Items.COAL) >= 1, "No coal | " + report(companion));
            h.assertTrue(y >= top, "The order ended in the pit, at " + y + " | " + report(companion));
            h.succeed();
        });
    }

    /**
     * The same pit, but he is in the air when the order first asks whether a walk leads out of it (he has fallen from the ore under his
     * feet, and the drop is picked up mid-fall): no search runs in the air, and that is no answer of «there is a way out». He is held
     * hovering for a while once he has the coal, then let fall; the order must still dig him out.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void anOreOrderAirborneWhenItAsksForTheWayOutStillLeavesThePit(GameTestHelper h) {
        int top = 7;
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int x = 8; x <= 24; x++) for (int z = 8; z <= 24; z++) for (int y = 1; y < top; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        // Two blocks wide: from the lip the coal on the far wall is in sight with room to spare (a one-wide shaft hides it at a hair's breadth).
        for (int x = 20; x <= 21; x++) for (int y = 4; y < top; y++) h.setBlock(new BlockPos(x, y, 20), Blocks.AIR);
        h.setBlock(new BlockPos(22, 4, 20), Blocks.COAL_ORE);
        // At the lip of the pit: the coal on its wall is in his sight from there.
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 19, top, 20);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        bind(h, companion);
        // He stands where he was put: his eyes are where the test aimed them, not wherever following the far player has taken him by the first look.
        companion.setFollowing(false);
        // The player is away: an order that ends beside the player ends where it stands, and this one is about the way out of a pit.
        BlockPos away = h.absolutePos(new BlockPos(2, top, 2));
        h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId()).teleportTo(away.getX() + .5, away.getY(), away.getZ() + .5);
        h.assertTrue(companion.startWork("mine_ore", "coal", 1).success(), "Ore order not accepted");
        boolean[] started = {false};
        int[] hovered = {0};
        h.onEachTick(() -> {
            if (companion.hasActiveWorkOrder()) {
                started[0] = true;
                boolean hold = count(companion, Items.COAL) >= 1 && hovered[0] < 60 && companion.blockPosition().getY() - h.absolutePos(BlockPos.ZERO).getY() < top - 1;
                if (hold && hovered[0] == 0) companion.setPos(companion.getX(), companion.getY() + .6, companion.getZ());
                if (hold) hovered[0]++;
                companion.setNoGravity(hold);
                return;
            }
            companion.setNoGravity(false);
            if (!started[0]) return;
            int y = companion.blockPosition().getY() - h.absolutePos(BlockPos.ZERO).getY();
            h.assertTrue(hovered[0] > 0, "He was never held in the air: the test did not run | " + report(companion));
            h.assertTrue(y >= top, "The order ended in the pit, at " + y + " | " + report(companion));
            h.succeed();
        });
    }

    /**
     * The tunnel to a coal he sees at the end of a row of stone (over a thin peephole through the bedrock beside the row) meets another coal
     * inside the rock, which shows him no face: his own tunnel opens it, it fills the order of one, and the rest of the tunnel is no longer
     * his to dig: the ore he was sent to is left standing.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aVeinOnTheTunnelThatFillsTheOrderEndsTheTunnel(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        // Bedrock from x 20 to the wall of the arena with one row of stone two high into it, ending at the far coal: the only tunnel to it is that row.
        for (int x = 20; x <= 31; x++) for (int z = 10; z <= 22; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), z == 16 && y <= 2 && x <= 28 ? Blocks.STONE : Blocks.BEDROCK);
        BlockPos far = new BlockPos(28, 1, 16), onTheWay = new BlockPos(22, 1, 16), nextCell = new BlockPos(23, 1, 16);
        h.setBlock(far, Blocks.COAL_ORE); h.setBlock(onTheWay, Blocks.COAL_ORE);
        // North of the row: the line of sight to the far coal's north face runs through the bedrock beside the row, never into the row.
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 12);
        bind(h, companion);
        companion.setFollowing(false);
        var cut = CompanionOreSight.peep(h, companion, far, Direction.NORTH);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "coal", 1).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(count(companion, Items.COAL) == 1 && h.getBlockState(onTheWay).isAir(), "Not the coal on the way: " + report(companion) + CompanionOreSight.cells(h, cut, new BlockPos(16, 1, 10), new BlockPos(29, 2, 22)));
            // His own tunnel along the row up to the coal on the way, and not a cell past it.
            for (int x = 20; x <= 22; x++) for (int y = 1; y <= 2; y++) h.assertTrue(h.getBlockState(new BlockPos(x, y, 16)).isAir(), "No tunnel at " + x + "," + y + ": " + report(companion));
            h.assertTrue(!h.getBlockState(nextCell).isAir() && !h.getBlockState(nextCell.above()).isAir() && h.getBlockState(far).is(Blocks.COAL_ORE),
                    "He dug on after the order was filled: " + report(companion));
        });
    }

    /**
     * A coal with a pocket of air behind it (no open face to him) and another coal on the way to it, all inside the rock: neither is
     * known to him, so neither is taken and nothing is dug.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void coalInsideTheRockIsNotFoundEvenWithAPocketBehindIt(GameTestHelper h) {
        CompanionEntity companion = buried(h);
        BlockPos far = new BlockPos(16, 3, 24), onTheWay = new BlockPos(16, 4, 22), farEnd = new BlockPos(16, 3, 23);
        h.setBlock(far, Blocks.COAL_ORE); h.setBlock(new BlockPos(16, 3, 25), Blocks.AIR);
        h.setBlock(onTheWay, Blocks.COAL_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "coal", 1).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && !result.success() && result.message().contains("Не вижу рядом руды"), report(companion) + " | " + result);
            h.assertTrue(count(companion, Items.COAL) == 0 && h.getBlockState(onTheWay).is(Blocks.COAL_ORE) && h.getBlockState(far).is(Blocks.COAL_ORE)
                    && !h.getBlockState(farEnd).isAir(), "Coal taken or rock dug: " + report(companion));
        });
    }

    /**
     * Coal in a cave he walked down to by a ramp (from the top he sees it down the ramp, over a thin peephole through the ceiling of its lower
     * end): that is no pit. He takes it where he stands, cuts no stair up through the rock and does not walk back up to where the order began
     * (and never says he is not out yet).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void coalInACaveDownARampIsMinedWhereHeStands(GameTestHelper h) {
        int top = 7;
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int x = 8; x <= 28; x++) for (int z = 8; z <= 28; z++) for (int y = 1; y < top; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int k = 0; k <= 4; k++) for (int y = 6 - k; y <= 8 - k; y++) h.setBlock(new BlockPos(13 + k, y, 20), Blocks.AIR);
        for (int x = 18; x <= 24; x++) for (int z = 18; z <= 22; z++) for (int y = 2; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        BlockPos coal = new BlockPos(25, 2, 20);
        h.setBlock(coal, Blocks.COAL_ORE);
        // On top, in line with the ramp: the order begins up here.
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 11, top, 20);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        bind(h, companion);
        // He stands where he was put: his eyes are where the test aimed them, not wherever following the far player has taken him by the first look.
        companion.setFollowing(false);
        CompanionOreSight.peep(h, companion, coal);
        // The player stays far from the ramp and the cave: no walk back is cut short by his coming near.
        BlockPos far = h.absolutePos(new BlockPos(2, top, 2));
        h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId()).teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        h.assertTrue(companion.startWork("mine_ore", "coal", 1).success(), "Ore order not accepted");
        boolean[] started = {false};
        h.onEachTick(() -> {
            if (companion.hasActiveWorkOrder()) { started[0] = true; return; }
            if (!started[0]) return;
            int y = companion.blockPosition().getY() - h.absolutePos(BlockPos.ZERO).getY();
            h.assertTrue(count(companion, Items.COAL) >= 1 && h.getBlockState(coal).isAir(), "No coal | " + report(companion));
            h.assertTrue(y <= top - 3, "He walked back up out of the cave, at " + y + " | " + report(companion));
            h.assertTrue(!companion.getLastTaskResult().contains("выбрался"), "He says he is not out yet | " + report(companion));
            h.succeed();
        });
    }

    /** Lava right behind the ore: it is not dug, the reason is said, nothing spills. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void oreNextToLavaIsLeftAlone(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        h.setBlock(new BlockPos(21, 1, 16), Blocks.LAVA);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(!companion.didLastTaskSucceed() && companion.getLastTaskResult().contains("лава"), companion.getLastTaskResult());
            h.assertTrue(h.getBlockState(ore).is(Blocks.IRON_ORE) && h.getBlockState(new BlockPos(19, 1, 16)).isAir(), "Ore dug or lava spilled");
        });
    }

    /** Only a wooden pickaxe: iron needs stone, so a stone pickaxe is made at the bench from the cobblestone, then the iron is mined. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void woodenPickaxeIsReplacedForIron(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        h.setBlock(new BlockPos(14, 1, 16), Blocks.CRAFTING_TABLE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_PICKAXE));
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 3)); companion.setItem(1, new ItemStack(Items.STICK, 2));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.RAW_IRON) == 1, report(companion));
            // The 3 cobblestone and 2 sticks went into the pickaxe; one new cobblestone comes from the block over the ore.
            h.assertTrue(count(companion, Items.STONE_PICKAXE) == 1 && count(companion, Items.STICK) == 0 && count(companion, Items.COBBLESTONE) <= 1,
                    "No stone pickaxe made: " + companion.getStoredItemsSummary());
        });
    }

    /** Gold with only a stone pickaxe and no iron: refused at once as blocked, with the reason; the gold is not wasted. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void goldWithoutAnIronPickaxeIsRefusedHonestly(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.GOLD_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:gold_ore", 1).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && result.status() == CompanionActionResult.Status.BLOCKED && result.message().contains("железная кирка"), "Result: " + result);
            h.assertTrue(h.getBlockState(ore).is(Blocks.GOLD_ORE) && count(companion, Items.STONE_PICKAXE) == 1, "Gold wasted or pickaxe lost");
        });
    }

    /** Three iron ingots in the bag are enough: an iron pickaxe is made, and the gold is really mined. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void ironIngotsBecomeAPickaxeForGold(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.GOLD_ORE);
        h.setBlock(new BlockPos(14, 1, 16), Blocks.CRAFTING_TABLE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 3)); companion.setItem(1, new ItemStack(Items.STICK, 2));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:gold_ore", 1).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.RAW_GOLD) == 1, report(companion));
            h.assertTrue(count(companion, Items.IRON_PICKAXE) == 1 && count(companion, Items.IRON_INGOT) == 0, "No iron pickaxe: " + companion.getStoredItemsSummary());
        });
    }

    /** «Добудь и переплавь железо» as the model plans it: ore first, then everything raw into the furnace. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void mineThenSmeltAsOnePlan(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        h.setBlock(new BlockPos(20, 1, 16), Blocks.IRON_ORE); h.setBlock(new BlockPos(20, 2, 16), Blocks.IRON_ORE);
        h.setBlock(new BlockPos(14, 1, 18), Blocks.FURNACE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.COAL, 1));
        var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString(
                "[{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":2},{\"action\":\"smelt_items\",\"item\":\"minecraft:raw_iron\"}]"));
        var future = CompanionPlanRunner.run(plan, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-ore-plan", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            var outcome = future.join();
            h.assertTrue(outcome.skipped().isEmpty() && outcome.report().contains("прибавилось 2") && outcome.report().contains("Переплавил"), outcome.report());
            h.assertTrue(count(companion, Items.IRON_INGOT) == 2 && count(companion, Items.RAW_IRON) == 0, "Wrong result: " + companion.getStoredItemsSummary());
        });
    }

    /** Leaving the world in the middle: the save says the work was active, the bag keeps what was mined, nothing is doubled. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void savingMidWayLosesNothing(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int x = 20; x <= 22; x++) h.setBlock(new BlockPos(x, 1, 16), Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 3).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(companion.isWorking() && count(companion, Items.RAW_IRON) >= 1, "Waiting for the first raw iron");
            CompoundTag saved = new CompoundTag();
            companion.addAdditionalSaveData(saved);
            CompanionEntity reloaded = AICompanionMod.COMPANION.get().create(h.getLevel());
            reloaded.readAdditionalSaveData(saved);
            h.assertTrue(saved.getBoolean("WorkActive") && !reloaded.isWorking(), "Work state not saved honestly");
            h.assertTrue(count(reloaded, Items.RAW_IRON) == count(companion, Items.RAW_IRON) && count(reloaded, Items.STONE_PICKAXE) == 1, "Bag changed on reload");
            h.assertTrue(reloaded.getLastTaskResult().contains("прервалась"), "No honest note: " + reloaded.getLastTaskResult());
        });
    }

    /** The plan format, the quick command and the wording: kinds by any name, large counts split, wrong kinds refused. */
    @GameTest(template = "tall_tree")
    public static void oreProtocolAndLocalCommand(GameTestHelper h) {
        var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"mine_ore\",\"item\":\"minecraft:raw_iron\",\"count\":40}]"));
        h.assertTrue(plan.size() == 3 && plan.stream().allMatch(step -> step.item().equals("minecraft:iron_ore"))
                && plan.stream().mapToInt(PlannedAction::count).sum() == 40, "Split or kind wrong: " + plan);
        h.assertTrue(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"mine_ore\",\"item\":\"minecraft:deepslate_diamond_ore\"}]"))
                .getFirst().item().equals("minecraft:diamond_ore"), "Deepslate ore not understood");
        boolean refused = false;
        try { CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"mine_ore\",\"item\":\"minecraft:obsidian\"}]")); } catch (IllegalStateException e) { refused = true; }
        h.assertTrue(refused, "Unknown ore accepted");
        PlannedAction five = CompanionWorkCommands.parse("Олег, добудь 5 железа", "Олег");
        h.assertTrue(five != null && five.type().equals("mine_ore") && five.item().equals("minecraft:iron_ore") && five.count() == 5, "Quick command: " + five);
        PlannedAction coal = CompanionWorkCommands.parse("добудь угля", "Олег");
        h.assertTrue(coal != null && coal.item().equals("minecraft:coal_ore") && coal.count() == 4, "Coal without number: " + coal);
        PlannedAction stone = CompanionWorkCommands.parse("добудь камень", "Олег");
        h.assertTrue(stone != null && stone.type().equals("gather_stone"), "Stone command broken: " + stone);
        h.assertTrue(CompanionDialogue.describe(plan.getFirst()).startsWith("добыть железо"), "Skipped-step wording");
        h.succeed();
    }

    /** Nether quartz ore two blocks into a netherrack wall, in sight over a thin peephole: dug through the netherrack with a wooden pickaxe; a second ore beside lava is left alone. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void quartzOreInNetherrackIsMinedThroughTheRock(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        for (int x = 20; x <= 23; x++) for (int z = 10; z <= 22; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.NETHERRACK);
        BlockPos ore = new BlockPos(22, 1, 16); h.setBlock(ore, Blocks.NETHER_QUARTZ_ORE);
        BlockPos lavaOre = new BlockPos(22, 1, 20); h.setBlock(lavaOre, Blocks.NETHER_QUARTZ_ORE);
        h.setBlock(new BlockPos(23, 1, 20), Blocks.LAVA);
        CompanionOreSight.peep(h, companion, ore); CompanionOreSight.peep(h, companion, lavaOre);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:quartz_ore", 1).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.QUARTZ) >= 1, report(companion) + " " + companion.getLastTaskResult());
            h.assertTrue(h.getBlockState(ore).isAir() && h.getBlockState(lavaOre).is(Blocks.NETHER_QUARTZ_ORE) && h.getBlockState(new BlockPos(23, 1, 20)).is(Blocks.LAVA), "Ore not dug or lava touched");
            h.assertTrue(count(companion, Items.NETHERRACK) > 0, "No tunnel through the netherrack: " + companion.getStoredItemsSummary());
        });
    }

    /** Plan only: quartz is named by its item, its ore or its word; the plan and the codec dig one block of ore per quartz. */
    @GameTest(template = "tall_tree")
    public static void quartzIsAnOreKindAndPlannedAsMining(GameTestHelper h) {
        for (String name : new String[]{"quartz", "minecraft:quartz", "minecraft:nether_quartz_ore"})
            h.assertTrue(dev.aicompanion.entity.CompanionOre.Kind.of(name) == dev.aicompanion.entity.CompanionOre.Kind.QUARTZ, "Kind of " + name);
        // From the overworld the quartz is mined in the Nether, through a lit portal (CompanionErrand); in the Nether on the errand, there.
        var portal = new dev.aicompanion.entity.CompanionObtain.Trip(h.absolutePos(new BlockPos(3, 2, 3)), false);
        var plan = dev.aicompanion.entity.CompanionObtain.plan(h.getLevel(), java.util.List.of(), false, "minecraft:quartz", 5, null, null, portal);
        h.assertTrue(!plan.refused() && plan.steps().stream().anyMatch(step -> step.type().equals("mine_ore") && step.item().equals("minecraft:quartz_ore") && step.count() == 5),
                "Quartz plan: " + plan);
        h.assertTrue(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"mine_ore\",\"item\":\"minecraft:quartz\"}]"))
                .getFirst().item().equals("minecraft:quartz_ore"), "Codec does not take quartz");
        h.succeed();
    }

    /** A stone pickaxe in his hand is no reason to leave the iron one in the bag: the ore is taken with the pickaxe that breaks it fastest. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void theBetterPickaxeInTheBagTakesTheOre(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && result.success(), report(companion));
            h.assertTrue(h.getBlockState(ore).isAir() && count(companion, Items.RAW_IRON) == 1, "No real raw iron: " + companion.getStoredItemsSummary());
            h.assertTrue(damage(companion, Items.IRON_PICKAXE) >= 1, "The iron pickaxe in the bag did not take the ore: " + companion.getStoredItemsSummary());
            h.assertTrue(damage(companion, Items.STONE_PICKAXE) == 0, "The stone pickaxe from his hand took the ore: " + companion.getStoredItemsSummary());
        });
    }

    /** Iron inside the wall with no open face at all: he does not know of it, so there is no tunnel and no ore. The refusal names the ore. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void oreBehindStoneIsNotFound(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(21, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && !result.success() && result.message().contains("Не вижу рядом руды «железная руда»"), report(companion) + " | " + result);
            h.assertTrue(h.getBlockState(ore).is(Blocks.IRON_ORE) && h.getBlockState(new BlockPos(20, 1, 16)).is(Blocks.STONE), "He dug towards ore he cannot see");
        });
    }

    /** The ore has a free face, but it opens into a sealed pocket in the rock: no line of sight, so it is not found. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void oreOpenOnlyIntoASealedCavityIsNotFound(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(21, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        h.setBlock(new BlockPos(22, 1, 16), Blocks.AIR);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && !result.success() && result.message().contains("Не вижу рядом руды"), report(companion) + " | " + result);
            h.assertTrue(h.getBlockState(ore).is(Blocks.IRON_ORE) && h.getBlockState(new BlockPos(20, 1, 16)).is(Blocks.STONE), "He dug towards ore he cannot see");
        });
    }

    /** The same wall with a notch in it: the ore's face is open towards him with a clear line, so it is found and mined. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void oreWithAnOpenFaceTowardsHimIsFound(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(21, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        h.setBlock(new BlockPos(20, 1, 16), Blocks.AIR);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && result.success() && count(companion, Items.RAW_IRON) == 1, report(companion) + " | " + result);
            h.assertTrue(h.getBlockState(ore).isAir(), "Ore still there");
        });
    }

    /** Ore in plain sight but twenty blocks off: past what he picks out with his eyes, so it is not found. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void oreInPlainSightBeyondSixteenBlocksIsNotFound(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        companion.setFollowing(false);
        Vec3 stand = h.absoluteVec(new Vec3(2.5, 1, 16.5));
        companion.teleportTo(stand.x, stand.y, stand.z);
        // The player beside him: he would look once more from the player's place.
        h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId()).teleportTo(stand.x, stand.y, stand.z);
        BlockPos ore = new BlockPos(22, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        refused(h, companion, ore, ore);
    }

    /** The ore's only open face looks away from him, into the open air behind a wall two blocks thick: no line to it, so it is not found and the wall is not dug. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void oreWhoseOpenFaceLooksAwayFromHimIsNotFound(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        for (int x = 20; x <= 21; x++) for (int z = 10; z <= 22; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        BlockPos ore = new BlockPos(21, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        refused(h, companion, ore, new BlockPos(20, 1, 16));
    }

    /** The ore's only open face looks into lava (a pocket in the wall, lava in it): lava is no open face, so it is not found. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void oreOpenOnlyIntoLavaIsNotFound(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(22, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        for (int x = 20; x <= 21; x++) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, 16), Blocks.LAVA);
        refused(h, companion, ore, ore);
    }

    /** The ore has an open face turned to him, but the line to it runs through lava (it has no shape, a player sees nothing through it): not found. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void oreSeenOnlyAcrossLavaIsNotFound(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(22, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        h.setBlock(new BlockPos(21, 1, 16), Blocks.AIR);
        for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(20, y, 16), Blocks.LAVA);
        refused(h, companion, ore, ore);
    }

    /** Water is clear: ore on the bottom of a pond one block deep, in plain sight, is found (whether it can be taken is another question). */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void oreUnderShallowWaterInSightIsFound(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        for (BlockPos around : new BlockPos[]{new BlockPos(19, 1, 16), new BlockPos(21, 1, 16), new BlockPos(20, 1, 15), new BlockPos(20, 1, 17)}) h.setBlock(around, Blocks.STONE);
        h.setBlock(new BlockPos(20, 2, 16), Blocks.WATER);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && !result.message().contains("Не вижу рядом руды"), "Ore under water not seen: " + report(companion) + " | " + result);
        });
    }

    /** Orders iron and expects the refusal «не вижу»: the ore stands, and so does the stone of {@code front} (nothing was dug towards it). */
    private static void refused(GameTestHelper h, CompanionEntity companion, BlockPos ore, BlockPos front) {
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && !result.success() && result.message().contains("Не вижу рядом руды") && h.getBlockState(ore).is(Blocks.IRON_ORE), report(companion) + " | " + result);
            h.assertTrue(front == ore || h.getBlockState(front).is(Blocks.STONE), "He dug towards ore he cannot see");
        });
    }

    /**
     * Five hundred coal ores over his head, each with an open face turned to his eyes but shut off from him by rock, and one coal on the floor
     * ten blocks off in plain sight, farther than most of them. One look casts at most {@code CompanionOre.RAYS_PER_LOOK} rays, the nearest
     * ore first, so the facts of a goal (one look) do not see the coal on the floor; «добудь угля» searches over many calls and does.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void oneLookStopsAtSixtyFourRaysAndTheOrderLooksOn(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        // All of it lies in the one chunk he stands in, over his head: a floor of stone, a hollow, a layer of coal, a hollow, a layer of coal, a roof.
        // Each ore has the hollow under it (a face turned to his eyes) and the stone floor between, so every ore costs a ray and none is seen.
        BlockPos here = h.absolutePos(new BlockPos(16, 1, 16));
        int x0 = 16 - (here.getX() & 15), z0 = 16 - (here.getZ() & 15);
        for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
            h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
            h.setBlock(new BlockPos(x, 5, z), Blocks.AIR);
            h.setBlock(new BlockPos(x, 6, z), Blocks.COAL_ORE);
            h.setBlock(new BlockPos(x, 7, z), Blocks.AIR);
            h.setBlock(new BlockPos(x, 8, z), Blocks.COAL_ORE);
            h.setBlock(new BlockPos(x, 9, z), Blocks.STONE);
        }
        BlockPos floor = new BlockPos(16, 1, 26); h.setBlock(floor, Blocks.COAL_ORE);
        h.assertFalse(CompanionFacts.of(companion).coalInSight(), "One look saw past more hidden ore than its rays");
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:coal_ore", 1).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.COAL) == 1 && h.getBlockState(floor).isAir(), "Not the coal on the floor: " + report(companion));
        });
    }

    /** Autonomy with the coal inside the wall: no coal deed is taken up, whatever the stock (the control below shows it is taken for coal in sight). */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void autonomyDoesNotGoForCoalBehindStone(GameTestHelper h) {
        CompanionEntity companion = autonomyArena(h, false);
        h.onEachTick(() -> {
            h.assertTrue(!companion.autonomy().deedName().contains("угл") && count(companion, Items.COAL) == 0, "Went for hidden coal: " + companion.autonomy().deedName());
            if (h.getTick() >= 400) h.succeed();
        });
    }

    /** Control of the test above: the same arena with the coal's face open towards him, the deed is taken up. */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void autonomyGoesForCoalInSight(GameTestHelper h) {
        CompanionEntity companion = autonomyArena(h, true);
        h.succeedWhen(() -> h.assertTrue(companion.autonomy().deedName().contains("угл") || count(companion, Items.COAL) > 0, "No coal deed: " + companion.autonomy().taskPreview()));
    }

    /**
     * Review of #405: iron at x=20 and x=22 with air between, the back block's only open face is the west one, shut off by the front block. One
     * order for two: the first is mined, and the look after that break sees the second one, so the order does not end with «1 из 2».
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void oreOpenedByTheFirstBreakIsMinedInTheSameOrder(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos front = new BlockPos(20, 1, 16), back = new BlockPos(22, 1, 16);
        h.setBlock(front, Blocks.IRON_ORE); h.setBlock(back, Blocks.IRON_ORE); h.setBlock(new BlockPos(21, 1, 16), Blocks.AIR);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", 2).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.RAW_IRON) == 2, report(companion) + " | " + companion.getLastTaskResult());
            h.assertTrue(h.getBlockState(front).isAir() && h.getBlockState(back).isAir(), "Ore left in the wall");
        });
    }

    /**
     * Review of #405: the work zone is centred where autonomy was switched on, and the coal lies at its edge (20 blocks off the centre, inside the
     * radius 24) but five blocks from him. His sight counts from him, the zone from its centre, so the coal errand starts.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void autonomyGoesForCoalInSightAtTheEdgeOfTheWorkZone(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.OAK_LOG, CompanionAutonomy.WOOD_STOCK));
        companion.setItem(1, new ItemStack(Items.COBBLESTONE, CompanionAutonomy.STONE_STOCK));
        Vec3 centre = h.absoluteVec(new Vec3(4.5, 1, 16.5)), now = h.absoluteVec(new Vec3(19.5, 1, 16.5));
        companion.teleportTo(centre.x, centre.y, centre.z);
        companion.autonomy().setEnabled(true);
        companion.teleportTo(now.x, now.y, now.z);
        h.setBlock(new BlockPos(24, 1, 16), Blocks.COAL_ORE);
        h.succeedWhen(() -> h.assertTrue(companion.autonomy().deedName().contains("угл") || count(companion, Items.COAL) > 0, "No coal deed: " + companion.autonomy().taskPreview()));
    }

        /**
     * Review of #405 with the promise: an open flat, the order begins at x=4 and asks for three iron. Iron A lies in the open at x=12, in
     * sight; iron B at x=14 sits in a stone cage with an air gap at x=13 that A shuts (A and B do not touch, so the vein does not take B:
     * only the re-look can), so B is not seen until A is mined; iron C at x=22 is in the open, but 18 blocks from the start (outside the
     * sixteen-block box). A is mined, and the look after that break, from where he stands now, sees B inside the zone; C stays. The
     * promise is what the box gives, two, and the order meets it with the two blocks inside the zone, never the one outside it.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void relookKeepsTheZoneOfTheOrderAndTakesOreInsideIt(GameTestHelper h) {
        for (int x = 0; x < 48; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 4, 1, 16);
        bind(h, companion);
        BlockPos a = new BlockPos(12, 1, 16), gap = new BlockPos(13, 1, 16), b = new BlockPos(14, 1, 16), c = new BlockPos(22, 1, 16);
        h.setBlock(a, Blocks.IRON_ORE); h.setBlock(b, Blocks.IRON_ORE); h.setBlock(c, Blocks.IRON_ORE);
        for (BlockPos cage : new BlockPos[]{gap.above(), gap.north(), gap.south(), b.above(), b.north(), b.south(), b.east()}) h.setBlock(cage, Blocks.STONE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", 3).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed(), "The promised two were not met: " + report(companion) + " | " + companion.getLastTaskResult());
            h.assertTrue(h.getBlockState(a).isAir() && h.getBlockState(b).isAir(), "The ore inside the zone was not mined: " + report(companion) + " | " + companion.getLastTaskResult());
            h.assertTrue(h.getBlockState(c).is(Blocks.IRON_ORE) && count(companion, Items.RAW_IRON) == 2, "Took the ore outside the zone: " + report(companion));
        });
    }

        /** With the player's search distance at sixty-four the order's box is sixty-four too: iron eighteen across from its start is taken, not cut to the old sixteen. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void anOrderAtTheDefaultSearchRadiusTakesOreInsideSixtyFour(GameTestHelper h) {
        for (int x = 0; x < 48; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 4, 1, 16);
        bind(h, companion);
        companion.setSearchRadius(64);
        BlockPos a = new BlockPos(12, 1, 16), c = new BlockPos(22, 1, 16);
        h.setBlock(a, Blocks.IRON_ORE); h.setBlock(c, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", 2).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(h.getBlockState(a).isAir() && h.getBlockState(c).isAir() && count(companion, Items.RAW_IRON) == 2,
                    "The order did not look as far as the player's setting: " + report(companion));
        });
    }

        /** Review of #405 with the promise: the look after the break finds no more ore, and the order ends once with the one block it promised, not «1 из 2» and not looking again and again. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aReLookThatFindsNothingEndsTheOrder(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(20, 1, 16);
        h.setBlock(ore, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "iron", 2).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            String said = companion.getLastTaskResult();
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.RAW_IRON) == 1 && h.getBlockState(ore).isAir(), report(companion) + " | " + said);
            h.assertTrue(said.contains("Добыл 1 блок") && !said.contains("из 2"), said);
        });
    }

/**
     * One iron ore on the face of the wall and three more buried in the stone behind it: the promise is the one he sees. The order
     * mines that block, is done with it and never names the hidden ones («1 из 4» / «1 из 3» over ore nobody saw).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void oneVisibleOreWithThreeHiddenInStonePromisesOne(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos visible = new BlockPos(20, 1, 16);
        h.setBlock(visible, Blocks.IRON_ORE);
        List<BlockPos> hidden = List.of(new BlockPos(22, 1, 16), new BlockPos(22, 1, 17), new BlockPos(22, 1, 18));
        for (BlockPos pos : hidden) h.setBlock(pos, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 4).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && result.success(), "The hidden ore was counted in the promise: " + report(companion) + " | " + result);
            h.assertTrue(count(companion, Items.RAW_IRON) == 1 && h.getBlockState(visible).isAir(), "The one visible ore was not taken: " + report(companion));
            for (BlockPos pos : hidden) h.assertTrue(h.getBlockState(pos).is(Blocks.IRON_ORE), "He dug to ore he could not see at " + pos + ": " + report(companion));
            String said = companion.getLastTaskResult();
            h.assertTrue(!said.contains("из 4") && !said.contains("из 3"), "The hidden ore was promised: " + said);
        });
    }
/**
     * The ore order's own search looks sixteen blocks up, as every other search did: iron twelve blocks over the slope is seen,
     * one seventeen blocks over is not. The order's constructor is the one that is checked, not a search made by hand.
     */
    @GameTest(template = "way_high")
    public static void theOreOrderSearchSeesOreSixteenAbove(GameTestHelper h) {
        h.setBlock(new BlockPos(16, 0, 16), Blocks.STONE);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        bind(h, companion);
        companion.setNoGravity(true);
        BlockPos origin = h.absolutePos(new BlockPos(16, 1, 16));
        BlockPos seen = h.absolutePos(new BlockPos(16, 13, 16)), tooHigh = h.absolutePos(new BlockPos(16, 18, 16));
        h.setBlock(new BlockPos(16, 13, 16), Blocks.IRON_ORE);
        h.setBlock(new BlockPos(16, 18, 16), Blocks.IRON_ORE);
        var search = new dev.aicompanion.entity.CompanionOre.Search(h.getLevel(), origin, companion, companion.getSearchRadius(),
                9, dev.aicompanion.entity.CompanionOre.Kind.IRON); // MAX_DROP + 1: the cap the ore order passes
        while (!search.scan(h.getLevel())) { }
        var found = search.results(h.getLevel());
        int expectedDepth = origin.getY() - Math.max(h.getLevel().getMinBuildHeight(), origin.getY() - 9);
        h.assertTrue(search.depth() == expectedDepth, "The order's own depth changed: " + search.depth() + " not " + expectedDepth);
        h.assertTrue(found.contains(seen), "Ore twelve blocks above the order was not seen (maxY cut to the drop depth): " + found);
        h.assertTrue(!found.contains(tooHigh), "Ore seventeen blocks above the order was seen past the sixteen of sight: " + found);
        h.succeed();
    }
    private static CompanionEntity autonomyArena(GameTestHelper h, boolean open) {
        CompanionEntity companion = flat(h);
        wall(h);
        h.setBlock(new BlockPos(21, 1, 16), Blocks.COAL_ORE);
        if (open) h.setBlock(new BlockPos(20, 1, 16), Blocks.AIR);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.OAK_LOG, CompanionAutonomy.WOOD_STOCK));
        companion.setItem(1, new ItemStack(Items.COBBLESTONE, CompanionAutonomy.STONE_STOCK));
        companion.autonomy().setEnabled(true);
        return companion;
    }

    /** The words of the orders below, the ore blocks and the drops they give; every kind is taken with the same iron pickaxe. */
    private record Ore(String word, Block ore, Item drop, String phrase) { }

    private static final List<Ore> KINDS = List.of(
            new Ore("угля", Blocks.COAL_ORE, Items.COAL, "добудь угля"),
            new Ore("железа", Blocks.IRON_ORE, Items.RAW_IRON, "добудь железа"),
            new Ore("лазурита", Blocks.LAPIS_ORE, Items.LAPIS_LAZULI, "добудь лазурита"),
            new Ore("редстоуна", Blocks.REDSTONE_ORE, Items.REDSTONE, "добудь редстоуна"),
            new Ore("алмазов", Blocks.DIAMOND_ORE, Items.DIAMOND, "добудь алмазов"));

    /**
     * The owner's own report (26.11): «добудь редстоуна» over the one ore block the world gives said «добыть редстоун (4 бл.
     * руды)», mined the block, took it, and answered «с этим пока не справился». An order without a number promises what is really
     * there — one block is one — and it is done by the bag: the drop is in it, the work succeeded, and the player is not told «из 4».
     * Every ore kind is taken the same way, not only redstone.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 8000)
    public static void everyOreOrderOverOneBlockIsDoneNotFailed(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        BlockPos ore = new BlockPos(20, 1, 16);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        int[] at = {0};
        boolean[] started = {false};
        h.onEachTick(() -> {
            if (at[0] >= KINDS.size()) return;
            if (companion.isWorking() || companion.hasPendingLoot()) return;
            Ore kind = KINDS.get(at[0]);
            if (!started[0]) {
                // The scene of this kind: its block, the bag as it was, him at his place.
                h.setBlock(ore, kind.ore());
                for (int slot = 0; slot < companion.getContainerSize(); slot++)
                    if (companion.getItem(slot).is(kind.drop())) companion.setItem(slot, ItemStack.EMPTY);
                BlockPos home = h.absolutePos(new BlockPos(16, 1, 16));
                companion.teleportTo(home.getX() + .5, home.getY(), home.getZ() + .5);
                companion.setHealth(companion.getMaxHealth());
                // The number the router sends for a phrase without one: the default four the work must cut down to what is there.
                h.assertTrue(companion.startWork("mine_ore", BuiltInRegistries.ITEM.getKey(kind.ore().asItem()).toString(), 4).success(),
                        "«" + kind.phrase() + "» not accepted");
                started[0] = true;
                return;
            }
            String report = companion.getLastTaskResult();
            h.assertTrue(companion.didLastTaskSucceed(), "«" + kind.phrase() + "» failed over the one block: " + report);
            h.assertTrue(count(companion, kind.drop()) >= 1, "«" + kind.phrase() + "»: no " + kind.drop() + " in the bag: " + report);
            h.assertTrue(!report.contains("из 4"), "«" + kind.phrase() + "» promised the wish, not the block: " + report);
            h.assertBlockPresent(Blocks.AIR, ore);
            started[0] = false;
            at[0]++;
        });
        h.succeedWhen(() -> h.assertTrue(at[0] >= KINDS.size(), "Only " + at[0] + " of " + KINDS.size() + " ore kinds ran"));
    }
/** «Добудь 4 редстоуна» over the one block the world gives: the promise is that block, and the bag meets it. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void fourRedstoneOverOneBlockPromisesOne(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.REDSTONE_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        var actions = CompanionLocalCommands.actions("companion work mine_ore 4 minecraft:redstone_ore");
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.REDSTONE) >= 1, "No redstone in the bag: " + report);
            h.assertTrue(!report.contains("План остановлен") && !report.contains("Часть не вышла"), "Failed over the one block: " + report);
            h.assertTrue(!report.contains("из 4"), "Four was promised over one block: " + report);
            h.assertBlockPresent(Blocks.AIR, ore);
        });
    }
/** «Добудь 4 редстоуна» with four blocks about him: the promise is four, and four is in the bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void fourRedstoneOverFourBlocksIsFour(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        for (int x = 20; x <= 23; x++) h.setBlock(new BlockPos(x, 1, 16), Blocks.REDSTONE_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        var actions = CompanionLocalCommands.actions("companion work mine_ore 4 minecraft:redstone_ore");
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.REDSTONE) >= 4, "Not four redstone: " + count(companion, Items.REDSTONE) + ", " + report);
            h.assertTrue(!report.contains("План остановлен") && !report.contains("Часть не вышла"), "Failed over four blocks: " + report);
            // The bag met the promise: a block of redstone ore gives four or five of it, so some blocks may stand — one was taken.
            h.assertTrue(java.util.stream.IntStream.rangeClosed(20, 23).anyMatch(x -> h.getBlockState(new BlockPos(x, 1, 16)).isAir()),
                    "No ore block was mined: " + report);
        });
    }
/**
     * The owner's own words (26.11): «добудь редстоуна» with the one ore block the world gives. The router sends the wish of
     * four; the work promises the one block that is really there, mines it, and the bag's redstone is the answer — no «1 из 4»,
     * no «с этим пока не справился». The phrase itself is the entry path, not the command it builds.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void thePhraseForRedstoneOverOneBlockIsDoneByItsDrop(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.REDSTONE_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        String command = CompanionLocalCommands.route("добудь редстоуна", "Олег", item -> new ItemStack(item).getHoverName().getString());
        h.assertTrue("companion work mine_ore 4 minecraft:redstone_ore".equals(command), "The phrase left the router: " + command);
        var actions = CompanionLocalCommands.actions(command);
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.REDSTONE) >= 1, "No redstone in the bag: " + report);
            h.assertTrue(!report.contains("План остановлен") && !report.contains("Часть не вышла"), "Failed over the one block: " + report);
            h.assertTrue(!report.contains("из 4"), "The wish of four was promised over one block: " + report);
            String said = CompanionDialogue.summarize(actions, report);
            h.assertTrue(!said.contains("не справился") && !said.contains("из 4"), "The player heard: " + said);
            h.assertBlockPresent(Blocks.AIR, ore);
        });
    }
/**
     * The bag counts towards the promise, as the obtain does: two redstone carried and two ore blocks about are four, so «добудь 4
     * редстоуна» is met by the four in the bag at the end — the promise is four, not the two blocks alone.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void theBagCountsTowardsThePromiseOfABatchOrder(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        h.setBlock(new BlockPos(20, 1, 16), Blocks.REDSTONE_ORE); h.setBlock(new BlockPos(21, 1, 16), Blocks.REDSTONE_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        companion.setItem(0, new ItemStack(Items.REDSTONE, 2));
        var actions = CompanionLocalCommands.actions("companion work mine_ore 4 minecraft:redstone_ore");
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(!report.contains("План остановлен") && !report.contains("Часть не вышла"), "The four were not met: " + report);
            h.assertTrue(count(companion, Items.REDSTONE) >= 4, "Not four redstone: " + count(companion, Items.REDSTONE) + ", " + report);
            h.assertTrue(!report.contains("из 4"), "The wish was promised, not the promise: " + report);
        });
    }
/** The bag answers first, as every obtain does: four redstone carried, an ore block about — the order is done and nothing is dug. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void anOrderTheBagAlreadyMeetsDigsNothing(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.REDSTONE_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        companion.setItem(0, new ItemStack(Items.REDSTONE, 4));
        var actions = CompanionLocalCommands.actions("companion work mine_ore 4 minecraft:redstone_ore");
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(!report.contains("План остановлен") && !report.contains("Часть не вышла"), "The met order failed: " + report);
            h.assertTrue(count(companion, Items.REDSTONE) == 4, "The bag changed: " + count(companion, Items.REDSTONE) + ", " + report);
            // The line is the bag's own count, not «С рудой закончил» over an order nothing was dug for.
            String said = CompanionDialogue.summarize(actions, report);
            h.assertTrue(said.contains("4") && !said.contains("не справился"), "The met order was not said with its count: " + said);
            h.assertTrue(damage(companion, Items.IRON_PICKAXE) == 0, "A pickaxe was worn for nothing: " + report);
            h.assertBlockPresent(Blocks.REDSTONE_ORE, ore);
        });
    }
/** A redstone block in the bag is its nine: «добудь 4 редстоуна» is met by it, and the ore about him is not dug. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aRedstoneBlockInTheBagIsItsNine(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.REDSTONE_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        companion.setItem(0, new ItemStack(Items.REDSTONE_BLOCK, 1));
        var actions = CompanionLocalCommands.actions("companion work mine_ore 4 minecraft:redstone_ore");
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(!report.contains("План остановлен") && !report.contains("Часть не вышла"), "The nine redstone of the block were not counted: " + report);
            h.assertTrue(count(companion, Items.REDSTONE_BLOCK) == 1, "The redstone block left the bag: " + report);
            h.assertTrue(report.contains("9 шт."), "The bag's nine were not said: " + report);
            h.assertBlockPresent(Blocks.REDSTONE_ORE, ore);
        });
    }
/**
 * A block of storage is no ore: a redstone block lies about, «добудь 4 редстоуна» is a mine_ore order, and the mine leaves the
 * block where it is — the refusal names the redstone ore it did not see; a storage block is the obtain_item path's, and its nine
 * redstone in the bag still count towards the promise.
 */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aStorageBlockLyingAboutIsNoOreForTheMine(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        BlockPos block = new BlockPos(20, 1, 16);
        h.setBlock(block, Blocks.REDSTONE_BLOCK);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        var actions = CompanionLocalCommands.actions("companion work mine_ore 4 minecraft:redstone_ore");
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.REDSTONE_BLOCK) == 0, "The storage block was taken for ore: " + report);
            h.assertTrue(count(companion, Items.REDSTONE) == 0, "Redstone came out of the storage block: " + report);
            h.assertTrue(report.contains("Не вижу рядом руды"), "No refusal about the missing ore: " + report);
            h.assertTrue(h.getBlockState(block).is(Blocks.REDSTONE_BLOCK), "The storage block was broken: " + report);
        });
    }
/** An ore order of four redstone over one ore block: the block drops four redstone, and the hand-over says four, not «1 из 4». */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void oneRedstoneBlockGivesFourForTheWholeHandOver(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        BlockPos ore = new BlockPos(20, 1, 16);
        h.setBlock(ore, Blocks.REDSTONE_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        var actions = List.of(new PlannedAction("mine_ore", 0, 4, "minecraft:redstone_ore"),
                new PlannedAction("give_items", 0, 4, "minecraft:redstone"));
        var future = CompanionPlanRunner.run(actions, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-ore-handover", () -> false));
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            String said = CompanionDialogue.summarize(actions, report);
            int given = player.getInventory().countItem(Items.REDSTONE) + h.getEntities(net.minecraft.world.entity.EntityType.ITEM).stream()
                    .filter(drop -> drop.getItem().is(Items.REDSTONE)).mapToInt(drop -> drop.getItem().getCount()).sum();
            h.assertTrue(given >= 4, "The four redstone did not reach the player: " + given + ", " + report);
            h.assertTrue(!said.contains("из 4") && !said.startsWith("Добыл 1"), "The blocks were counted as items: " + said);
            h.assertBlockPresent(Blocks.AIR, ore);
        });
    }
/** «Добудь 4 железа и переплавь» with four raw iron already in the bag: nothing is dug, nothing is called short, the smelt is done. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void fourRawIronInTheBagNeedsNoDigAndNoShortLine(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        h.setBlock(new BlockPos(14, 1, 18), Blocks.FURNACE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 4));
        companion.setItem(1, new ItemStack(Items.COAL, 4));
        var actions = List.of(new PlannedAction("mine_ore", 0, 4, "minecraft:iron_ore"),
                new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, "minecraft:raw_iron"));
        var future = CompanionPlanRunner.run(actions, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-ore-smelt-bag", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            String said = CompanionDialogue.summarize(actions, report);
            h.assertTrue(count(companion, Items.IRON_INGOT) == 4, "Not four ingots smelted from the bag: " + companion.getStoredItemsSummary() + ", " + report);
            h.assertTrue(h.getBlockState(ore).is(Blocks.IRON_ORE), "He dug for iron the bag already had: " + report);
            h.assertTrue(!said.contains("Добыл 0") && !said.contains("из 4") && !said.contains("не справился"), "The met order was called short: " + said);
            h.assertTrue(report.contains("Переплавил"), "The smelt is not in the report: " + report);
        });
    }
/** «Добудь 10 камня» is still ten: the ore's promise changed nothing for the stone order (a regression pin, green at base). */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void tenStoneIsStillTen(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        String command = CompanionLocalCommands.route("добудь 10 камня", "Олег", item -> new ItemStack(item).getHoverName().getString());
        h.assertTrue("companion work gather_stone 10 resources".equals(command), "The phrase lost its ten: " + command);
        var future = say(h, companion, CompanionLocalCommands.actions(command));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(!report.contains("План остановлен") && !report.contains("Часть не вышла"), "Ten stone failed: " + report);
            h.assertTrue(count(companion, Items.COBBLESTONE) >= 10, "Not ten cobblestone: " + count(companion, Items.COBBLESTONE) + ", " + report);
        });
    }
/**
     * The autonomy's own ore deed is a batch (gather this many more), not the player's total: «добыть угля» for eight more with
     * eight coal already in the bag still digs the ore about him. A bag that answers a batch would end it with nothing gained, and
     * the autonomy's stock deed would ask for it again and again.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void anAutonomyBatchStillDigsWithTheBagAlreadyFull(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.COAL_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        companion.setItem(0, new ItemStack(Items.COAL, 8));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        var said = CompanionEvents.executeAutonomous(owner, "mine_ore", "minecraft:coal", 8);
        h.assertTrue(said.success(), "The batch was not taken: " + said.message());
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking(), "Still working: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.COAL) > 8, "The batch gained nothing, the bag answered it: " + companion.getLastTaskResult());
            h.assertBlockPresent(Blocks.AIR, ore);
        });
    }
/**
     * The owner's freeze (27.11): an ore hanging over the ground, taken from a column of his own soil, its drop falling below
     * the column. The order must end with the drop in the bag and the column taken down — not stand on top of it while the
     * pending drop gates the work out of its own finish, and not say «полторы минуты стоял».
     */
    @GameTest(template = "tall_tree", timeoutTicks = 8000)
    public static void anOreOverAColumnEndsWithTheDropThatFellBelow(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        BlockPos ore = new BlockPos(20, 7, 16);
        h.setBlock(ore, Blocks.GOLD_ORE);
        // A one-deep pit under the ore and slabs in the two cells beside it: no column can stand there, so the way's column
        // stands two across and the drop falls past it into the pit — below him and out of his reach, as the owner's drop lay
        // below his column.
        h.setBlock(new BlockPos(20, 0, 16), Blocks.AIR);
        h.setBlock(new BlockPos(20, -1, 16), Blocks.BEDROCK);
        h.setBlock(new BlockPos(19, 1, 16), Blocks.STONE_SLAB);
        h.setBlock(new BlockPos(21, 1, 16), Blocks.STONE_SLAB);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        companion.setItem(0, new ItemStack(Items.DIRT, 16));
        int[] most = {0};
        boolean[] below = {false};
        h.onEachTick(() -> {
            most[0] = Math.max(most[0], companion.getTemporarySupportCount());
            for (var item : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, companion.getBoundingBox().inflate(16)))
                if (item.getItem().is(Items.RAW_GOLD) && item.getY() < companion.getY()) below[0] = true;
        });
        h.assertTrue(companion.startWork("mine_ore", "minecraft:gold_ore", 16).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking() && !companion.hasPendingLoot(), "Still running: " + companion.getLastTaskResult());
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && result.success(), "The order failed over its own drop: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.RAW_GOLD) >= 1, "The drop that fell below is not in the bag: " + companion.getStoredItemsSummary());
            h.assertTrue(most[0] >= 1, "No column was raised: the scene did not test the freeze");
            h.assertTrue(below[0], "The drop never lay below him: the scene did not test the freeze");
            h.assertTrue(companion.getTemporarySupportCount() == 0, "The column still stands: " + companion.getTemporarySupportCount());
            h.assertTrue(!companion.getLastTaskResult().contains("Полторы минуты"), "He stood waiting: " + companion.getLastTaskResult());
            h.assertBlockPresent(Blocks.AIR, ore);
        });
    }
/** An ordinary order counts the stock it already holds: one raw iron and two ore blocks about make the two asked in one dig. */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void anOrdinaryOreOrderCountsTheStockInTheBag(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos first = new BlockPos(20, 1, 16), second = new BlockPos(21, 1, 16);
        h.setBlock(first, Blocks.IRON_ORE);
        h.setBlock(second, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 1));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 2).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking(), "Still working: " + companion.getLastTaskResult());
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && result.success(), "The order did not count the stock in the bag: " + result);
            h.assertTrue(count(companion, Items.RAW_IRON) == 2, "Not two raw iron in the bag: " + companion.getStoredItemsSummary());
            long left = 0;
            for (BlockPos pos : List.of(first, second)) if (h.getBlockState(pos).is(Blocks.IRON_ORE)) left++;
            h.assertTrue(left == 1, "The order broke " + (2 - left) + " blocks where one was needed: " + left + " left");
        });
    }
/** Two ore promised, one drop gone to the player: the companion has half the promise and the order is not called done. */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void halfTheOrePromiseIsNotDone(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        h.setBlock(new BlockPos(20, 1, 16), Blocks.IRON_ORE);
        h.setBlock(new BlockPos(20, 1, 18), Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(player != null, "The test player is not on the server");
        boolean[] taken = {false};
        BlockPos firstDrop = h.absolutePos(new BlockPos(20, 1, 16)), secondDrop = h.absolutePos(new BlockPos(20, 1, 18));
        h.onEachTick(() -> {
            if (taken[0]) return;
            for (var item : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, companion.getBoundingBox().inflate(12))) {
                if (!item.getItem().is(Items.RAW_IRON)) continue;
                if (item.blockPosition().distSqr(firstDrop) > 16 && item.blockPosition().distSqr(secondDrop) > 16) continue;
                item.setPickUpDelay(0);
                item.playerTouch(player);
                if (item.isRemoved() || !item.isAlive()) taken[0] = true;
                return;
            }
        });
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 2).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            h.assertTrue(taken[0], "The player never took a drop: " + companion.getLastTaskResult());
            h.assertTrue(!companion.isWorking(), "Still working: " + companion.getLastTaskResult());
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && !result.success(), "A half promise was called done: " + result + " | " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.RAW_IRON) == 1, "The companion should keep one raw iron: " + companion.getStoredItemsSummary() + " | " + companion.getLastTaskResult());
            int inPlayer = 0;
            for (ItemStack stack : player.getInventory().items) if (stack.is(Items.RAW_IRON)) inPlayer += stack.getCount();
            h.assertTrue(inPlayer >= 1, "The player did not receive the taken drop");
        });
    }
/** The player takes the drop the work waits for: the order goes on at once, never sitting out a timeout for a gone drop. */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void thePlayerTakingTheDropLetsTheOreOrderGoOn(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(20, 1, 16);
        h.setBlock(ore, Blocks.IRON_ORE);
        // No stone to open over the ore: the test is about the drop the player takes, not a head block's own drop.
        h.setBlock(new BlockPos(20, 2, 16), Blocks.AIR);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        int[] tick = {0};
        int[] picked = {0};
        boolean[] seen = {false};
        BlockPos ownDrop = h.absolutePos(ore);
        h.onEachTick(() -> {
            tick[0]++;
            if (picked[0] != 0) return;
            for (var item : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, companion.getBoundingBox().inflate(8))) {
                if (!item.getItem().is(Items.RAW_IRON) || item.blockPosition().distSqr(ownDrop) > 16) continue;
                seen[0] = true;
                item.setPickUpDelay(0);
                item.playerTouch(player);
                if (item.isRemoved() || !item.isAlive()) {
                    int inPlayer = 0;
                    for (ItemStack stack : player.getInventory().items) if (stack.is(Items.RAW_IRON)) inPlayer += stack.getCount();
                    if (inPlayer >= 1) picked[0] = tick[0];
                }
            }
        });
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 16).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(picked[0] > 0, "The drop never left the ground into the player's bag: " + companion.getLastTaskResult());
            h.assertTrue(tick[0] - picked[0] <= 2, "The order sat " + (tick[0] - picked[0]) + " ticks after the player took the drop: " + companion.getLastTaskResult() + " pending=" + companion.hasPendingLoot());
            h.assertTrue(!companion.isWorking(), "Still working: " + companion.getLastTaskResult());
            int inPlayer = 0;
            for (ItemStack stack : player.getInventory().items) if (stack.is(Items.RAW_IRON)) inPlayer += stack.getCount();
            // Other GameTests in the same batch may share the mock player's bag: this order's drop is the player's, and none is with him.
            h.assertTrue(count(companion, Items.RAW_IRON) == 0, "The companion kept the drop the player took: " + companion.getStoredItemsSummary()
                    + " | " + companion.getLastTaskResult());
            h.assertTrue(inPlayer >= 1, "The player did not receive the drop: " + companion.getLastTaskResult());
        });
    }
/**
     * The ore search is the same box as every other search (CompanionWaySearch): the player's own search distance across and up
     * and down, capped at the setting's ceiling — not the old forty-eight across and nine down that refused ore he could see
     * (the owner, 27.11).
     */
    @GameTest(template = "tall_tree")
    public static void theOreSearchUsesTheSameBoxAsEveryOtherSearch(GameTestHelper h) {
        var origin = h.absolutePos(new BlockPos(16, 1, 16));
        var search = new dev.aicompanion.entity.CompanionOre.Search(h.getLevel(), origin, 128,
                dev.aicompanion.entity.CompanionOre.Kind.GOLD);
        // The box is the general one: the player's own search distance, across and down, capped at the setting's 128 (or the
        // world's own floor, which is nearer here).
        int depth = origin.getY() - Math.max(h.getLevel().getMinBuildHeight(), origin.getY() - 128);
        h.assertTrue(search.radius() == 128 && search.depth() == depth,
                "The ore search box is " + search.radius() + " across and " + search.depth() + " down, not the general 128 and " + depth);
        var small = new dev.aicompanion.entity.CompanionOre.Search(h.getLevel(), origin, 16,
                dev.aicompanion.entity.CompanionOre.Kind.GOLD);
        h.assertTrue(small.radius() == 16, "The player's own search radius is not kept: " + small.radius());
        h.assertTrue(small.depth() == origin.getY() - Math.max(h.getLevel().getMinBuildHeight(), origin.getY() - 16),
                "The depth of a sixteen box is not sixteen: " + small.depth());
        h.succeed();
    }
/**
     * A leash across is no leash in depth: the autonomy's ore search keeps its twenty-four across but looks as deep as the
     * player's setting, so ore forty over its centre is seen — with the depth cut to the leash it was missed (the judge, 30.11).
     */
    @GameTest(template = "way_high")
    public static void theAutonomyOreSearchIsAsDeepAsTheSetting(GameTestHelper h) {
        var origin = h.absolutePos(new BlockPos(16, 1, 16));
        h.setBlock(new BlockPos(16, 41, 16), Blocks.IRON_ORE);
        var deep = new dev.aicompanion.entity.CompanionOre.Search(h.getLevel(), origin, 24, 64,
                dev.aicompanion.entity.CompanionOre.Kind.IRON);
        while (!deep.scan(h.getLevel())) { }
        h.assertTrue(deep.results(h.getLevel()).stream().anyMatch(pos -> pos.getY() == origin.getY() + 40),
                "Ore forty over a twenty-four leash is not found by a deep search: " + deep.results(h.getLevel()));
        var leashDeep = new dev.aicompanion.entity.CompanionOre.Search(h.getLevel(), origin, 24, 24,
                dev.aicompanion.entity.CompanionOre.Kind.IRON);
        while (!leashDeep.scan(h.getLevel())) { }
        h.assertTrue(leashDeep.results(h.getLevel()).stream().noneMatch(pos -> pos.getY() == origin.getY() + 40),
                "A twenty-four deep search saw ore forty over it: " + leashDeep.results(h.getLevel()));
        h.succeed();
    }
/**
     * Through the autonomy itself, not a Search built by hand: with the leash twenty-four across and the player's setting
     * sixty-four, ore forty over the workplace is seen — cut to the leash's depth it was missed and no mine_ore deed began
     * (the judge, 30.11).
     */
    @GameTest(template = "way_high", timeoutTicks = 400)
    public static void theAutonomySeesOreAsDeepAsTheSetting(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(64);
        // Forty over the workplace, one across: inside the leash, above the twenty-four a leash-deep search would cut.
        h.setBlock(new BlockPos(17, 41, 16), Blocks.IRON_ORE);
        c.autonomy().setEnabled(true);
        for (int i = 0; i < 400 && !c.autonomy().oreNear(h.getLevel(), dev.aicompanion.entity.CompanionOre.Kind.IRON); i++)
            c.autonomy().scanOre(h.getLevel());
        h.assertTrue(c.autonomy().oreNear(h.getLevel(), dev.aicompanion.entity.CompanionOre.Kind.IRON),
                "The autonomy does not see iron forty over its workplace with the setting at sixty-four");
        h.succeed();
    }
    /**
     * The owner's false refusal (27.11): standing on four supports of his own, an ore twenty-three across and four up. Every
     * foot a column could stand at on the ground is four below his feet, and the way said «no column he can walk to». The
     * owner's own search distance is the way's span, so it is set to his sixty-four here: twenty-three across is inside it.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aColumnTopFindsTheGroundFootOfAnOreAcross(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        companion.setSearchRadius(64);
        for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(6, y, 16), Blocks.DIRT);
        BlockPos top = new BlockPos(6, 5, 16);
        BlockPos topAbs = h.absolutePos(top);
        companion.teleportTo(topAbs.getX() + .5D, topAbs.getY(), topAbs.getZ() + .5D);
        companion.setItem(0, new ItemStack(Items.DIRT, 16));
        var kinds = List.of(Blocks.GOLD_ORE, Blocks.LAPIS_ORE, Blocks.DIAMOND_ORE);
        int[] at = {0};
        h.succeedWhen(() -> {
            if (at[0] >= kinds.size()) return;
            BlockPos ore = new BlockPos(29, top.getY() + 4, 16);
            if (!h.getBlockState(ore).is(kinds.get(at[0]))) h.setBlock(ore, kinds.get(at[0]));
            var how = dev.aicompanion.entity.CompanionReach.how(companion, h.getLevel(), h.absolutePos(ore), 3.5D, true, true,
                    companion.temporaryPillar().waySpan());
            if (how.pending()) return;
            h.assertTrue(how.up() && how.steps() > 0 && how.steps() <= 16,
                    "The way refused " + kinds.get(at[0]) + " twenty-three across and four up from a column top: " + how.way() + " " + how.why());
            h.setBlock(ore, Blocks.AIR);
            at[0]++;
        });
    }
    /**
     * «Добудь золота» with no number: the phrase carries the default four (the rule of #414), and the promise is what is really
     * visible — four blocks are four, never a wish beyond what the world gives (the owner, 27.11).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void anUnnumberedGoldOrderTakesTheDefaultFour(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        String command = CompanionLocalCommands.route("добудь золота", "Олег", item -> new ItemStack(item).getHoverName().getString());
        h.assertTrue("companion work mine_ore 4 minecraft:gold_ore".equals(command), "The phrase still carries four: " + command);
        h.assertTrue(CompanionWorkCommands.parse("добудь золота", "Олег").count() == 4, "The quick command left the default four");
        h.assertTrue(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"mine_ore\",\"item\":\"minecraft:gold_ore\"}]"))
                .getFirst().count() == 4, "The plan's own default left four");
        for (int x = 20; x <= 23; x++) h.setBlock(new BlockPos(x, 1, 16), Blocks.GOLD_ORE);
        h.setBlock(new BlockPos(20, 1, 17), Blocks.GOLD_ORE);
        var future = say(h, companion, CompanionLocalCommands.actions(command));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(!report.contains("План остановлен") && !report.contains("Часть не вышла"), "The order failed: " + report);
            h.assertTrue(count(companion, Items.RAW_GOLD) >= 4,
                    "Only " + count(companion, Items.RAW_GOLD) + " of the promised four were taken: " + report);
            h.assertTrue(!report.contains("из 4"), "Four was promised: " + report);
        });
    }
    /** «Добудь золота» over twenty blocks: the default four is the most one unnumbered order carries, and four is what is taken. */
    @GameTest(template = "tall_tree", timeoutTicks = 8000)
    public static void anUnnumberedGoldOrderStopsAtTheDefault(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        for (int x = 20; x <= 23; x++) for (int z = 10; z <= 14; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.GOLD_ORE);
        String command = CompanionLocalCommands.route("добудь золота", "Олег", item -> new ItemStack(item).getHoverName().getString());
        var future = say(h, companion, CompanionLocalCommands.actions(command));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(!report.contains("План остановлен") && !report.contains("Часть не вышла"), "The order failed: " + report);
            h.assertTrue(count(companion, Items.RAW_GOLD) >= 4,
                    "Only " + count(companion, Items.RAW_GOLD) + " of the promised four were taken: " + report);
            h.assertTrue(!report.contains("из 4"), "Four was promised: " + report);
        });
    }

    /**
     * A craft order for an iron pickaxe, a stone pickaxe and eight iron ore in sight: exactly the three ingots' worth of ore is
     * broken, never all that is visible.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void ironPickaxeOrderMinesExactlyThreeOfEightIronOre(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int z = 12; z <= 19; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.IRON_ORE);
        h.setBlock(new BlockPos(14, 1, 16), Blocks.CRAFTING_TABLE);
        h.setBlock(new BlockPos(14, 1, 18), Blocks.FURNACE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.STICK, 2)); companion.setItem(1, new ItemStack(Items.COAL, 1));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "craft_item", "minecraft:iron_pickaxe", 1).success(), "Craft order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && result.success() && count(companion, Items.IRON_PICKAXE) == 1, report(companion) + " | " + result);
            int left = 0;
            for (int z = 12; z <= 19; z++) if (h.getBlockState(new BlockPos(20, 1, z)).is(Blocks.IRON_ORE)) left++;
            h.assertTrue(left == 5, "Expected exactly three of eight iron ore broken, left " + left + ": " + report(companion));
        });
    }

    /** Silk touch hands back the ore block itself: the order still stops at the four promised blocks, not at every ore in sight. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void silkTouchOrderStopsAtThePromisedBlocks(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int z = 12; z <= 17; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.IRON_ORE);
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        pick.enchant(h.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SILK_TOUCH), 1);
        companion.setItemSlot(EquipmentSlot.MAINHAND, pick);
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 4).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            int left = 0;
            for (int z = 12; z <= 17; z++) if (h.getBlockState(new BlockPos(20, 1, z)).is(Blocks.IRON_ORE)) left++;
            h.assertTrue(result != null && result.success() && count(companion, Items.IRON_ORE) == 4 && left == 2,
                    "The silk touch order took more than four blocks (left " + left + "): " + report(companion));
        });
    }

    /** Nether gold ore gives nuggets: the order still stops at the four promised blocks, not at every ore in sight. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void netherGoldOrderStopsAtThePromisedBlocks(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int z = 12; z <= 17; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.NETHER_GOLD_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:gold_ore", 4).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            int left = 0;
            for (int z = 12; z <= 17; z++) if (h.getBlockState(new BlockPos(20, 1, z)).is(Blocks.NETHER_GOLD_ORE)) left++;
            h.assertTrue(result != null && result.success() && count(companion, Items.GOLD_NUGGET) > 0 && count(companion, Items.RAW_GOLD) == 0 && left == 2,
                    "The nether gold order took more than four blocks (left " + left + "): " + report(companion));
        });
    }

    /**
     * «Добудь 2 железа» with Silk Touch over a vein of four behind the one block in sight: the break opens the next block, the
     * promise grows to the two asked, and the order stops at two blocks — not at every block of the vein.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void silkTouchOrderTakesTwoOfAVeinOfFourBehindOneSeen(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int x = 20; x <= 23; x++) h.setBlock(new BlockPos(x, 1, 16), Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, silkPick(h, Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 2).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            int left = 0;
            for (int x = 22; x <= 23; x++) if (h.getBlockState(new BlockPos(x, 1, 16)).is(Blocks.IRON_ORE)) left++;
            h.assertTrue(result != null && result.success() && count(companion, Items.IRON_ORE) == 2,
                    "Not two of the vein: " + report(companion) + " | " + result);
            h.assertTrue(left == 2 && h.getBlockState(new BlockPos(20, 1, 16)).is(Blocks.AIR) && h.getBlockState(new BlockPos(21, 1, 16)).is(Blocks.AIR),
                    "The order did not stop at two blocks (left " + left + "): " + report(companion) + " | " + result);
            h.assertTrue(result.message().startsWith("Добыл 2 блока «") && !result.message().contains("0 шт."), "Wrong answer for the silk blocks: " + result.message());
        });
    }

    /** The same vein with nether gold ore: nuggets are no count of their own, the two asked blocks are taken and the rest left. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void netherGoldOrderTakesTwoOfAVeinOfFourBehindOneSeen(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int x = 20; x <= 23; x++) h.setBlock(new BlockPos(x, 1, 16), Blocks.NETHER_GOLD_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:gold_ore", 2).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            int left = 0;
            for (int x = 22; x <= 23; x++) if (h.getBlockState(new BlockPos(x, 1, 16)).is(Blocks.NETHER_GOLD_ORE)) left++;
            h.assertTrue(result != null && result.success() && count(companion, Items.GOLD_NUGGET) > 0 && count(companion, Items.RAW_GOLD) == 0,
                    "Not two blocks of nuggets: " + report(companion) + " | " + result);
            h.assertTrue(left == 2 && h.getBlockState(new BlockPos(20, 1, 16)).is(Blocks.AIR) && h.getBlockState(new BlockPos(21, 1, 16)).is(Blocks.AIR),
                    "The order did not stop at two blocks (left " + left + "): " + report(companion) + " | " + result);
            h.assertTrue(result.message().startsWith("Добыл 2 блока «") && !result.message().contains("0 шт."), "Wrong answer for the nuggets: " + result.message());
        });
    }

    /**
     * «Добудь 2 железа» with Silk Touch over one iron in sight and a second that opens behind it, not touching it: the re-look
     * counts the block already mined and the newly seen one, so the order takes both and does not end at one.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void silkTouchOrderTakesTheOreOpenedBehindTheFirst(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos front = new BlockPos(20, 1, 16), gap = new BlockPos(21, 1, 16), back = new BlockPos(22, 1, 16);
        h.setBlock(front, Blocks.IRON_ORE); h.setBlock(gap, Blocks.AIR); h.setBlock(back, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, silkPick(h, Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 2).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && result.success() && count(companion, Items.IRON_ORE) == 2,
                    "The opened ore was not taken: " + report(companion) + " | " + result);
            h.assertTrue(h.getBlockState(front).is(Blocks.AIR) && h.getBlockState(back).is(Blocks.AIR), "An ore stands: " + report(companion));
            h.assertTrue(result.message().startsWith("Добыл 2 блока «") && !result.message().contains("0 шт."), "The order ended short: " + result.message());
        });
    }

    /** The same opened-behind-the-first order with nether gold ore: both blocks are taken, never one with «Добыл 1 блок». */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void netherGoldOrderTakesTheOreOpenedBehindTheFirst(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos front = new BlockPos(20, 1, 16), gap = new BlockPos(21, 1, 16), back = new BlockPos(22, 1, 16);
        h.setBlock(front, Blocks.NETHER_GOLD_ORE); h.setBlock(gap, Blocks.AIR); h.setBlock(back, Blocks.NETHER_GOLD_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:gold_ore", 2).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && result.success() && count(companion, Items.GOLD_NUGGET) > 0 && count(companion, Items.RAW_GOLD) == 0,
                    "The opened ore was not taken: " + report(companion) + " | " + result);
            h.assertTrue(h.getBlockState(front).is(Blocks.AIR) && h.getBlockState(back).is(Blocks.AIR), "An ore stands: " + report(companion));
            h.assertTrue(result.message().startsWith("Добыл 2 блока «") && !result.message().contains("0 шт."), "The order ended short: " + result.message());
        });
    }

    /**
     * «Добудь 20 железа» split by the plan into steps of 16 and 4: the second step digs its four blocks instead of stopping
     * because the bag already holds the first sixteen.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 6000)
    public static void twentyIronInTwoStepsDigsAllTwenty(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int z = 11; z <= 20; z++) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(20, y, z), Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var actions = List.of(new PlannedAction("mine_ore", 0, 16, "minecraft:iron_ore"), new PlannedAction("mine_ore", 0, 4, "minecraft:iron_ore"));
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(!report.contains("План остановлен") && !report.contains("Часть не вышла"), "The order failed: " + report);
            h.assertTrue(count(companion, Items.RAW_IRON) >= 20, "Only " + count(companion, Items.RAW_IRON) + " of twenty: " + report);
            int left = 0;
            for (int z = 11; z <= 20; z++) for (int y = 1; y <= 2; y++) if (h.getBlockState(new BlockPos(20, y, z)).is(Blocks.IRON_ORE)) left++;
            h.assertTrue(left == 0, left + " iron blocks left: " + report);
        });
    }

    /**
     * «Сделай алмазную кирку» with two diamonds in the bag and one more in sight: the chain's mine step digs the missing one,
     * it does not see the two carried and stop without a diamond.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void aCraftOrderWithTwoDiamondsMinesTheMissingOne(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(20, 1, 16);
        h.setBlock(ore, Blocks.DIAMOND_ORE);
        h.setBlock(new BlockPos(14, 1, 16), Blocks.CRAFTING_TABLE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        companion.setItem(0, new ItemStack(Items.DIAMOND, 2));
        companion.setItem(1, new ItemStack(Items.STICK, 2));
        var future = say(h, companion, List.of(new PlannedAction("craft_item", 0, 1, "minecraft:diamond_pickaxe")));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.DIAMOND_PICKAXE) == 1, "No diamond pickaxe: " + companion.getStoredItemsSummary() + " | " + report);
            h.assertTrue(h.getBlockState(ore).is(Blocks.AIR), "The missing diamond was not mined: " + companion.getStoredItemsSummary() + " | " + report);
            h.assertTrue(!report.contains("План остановлен") && !report.contains("Не хватает"), "The craft failed: " + report);
        });
    }

    /**
     * «Добудь 4 золота» over four nether gold blocks and an extra one above lava: the four blocks give the nuggets, the extra
     * one is left as a hazard, the step is done and the next step of the plan goes on.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void netherGoldOrderWithAnExtraOreOverLavaIsDoneAndThePlanGoesOn(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int z = 12; z <= 15; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.NETHER_GOLD_ORE);
        h.setBlock(new BlockPos(20, 1, 18), Blocks.NETHER_GOLD_ORE);
        h.setBlock(new BlockPos(20, 0, 18), Blocks.LAVA);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        var actions = List.of(new PlannedAction("mine_ore", 0, 4, "minecraft:gold_ore"),
                new PlannedAction("give_items", 0, 4, "minecraft:gold_nugget"));
        var future = say(h, companion, actions);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(report.contains("Добыл 4 блока «") && !report.contains("из 4") && !report.contains("План остановлен"),
                    "The done order was called a failure: " + report);
            h.assertTrue(h.getBlockState(new BlockPos(20, 1, 18)).is(Blocks.NETHER_GOLD_ORE) && h.getBlockState(new BlockPos(20, 0, 18)).is(Blocks.LAVA),
                    "The ore over the lava was opened: " + h.getBlockState(new BlockPos(20, 1, 18)));
            int given = player.getInventory().countItem(Items.GOLD_NUGGET) + h.getEntities(net.minecraft.world.entity.EntityType.ITEM).stream()
                    .filter(drop -> drop.getItem().is(Items.GOLD_NUGGET)).mapToInt(drop -> drop.getItem().getCount()).sum();
            h.assertTrue(given >= 4, "The next plan step did not run: " + report);
        });
    }

    /** The same done order with Silk Touch: four ore blocks in the bag, the extra one above lava left, no «из 4» refusal. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void silkTouchOrderWithAnExtraOreOverLavaIsDone(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int z = 12; z <= 15; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.IRON_ORE);
        h.setBlock(new BlockPos(20, 1, 18), Blocks.IRON_ORE);
        h.setBlock(new BlockPos(20, 0, 18), Blocks.LAVA);
        companion.setItemSlot(EquipmentSlot.MAINHAND, silkPick(h, Items.STONE_PICKAXE));
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 4).success(), "Ore order not accepted");
        long id = companion.activeWorkId();
        h.succeedWhen(() -> {
            done(h, companion);
            CompanionActionResult result = companion.workResult(id);
            h.assertTrue(result != null && result.success() && count(companion, Items.IRON_ORE) == 4,
                    "The four blocks did not finish the silk order: " + report(companion) + " | " + result);
            h.assertTrue(h.getBlockState(new BlockPos(20, 1, 18)).is(Blocks.IRON_ORE) && h.getBlockState(new BlockPos(20, 0, 18)).is(Blocks.LAVA),
                    "The ore over the lava was opened: " + h.getBlockState(new BlockPos(20, 1, 18)));
            h.assertTrue(result.message().startsWith("Добыл 4 блока «") && !result.message().contains("из 4") && !result.message().contains("0 шт."),
                    "Wrong answer with the lava ore left: " + result.message());
        });
    }

    /** «Добудь 16 алмазов» over one visible block names the shortfall: «из 16», not «Готово» for one block. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void sixteenDiamondsOverOneBlockNamesTheShortfall(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        h.setBlock(new BlockPos(20, 1, 16), Blocks.DIAMOND_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        var actions = List.of(new PlannedAction("mine_ore", 0, 16, "minecraft:diamond_ore"));
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            String said = CompanionDialogue.summarize(actions, report);
            h.assertTrue(count(companion, Items.DIAMOND) == 1, "The one block was not taken: " + report);
            h.assertTrue(said.contains("из 16"), "The shortfall was not named: " + said + " | " + report);
            h.assertTrue(!said.contains("Готово, накопал алмазов — один блок руды") && !said.contains("Готово, накопал алмазов: 1"),
                    "Said done for one of sixteen: " + said);
        });
    }

    /** Three raw iron already in the bag and one ore dug answer the four asked: the hand-over is made and no «1 из 4» is said. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void threeRawIronInBagAndOneDugMeetTheOrderOfFour(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 3));
        var actions = List.of(new PlannedAction("mine_ore", 0, 4, "minecraft:iron_ore"),
                new PlannedAction("give_items", 0, 4, "minecraft:raw_iron"));
        var future = CompanionPlanRunner.run(actions, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-ore-stock", () -> false));
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            String said = CompanionDialogue.summarize(actions, report);
            h.assertBlockPresent(Blocks.AIR, ore);
            int given = player.getInventory().countItem(Items.RAW_IRON) + h.getEntities(net.minecraft.world.entity.EntityType.ITEM).stream()
                    .filter(drop -> drop.getItem().is(Items.RAW_IRON)).mapToInt(drop -> drop.getItem().getCount()).sum();
            h.assertTrue(given >= 4, "The four raw iron did not reach the player: " + given + ", " + report);
            h.assertTrue(!report.contains("из 4") && !said.contains("из 4") && !said.contains("Добыл 1 из"), "A met order was called short: " + said);
        });
    }

    /** «Добудь железа» without a number carries four, and over one block the answer names the block, never «1 из 4». */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void theUnnumberedIronOrderOverOneBlockSaysNoFour(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        BlockPos ore = new BlockPos(20, 1, 16); h.setBlock(ore, Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        String command = CompanionLocalCommands.route("добудь железа", "Олег", item -> new ItemStack(item).getHoverName().getString());
        h.assertTrue("companion work mine_ore 4 minecraft:iron_ore".equals(command), "The phrase left the router: " + command);
        var actions = CompanionLocalCommands.actions(command);
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            String said = CompanionDialogue.summarize(actions, report);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.RAW_IRON) == 1, "The one block was not taken: " + report);
            h.assertBlockPresent(Blocks.AIR, ore);
            h.assertTrue(!report.contains("из 4") && !said.contains("из 4") && !said.contains("Добыл 1 из"), "The one block was called short of four: " + said);
            h.assertTrue(said.contains("накопал железа"), "The player was not told of the iron: " + said);
        });
    }

    /**
     * «Добудь 20 железа» split into 16 and 4 with twenty raw iron already in the bag: the stock answers the whole order,
     * so no ore block is dug and the bag keeps its twenty.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void twentyIronWithTwentyInBagDigsNone(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int z = 11; z <= 20; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 20));
        var actions = List.of(new PlannedAction("mine_ore", 0, 16, "minecraft:iron_ore"), new PlannedAction("mine_ore", 0, 4, "minecraft:iron_ore"));
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(!report.contains("План остановлен") && !report.contains("Часть не вышла"), "The plan failed: " + report);
            h.assertTrue(count(companion, Items.RAW_IRON) == 20, "The bag changed: " + count(companion, Items.RAW_IRON) + " | " + report);
            int left = 0;
            for (int z = 11; z <= 20; z++) if (h.getBlockState(new BlockPos(20, 1, z)).is(Blocks.IRON_ORE)) left++;
            h.assertTrue(left == 10, left + " ore blocks were dug over a covered order: " + report);
        });
    }

    /**
     * «Добудь 40 железа» as the codec splits it (16, 16, 8) with thirty raw iron in the bag: only the ten missing are dug.
     * The stock counts once for the whole order and passes from one part to the next.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 6000)
    public static void fortyIronWithThirtyInBagDigsOnlyTen(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int z = 11; z <= 22; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 30));
        var actions = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"mine_ore\",\"item\":\"minecraft:iron_ore\",\"count\":40}]"));
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(!report.contains("План остановлен") && !report.contains("Часть не вышла"), "The plan failed: " + report);
            h.assertTrue(count(companion, Items.RAW_IRON) == 40, "Expected forty raw iron, have " + count(companion, Items.RAW_IRON) + ": " + report);
            int left = 0;
            for (int z = 11; z <= 22; z++) if (h.getBlockState(new BlockPos(20, 1, z)).is(Blocks.IRON_ORE)) left++;
            h.assertTrue(left == 2, "Expected exactly ten of twelve blocks dug, left " + left + ": " + report);
        });
    }

    /**
     * «Добудь 4 железа» with Silk Touch, two blocks taken, then «иди ко мне» puts the order aside: it resumes as the same
     * order with its two blocks still counted, and only the two left are mined — never four more.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void silkTouchOrderPutAsideResumesWithOnlyTheBlocksLeft(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int z = 12; z <= 17; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, silkPick(h, Items.STONE_PICKAXE));
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 4).success(), "Ore order not accepted");
        boolean[] ordered = {false};
        h.onEachTick(() -> {
            if (ordered[0] || count(companion, Items.IRON_ORE) < 2 || companion.hasPendingLoot()) return;
            ordered[0] = true;
            h.assertTrue(CompanionEvents.executeAction(player, "come", "", 1).success(), "The call was refused");
        });
        h.succeedWhen(() -> {
            h.assertTrue(ordered[0], "The order was never put aside");
            done(h, companion);
            String result = companion.getLastTaskResult();
            int left = 0;
            for (int z = 12; z <= 17; z++) if (h.getBlockState(new BlockPos(20, 1, z)).is(Blocks.IRON_ORE)) left++;
            h.assertTrue(count(companion, Items.IRON_ORE) == 4 && left == 2, "The resumed order dug past four blocks (left " + left + "): " + report(companion));
            h.assertTrue(result.startsWith("Добыл 4 блока «") && !result.contains("из 4"), "Wrong answer: " + result);
        });
    }

    /**
     * «Добудь 4 золота» over nether gold ore: two blocks taken, «иди ко мне» puts it aside, and the nuggets from the first
     * blocks still count — the resumed order takes only two more blocks, not four.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void netherGoldOrderPutAsideResumesWithOnlyTheBlocksLeft(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int z = 12; z <= 17; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.NETHER_GOLD_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(companion.startWork("mine_ore", "minecraft:gold_ore", 4).success(), "Ore order not accepted");
        boolean[] ordered = {false};
        h.onEachTick(() -> {
            if (ordered[0] || companion.hasPendingLoot() || count(companion, Items.GOLD_NUGGET) < 2) return;
            int broken = 0;
            for (int z = 12; z <= 17; z++) if (!h.getBlockState(new BlockPos(20, 1, z)).is(Blocks.NETHER_GOLD_ORE)) broken++;
            if (broken < 2) return;
            ordered[0] = true;
            h.assertTrue(CompanionEvents.executeAction(player, "come", "", 1).success(), "The call was refused");
        });
        h.succeedWhen(() -> {
            h.assertTrue(ordered[0], "The order was never put aside");
            done(h, companion);
            String result = companion.getLastTaskResult();
            int left = 0;
            for (int z = 12; z <= 17; z++) if (h.getBlockState(new BlockPos(20, 1, z)).is(Blocks.NETHER_GOLD_ORE)) left++;
            h.assertTrue(count(companion, Items.GOLD_NUGGET) > 0 && count(companion, Items.RAW_GOLD) == 0 && left == 2,
                    "The resumed order dug past four blocks (left " + left + "): " + report(companion));
            h.assertTrue(result.startsWith("Добыл 4 блока «") && !result.contains("из 4"), "Wrong answer: " + result);
        });
    }

    /**
     * «Добудь 4 железа» with only two blocks in sight, one taken, then put aside: the resumed order still asks the whole four,
     * so the two blocks that opened meanwhile are dug up to four, not stopped at the old promise of two.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void aResumedOrderGrowsBackToTheNumberAskedWhenOreOpens(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        h.setBlock(new BlockPos(20, 1, 14), Blocks.IRON_ORE);
        h.setBlock(new BlockPos(20, 1, 15), Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var player = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(companion.startWork("mine_ore", "minecraft:iron_ore", 4).success(), "Ore order not accepted");
        boolean[] ordered = {false};
        h.onEachTick(() -> {
            if (ordered[0] || companion.hasPendingLoot() || count(companion, Items.RAW_IRON) < 1) return;
            ordered[0] = true;
            h.assertTrue(CompanionEvents.executeAction(player, "come", "", 1).success(), "The call was refused");
            h.setBlock(new BlockPos(20, 1, 16), Blocks.IRON_ORE);
            h.setBlock(new BlockPos(20, 1, 17), Blocks.IRON_ORE);
        });
        h.succeedWhen(() -> {
            h.assertTrue(ordered[0], "The order was never put aside");
            done(h, companion);
            String result = companion.getLastTaskResult();
            int left = 0;
            for (int z = 14; z <= 17; z++) if (h.getBlockState(new BlockPos(20, 1, z)).is(Blocks.IRON_ORE)) left++;
            h.assertTrue(count(companion, Items.RAW_IRON) == 4 && left == 0,
                    "The resumed order stopped short (left " + left + ", " + count(companion, Items.RAW_IRON) + " raw iron): " + report(companion));
            h.assertTrue(result.startsWith("Добыл 4 блока «") && !result.contains("из 4"), "Wrong answer: " + result);
        });
    }

    /** A separate ore order later in the plan counts the bag's own stock: the second «добудь 4 железа» digs nothing over four carried. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aSeparateOreOrderInThePlanStillCountsTheBagStock(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int z = 12; z <= 15; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.IRON_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.RAW_IRON, 4));
        var actions = List.of(new PlannedAction("mine_ore", 0, 4, "minecraft:iron_ore"),
                new PlannedAction("verify_item", 0, 4, "minecraft:raw_iron"),
                new PlannedAction("mine_ore", 0, 4, "minecraft:iron_ore"));
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(!report.contains("План остановлен") && !report.contains("Часть не вышла"), "The plan failed: " + report);
            int left = 0;
            for (int z = 12; z <= 15; z++) if (h.getBlockState(new BlockPos(20, 1, z)).is(Blocks.IRON_ORE)) left++;
            h.assertTrue(left == 4 && count(companion, Items.RAW_IRON) == 4, "The separate order dug over the bag stock: " + left + " left, " + report);
        });
    }

    /** «Добудь 8 редстоуна» over one block: the shortfall is named in items («4 из 8 редстоуна»), not in blocks of another unit. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void eightRedstoneOverOneBlockNamesTheItems(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        h.setBlock(new BlockPos(20, 1, 16), Blocks.REDSTONE_ORE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        var actions = List.of(new PlannedAction("mine_ore", 0, 8, "minecraft:redstone_ore"));
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.REDSTONE) >= 4, "No redstone: " + report);
            h.assertTrue(report.contains("из 8 редстоуна") && !report.contains("из 8 блоков"), "Mixed units: " + report);
        });
    }

    /** «Добудь 16 алмазов» with five in sight and three over lava: the refusal names the sixteen asked, not the five promised. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void sixteenDiamondsRefusedNamesTheNumberAsked(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        wall(h);
        for (int z = 12; z <= 16; z++) h.setBlock(new BlockPos(20, 1, z), Blocks.DIAMOND_ORE);
        for (int z = 14; z <= 16; z++) h.setBlock(new BlockPos(20, 0, z), Blocks.LAVA);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        var actions = List.of(new PlannedAction("mine_ore", 0, 16, "minecraft:diamond_ore"));
        var future = say(h, companion, actions);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.DIAMOND) == 2, "Expected two diamonds: " + report);
            h.assertTrue(report.contains("из 16 блоков") && !report.contains("из 5 блоков"), "Wrong shortfall: " + report);
        });
    }

    /** The words of the phrase above, through the player's own router, run by the plan runner. */
    private static CompletableFuture<CompanionPlanRunner.Outcome> say(GameTestHelper h, CompanionEntity companion, List<PlannedAction> actions) {
        return CompanionPlanRunner.run(actions,
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-ore", () -> false));
    }

    private static CompanionEntity flat(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        bind(h, companion);
        return companion;
    }
    /** A stone wall three high across the arena at x=20..22, facing Oleg. */
    private static void wall(GameTestHelper h) {
        for (int x = 20; x <= 23; x++) for (int z = 10; z <= 22; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
    }
    private static CompanionEntity buried(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < SURFACE; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 || x == 0 || x == 31 || z == 0 || z == 31 ? Blocks.BEDROCK
                    : y <= 3 ? Blocks.STONE : y == SURFACE - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, SURFACE, 16);
        bind(h, companion);
        return companion;
    }
    private static void bind(GameTestHelper h, CompanionEntity companion) {
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
    }
    private static String report(CompanionEntity companion) { return companion.getDeedsForAi() + " | bag: " + companion.getStoredItemsSummary(); }
    private static void done(GameTestHelper h, CompanionEntity companion) {
        h.assertTrue(!companion.isGatheringTask() && !companion.isWorking(), "Work still active: " + companion.getLastTaskResult());
    }
    /** The wear on the stack of this item, in the bag or in either hand; -1 when he has none. */
    private static int damage(CompanionEntity companion, Item item) {
        int found = -1;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) found = Math.max(found, companion.getItem(slot).getDamageValue());
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) found = Math.max(found, companion.getItemBySlot(slot).getDamageValue());
        return found;
    }
    /** A pickaxe with Silk Touch: it brings the ore block itself instead of the raw drop. */
    private static ItemStack silkPick(GameTestHelper h, Item tool) {
        ItemStack pick = new ItemStack(tool);
        pick.enchant(h.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SILK_TOUCH), 1);
        return pick;
    }
    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
