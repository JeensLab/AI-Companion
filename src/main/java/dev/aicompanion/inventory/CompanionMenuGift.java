package dev.aicompanion.inventory;

import dev.aicompanion.entity.CompanionAgendaDiamonds;
import dev.aicompanion.entity.CompanionBond;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionHappeningEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the owner left in or took from the companion's equipment and bag while the inventory menu was open, as one net
 * change per kind. What the companion lost is always debited in full, so taking something out and throwing it away is
 * not a free refill; only the credit is capped by what the owner lost, because loot the companion picked up meanwhile
 * is not a gift.
 */
final class CompanionMenuGift {
    private final CompanionEntity companion;
    private final ServerPlayer giver;
    private final List<Slot> slots;
    private final Map<String, ItemStack> samples = new LinkedHashMap<>();
    private Map<String, Integer> beforeCompanion, beforePlayer;

    CompanionMenuGift(CompanionEntity companion, ServerPlayer giver, List<Slot> slots) {
        this.companion = companion;
        this.giver = giver;
        this.slots = slots;
        beforeCompanion = tally(0, CompanionMenu.PLAYER_START);
        beforePlayer = tally(CompanionMenu.PLAYER_START, CompanionMenu.PLAYER_END);
    }

    private Map<String, Integer> tally(int from, int to) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (int index = from; index < to; index++) {
            ItemStack stack = slots.get(index).getItem();
            if (stack.isEmpty()) continue;
            String kind = CompanionBond.kindOf(stack);
            counts.merge(kind, stack.getCount(), Integer::sum);
            samples.putIfAbsent(kind, stack.copyWithCount(1));
        }
        return counts;
    }

    /** Reports the net gift now; the second call does nothing. */
    void close() {
        if (beforeCompanion == null) return;
        Map<String, Integer> afterCompanion = tally(0, CompanionMenu.PLAYER_START),
                afterPlayer = tally(CompanionMenu.PLAYER_START, CompanionMenu.PLAYER_END);
        List<CompanionBond.ItemChange> changes = new ArrayList<>();
        List<String> added = new ArrayList<>();
        Set<String> kinds = new LinkedHashSet<>(beforeCompanion.keySet());
        kinds.addAll(afterCompanion.keySet());
        int diamondsTaken = 0;
        for (String kind : kinds) {
            int companionDelta = afterCompanion.getOrDefault(kind, 0) - beforeCompanion.getOrDefault(kind, 0);
            int playerDelta = afterPlayer.getOrDefault(kind, 0) - beforePlayer.getOrDefault(kind, 0);
            int delta = companionDelta > 0 ? Math.min(companionDelta, Math.max(0, -playerDelta)) : companionDelta;
            if (delta == 0) continue;
            if (samples.get(kind).is(Items.DIAMOND)) diamondsTaken -= delta;
            changes.add(CompanionBond.change(samples.get(kind), delta));
            if (delta > 0 && added.size() < 3) added.add(delta + " × " + samples.get(kind).getItem().getDescription().getString());
        }
        beforeCompanion = null;
        beforePlayer = null;
        if (diamondsTaken != 0) CompanionAgendaDiamonds.takenByHand(companion, giver.getUUID(), diamondsTaken);
        CompanionHappeningEvents.gift(giver, changes, String.join(", ", added));
    }
}
