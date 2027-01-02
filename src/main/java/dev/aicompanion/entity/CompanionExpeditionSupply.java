package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** What the expedition makes of its own bag on the spot, so that a missing tool is no reason to climb to the surface. */
final class CompanionExpeditionSupply {
    private static final int MAX_FAILED_PICKAXES = 2, MAX_SWORDS = 2, SWORD_STONE = 2, PICKAXE_STONE = 3, SWORD_STICKS = 1, PICKAXE_STICKS = 2, STICK_BOARDS = 2, BENCH_PLANKS = 4;

    /** Stone pickaxes he may still need in a mine before he is back at the surface; the digging keeps this much stone for them, whatever it seals with. */
    private static final int PICKAXES_KEPT = 4;
    static final int STONE_RESERVE = PICKAXES_KEPT * PICKAXE_STONE;
    /** The full stock of torches he carries down: the torches are made up to it while the bag has the coal. */
    static final int TORCHES_STOCK = 64;
    /** Free slots a pickaxe chain needs at most: planks, sticks and the bench in turn, then the pickaxe. */
    private static final int CRAFT_SLOTS = 3;
    private static final int CRAFT_EVERY = 200;

    private final CompanionWork w;
    private final CompanionEntity owner;
    private final CompanionExpeditionDig dig;
    private int failedPickaxes, swords;
    private long nextCraft, nextArm;
    /** A way dug by hand outside the mine: wood is counted to the board, and slots are freed only till the pickaxe can be made. */
    boolean away;

    CompanionExpeditionSupply(CompanionWork w, CompanionExpeditionDig dig) {
        this.w = w;
        this.owner = w.owner;
        this.dig = dig;
    }

    /** Ticks spent cutting room for a bench, for the stall watchdog ({@link CompanionExpedition#progress()}). */
    int progress() { return owner.placement.niche.progress(); }

    void reset() { failedPickaxes = swords = 0; }

    /**
     * A stone pickaxe from the stone he has mined, at a bench he sets down; as many as the bag's stone and sticks allow; a craft that fails costs nothing and would be retried every tick, so after
     * {@link #MAX_FAILED_PICKAXES} failures in a row it is not tried again until {@link #reset()}. A bench
     * is allowed even with another one remembered within sixteen blocks (the walk to it is the climb this avoids). The one he
     * sets down goes to the mine's temporary blocks at once, and {@link CompanionExpeditionBench} takes it up again.
     */
    boolean craftStonePickaxe() {
        if (failedPickaxes >= MAX_FAILED_PICKAXES) return false;
        // Away from the mine nothing goes this way out of a bag he is bringing to the player.
        if (!(away && w.job == CompanionWork.Job.GIVE) && canMakePickaxe()) makeSlots();
        if (cuttingRoom()) return true;
        boolean made = craft("minecraft:stone_pickaxe");
        failedPickaxes = made ? 0 : failedPickaxes + 1;
        return made;
    }

    /**
     * The stone pickaxes are gone and a dearer one (iron with wear to spare to it, diamond) would go on the rock: a new stone one is
     * made between the steps. True while it is being made.
     */
    boolean restockPickaxe() {
        if (w.items.countCarried(Items.STONE_PICKAXE) > 0 || !(dig.ironForRock || dig.hardPickaxe() != null) || !canMakePickaxe()) return false;
        boolean made = craftStonePickaxe();
        if (w.items.countCarried(Items.STONE_PICKAXE) > 0) dig.keepIron();
        return made;
    }

    /**
     * No free cell for the bench on this stand (the stairs one cell wide, lit and plugged): a niche is cut in the wall first (ticket 170), true while he cuts. Only
     * with a pickaxe for rock: the iron one gives the two blocks of the niche even out of the wear kept for ore (the stone one made there spares the rest; in the run
     * it had eight left), but never out of what a diamond itself takes.
     */
    private boolean cuttingRoom() {
        final int NICHE_WEAR = 2;
        boolean fit = !owner.hasCraftingTableNearby() && canMakePickaxe() && (dig.hasRockTool() || w.items.countCarried(Items.STONE_PICKAXE) > 0
                || dig.ironLeft(CompanionExpedition.DIAMOND_IRON + NICHE_WEAR + CompanionExpeditionClimb.cutWear(w.mine)));
        if (!fit) { owner.placement.niche.stop(); return false; }
        // The bench goes up again at once, so a cell that shuts the way back counts as free here (as in the craft).
        owner.placement.takenUpAtOnce = true;
        try { return owner.placement.niche.step(Blocks.CRAFTING_TABLE); } finally { owner.placement.takenUpAtOnce = false; }
    }

