package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAutonomy;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFacts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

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

    /**
     * The promise counts the ore he can see from outside, not a vein sealed in stone: a hidden vein of three promises one (the
     * mine may still prove it by a tunnel), while the same three with a face open promise three (the review, 412).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void orePromiseCountsOnlyOreInSight(GameTestHelper h) {
        CompanionEntity companion = flat(h);
        // A stone block around the vein: every face of the three ore is in stone.
        for (int x = 20; x <= 22; x++) for (int y = 1; y <= 3; y++) for (int z = 9; z <= 13; z++)
            h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int z = 10; z <= 12; z++) h.setBlock(new BlockPos(21, 2, z), Blocks.GOLD_ORE);
        h.assertTrue(companion.orePromise("minecraft:gold_ore", 16) == 1,
                "A sealed vein of three promised " + companion.orePromise("minecraft:gold_ore", 16));
        // The same three at the stone's west edge: each has a face in the open.
        for (int x = 20; x <= 22; x++) for (int y = 1; y <= 3; y++) for (int z = 9; z <= 13; z++)
            h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int z = 10; z <= 12; z++) h.setBlock(new BlockPos(20, 2, z), Blocks.GOLD_ORE);
        h.assertTrue(companion.orePromise("minecraft:gold_ore", 16) == 3,
                "Three ore in sight promised " + companion.orePromise("minecraft:gold_ore", 16));
        h.succeed();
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
        var future = CompanionPlanRunner.run(plan, new CompanionServerPlanPort(h.getLevel().getServer(), companion.getOwnerId(), "gametest-ore-plan", () -> false));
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
        h.assertTrue(coal != null && coal.item().equals("minecraft:coal_ore") && coal.count() == 16, "Coal without number: " + coal);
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
     * Review of #405: an open flat, the order begins at x=4 and asks for three iron. Iron A lies in the open at x=12, in sight; iron B at x=14 sits
     * in a stone cage with an air gap at x=13 that A shuts (A and B do not touch, so the vein does not take B: only the re-look can), so B is not seen until A is mined; iron C at x=22 is in the open, but 18 blocks from the start (the zone is
     * 16) and out of sight from there. A is mined, and the look after that break, from where he stands now (nearer to C), sees B (inside the zone)
     * and C (in sight, but outside the zone). B is taken, C is not: the re-look counts the zone from the order's start, not from his feet.
     * The same origin bounds the depth below the start.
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
            h.assertTrue(h.getBlockState(a).isAir() && h.getBlockState(b).isAir(), "The ore inside the zone was not mined: " + report(companion) + " | " + companion.getLastTaskResult());
            h.assertTrue(h.getBlockState(c).is(Blocks.IRON_ORE) && count(companion, Items.RAW_IRON) == 2, "Took the ore outside the zone: " + report(companion));
            h.assertTrue(companion.getLastTaskResult().contains("Добыл 2 из 3"), companion.getLastTaskResult());
        });
    }

    /** Review of #405: at the default search radius (64) the zone of an order is still 16 from its start, not the autonomy leash: iron 18 blocks off stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void anOrderAtTheDefaultSearchRadiusKeepsTheZoneOfSixteen(GameTestHelper h) {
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
            h.assertTrue(h.getBlockState(a).isAir() && h.getBlockState(c).is(Blocks.IRON_ORE) && count(companion, Items.RAW_IRON) == 1, "Zone wider than 16: " + report(companion));
        });
    }

    /** Review of #405: the look after the break finds no more ore: the order ends once, with the honest «1 из 2», and does not look again and again. */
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
            h.assertTrue(!companion.didLastTaskSucceed() && count(companion, Items.RAW_IRON) == 1 && h.getBlockState(ore).isAir(), report(companion) + " | " + said);
            h.assertTrue(said.contains("Добыл 1 из 2") && said.contains("Больше доступной руды"), said);
        });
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
    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
