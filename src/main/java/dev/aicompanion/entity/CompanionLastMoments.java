package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/**
 * The last moments before a death, for developers: a fall off a ledge, a walk into lava or standing still under blows.
 * Fixed rings in memory, a sample every {@link #EVERY} ticks and every blow; strings are built and journalled at death only.
 * A new entity (respawn, reload, another dimension) starts with empty rings.
 */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID)
public final class CompanionLastMoments {
    static final int WINDOW = 400, EVERY = 5, SAMPLES = WINDOW / EVERY + 1, BLOWS = 32;
    /** Caps of the two strings, in characters: with the rest of the row the event stays under 16 KB. */
    static final int MAX_SAMPLE_CHARS = 12_000, MAX_BLOW_CHARS = 2_500;
    private static final int GROUND = 1, WATER = 2, LAVA = 4, WALL = 8, PATHING = 16, FOLLOW = 32, PROTECT = 64, WOOD = 128, DIRT = 256;
    private static final String LETTERS = "gwlcn";
    private static final long NONE = Long.MIN_VALUE;

    private final CompanionEntity c;
    private final long[] at = new long[SAMPLES], goals = new long[SAMPLES], path = new long[SAMPLES], wanted = new long[SAMPLES];
    private final double[] x = new double[SAMPLES], y = new double[SAMPLES], z = new double[SAMPLES];
    private final float[] fall = new float[SAMPLES], health = new float[SAMPLES];
    private final int[] flags = new int[SAMPLES];
    private final CompanionWork.Job[] job = new CompanionWork.Job[SAMPLES];
    private final CompanionWork.Phase[] phase = new CompanionWork.Phase[SAMPLES];
    private final String[] stage = new String[SAMPLES], cave = new String[SAMPLES];
    private final EntityType<?>[] foe = new EntityType<?>[SAMPLES];
    private final long[] blowAt = new long[BLOWS];
    private final float[] blowAmount = new float[BLOWS], blowDistance = new float[BLOWS];
    private final String[] blowSource = new String[BLOWS];
    private final EntityType<?>[] blowAttacker = new EntityType<?>[BLOWS];
    private int next, size, nextBlow, blows;
    private Level level;

    CompanionLastMoments(CompanionEntity c) { this.c = c; }

