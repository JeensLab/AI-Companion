package dev.aicompanion.client;

import net.minecraft.SharedConstants;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Plan pauses of one server: a scheduler owns the sleepers of the ports it is given, so a pause belongs to its world and
 * the scheduler of one server can be driven on its own. Composition roots create it and pass it to their ports; the only
 * static entry points are the game's tick and stop hooks.
 */
public final class CompanionPlanScheduler {
    /** Said when a pause cannot be kept: the world was closed or is closing. */
    public static final String WORLD_CLOSED_MESSAGE = "Мир закрыт, поручение остановлено.";

    private record Sleeper(int wakeTick, CompletableFuture<Void> wake) { }

    /** Schedulers with pauses to wake or fail, so the game hooks can reach them without creating one for a caller. */
    private static final Set<CompanionPlanScheduler> ACTIVE = ConcurrentHashMap.newKeySet();

    private final Queue<Sleeper> sleepers = new ConcurrentLinkedQueue<>();
    private final MinecraftServer server;
    private volatile boolean stopped;

    public CompanionPlanScheduler(MinecraftServer server) { this.server = server; }

    /** The server whose ticks this scheduler counts. */
    MinecraftServer server() { return server; }

    /** Wakes the pauses due on this scheduler's server. Server thread. */
    public void wakeDue() {
        for (var iterator = sleepers.iterator(); iterator.hasNext(); ) {
            Sleeper sleeper = iterator.next();
            if (server.getTickCount() < sleeper.wakeTick()) continue;
            iterator.remove();
            sleeper.wake().complete(null);
        }
    }

    /** Fails every pause of this scheduler: a plan waiting on a closed world must not block the plan queue of the next one. */
    public void stop() {
        stopped = true;
        ACTIVE.remove(this);
        for (var iterator = sleepers.iterator(); iterator.hasNext(); ) {
            Sleeper sleeper = iterator.next();
            iterator.remove();
            sleeper.wake().completeExceptionally(new IllegalStateException(WORLD_CLOSED_MESSAGE));
        }
    }

    /** Pauses count server ticks: they stop while singleplayer is paused and follow the GameTest tick rate. */
    public CompletableFuture<Void> pause(int seconds) {
        CompletableFuture<Void> wake = new CompletableFuture<>();
        if (stopped || !server.isRunning()) {
            wake.completeExceptionally(new IllegalStateException(WORLD_CLOSED_MESSAGE));
        } else {
            sleepers.add(new Sleeper(server.getTickCount() + seconds * SharedConstants.TICKS_PER_SECOND, wake));
            ACTIVE.add(this);
        }
        return wake;
    }

    /** The game's tick hook: watches the parked links and wakes the due pauses of every server, failing those of closed worlds. */
    public static void tick(ServerTickEvent.Post event) {
        MinecraftServer current = event.getServer();

        CompanionParkLink.watchAll(current);
        if (current.getTickCount() % SharedConstants.TICKS_PER_SECOND == 0) CompanionParkLink.tickAll(current);

        retireClosedServers(current);

        for (CompanionPlanScheduler scheduler : ACTIVE) {
            if (scheduler.server == current) scheduler.wakeDue();
        }
    }

    /** Fails the pauses of schedulers whose server is gone, so closed worlds leave nothing to wake. */
    private static void retireClosedServers(MinecraftServer current) {
        for (CompanionPlanScheduler scheduler : ACTIVE) {
            if (scheduler.server == current || scheduler.server.isRunning()) continue;
            scheduler.stop();
        }
    }

    /** The game's stop hook: fails the pauses of the stopping server and stops its parked links. */
    public static void stop(MinecraftServer stopping) {
        CompanionParkLink.stop(stopping);

        for (CompanionPlanScheduler scheduler : ACTIVE) {
            if (scheduler.server == stopping) scheduler.stop();
        }
    }
}
