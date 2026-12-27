package dev.aicompanion.entity;

/**
 * The line about a player left behind on a walk. Each one is a request to the model, which costs the player money (game 26.12: 22
 * of them in two minutes): the model speaks once, then not before {@link #PAUSE} is over; meanwhile the status line says it.
 */
final class CompanionLagLine {
    private static final int PAUSE = 20 * 60 * 5;
    private long said = -PAUSE;

    void say(CompanionCourse course, long now, String fact, String status) {
        if (now >= said && now - said < PAUSE) { course.w.owner.workStatus(status); return; }
        said = now;
        course.say(fact, status);
    }
}
