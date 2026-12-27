package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * brew_potions (issue 83): up to three potions in a real brewing stand, which does the brewing itself. He puts real things into its
 * slots by hand and takes the bottles out. A standing free stand, or his own from the bag, taken back afterwards. Materials come from
 * his bag, the chests of the home and his own chests, the glass, melon and powder crafted by the ordinary recipes.
 * The order is kept apart from the work: «стоп» and a reload leave it, «продолжай» and the loaded world go on from what the stand and
 * the bag hold, so nothing is brewed twice.
 */
public final class CompanionBrewing {
    static final String ACTION = "brew_potions";
    private static final String SAVED = "Brewing";
    /** How far a standing stand and water are looked for, how far a chest of his own may be, and ticks between two hand moves. */
    private static final int STAND_NEAR = 24, WATER_NEAR = 16, CHEST_NEAR = 32, HOME_FROM = 64, PACE = 6;
    /** An ingredient lying in a stand that does not brew for this long: it never will. */
    private static final int STUCK = 100;

    private final CompanionWork w;
    private boolean on = true;

    /** The order, kept until it is over. Null: none. */
    private CompanionPotion potion;
    private int wanted, done, lost;
    private BlockPos stand;
    private String dimension = "";
    private boolean ownStand;
    /** Which of the three bottle slots hold bottles he put there, and what he put on top. */
    private int mine;
    private Item put;
    /** Loaded from a save in the middle of the work: taken up again by itself. */
    private boolean reloaded, resuming;

    /** Of the work under way only. */
    private final Map<Item, Integer> fetch = new LinkedHashMap<>();
    private BlockPos water, opened, source;
    private CompanionActionResult ending;
    private long nextAt, stuckSince;
    private String note = "";

    CompanionBrewing(CompanionWork w) { this.w = w; }

    public static void setOn(CompanionEntity companion, boolean on) { companion.work.brewing.on = on; }

    String note() { return note; }
    String jobName() { return potion == null ? "варку зелий" : "варку зелий " + potion.genitive + " (" + done + " из " + wanted + ")"; }

    /** null when the work may start, else why not: everything missing is said at once, before anything is spent. */
    CompanionActionResult begin(String item, int count) {
        CompanionEntity c = w.owner;
        if (!(c.level() instanceof ServerLevel level)) return CompanionActionResult.failed("Не могу без загруженного мира.");
        if (!on) return CompanionActionResult.failed("Варка зелий у меня выключена в настройках.");
        CompanionPotion kind = CompanionPotion.byId(item);
        if (kind == null) return CompanionActionResult.failed(CompanionPotion.ONLY);
        if (count < 1) return CompanionActionResult.failed("Сколько зелий сварить — от одного до трёх.");
        int most = Math.min(count, CompanionPotion.MAX);
        note = count > most ? "За раз варю не больше трёх — сварю три. " : "";
        String here = level.dimension().location().toString();
        // The same order given again goes on with what is left of it; one with nothing left is a new order, unless «продолжай» asks.
        boolean goesOn = potion == kind && wanted == most && here.equals(dimension) && (resuming || remaining() > 0);
        // Bottles of an order broken off are still in its stand: a new order takes that stand over and collects them.
        if (!here.equals(dimension) || stand == null || level.hasChunkAt(stand) && standAt(level) == null || !goesOn && mine == 0 && !ownStand) forgetStand();
        CompanionPotion before = potion;
        int hadDone = done, hadLost = lost, hadWanted = wanted;
        potion = kind; wanted = most; if (!goesOn) done = lost = 0;
        BlockPos oldStand = stand;
        if (stand == null) stand = freeStand(level);
        String refusal = prepare(level);
        if (refusal != null) {
            potion = before; done = hadDone; lost = hadLost; wanted = hadWanted; stand = oldStand;
            return CompanionActionResult.shortage(refusal);
        }
        dimension = here; reloaded = false; water = source = null; ending = null; nextAt = stuckSince = 0;
        return null;
    }

