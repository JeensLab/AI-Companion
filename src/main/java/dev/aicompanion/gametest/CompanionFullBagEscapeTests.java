package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A full bag never keeps him shut in (ticket 291): the way out is cut and what has no room lies on the ground. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFullBagEscapeTests {
    private static final int TOP = 8, TIMEOUT = 2400;

    /** Live run 26.12: the block was dug to the end, not broken for want of room, and the rescue began again on it, without end. */
    @GameTest(template = "tall_tree", timeoutTicks = TIMEOUT)
    public static void stepsAreCutOutOfTheRavineWithAFullBag(GameTestHelper h) {
        CompanionEntity c = ravine(h, Blocks.STONE);
        h.succeedWhen(() -> {
            up(h, c);
            h.assertTrue(lies(h, Items.COBBLESTONE), "No cobblestone on the ground");
        });
    }

    private static void up(GameTestHelper h, CompanionEntity c) {
        h.assertTrue(c.getY() >= h.absolutePos(new BlockPos(0, TOP + 1, 0)).getY() - .01, "Still down at " + h.relativePos(c.blockPosition()) + ": " + c.getLastTaskResult());
    }

    private static boolean lies(GameTestHelper h, net.minecraft.world.item.Item item) {
        return h.getEntities(EntityType.ITEM).stream().anyMatch(dropped -> dropped.getItem().is(item));
    }

    /** At the bottom of a ravine eight deep with every slot taken, following a player who stands on its edge. */
    private static CompanionEntity ravine(GameTestHelper h, Block walls) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            boolean trench = x >= 15 && x <= 17 && z >= 8 && z <= 28;
            for (int y = 1; y <= TOP; y++) if (!trench) h.setBlock(new BlockPos(x, y, z), walls);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = h.makeMockServerPlayerInLevel();
        var edge = h.absolutePos(new BlockPos(10, TOP + 1, 16));
        p.teleportTo(edge.getX() + .5, edge.getY(), edge.getZ() + .5);
        c.setOwnerId(p.getUUID());
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.STICK, 64));
        c.setFollowing(true);
        return c;
    }
}
