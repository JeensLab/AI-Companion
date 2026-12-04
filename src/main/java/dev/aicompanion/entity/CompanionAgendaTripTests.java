package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The kit of a trip to the mine (task 103): what the chests of the home hold, as the take orders of the kit will find it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAgendaTripTests {
    private CompanionAgendaTripTests() { }

    /** A double chest of 20 + 20 torches holds 40, not 80: each half opens the whole chest, and a kit that asked for 64 would come back short and stop. */
    @GameTest(template = "empty")
    public static void aDoubleChestAtHomeIsCountedOnce(GameTestHelper h) {
        BlockPos left = h.absolutePos(new BlockPos(2, 1, 2)), right = left.relative(Direction.NORTH.getClockWise());
        var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        h.getLevel().setBlock(left, chest.setValue(ChestBlock.TYPE, ChestType.LEFT), 2 | 16);
        h.getLevel().setBlock(right, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT), 2 | 16);
        for (BlockPos half : new BlockPos[]{left, right}) ((ChestBlockEntity) h.getLevel().getBlockEntity(half)).setItem(0, new ItemStack(Items.TORCH, 20));
        int torches = CompanionAgendaTrip.homeChests(h.getLevel(), left).getOrDefault(Items.TORCH, 0);
        h.assertTrue(torches == 40, "Torches counted at home: " + torches);
        h.succeed();
    }

    /** Ore remembered under the floor of his stairs' entrance is no target, and the remembered ore beyond it is still the next one, though farther. */
    @GameTest(template = "empty")
    public static void oreUnderHisStairsDoesNotHoldBackTheOtherRememberedOre(GameTestHelper h) {
        for (int x = 0; x <= 8; x++) for (int z = 0; z <= 4; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        BlockPos under = h.absolutePos(new BlockPos(2, 1, 2)), beyond = h.absolutePos(new BlockPos(7, 1, 2));
        h.setBlock(new BlockPos(2, 1, 2), Blocks.IRON_ORE);
        h.setBlock(new BlockPos(7, 1, 2), Blocks.IRON_ORE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 3, 2, 2);
        c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        c.work.mine.start(under.above(), Direction.EAST);
        c.work.mine.unbroken.remember(under, CompanionOre.Kind.IRON);
        c.work.mine.unbroken.remember(beyond, CompanionOre.Kind.IRON);
        BlockPos next = new CompanionExpeditionOre(c.work, new CompanionExpeditionDig(c.work)).known(h.getLevel(), c.blockPosition(), 16);
        h.assertTrue(beyond.equals(next), "The next remembered ore: " + next + ", not " + beyond);
        h.succeed();
    }
}
