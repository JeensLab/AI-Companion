package dev.aicompanion.entity;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * What the player asks him to show: a wave, a bow, a dance, a few jumps, or to sit down on the ground. The server keeps which one and since
 * when, one synced number; the body is drawn from it (client/CompanionGestureModel). The wave is drawn over whatever he does, the others hold
 * him in place, so they are for a companion with nothing to do, and end at once for an order, a fight or a blow. Sitting is kept apart from
 * the rest: he waves from the ground too. Nothing is saved: after a reload he simply stands.
 */
public final class CompanionGestures {
    public enum Kind {
        NONE(0), WAVE(50), BOW(40), DANCE(20 * 12), JUMP(45), SIT(0);

        /** How long it is shown; he sits till something gets him up. */
        public final int ticks;
        Kind(int ticks) { this.ticks = ticks; }
    }

    /** The name of the ability (client/CompanionAbilities). */
    public static final String ACTION = "gestures";
    private static final Kind[] KINDS = Kind.values();
    private static final double SEEN_BLOCKS = 24, LEFT_BLOCKS = 10;

    private final CompanionEntity c;

    CompanionGestures(CompanionEntity c) { this.c = c; }

    /** The tick it began, whether he sits, and what he shows: {@code tick << 4 | sits << 3 | kind}. */
    private long state() { return c.getEntityData().get(CompanionEntity.DATA_GESTURE); }

    /** Client and server: what he shows now, sitting or standing; never SIT itself ({@link #sits}). */
    public Kind kind() {
        Kind kind = KINDS[(int) (state() & 7)];
        return age() < kind.ticks ? kind : Kind.NONE;
    }

    /** Client and server: asked to sit down, he sits. */
    public boolean sits() { return (state() & 8) != 0; }

    /** Client and server: for how many ticks he has been showing it. */
    public long age() { return Math.max(0, c.level().getGameTime() - (state() >> 4)); }

    /** He stays where he is for it. */
    boolean holding() { return sits() || kind() != Kind.NONE && kind() != Kind.WAVE; }

    private void show(Kind kind, boolean sits) {
        c.getEntityData().set(CompanionEntity.DATA_GESTURE, c.level().getGameTime() << 4 | (sits ? 8 : 0) | (kind == Kind.SIT ? Kind.NONE : kind).ordinal());
    }

    /** Why the ask cannot even reach him: he is dead, gone or in another world. Null when he is here. */
    public static String away(ServerPlayer player, CompanionEntity companion) {
        if (companion != null && companion.isAlive()) return companion.level() == player.level() ? null : "Я сейчас в другом мире, тебе не видно.";
        return CompanionMemorial.get(player.getServer()).whyAway(player, "Меня сейчас нет рядом. Позови, и покажу.");
    }

    /** «Помаши», «станцуй», «сядь»; NONE is «встань». Shown at once, or an honest reason why not. */
    public void ask(ServerPlayer player, Kind kind) {
        String refusal = refusal(player, kind);
        if (refusal != null) { say(refusal); return; }
        boolean down = c.sitsOnTheGround() || c.isSleeping();
        if (kind != Kind.WAVE) {
            c.sleep.giveWayToOrder();
            c.campfire().playerOrder(ACTION);
            c.breathBet().playerOrder();
            c.newYear.playerOrder(ACTION);
            c.autonomy().dropDeed(ACTION);
        }
        show(kind, kind == Kind.SIT || kind == Kind.WAVE && sits());
        switch (kind) {
            case NONE -> { if (down) say("Встал.", "Всё, на ногах.", "Встаю, встаю."); else say("Да я и так стою.", "Уже стою."); }
            case WAVE -> say("Привет-привет!", "Машу, машу!", "Эй, я тут!");
            case BOW -> say("К вашим услугам.", "Кланяюсь.", "Низкий поклон.");
            case DANCE -> say("Смотри и учись!", "Дайте круг!", "Эх, раз, ещё раз!");
            case JUMP -> say("Оп!", "Прыг-скок!", "Выше только птицы!");
            case SIT -> say("О, посижу с удовольствием.", "Сел. Хорошо-то как.", "Ноги спасибо скажут.");
        }
    }

    private String refusal(ServerPlayer player, Kind kind) {
        if (player.level() != c.level() || c.distanceToSqr(player) > SEEN_BLOCKS * SEEN_BLOCKS) return "Подойди поближе, отсюда не видно.";
        if (kind == Kind.WAVE || kind == Kind.NONE) return null;
        if (danger()) return "Не сейчас, тут драка.";
        if (c.busyForOrders() || c.deathTrip.active() || CompanionAgenda.suppressesDeeds(c) || c.lift.running()) return "Я занят делом. Скажи «стоп», и покажу.";
        if (c.isInWater() || c.isPassenger() || c.isSelfRescuing()) return "Дай на твёрдую землю встать.";
        return null;
    }

    private boolean danger() { return c.getTarget() != null || c.hurtTime > 0 || c.nearbyExplosiveThreat; }

    private void say(String... lines) { c.autonomySay(lines[c.getRandom().nextInt(lines.length)], false); }

    /** An order of the player, or something more urgent, ends what holds him in place. */
    void end() { if (holding()) show(Kind.NONE, false); }

    /** Every server tick: whatever claims him ends it; for a player gone from this world too, and for one who walks off, if he goes with the player. */
    void tick() {
        if (!holding()) return;
        ServerPlayer player = c.getOwnerPlayer();
        if (player == null || danger() || c.isInWater() || c.isPassenger() || c.isSleeping() || c.hasActiveWorkOrder() || c.isGatheringTask() || c.autonomy().running()
                || c.deathTrip.active() || (c.isFollowing() || c.isProtecting()) && c.distanceToSqr(player) > LEFT_BLOCKS * LEFT_BLOCKS) { end(); return; }
        if (kind() == Kind.DANCE && age() % 8 == 0 && c.level() instanceof ServerLevel level)
            level.sendParticles(ParticleTypes.NOTE, c.getX(), c.getY() + 2.2, c.getZ(), 1, .35, .1, .35, 1);
    }

    /** Above following and strolling, below fights, his drops and getting out of trouble, as the music by the fire. */
    static final class HoldGoal extends Goal {
        private final CompanionEntity c;
        HoldGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }
        @Override public boolean canUse() { return c.gestures.holding(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { c.getNavigation().stop(); }
        @Override public void stop() { c.gestures.end(); }
        @Override public void tick() {
            var player = c.getOwnerPlayer();
            Kind kind = c.gestures.kind();
            if (player != null) c.getLookControl().setLookAt(player, 30, 30);
            // Facing whom he shows it to; sitting, the body stays as he sat down (CompanionEntity's body control).
            if (player != null && c.gestures.age() <= 5) {
                float yaw = (float) (Mth.atan2(player.getZ() - c.getZ(), player.getX() - c.getX()) * Mth.RAD_TO_DEG) - 90F;
                c.setYRot(yaw); c.setYBodyRot(yaw);
            }
            if (kind == Kind.JUMP && c.onGround()) c.getJumpControl().jump();
        }
    }
}
