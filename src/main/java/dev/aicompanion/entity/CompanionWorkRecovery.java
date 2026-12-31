package dev.aicompanion.entity;

/** Saved work facts, applied once the companion, its sites and portal transfer are loaded; {@code cutNote}: where the things of the cut work are. */
record CompanionWorkRecovery(boolean active, long workId, String buildSite, boolean supportSoil, boolean rowing, String cutNote) {
    /** A live portal transfer finishes on arrival. Only the active building site can resume over an older goal. */
    boolean resumeAfterLoad(CompanionEntity c, boolean crossed) {
        boolean continuingBuild = !crossed && c.work.buildPlans.restoreOrder(buildSite);
        if (!continuingBuild && (c.temporaryPillar.isRecovering() || (active && !crossed) || supportSoil)) {
            interrupt(c);
        }
        // Reclaim his own harvest still lying on the ground, even if the order itself ended.
        if (c.following || active || c.gatheringLogs) c.loot.resumeCollection();
        return continuingBuild;
    }

    private void interrupt(CompanionEntity c) {
        c.setFollowing(!rowing);
        c.lastTaskSucceeded = false;
        String message = c.temporaryPillar.isRecovering()
                ? "Добыча была прервана выходом из мира. Сначала спущусь и уберу свою опору."
                : rowing ? "Переправа прервалась выходом из мира. Остановился."
                : "Работа прервалась выходом из мира." + cutNote;
        c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, message);
        // Pickup and navigation can replace the visible line before the player sees it.
        c.noteDeed(message, false);
        if (active && (c.errand.lostInTransit() || c.portals.leg.lostInTransit())) c.work.results.record(workId, CompanionActionResult.failed(message));
    }
}
