package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static dev.aicompanion.entity.CompanionAutonomy.Deed.HELP_CHOP;
import static dev.aicompanion.entity.CompanionAutonomy.Deed.HELP_GIVE;

/**
 * «Помогу!»: the player fells a tree, Oleg takes the tree beside it and, when the player is through, tosses him exactly the logs he
 * gathered while helping. Both steps are deeds of his own (CompanionAutonomy), so any order of the player ends them at once. The
 * trees the player is at are never his. The break of a block costs a tag test; a tree is read once, at its first broken log.
 */
public final class CompanionChopHelp {
    /** So many logs broken by the player, with no longer pause than {@link #PAUSE_TICKS} between them, start the help. */
    static final int START_LOGS = 3;
    static final int PAUSE_TICKS = 20 * 30;
    /** He stays and looks for trees this close to the player's tree: not the player's search range, the search is on the server tick. */
    static final int RANGE = 16;
    /** No further tree is taken up once he has this many. */
    static final int MAX_LOGS = 64;
    /** After an interrupted help, or one with nothing to show, none for this long. */
    static final int REST_TICKS = 20 * 60 * 5;
    private static final int REMEMBERED = 4096;

    private final CompanionEntity c;
    private boolean enabled = true;
    /** The logs of the trees the player has been at, and of buildings (no tree, broken logs of them count for nothing). */
    private final Set<BlockPos> trees = new HashSet<>(), buildings = new HashSet<>();
    private ResourceKey<Level> dimension;
    /** The lowest log of the player's last tree: the help stays round it. */
    private BlockPos foot;
    private int broken;
    private long lastBroken, restUntil;
    private boolean helping, said;
    /** The deed to take up as soon as he is free. */
    private CompanionAutonomy.Deed next;
    /** The logs he carried when the help began, by item: only what is over these goes to the player. */
    private final Map<Item, Integer> own = new LinkedHashMap<>();
    /** Logs of his own harvest taken into the bag since the help began: what is put there otherwise is not his to give away. */
    private final Map<Item, Integer> picked = new HashMap<>();
    /** The item of the hand-over under way. */
    private Item gift;

    CompanionChopHelp(CompanionEntity c) { this.c = c; }

