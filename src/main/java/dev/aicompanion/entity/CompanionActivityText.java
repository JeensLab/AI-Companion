package dev.aicompanion.entity;

/**
 * What the model and the task board are told of him: his activity in words, and the line of the work he is on. Split from the
 * entity itself so both stay within the size budget.
 */
final class CompanionActivityText {
    private CompanionActivityText() { }

    static String getActivityForAi(CompanionEntity c) {
        if (c.isSleeping()) return "спит";
        if (c.level().isClientSide) return c.getEntityData().get(CompanionEntity.DATA_ACTIVITY);
        return (c.recovery.active() ? "пытается выбраться" : c.lift.running() ? CompanionLift.DOING : c.temporaryPillar.isRecovering() ? "спускается с опоры" : c.getNavigation() instanceof CompanionNavigation nav && nav.digging() ? "пробивает проход"
                : c.work.isActive() ? c.work.currentDescription() : c.gatheringLogs ? "собирает дерево" : c.gatheringDirt ? "собирает " + c.gathering.ground.accusative()
                : c.endCrystals.doing() != null ? c.endCrystals.doing() : c.combat.post.active() ? CompanionPost.ON_POST : c.protecting ? "режим охраны" : c.following ? "режим следования" : c.roaming ? "гуляет" : "ожидает")
                + "; позиция=" + c.blockPosition().toShortString() + "; за последнюю секунду=" + (c.activityMoved ? "перемещался" : "стоял")
                + "; маршрут=" + (c.getNavigation().isDone() ? "сейчас не выполняется" : "выполняется")
                + "; добыча=" + (c.isMiningAnimation() ? "есть анимация" : "нет анимации")
                + "; здоровье=" + Math.round(c.getHealth()) + "/" + Math.round(c.getMaxHealth())
                + (c.campfire.active() ? "; музыка=" + c.campfire.forAi() : "")
                + (c.inventoryViewers > 0 ? "; открыт инвентарь, действия приостановлены" : "")
                + c.endCrystals.forAi()
                + "; самостоятельность=" + (!c.autonomy.enabled() ? "выкл." : c.autonomy.running() ? "вкл., сейчас своё дело без просьбы: " + c.autonomy.deedName()
                        : c.autonomy.held() ? "вкл., на паузе по приказу игрока" : "вкл., работает на месте")
                + (c.goals.state() == null ? "" : "; сохранённая цель=" + c.goals.status())
                + "; комментарий стадии=" + c.getLastTaskResult();
    }

    static String taskActivity(CompanionEntity c) {
        if (c.getTarget() != null && c.getTarget().isAlive()) return "Сражается с «" + c.getTarget().getName().getString() + "»";
        if (c.recovery.active() || c.temporaryPillar.isRecovering()) return "Выбирается в безопасное место";
        if (c.work.isActive()) return c.work.taskDescription();
        return c.gatheringLogs ? "Собирает дерево · осталось " + c.logsRemaining
                : c.gatheringDirt ? "Собирает " + c.gathering.ground.accusative() + " · осталось " + c.logsRemaining
                : c.combat.post.active() ? "Сторожит метку" : c.protecting ? "Охраняет тебя" : c.roaming ? "Осматривается" : c.following ? "Следует за тобой" : "Ожидает";
    }
}
