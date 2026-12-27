package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The windows of the plank house, after all the rest of it stands: the panes or glass he carries or the chests nearby hold, else sand dug,
 * smelted and crafted as a building gets any material. One attempt per order; what cannot be had leaves the house done, with the reason
 * said at its end. A cell that holds anything already is left as it is.
 */
final class CompanionHouseWindows {
    /** Sand (or red sand), the smelting, wood for the bench: rounds beyond these mean something does not add up. */
    private static final int MAX_ROUNDS = 8, WALK_TICKS = 160;
    private final CompanionHouse house;
    private final CompanionEntity owner;
    /** An order got as far as the windows and has not finished with them (saved with the house: «дострой» goes on with them). */
    boolean pending;
    /** The end of the house, told once the windows are done with; null while this order has not come to them. */
    private CompanionHouse.Result done;
    private boolean chestsAsked;
    private int rounds;
    private String reason;
    private BlockPos aim;
    private Path path;
    private long aimedAt;
    private final Set<BlockPos> unreached = new HashSet<>();

    CompanionHouseWindows(CompanionHouse house, CompanionEntity owner) { this.house = house; this.owner = owner; }

    boolean active() { return done != null; }

    /** The order was stopped or starts anew; what is left to do stays pending. */
    void cancel() {
        if (done != null) owner.work.buildPlans.resetNearby();
        done = null; chestsAsked = false; rounds = 0; reason = null; aim = null; path = null; unreached.clear();
    }

    CompanionHouse.Result start(CompanionHouse.Result end) {
        ServerLevel level = (ServerLevel) owner.level();
        // Windows in a chunk that is not loaded stay to be done: nothing is known of them.
        if (!owner.work.buildPlans.makesGlass || empty(level).isEmpty()) { pending = owner.work.buildPlans.makesGlass && unseen(level); return end; }
        done = end; pending = true;
        owner.work.buildPlans.resetNearby();
        owner.work.deadline = Math.max(owner.work.deadline, level.getGameTime() + 20 * 600);
        return CompanionHouse.Result.working();
    }

    CompanionHouse.Result tick(ServerLevel level) {
        if (!owner.work.buildPlans.makesGlass) return end(List.of());
        house.materials.settle();
        List<BlockPos> empty = empty(level);
        if (empty.isEmpty()) return end(empty);
        if (!chestsAsked) {
            int lacks = Math.max(0, empty.size() - carried(Items.GLASS_PANE) - carried(Items.GLASS));
            // ponytail: a chest with both gives up to a glass block a window more than is needed; it stays in his bag.
            Map<Item, Integer> need = new java.util.HashMap<>();
            if (lacks > 0) { need.put(Items.GLASS_PANE, lacks); need.put(Items.GLASS, lacks); }
            var trip = owner.work.buildPlans.fetchNearby(level, house.interiorAnchor(), need);
            if (trip != null) return trip;
            chestsAsked = true;
        }
        // Panes are made of six glass or more; fewer blocks of glass go into the windows as they are, when there are enough of them.
        int panes = carried(Items.GLASS_PANE), glass = carried(Items.GLASS);
        if (reason == null && panes < empty.size() && (glass >= 6 || panes + glass < empty.size())) {
            var making = make(level, empty.size());
            if (making != null) return making;
        }
        return glaze(level, empty);
    }

    /** One more step of making panes; null once they are in the bag or cannot be had ({@link #reason}). */
    private CompanionHouse.Result make(ServerLevel level, int windows) {
        // With the glass for panes in the bag, a bench he knows is walked to before wood for a new one is asked for.
        if (carried(Items.GLASS) >= 6 && !owner.hasCraftingTableNearby() && owner.work.crafting.approachCraftingTable()) return CompanionHouse.Result.working();
        var next = house.materials.next(level, Map.of(Items.GLASS_PANE, windows));
        if (next.gather() != null && ++rounds <= MAX_ROUNDS) return house.materials.start(level, next.gather());
        if (next.gather() == null && next.lacking().isEmpty()) {
            if (!owner.work.items.moveHandMaterialsToBag()) return CompanionHouse.Result.working();
            var crafted = owner.craftFromBag("minecraft:glass_pane", windows);
            if (crafted.success()) return CompanionHouse.Result.working();
            reason = "панели не скрафтились. " + crafted.message();
        } else reason = why();
        return null;
    }

    private String why() {
        if (!owner.canStore(new ItemStack(Items.SAND))) return "в сумке нет места под песок";
        Set<String> failed = house.materials.exhausted();
        if (failed.stream().anyMatch(raw -> raw.startsWith("smelt:"))) return "песок переплавить не вышло";
        if (failed.contains("minecraft:sand")) return "рядом не нашёл песка";
        if (failed.stream().anyMatch(raw -> raw.startsWith("logs:"))) return "рядом не нашёл дерева для верстака";
        return "стекло сделать не из чего";
    }

