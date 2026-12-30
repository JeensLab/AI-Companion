package dev.aicompanion.dream;

import static dev.aicompanion.dream.DreamWorkshop.timber;

import dev.aicompanion.dream.DreamWorkshop.Piece;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.AABB;

final class DreamFort {
    private DreamFort() { }

    static int plan(List<Piece> plan) {
        // Gatehouse, crenellations, and a raised seat overlooking the village square.
        for (int side : new int[]{-1, 1}) {
            for (int y = 0; y <= 3; y++) for (int x = 2; x <= 3; x++) timber(plan, side * x, y, -2);
            for (int y = 0; y <= 3; y++) timber(plan, side * 3, y, -1);
            timber(plan, side * 3, 4, -2);
            timber(plan, side, 3, -2);
            for (int z = 1; z <= 3; z++) timber(plan, side * 3, 0, z);
            timber(plan, side, 0, 2);
            timber(plan, side, 0, 3);
            timber(plan, side, 1, 3);
        }
        timber(plan, 0, 3, -2);
        timber(plan, 0, 0, 2);
        for (int y = 0; y <= 2; y++) timber(plan, 0, y, 3);
        return 3;
    }

    static String check(ServerLevel level, BlockPos center) {
        var district = new AABB(center).inflate(24, 8, 24);
        return level.getEntitiesOfClass(Villager.class, district,
                v -> v.isAlive() && !v.isBaby() && !v.isPassenger() && !v.isLeashed()).size() >= 2
                ? null : "Ищу место для крепости в деревне с двумя взрослыми жителями.";
    }
}