    // ponytail: one order is remembered. A different one forgets what was left in the old stand; a list of stands if players lose brews so.
    private void forgetStand() { stand = null; ownStand = false; mine = 0; put = null; }

    /** What is wanted and what there is of it, chests counted; fills the list of what to take from chests. Null when all is there. */
    private String prepare(ServerLevel level) {
        CompanionEntity c = w.owner;
        List<ItemStack> bag = new ArrayList<>();
        for (ItemStack stack : w.items.carriedItems()) if (!stack.isEmpty()) bag.add(stack.copy());
        List<ItemStack> all = new ArrayList<>(bag);
        for (BlockPos pos : chests(level)) {
            Container chest = CompanionContainers.chestAt(level, pos);
            if (chest != null) for (int slot = 0; slot < chest.getContainerSize(); slot++)
                if (!chest.getItem(slot).isEmpty()) all.add(chest.getItem(slot).copy());
        }
        List<ItemStack> left = new ArrayList<>(all.stream().map(ItemStack::copy).toList());
        List<String> missing = new ArrayList<>();
        boolean bench = c.hasCraftingTableNearby() || c.hasKnownCraftingTableWithin(CompanionWork.BENCH_TRIP);
        for (var entry : need(level).entrySet()) for (int one = 0; one < entry.getValue(); one++) {
            if (take(left, entry.getKey())) continue;
            var plan = CompanionCrafting.plan(level, left, BuiltInRegistries.ITEM.getKey(entry.getKey()).toString(), 1, bench);
            if (plan.success()) {
                left = new ArrayList<>(plan.inventory().stream().map(ItemStack::copy).toList());
                if (take(left, entry.getKey())) continue;
            }
            String name = name(entry.getKey());
            if (!missing.contains(name)) missing.add(name);
        }
        if (toFill() > 0 && waterNear(level) == null) missing.add("вода рядом");
        boolean noStand = missing.remove(name(Items.BREWING_STAND));
        if (!missing.isEmpty() || noStand)
            return (missing.isEmpty() ? "Зелье " + potion.genitive + " сварить негде." : "Для зелья " + potion.genitive + " нужны: " + String.join(", ", missing) + ".")
                    + (noStand ? " Свободной стойки рядом нет." : "");
        // Potions do not stack: a cell each at the end. The bottles he carries free theirs on the way into the stand.
        int cells = remaining() - carried(stack -> CompanionPotion.water(stack) || CompanionPotion.awkward(stack));
        if (cells > 0 && !room(cells)) return "В сумке нет места: под зелья нужно свободных ячеек — " + remaining() + ".";
        fetch.clear();
        for (ItemStack stack : all) {
            Item item = stack.getItem();
            if (item == Items.POTION || fetch.containsKey(item)) continue;
            int used = count(all, item) - count(left, item), from = used - count(bag, item);
            if (from > 0) fetch.put(item, from);
        }
        return null;
    }

    private static String name(Item item) {
        for (CompanionPotion kind : CompanionPotion.values()) if (item == kind.ingredient) return kind.ingredientName;
        return item == Items.NETHER_WART ? "адский нарост" : item == Items.GLASS_BOTTLE ? "склянки или стекло"
                : item == Items.BREWING_STAND ? "зельеварка" : CompanionWork.itemName(item);
    }

