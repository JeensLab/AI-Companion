package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The hands of the mine expedition: breaks one cell at a time with the right pickaxe, walks between neighbouring cells and
 * puts the drops where he can use them. Stone pickaxes dig rock, the best ore pickaxe digs ore. Sealing blocks are held back
 * until the column is done and then fall as one harvest, so a pickup does not pull him off the stand mid-column.
 */
final class CompanionExpeditionDig {
    enum Status { WORKING, DONE, NO_TOOL, NO_HAND, FULL, STUCK }

    /** Sealing blocks worth keeping in the bag; every other rock and the sealing blocks beyond them are left lying, untagged, so the work never waits for them. */
    static final int SEAL_RESERVE = 64;
    private static final int CELL_PATIENCE = 400, UNSEEN_PATIENCE = 40, WALK_PATIENCE = 100, SETTLED = 40, PATH_AFTER = 20;
    /** Wear of the iron pickaxe kept for ore while it digs rock. */
    static final int SPARE_DURABILITY = 60;
    /** How deep under the open sky soil is still near the surface. */
    private static final int SOIL_DEPTH = 8;
    /** The end of a trip that had a block of ore to take and nothing spare to throw out for it; the goal does not send him down again with it. */
    static final String BAG_FULL = "Сумка полна, добытое некуда класть.";
    /** {@link #ironReserve} when nothing set it: the wear kept for ore and the way out, see {@link #reserve}. */
    private static final int KEPT = -1;
    private static final double CENTRED = .35, RESTING = .1;
    /** A creeper this close to a block of his own is waited out before the block comes out: opened, it would be at his side before the block could be set again. */
    private static final double CREEPER_CLEAR = 3;
    /** How long he waits at his block for a creeper beyond it to walk off before he opens it and fights. */
    private static final int CREEPER_PATIENCE = 300;
    private BlockPos waitAt;
    private long waitSince;

    private final CompanionWork w;
    private final CompanionEntity owner;
    private BlockPos cell, walking;
    private int cellTicks, unseen, walkTicks;
    /** Why the last {@link Status#STUCK} was said, for the diagnostics. */
    private String stuckWhy = "";
    private List<BlockPos> around = List.of();
    private BlockPos reaching;
    /** Where the way was last looked for from under a step too high to jump ({@link #reach}). */
    private BlockPos lookedFrom;
    private int aroundIndex;
    private boolean tried;
    /** Blocks broken so far: a counter the stall watchdog sees move. */
    int broken;
    /** The cell broken last, to see what it opened onto. */
    BlockPos lastBroken;
    /** Ore cells he mined himself: the hole one leaves is his, not a cave. */
    final Set<BlockPos> minedOre = new HashSet<>();
    /** The niches he cut for stone this step ({@link CompanionExpeditionStock}, which also clears them): his own air as well. */
    final Set<BlockPos> ownAir = new HashSet<>();
    /** The way up is shut by ore alone: with no cell for one it is cut all the same, and what it drops stays lying ({@link CompanionExpeditionStairsUp}). */
    boolean leavesOre;
    /** Cells walked into so far: the same for walking. */
    int walked;
    /** The last NO_TOOL was for an ore (it needs a better pickaxe), not for rock (it needs a stone pickaxe). */
    boolean lackedOre;
    /** Stranded under the ground with no stone pickaxe: the rock is dug with the iron one while it has wear to spare. */
    boolean ironForRock;
    /** The last NO_TOOL was the stone pickaxe kept for the way up (see {@link #pickaxesLeft}), not a missing tool. */
    boolean reserved;
    private int ironReserve = KEPT;
    /** {@link #savedForObsidian} and the count of broken blocks it was worked out at. */
    private boolean saved;
    private int savedAt = -1;

    CompanionExpeditionDig(CompanionWork w) {
        this.w = w;
        this.owner = w.owner;
    }

    static final String SILK_ONLY = "На моей кирке «Шёлковое касание»: она даст руду, а не алмазы. Дай обычную железную кирку.";

    boolean hasTool(BlockState state) { return toolFor(state) != null; }

    /** Ore he goes for: on a trip after diamonds a diamond ore needs a plain pickaxe. One in the way of his digging goes with any ({@link #hasTool}). */
    boolean takes(BlockState state) {
        return hasTool(state) && (!state.is(BlockTags.DIAMOND_ORES) || !diamondTrip() || cheapest(state, true) != null);
    }

    /** The air that is his and no cave: the mine of the record, the cells of the advance under way, the holes of the ores and the niches. */
    Set<BlockPos> mineAir(List<BlockPos> advance) {
        Set<BlockPos> mine = CompanionMineSite.mineCells(w.mine);
        mine.addAll(advance);
        mine.addAll(minedOre);
        mine.addAll(ownAir);
        return mine;
    }

