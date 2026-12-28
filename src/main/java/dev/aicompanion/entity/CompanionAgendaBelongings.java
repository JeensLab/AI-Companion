package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.UUID;

/** The trip of a long goal for his things after a death: whether he goes for them, and why not (moved out of {@link CompanionAgenda}). */
final class CompanionAgendaBelongings {
    /** The things of a dead companion are searched this far round his death place, and fetched from no farther than a trip he can make. */
    private static final int RECOVER_RADIUS = 8, RECOVER_RANGE = 96, VOID_MARGIN = 4, FOE_RADIUS = 12;
    /** The health he goes for his things with after a death: the same he rests up to in a retreat. */
    private static final String FOES_AT_THE_THINGS = "рядом с вещами мобы, а оружия у меня нет";
    private static final float RECOVER_HEALTH = CompanionExpeditionRetreat.FIT;

    private CompanionAgendaBelongings() { }

    /** His walk after a death took things at this place: a goal that remembered it has nothing to look for there any more (191, 28). */
    static void fetched(net.minecraft.server.MinecraftServer server, UUID owner, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension, BlockPos place) {
        CompanionAgendaData data = CompanionAgendaData.get(server);
        for (Goal goal : new Goal[]{data.active(owner), data.deferred(owner)})
            if (goal != null && place.equals(goal.deathPlace) && dimension.equals(goal.deathDimension)) {
                goal.deathPlace = null; goal.deathDimension = null;
                data.setDirty();
            }
    }

    /**
     * A boundary of the goal's steps after a death. One try per death place, so neither a reload nor a second death can make the goal
     * wait for them: his things within reach on a safe spot go on his pickup list (he walks to them and takes them up like his own
     * harvest; nothing is made anew), anything else is said once, without the place (issue 61); the place stays in the journal. True: the pickup
     * begins and the goal waits for it.
     */
    static boolean recover(CompanionAgendaData data, Goal goal, CompanionEntity c, ServerLevel level) {
        BlockPos place = goal.deathPlace;
        if (place == null) return false;
        UUID owner = c.getOwnerId();
        // Hurt, he goes for his things only after he has mended; with nothing to mend him the try is spent, with the reason said.
        boolean hurt = c.getHealth() < RECOVER_HEALTH;
        if (hurt && (c.satiety > 0 || c.eatTicks > 0 || CompanionEating.hasFood(c))) { CompanionAgenda.waiting(data, owner, goal, c, "жду, пока поправлюсь, прежде чем идти за вещами"); return true; }
        String why = !level.dimension().equals(goal.deathDimension) ? "это другое измерение"
                : !level.isLoaded(place) ? "туда не дойти, место не загружено"
                : c.blockPosition().distSqr(place) > RECOVER_RANGE * RECOVER_RANGE ? "до них слишком далеко"
                : place.getY() < level.getMinBuildHeight() + VOID_MARGIN ? "там пустота"
                : c.mineSite().shunned(place) ? "там пещера, из которой я бежал"
                : !c.equipment.hasMeleeWeapon() && foeNear(level, place) ? FOES_AT_THE_THINGS
                : hurt ? "я ранен, а лечиться нечем" : null;
        if (FOES_AT_THE_THINGS.equals(why)) c.mineSite().shunTheEnd(place);
        goal.deathPlace = null; goal.deathDimension = null;
        data.setDirty();
        List<ItemEntity> mine = why != null ? List.of() : level.getEntitiesOfClass(ItemEntity.class, new AABB(place).inflate(RECOVER_RADIUS),
                item -> item.isAlive() && item.getPersistentData().hasUUID(CompanionBag.BELONGINGS)
                        && item.getPersistentData().getUUID(CompanionBag.BELONGINGS).equals(owner));
        // Lava is judged by what it does (CompanionLava): his things in it, or with lava running beside them, are left where they are.
        int found = mine.size();
        mine = mine.stream().filter(item -> CompanionLava.safeToFetch(level, item.blockPosition())).toList();
        if (mine.isEmpty() && found > 0) why = "они лежат в лаве или рядом течёт лава";
        CompanionDiagnostics.event(c.diagnosticTrace(), "goal_belongings", "goal", goal.playbook, "place", place.toShortString(), "found", found, "why", why == null ? "" : why);
        if (mine.isEmpty()) {
            c.autonomy().report("Мои вещи остались там, где я погиб (" + place.toShortString() + "): " + (why == null ? "я их там уже не нашёл" : why) + ".");
            return false;
        }
        c.loot.claim(mine);
        c.autonomy().report("Иду за своими вещами, что выпали на " + place.toShortString() + "." + (mine.size() < found ? " Часть осталась в лаве или рядом течёт лава, туда не полезу." : ""));
        return true;
    }

    static boolean hasFreeSlot(CompanionEntity c) {
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) return true;
        return false;
    }

    /** A living hostile with a mind of its own near the place: without a weapon he would meet it with bare hands, as in the death before. */
    private static boolean foeNear(ServerLevel level, BlockPos place) {
        return !level.getEntitiesOfClass(Monster.class, new AABB(place).inflate(FOE_RADIUS), foe -> foe.isAlive() && !foe.isNoAi()).isEmpty();
    }
}
