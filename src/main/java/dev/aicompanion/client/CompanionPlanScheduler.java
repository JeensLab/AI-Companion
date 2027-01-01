package dev.aicompanion.client;

import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Server-wide plan pauses: one scheduler per server owns the sleepers of its ports, so a pause belongs to its world and the
 * scheduler of one server can be driven on its own. The static entry points are only the game's tick and stop hooks.
 */
public final class CompanionPlanScheduler {
    private static final Map<MinecraftServer, CompanionPlanScheduler> PER_SERVER = new ConcurrentHashMap<>();
    /** Server ticks in a second: a pause is counted in ticks, as the game runs them. */
    static final int TICKS_PER_SECOND = 20;

    private record Sleeper(int wakeTick, CompletableFuture<Void> wake) { }
    private final Queue<Sleeper> sleepers = new ConcurrentLinkedQueue<>();
    private final MinecraftServer server;
    private volatile boolean stopped;

    private CompanionPlanScheduler(MinecraftServer server) { this.server = server; }

    /** The scheduler of one server, created on first use. */
    public static CompanionPlanScheduler forServer(MinecraftServer server) {
        return PER_SERVER.computeIfAbsent(server, ignored -> new CompanionPlanScheduler(server));
    }

    /** Wakes the pauses due on this scheduler's server. Server thread. */
    void wakeDue() {
        for (var iterator = sleepers.iterator(); iterator.hasNext(); ) {
            Sleeper sleeper = iterator.next();
            if (server.getTickCount() < sleeper.wakeTick()) continue;
            iterator.remove();
            sleeper.wake().complete(null);
        }
    }

    /** Fails every pause of this server: a plan waiting on a closed world must not block the plan queue of the next one. */
    void stop() {
        stopped = true;
        for (var iterator = sleepers.iterator(); iterator.hasNext(); ) {
            Sleeper sleeper = iterator.next();
            iterator.remove();
            sleeper.wake().completeExceptionally(new IllegalStateException("Мир закрыт, поручение остановлено."));
        }
    }

    /** Pauses count server ticks: they stop while singleplayer is paused and follow the GameTest tick rate. */
    CompletableFuture<Void> pause(int seconds) {
        CompletableFuture<Void> wake = new CompletableFuture<>();
        if (stopped || !server.isRunning()) wake.completeExceptionally(new IllegalStateException("Мир закрыт, поручение остановлено."));
        else sleepers.add(new Sleeper(server.getTickCount() + seconds * TICKS_PER_SECOND, wake));
        return wake;
    }

    /** The game's tick hook: watches the parked links and wakes the due pauses of every server, failing those of closed worlds. */
    public static void tick(ServerTickEvent.Post event) {
        MinecraftServer current = event.getServer();
        CompanionParkLink.watchAll(current);
        if (current.getTickCount() % TICKS_PER_SECOND == 0) CompanionParkLink.tickAll(current);
        for (var entry : List.copyOf(PER_SERVER.entrySet())) {
            if (entry.getKey() == current || entry.getKey().isRunning()) continue;
            PER_SERVER.remove(entry.getKey());
            entry.getValue().stop();
        }
        forServer(current).wakeDue();
    }

    /** The game's stop hook: fails the pauses of the stopping server and stops its parked links. */
    public static void stop(MinecraftServer stopping) {
        CompanionParkLink.stop(stopping);
        CompanionPlanScheduler scheduler = PER_SERVER.remove(stopping);
        if (scheduler != null) scheduler.stop();
    }
}