    private static int count(List<ItemStack> stacks, Item item) {
        return stacks.stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private static boolean take(List<ItemStack> stacks, Item item) {
        for (ItemStack stack : stacks) if (stack.is(item)) { stack.shrink(1); return true; }
        return false;
    }

    private int carried(java.util.function.Predicate<ItemStack> wanted) {
        return w.items.carriedItems().stream().filter(wanted).mapToInt(ItemStack::getCount).sum();
    }

    private int remaining() { return Math.max(0, wanted - done - lost); }
    /** Bottles still to put into the stand, and how many of them still to fill. */
    private int toLoad() { return Math.max(0, remaining() - Integer.bitCount(mine)); }
    private int toFill() { return Math.max(0, toLoad() - carried(stack -> CompanionPotion.water(stack) || CompanionPotion.awkward(stack))); }

    /** What the rest of the order still has to have in the bag, from what the stand and the bag hold now; composite things first. */
    private Map<Item, Integer> need(ServerLevel level) {
        BrewingStandBlockEntity brewer = stand == null || !level.hasChunkAt(stand) ? null : standAt(level);
        boolean wart = toLoad() > carried(CompanionPotion::awkward), effect = toLoad() > 0;
        if (brewer != null) for (int slot = 0; slot < 3; slot++) if ((mine & 1 << slot) != 0) {
            wart |= CompanionPotion.water(brewer.getItem(slot));
            effect |= CompanionPotion.water(brewer.getItem(slot)) || CompanionPotion.awkward(brewer.getItem(slot));
        }
        Item top = brewer == null ? null : brewer.getItem(3).getItem();
        Map<Item, Integer> need = new LinkedHashMap<>();
        if (toFill() > 0) need.put(Items.GLASS_BOTTLE, toFill());
        if (wart && top != Items.NETHER_WART) need.put(Items.NETHER_WART, 1);
        if (effect && top != potion.ingredient) need.merge(potion.ingredient, 1, Integer::sum);
        // Blaze powder for the fire: one gives twenty brews; a stand with a charge or two left, or with powder in it, needs none.
        if ((wart || effect) && (brewer == null || fuel(brewer) < 2 && brewer.getItem(4).isEmpty())) need.merge(Items.BLAZE_POWDER, 1, Integer::sum);
        if (brewer == null && remaining() > 0 && stand == null) need.put(Items.BREWING_STAND, 1);
        return need;
    }

    /** The chests of the home and those he set down himself; no other chest of the player's is opened for this. */
    private List<BlockPos> chests(ServerLevel level) {
        CompanionEntity c = w.owner;
        var found = new LinkedHashSet<BlockPos>();
        var home = c.places.home();
        if (home != null && !home.guessed() && home.pos().closerThan(c.blockPosition(), HOME_FROM)) {
            w.chests.homePos = home.pos();
            for (BlockPos pos : w.chests.blockEntitiesNear(level, home.pos(), CompanionHomeTrip.HOME_RADIUS))
                if (CompanionHaulHome.ofTheHome(w, pos)) found.add(pos.immutable());
        }
        for (BlockPos pos : c.placedByMe("minecraft:chest")) if (pos.closerThan(c.blockPosition(), CHEST_NEAR)) found.add(pos);
        // A double chest is one: its other half is left out.
        found.removeIf(pos -> {
            if (!level.hasChunkAt(pos) || CompanionContainers.chestAt(level, pos) == null) return true;
            var state = level.getBlockState(pos);
            return state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) == ChestType.RIGHT
                    && found.contains(pos.relative(ChestBlock.getConnectedDirection(state)));
        });
        return new ArrayList<>(found);
    }

    private BrewingStandBlockEntity standAt(ServerLevel level) {
        return level.getBlockEntity(stand) instanceof BrewingStandBlockEntity brewer ? brewer : null;
    }

    private static int fuel(BrewingStandBlockEntity brewer) { return brewer.saveWithoutMetadata(brewer.getLevel().registryAccess()).getByte("Fuel"); }
    private static int brewTime(BrewingStandBlockEntity brewer) { return brewer.saveWithoutMetadata(brewer.getLevel().registryAccess()).getShort("BrewTime"); }

