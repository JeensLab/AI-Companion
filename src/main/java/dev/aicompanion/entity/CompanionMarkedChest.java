package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;

import java.util.Comparator;

/** A deposit by a named marker keeps the original destination for the whole trip. */
final class CompanionMarkedChest {
    private CompanionMarkers.Marker target;

    boolean active() { return target != null; }
    String name() { return target.name(); }
    BlockPos pos() { return target.pos(); }
    void reset() { target = null; }

    /** An explicitly named marker never falls back to the house, even when the name is «дом». */
    CompanionActionResult select(CompanionWork w, ServerLevel level, String name) {
        if (!w.owner.markersEnabled()) return CompanionActionResult.failed("Метки на карте выключены.");
        String refusal = CompanionMarkerNames.refusal(name);
        if (!refusal.isEmpty()) return CompanionActionResult.failed(refusal);
        var markers = CompanionMarkers.get(level.getServer());
        var owner = w.owner.getOwnerId();
        // Here the entire name was supplied: «склад» alone must not stand for a missing «северный склад».
        var found = markers.matching(owner, name).stream().filter(m -> CompanionMarkerNames.matches(name, m.name())).toList();
        if (found.isEmpty()) return CompanionActionResult.failed(CompanionMarkers.unknown(name, markers.all(owner)));
        if (found.size() > 1) return CompanionActionResult.failed(CompanionMarkers.questionFor(found));
        var marker = found.getFirst();
        if (!marker.dimension().equals(level.dimension())) return CompanionActionResult.failed("Метка «" + marker.name() + "» в другом измерении.");
        target = marker;
        return null;
    }

    boolean ready(CompanionWork w, ServerLevel level) {
        if (!w.owner.markersEnabled() || !target.dimension().equals(level.dimension())
                || !target.equals(CompanionMarkers.get(level.getServer()).byId(w.owner.getOwnerId(), target.id()))) {
            w.finish(false, "Метка изменилась или недоступна. Оставшиеся вещи у меня.");
            return false;
        }
        if (w.target != null) return true;
        w.owner.workStatus("Иду к метке «" + target.name() + "».");
        var step = w.owner.travel().toward(target.pos(), CompanionAskedPoint.SAME_PLACE);
        if (step == CompanionTravel.Step.WALKING) return false;
        w.owner.travel().reset();
        if (step == CompanionTravel.Step.NEAR) return true;
        w.finish(false, "До метки «" + target.name() + "» не смог дойти.");
        return false;
    }

    BlockPos find(CompanionWork w, ServerLevel level) {
        // A named destination takes precedence over the remembered chest, the last placement and item groups.
        BlockPos point = target.pos();
        return CompanionContainers.blockEntitiesNear(level, point, (int) CompanionAskedPoint.SAME_PLACE).stream()
                .filter(pos -> !w.triedChests.contains(pos) && (!w.owner.ownPlacesOnly() || w.owner.placedByMe(pos) && w.owner.leashAllows(pos)))
                .filter(pos -> {
                    Container chest = CompanionContainers.chestAt(level, pos);
                    return chest != null && w.chests.takesSomething(chest);
                }).min(Comparator.comparingDouble(point::distSqr)).orElse(null);
    }
}
