package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.*;
import dev.aicompanion.entity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHostilesTests {

    @GameTest(template = "tall_tree")
    public static void hiddenCreeperIsNotAnObservation(GameTestHelper h) {
        var c = CompanionSpecTestKit.setup(h); c.setNoAi(true);
        var creeper=h.spawn(EntityType.CREEPER,20,1,16); creeper.setNoAi(true);
        for(int y=1;y<=4;y++) for(int z=13;z<=19;z++) h.setBlock(new BlockPos(18,y,z), Blocks.STONE);
        h.assertTrue(!CompanionHostiles.observed(c,creeper,8), "Creeper seen through solid wall");
        for(int y=1;y<=4;y++) for(int z=13;z<=19;z++) h.setBlock(new BlockPos(18,y,z), Blocks.AIR);
        h.assertTrue(CompanionHostiles.observed(c,creeper,8), "Visible creeper not observed"); h.succeed();
    }
}