    /** The nearest stand with nobody's bottles, ingredient or brew in it, by the block entities of the loaded chunks about him. */
    private BlockPos freeStand(ServerLevel level) {
        BlockPos from = w.owner.blockPosition(), found = null;
        for (int x = from.getX() - STAND_NEAR >> 4; x <= from.getX() + STAND_NEAR >> 4; x++)
            for (int z = from.getZ() - STAND_NEAR >> 4; z <= from.getZ() + STAND_NEAR >> 4; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (var entry : chunk.getBlockEntities().entrySet()) {
                    BlockPos pos = entry.getKey();
                    if (!(entry.getValue() instanceof BrewingStandBlockEntity brewer) || !pos.closerThan(from, STAND_NEAR)
                            || found != null && pos.distSqr(from) >= found.distSqr(from)) continue;
                    boolean free = brewTime(brewer) == 0 && (brewer.getItem(4).isEmpty() || fuel(brewer) >= 2);
                    for (int slot = 0; slot < 4; slot++) free &= brewer.getItem(slot).isEmpty();
                    if (free) found = pos.immutable();
                }
            }
        return found;
    }

    // ponytail: open water only, not a filled cauldron; add it when a player with a cauldron and no water asks.
    /** A source of water with no solid block over it: a bottle takes nothing from it. Looked for once, not each tick. */
    private BlockPos waterNear(ServerLevel level) {
        if (water == null || !isWater(level, water))
            water = BlockPos.findClosestMatch(w.owner.blockPosition(), WATER_NEAR, 6, pos -> isWater(level, pos)).map(BlockPos::immutable).orElse(null);
        return water;
    }

    private static boolean isWater(ServerLevel level, BlockPos pos) {
        var fluid = level.getFluidState(pos);
        return fluid.isSource() && fluid.is(FluidTags.WATER) && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
    }

    private boolean room(int cells) {
        List<ItemStack> potions = java.util.Collections.nCopies(cells, potion.result());
        // Junk goes a cell at a time (CompanionFreeCell).
        for (int one = 0; one < cells; one++) if (w.owner.freeCell.forDrops(potions)) return true;
        return w.owner.canStoreDrops(potions);
    }

    void tick(ServerLevel level) {
        CompanionEntity c = w.owner;
        w.progress.reset();
        if (level.getGameTime() < nextAt) return;
        nextAt = level.getGameTime() + PACE;
        if (opened != null) { w.closeChest(); opened = null; return; }
        if (ending != null) { packUp(level); return; }
        if (stand != null && level.hasChunkAt(stand) && standAt(level) == null) { broken(level); return; }
        if (!fetch.isEmpty()) { fetch(level); return; }
        for (var entry : need(level).entrySet()) {
            if (carried(stack -> stack.is(entry.getKey())) >= entry.getValue()) continue;
            craft(level, entry.getKey(), entry.getValue() - carried(stack -> stack.is(entry.getKey())));
            return;
        }
        if (stand == null) {
            if (remaining() == 0) end(true, "Сварил " + potion.counted(done) + "."); else setDown(level);
            return;
        }
        if (toFill() > 0) { fill(level); return; }
        if (!c.onGround() && !c.isInWater()) return;
        if (c.distanceToSqr(stand.getCenter()) > 3.2 * 3.2 || !w.items.visibleFrom(level, c.getEyePosition(), stand)) {
            walk(level, stand, "Иду к зельеварке.", "Не смог подойти к зельеварке на " + stand.toShortString() + ".");
            return;
        }
        c.getNavigation().stop();
        w.heading = null;
        c.getLookControl().setLookAt(stand.getX() + .5, stand.getY() + .5, stand.getZ() + .5);
        work(level, standAt(level));
    }

    /** Walking goes every tick, hand moves every few; a walk taken up anew after a wait has its own time to get there. */
    private void walk(ServerLevel level, BlockPos to, String status, String lostWay) {
        nextAt = 0;
        if (!to.equals(w.heading)) { w.heading = to; w.resetApproach(); }
        w.owner.movementIntent(to);
        if (w.approach(level, to, 2.8)) w.owner.workStatus(status); else end(false, lostWay);
    }

