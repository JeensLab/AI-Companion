package dev.aicompanion.entity;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

final class CompanionBoatMarker {
    static final String PREFIX = "marker:";

    private CompanionBoatMarker() { }

    record Destination(Vec3 point, String name, CompanionActionResult refusal) { }

    static boolean valid(String aim) {
        return aim != null && aim.startsWith(PREFIX) && CompanionMarkerNames.valid(aim.substring(PREFIX.length()));
    }

    static Destination resolve(CompanionEntity owner, ServerPlayer player, String aim) {
        String said = aim.substring(PREFIX.length());
        if (!owner.markersEnabled()) return refused("Метки на карте выключены.");
        var markers = CompanionMarkers.get(player.serverLevel().getServer());
        var matches = markers.matching(player.getUUID(), said);
        if (matches.isEmpty()) return refused(CompanionMarkers.unknown(said, markers.all(player.getUUID())));
        if (matches.size() > 1) return refused(CompanionMarkers.questionFor(matches));
        var marker = matches.getFirst();
        if (marker.dimension() != player.level().dimension()) return refused("Метка «" + marker.name()
                + "» в другом измерении: " + CompanionWorldNames.worldName(marker.dimension()) + ".");
        return new Destination(Vec3.atCenterOf(marker.pos()), marker.name(), null);
    }

    private static Destination refused(String message) {
        return new Destination(null, "", CompanionActionResult.blocked(message));
    }
}
