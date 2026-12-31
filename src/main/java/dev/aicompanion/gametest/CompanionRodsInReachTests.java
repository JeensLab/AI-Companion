package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * In game 31.12, on a broken bridge of a Nether fortress with dozens of blazes about: twenty minutes, forty arrows and no rod. The blazes walked
 * floors one block across a gap from his; those he shot dropped their rods there, out of his reach.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionRodsInReachTests {
    private static final int FLOOR = 10;

    private CompanionRodsInReachTests() { }

    /** Live blazes on a floor two blocks across the gap, new ones for the dead: he lays the way over and brings rods, alive. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void acrossTheGapHeGoesToTheBlazesForTheirRods(GameTestHelper h) {
        CompanionEntity c = bridge(h, 10);
        c.setItem(2, new ItemStack(Items.COBBLESTONE, 64));
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "Dead at tick " + h.getTick() + ", rods " + rods(c));
            if (h.getTick() % 100 == 5) for (int i = h.getEntities(EntityType.BLAZE).size(); i < 3; i++) h.spawn(EntityType.BLAZE, 8 + 6 * i, FLOOR + 1, 18 + i % 3 * 3);
            // As the goal does, he is sent again after a hunt that ended with none in sight.
            if (h.getTick() % 200 == 10 && !c.isWorking()) order(h, c);
        });
        h.succeedWhen(() -> h.assertTrue(rods(c) >= 2, "Rods: " + rods(c) + ", at " + h.relativePos(c.blockPosition()).toShortString() + ": " + c.getLastTaskResult()));
    }

    /** Blazes over the lava and no floor near: he says what would help instead of shooting rods into the lava. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void overTheLavaHeAsksToBeLedToAFloor(GameTestHelper h) {
        CompanionEntity c = bridge(h, 40);
        c.setItem(2, new ItemStack(Items.COBBLESTONE, 64));
        for (int i = 0; i < 4; i++) still(h, 6 + 6 * i, 24);
        h.runAtTickTime(10, () -> order(h, c));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 20 && !c.isWorking(), "Still at it: " + c.getLastTaskResult());
            h.assertTrue(c.getLastTaskResult().contains("Отведи меня к спавнеру ифритов"), "Said: " + c.getLastTaskResult());
            h.assertTrue(c.getItem(1).getCount() >= 60, "Arrows left: " + c.getItem(1).getCount());
        });
    }

    /** Live blazes about a floor ten blocks across the gap, more than he lays, a spawner in his sight: he says so in time, their flying about does not put it off. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void flyingAboutFarAcrossTheyAreGivenUpInTime(GameTestHelper h) {
        CompanionEntity c = bridge(h, 18);
        c.setItem(2, new ItemStack(Items.COBBLESTONE, 64));
        h.setBlock(new BlockPos(14, FLOOR + 1, 19), Blocks.SPAWNER);
        ((net.minecraft.world.level.block.entity.SpawnerBlockEntity) h.getBlockEntity(new BlockPos(14, FLOOR + 1, 19))).setEntityId(EntityType.BLAZE, h.getLevel().random);
        for (int i = 0; i < 6; i++) h.spawn(EntityType.BLAZE, 4 + 4 * i, FLOOR + 1, 22 + i % 3 * 3);
        h.onEachTick(() -> c.setHealth(c.getMaxHealth()));
        h.runAtTickTime(10, () -> order(h, c));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 20 && !c.isWorking(), "Still at it: " + c.getLastTaskResult() + ", at " + h.relativePos(c.blockPosition()).toShortString());
            h.assertTrue(c.getLastTaskResult().contains("Отведи меня к спавнеру ифритов"), "Said: " + c.getLastTaskResult());
        });
    }

    /** His arrows do one blaze across the gap no harm, as in game 31.12, where fifty went at one from one spot: he does not shoot the bag empty at it. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void arrowsThatDoNothingAreSpared(GameTestHelper h) {
        CompanionEntity c = bridge(h, 16);
        Blaze blaze = h.spawn(EntityType.BLAZE, 14, FLOOR + 1, 17);
        blaze.setNoAi(true); blaze.setNoGravity(true); blaze.setInvulnerable(true);
        h.onEachTick(() -> c.setTarget(blaze));
        h.runAtTickTime(600, () -> {
            int spent = 64 - c.getItem(1).getCount();
            h.assertTrue(spent >= 4 && spent <= 18, "Arrows spent: " + spent);
            h.succeed();
        });
    }

    /** His rod lies on a ledge three blocks across the gap: he lays the way to it and takes it up. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aRodAcrossTheGapIsFetched(GameTestHelper h) {
        CompanionEntity c = bridge(h, 40);
        c.setItem(2, new ItemStack(Items.COBBLESTONE, 64));
        for (int x = 12; x <= 16; x++) for (int z = 11; z <= 13; z++) h.setBlock(new BlockPos(x, FLOOR, z), Blocks.NETHER_BRICKS);
        still(h, 14, 27);
        ItemEntity rod = h.spawnItem(Items.BLAZE_ROD, 14.5F, FLOOR + 1, 12.5F);
        rod.setDeltaMovement(0, 0, 0);
        h.runAtTickTime(5, () -> c.claimDrops(List.of(rod)));
        h.runAtTickTime(10, () -> order(h, c));
        h.succeedWhen(() -> h.assertTrue(rods(c) == 1 && c.isAlive(), "The rod is not his: " + h.relativePos(c.blockPosition()).toShortString() + ", " + c.getLastTaskResult()));
    }

    private static int rods(CompanionEntity c) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BLAZE_ROD)) count += c.getItem(slot).getCount();
        return count;
    }

    private static void order(GameTestHelper h, CompanionEntity c) {
        CompanionEvents.executeAction((ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId()), "hunt_drop", "minecraft:blaze_rod", 8);
    }

    private static void still(GameTestHelper h, int x, int z) {
        Blaze blaze = h.spawn(EntityType.BLAZE, x, FLOOR + 2, z);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
    }

    /** A bridge of nether brick five wide over a lake of lava, another floor from {@code far} on; he in diamond with a bow on the first, beside the player. */
    private static CompanionEntity bridge(GameTestHelper h, int far) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < 24; y++) {
            boolean shell = x == 0 || x == 31 || z == 0 || z == 31 || y == 0;
            boolean deck = y == FLOOR && (z >= 3 && z <= 7 || z >= far);
            h.setBlock(new BlockPos(x, y, z), shell ? Blocks.BEDROCK : deck ? Blocks.NETHER_BRICKS : y == 1 ? Blocks.LAVA : Blocks.AIR);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 14, FLOOR + 1, 5);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setInvulnerable(true);
        BlockPos stand = h.absolutePos(new BlockPos(16, FLOOR + 1, 5));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        CompanionEvents.executeAction(player, "follow", "", 1);
        c.setSearchRadius(64);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        c.setItem(0, new ItemStack(Items.BOW));
        c.setItem(1, new ItemStack(Items.ARROW, 64));
        c.setItem(3, new ItemStack(Items.COOKED_BEEF, 32));
        return c;
    }
}