    private void fetch(ServerLevel level) {
        CompanionEntity c = w.owner;
        Item item = fetch.keySet().iterator().next();
        // The chest is chosen once, not on every step of the way to it.
        if (source == null || slot(CompanionContainers.chestAt(level, source), item) < 0)
            source = chests(level).stream().filter(pos -> slot(CompanionContainers.chestAt(level, pos), item) >= 0)
                    .min(java.util.Comparator.comparingDouble(pos -> pos.distSqr(c.blockPosition()))).orElse(null);
        BlockPos at = source;
        if (at == null) { end(false, "Из сундука пропало: " + name(item) + "."); return; }
        if (c.distanceToSqr(at.getCenter()) > 3.2 * 3.2 || !w.items.visibleFrom(level, c.getEyePosition(), at)) {
            walk(level, at, "Иду к сундуку за материалами.", "Не смог подойти к сундуку на " + at.toShortString() + ".");
            return;
        }
        c.getNavigation().stop();
        w.heading = null;
        Container chest = CompanionContainers.chestAt(level, at);
        w.openedChest = opened = at; w.animateChest(level, at, 1); CompanionContainers.playOpen(level, at);
        int slot = slot(chest, item);
        ItemStack stack = chest.getItem(slot), offered = stack.copyWithCount(Math.min(stack.getCount(), fetch.get(item)));
        int asked = offered.getCount();
        c.storeLoot(offered);
        int moved = asked - offered.getCount();
        if (moved == 0) { end(false, "В сумке нет места для материалов."); return; }
        stack.shrink(moved); chest.setItem(slot, stack.isEmpty() ? ItemStack.EMPTY : stack); chest.setChanged();
        c.animateAction(3, at, new ItemStack(item));
        fetch.merge(item, -moved, (had, less) -> had + less > 0 ? had + less : null);
        nextAt = level.getGameTime() + 2 * PACE;
    }

    private static int slot(Container chest, Item item) {
        if (chest != null) for (int slot = 0; slot < chest.getContainerSize(); slot++) if (chest.getItem(slot).is(item)) return slot;
        return -1;
    }

    private void craft(ServerLevel level, Item item, int count) {
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        if (item == Items.BREWING_STAND) { end(false, "Зельеварки у меня больше нет."); return; }
        if (w.crafting.needsWorkbench(id) && w.crafting.approachCraftingTable()) return;
        w.owner.freeCell.forCraft(id, count, w.owner.hasCraftingTableNearby());
        var made = w.owner.craftFromBag(id, count);
        if (!made.success()) end(false, "Не хватает материалов: " + name(item) + ".");
    }

    private void setDown(ServerLevel level) {
        CompanionEntity c = w.owner;
        BlockPos at = c.placement.findPlacementPosition(level, Blocks.BREWING_STAND, c.blockPosition(), pos -> true);
        if (at == null) { end(false, "Зельеварка у меня есть, а поставить её рядом некуда."); return; }
        ItemStack item = w.items.takeCarried(Items.BREWING_STAND, 1);
        level.setBlock(at, Blocks.BREWING_STAND.defaultBlockState(), 3);
        c.rememberPlaced(at);
        c.animateAction(1, at, item);
        c.refreshInventorySummary();
        sound(level, at, Blocks.BREWING_STAND.defaultBlockState().getSoundType().getPlaceSound());
        stand = at; ownStand = true;
        c.workStatus("Поставил свою зельеварку.");
    }

    private void fill(ServerLevel level) {
        CompanionEntity c = w.owner;
        BlockPos at = waterNear(level);
        if (at == null) { end(false, "Воды рядом не нашёл."); return; }
        if (!c.onGround() && !c.isInWater()) return;
        if (c.distanceToSqr(at.getCenter()) > 3.5 * 3.5) { walk(level, at, "Иду к воде набрать склянки.", "Не смог подойти к воде на " + at.toShortString() + "."); return; }
        c.getNavigation().stop();
        w.heading = null;
        ItemStack bottle = w.items.takeCarried(Items.GLASS_BOTTLE, 1);
        ItemStack filled = PotionContents.createItemStack(Items.POTION, Potions.WATER);
        if (!w.owner.freeCell.forDrops(List.of(filled))) { c.storeLoot(bottle); end(false, "В сумке нет места для склянки с водой."); return; }
        c.storeLoot(filled);
        c.animateAction(3, at, new ItemStack(Items.GLASS_BOTTLE));
        sound(level, at, SoundEvents.BOTTLE_FILL);
    }

