package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * «Выброси порох», «выкинь землю и перья», «выброси лишнее» (#271): the thing lands on the ground away from the player and him,
 * marked so that he does not take it back by himself; the player may. It happens at once, beside whatever he is at.
 * What the player gave him or had him bring, gear he needs and food under his reserve go only after a yes: nothing of the
 * order is thrown until then (CompanionDangerAnswer asks it again with {@link #CONFIRMED}).
 */
public final class CompanionThrowOut {
    public static final String ACTION = "drop_items";
    /** The kind for what the full-bag rule lets go of (CompanionFreeCell). */
    public static final String SPARE = "spare";
    /** The slot of the step the player has said yes to; the model's plan cannot carry it (CompanionPlanCodec). */
    public static final String CONFIRMED = "confirm";
    /** How the question ends: the plan port's mark of a step that waits for a yes. */
    public static final String ASK = "Точно выбросить?";

    /** What the last question was about, by companion: the yes is for these things, not for what took their place since. Server thread. */
    private static final Map<CompanionEntity, List<ItemStack>> ASKED = new java.util.WeakHashMap<>();

    private CompanionThrowOut() { }

    /** A kind of tool or armour. */
    public static boolean gear(String kind) { return CompanionGrinding.KINDS.contains(kind); }

    /** A piece of one stack: a bag slot, or a hand. */
    private record Piece(ItemStack stack, int slot, EquipmentSlot hand, int count) { }

    /**
     * {@code items}: specs by commas — an item id, a kind of {@link CompanionGiftKind} or {@link #SPARE}, each with «*N» for N of it,
     * and «-id» for what the spare ones leave out. {@code count} is the number for a spec without one; 0 is all of it.
     */
    static CompanionActionResult order(CompanionEntity c, String items, int count, boolean confirmed) {
        if (!(c.level() instanceof ServerLevel level)) return CompanionActionResult.failed("Сейчас не могу ничего выбросить.");
        Set<String> except = new HashSet<>();
        for (String spec : items.split(",")) if (spec.startsWith("-")) except.add(spec.substring(1));
        // The full-bag rule throws nothing while a house goes up: the spare kinds are its material (CompanionFreeCell.canFree).
        boolean building = c.hasActiveWorkOrder() && c.work.job == CompanionWork.Job.HOUSE;
        Map<ItemStack, Piece> pieces = new LinkedHashMap<>(); // ItemStack compares by identity
        List<String> missing = new ArrayList<>();
        Set<ItemStack> spare = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (String spec : items.split(",")) {
            if (spec.startsWith("-")) continue;
            int star = spec.indexOf('*');
            String kind = star < 0 ? spec : spec.substring(0, star);
            int wanted = star < 0 ? count : Integer.parseInt(spec.substring(star + 1));
            List<Piece> found = new ArrayList<>();
            if (SPARE.equals(kind) && building) {
                missing.add("Лишнее пока не трогаю: это материал для стройки.");
            } else if (SPARE.equals(kind)) {
                for (int slot : c.freeCell.spareNow(level)) {
                    ItemStack stack = c.getItem(slot);
                    if (except.stream().anyMatch(left -> CompanionGiftKind.matches(c, stack, left))) continue;
                    found.add(new Piece(stack, slot, null, stack.getCount()));
                    spare.add(stack);
                }
                if (found.isEmpty()) missing.add("Лишнего у меня нет.");
            } else {
                for (int slot = 0; slot < c.getContainerSize(); slot++) {
                    ItemStack stack = c.getItem(slot);
                    if (CompanionGiftKind.matches(c, stack, kind)) found.add(new Piece(stack, slot, null, stack.getCount()));
                }
                for (EquipmentSlot hand : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
                    ItemStack stack = c.getItemBySlot(hand);
                    if (CompanionGiftKind.matches(c, stack, kind)) found.add(new Piece(stack, -1, hand, stack.getCount()));
                }
                // The tool he does not need goes first, then the worse material, then the more worn; the bag before the hands (the sort is stable).
                found.sort(java.util.Comparator.<Piece>comparingInt(piece -> c.freeCell.spareTool(piece.stack()) ? 0 : 1)
                        .thenComparingDouble(piece -> CompanionBelongings.worth(piece.stack().copyWithCount(1)))
                        .thenComparingInt(piece -> -piece.stack().getDamageValue()));
                if (found.isEmpty()) missing.add(worn(c, kind));
            }
            int left = wanted > 0 ? wanted : Integer.MAX_VALUE;
            for (Piece piece : found) {
                if (left <= 0) break;
                if (pieces.containsKey(piece.stack())) continue;
                int part = Math.min(left, piece.count());
                pieces.put(piece.stack(), new Piece(piece.stack(), piece.slot(), piece.hand(), part));
                left -= part;
            }
        }
        if (pieces.isEmpty()) return CompanionActionResult.failed(String.join(" ", missing));
        Map<ItemStack, String> reasons = reasons(c, pieces.values(), spare);
        List<ItemStack> about = new ArrayList<>();
        for (ItemStack stack : reasons.keySet()) about.add(stack.copyWithCount(pieces.get(stack).count()));
        List<ItemStack> asked = ASKED.remove(c);
        if (!about.isEmpty() && !(confirmed && asked != null && about.stream().allMatch(now -> asked.stream().anyMatch(then -> same(then, now))))) {
            ASKED.put(c, about);
            return CompanionActionResult.blocked(String.join("; ", new java.util.LinkedHashSet<>(reasons.values())) + ". " + ASK);
        }
        var player = c.getOwnerPlayer();
        Vec3 away = player == null || player.level() != level ? c.getLookAngle() : c.position().subtract(player.position());
        away = new Vec3(away.x, 0, away.z);
        away = away.lengthSqr() < .01 ? new Vec3(1, 0, 0) : away.normalize();
        Map<String, Integer> thrown = new LinkedHashMap<>();
        boolean cellFreed = false;
        for (Piece piece : pieces.values()) {
            ItemStack gone = piece.stack().copyWithCount(piece.count());
            ItemEntity drop = new ItemEntity(level, c.getX(), c.getEyeY() - .3, c.getZ(), gone.copy(), away.x * .3, .2, away.z * .3);
            drop.setThrower(c);
            drop.setPickUpDelay(40);
            drop.getPersistentData().putBoolean(CompanionBag.JUNK, true);
            drop.getPersistentData().putBoolean(CompanionBag.SPARED, true); // «подбери порох» takes it back
            if (!level.addFreshEntity(drop)) continue; // refused: it stays his
            piece.stack().shrink(piece.count());
            if (piece.stack().isEmpty()) {
                cellFreed |= piece.hand() == null;
                if (piece.hand() == null) c.setItem(piece.slot(), ItemStack.EMPTY);
                else c.setItemSlot(piece.hand(), ItemStack.EMPTY);
            }
            dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "item_thrown_out", "entity", c.getUUID(),
                    "item", id(gone), "count", gone.getCount(), "confirmed", confirmed);
            thrown.merge(gone.getHoverName().getString(), gone.getCount(), Integer::sum);
        }
        if (thrown.isEmpty()) return CompanionActionResult.failed("Не смог выбросить, всё осталось у меня.");
        c.setChanged();
        c.freeCell.clamp();
        c.swing(InteractionHand.MAIN_HAND);
        String list = thrown.entrySet().stream().map(sort -> "«" + sort.getKey() + "» ×" + sort.getValue()).collect(java.util.stream.Collectors.joining(", "));
        String rest = missing.isEmpty() ? "" : " " + String.join(" ", missing);
        return CompanionActionResult.ok("Выбросил: " + list + "." + rest + CompanionAgendaWaits.roomFreed(c, cellFreed));
    }

    /** Nothing of the kind to throw: what he wears is said as a hand-over says it. */
    private static String worn(CompanionEntity c, String kind) {
        for (EquipmentSlot slot : EquipmentSlot.values())
            if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && CompanionGiftKind.matches(c, c.getItemBySlot(slot), kind)) return CompanionGiftKind.worn(slot);
        return CompanionGiftKind.none(kind);
    }

    /** The same thing as was asked about, no more of it; the wear a minute of work adds does not make it another. */
    private static boolean same(ItemStack then, ItemStack now) {
        ItemStack before = then.copy(), after = now.copy();
        before.remove(net.minecraft.core.component.DataComponents.DAMAGE);
        after.remove(net.minecraft.core.component.DataComponents.DAMAGE);
        return ItemStack.isSameItemSameComponents(before, after) && now.getCount() <= then.getCount();
    }

    /** The pieces the player is asked about first, each with why. What the full-bag rule picked is spare already. */
    private static Map<ItemStack, String> reasons(CompanionEntity c, java.util.Collection<Piece> pieces, Set<ItemStack> spare) {
        Map<ItemStack, String> reasons = new LinkedHashMap<>();
        Map<net.minecraft.world.item.Item, Integer> going = new LinkedHashMap<>();
        for (Piece piece : pieces) going.merge(piece.stack().getItem(), piece.count(), Integer::sum);
        int food = 0;
        for (ItemStack stack : c.companionInventory) if (CompanionEating.safeFood(stack)) food += stack.getCount();
        for (Piece piece : pieces) if (piece.hand() == null && CompanionEating.safeFood(piece.stack())) food -= piece.count();
        for (Piece piece : pieces) {
            ItemStack stack = piece.stack();
            if (spare.contains(stack)) continue;
            String name = "«" + stack.getHoverName().getString() + "»", why = null;
            if (c.carriedForPlayer(stack) || c.work.handOver.reserved(stack) > 0 || c.leftForPlayer(id(stack), 0) > 0
                    || c.freeCell.playersCount(stack.getItem()) > carried(c, stack) - going.get(stack.getItem())) why = " — это для тебя или от тебя";
            else if (stack.isEnchanted() || stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)) why = " — вещь непростая";
            else if (filled(stack)) why = " — внутри что-то лежит";
            else if (stack.isDamageableItem() || stack.is(Items.TOTEM_OF_UNDYING)) why = c.freeCell.spareTool(stack) ? null : " — нужное снаряжение";
            else if (CompanionEating.safeFood(stack)) why = food < CompanionAutonomy.FOOD_RESERVE ? " — это мой запас еды" : null;
            // One of them worth something by itself (an ore, an ingot, a diamond); a heap of trifles is not asked about.
            else if (CompanionBelongings.worth(stack.copyWithCount(1)) >= 1) why = " — вещь ценная";
            if (why != null) reasons.put(stack, name + why);
        }
        return reasons;
    }

    private static boolean filled(ItemStack stack) {
        var inside = stack.get(net.minecraft.core.component.DataComponents.CONTAINER);
        var bundle = stack.get(net.minecraft.core.component.DataComponents.BUNDLE_CONTENTS);
        return inside != null && inside.nonEmptyItems().iterator().hasNext() || bundle != null && !bundle.isEmpty();
    }

    private static int carried(CompanionEntity c, ItemStack like) {
        int count = 0;
        for (ItemStack stack : c.companionInventory) if (stack.is(like.getItem())) count += stack.getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND})
            if (c.getItemBySlot(slot).is(like.getItem())) count += c.getItemBySlot(slot).getCount();
        return count;
    }

    private static String id(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }
}