    /** After the armour, and before die(): the blow that kills is in the ring. */
    @SubscribeEvent
    public static void hurt(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof CompanionEntity companion && !companion.level().isClientSide && CompanionDiagnostics.enabled())
            companion.diagnostics.moments.blow(event.getSource(), event.getNewDamage());
    }

    private void blow(DamageSource source, float amount) {
        freshLevel();
        Entity attacker = source.getEntity();
        int i = nextBlow;
        blowAt[i] = c.level().getGameTime();
        blowAmount[i] = amount;
        blowSource[i] = source.getMsgId();
        blowAttacker[i] = attacker == null ? null : attacker.getType();
        blowDistance[i] = attacker == null ? -1 : c.distanceTo(attacker);
        nextBlow = (i + 1) % BLOWS;
        if (blows < BLOWS) blows++;
    }

    void tick() {
        if (c.tickCount % EVERY == 0) sample();
    }

    private void freshLevel() {
        if (c.level() != level) { level = c.level(); clear(); }
    }

    private void clear() { next = size = nextBlow = blows = 0; }

    private void sample() {
        freshLevel();
        int i = next;
        at[i] = c.level().getGameTime();
        x[i] = c.getX(); y[i] = c.getY(); z[i] = c.getZ();
        fall[i] = (float) c.getDeltaMovement().y;
        health[i] = c.getHealth();
        var navigation = c.getNavigation();
        var way = navigation.getPath();
        path[i] = way == null ? NONE : way.getTarget().asLong();
        var move = c.getMoveControl();
        wanted[i] = move.hasWanted() ? BlockPos.asLong((int) Math.floor(move.getWantedX()), (int) Math.floor(move.getWantedY()),
                (int) Math.floor(move.getWantedZ())) : NONE;
        flags[i] = (c.onGround() ? GROUND : 0) | (c.isInWater() ? WATER : 0) | (c.isInLava() ? LAVA : 0) | (c.horizontalCollision ? WALL : 0)
                | (navigation.isDone() ? 0 : PATHING) | (c.following ? FOLLOW : 0) | (c.protecting ? PROTECT : 0)
                | (c.gatheringLogs ? WOOD : 0) | (c.gatheringDirt ? DIRT : 0);
        job[i] = c.work.job;
        phase[i] = c.work.job == null ? null : c.work.phase;
        stage[i] = c.work.expedition.stageName();
        cave[i] = c.work.expedition.cavePhase();
        foe[i] = c.getTarget() == null ? null : c.getTarget().getType();
        // ponytail: a bit per goal by its place in the selector (64 places, fixed once he is built); names are read back at death.
        long running = 0, bit = 1;
        for (WrappedGoal goal : c.goalSelector().getAvailableGoals()) {
            if (goal.isRunning() && goal.getFlags().contains(Goal.Flag.MOVE)) running |= bit;
            bit <<= 1;
        }
        goals[i] = running;
        next = (i + 1) % SAMPLES;
        if (size < SAMPLES) size++;
    }

    /** One event at death, then the rings are emptied. The death itself goes on whatever happens here. */
    void died() {
        try {
            sample();
            long now = c.level().getGameTime();
            CompanionDiagnostics.event(c.diagnostics.trace(), "last_moments", "entity", c.getUUID(), "tick", now,
                    "samples", samples(now), "blows", blows(now));
            clear();
        } catch (RuntimeException error) {
            CompanionDiagnostics.failure(c.diagnostics.trace(), "last_moments", error);
        }
    }

    /**
     * Rows parted by «|», oldest first: ticks to death, x,y,z, vertical speed, health, letters (g ground, w water, l lava, c against
     * a wall, n path in progress); after «;» what he is at, only where it differs from the row before. The oldest go if over the cap.
     */
    private String samples(long now) {
        for (int count = size; ; count -= count / 4 + 1) {
            var text = new StringBuilder();
            String before = "";
            for (int n = count; n > 0; n--) {
                int i = Math.floorMod(next - n, SAMPLES);
                if (now - at[i] > WINDOW) continue;
                if (!text.isEmpty()) text.append('|');
                text.append(at[i] - now).append(' ');
                place(text, x[i]).append(',');
                place(text, y[i]).append(',');
                place(text, z[i]).append(" v").append(Math.round(fall[i] * 100) / 100.0).append(" h").append(tenth(health[i])).append(' ');
                for (int letter = 0; letter < LETTERS.length(); letter++) if ((flags[i] & 1 << letter) != 0) text.append(LETTERS.charAt(letter));
                String doing = doing(i);
                if (!doing.equals(before)) text.append(';').append(doing);
                before = doing;
            }
            if (text.length() <= MAX_SAMPLE_CHARS) return text.toString();
        }
    }

    private String doing(int i) {
        var text = new StringBuilder();
        if (job[i] != null) text.append(" job ").append(job[i]).append('/').append(phase[i]);
        if (!stage[i].isEmpty()) text.append(" stage ").append(stage[i]).append('/').append(cave[i]);
        if ((flags[i] & FOLLOW) != 0) text.append(" follow");
        if ((flags[i] & PROTECT) != 0) text.append(" protect");
        if ((flags[i] & WOOD) != 0) text.append(" wood");
        if ((flags[i] & DIRT) != 0) text.append(" dirt");
        if (foe[i] != null) text.append(" foe ").append(BuiltInRegistries.ENTITY_TYPE.getKey(foe[i]).getPath());
        long bit = 1;
        for (WrappedGoal goal : c.goalSelector().getAvailableGoals()) {
            if ((goals[i] & bit) != 0) text.append(" goal ").append(name(goal.getGoal().getClass()));
            bit <<= 1;
        }
        if (path[i] != NONE) text.append(" path ").append(BlockPos.of(path[i]).toShortString().replace(" ", ""));
        if (wanted[i] != NONE) text.append(" wanted ").append(BlockPos.of(wanted[i]).toShortString().replace(" ", ""));
        return text.toString().trim();
    }

    /** The stroll is an anonymous subclass, which has no name of its own. */
    private static String name(Class<?> goal) {
        return (goal.isAnonymousClass() ? goal.getSuperclass() : goal).getSimpleName().replace("Companion", "");
    }

    /** «ticks to death, damage taken, source, attacker's type and distance», oldest first, parted by «|». */
    private String blows(long now) {
        var text = new StringBuilder();
        for (int n = 1; n <= blows; n++) {
            int i = Math.floorMod(nextBlow - n, BLOWS);
            if (now - blowAt[i] > WINDOW) break;
            var row = new StringBuilder().append(blowAt[i] - now).append(' ').append(tenth(blowAmount[i])).append(' ').append(blowSource[i]);
            if (blowAttacker[i] != null) row.append(' ').append(BuiltInRegistries.ENTITY_TYPE.getKey(blowAttacker[i])).append(' ').append(tenth(blowDistance[i]));
            if (text.length() + row.length() >= MAX_BLOW_CHARS) break;
            text.insert(0, text.isEmpty() ? row : row.append('|'));
        }
        return text.toString();
    }

    /** To a tenth, never as «1.5E7»: far from the origin a double prints itself so. */
    private static StringBuilder place(StringBuilder text, double value) {
        long tenths = Math.round(value * 10);
        if (tenths < 0) text.append('-');
        return text.append(Math.abs(tenths) / 10).append('.').append(Math.abs(tenths) % 10);
    }

    private static double tenth(double value) { return Math.round(value * 10) / 10.0; }
}