    /**
     * The bag holds what a stone pickaxe takes, yet the craft failed (no room for a bench on this stand): the iron pickaxe digs on to
     * another stand rather than he climbs, and {@link #forgiveFailedCrafts} lets the crafting try again there.
     */
    boolean stuckCrafting() { return failedPickaxes > 0 && canMakePickaxe(); }

    void forgiveFailedCrafts() { failedPickaxes = 0; }

    /** Stone, wood for the sticks and a bench (carried, or made of the wood) are in the bag: a stone pickaxe can be made on the spot. */
    boolean canMakePickaxe() { return (away ? craftableAway(w) : craftable(w)) > 0; }

    /** How many stone pickaxes the bag's stone, sticks (or wood for them) and bench can still make; wood alone counts as one. */
    static int craftable(CompanionWork w) {
        CompanionEntity owner = w.owner;
        int planks = CompanionTools.count(owner, ItemTags.PLANKS), logs = CompanionTools.count(owner, ItemTags.LOGS), sticks = w.items.countCarried(Items.STICK);
        boolean bench = w.items.countCarried(Items.CRAFTING_TABLE) > 0 || planks >= BENCH_PLANKS || logs > 0;
        if (!bench) return 0;
        int woodSets = Math.max(sticks / PICKAXE_STICKS, planks >= PICKAXE_STICKS || logs > 0 ? 1 : 0);
        return Math.min(woodSets, CompanionTools.count(owner, ItemTags.STONE_TOOL_MATERIALS) / PICKAXE_STONE);
    }

    /**
     * The same away from the mine, counted to the board: one log gives four planks, short of a bench and sticks. A bench near serves too.
     * Only what is free counts: nothing of what he carries for the player or is giving him.
     */
    static int craftableAway(CompanionWork w) {
        CompanionEntity owner = w.owner;
        int planks = free(w, stack -> stack.is(ItemTags.PLANKS)), logs = free(w, stack -> stack.is(ItemTags.LOGS)), sticks = free(w, stack -> stack.is(Items.STICK));
        boolean carried = free(w, stack -> stack.is(Items.CRAFTING_TABLE)) > 0;
        int boards = planks + logs * BENCH_PLANKS - (carried ? 0 : BENCH_PLANKS);
        // The bench nearby is looked for only when it would make the difference.
        if (!woodFor(boards, sticks) && (carried || !woodFor(boards + BENCH_PLANKS, sticks) || !owner.hasCraftingTableNearby())) return 0;
        int woodSets = Math.max(sticks / PICKAXE_STICKS, 1);
        return Math.min(woodSets, free(w, stack -> stack.is(ItemTags.STONE_TOOL_MATERIALS)) / PICKAXE_STONE);
    }

    private static int free(CompanionWork w, Predicate<ItemStack> kind) {
        return w.owner.companionInventory.stream().filter(kind).mapToInt(stack -> free(w, stack)).sum();
    }

    /** A hand-over keeps a count of a stack, not the whole of it. */
    private static int free(CompanionWork w, ItemStack stack) { return w.owner.carriedForPlayer(stack) ? 0 : stack.getCount() - w.handOver.reserved(stack); }

    /** With the bench paid for, these boards are not short of it and give the sticks he lacks. */
    private static boolean woodFor(int boards, int sticks) { return boards >= (sticks >= PICKAXE_STICKS ? 0 : STICK_BOARDS); }

    /** The stone pickaxe in hand, and the stone and sticks of a sword and a pickaxe to spare: the sword must never eat what the pickaxe is to be made of. */
    boolean spareForSword() {
        int sticks = 0;
        for (ItemStack stack : owner.companionInventory) if (stack.is(Items.STICK)) sticks += stack.getCount();
        return owner.equipment.hasStonePickaxe() && sticks >= SWORD_STICKS + PICKAXE_STICKS
                && CompanionTools.count(owner, ItemTags.STONE_TOOL_MATERIALS) >= SWORD_STONE + PICKAXE_STONE;
    }

    /** A torch takes a stick: a log or two boards in the bag make more, otherwise the two sticks of the next pickaxe stay (underground there is no wood). */
    boolean spareForTorch() {
        int sticks = 0, boards = 0;
        for (ItemStack stack : owner.companionInventory) {
            if (stack.is(ItemTags.LOGS)) return true;
            if (stack.is(ItemTags.PLANKS)) boards += stack.getCount();
            if (stack.is(Items.STICK)) sticks += stack.getCount();
        }
        return boards >= STICK_BOARDS || sticks > PICKAXE_STICKS;
    }

    /** Coal or charcoal in the bag, and sticks (or wood for them) to spare: torches can be made on the spot. */
    boolean canMakeTorch() {
        for (ItemStack stack : w.items.carriedItems()) if (stack.is(ItemTags.COALS)) return spareForTorch();
        return false;
    }

