package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.*;
import dev.aicompanion.entity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlaceBlockTests {

    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void missingWorkbenchIsCraftedBeforePlacement(GameTestHelper h) {
        var c = CompanionSpecTestKit.setup(h); c.setItem(0, new ItemStack(Items.OAK_LOG, 2));
        h.assertTrue(c.startWork("place_block", "minecraft:crafting_table", 1).success(), "Order rejected");
        h.succeedWhen(() -> { CompanionSpecTestKit.done(h, c); h.assertTrue(c.didLastTaskSucceed(), c.getLastTaskResult());
            h.assertTrue(CompanionSpecTestKit.blocks(h, Blocks.CRAFTING_TABLE) == 1, "No real workbench"); });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void furnaceIsCraftedAndPlacedFromRealStone(GameTestHelper h) {
        var c = CompanionSpecTestKit.setup(h); c.setItem(0, new ItemStack(Items.COBBLESTONE, 8));
        h.setBlock(new BlockPos(17,1,16), Blocks.CRAFTING_TABLE);
        c.startWork("place_block", "minecraft:furnace", 1);
        h.succeedWhen(() -> { CompanionSpecTestKit.done(h, c); h.assertTrue(c.didLastTaskSucceed(), c.getLastTaskResult());
            h.assertTrue(CompanionSpecTestKit.blocks(h, Blocks.FURNACE) == 1 && CompanionSpecTestKit.blocks(h, Blocks.CRAFTING_TABLE) == 1, "Furnace missing or bench duplicated"); });
    }

    @GameTest(template = "tall_tree")
    public static void unknownInteriorFailsWithoutOutsideSubstitution(GameTestHelper h) {
        var c = CompanionSpecTestKit.setup(h); c.setItem(0, new ItemStack(Items.CHEST));
        var result = c.startWork("place_block", "minecraft:chest", 1, "inside_house");
        h.assertTrue(!result.success() && result.status() == CompanionActionResult.Status.BLOCKED, "Missing house was not blocked");
        h.assertTrue(CompanionSpecTestKit.blocks(h, Blocks.CHEST) == 0 && c.getItem(0).is(Items.CHEST), "Placed outside or lost item"); h.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void chestGoesInsideSavedHouseThroughDoor(GameTestHelper h) {
        var c = CompanionSpecTestKit.setup(h);
        BlockPos base = new BlockPos(20,0,20);
        for (int x=0;x<5;x++) for (int z=0;z<5;z++) {
            h.setBlock(base.offset(x,0,z), Blocks.OAK_PLANKS); h.setBlock(base.offset(x,4,z), Blocks.OAK_SLAB);
            if (x==0 || x==4 || z==0 || z==4) for(int y=1;y<=3;y++) h.setBlock(base.offset(x,y,z), Blocks.OAK_PLANKS);
        }
        h.setBlock(base.offset(2,1,0), Blocks.AIR); h.setBlock(base.offset(2,2,0), Blocks.AIR);
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.FACING, net.minecraft.core.Direction.NORTH);
        h.setBlock(base.offset(2,1,0), door); h.setBlock(base.offset(2,2,0), door.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        CompoundTag saved = new CompoundTag(); c.addAdditionalSaveData(saved);
        CompoundTag house = new CompoundTag(); house.putLong("Base", h.absolutePos(base).asLong()); house.putString("Wood", "oak");
        house.putString("Dimension", h.getLevel().dimension().location().toString()); saved.put("SmallHouse", house); c.readAdditionalSaveData(saved);
        c.setItem(0, new ItemStack(Items.CHEST)); c.startWork("place_block", "minecraft:chest", 1, "inside_house");
        h.succeedWhen(() -> { CompanionSpecTestKit.done(h, c); h.assertTrue(c.didLastTaskSucceed(), c.getLastTaskResult());
            int inside=0; for (BlockPos p:BlockPos.betweenClosed(base.offset(1,1,1),base.offset(3,1,3))) if(h.getBlockState(p).is(Blocks.CHEST)) inside++;
            h.assertTrue(inside==1 && CompanionSpecTestKit.blocks(h, Blocks.CHEST)==1, "Chest placed outside"); });
    }
}
