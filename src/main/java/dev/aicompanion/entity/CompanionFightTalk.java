package dev.aicompanion.entity;

import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * His ready «behind you» with no model request: a monster after the owner from behind is called out once, and the same kind of
 * monster not again for fifteen seconds (game 31.12: one enderman after another, a call every few seconds). One query around the
 * owner in the social tick (every two seconds), only with the owner alive and within earshot.
 */
final class CompanionFightTalk {
    private static final double BEHIND_BLOCKS = 6, SCAN_BLOCKS = 16, BEHIND_DEGREES = 100;
    private static final long SAME_KIND_TICKS = 20 * 15;
    private final CompanionEntity owner;
    /** Monsters already called out; one leaves the set when it dies or leaves the scan, so the set stays as small as the fight. */
    private final Set<UUID> called = new HashSet<>();

    /** When each kind was last called: the call does not tell one zombie from another, so to the player it is the same threat. */
    private final Map<net.minecraft.world.entity.EntityType<?>, Long> kinds = new HashMap<>();

    CompanionFightTalk(CompanionEntity owner) { this.owner = owner; }

    void tick(CompanionSocial social) {
        var player = owner.getOwnerPlayer();
        double voice = CompanionHappeningEvents.voiceBlocks();
        if (player == null || !player.isAlive() || player.level() != owner.level() || owner.distanceToSqr(player) > voice * voice) return;
        var monsters = owner.level().getEntitiesOfClass(Monster.class, player.getBoundingBox().inflate(SCAN_BLOCKS), Monster::isAlive);
        called.removeIf(id -> monsters.stream().noneMatch(monster -> monster.getUUID().equals(id)));
        long now = owner.level().getGameTime();
        for (var monster : monsters) {
            Long last = kinds.get(monster.getType());
            if (last != null && now - last < SAME_KIND_TICKS) continue;
            if (called.contains(monster.getUUID()) || !behind(player, monster) || !owner.hasLineOfSight(monster)) continue;
            if (social.shout(CompanionInstantLines.Event.BEHIND)) {
                called.add(monster.getUUID()); kinds.put(monster.getType(), now); social.foeSight.seen(monster); return;
            }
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