    /** BreakEvent fires before the block is gone, so the tree is still whole when it is first read. */
    public static void onBlockBroken(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !event.getState().is(BlockTags.LOGS) || !(event.getPlayer() instanceof ServerPlayer player)
                || player instanceof FakePlayer || !(event.getLevel() instanceof ServerLevel level)) return;
        var companion = CompanionEvents.loadedCompanion(level, player.getUUID(), null);
        if (companion != null) companion.autonomy.chopHelp.playerBroke(level, event.getPos());
    }

    private void playerBroke(ServerLevel level, BlockPos pos) {
        if (!enabled) return;
        long now = level.getGameTime();
        boolean elsewhere = level.dimension() != dimension;
        if (elsewhere || now - lastBroken > PAUSE_TICKS) {
            broken = 0;
            if (elsewhere || !helping) { trees.clear(); buildings.clear(); }
            dimension = level.dimension();
        }
        if (buildings.contains(pos)) return;
        if (!trees.contains(pos)) {
            var logs = CompanionLogSearch.connected(level, pos, BlockTags.LOGS);
            if (logs.isEmpty()) return;
            if (trees.size() + buildings.size() > REMEMBERED) { trees.clear(); buildings.clear(); }
            if (CompanionBuildings.builtLogs(level, c, logs)) { buildings.addAll(logs); return; }
            trees.addAll(logs);
            foot = logs.stream().min(Comparator.comparingInt(BlockPos::getY)).orElseThrow();
        }
        lastBroken = now;
        broken++;
    }

    void setEnabled(boolean on) { enabled = on; if (!on) broken = 0; }
    boolean helping() { return helping; }
    BlockPos foot() { return foot; }
    /** A log of a tree the player is at: left to him while the help runs. */
    boolean players(BlockPos pos) { return helping && trees.contains(pos); }
    /** A stack of his harvest went into the bag. */
    void pickedUp(ItemStack stack, int count) { if (helping && stack.is(ItemTags.LOGS)) picked.merge(stack.getItem(), count, Integer::sum); }
    /** His deeds keep him at his workplace: a player who went off from it and from the tree is not trailed with the logs. */
    boolean left(ServerPlayer player) {
        if (!c.autonomy.staysAtWork()) return false;
        BlockPos at = player.blockPosition(), work = c.autonomy.workArea();
        return !at.closerThan(foot, RANGE) && (work == null || !at.closerThan(work, RANGE));
    }

    /** He picked a tree: said once a help, and only when there is one for him. */
    void treeTaken() {
        if (!helping || said) return;
        said = true;
        c.autonomy.report("Помогу!");
    }

    /** Once a second while no deed of his runs. True: the help has the turn, no other deed is taken up. */
    boolean tick(ServerLevel level) {
        if (!helping) return start(level);
        ServerPlayer player = c.getOwnerPlayer();
        if (player == null || !player.isAlive() || player.isSpectator() || c.autonomy.danger(level, player) != null) { interrupt(); return false; }
        if (next == HELP_GIVE) {
            if (gathered().isEmpty()) { end(false); return false; }
            // The logs go to the player when he is through: while he is still at it, Oleg waits beside him (a full load is given at once).
            if (level.getGameTime() - lastBroken <= PAUSE_TICKS && total() < MAX_LOGS) return true;
        }
        // In a seat he waits: a work of his own would take him out of the player's boat.
        if (c.isPassenger() || c.hasActiveWorkOrder() || c.isSelfRescuing() || !c.canWorkNow() || c.getTarget() != null || c.isSleeping() || c.campfire().active() || c.newYear.active()) return true;
        if (next == HELP_GIVE && left(player)) { end(true); return false; }
        var deed = next;
        next = null;
        c.autonomy.begin(player, deed);
        return true;
    }

    private boolean start(ServerLevel level) {
        long now = level.getGameTime();
        if (!enabled || broken < START_LOGS || now - lastBroken > PAUSE_TICKS || now < restUntil || level.dimension() != dimension) return false;
        ServerPlayer player = c.getOwnerPlayer();
        if (player == null || c.autonomy.playerStopped() || !c.isFollowing() || c.isRoaming() || !freeCell()
                || !CompanionActivityOffers.free(player, c, RANGE)) return false;
        helping = true;
        said = false;
        next = HELP_CHOP;
        own.clear();
        own.putAll(logs());
        picked.clear();
        return tick(level);
    }

    /** A part stack of logs is no room: the neighbour tree may be of another wood, and he would only hack at it. */
    private boolean freeCell() {
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).isEmpty()) return true;
        return false;
    }

    /** A step of the help ended: another tree while the player is still at his, else the logs go to him. */
    void finished(CompanionAutonomy.Deed was, CompanionActionResult result) {
        if (!helping) return;
        if (result.status() == CompanionActionResult.Status.CANCELLED) { interrupt(); return; }
        // Given: no longer in his count, or logs the player has put into his bag would be handed over in their place, again and again.
        if (was == HELP_GIVE && result.success()) picked.remove(gift);
        boolean any = !gathered().isEmpty();
        if (was == HELP_CHOP && result.success() && c.level().getGameTime() - lastBroken <= PAUSE_TICKS && total() < MAX_LOGS && freeCell()) next = HELP_CHOP;
        // A hand-over that failed is not tried again: the logs stay with him.
        else if (any && (was == HELP_CHOP || result.success())) next = HELP_GIVE;
        // Nothing to show for it: not taken up again at once.
        else end(was == HELP_CHOP || any);
    }

    /** An order, a fight, a danger or the button: the help is over, the logs stay in his bag. */
    void interrupt() { if (helping) end(true); }

    private void end(boolean rest) {
        helping = false;
        next = null;
        broken = 0;
        own.clear();
        picked.clear();
        if (rest) restUntil = c.level().getGameTime() + REST_TICKS;
    }

    /** One item a hand-over: what he gathered of two woods is given in turn, so his own logs of another wood are never given for them. */
    String giftItem() { return BuiltInRegistries.ITEM.getKey(gift = gathered().keySet().iterator().next()).toString(); }
    int giftCount() { return gathered().values().iterator().next(); }

    private int total() { return gathered().values().stream().mapToInt(Integer::intValue).sum(); }

    private Map<Item, Integer> gathered() {
        Map<Item, Integer> over = logs();
        over.replaceAll((item, count) -> Math.min(count - own.getOrDefault(item, 0), picked.getOrDefault(item, 0)));
        over.values().removeIf(count -> count <= 0);
        return over;
    }

    private Map<Item, Integer> logs() {
        Map<Item, Integer> logs = new LinkedHashMap<>();
        for (int slot = 0; slot < c.getContainerSize(); slot++) count(logs, c.getItem(slot));
        count(logs, c.getMainHandItem());
        count(logs, c.getOffhandItem());
        return logs;
    }

    private static void count(Map<Item, Integer> logs, ItemStack stack) {
        if (stack.is(ItemTags.LOGS)) logs.merge(stack.getItem(), stack.getCount(), Integer::sum);
    }
}
