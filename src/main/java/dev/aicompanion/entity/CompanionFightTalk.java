package dev.aicompanion.entity;

import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;

/**
 * His ready words in the owner's fight, with no model request: «behind you» for a monster after the owner from behind, a cheer while
 * the owner fights alone. One query around the owner, in the social tick (every two seconds), only with the owner within earshot.
 */
final class CompanionFightTalk {
    private static final double BEHIND_BLOCKS = 6, FIGHT_BLOCKS = 16, BEHIND_DEGREES = 100;
    /** A monster the owner struck within this many ticks is a fight still on. */
    private static final int FIGHT_TICKS = 100;
    private final CompanionEntity owner;

    CompanionFightTalk(CompanionEntity owner) { this.owner = owner; }

    void tick(CompanionSocial social) {
        var player = owner.getOwnerPlayer();
        double voice = CompanionHappeningEvents.voiceBlocks();
        if (player == null || player.level() != owner.level() || owner.distanceToSqr(player) > voice * voice) return;
        var monsters = owner.level().getEntitiesOfClass(Monster.class, player.getBoundingBox().inflate(FIGHT_BLOCKS), Monster::isAlive);
        if (monsters.isEmpty()) return;
        Vec3 look = player.getLookAngle();
        double cosLimit = Math.cos(Math.toRadians(BEHIND_DEGREES));
        for (var monster : monsters) {
            if (monster.getTarget() != player || player.distanceToSqr(monster) > BEHIND_BLOCKS * BEHIND_BLOCKS || !owner.hasLineOfSight(monster)) continue;
            Vec3 to = new Vec3(monster.getX() - player.getX(), 0, monster.getZ() - player.getZ());
            Vec3 face = new Vec3(look.x, 0, look.z);
            double lengths = to.length() * face.length();
            // Looking straight up or down gives no side to be behind.
            if (lengths < 1.0E-4 || to.dot(face) / lengths >= cosLimit) continue;
            if (social.shout(CompanionInstantLines.Event.BEHIND)) return;
        }
        var struck = player.getLastHurtMob();
        if (owner.getTarget() == null && struck instanceof Monster monster && monster.isAlive() && monsters.contains(monster)
                && player.tickCount - player.getLastHurtMobTimestamp() < FIGHT_TICKS) social.shout(CompanionInstantLines.Event.CHEER);
    }
}
