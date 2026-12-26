package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** «Отнеси ресурсы домой» on the server (ticket 62): the walk home before the chests, the gear that stays, and why not. */
final class CompanionHaulHome {
    private CompanionHaulHome() { }

    /** An unknown chest is the home's this near its point; farther off it may be a neighbour's. */
    private static final int ANY_CHEST = 8;

    /** A chest of the home: near its point any one, up to the home's radius one that he or the player set down. */
    static boolean ofTheHome(CompanionWork w, BlockPos pos) {
        double far = pos.distSqr(w.chests.homePos);
        if (far <= ANY_CHEST * ANY_CHEST) return true;
        if (far > CompanionHomeTrip.HOME_RADIUS * CompanionHomeTrip.HOME_RADIUS || !(w.owner.level() instanceof ServerLevel level)) return false;
        return w.owner.placedByMe(pos) || w.owner.getOwnerId() != null
                && CompanionPlayerBuilds.get(level.getServer()).chests(w.owner.getOwnerId(), level).contains(pos);
    }

    /** A haul of the loot at large; a thing named is stored as said. */
    static boolean haul(CompanionWork w) { return w.chests.homeOnly && CompanionWork.SURPLUS.equals(w.requestedItem); }

    /**
     * Raises {@code keeps} (by bag slot) by what the long goal under way counts and by what was made for the player and not given yet.
     * Returns the goal's part of the report, empty when it held nothing back.
     */
    static String keepMore(CompanionEntity c, int[] keeps) {
        String note = keepForGoal(c, keeps);
        keepForPlayer(c, keeps);
        return note;
    }

    /** The goals' part alone, for any store of what is left over (ticket 281): of the goal under way and of the one put aside. */
    static String keepForGoal(CompanionEntity c, int[] keeps) {
        if (c.getServer() == null || c.getOwnerId() == null) return "";
        var data = CompanionAgendaData.get(c.getServer());
        String active = c.work.chests.wants.hold(c, keeps, data.active(c.getOwnerId())), aside = c.work.chests.wantsAside.hold(c, keeps, data.deferred(c.getOwnerId()));
        return active.isEmpty() && aside.isEmpty() ? "" : " Нужное для цели " + active + (active.isEmpty() || aside.isEmpty() ? "" : " и ") + aside + " оставил себе.";
    }

    /** What a goal counts, taken anew once a second: a store asks every tick, and the facts look over the bag, the mine and the column above him. */
    static final class GoalWants {
        private CompanionAgendaData.Goal of;
        private long at;
        private String title;
        private boolean expedition;
        private final Map<Item, Integer> items = new HashMap<>();

        /** Raises {@code keeps} for the goal; its title in quotes when that held back more than stayed anyway, else empty. */
        private String hold(CompanionEntity c, int[] keeps, CompanionAgendaData.Goal goal) {
            if (goal == null || !goal.state.outstanding()) return "";
            long now = c.level().getGameTime();
            if (of != goal || now < at || now >= at + 20) count(c, goal, now);
            boolean held = false;
            for (var want : items.entrySet()) held |= raise(c, keeps, stack -> stack.is(want.getKey()), want.getValue());
            // No milestone counts a bed, yet the nights of a long road are slept in it.
            held |= raise(c, keeps, stack -> stack.is(ItemTags.BEDS), 1);
            // Nor the plugs of a mine: any stone of theirs does, short of them the expedition digs for more.
            if (expedition) held |= raise(c, keeps, CompanionSeal::seals, CompanionMilestones.SEALS_MIN);
            return held ? "«" + title + "»" : "";
        }

        private void count(CompanionEntity c, CompanionAgendaData.Goal goal, long now) {
            of = goal; at = now; expedition = false; items.clear();
            CompanionFacts facts = CompanionFacts.of(c);
            var book = goal.book();
            title = book.title();
            for (var milestone : book.milestones()) {
                milestone.counts(facts, goal.fallback, items);
                expedition |= milestone.kind() == CompanionMilestones.Kind.EXPEDITION;
            }
        }
    }

    private static void keepForPlayer(CompanionEntity c, int[] keeps) {
        Set<Item> seen = new HashSet<>();
        for (int slot = 0; slot < keeps.length; slot++) {
            ItemStack stack = c.getItem(slot);
            if (stack.isEmpty() || !seen.add(stack.getItem())) continue;
            Item item = stack.getItem();
            // However long ago it was made: the walk home may outlast the memory that keeps it from being eaten.
            int made = c.forPlayer.left(BuiltInRegistries.ITEM.getKey(item).toString(), 0);
            // On top of what stays anyway: the player's torches are not his own stock of them.
            for (int i = slot; i < keeps.length && made > 0; i++) if (c.getItem(i).is(item)) {
                int more = Math.min(made, c.getItem(i).getCount() - keeps[i]);
                keeps[i] += more; made -= more;
            }
        }
    }

    /** At least {@code least} of the matching things stay; true when that held back more than stayed anyway. */
    private static boolean raise(CompanionEntity c, int[] keeps, Predicate<ItemStack> matching, int least) {
        boolean raised = false;
        for (int slot = 0; slot < keeps.length; slot++) if (matching.test(c.getItem(slot))) least -= keeps[slot];
        for (int slot = 0; slot < keeps.length && least > 0; slot++) {
            ItemStack stack = c.getItem(slot);
            if (!matching.test(stack)) continue;
            int more = Math.min(least, stack.getCount() - keeps[slot]);
            if (more > 0) { keeps[slot] += more; least -= more; raised = true; }
        }
        return raised;
    }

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
    static boolean gear(ItemStack stack) {
        return stack.is(ItemTags.ARROWS) || stack.getItem() instanceof BucketItem || stack.is(Items.MILK_BUCKET) || stack.is(Items.POWDER_SNOW_BUCKET);
    }

    /** The end of a haul with nothing left to put away. */
    static String done(CompanionWork w) {
        String said = w.transferred > 0 ? "Сложил " + w.transferred + " предметов дома." : "Домой нести нечего, при мне только своё.";
        return said + goalNote(w);
    }

    private static String goalNote(CompanionWork w) { return haul(w) ? keepMore(w.owner, new int[w.owner.getContainerSize()]) : ""; }

    /** No chest of the home takes what is left: said why, and the things stay with him. */
    static void noRoom(CompanionWork w, ServerLevel level) {
        boolean any = false, shut = false;
        for (BlockPos pos : w.chests.blockEntitiesNear(level, w.chests.homePos, CompanionHomeTrip.HOME_RADIUS)) {
            if (!ofTheHome(w, pos)) continue;
            if (CompanionContainers.chestAt(level, pos) != null) any = true;
            else if (CompanionContainers.shutChest(level, pos) != null) shut = true;
        }
        String why = w.chests.unreachable != null ? "До сундука дома не подобраться." : shut ? "Сундук дома не открыть: крышку что-то держит."
                : any ? "Сундуки дома забиты." : "В " + CompanionHomeTrip.HOME_RADIUS + " блоках от дома нет нашего сундука.";
        w.finish(w.transferred > 0, w.transferred > 0 ? "Сложил " + w.transferred + " предметов дома. " + why + " Остальное у меня." + goalNote(w) : why + " Вещи у меня.");
    }
}
