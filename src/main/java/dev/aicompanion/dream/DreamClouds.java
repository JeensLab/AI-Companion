package dev.aicompanion.dream;

import static dev.aicompanion.dream.DreamWorkshop.timber;

import dev.aicompanion.dream.DreamWorkshop.Piece;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

final class DreamClouds {
    private DreamClouds() { }

    static int plan(List<Piece> plan) {
        // Three roofed landings around a ring. The centre stays clear for the return column.
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
            if (x != 0 || z != 0) timber(plan, x, 0, z);
        for (int arm : new int[]{-1, 0, 1}) {
            for (int d = 2; d <= 3; d++) for (int w = -1; w <= 1; w++)
                timber(plan, arm == 0 ? w : arm * d, 0, arm == 0 ? -d : w);
            for (int w : new int[]{-1, 1}) for (int y = 1; y <= 2; y++)
                timber(plan, arm == 0 ? w : arm * 3, y, arm == 0 ? -3 : w);
            for (int d = 3; d >= 2; d--) for (int w = -1; w <= 1; w++)
                timber(plan, arm == 0 ? w : arm * d, 3, arm == 0 ? -d : w);
        }
        return 3;
    }

    static String check(ServerLevel level, BlockPos center) {
        if (level.dimension() != Level.OVERWORLD) return "Нужен простор над облаками.";
        for (var part : DreamWorkshop.plan(DreamProject.CITY).pieces()) {
            if (part.offset().getY() != 0) continue;
            if (supportBelow(level, center.offset(part.offset())) != null)
                return "Под островами ещё осталась опора.";
        }
        return null;
    }

    static BlockPos supportBelow(ServerLevel level, BlockPos floor) {
        for (int i = 1; i <= 3; i++) {
            var pos = floor.below(i);
            if (!level.isEmptyBlock(pos)) return pos;
        }
        return null;
    }
}
