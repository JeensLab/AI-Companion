package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;

/** «Отнеси ресурсы домой» on the server (ticket 62): the walk home before the chests, the gear that stays, and why not. */
final class CompanionHaulHome {
    private CompanionHaulHome() { }

    /** Walks home before the first chest; true while the order waits for that: on the way, or over with the reason said. */
    static boolean onTheWay(CompanionWork w) {
        if (w.trip.toHome()) return true;
        if (w.trip.atHome()) return false;
        String why = w.trip.takeNote();
        if (why.isEmpty()) return false; // no walk of this order's to make (a deed of his own on its leash): the chests decide
        w.finish(false, why.contains("нет пути") ? "Домой пути нет, вещи у меня." : "Вещи у меня." + why);
        return true;
    }

    /** Gear a haul home keeps beyond what no store of resources takes (tools, armour, food, bench, chest): arrows and buckets. */
    static boolean gear(ItemStack stack) { return stack.is(ItemTags.ARROWS) || stack.getItem() instanceof BucketItem; }

    /** The end of a haul with nothing left to put away. */
    static String done(int moved) {
        return moved > 0 ? "Сложил " + moved + " предметов дома." : "Домой нести нечего, при мне только своё.";
    }

    /** No chest of the home takes what is left: said why, and the things stay with him. */
    static void noRoom(CompanionWork w, ServerLevel level) {
        boolean any = false, shut = false;
        for (BlockPos pos : w.chests.blockEntitiesNear(level, w.chests.homePos, CompanionHomeTrip.HOME_RADIUS)) {
            if (CompanionContainers.chestAt(level, pos) != null) any = true;
            else if (CompanionContainers.shutChest(level, pos) != null) shut = true;
        }
        String why = w.chests.unreachable != null ? "До сундука дома не подобраться." : shut ? "Сундук дома не открыть: крышку что-то держит."
                : any ? "Сундуки дома забиты." : "Дома нет сундука.";
        w.finish(w.transferred > 0, w.transferred > 0 ? "Сложил " + w.transferred + " предметов дома. " + why + " Остальное у меня." : why + " Вещи у меня.");
    }
}