    private static void sound(ServerLevel level, BlockPos at, SoundEvent sound) { level.playSound(null, at, sound, SoundSource.BLOCKS, .7F, 1F); }

    /** A bottle of his brew: water, the awkward one or a result. Anything else in his slot is not his any more. */
    private static boolean bottle(ItemStack stack) {
        if (CompanionPotion.water(stack) || CompanionPotion.awkward(stack)) return true;
        for (CompanionPotion kind : CompanionPotion.values()) if (kind.matches(stack)) return true;
        return false;
    }

    /** One hand move at the stand: what was taken meanwhile is noticed first, then fuel, bottles, ingredient, the results. */
    private void work(ServerLevel level, BrewingStandBlockEntity brewer) {
        CompanionEntity c = w.owner;
        for (int slot = 0; slot < 3; slot++) if ((mine & 1 << slot) != 0 && !bottle(brewer.getItem(slot))) { mine &= ~(1 << slot); lost++; }
        boolean water = holds(brewer, CompanionPotion::water), awkward = holds(brewer, CompanionPotion::awkward);
        ItemStack top = brewer.getItem(3);
        // His ingredient is gone, and the bottles it was for have not changed: somebody took it.
        if (put != null && !top.is(put) && brewTime(brewer) == 0 && (put == Items.NETHER_WART ? water : water || awkward)) {
            put = null;
            end(false, "Ингредиент из стойки забрали — варить дальше нечего." + tally());
            return;
        }
        if (remaining() == 0) {
            end(lost == 0, lost == 0 ? "Сварил " + potion.counted(done) + "." : "Зелья из стойки забрали." + tally());
            return;
        }
        if ((water || awkward || toLoad() > 0) && fuel(brewer) < 2 && brewer.getItem(4).isEmpty() && brewTime(brewer) == 0
                && carried(stack -> stack.is(Items.BLAZE_POWDER)) > (potion.ingredient == Items.BLAZE_POWDER && !top.is(Items.BLAZE_POWDER) ? 1 : 0)) {
            insert(level, brewer, 4, w.items.takeCarried(Items.BLAZE_POWDER, 1));
            return;
        }
        if (toLoad() > 0) {
            for (int slot = 0; slot < 3; slot++) if (brewer.getItem(slot).isEmpty()) {
                // The water ones only while the wart is still to go in: an awkward one would otherwise wait for nothing.
                ItemStack next = w.items.takeCarried(CompanionPotion::water, 1);
                if (next.isEmpty()) next = w.items.takeCarried(CompanionPotion::awkward, 1);
                insert(level, brewer, slot, next);
                mine |= 1 << slot;
                return;
            }
            end(false, "Стойку заняли чужими склянками — доварить не смогу." + tally());
            return;
        }
        if (!top.isEmpty()) {
            if (top.getItem() != put && (put != null || !top.is(Items.NETHER_WART) && !top.is(potion.ingredient))) { end(false, "В стойку положили другое — не трогаю." + tally()); return; }
            if (brewTime(brewer) > 0) { stuckSince = 0; c.workStatus("Варю " + potion.counted(remaining()) + "."); }
            else if (stuckSince == 0) stuckSince = level.getGameTime();
            else if (level.getGameTime() - stuckSince > STUCK) end(false, "Стойка не варит: проверь топливо и ингредиент.");
            return;
        }
        if (water) { put = Items.NETHER_WART; insert(level, brewer, 3, w.items.takeCarried(put, 1)); return; }
        if (awkward) { put = potion.ingredient; insert(level, brewer, 3, w.items.takeCarried(put, 1)); return; }
        put = null;
        for (int slot = 0; slot < 3; slot++) if ((mine & 1 << slot) != 0) {
            ItemStack out = brewer.getItem(slot);
            // Left in the stand, the order kept: «продолжай» comes back for them.
            if (!c.freeCell.forDrops(List.of(out))) { keep("Сумка полна: зелья оставил в стойке. Освободи место и скажи «продолжай»."); return; }
            if (potion.matches(out)) done++;
            ItemStack shown = out.copy();
            c.storeLoot(brewer.removeItemNoUpdate(slot));
            brewer.setChanged();
            mine &= ~(1 << slot);
            c.animateAction(3, stand, shown);
            sound(level, stand, SoundEvents.BOTTLE_FILL);
            return;
        }
    }

