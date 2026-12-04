package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * The next cell of the mine has no pickaxe of his for it: what is done about it. The stone pickaxe is made, the iron one spares its wear for the rock
 * where the way up costs more, or for a diamond in sight; otherwise the way to supplies: back to the first entrance of a buried mine, or up.
 */
final class CompanionExpeditionNoTool {
    /** GOES_ON: the dig goes on as it is; LAST_PICKAXE: the last stone pickaxe is kept, up for more; ORIGIN: to the first entrance; CLIMB: up for supplies. */
    enum Way { GOES_ON, LAST_PICKAXE, ORIGIN, CLIMB }

    /** Wear of the iron pickaxe kept for the diamond itself, and how near a diamond in sight must be to spend the rest on rock. */
    private static final int DIAMOND_IRON = 4, DIAMOND_SIGHT = 8;

    private final CompanionWork w;
    private final CompanionExpeditionDig dig;
    private final CompanionExpeditionSupply supply;

    CompanionExpeditionNoTool(CompanionWork w, CompanionExpeditionDig dig, CompanionExpeditionSupply supply) {
        this.w = w;
        this.dig = dig;
        this.supply = supply;
    }

    /**
     * Nothing to dig with and nothing to make a pickaxe of, at the start of a step: why it ends at once, or null. The walk down his stairs would end at
     * their foot with the climb back. Not in a pit under the ground (a restarted mine's entrance is the pit itself): there the climb for wood is the way,
     * and ending here would repeat for ever. Nor in a cave far from the stairs: a mine begun bare-handed there ends buried in a pit (run void-5 of
     * 20261031); below the surface a worn iron pickaxe is still a pickaxe, for ore in sight.
     */
    String bareHanded(ServerLevel level, BlockPos here, boolean hadStone) {
        CompanionMineSite mine = w.mine;
        boolean inPit = mine.buried() && !CompanionExpeditionRecord.underSky(level, here.above());
        boolean above = mine.exists() && here.getY() >= mine.entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH;
        if (!mine.exists() || inPit || hadStone || dig.hasRockTool() || !above && dig.ironLeft(0) || supply.canMakePickaxe()) return null;
        return CompanionExpeditionClimb.shortage(false, false) + (above ? " Копать нечем, остался наверху." : " Копать нечем, остался на месте.");
    }

    /** {@code onFloor}: in the corridors of the floor; {@code toOrigin}: the way back to the first entrance may be taken. */
    Way way(boolean onFloor, boolean hadStone, boolean toOrigin, CompanionOre.Kind kind, int farEntrance) {
        if (dig.reserved) return Way.LAST_PICKAXE;
        if (!dig.lackedOre && supply.craftStonePickaxe()) return Way.GOES_ON;
        // Normally the iron one is kept for ore and he goes up for supplies; from a mine started under the ground with no cells of the way up in the record there is no way up,
        // a step that began without a stone pickaxe has been up for them already: the way back down with nothing new is no use; and from a tunnel at the foot the climb costs more than the wear.
        if (!dig.lackedOre && !dig.ironForRock && (w.mine.buried() && w.mine.above().isEmpty() || !hadStone || onFloor || supply.stuckCrafting()) && dig.spareIron()) { dig.ironForRock = true; return Way.GOES_ON; }
        // A diamond in sight is worth the last wear of the iron pickaxe: the wear kept for ore is for this very ore, and the way up needs none but the staircase out of a pit.
        int last = DIAMOND_IRON + CompanionExpeditionClimb.cutWear(w.mine);
        if (!dig.lackedOre && !dig.ironForRock && dig.ironLeft(last) && dig.oreInSight((ServerLevel) w.owner.level(), kind, DIAMOND_SIGHT)) { dig.ironForRock(last); return Way.GOES_ON; }
        // A pit under the ground has no supplies above it, and its entrance leads nowhere: wood and stone are at the first entrance on the surface.
        ServerLevel level = (ServerLevel) w.owner.level();
        if (toOrigin && !dig.lackedOre && w.mine.buried() && CompanionExpeditionRecord.originNear(w.mine, farEntrance) && CompanionExpeditionRecord.originSide(level, w.mine) != null) return Way.ORIGIN;
        return Way.CLIMB;
    }
}
