package dev.aicompanion.entity;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/** The last shared descent, in walking order. Returning through a junction erases the explored detour. */
public final class CompanionCaveTrail {
    public static final int MIN_POINTS = 64;
    public static final int MAX_POINTS = 4096;
    public static final int DEFAULT_POINTS = 1024;
    private static final String KEY = "CaveDescent";
    private final List<BlockPos> steps = new ArrayList<>();
    private boolean enabled = true;
    private int sampleTicks = SharedConstants.TICKS_PER_SECOND;
    private int maxPoints = DEFAULT_POINTS;

    CompanionCaveTrail() {}

    boolean enabled() { return enabled; }

    void preferences(boolean enabled, int sampleTicks, int maxPoints) {
        this.enabled = enabled;
        this.sampleTicks = Math.clamp(sampleTicks, 5, 20);
        this.maxPoints = Math.clamp(maxPoints, MIN_POINTS, MAX_POINTS);
        if (enabled) trimToLimit();
        else steps.clear();
    }

    private void trimToLimit() {
        int excess = steps.size() - maxPoints;
        if (excess > 0) steps.subList(1, 1 + excess).clear();
    }

    void sample(CompanionEntity companion, ServerLevel level) {
        if (!enabled || companion.tickCount % sampleTicks != 0 || !level.dimensionType().hasSkyLight()
                || level.dimensionType().hasCeiling() || companion.isPassenger()) return;
        var player = companion.getOwnerPlayer();
        if (player == null || !player.isAlive() || companion.distanceToSqr(player) > 16 * 16) return;
        if (!companion.onGround() && !companion.onClimbable() && !companion.isInWater()) return;

        BlockPos feet = companion.blockPosition();
        if (!steps.isEmpty() && steps.getLast().equals(feet)) return;
        if (CompanionCaveExit.surface(level, feet)) {
            steps.clear();
        } else {
            if (steps.isEmpty()) return;
            // A summon or a teleport does not connect two passages.
            if (steps.getLast().distSqr(feet) > 12 * 12) { steps.clear(); return; }
            int visited = steps.lastIndexOf(feet);
            if (visited >= 0) {
                steps.subList(visited + 1, steps.size()).clear();
                return;
            }
            // Keep the entrance and recent turns. The guide tests the actual walk across any gap.
            if (steps.size() == maxPoints) steps.remove(1);
        }
        steps.add(feet.immutable());
    }

    List<BlockPos> routeFrom(BlockPos feet) {
        if (steps.isEmpty() || steps.getLast().distSqr(feet) > 12 * 12) return List.of();
        return List.copyOf(steps);
    }

    void save(CompoundTag tag, ServerLevel level) {
        if (steps.isEmpty() && enabled && sampleTicks == SharedConstants.TICKS_PER_SECOND && maxPoints == DEFAULT_POINTS) return;
        var descent = new CompoundTag();
        descent.putBoolean("Disabled", !enabled);
        descent.putInt("SampleTicks", sampleTicks);
        descent.putInt("MaxPoints", maxPoints);
        descent.putString("Dimension", level.dimension().location().toString());
        descent.putLongArray("Steps", steps.stream().mapToLong(BlockPos::asLong).toArray());
        tag.put(KEY, descent);
    }

    void load(CompoundTag tag, ServerLevel level) {
        steps.clear();
        var descent = tag.getCompound(KEY);
        preferences(!descent.getBoolean("Disabled"),
                descent.contains("SampleTicks") ? descent.getInt("SampleTicks") : SharedConstants.TICKS_PER_SECOND,
                descent.contains("MaxPoints") ? descent.getInt("MaxPoints") : DEFAULT_POINTS);
        if (!enabled || !level.dimension().location().toString().equals(descent.getString("Dimension"))) return;
        long[] saved = descent.getLongArray("Steps");
        if (saved.length > MAX_POINTS) return;
        for (long packed : saved) steps.add(BlockPos.of(packed));
        trimToLimit();
    }
}