    /** Forgets the cell being worked on, so a second try at it starts with fresh patience. */
    void forget() { cell = null; cellTicks = unseen = 0; }

    private Status done() {
        forget();
        return Status.DONE;
    }

    /** One tick of breaking the cell. DONE once it is open (broken now or before). */
    Status dig(ServerLevel level, BlockPos pos) { return dig(level, pos, false); }

    /**
     * As above; {@code sparing}: for a tunnel or ore, which the way up does not need, the last pickaxe is not worn by it, nor the materials of the last one.
     * The cell is left shut and {@link #reserved} says why.
     */
    Status dig(ServerLevel level, BlockPos pos, boolean sparing) { return dig(level, pos, sparing, false); }

    /**
     * As {@link #dig}, for a step of a staircase up: soil near the surface goes by hand where no pickaxe may dig it, or only the iron one into the wear
     * kept from the rock. A pickaxe is no faster on soil than a hand, so nothing is lost but the wear (ticket 186).
     */
    Status digUp(ServerLevel level, BlockPos pos) { return dig(level, pos, false, true); }

    private Status dig(ServerLevel level, BlockPos pos, boolean sparing, boolean up) {
        reserved = false;
        if (CompanionShaftPlan.open(level, pos)) return done();
        if (!pos.equals(cell)) { cell = pos.immutable(); cellTicks = unseen = 0; }
        if (++cellTicks > CELL_PATIENCE) return stuck("patience");
        if (!level.getFluidState(pos).isEmpty()) return stuck("fluid");
        BlockState state = level.getBlockState(pos);
        Item tool = toolFor(state);
        if (up && (tool == null || tool == Items.IRON_PICKAXE && !ironLeft(SPARE_DURABILITY)) && surfaceSoil(level, pos, state)) {
            // A full bag does not free the hand: the pickaxe digs the soil after all, or with none a spare stack is thrown out.
            if (holdTool(Items.AIR)) tool = Items.AIR;
            else if (tool == null && makeRoom(level)) tool = Items.AIR;
            else if (tool == null) return Status.NO_HAND;
        }
        lackedOre = tool == null && state.is(Tags.Blocks.ORES);
        if (tool == null) return Status.NO_TOOL;
        if (sparing && tool == Items.STONE_PICKAXE && pickaxesLeft() <= 1) {
            reserved = true;
            return Status.NO_TOOL;
        }
        if (!(state.is(BlockTags.DIAMOND_ORES) && cheapest(state, true) != null ? holdPlain(tool) : holdTool(tool))) return Status.NO_HAND;
        Vec3 eye = owner.getEyePosition();
        owner.getLookControl().setLookAt(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        if (eye.distanceTo(pos.getCenter()) > CompanionSeal.REACH || !sees(eye, pos)) {
            w.breaking.reset();
            return ++unseen > UNSEEN_PATIENCE ? stuck(eye.distanceTo(pos.getCenter()) > CompanionSeal.REACH ? "reach" : "unseen") : Status.WORKING;
        }
        return w.breaking.tick(level, pos) ? harvest(level, pos, state) : Status.WORKING;
    }

    /**
     * The cell is in his sight, a cell over his eyes by the middle of its lower face too: from a tunnel two high the third cell of a landing shows
     * nothing else, and the ray to its middle or its near edge ends in the ceiling over his head.
     */
    private boolean sees(Vec3 eye, BlockPos pos) {
        if (CompanionMiningNavigation.visible(owner, eye, pos)) return true;
        if (eye.y >= pos.getY()) return false;
        var hit = owner.level().clip(new ClipContext(eye, Vec3.atBottomCenterOf(pos).add(0, .01, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos);
    }

    private Status stuck(String why) {
        stuckWhy = why;
        return Status.STUCK;
    }

    private Status harvest(ServerLevel level, BlockPos pos, BlockState state) {
        ItemStack tool = owner.getMainHandItem();
        boolean ore = state.is(Tags.Blocks.ORES);
        List<ItemStack> drops = Block.getDrops(state, level, pos, level.getBlockEntity(pos), owner, tool);
        // Rubble goes out for ore, as a player would throw it (ticket 124: a bag of dirt ended every trip at the first coal on the stairs).
        while (ore && !w.items.canStore(drops)) if (!tossSpare(owner, level)) {
            if (!leavesOre) return Status.FULL;
            if (!makeRoom(level)) break;
        }
        boolean left = ore && !w.items.canStore(drops);
        if (!level.destroyBlock(pos, false, owner, 512)) return stuck("destroy_refused");
        tool.getItem().mineBlock(tool, level, state, pos, owner);
        broken++;
        lastBroken = pos.immutable();
        if (ore) minedOre.add(lastBroken);
        if (left) {
            dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "ore_left_lying", "entity", owner.getUUID(), "pos", lastBroken, "drops", drops);
            toss(owner, level, pos, drops);
            return done();
        }
        // Ore falls at once: a save or quit mid-column must not lose a diamond. Only sealing blocks wait, for the pickup reason above.
        if (ore) {
            owner.dropHarvest(lastBroken, drops);
            return done();
        }
        List<ItemStack> kept = new ArrayList<>(), spare = new ArrayList<>();
        int room = SEAL_RESERVE - CompanionSeal.available(owner) - w.mine.heldCount();
        int toolRoom = CompanionExpeditionSupply.STONE_RESERVE - CompanionTools.count(owner, ItemTags.STONE_TOOL_MATERIALS);
        for (ItemStack stack : drops) {
            // The flint a goal's flint and steel is to be made of comes up at once, as ore does.
            if (CompanionAgendaDetour.wanted(owner, stack) && w.items.canStore(List.of(stack))) {
                owner.dropHarvest(lastBroken, List.of(stack));
                continue;
            }
            boolean forTools = w.expedition.active() && stack.is(ItemTags.STONE_TOOL_MATERIALS) && toolRoom > 0;
            if ((forTools || CompanionSeal.seals(stack) && room > 0) && w.items.canStore(List.of(stack))) {
                kept.add(stack);
                room -= stack.getCount();
                toolRoom -= stack.getCount();
            } else spare.add(stack);
        }
        if (!kept.isEmpty()) w.mine.hold(pos, kept);
        toss(owner, level, pos, spare);
        return done();
    }

    /** In the order of {@link CompanionSeal}'s preference, the best first. */
    static final List<Item> SEALING_ROCK = List.of(Items.TUFF, Items.ANDESITE, Items.DIORITE, Items.GRANITE);

    /** What he can do without when the bag is full, the most useless first: rubble, what mobs leave, raw copper, wooden tools worn out by the stone ones, gunpowder and what grass and caves leave. */
    static final List<Set<Item>> SPARE = List.of(
            Set.of(Items.DIRT, Items.COARSE_DIRT, Items.ROOTED_DIRT, Items.GRAVEL, Items.SAND, Items.NETHERRACK),
            Set.of(Items.ROTTEN_FLESH, Items.BONE, Items.SPIDER_EYE), Set.of(Items.RAW_COPPER), Set.of(Items.WOODEN_PICKAXE, Items.WOODEN_SHOVEL),
            Set.of(Items.GUNPOWDER, Items.WHEAT_SEEDS, Items.BEETROOT_SEEDS, Items.POISONOUS_POTATO, Items.BIG_DRIPLEAF, Items.SMALL_DRIPLEAF,
                    Items.HANGING_ROOTS, Items.MOSS_CARPET, Items.CLAY_BALL));

    static boolean spare(ItemStack stack) { return SPARE.stream().anyMatch(items -> items.contains(stack.getItem())); }

    /** Tuff and the other stones seal like cobblestone, so a stack is rubble only when the bag keeps {@link #SEAL_RESERVE} sealing blocks without it. */
    private static boolean surplusRock(CompanionEntity owner, ItemStack stack) {
        return SEALING_ROCK.contains(stack.getItem()) && CompanionSeal.available(owner) - stack.getCount() >= SEAL_RESERVE;
    }

    /** Dirt seals too: a stack of it is no rubble when it is all the sealing he has left (review of ticket 124: a bag of dirt lost it all to ore). */
    private static boolean lastSeals(CompanionEntity owner, ItemStack stack) {
        return CompanionSeal.seals(stack) && CompanionSeal.available(owner) - stack.getCount() <= 0;
    }

    /** The slot of the most spare stack ({@link #SPARE}, rubble first), or -1. */
    private static int spareSlot(CompanionEntity owner) {
        owner.freeCell.clamp();
        int slot = -1, rank = SPARE.size();
        for (int i = 0; i < owner.getContainerSize(); i++) {
            for (int r = 0; r < rank; r++) {
                if (!owner.carriedForPlayer(owner.getItem(i)) && !owner.freeCell.ordered(owner.getItem(i)) && owner.work.handOver.reserved(owner.getItem(i)) == 0 && !CompanionAgendaDetour.keeps(owner, owner.getItem(i)) && (SPARE.get(r).contains(owner.getItem(i).getItem()) && !lastSeals(owner, owner.getItem(i)) || r == 0 && surplusRock(owner, owner.getItem(i)))) { slot = i; rank = r; break; }
            }
        }
        return slot;
    }

    /** Throws out the most spare stack (rubble and mob drops, never ore or seals within the reserve) to free a slot for a craft. False when nothing is spare. */
    static boolean tossSpare(CompanionEntity owner, ServerLevel level) {
        int slot = spareSlot(owner);
        if (slot < 0) return false;
        ItemStack thrown = owner.getItem(slot);
        owner.setItem(slot, ItemStack.EMPTY);
        toss(owner, level, owner.blockPosition(), List.of(thrown));
        return true;
    }

    /** A slot for a drop that has none (a diamond): the most spare stack is thrown out as a real item in the world. False when nothing in the bag is spare. */
    boolean makeRoom(ServerLevel level) {
        int slot = spareSlot(owner);
        // Ore wins over the seal reserve: with nothing else to throw, the least preferred sealing rock goes, but never the last of the seals.
        for (int k = SEALING_ROCK.size() - 1; slot < 0 && k >= 0; k--) {
            for (int i = 0; i < owner.getContainerSize(); i++) {
                ItemStack stack = owner.getItem(i);
                if (stack.is(SEALING_ROCK.get(k)) && owner.work.handOver.reserved(stack) == 0 && CompanionSeal.available(owner) - stack.getCount() > 0) { slot = i; break; }
            }
        }
        if (slot < 0) return owner.freeCell.oneCell();
        ItemStack thrown = owner.getItem(slot);
        owner.setItem(slot, ItemStack.EMPTY);
        toss(owner, level, owner.blockPosition(), List.of(thrown));
        return true;
    }

    /** The held drops fall where their blocks stood, to be picked up like any harvest. */
    void flush() {
        for (CompanionMineSite.Held drop : w.mine.takeHeld()) owner.dropHarvest(drop.pos(), drop.drops());
    }

    /** Spare rock: a real item in the world, thrown by him, so his pickup does not take it back and nothing waits for it. */
    static void toss(CompanionEntity owner, ServerLevel level, BlockPos pos, List<ItemStack> drops) {
        for (ItemStack stack : drops) {
            if (stack.isEmpty()) continue;
            ItemEntity item = new ItemEntity(level, pos.getX() + .5, pos.getY() + .35, pos.getZ() + .5, stack.copy());
            item.setThrower(owner);
            item.setDeltaMovement(0, RESTING, 0);
            item.setPickUpDelay(SETTLED);
            item.getPersistentData().putBoolean(CompanionBag.JUNK, owner.freeCell.on());
            item.getPersistentData().putBoolean(CompanionBag.SPARED, owner.freeCell.on());
            level.addFreshEntity(item);
        }
    }

    /** Soil (what a hand digs and gets its drop from, a shovel's kind) with the open sky no more than {@link #SOIL_DEPTH} blocks over it. */
    private static boolean surfaceSoil(ServerLevel level, BlockPos pos, BlockState state) {
        return state.is(BlockTags.MINEABLE_WITH_SHOVEL) && !state.requiresCorrectToolForDrops() && CompanionExpeditionRecord.underSky(level, pos.above(SOIL_DEPTH));
    }

    /** {@code Items.AIR} is the bare hand: whatever he holds goes into the bag. */
    private boolean holdTool(Item tool) {
        if (tool == Items.AIR) return owner.unequipForSupport("mainhand").success();
        return owner.getMainHandItem().is(tool) || owner.equipForWork(BuiltInRegistries.ITEM.getKey(tool).toString()).success() || fromLeftHand(tool, false);
    }

    /** {@link #tools} counts the left hand too, so what is chosen there can be taken from there: the hands change places, nothing is put away or lost. */
    private boolean fromLeftHand(Item tool, boolean plain) {
        ItemStack left = owner.getOffhandItem(), right = owner.getMainHandItem();
        if (!left.is(tool) || plain && silk(left) || owner.carriedForPlayer(left) || w.handOver.reserved(left) >= left.getCount()) return false;
        owner.setItemSlot(EquipmentSlot.MAINHAND, left);
        owner.setItemSlot(EquipmentSlot.OFFHAND, right);
        return true;
    }

    /** As {@link #holdTool}, but never the Silk Touch one of two pickaxes of a kind: the pick by id would take the better enchanted one. */
    private boolean holdPlain(Item tool) {
        ItemStack hand = owner.getMainHandItem();
        if (hand.is(tool) && !silk(hand)) return true;
        for (int slot = 0; slot < owner.getContainerSize(); slot++) {
            ItemStack stack = owner.getItem(slot);
            if (!stack.is(tool) || silk(stack) || owner.carriedForPlayer(stack) || w.handOver.reserved(stack) > 0) continue;
            owner.setItemSlot(EquipmentSlot.MAINHAND, stack);
            owner.setItem(slot, hand);
            return true;
        }
        return fromLeftHand(tool, true);
    }

    private boolean silk(ItemStack stack) {
        return !stack.isEmpty() && EnchantmentHelper.getItemEnchantmentLevel(owner.level().registryAccess().holderOrThrow(Enchantments.SILK_TOUCH), stack) > 0;
    }

    /** A Silk Touch pickaxe that could take diamond ore is in the bag. */
    boolean silkCarried() {
        return tools().stream().anyMatch(stack -> silk(stack) && stack.isCorrectToolForDrops(Blocks.DIAMOND_ORE.defaultBlockState()));
    }

    /** A trip after diamonds. Elsewhere (iron, lava, the way up, the stairs to a stronghold) no ore is worth a refusal. */
    boolean diamondTrip() {
        return w.job == CompanionWork.Job.EXPEDITION && !CompanionExpedition.SURFACE.equals(w.requestedItem)
                && !w.requestedItem.startsWith(CompanionExpeditionOre.IRON_ONLY) && !CompanionLavaTrip.trip(w);
    }

    /** A trip for diamonds with no pickaxe for them but a Silk Touch one: it would bring ore blocks, which count as no diamond. */
    boolean silkOnly() {
        return silkCarried() && !takes(Blocks.DIAMOND_ORE.defaultBlockState());
    }

    /** What he may dig with: all he carries but what he is handing over to the player (a pickaxe asked for is not worn down on the way). */
    private List<ItemStack> tools() { return w.items.carriedItems().stream().filter(stack -> stack.getCount() > w.handOver.reserved(stack)).toList(); }

    private int count(Item item) { return tools().stream().filter(stack -> stack.is(item)).mapToInt(stack -> stack.getCount() - w.handOver.reserved(stack)).sum(); }

    /** Rock and soil with {@link #rockTool}; ore with the cheapest pickaxe that gets its drop, diamond ore with a plain one if he has it. */
    private Item toolFor(BlockState state) {
        if (!state.is(Tags.Blocks.ORES)) return rockTool();
        Item plain = state.is(BlockTags.DIAMOND_ORES) ? cheapest(state, true) : null;
        return plain != null ? plain : cheapest(state, false);
    }

    private Item cheapest(BlockState state, boolean plain) {
        Item best = null;
        int least = Integer.MAX_VALUE;
        for (ItemStack stack : tools()) {
            if (!stack.is(ItemTags.PICKAXES) || !stack.isCorrectToolForDrops(state) || stack.getMaxDamage() >= least) continue;
            if (plain && silk(stack)) continue;
            best = stack.getItem();
            least = stack.getMaxDamage();
        }
        return best;
    }

    /**
     * Stone pickaxes; with none, and no new one made (CompanionExpeditionSupply.restockPickaxe), the iron one while it has wear to
     * spare ({@link #reserve}): beside a diamond pickaxe at once, alone once that is allowed ({@link #ironForRock}). The diamond or
     * netherite one only when there is no other, and that one not into the wear the obsidian still ahead takes while the iron one has any.
     */
    private Item rockTool() {
        if (count(Items.STONE_PICKAXE) > 0) return Items.STONE_PICKAXE;
        Item hard = hardPickaxe();
        if (hard != null && ironLeft(0) && savedForObsidian()) return Items.IRON_PICKAXE;
        return (ironForRock || hard != null) && ironLeft(reserve()) ? Items.IRON_PICKAXE : hard;
    }

    /** The goal still has obsidian to mine, and no diamond or netherite pickaxe of his has more wear left than that and a spare. */
    private boolean savedForObsidian() {
        // Asked on every tick of a cell: worked out once for each block broken.
        if (savedAt != broken) { savedAt = broken; saved = wearSaved(); }
        return saved;
    }

    private boolean wearSaved() {
        int left = 0;
        for (ItemStack stack : tools()) {
            if (stack.is(Items.NETHERITE_PICKAXE) || stack.is(Items.DIAMOND_PICKAXE)) left = Math.max(left, stack.getMaxDamage() - stack.getDamageValue());
        }
        // The goal is looked at only once the wear is this low.
        if (left > CompanionPortalBuild.OBSIDIAN + SPARE_DURABILITY || owner.getServer() == null || owner.getOwnerId() == null) return false;
        var goal = CompanionAgendaData.get(owner.getServer()).active(owner.getOwnerId());
        if (goal == null || !goal.state.outstanding()) return false;
        var book = goal.book();
        var obsidian = book.milestone("stock:obsidian");
        if (obsidian == null) return false;
        CompanionFacts facts = CompanionFacts.of(owner);
        return !obsidian.satisfied(facts, goal.fallback, book.milestones()) && left <= obsidian.count() - facts.carried(Items.OBSIDIAN) + SPARE_DURABILITY;
    }

    /**
     * The wear the iron pickaxe keeps from the rock: what the climb or a diamond in sight set, else {@link #SPARE_DURABILITY} for ore and, out of a pit whose
     * way up begins across a gap, the staircase the climb cuts up from it. Run mobs of seed 20261031 (21.11): the tunnel took the iron pickaxe down to the wear
     * for ore, and the staircase up from the pit, 55 blocks under the surface, wore it out at height 38 with no wood to make another.
     */
    private int reserve() { return ironReserve == KEPT ? SPARE_DURABILITY + CompanionExpeditionClimb.cutWear(w.mine) : ironReserve; }

    /** A diamond or netherite pickaxe with wear left: it digs rock when there is no stone pickaxe, and no iron is kept for ore that it can take instead. */
    Item hardPickaxe() {
        for (ItemStack stack : tools()) {
            if ((stack.is(Items.NETHERITE_PICKAXE) || stack.is(Items.DIAMOND_PICKAXE)) && stack.getDamageValue() < stack.getMaxDamage() - 1) return stack.getItem();
        }
        return null;
    }

    boolean spareIron() { return ironLeft(reserve()); }

    /**
     * Pickaxes he can still dig his way up with: those in the bag (stone, diamond, netherite, iron with any wear, or out of a pit only with the wear of
     * the staircase cut up from it) and the stone ones the bag's materials make.
     */
    int pickaxesLeft() {
        int left = count(Items.STONE_PICKAXE) + CompanionExpeditionSupply.craftable(w);
        if (ironLeft(CompanionExpeditionClimb.cutWear(w.mine))) left++;
        if (hardPickaxe() != null) left++;
        return left;
    }

    /** Rock can be dug without a stone pickaxe: a diamond or netherite one, or an iron one with wear to spare. */
    boolean hasRockTool() { return hardPickaxe() != null || spareIron(); }

    /** An iron pickaxe in the bag with more than {@code reserve} wear left. */
    boolean ironLeft(int reserve) {
        for (ItemStack stack : tools()) {
            if (stack.is(Items.IRON_PICKAXE) && stack.getMaxDamage() - stack.getDamageValue() > reserve) return true;
        }
        return false;
    }

    /** A diamond ore with an open face within {@code radius} of his feet: one he has seen, as the ore search sees it, not through the rock. */
    boolean diamondInSight(ServerLevel level, int radius) {
        BlockPos feet = owner.blockPosition();
        net.minecraft.world.phys.Vec3 eye = owner.getEyePosition();
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-radius, -radius, -radius), feet.offset(radius, radius, radius))) {
            // One under a step of his stairs is left there, so it is no reason to wear the pickaxe.
            if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(BlockTags.DIAMOND_ORES) || w.mine.carriesStand(pos)) continue;
            for (Direction side : Direction.values()) {
                if (CompanionShaftPlan.open(level, pos.relative(side))) {
                    if (CompanionMiningNavigation.visible(owner, eye, pos)) return true;
                    break;
                }
            }
        }
        return false;
    }

    /** The rock is dug with the iron pickaxe down to {@code reserve} wear left, for what only it can still do (a diamond, a plug of his own on the way out). */
    void ironForRock(int reserve) {
        ironForRock = true;
        ironReserve = reserve;
    }

    /** Back to keeping the wear of the iron pickaxe for ore and the way out ({@link #reserve}). */
    void keepIron() {
        ironForRock = false;
        ironReserve = KEPT;
    }

    /** Steps towards the cell with the move control (neighbouring cells of his own mine); true once he stands in it. */
    boolean walkTo(BlockPos to) {
        if (takingUpTemporary(to) || takingOutWeb(to)) return false;
        boolean inside = standsIn(to);
        if (inside && (centred(to) || to.equals(walking) && walkTicks > WALK_PATIENCE / 2)) { walking = null; walkTicks = 0; walked++; return true; }
        if (!to.equals(walking)) { walking = to.immutable(); walkTicks = 0; }
        walkTicks++;
        Vec3 aim = CompanionExpeditionLedge.aim(owner, to);
        if (aim == null) return false;
        owner.getMoveControl().setWantedPosition(aim.x, aim.y, aim.z, 1);
        return false;
    }

    /**
     * A cobweb has no collision shape, so the shaft plan calls its cell open, yet a head in it holds him in mid-jump for good. One in his
     * own column or in the column of the cell he walks into is torn out by hand first. True while that goes on.
     */
    private boolean takingOutWeb(BlockPos to) {
        if (!(owner.level() instanceof ServerLevel level)) return false;
        BlockPos web = webIn(level, to);
        if (web == null) web = webIn(level, owner.blockPosition());
        if (web == null || owner.getEyePosition().distanceTo(web.getCenter()) > CompanionSeal.REACH) return false;
        return w.handOver.takeUp(level, web, "Рву паутину на пути.") == CompanionHandOver.Taking.WORKING;
    }

    private static BlockPos webIn(ServerLevel level, BlockPos stand) {
        for (BlockPos cell : CompanionShaftPlan.column(stand)) if (level.getBlockState(cell).is(Blocks.COBWEB)) return cell;
        return null;
    }

    /** On the ground in the cell, or afloat in the water of it: swimming he bobs a block up and down and is never on the ground. */
    private boolean standsIn(BlockPos to) {
        BlockPos at = owner.blockPosition();
        if (owner.onGround() && at.equals(to)) return true;
        return owner.isInWater() && at.getX() == to.getX() && at.getZ() == to.getZ() && at.getY() >= to.getY() && at.getY() <= to.getY() + 1
                && !owner.level().getFluidState(to).isEmpty();
    }

    /**
     * A temporary block of his own (a creeper block) shutting the column of the cell he is to walk into comes out by hand first, up or
     * down the stairs alike. True while that goes on: with a creeper still near the block he waits, he does not open it onto the creeper.
     */
    private boolean takingUpTemporary(BlockPos to) { return takingUp(to, false); }

    /**
     * The cells of his own way (the record's stairs and tunnels) are open by construction, so a block of a kind he plugs with at the feet or the
     * head of the next one is a block of his, whether the record still remembers it (it keeps sixteen temporary ones) or not; any other block
     * there is not his and stays (see {@link #blocksHisWay}). It comes out with what he has: any pickaxe, the iron one however worn, a shovel,
     * the bare hand last.
     */
    boolean takingUpOnHisWay(BlockPos to) { return takingUp(to, true); }

    private boolean takingUp(BlockPos to, boolean onHisWay) {
        CompanionMineSite mine = w.mine;
        if (mine.temporary().isEmpty() && !onHisWay || !(owner.level() instanceof ServerLevel level)) return false;
        BlockPos shut = null;
        for (BlockPos cell : CompanionShaftPlan.column(to)) {
            if (CompanionShaftPlan.open(level, cell)) continue;
            if (mine.temporary().contains(cell) || onHisWay && blocksHisWay(level, cell, to)) shut = cell;
            if (shut != null || onHisWay) break;
        }
        if (shut == null || owner.getEyePosition().distanceTo(shut.getCenter()) > CompanionSeal.REACH) return false;
        if (!mine.temporary().contains(shut) && !CompanionMiningNavigation.visible(owner, owner.getEyePosition(), shut)) return false;
        long now = level.getGameTime();
        List<net.minecraft.world.entity.monster.Creeper> waiting = level.getEntitiesOfClass(net.minecraft.world.entity.monster.Creeper.class,
                new net.minecraft.world.phys.AABB(shut).inflate(CREEPER_CLEAR), creeper -> creeper.isAlive() && !creeper.isNoAi());
        if (!waiting.isEmpty()) {
            if (!shut.equals(waitAt)) { waitAt = shut.immutable(); waitSince = now; }
            // A creeper in a pocket of his tunnel has nowhere to go (run b2f-s1031b/restart: waited until the work gave up): after a while the
            // block comes out and the creeper is fought, the guard not shutting the way on it again.
            if (now - waitSince < CREEPER_PATIENCE) {
                owner.workStatus("Жду, пока крипер за моим блоком отойдёт.");
                owner.getNavigation().stop();
                return true;
            }
            owner.creeperGuard.leaveOpen(waiting);
        } else waitAt = null;
        CompanionHandOver.Taking taking = w.handOver.takeUp(level, shut, "Убираю свой блок с лестницы.");
        return switch (taking) {
            case WORKING -> true;
            case DONE -> { mine.taken(shut); mine.unsealed(shut); yield true; }
            case FULL -> false;
        };
    }

    /**
     * A solid block of the kind he plugs with at the feet or the head of the cell he is to walk into, with no liquid beside it (that is what
     * a plug may be holding back). A chest, a door or a block of any other kind is somebody else's and stays.
     */
    private static boolean blocksHisWay(ServerLevel level, BlockPos cell, BlockPos to) {
        BlockState state = level.getBlockState(cell);
        if (cell.getY() > to.getY() + 1 || !CompanionSeal.kind(state) || state.hasBlockEntity() || state.getCollisionShape(level, cell).isEmpty()) return false;
        return !holdsLiquid(level, cell);
    }

    /** Water or lava against the block, which taking it out would let through. */
    static boolean holdsLiquid(ServerLevel level, BlockPos cell) {
        for (Direction side : Direction.values()) if (!level.getFluidState(cell.relative(side)).isEmpty()) return true;
        return false;
    }

    double distSqr(BlockPos cell) { return owner.blockPosition().distSqr(cell); }

    /** A block of his own that shuts his way, out with whatever he has, the bare hand last: DONE once it is open, FULL when the bag has no room for the drop, STUCK when it is out of reach or out of sight. */
    Status takeOut(ServerLevel level, BlockPos pos) {
        if (CompanionShaftPlan.open(level, pos)) return done();
        if (level.getBlockState(pos).getDestroySpeed(level, pos) < 0) return stuck("unbreakable");
        if (!pos.equals(cell)) { cell = pos.immutable(); unseen = 0; }
        owner.getLookControl().setLookAt(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        if (owner.getEyePosition().distanceTo(pos.getCenter()) > CompanionSeal.REACH || !CompanionMiningNavigation.visible(owner, owner.getEyePosition(), pos)) {
            w.breaking.reset();
            return ++unseen > UNSEEN_PATIENCE ? stuck("reach") : Status.WORKING;
        }
        return switch (w.handOver.takeUp(level, pos, "Убираю свой блок с дороги.")) {
            case WORKING -> Status.WORKING;
            case CompanionHandOver.Taking.FULL -> Status.FULL;
            case DONE -> done();
        };
    }

    /**
     * {@link #walkTo}, and once the straight push has not brought him into the cell, the way round what blocks it (see
     * {@link CompanionExpeditionApproach}), walked cell by cell. No way found leaves the straight push to run out its patience.
     * A cell two up is over his jump, and no push brings him into it: a blow threw him down a step on the way there (ticket 317). The way is
     * looked for at once from where he landed, on the way round too, once for each such landing.
     */
    boolean reach(BlockPos to) {
        if (!to.equals(reaching)) { reaching = to.immutable(); around = List.of(); aroundIndex = 0; tried = false; lookedFrom = null; }
        BlockPos next = aroundIndex < around.size() ? around.get(aroundIndex) : to, here = owner.blockPosition();
        if (owner.onGround() && next.getY() > here.getY() + 1 && !here.equals(lookedFrom)) { lookedFrom = here; lookAround(to); }
        if (aroundIndex < around.size()) {
            if (!walkTo(around.get(aroundIndex))) return false;
            lookedFrom = null;
            if (++aroundIndex == around.size()) { reaching = null; return true; }
            return false;
        }
        if (walkTo(to)) { reaching = null; return true; }
        if (!tried && walkTicks >= PATH_AFTER) {
            tried = true;
            lookAround(to);
        }
        return false;
    }

    private void lookAround(BlockPos to) {
        List<BlockPos> path = CompanionExpeditionApproach.path((ServerLevel) owner.level(), owner.blockPosition(), to);
        if (path != null && path.size() > 1) { around = path; aroundIndex = 0; }
    }

    boolean walkStuck() { return walkTicks > WALK_PATIENCE; }

    /** One tick of laying a floor block of his own, kept in the record of his plugs. */
    CompanionExpeditionFloor.Outcome lay(CompanionExpeditionFloor floor) {
        CompanionExpeditionFloor.Outcome laid = floor.lay(owner, (ServerLevel) owner.level());
        if (laid == CompanionExpeditionFloor.Outcome.PLACED) w.mine.sealed(floor.cell);
        return laid;
    }

    /** A firm floor under the cell; a cell in an unloaded chunk is not judged. */
    boolean floored(BlockPos cell) {
        var level = owner.level();
        BlockPos floor = cell.below();
        return !level.hasChunkAt(floor) || level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP);
    }

    /** The cell a {@link Status#STUCK} was said for: where it is, what is in it and which of the reasons it was. */
    void diagnoseDig(BlockPos pos) {
        if (!dev.aicompanion.CompanionDiagnostics.enabled()) return;
        var level = owner.level();
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "dig_stuck", "entity", owner.getUUID(), "cell", pos.toShortString(), "block", level.getBlockState(pos),
                "fluid", level.getFluidState(pos), "why", stuckWhy, "cellTicks", cellTicks, "unseen", unseen, "feet", owner.position(), "ground", owner.onGround(),
                "eye", owner.getEyePosition().distanceTo(pos.getCenter()));
    }

    void diagnoseStuck(BlockPos to, int index, int size) {
        if (!dev.aicompanion.CompanionDiagnostics.enabled()) return;
        var level = owner.level();
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "walk_stuck", "entity", owner.getUUID(), "feet", owner.position(), "ground", owner.onGround(),
                "to", to.toShortString(), "cell", index + "/" + size, "below", level.getBlockState(to.below()), "at", level.getBlockState(to), "above", level.getBlockState(to.above()), "above2", level.getBlockState(to.above(2)));
    }

    private boolean centred(BlockPos to) {
        Vec3 centre = Vec3.atBottomCenterOf(to);
        double dx = owner.getX() - centre.x, dz = owner.getZ() - centre.z;
        return dx * dx + dz * dz < CENTRED * CENTRED;
    }

    void reset() {
        flush();
        cell = walking = lastBroken = null;
        savedAt = -1;
        keepIron();
        reaching = null;
        around = List.of();
        minedOre.clear();
        cellTicks = unseen = walkTicks = 0;
        w.breaking.reset();
    }
}
