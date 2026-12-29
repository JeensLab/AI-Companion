package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * «Перенеси всё из этого сундука на дачу»: a store order that goes there and back until the chests of one place are empty or
 * those of the other are full. What he took out is written down ({@link #cargo}) and only that is ever put away, never his own
 * kit; the note is saved with him, so «стоп», «продолжай» and a reload leave the things either in a chest or in his bag.
 */
final class CompanionMoving {
    static final String PREFIX = "move:";
    /** Chests this near a named place or the home are its chests; «these chests» reach less far. */
    private static final int PLACE = 8, THESE = 4;
    private final CompanionWork w;

    private boolean active, loading;
    /** An order not finished yet: «продолжай» goes on with its count, and with the chest «этот» meant. */
    private boolean pending;
    private String spec = "";
    private BlockPos from, to;
    /** «From»: the one chest, else every chest within this radius. */
    private int fromRadius;
    private boolean everything;
    private String toName = "";
    private int moved, left;
    private final List<Load> cargo = new ArrayList<>();

    private static final class Load {
        final ItemStack kind;
        int count;
        Load(ItemStack stack, int count) { kind = stack.copyWithCount(1); this.count = count; }
    }

    CompanionMoving(CompanionWork w) { this.w = w; }

    boolean active() { return active; }

    /** {@code location}: «move:from|to», {@code from} being «here», «these», «home» or a marker, {@code to} «home» or a marker. */
    CompanionActionResult begin(ServerLevel level, String item, String location) {
        String[] places = location.substring(PREFIX.length()).split("\\|", 2);
        if (places.length != 2) return CompanionActionResult.failed("Не понял, откуда и куда переносить.");
        var target = new CompanionMarkedChest();
        BlockPos there;
        String name;
        if (places[1].equals("home")) {
            var home = w.owner.placeTarget("дом");
            String refusal = CompanionPortalLeg.onFoot(home);
            if (!refusal.isEmpty()) return CompanionActionResult.failed(refusal);
            there = home.pos(); name = "домой";
        } else {
            var refusal = target.select(w, level, places[1]);
            if (refusal != null) return refusal;
            there = target.pos(); name = "к метке «" + target.name() + "»";
        }
        BlockPos source;
        int radius = PLACE;
        if (places[0].equals("home")) {
            var home = w.owner.placeTarget("дом");
            String refusal = CompanionPortalLeg.onFoot(home);
            if (!refusal.isEmpty()) return CompanionActionResult.failed(refusal);
            source = home.pos();
        } else if (places[0].equals("here") || places[0].equals("these")) {
            radius = places[0].equals("here") ? 0 : THESE;
            source = here(level, location);
            if (source == null) return CompanionActionResult.failed("Не вижу этот сундук: посмотри на него и повтори.");
        } else {
            var marked = new CompanionMarkedChest();
            var refusal = marked.select(w, level, places[0]);
            if (refusal != null) return refusal;
            source = marked.pos();
        }
        if (radius > 0 && source.distSqr(there) < 4) return CompanionActionResult.failed("Это одно и то же место, переносить некуда.");
        if (!pending || !spec.equals(location)) moved = 0;
        spec = location; pending = true; active = true;
        from = source.immutable(); to = there.immutable(); toName = name; fromRadius = radius;
        everything = "all".equals(item);
        left = -1; // not looked at yet: a delivery of what he still carried does not mean the source is empty
        clamp();
        loading = cargo.isEmpty();
        return null;
    }

    /** The chest the player looks at; else the one this unfinished order began with; else the nearest one by him. */
    private BlockPos here(ServerLevel level, String location) {
        var player = w.owner.getOwnerPlayer();
        if (player != null && player.level() == level && player.pick(6, 0, false) instanceof BlockHitResult hit
                && CompanionContainers.chestAt(level, hit.getBlockPos()) != null) return hit.getBlockPos();
        if (pending && spec.equals(location) && from != null) return from;
        if (player == null || player.level() != level) return null;
        BlockPos at = player.blockPosition(), best = null;
        for (BlockPos pos : CompanionContainers.blockEntitiesNear(level, at, THESE))
            if (CompanionContainers.chestAt(level, pos) != null && (best == null || pos.distSqr(at) < best.distSqr(at))) best = pos;
        return best;
    }

    void step(ServerLevel level) {
        if (w.openedChest != null) { w.closeChest(); w.resetTarget(); return; }
        if (!w.owner.onGround() && !w.owner.isInWater()) return;
        clamp();
        BlockPos point = loading ? from : to;
        if (w.target == null) {
            if (w.owner.blockPosition().distSqr(point) > CompanionAskedPoint.SAME_PLACE * CompanionAskedPoint.SAME_PLACE) {
                w.owner.workStatus(loading ? "Иду за вещами." : "Несу вещи " + toName + ".");
                var walk = w.owner.travel().toward(point, CompanionAskedPoint.SAME_PLACE);
                if (walk == CompanionTravel.Step.WALKING) return;
                w.owner.travel().reset();
                if (walk != CompanionTravel.Step.NEAR) { end("не смог дойти"); return; }
            }
            w.target = next(level, loading);
            w.resetApproach();
            if (w.target == null) {
                if (loading) leave(level); else end(any(level) ? "там кончилось место" : "там нет сундука, до которого можно добраться");
                return;
            }
        }
        Container chest = CompanionContainers.chestAt(level, w.target);
        if (chest == null) { w.triedChests.add(w.target); w.resetTarget(); return; }
        if (w.owner.distanceToSqr(w.target.getCenter()) > 3.2 * 3.2 || !w.items.visibleFrom(level, w.owner.getEyePosition(), w.target)) {
            if (!w.approach(level, w.target, 2.8)) { w.chests.unreachable = w.target.immutable(); w.triedChests.add(w.target); w.resetTarget(); }
            return;
        }
        w.owner.getNavigation().stop();
        w.owner.getLookControl().setLookAt(w.target.getX() + .5, w.target.getY() + .5, w.target.getZ() + .5);
        w.openedChest = w.target.immutable();
        w.animateChest(level, w.openedChest, 1);
        CompanionContainers.playOpen(level, w.openedChest);
        w.owner.animateAction(3, w.target, ItemStack.EMPTY);
        boolean full = false;
        if (loading) full = take(chest); else put(level, chest);
        chest.setChanged(); w.owner.setChanged();
        if (!active) return; // the last stack is in: the order is over, the lid closed with it
        w.owner.rememberObserved(w.target);
        w.triedChests.add(w.target);
        w.progressed();
        w.cooldown = 10; // ticks the lid stays up
        if (full) leave(level);
    }

    /** The source is done with for this trip: carry what was taken, or end when nothing was. */
    private void leave(ServerLevel level) {
        left = remaining(level);
        if (cargo.isEmpty()) {
            end(moved == 0 && chests(level, true).isEmpty() ? "там, откуда брать, нет сундука" : left == 0 ? "" : w.chests.unreachable != null ? "до сундука не подобраться" : "в сумке нет места");
            return;
        }
        loading = false;
        w.triedChests.clear();
        w.target = null; w.resetApproach();
    }

    private boolean take(Container chest) {
        boolean full = false;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (!wanted(stack)) continue;
            ItemStack offered = stack.copy();
            w.owner.storeLoot(offered);
            int got = stack.getCount() - offered.getCount();
            if (got > 0) {
                note(stack, got);
                stack.shrink(got);
                chest.setItem(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
            }
            full |= !chest.getItem(slot).isEmpty();
        }
        return full;
    }

    private void put(ServerLevel level, Container chest) {
        for (var load : cargo) {
            for (int source = 0; source < w.owner.getContainerSize() && load.count > 0; source++) {
                ItemStack stack = w.owner.getItem(source);
                if (!ItemStack.isSameItemSameComponents(stack, load.kind)) continue;
                for (int slot : CompanionContainers.storeSlots(level, chest, "auto", stack)) {
                    if (load.count <= 0 || stack.isEmpty()) break;
                    ItemStack there = chest.getItem(slot);
                    if (!CompanionContainers.accepts(chest, slot, stack) || !there.isEmpty() && !ItemStack.isSameItemSameComponents(there, stack)) continue;
                    int amount = Math.min(Math.min(load.count, stack.getCount()), Math.min(chest.getMaxStackSize(), stack.getMaxStackSize()) - there.getCount());
                    if (amount <= 0) continue;
                    chest.setItem(slot, stack.copyWithCount(there.getCount() + amount));
                    stack.shrink(amount); load.count -= amount; moved += amount;
                }
                w.owner.setItem(source, stack.isEmpty() ? ItemStack.EMPTY : stack);
            }
        }
        cargo.removeIf(load -> load.count <= 0);
        if (!cargo.isEmpty()) return;
        if (left == 0 && from != null) { end(""); return; }
        loading = true;
        w.triedChests.clear();
    }

    private boolean wanted(ItemStack stack) { return !stack.isEmpty() && (everything || CompanionChests.resource(stack)); }

    private boolean isFrom(ServerLevel level, BlockPos pos) {
        if (fromRadius == 0) return pos.equals(from) || pos.equals(otherHalf(level, from));
        double near = pos.distSqr(from);
        return near <= fromRadius * fromRadius && near <= pos.distSqr(to);
    }

    private static BlockPos otherHalf(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                ? pos.relative(ChestBlock.getConnectedDirection(state)) : pos;
    }

    private List<BlockPos> chests(ServerLevel level, boolean source) {
        BlockPos point = source ? from : to;
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos pos : CompanionContainers.blockEntitiesNear(level, point, PLACE))
            if (source == isFrom(level, pos) && CompanionContainers.chestAt(level, pos) != null) found.add(pos.immutable());
        return found;
    }

    private boolean any(ServerLevel level) { return !chests(level, false).isEmpty(); }

    private BlockPos next(ServerLevel level, boolean source) {
        BlockPos point = source ? from : to, best = null;
        for (BlockPos pos : chests(level, source)) {
            if (w.triedChests.contains(pos) || best != null && best.distSqr(point) <= pos.distSqr(point)) continue;
            Container chest = CompanionContainers.chestAt(level, pos);
            if (source ? holdsWanted(chest) : takesCargo(level, chest)) best = pos;
        }
        return best;
    }

    private boolean holdsWanted(Container chest) {
        for (int slot = 0; slot < chest.getContainerSize(); slot++) if (wanted(chest.getItem(slot))) return true;
        return false;
    }

    private boolean takesCargo(ServerLevel level, Container chest) {
        for (var load : cargo)
            for (int slot : CompanionContainers.storeSlots(level, chest, "auto", load.kind)) {
                ItemStack there = chest.getItem(slot);
                if (CompanionContainers.accepts(chest, slot, load.kind) && (there.isEmpty()
                        || ItemStack.isSameItemSameComponents(there, load.kind) && there.getCount() < there.getMaxStackSize())) return true;
            }
        return false;
    }

    /** What still lies at the source; a double chest is seen from both halves, its stacks counted once. */
    private int remaining(ServerLevel level) {
        Set<ItemStack> stacks = Collections.newSetFromMap(new IdentityHashMap<>());
        for (BlockPos pos : chests(level, true)) {
            Container chest = CompanionContainers.chestAt(level, pos);
            for (int slot = 0; slot < chest.getContainerSize(); slot++) if (wanted(chest.getItem(slot))) stacks.add(chest.getItem(slot));
        }
        return stacks.stream().mapToInt(ItemStack::getCount).sum();
    }

    private void end(String why) {
        int carried = cargo.stream().mapToInt(load -> load.count).sum();
        String said;
        if (why.isEmpty()) said = moved == 0 ? "Там пусто, переносить нечего." : "Перенёс " + moved + " " + toName + ", там, откуда брал, пусто.";
        else said = "Перенёс " + moved + " " + toName + (left > 0 ? ", на старом месте осталось " + left : "")
                + (carried > 0 ? ", ещё " + carried + " у меня" : "") + ": " + why + ".";
        boolean success = why.isEmpty() || moved > 0;
        pending = false; moved = 0;
        w.finish(success, said);
    }

    private void note(ItemStack stack, int count) {
        for (var load : cargo) if (ItemStack.isSameItemSameComponents(load.kind, stack)) { load.count += count; return; }
        cargo.add(new Load(stack, count));
    }

    /** He may have eaten, placed or lost some of it on the way: no more of it is cargo than he still carries. */
    private void clamp() {
        for (var load : cargo) {
            int carried = 0;
            for (int slot = 0; slot < w.owner.getContainerSize(); slot++)
                if (ItemStack.isSameItemSameComponents(w.owner.getItem(slot), load.kind)) carried += w.owner.getItem(slot).getCount();
            load.count = Math.min(load.count, carried);
        }
        cargo.removeIf(load -> load.count <= 0);
    }

    /** Another order that puts away or hands over what he carries decides about it: nothing of it is moved later. */
    void forget() { cargo.clear(); pending = false; moved = 0; }

    /** The work ended; what he carries stays written down, unless he died and it fell with the rest. */
    void reset() {
        active = false;
        if (w.owner.isDeadOrDying()) forget();
    }

    void save(CompoundTag tag) {
        if (!pending && cargo.isEmpty()) return;
        var saved = new CompoundTag();
        saved.putString("Spec", spec);
        saved.putBoolean("Pending", pending);
        saved.putInt("Moved", moved);
        if (from != null) saved.putLong("From", from.asLong());
        var list = new ListTag();
        for (var load : cargo) {
            var one = new CompoundTag();
            one.put("Item", load.kind.save(w.owner.registryAccess()));
            one.putInt("Count", load.count);
            list.add(one);
        }
        saved.put("Cargo", list);
        tag.put("Moving", saved);
    }

    void load(CompoundTag tag) {
        forget(); spec = ""; from = null;
        if (!tag.contains("Moving")) return;
        var saved = tag.getCompound("Moving");
        spec = saved.getString("Spec"); pending = saved.getBoolean("Pending"); moved = saved.getInt("Moved");
        if (saved.contains("From")) from = BlockPos.of(saved.getLong("From"));
        for (Tag entry : saved.getList("Cargo", Tag.TAG_COMPOUND)) {
            var one = (CompoundTag) entry;
            ItemStack.parse(w.owner.registryAccess(), one.getCompound("Item")).ifPresent(stack -> cargo.add(new Load(stack, one.getInt("Count"))));
        }
    }
}
