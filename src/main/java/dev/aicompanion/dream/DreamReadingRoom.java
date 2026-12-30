package dev.aicompanion.dream;

import static dev.aicompanion.dream.DreamWorkshop.timber;

import dev.aicompanion.dream.DreamWorkshop.Piece;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

final class DreamReadingRoom {
    private DreamReadingRoom() { }

    static int plan(List<Piece> plan) {
        // Reading bays face the central aisle. Six slots in each of the twelve shelves.
        for (int side : new int[]{-1, 1}) {
            var shelf = Blocks.CHISELED_BOOKSHELF.defaultBlockState()
                    .setValue(HorizontalDirectionalBlock.FACING, side < 0 ? Direction.EAST : Direction.WEST);
            for (int y = 0; y < 2; y++)
                for (int z = -1; z <= 1; z++) plan.add(new Piece(new BlockPos(side * 3, y, z), shelf));
            for (int z : new int[]{-2, 2})
                for (int y = 0; y < 3; y++) timber(plan, side * 3, y, z);
            for (int z = -1; z <= 1; z++) timber(plan, side * 3, 2, z);
            for (int x = 2; x >= 0; x--) for (int z = -2; z <= 2; z++)
                if (x != 0 || side == 1) timber(plan, side * x, 3, z);
            timber(plan, side, 0, 1);
        }
        return 3;
    }
}