    /** A stone sword the same way, so that a fight is never met with a pickaxe; bounded per expedition too. */
    boolean craftStoneSword() {
        if (swords >= MAX_SWORDS) return false;
        swords++;
        return craft("minecraft:stone_sword");
    }

    /** A full bag fails the whole chain: the rubble he already throws out when a diamond has no slot goes out first, only as many stacks as the chain needs. */
    private void makeSlots() {
        if (!(owner.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        while (freeSlots() < CRAFT_SLOTS && !(away && CompanionCrafting.plan(level, owner.companionInventory, "minecraft:stone_pickaxe", 1, owner.hasCraftingTableNearby()).success())
                && CompanionExpeditionDig.tossSpare(owner, level)) { }
    }

    private int freeSlots() {
        int free = 0;
        for (int slot = 0; slot < owner.getContainerSize(); slot++) if (owner.getItem(slot).isEmpty()) free++;
        return free;
    }

    private boolean craft(String item) {
        boolean allowed = owner.newBenchAllowed;
        owner.allowNewBench(true);
        owner.placement.benchSetDown = null;
        owner.placement.takenUpAtOnce = true;
        boolean made;
        try {
            made = (away ? craftOfFree(item) : owner.craftFromBag(item, 1)).success();
        } finally {
            owner.allowNewBench(allowed);
            owner.placement.takenUpAtOnce = false;
        }
        BlockPos bench = owner.placement.benchSetDown;
        if (bench != null) w.mine.temporary(bench);
        return made;
    }

    /**
     * The craft of what is free alone: it is planned on the bag with the rest taken out, and the rest is put back after. A cell that is all
     * someone's is held by a thing no recipe takes, so nothing of the craft goes into it.
     */
    private CompanionActionResult craftOfFree(String item) {
        List<ItemStack> free = new ArrayList<>(), held = new ArrayList<>();
        boolean any = false;
        for (ItemStack stack : owner.companionInventory) {
            int own = stack.isEmpty() ? 0 : free(w, stack), keep = stack.getCount() - own;
            any |= keep > 0;
            held.add(keep > 0 ? stack.copyWithCount(keep) : ItemStack.EMPTY);
            free.add(keep == 0 ? stack.copy() : own > 0 ? stack.copyWithCount(own) : new ItemStack(Items.DEBUG_STICK));
        }
        if (!any) return owner.craftFromBag(item, 1);
        var plan = CompanionCrafting.plan((ServerLevel) owner.level(), free, item, 1, owner.hasCraftingTableNearby(), false);
        if (!plan.success()) return owner.recordActionResult(CompanionActionResult.failed(plan.message()));
        var bag = plan.inventory();
        // The held cells first: the others may need an empty one.
        for (int slot = 0; slot < held.size(); slot++) if (bag.get(slot).is(Items.DEBUG_STICK)) { bag.set(slot, held.get(slot)); held.set(slot, ItemStack.EMPTY); }
        for (ItemStack rest : held) if (!rest.isEmpty() && !putBack(bag, rest))
            return owner.recordActionResult(CompanionActionResult.failed("В сумке нет места для крафта."));
        return owner.placement.craftFromBag(item, 1, false, new CompanionCrafting.Plan(true, plan.message(), bag, plan.placeTable(), false, false, null, plan.needsBench()));
    }

    private static boolean putBack(List<ItemStack> bag, ItemStack rest) {
        for (ItemStack stack : bag) if (ItemStack.isSameItemSameComponents(stack, rest) && stack.getCount() < stack.getMaxStackSize()) {
            int moved = Math.min(rest.getCount(), stack.getMaxStackSize() - stack.getCount());
            stack.grow(moved);
            rest.shrink(moved);
            if (rest.isEmpty()) return true;
        }
        for (int slot = 0; slot < bag.size(); slot++) if (bag.get(slot).isEmpty()) { bag.set(slot, rest); return true; }
        return false;
    }

    /** Torches are laid by the lighting as he works; here the stock the step started with is kept up from coal and sticks. */
    void craftTorches(ServerLevel level) {
        if (level.getGameTime() < nextCraft) return;
        nextCraft = level.getGameTime() + CRAFT_EVERY;
        if (w.items.countCarried(Items.TORCH) >= TORCHES_STOCK) return;
        if (canMakeTorch()) owner.lighting.makeTorches(level);
    }

    /** A sword in the bag, or one made from the stone and sticks he carries, at a bench set down and taken up like the pickaxe's. */
    void arm(ServerLevel level) {
        if (level.getGameTime() < nextArm) return;
        nextArm = level.getGameTime() + CRAFT_EVERY;
        if (!owner.equipment.hasMeleeWeapon() && spareForSword()) craftStoneSword();
    }
}
