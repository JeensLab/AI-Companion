package dev.aicompanion.client;

import java.util.List;

/** The per-world state dropped when the player leaves the world, so no level or companion stays in memory. */
public final class ClientSessionCleanup {
    private final List<Runnable> steps;

    public ClientSessionCleanup(List<Runnable> steps) {
        this.steps = List.copyOf(steps);
    }

    /** Runs every cleanup in the order it was registered. */
    public void run() {
        steps.forEach(Runnable::run);
    }

    public int size() {
        return steps.size();
    }

    /** The logout cleanup: the model session, memory, ambient and campfire state, the game view and the panels. */
    public static ClientSessionCleanup defaults() {
        return new ClientSessionCleanup(List.of(
                OpenRouterClient::resetSession,
                CompanionMemoryFlow::unbind,
                CompanionAmbientClient::forgetWorld,
                CompanionCampfireAudio::forget,
                GameContext::forgetWorld,
                CompanionMoodPanel::forgetWorld,
                CompanionCamera::forgetWorld,
                CompanionGhostPlacement::forgetWorld));
    }
}
