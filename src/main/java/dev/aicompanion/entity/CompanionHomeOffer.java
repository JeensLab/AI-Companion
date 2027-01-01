package dev.aicompanion.entity;

import dev.aicompanion.client.CompanionParkHold;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.List;
import java.util.UUID;

/**
 * Once a night, with the player under the open sky far from home, he offers to see them home. The client looks here every few
 * seconds after dark only; the yes goes through the queue as any offer of work does (CompanionActivityOffers.Offer).
 */
public final class CompanionHomeOffer {
    static final PlannedAction WALK = new PlannedAction("go_to_place", 0, 1, "дом", PlannedAction.LEAD);
    /**
     * Up to FAR home is in sight. Past TOO_FAR one walk does not promise to get there: its time is ten minutes, and at .19 blocks a
     * tick (CompanionTravel's own measure of walking) 1200 blocks in a straight line take five of them, the rest left for the way round.
     */
    private static final int FAR = 64, TOO_FAR = 1200;
    private static final int FIGHT_TICKS = 200, BLOCK_WORK_TICKS = 20 * 30, BED_RANGE = 8;
    private static final String ASKED = "aicompanion:home_offer_night", BLOCK_WORK = "aicompanion:last_block_work";
    private static final String[] SIDES = {"восток", "юго-восток", "юг", "юго-запад", "запад", "северо-запад", "север", "северо-восток"};

    private CompanionHomeOffer() { }

    /** By the clock: a thunderstorm darkens the sky at noon and is no night. */
    public static boolean night(Level level) {
        long time = level.getDayTime() % CompanionBond.DAY_TICKS;
        return level.dimension() == Level.OVERWORLD && time >= 12542 && time < 23460;
    }

    public static CompanionActivityOffers.Offer choose(ServerPlayer player, UUID companion) {
        ServerLevel level = player.serverLevel();
        var data = player.getPersistentData();
        if (!night(level) || data.contains(ASKED) && data.getLong(ASKED) == level.getDayTime() / CompanionBond.DAY_TICKS) return null;
        CompanionEntity owner = CompanionActivityOffers.eligibleCompanion(player, companion);
        if (owner == null || CompanionParkHold.held(List.of(WALK), CompanionParkHold.of(owner.batches().summaries()))) return null;
        if (player.isSleeping() || !underSky(level, player) || fighting(player)
                || data.contains(BLOCK_WORK) && level.getGameTime() - data.getLong(BLOCK_WORK) < BLOCK_WORK_TICKS) return null;
        BlockPos home = home(owner);
        if (home == null) return null;
        double dx = home.getX() + .5 - player.getX(), dz = home.getZ() + .5 - player.getZ(), far = Math.hypot(dx, dz);
        if (far <= FAR || far > TOO_FAR || bedAtHand(level, player)) return null;
        int step = far < 200 ? 10 : 50, blocks = (int) Math.round(far / step) * step;
        String side = SIDES[Math.floorMod((int) Math.round(Math.atan2(dz, dx) / (Math.PI / 4)), 8)];
        String line = "Уже темно. Проводить тебя домой? Идти на " + side + ", примерно " + blocks + " " + CompanionCourse.blocksWord(blocks) + ".";
        return new CompanionActivityOffers.Offer(CompanionActivityOffers.Kind.LEAD_HOME, companion, level.dimension(), home, level.getGameTime(), line);
    }

    /** The question was put to the player: nothing more of it till the next night, answered or not. */
    public static void asked(ServerPlayer player) {
        player.getPersistentData().putLong(ASKED, player.serverLevel().getDayTime() / CompanionBond.DAY_TICKS);
    }

    /**
     * Who walks on the yes. A monster that has come near since the question does not take the offer back, as it would an errand:
     * seeing the player past it is what was offered.
     */
    static CompanionEntity leader(ServerPlayer player, UUID companion) {
        CompanionEntity owner = CompanionEvents.getOwnedCompanion(player);
        return owner != null && owner.getUUID().equals(companion) && CompanionActivityOffers.enabled(player)
                && owner.level() == player.level() && player.isAlive() && !player.isSleeping()
                && owner.distanceToSqr(player) <= CompanionActivityOffers.PLAYER_RANGE * CompanionActivityOffers.PLAYER_RANGE
                && owner.canWorkNow() && !owner.hasActiveWorkOrder() && !owner.goals().outstanding()
                && !CompanionAgenda.working(player) ? owner : null;
    }

    static BlockPos home(CompanionEntity owner) {
        var target = owner.placeTarget("дом");
        // A home behind a portal is no walk to name a side and a distance for.
        return target.refusal().isEmpty() && target.across() == null ? target.pos() : null;
    }

    private static boolean underSky(ServerLevel level, ServerPlayer player) {
        BlockPos eyes = BlockPos.containing(player.getEyePosition());
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, eyes.getX(), eyes.getZ()) <= eyes.getY();
    }

    private static boolean fighting(ServerPlayer player) {
        return player.getLastHurtMob() != null && player.tickCount - player.getLastHurtMobTimestamp() < FIGHT_TICKS
                || player.getLastHurtByMob() != null && player.tickCount - player.getLastHurtByMobTimestamp() < FIGHT_TICKS;
    }

    /** With a bed in the bag or beside, the walk is not what the night asks for. */
    private static boolean bedAtHand(ServerLevel level, ServerPlayer player) {
        if (player.getInventory().contains(ItemTags.BEDS)) return true;
        BlockPos at = player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-BED_RANGE, -3, -BED_RANGE), at.offset(BED_RANGE, 3, BED_RANGE)))
            if (level.hasChunkAt(pos) && level.getBlockState(pos).is(BlockTags.BEDS)) return true;
        return false;
    }

    public static void onBlockBroken(BlockEvent.BreakEvent event) {
        if (!event.isCanceled() && event.getPlayer() instanceof ServerPlayer player) worked(player);
    }

    public static void onBlockPlaced(BlockEvent.EntityPlaceEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof ServerPlayer player) worked(player);
    }

    private static void worked(ServerPlayer player) {
        player.getPersistentData().putLong(BLOCK_WORK, player.serverLevel().getGameTime());
    }
}
