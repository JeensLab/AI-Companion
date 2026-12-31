package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * What he crafted by an order for the player («сделай мне факелы») and has not handed over yet. It is counted at the ordered craft itself, so his
 * own things of the kind that were burnt, broken or eaten on the way to the materials, or made for himself meanwhile, do not change it.
 * Not saved: after a reload, and for a smelted thing, the hand-over is of what the bag gained (CompanionPlanRunner).
 */
final class CompanionForPlayer {
    /** {@code others}: of the same thing his own; what he picked up for the order on the way is neither. */
    private record Made(int count, int others) { }

    private final CompanionEntity c;
    private final Map<String, Made> made = new HashMap<>();
    /** One piece of each thing as his last craft of it came out, with its components: forgotten once it is handed over ({@link #another}). */
    private final Map<String, ItemStack> samples = new HashMap<>();
    /** The craft ordered for the player now, and the work before it: a craft made here has that id still, one with a walk the next. */
    private String ordered;
    private long workBefore;
    private boolean making;
    /** Of a thing ordered: how many of his own there were when the order came, with those made for himself and used up since. */
    private final Map<String, Integer> own = new HashMap<>();

    CompanionForPlayer(CompanionEntity c) { this.c = c; }

    /** A craft is about to start: for the player, or null for himself. {@code anew}: not one more step of the order under way. */
    void order(String itemId, boolean anew) {
        ordered = itemId;
        workBefore = c.work.taskId;
        if (!anew || itemId == null) return;
        made.remove(itemId);
        own.put(itemId, c.carriedCount(itemId));
    }

    /** The craft under way is of this thing and for the player. */
    boolean ordered(String itemId) { return itemId.equals(ordered); }

    /** A craft done without a walk is over at once: the torches he makes next for his own way are his. */
    void orderOver() { ordered = null; }

    /** {@code craft} is the one that was ordered: the axe he makes for himself to fell the tree for it is not. */
    CompanionActionResult making(Supplier<CompanionActionResult> craft) {
        making = true;
        try { return craft.get(); } finally { making = false; }
    }

    void crafted(String itemId, List<ItemStack> before, List<ItemStack> after) {
        ItemStack grown = grown(before, after, itemId);
        samples.put(itemId, grown);
        if (grown.isEmpty()) return;
        if (!making || !itemId.equals(ordered) || c.work.taskId != workBefore + (c.hasActiveWorkOrder() ? 1 : 0)) { his(itemId, grown.getCount()); return; }
        int count = grown.getCount() + (made.containsKey(itemId) ? made.get(itemId).count() : 0), others = c.carriedCount(itemId) - count;
        made.put(itemId, new Made(count, Math.min(others, own.getOrDefault(itemId, others))));
    }

    /** He used one up himself (ate it, set it for light, broke it): it was one of his own while he has any. */
    void used(ItemStack stack) { his(id(stack), -1); }

    private void his(String itemId, int more) {
        own.computeIfPresent(itemId, (item, count) -> Math.max(0, count + more));
        made.computeIfPresent(itemId, (item, mine) -> new Made(mine.count(), Math.max(0, mine.others() + more)));
    }

    /** How many of those made for the player he still has, 0 or less when they are gone; {@code unknown} when none was crafted for them. */
    int left(String itemId, int unknown) {
        Made mine = made.get(itemId);
        return mine == null ? unknown : Math.min(mine.count(), c.carriedCount(itemId) - mine.others());
    }

    /** Of {@code count} the player named: also what he picked up instead of making it (an empty bucket near by, the sticks of the tree he felled). */
    int ofNamed(String itemId, int count) {
        Made mine = made.get(itemId);
        return mine == null ? count : Math.min(count, c.carriedCount(itemId) - mine.others());
    }

    /** How many of the thing are not his to eat, to set for light or to call his: made for the player lately and not given yet. */
    int kept(String itemId) { return lately(itemId) ? Math.max(0, left(itemId, 0)) : 0; }

    private boolean lately(String itemId) {
        return made.containsKey(itemId) && c.level().getGameTime() - c.madeAt.getOrDefault(itemId, 0L) <= CompanionEntity.REPEAT_WINDOW;
    }

    /** Food of the player's: what he is bringing them, or has made for them and nothing over it. */
    boolean playersFood(ItemStack stack) {
        return c.work.handOver.reserved(stack) >= stack.getCount() || made.containsKey(id(stack)) && kept(id(stack)) >= c.carriedCount(id(stack));
    }

    /** Of those, the ones made lately and still unused: the same order said again hands them over and makes no more. */
    int owed(String itemId) {
        if (!lately(itemId)) return 0;
        int whole = 0;
        for (ItemStack stack : c.work.items.carriedItems()) if (is(stack, itemId) && !stack.isDamaged() && !another(stack)) whole += stack.getCount();
        return Math.max(0, Math.min(whole, left(itemId, 0)));
    }

    /** Given away: the next «сделай» is a real one, and his own thing of the kind is not the one just made. */
    void given(String itemId) {
        made.remove(itemId);
        own.remove(itemId);
        samples.remove(itemId);
        c.madeAt.remove(itemId);
    }

    /**
     * Not the thing as he crafted it last (or, not crafted, as it comes new), but one of the same kind with something of its own: a name, an
     * enchantment, things inside. Wear does not count. Such a one is never the thing just made for the player.
     */
    boolean another(ItemStack stack) {
        ItemStack like = samples.getOrDefault(id(stack), ItemStack.EMPTY).copy();
        if (like.isEmpty()) like = new ItemStack(stack.getItem());
        if (like.isDamageableItem()) like.setDamageValue(stack.getDamageValue());
        return !ItemStack.isSameItemSameComponents(like, stack);
    }

    /** What the craft added to the bag; empty when nothing of the thing is there. */
    private static ItemStack grown(List<ItemStack> before, List<ItemStack> after, String itemId) {
        for (ItemStack stack : after) {
            int count = is(stack, itemId) ? alike(after, stack) - alike(before, stack) : 0;
            if (count > 0) return stack.copyWithCount(count);
        }
        return ItemStack.EMPTY;
    }

    private static int alike(List<ItemStack> bag, ItemStack stack) {
        return bag.stream().filter(other -> ItemStack.isSameItemSameComponents(other, stack)).mapToInt(ItemStack::getCount).sum();
    }

    private static boolean is(ItemStack stack, String itemId) { return !stack.isEmpty() && id(stack).equals(itemId); }
    private static String id(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }
}
