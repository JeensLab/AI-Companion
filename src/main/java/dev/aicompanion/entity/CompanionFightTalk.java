package dev.aicompanion.entity;

import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * His ready «behind you» with no model request: a monster after the owner from behind is called out once. One query around the
 * owner in the social tick (every two seconds), only with the owner alive and within earshot.
 */
final class CompanionFightTalk {
    private static final double BEHIND_BLOCKS = 6, SCAN_BLOCKS = 16, BEHIND_DEGREES = 100;
    private final CompanionEntity owner;
    /** Monsters already called out; one leaves the set when it dies or leaves the scan, so the set stays as small as the fight. */
    private final Set<UUID> called = new HashSet<>();

    CompanionFightTalk(CompanionEntity owner) { this.owner = owner; }

    void tick(CompanionSocial social) {
        var player = owner.getOwnerPlayer();
        double voice = CompanionHappeningEvents.voiceBlocks();
        if (player == null || !player.isAlive() || player.level() != owner.level() || owner.distanceToSqr(player) > voice * voice) return;
        var monsters = owner.level().getEntitiesOfClass(Monster.class, player.getBoundingBox().inflate(SCAN_BLOCKS), Monster::isAlive);
        called.removeIf(id -> monsters.stream().noneMatch(monster -> monster.getUUID().equals(id)));
        for (var monster : monsters) {
            if (called.contains(monster.getUUID()) || !behind(player, monster) || !owner.hasLineOfSight(monster)) continue;
            if (social.shout(CompanionInstantLines.Event.BEHIND)) { called.add(monster.getUUID()); social.foeSight.seen(monster); return; }
        }
    }

    /** After the player and close behind his back: a monster for «behind you», not for a word on a monster in sight (CompanionFoeSight). */
    static boolean behind(net.minecraft.world.entity.player.Player player, Monster monster) {
        if (monster.getTarget() != player || player.distanceToSqr(monster) > BEHIND_BLOCKS * BEHIND_BLOCKS) return false;
        Vec3 look = player.getLookAngle();
        Vec3 face = new Vec3(look.x, 0, look.z), to = new Vec3(monster.getX() - player.getX(), 0, monster.getZ() - player.getZ());
        double lengths = to.length() * face.length();
        // Looking straight up or down gives no side to be behind.
        return lengths >= 1.0E-4 && to.dot(face) / lengths < Math.cos(Math.toRadians(BEHIND_DEGREES));
    }
}
