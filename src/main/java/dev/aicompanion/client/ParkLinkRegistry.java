package dev.aicompanion.client;

import net.minecraft.server.MinecraftServer;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/** Links bound to one server; the world's tick and stop drive only its own links, never another world's or test's. */
final class ParkLinkRegistry {
    private static final Map<MinecraftServer, ParkLinkRegistry> REGISTRIES = new WeakHashMap<>();
    private final Set<CompanionParkLink> links = ConcurrentHashMap.newKeySet();

    private ParkLinkRegistry() { }

    static ParkLinkRegistry of(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        synchronized (REGISTRIES) {
            return REGISTRIES.computeIfAbsent(server, key -> new ParkLinkRegistry());
        }
    }

    static void watch(MinecraftServer server) { of(server).watchLinks(server); }

    static void tick(MinecraftServer server) { of(server).tickLinks(server); }

    /** The world closes: reset every link of this server and forget the registry. */
    static void stop(MinecraftServer server) {
        ParkLinkRegistry registry;
        synchronized (REGISTRIES) { registry = REGISTRIES.remove(server); }
        if (registry != null) registry.stopLinks(server);
    }

    void register(CompanionParkLink link) { links.add(link); }

    void unregister(CompanionParkLink link) { links.remove(link); }

    private void watchLinks(MinecraftServer current) {
        for (CompanionParkLink link : links) link.watch(current);
    }

    private void tickLinks(MinecraftServer current) {
        for (CompanionParkLink link : links) link.tickQueue(current);
    }

    private void stopLinks(MinecraftServer stopping) {
        for (CompanionParkLink link : links) link.resetAfterStop(stopping);
        links.clear();
    }
}