    private boolean holds(BrewingStandBlockEntity brewer, java.util.function.Predicate<ItemStack> wanted) {
        for (int slot = 0; slot < 3; slot++) if ((mine & 1 << slot) != 0 && wanted.test(brewer.getItem(slot))) return true;
        return false;
    }

    private void insert(ServerLevel level, BrewingStandBlockEntity brewer, int slot, ItemStack stack) {
        if (stack.isEmpty()) { end(false, "Пропало из сумки то, что нужно положить в стойку."); return; }
        ItemStack shown = stack.copy();
        brewer.setItem(slot, stack);
        brewer.setChanged();
        w.owner.animateAction(3, stand, shown);
        w.owner.refreshInventorySummary();
        sound(level, stand, SoundEvents.ITEM_FRAME_ADD_ITEM);
    }

    private String tally() { return " Сварил " + done + " из " + wanted + "."; }

    /** The end of the order: his things out of the stand, his own stand taken back, then the report. */
    private void end(boolean success, String message) {
        ending = new CompanionActionResult(success, message);
        fetch.clear();
    }

    private void keep(String message) { w.finish(false, message); }

    private void packUp(ServerLevel level) {
        CompanionEntity c = w.owner;
        boolean standing = stand != null && level.hasChunkAt(stand) && standAt(level) != null;
        String left = "";
        if (standing) takeBack(level);
        if (standing && ownStand) {
            if (w.items.carriedItems().stream().noneMatch(stack -> stack.is(net.minecraft.tags.ItemTags.PICKAXES)))
                left = " Зельеварку оставил: без кирки она рассыплется.";
            else {
                if (c.distanceToSqr(stand.getCenter()) > 3.2 * 3.2) {
                    if (!stand.equals(w.heading)) { w.heading = stand; w.resetApproach(); }
                    if (w.approach(level, stand, 2.8)) { nextAt = 0; return; }
                    left = " Свою зельеварку оставил на " + stand.toShortString() + ".";
                } else {
                    CompanionHandOver.Taking taking = w.handOver.takeUp(level, stand, "Забираю свою зельеварку.");
                    switch (taking) {
                        case WORKING -> { nextAt = 0; return; }
                        case FULL -> left = " Зельеварку оставил: в сумке нет места.";
                        case DONE -> { ownStand = false; nextAt = 0; return; }
                    }
                }
            }
        }
        CompanionActionResult result = ending;
        CompanionActionResult.Evidence evidence = new CompanionActionResult.Evidence(w.taskId, ACTION, potion.id, done, c.getUUID(), null, null);
        clear();
        w.finish(new CompanionActionResult(result.success(), result.message() + left).withEvidence(evidence));
    }

    /** His bottles and ingredient go back into the bag, what fits. */
    private void takeBack(ServerLevel level) {
        CompanionEntity c = w.owner;
        BrewingStandBlockEntity brewer = standAt(level);
        for (int slot = 0; slot < 4; slot++) {
            ItemStack stack = brewer.getItem(slot);
            boolean his = slot < 3 ? (mine & 1 << slot) != 0 && bottle(stack) : put != null && stack.is(put);
            if (!his || !c.canStoreDrops(List.of(slot < 3 ? stack : stack.copyWithCount(1)))) continue;
            // Potions taken out this way are brewed all the same: «продолжай» must not brew them again.
            if (slot < 3 && potion.matches(stack)) done++;
            // Of a stack on top only the one he put is his.
            c.storeLoot(slot < 3 ? brewer.removeItemNoUpdate(slot) : stack.split(1));
            if (slot < 3) mine &= ~(1 << slot); else put = null;
            brewer.setChanged();
        }
    }

