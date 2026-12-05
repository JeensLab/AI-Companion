package dev.aicompanion.gametest;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * Development only. Writes the creepers around Oleg into the mine's own diagnostics: when one first comes into his sight and when its
 * fuse is lit, with where each stood and what he was doing; and every blow he takes ({@link #blows}). Looks only; nothing here reaches
 * the creeper or him.
 */
final class CompanionMineWorldCreepers {
    private static final double RADIUS = 16;
    private static final int EVERY = 5;

    private final Set<Integer> seen = new HashSet<>(), swelling = new HashSet<>();
    private float health = -1;

    void watch(ServerLevel level, CompanionEntity oleg, int tick) {
        if (tick % EVERY != 0) return;
        Set<Integer> lit = new HashSet<>();
        for (Creeper creeper : level.getEntitiesOfClass(Creeper.class, oleg.getBoundingBox().inflate(RADIUS), Creeper::isAlive)) {
            if (creeper.getSwellDir() > 0) {
                lit.add(creeper.getId());
                if (swelling.add(creeper.getId())) record("creeper_swell", oleg, creeper, tick);
            }
            if (!seen.contains(creeper.getId()) && oleg.hasLineOfSight(creeper)) {
                seen.add(creeper.getId());
                record("creeper_seen", oleg, creeper, tick);
            }
        }
        swelling.retainAll(lit);
    }

    /**
     * Each loss of health, as the journal's "companion_hurt" reads it: what struck, from where, how hard, and what he was at. A death in a
     * fight is read from these (the death alone names only the last blow).
     */
    void blows(CompanionEntity oleg) {
        float now = oleg.getHealth();
        if (health >= 0 && now < health) {
            DamageSource source = oleg.getLastDamageSource();
            Entity attacker = source == null ? null : source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
            Vec3 from = attacker != null ? attacker.position() : source == null ? null : source.getSourcePosition();
            CompanionDiagnostics.event("probe", "companion_hurt", "entity", oleg.getUUID(), "tick", oleg.level().getGameTime(),
                    "source", source == null ? "none" : source.getMsgId(), "attacker", attacker == null ? "none" : attacker.getType().getDescriptionId(),
                    "damage", health - now, "health", now, "position", oleg.blockPosition(), "sourcePosition", from == null ? "none" : BlockPos.containing(from),
                    "distance", from == null ? -1 : oleg.position().distanceTo(from), "stage", oleg.expeditionStage(), "cavePhase", oleg.expeditionCavePhase(),
                    "air", oleg.getAirSupply(), "hand", oleg.getMainHandItem().getItem().toString(),
                    "target", oleg.getTarget() == null ? "none" : oleg.getTarget().getType().getDescriptionId());
        }
        health = now;
    }

    private static void record(String event, CompanionEntity oleg, Creeper creeper, int tick) {
        CompanionDiagnostics.event("probe", event, "entity", oleg.getUUID(), "probeTick", tick, "creeper", creeper.getId(),
                "creeperPosition", creeper.blockPosition(), "distance", oleg.distanceTo(creeper), "position", oleg.blockPosition(),
                "health", oleg.getHealth(), "stage", oleg.expeditionStage(), "cavePhase", oleg.expeditionCavePhase(), "air", oleg.getAirSupply());
    }
}