    /** A stage of the order ended it: true when it was one of getting glass for a building, and the building goes on. */
    boolean roundOver(CompanionWork.Phase phase, CompanionActionResult result) {
        var materials = house.materials;
        boolean smelting = materials.smelting();
        // Without a round there is nothing to go back from, except a fault while he sets the windows: that ends them, not the house.
        boolean ours = smelting || (done != null ? reason == null && (materials.gathering() || !result.success())
                : house.template && materials.gathering() && CompanionHouseOrders.shortRound(phase, result));
        if (!ours) return false;
        var work = owner.work;
        if (!result.success()) {
            String note = work.furnaces.furnaceNote();
            if (done != null) reason = (smelting ? "песок переплавить не вышло: " + result.message()
                    : materials.gathering() && !owner.canStore(new ItemStack(Items.SAND)) ? "в сумке нет места под песок" : result.message()) + note;
            else if (smelting && !note.isBlank()) house.note(note);
        }
        if (smelting) { materials.smeltOver(result.success()); work.furnaces.clear(); }
        else materials.settle();
        if (owner.level() instanceof ServerLevel level) work.deadline = Math.max(work.deadline, level.getGameTime() + 20 * 600);
        return true;
    }

    private CompanionHouse.Result glaze(ServerLevel level, List<BlockPos> empty) {
        Item item = carried(Items.GLASS_PANE) > 0 ? Items.GLASS_PANE : carried(Items.GLASS) > 0 ? Items.GLASS : null;
        if (item == null) return end(empty);
        if (owner.work.cooldown > 0) return CompanionHouse.Result.working();
        BlockState state = (item == Items.GLASS ? Blocks.GLASS : Blocks.GLASS_PANE).defaultBlockState();
        BlockPos pos = empty.stream().filter(cell -> !unreached.contains(cell) && house.room.occupant(level, new CompanionHouse.Step(cell, state, 0)) == null)
                .min(java.util.Comparator.comparingDouble((BlockPos cell) -> owner.distanceToSqr(cell.getCenter()))).orElse(null);
        if (pos == null) return end(empty);
        var step = new CompanionHouse.Step(pos, state, 0);
        if (!pos.equals(aim)) { aim = pos; path = null; aimedAt = level.getGameTime(); }
        owner.getLookControl().setLookAt(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        if (!house.canPlaceFromHere(level, step)) {
            if (path == null || owner.getNavigation().isDone() || owner.getNavigation().isStuck()) path = house.route(level, step);
            if (path == null && house.routeBusy()) aimedAt = level.getGameTime();
            else if (level.getGameTime() - aimedAt > WALK_TICKS) { unreached.add(pos); owner.getNavigation().stop(); }
            else if (path != null) owner.work.route.walk(path);
            return CompanionHouse.Result.working();
        }
        owner.getNavigation().stop();
        if (!owner.getMainHandItem().is(item) && !owner.equipForWork(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString()).success()) {
            reason = "не смог взять стекло в руку";
            return end(empty);
        }
        ItemStack held = owner.getMainHandItem();
        // A pane joins what stands beside it, as one set down by the player does.
        if (!level.setBlock(pos, Block.updateFromNeighbourShapes(state, level, pos), 3)) { unreached.add(pos); return CompanionHouse.Result.working(); }
        owner.animateAction(1, pos, held);
        owner.rememberPlaced(pos);
        held.shrink(1);
        owner.setChanged();
        owner.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, pos, state.getSoundType().getPlaceSound(), SoundSource.BLOCKS, .65F, 1F);
        owner.workStatus("Вставляю окна.");
        owner.work.cooldown = 5;
        owner.work.progressed();
        return CompanionHouse.Result.working();
    }

    /** The end of the order: the house is done whatever became of its windows. */
    private CompanionHouse.Result end(List<BlockPos> left) {
        var end = done;
        String why = reason != null ? reason : unreached.isEmpty() ? "в проёме кто-то стоит" : "не могу подобраться к проёму";
        cancel();
        pending = owner.work.buildPlans.makesGlass && unseen((ServerLevel) owner.level());
        if (left.isEmpty()) return end;
        why = why.strip();
        return new CompanionHouse.Result(end.state(), end.message() + " Окна остались пустыми: " + left.size() + ", " + why + (why.endsWith(".") ? "" : "."), 0);
    }

    private List<BlockPos> empty(ServerLevel level) {
        List<BlockPos> cells = new ArrayList<>(CompanionPlankHouse.windows(house.base));
        cells.removeIf(pos -> !level.hasChunkAt(pos) || !house.site.vacant(level, pos));
        return cells;
    }

    private boolean unseen(ServerLevel level) { return !CompanionPlankHouse.windows(house.base).stream().allMatch(level::hasChunkAt); }

    private int carried(Item item) { return CompanionBuildSummary.carried(owner, item); }
}