    /** The stand is gone with what was in it: that lies about, and is his to pick up. */
    private void broken(ServerLevel level) {
        CompanionEntity c = w.owner;
        Item top = put;
        boolean own = ownStand;
        c.claimDrops(level.getEntitiesOfClass(ItemEntity.class, new AABB(stand).inflate(3), drop -> mine != 0 && bottle(drop.getItem())
                || top != null && drop.getItem().is(top) || own && drop.getItem().is(Items.BREWING_STAND)));
        String report = "Стойку сломали посреди варки — подбираю, что выпало." + tally();
        clear();
        w.finish(false, report);
    }

    private void clear() {
        potion = null; wanted = done = lost = 0; reloaded = false; ending = null; fetch.clear(); forgetStand();
    }

    // ponytail: «отмена» keeps the order as «стоп» does, so «продолжай» may take it up again; no second kind of stop for one mechanic.
    /** The work ends some other way («стоп», another order): what is his comes out of a stand at hand, the order stays. */
    void cancel() {
        if (w.job != CompanionWork.Job.BREW) return;
        if (potion != null && stand != null && w.owner.level() instanceof ServerLevel level && level.hasChunkAt(stand)
                && w.owner.distanceToSqr(stand.getCenter()) <= 4.5 * 4.5 && standAt(level) != null) takeBack(level);
        fetch.clear(); ending = null; opened = source = null;
    }

    /** «Продолжай»: the order broken off goes on; null when there is none. */
    CompanionActionResult resume() {
        if (potion == null || w.job == CompanionWork.Job.BREW) return null;
        resuming = true;
        CompanionActionResult result = w.owner.startWork(ACTION, potion.id, wanted);
        resuming = false;
        return result;
    }

    /** Every tick, one flag: an order a save was made in the middle of is taken up once he can work. */
    void afterLoad() {
        CompanionEntity c = w.owner;
        if (!reloaded || c.hasActiveWorkOrder() || !c.canWorkNow() || c.getOwnerPlayer() == null) return;
        reloaded = false;
        CompanionActionResult result = resume();
        if (result != null) c.autonomySay(result.success() ? "Продолжаю варить зелья." : result.message(), false);
    }

    void save(CompoundTag tag) {
        if (potion == null) return;
        CompoundTag saved = new CompoundTag();
        saved.putString("Potion", potion.id);
        saved.putInt("Wanted", wanted); saved.putInt("Done", done); saved.putInt("Lost", lost); saved.putInt("Mine", mine);
        saved.putString("Dimension", dimension);
        if (stand != null) saved.putLong("Stand", stand.asLong());
        saved.putBoolean("Own", ownStand);
        if (put != null) saved.putString("Put", BuiltInRegistries.ITEM.getKey(put).toString());
        saved.putBoolean("Active", w.job == CompanionWork.Job.BREW || reloaded);
        tag.put(SAVED, saved);
    }

    void load(CompoundTag tag) {
        clear();
        CompoundTag saved = tag.getCompound(SAVED);
        potion = CompanionPotion.byId(saved.getString("Potion"));
        if (potion == null) return;
        wanted = saved.getInt("Wanted"); done = saved.getInt("Done"); lost = saved.getInt("Lost"); mine = saved.getInt("Mine");
        dimension = saved.getString("Dimension");
        stand = saved.contains("Stand") ? BlockPos.of(saved.getLong("Stand")) : null;
        ownStand = saved.getBoolean("Own");
        put = saved.contains("Put") ? BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(saved.getString("Put"))) : null;
        reloaded = saved.getBoolean("Active");
    }
}
