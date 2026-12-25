package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionBuildPlacement;
import dev.aicompanion.entity.CompanionBuildPlacement.Site;
import dev.aicompanion.entity.CompanionFoundation.Material;
import dev.aicompanion.entity.CompanionFoundation.Plan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/** The local placement confirmation, carried through the same queue as a placed building. */
public record CompanionFoundationOrder(Plan plan, Site house, String dimension) {
    public static final String ACTION = "build_foundation";

    public PlannedAction step() {
        var pos = plan.corner();
        String footprint = pos.getX() + "," + pos.getY() + "," + pos.getZ() + "," + plan.width() + "," + plan.depth();
        return new PlannedAction(ACTION, 0, 1, plan.material().name(), footprint, dimension + "|" + (house == null ? "" : house.item()));
    }

    public static CompanionFoundationOrder read(String item, String slot, String location) {
        if (item == null || slot == null || location == null) return null;
        var bounds = slot.split(",", -1);
        int separator = location.indexOf('|');
        if (bounds.length != 5 || separator <= 0) return null;
        String dimension = location.substring(0, separator);
        String building = location.substring(separator + 1);
        var house = building.isEmpty() ? null : Site.parse(building);
        if (house == null && !building.isEmpty()) return null;
        try {
            var corner = new BlockPos(Integer.parseInt(bounds[0]), Integer.parseInt(bounds[1]), Integer.parseInt(bounds[2]));
            var plan = new Plan(corner, Integer.parseInt(bounds[3]), Integer.parseInt(bounds[4]), Material.valueOf(item));
            return new CompanionFoundationOrder(plan, house, dimension);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    /** The house a finished foundation was laid for, until it can be shown. No client classes here, so the GameTests run it. */
    public static final class NextHouse {
        private CompanionFoundationOrder order;

        public void ready(CompanionFoundationOrder done) { order = done; }
        public void forget() { order = null; }

        /** The order whose house is to be shown now, once. A window or another dimension only puts it off. */
        public CompanionFoundationOrder take(String dimension, boolean windowOpen) {
            if (order == null || windowOpen || !order.dimension().equals(dimension)) return null;
            var next = order;
            order = null;
            return next;
        }
    }

    static String title(PlannedAction action) {
        var order = read(action.item(), action.slot(), action.location());
        if (order == null) return "Фундамент";
        return "Фундамент " + order.plan().width() + "×" + order.plan().depth() + " · " + order.plan().material().label();
    }

    public static CompanionActionResult start(ServerPlayer player, int count, String item, String slot, String location) {
        var order = read(item, slot, location);
        if (count != 1 || order == null || !order.dimension().equals(player.level().dimension().location().toString()))
            return CompanionActionResult.blocked("Площадка фундамента в этом мире уже недоступна.");
        var started = CompanionBuildPlacement.startFoundation(player, order.plan(), order.house());
        return started.refusal() == null ? CompanionActionResult.accepted("Расчищаю площадку под фундамент.")
                : CompanionActionResult.failed(started.refusal());
    }
}
