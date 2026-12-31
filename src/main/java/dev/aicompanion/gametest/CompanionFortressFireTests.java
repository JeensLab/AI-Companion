package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** In game 31.12, at a Nether fortress: in full diamond he burnt to death, four seconds of it standing in a fire by the player. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFortressFireTests {
    private static final int FLOOR = 10;

    private CompanionFortressFireTests() { }

    /** Following, he stands by the player and a fireball lights the floor under him: he steps out of it, as a player does, and is not set alight. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void aFireUnderHimHeStepsOutOfIt(GameTestHelper h) {
        CompanionEntity c = bridge(h, 14, 6, 15, 7);
        BlockPos[] fire = {null};
        h.onEachTick(() -> {
            long tick = h.getTick();
            if (tick == 20) {
                fire[0] = c.blockPosition();
                h.getLevel().setBlockAndUpdate(fire[0].below(), Blocks.NETHERRACK.defaultBlockState());
                h.getLevel().setBlockAndUpdate(fire[0], Blocks.FIRE.defaultBlockState());
            }
            if (tick == 60) {
                h.assertTrue(!new AABB(fire[0]).intersects(c.getBoundingBox()), "Stands in the fire two seconds on, health " + c.getHealth());
                h.assertTrue(!c.isOnFire(), "Out of the fire, but alight: " + c.getRemainingFireTicks());
                h.assertTrue(c.getHealth() >= 17, "Burnt on the way out: " + c.getHealth());
                h.succeed();
            }
        });
    }

    /** A fire at his head only, on a log by him, and the player walks off: he comes out from under it and after the player, not into the middle of the same cell. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void aFireAtHisHeadHeStepsOutOfItToo(GameTestHelper h) {
        CompanionEntity c = bridge(h, 14, 6, 15, 7);
        BlockPos[] fire = {null};
        h.onEachTick(() -> {
            long tick = h.getTick();
            if (tick == 20) {
                fire[0] = c.blockPosition().above();
                h.getLevel().setBlockAndUpdate(fire[0].north(), Blocks.OAK_LOG.defaultBlockState());
                h.getLevel().setBlockAndUpdate(fire[0], Blocks.FIRE.defaultBlockState().setValue(net.minecraft.world.level.block.FireBlock.NORTH, true));
            }
            if (tick == 21) {
                BlockPos off = h.absolutePos(new BlockPos(25, FLOOR + 1, 7));
                h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()).teleportTo(off.getX() + .5, off.getY(), off.getZ() + .5);
            }
            if (tick == 60) {
                h.assertTrue(!new AABB(fire[0]).intersects(c.getBoundingBox()), "Stands with his head in the fire, health " + c.getHealth());
                h.succeed();
            }
        });
    }

    /** A bridge of nether brick seven wide with no parapet over a lake of lava, he in diamond on it and following the player who stands there. */
    private static CompanionEntity bridge(GameTestHelper h, int x, int z, int playerX, int playerZ) {
        for (int bx = 0; bx < 32; bx++) for (int bz = 0; bz < 32; bz++) for (int y = 0; y < 24; y++) {
            boolean shell = bx == 0 || bx == 31 || bz == 0 || bz == 31 || y == 0;
            boolean deck = y == FLOOR && bz >= 3 && bz <= 9;
            h.setBlock(new BlockPos(bx, y, bz), shell ? Blocks.BEDROCK : deck ? Blocks.NETHER_BRICKS : y == 1 ? Blocks.LAVA : Blocks.AIR);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), x, FLOOR + 1, z);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(playerX, FLOOR + 1, playerZ));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        CompanionEvents.executeAction(player, "follow", "", 1);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        return c;
    }
}
