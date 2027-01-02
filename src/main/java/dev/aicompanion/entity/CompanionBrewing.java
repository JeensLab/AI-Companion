package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.LinkedHashMap;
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
    private static final String SAVED = "Brewing", FOR_PLAYER = "BrewedForPlayer";
    /** Ticks between two hand moves. */
    private static final int PACE = 6;
    /** An ingredient lying in a stand that does not brew for this long: it never will. */
    private static final int STUCK = 100;
    /** «Продолжай» is about a brew broken off no longer ago than this, as of a walk (CompanionCourseMemory). */
    private static final long KEPT = 20L * 60 * 30;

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
    /** What he last saw in each of those slots, and the ingredient the stand had under them: see {@link #look}. */
    private final String[] seen = new String[3];
    private Item under;
    /** How much of it lay on top at the last look: the player may have added some. */
    private int lay;
    /** The game time by which the brew seen in the stand at the last look is over; 0: none was under way. */
    private long ends;
    /** His last tick of the work. A word of the player's in the same game tick comes after the stand has had its own. */
    private long ticked = -1;
    /** Loaded from a save in the middle of the work: taken up again by itself. */
    private boolean reloaded, resuming;

    /** Potions brewed on the player's order and not handed over yet, by kind, whatever became of the order (issue 312). */
    private final int[] forPlayer = new int[CompanionPotion.values().length];

    /** Of the work under way only. */
    private final Map<Item, Integer> fetch = new LinkedHashMap<>();
    private BlockPos opened, source;
    private final CompanionBrewWater water;
    /** When the work was broken off. {@code refused}: «продолжай» was answered why not; the order waits, behind a walk. */
    private long at;
    private boolean refused, turnedDown;
    private CompanionActionResult ending;
    private long nextAt, stuckSince;
    private String note = "";

    CompanionBrewing(CompanionWork w) { this.w = w; water = new CompanionBrewWater(w); }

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
        // A stand in another world or out of reach is not a new order's.
        boolean otherWorld = potion != null && !here.equals(dimension), far = stand != null && !stand.closerThan(c.blockPosition(), CompanionBrewPlaces.STAND_NEAR);
        look(level);
        // The same order given again beside its stand goes on with what is left; else it is a new one, unless «продолжай» asks.
        boolean goesOn = potion == kind && wanted == most && (resuming || !otherWorld && !far && remaining() > 0 && level.getGameTime() - at <= KEPT);
        CompanionPotion before = potion;
        int hadDone = done, hadLost = lost, hadWanted = wanted, hadMine = mine;
        BlockPos hadStand = stand;
        boolean hadOwn = ownStand;
        Item hadPut = put;
        if (goesOn && mine != 0 && (otherWorld || far)) return refuse(otherWorld ? "Стойка с моими склянками осталась в другом мире — там и продолжу."
                : "Стойка с моими склянками далеко, на " + stand.toShortString() + ". Подойди к ней и скажи «" + goOnWords(kind, most) + "».");
        if (mine != 0 && (otherWorld || far)) note += otherWorld ? "Прежние склянки остались в стойке в другом мире. "
                : "Прежние склянки остались в стойке на " + stand.toShortString() + ". ";
        // Bottles of an order broken off are still in its stand: a new order takes that stand over and collects them.
        if (otherWorld || far || stand == null || level.hasChunkAt(stand) && standAt(level) == null || !goesOn && mine == 0 && !ownStand) forgetStand();
        potion = kind; wanted = most; if (!goesOn) done = lost = 0;
        water.begin(goesOn && !otherWorld);
        source = null;
        if (stand == null) stand = CompanionBrewPlaces.freeStand(w, level);
        String refusal = prepare(level);
        if (refusal != null) {
            potion = before; done = hadDone; lost = hadLost; wanted = hadWanted; stand = hadStand; ownStand = hadOwn; mine = hadMine; put = hadPut;
            turnedDown = true;
            return CompanionActionResult.shortage(refusal);
        }
        dimension = here; reloaded = refused = false; ending = null; nextAt = stuckSince = 0;
        return null;
    }

    private CompanionActionResult refuse(String why) {
        turnedDown = true;
        return CompanionActionResult.failed(why);
    }

    // ponytail: one order is remembered. A different one forgets what was left in the old stand; a list of stands if players lose brews so.
    private void forgetStand() { stand = null; ownStand = false; mine = 0; put = null; ends = 0; }

    /** What is wanted and what there is of it, chests counted; fills the list of what to take from chests. Null when all is there. */
    private String prepare(ServerLevel level) {
        CompanionEntity c = w.owner;
        List<ItemStack> bag = new ArrayList<>();
        for (ItemStack stack : w.items.carriedItems()) if (!stack.isEmpty()) bag.add(stack.copy());
        List<ItemStack> all = new ArrayList<>(bag);
        for (BlockPos pos : CompanionBrewPlaces.chests(w, level)) {
            Container chest = CompanionContainers.chestAt(level, pos);
            if (chest != null) for (int slot = 0; slot < chest.getContainerSize(); slot++)
                if (!chest.getItem(slot).isEmpty()) all.add(chest.getItem(slot).copy());
        }
        List<ItemStack> left = new ArrayList<>(all.stream().map(ItemStack::copy).toList());
        List<String> missing = new ArrayList<>();
        // Cells for what the planning itself makes: stacks larger than the need free none.
        left.addAll(java.util.Collections.nCopies(9, ItemStack.EMPTY));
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
        if (toFill() > 0 && water.find(level) == null) missing.add("вода рядом");
        boolean noStand = missing.remove(name(Items.BREWING_STAND));
        if (!missing.isEmpty() || noStand)
            return (missing.isEmpty() ? "Зелье " + potion.genitive + " сварить негде." : "Для зелья " + potion.genitive + " нужны: " + String.join(", ", missing) + ".")
                    + (noStand ? " Свободной стойки рядом нет." : "");
        // Potions do not stack: a cell each at the end. The bottles he carries free theirs on the way into the stand.
        int cells = remaining() + stale(level) - carried(stack -> CompanionPotion.water(stack) || CompanionPotion.awkward(stack));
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
    private int toLoad() {
        return Math.max(0, remaining() - Integer.bitCount(mine) + (w.owner.level() instanceof ServerLevel level ? stale(level) : 0));
    }
    private int toFill() { return Math.max(0, toLoad() - carried(stack -> CompanionPotion.water(stack) || CompanionPotion.awkward(stack))); }

    /** Potions of another kind left in the stand by an order before: his, to be taken out, and no bottles of this one. */
    private int stale(ServerLevel level) {
        BrewingStandBlockEntity brewer = stand == null || !level.hasChunkAt(stand) ? null : standAt(level);
        int count = 0;
        if (brewer != null) for (int slot = 0; slot < 3; slot++) if ((mine & 1 << slot) != 0 && stale(brewer.getItem(slot))) count++;
        return count;
    }

    private boolean stale(ItemStack stack) {
        return bottle(stack) && !CompanionPotion.water(stack) && !CompanionPotion.awkward(stack) && !potion.matches(stack);
    }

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
        // Blaze powder for the fire: only for the brews still to start, one under way has its charge already; one powder gives twenty.
        Item brewing = brewer == null || CompanionBrewPlaces.brewTime(brewer) == 0 ? null : top;
        int starts = (wart && brewing != Items.NETHER_WART ? 1 : 0) + (effect && brewing != potion.ingredient ? 1 : 0);
        if (CompanionBrewPlaces.charges(brewer) < starts) need.merge(Items.BLAZE_POWDER, 1, Integer::sum);
        if (brewer == null && remaining() > 0 && stand == null) need.put(Items.BREWING_STAND, 1);
        return need;
    }

    private BrewingStandBlockEntity standAt(ServerLevel level) {
        return level.getBlockEntity(stand) instanceof BrewingStandBlockEntity brewer ? brewer : null;
    }

    private boolean room(int cells) {
        List<ItemStack> potions = java.util.Collections.nCopies(cells, potion.result());
        // Junk goes a cell at a time (CompanionFreeCell).
        for (int one = 0; one < cells; one++) if (w.owner.freeCell.forDrops(potions)) return true;
        return w.owner.canStoreDrops(potions);
    }

    void tick(ServerLevel level) {
        step(level);
        ticked = level.getGameTime();
    }

    private void step(ServerLevel level) {
        CompanionEntity c = w.owner;
        w.progress.reset();
        if (level.getGameTime() < nextAt) return;
        nextAt = level.getGameTime() + PACE;
        if (opened != null) { w.closeChest(); opened = null; return; }
        if (ending != null) { packUp(level); return; }
        if (stand != null && level.hasChunkAt(stand) && standAt(level) == null) { broken(level); return; }
        look(level);
        // The end of a brew is watched tick by tick: what goes in or out of the stand right after it is the player's.
        if (ends > 0 && ends - level.getGameTime() <= PACE) nextAt = level.getGameTime() + 1;
        if (stale(level) > 0) { clearOut(level); return; }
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
        if (atStand(level)) work(level, standAt(level));
    }

    /** True when he stands at the stand and looks at it; else a step towards it. */
    private boolean atStand(ServerLevel level) {
        CompanionEntity c = w.owner;
        if (!near(level, 3.2)) {
            walk(level, stand, "Иду к зельеварке.", "Не смог подойти к зельеварке на " + stand.toShortString() + ".");
            return false;
        }
        c.getNavigation().stop();
        w.heading = null;
        c.getLookControl().setLookAt(stand.getX() + .5, stand.getY() + .5, stand.getZ() + .5);
        return true;
    }

    /** Within this reach of the stand and in sight of it: nothing goes into or out of it through a wall. */
    private boolean near(ServerLevel level, double reach) {
        return w.owner.distanceToSqr(stand.getCenter()) <= reach * reach && w.items.visibleFrom(level, w.owner.getEyePosition(), stand);
    }

    /** The potions of the order before come out first, one a hand move. */
    private void clearOut(ServerLevel level) {
        if (!atStand(level)) return;
        CompanionEntity c = w.owner;
        BrewingStandBlockEntity brewer = standAt(level);
        for (int slot = 0; slot < 3; slot++) if ((mine & 1 << slot) != 0 && stale(brewer.getItem(slot))) {
            ItemStack out = brewer.getItem(slot);
            if (!c.freeCell.forDrops(List.of(out))) { keepFull(); return; }
            takeOut(level, brewer, slot);
            return;
        }
    }

    private void takeOut(ServerLevel level, BrewingStandBlockEntity brewer, int slot) {
        ItemStack shown = brewer.getItem(slot).copy();
        brewedFor(shown);
        w.owner.storeLoot(brewer.removeItemNoUpdate(slot));
        brewer.setChanged();
        mine &= ~(1 << slot);
        w.owner.animateAction(3, stand, shown);
        sound(level, stand, SoundEvents.BOTTLE_FILL);
    }

    /** A potion out of his brew goes into the bag: the player's till it is handed over. */
    private void brewedFor(ItemStack out) {
        for (CompanionPotion kind : CompanionPotion.values()) if (kind.matches(out)) forPlayer[kind.ordinal()] += out.getCount();
    }

    void handedOver(ItemStack gift) {
        for (CompanionPotion kind : CompanionPotion.values()) if (kind.matches(gift)) forPlayer[kind.ordinal()] = Math.max(0, forPlayer[kind.ordinal()] - gift.getCount());
    }

    /** How many of the kind he still holds for the player. Never more than he has: what left him another way is not his to hand over. */
    int promised(CompanionPotion kind) {
        return forPlayer[kind.ordinal()] = Math.min(forPlayer[kind.ordinal()], held(kind));
    }

    /** Of the kind, in the bag and the hands. */
    int held(CompanionPotion kind) {
        int held = 0;
        for (ItemStack stack : w.owner.companionInventory) if (kind.matches(stack)) held += stack.getCount();
        for (ItemStack stack : List.of(w.owner.getMainHandItem(), w.owner.getOffhandItem())) if (kind.matches(stack)) held += stack.getCount();
        return held;
    }

    /** Walking goes every tick, hand moves every few; a walk taken up anew after a wait has its own time to get there. */
    private void walk(ServerLevel level, BlockPos to, String status, String lostWay) {
        nextAt = 0;
        // No route starts in mid-air: a step or a jump is waited out.
        if (!w.owner.onGround() && !w.owner.isInWater()) return;
        if (!to.equals(w.heading)) { w.heading = to; w.resetApproach(); }
        w.owner.movementIntent(to);
        if (w.approach(level, to, 2.8)) w.owner.workStatus(status); else end(false, lostWay);
    }

    private void fetch(ServerLevel level) {
        CompanionEntity c = w.owner;
        Item item = fetch.keySet().iterator().next();
        // The chest is chosen once, not on every step of the way to it.
        if (source == null || slot(CompanionContainers.chestAt(level, source), item) < 0)
            source = CompanionBrewPlaces.chests(w, level).stream().filter(pos -> slot(CompanionContainers.chestAt(level, pos), item) >= 0)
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
        if (w.crafting.needsWorkbench(id) && w.crafting.approachCraftingTable()) return;
        w.owner.freeCell.forCraft(id, count, w.owner.hasCraftingTableNearby());
        var made = w.owner.craftFromBag(id, count);
        if (!made.success()) end(false, !w.owner.canStoreDrops(List.of(new ItemStack(item, count))) ? "В сумке нет места, чтобы сделать: " + name(item) + "." : item == Items.BREWING_STAND ? "Зельеварки у меня нет, а на новую не хватает материалов."
                : "Не хватает материалов: " + name(item) + ".");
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
        String none = water.givenUp(level);
        if (none != null) { end(false, none); return; }
        if (!c.onGround() && !c.isInWater()) return;
        // Walking goes every tick.
        if (!water.reached(level)) { nextAt = 0; return; }
        BlockPos at = water.at;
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

    /**
     * What of his is still in the stand. A slot of his may hold only what his own bottle held last, or what the stand has brewed of that
     * since. Anything else is the player's: left where it is, never counted, and his bottle is lost to the order.
     * ponytail: a potion of the very same kind as his cannot be told from his.
     */
    private void look(ServerLevel level) {
        if (mine == 0 || stand == null || !level.dimension().location().toString().equals(dimension) || !level.hasChunkAt(stand)) return;
        BrewingStandBlockEntity brewer = standAt(level);
        if (brewer == null) return;
        ItemStack top = brewer.getItem(3);
        int time = CompanionBrewPlaces.brewTime(brewer);
        // The brew he saw has had its time, whatever lies on top by now; or its ingredient no longer lies there whole.
        long now = level.getGameTime() + (ticked == level.getGameTime() ? 1 : 0);
        boolean over = under != null && ends > 0 && now >= ends;
        boolean brewed = under != null && (over || !(top.is(under) && top.getCount() >= lay));
        boolean swapped = false;
        for (int slot = 0; slot < 3; slot++) {
            if ((mine & 1 << slot) == 0) continue;
            ItemStack stack = brewer.getItem(slot);
            String holds = CompanionPotion.inside(stack);
            // Null: a save from before the slots were remembered, any bottle of a brew passes once.
            if (seen[slot] == null ? bottle(stack) : holds.equals(seen[slot]) || brewed && holds.equals(CompanionPotion.brewedFrom(seen[slot], under))) {
                seen[slot] = holds;
                continue;
            }
            mine &= ~(1 << slot);
            // A potion left of the order before was no bottle of this one.
            if (seen[slot] == null || ofThisOrder(seen[slot])) lost++;
            swapped |= !stack.isEmpty();
        }
        // His own ingredient went into that brew, whoever has the bottles now: one lying there is the player's.
        if (over && put == under || mine == 0 && !top.is(put)) put = null;
        // What brews now, for the next look.
        if (!top.isEmpty() && (time > 0 || top.is(under))) { under = top.getItem(); lay = top.getCount(); }
        ends = time > 0 && brews(level, brewer) ? now + time : 0;
        if (swapped) w.owner.autonomySay("Мою склянку в стойке подменили — чужое не трогаю.", false);
    }

    /** The game's own question: with the bottles taken out the stand stops, and the ingredient stays. */
    private static boolean brews(ServerLevel level, BrewingStandBlockEntity brewer) {
        for (int slot = 0; slot < 3; slot++) if (level.potionBrewing().hasMix(brewer.getItem(slot), brewer.getItem(3))) return true;
        return false;
    }

    private boolean ofThisOrder(String inside) {
        return inside.equals(CompanionPotion.inside(potion.result()))
                || inside.equals(Potions.WATER.getRegisteredName()) || inside.equals(Potions.AWKWARD.getRegisteredName());
    }

    /** A bottle of his brew: water, the awkward one or a result. */
    private static boolean bottle(ItemStack stack) {
        if (CompanionPotion.water(stack) || CompanionPotion.awkward(stack)) return true;
        for (CompanionPotion kind : CompanionPotion.values()) if (kind.matches(stack)) return true;
        return false;
    }

    /** One hand move at the stand: fuel, bottles, ingredient, the results. */
    private void work(ServerLevel level, BrewingStandBlockEntity brewer) {
        CompanionEntity c = w.owner;
        boolean water = holds(brewer, CompanionPotion::water), awkward = holds(brewer, CompanionPotion::awkward);
        ItemStack top = brewer.getItem(3);
        // His ingredient is gone, and the bottles it was for have not changed: somebody took it.
        if (put != null && !top.is(put) && CompanionBrewPlaces.brewTime(brewer) == 0 && (put == Items.NETHER_WART ? water : water || awkward)) {
            put = null;
            end(false, "Ингредиент из стойки забрали — варить дальше нечего." + tally());
            return;
        }
        if (remaining() == 0) {
            end(lost == 0, lost == 0 ? "Сварил " + potion.counted(done) + "." : "Мои склянки из стойки забрали или подменили." + tally());
            return;
        }
        // One charge is asked for when a brew is about to start, not sooner.
        if ((water || awkward || toLoad() > 0) && CompanionBrewPlaces.charges(brewer) < 1 && CompanionBrewPlaces.brewTime(brewer) == 0 && carried(stack -> stack.is(Items.BLAZE_POWDER)) > 0) {
            insert(level, brewer, 4, w.items.takeCarried(Items.BLAZE_POWDER, 1));
            return;
        }
        // The ingredient of the order before, not started: out of the way.
        if (put != null && top.is(put) && put != Items.NETHER_WART && put != potion.ingredient && CompanionBrewPlaces.brewTime(brewer) == 0) {
            if (!c.canStoreDrops(List.of(top.copyWithCount(1)))) { keep("Сумка полна: не могу убрать из стойки прежний ингредиент."); return; }
            c.storeLoot(top.split(1));
            brewer.setChanged();
            put = null;
            return;
        }
        // Somebody's thing on top: his bottles stay in the bag.
        if (toLoad() > 0 && !top.isEmpty() && (put == null || !top.is(put))) { end(false, "В стойку положили другое — не трогаю." + tally()); return; }
        if (toLoad() > 0) {
            for (int slot = 0; slot < 3; slot++) if (brewer.getItem(slot).isEmpty()) {
                // The water ones only while the wart is still to go in: an awkward one would otherwise wait for nothing.
                ItemStack next = w.items.takeCarried(CompanionPotion::water, 1);
                if (next.isEmpty()) next = w.items.takeCarried(CompanionPotion::awkward, 1);
                seen[slot] = CompanionPotion.inside(next);
                // Nothing has brewed yet under a bottle just put in.
                if (top.isEmpty()) under = null;
                insert(level, brewer, slot, next);
                mine |= 1 << slot;
                return;
            }
            end(false, "Стойку заняли чужими склянками — доварить не смогу." + tally());
            return;
        }
        if (!top.isEmpty()) {
            if (top.getItem() != put && (put != null || !top.is(Items.NETHER_WART) && !top.is(potion.ingredient))) { end(false, "В стойку положили другое — не трогаю." + tally()); return; }
            if (CompanionBrewPlaces.brewTime(brewer) > 0) { stuckSince = 0; c.workStatus("Варю " + potion.counted(remaining()) + "."); }
            else if (stuckSince == 0) stuckSince = level.getGameTime();
            else if (level.getGameTime() - stuckSince > STUCK) end(false, "Стойка не варит: проверь топливо и ингредиент.");
            return;
        }
        if (water) { put = under = Items.NETHER_WART; lay = 1; insert(level, brewer, 3, w.items.takeCarried(put, 1)); return; }
        if (awkward) { put = under = potion.ingredient; lay = 1; insert(level, brewer, 3, w.items.takeCarried(put, 1)); return; }
        put = null;
        for (int slot = 0; slot < 3; slot++) if ((mine & 1 << slot) != 0) {
            ItemStack out = brewer.getItem(slot);
            // Left in the stand, the order kept: «продолжай» comes back for them.
            if (!c.freeCell.forDrops(List.of(out))) { keepFull(); return; }
            if (potion.matches(out)) done++;
            takeOut(level, brewer, slot);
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

    private void keepFull() { keep("Сумка полна: зелья оставил в стойке. Освободи место и скажи «" + goOnWords(potion, wanted) + "»."); }

    /** What brings him back to the order: «продолжай», unless a long goal is open and takes that word first; then the order said again. */
    private String goOnWords(CompanionPotion kind, int count) {
        var server = w.owner.getServer();
        var owner = w.owner.getOwnerId();
        var goals = server == null ? null : CompanionAgendaData.get(server);
        boolean goal = w.owner.goals().outstanding() || goals != null && (goals.deferred(owner) != null
                || goals.active(owner) != null && goals.active(owner).state.outstanding());
        return goal ? "свари " + kind.counted(count) : "продолжай";
    }

    /** The pack-up of a finished order: the walk to the stand, his things and his own stand back, then the report. */
    private void packUp(ServerLevel level) {
        BrewingStandBlockEntity brewer = stand != null && level.hasChunkAt(stand) ? standAt(level) : null;
        boolean his = brewer != null && (mine != 0 || put != null && brewer.getItem(3).is(put));
        String left = "";
        if (brewer != null && (his || ownStand)) {
            Leaving leaving = settleStand(level, brewer, his);
            if (!leaving.finished()) return;
            left = leaving.note();
        }
        CompanionActionResult result = ending;
        CompanionActionResult.Evidence evidence = new CompanionActionResult.Evidence(w.taskId, ACTION, potion.id, done, w.owner.getUUID(), null, null);
        clear();
        w.finish(new CompanionActionResult(result.success(), result.message() + left).withEvidence(evidence));
    }

    /** What is left of the stand after this tick: the walk or the take goes on, or the order ends with its note. */
    private Leaving settleStand(ServerLevel level, BrewingStandBlockEntity brewer, boolean his) {
        if (!near(level, 3.2) && walkToStand(level)) return Leaving.GOING;
        if (!near(level, 4.5)) return Leaving.done(his ? " До стойки на " + stand.toShortString() + " не дотянуться: мои вещи остались в ней."
                : " Свою зельеварку оставил на " + stand.toShortString() + ".");
        takeBack(level);
        return ownStand ? takeOwnStand(level, brewer) : Leaving.done("");
    }

    /** The walk up to the stand: true while it takes the tick (still in the air, or the way is being walked). */
    private boolean walkToStand(ServerLevel level) {
        CompanionEntity c = w.owner;
        if (!c.onGround() && !c.isInWater()) return true;
        if (!stand.equals(w.heading)) { w.heading = stand; w.resetApproach(); }
        if (!w.approach(level, stand, 2.8)) return false;
        nextAt = 0;
        return true;
    }

    /** His own stand comes back: done with the note why it stays, or the take goes on. */
    private Leaving takeOwnStand(ServerLevel level, BrewingStandBlockEntity brewer) {
        // Breaking it would throw out what is not his to move.
        if (!brewer.isEmpty()) return Leaving.done(" Зельеварку оставил: в ней ещё что-то лежит.");
        if (w.items.carriedItems().stream().noneMatch(stack -> stack.is(net.minecraft.tags.ItemTags.PICKAXES)))
            return Leaving.done(" Зельеварку оставил: без кирки она рассыплется.");
        CompanionHandOver.Taking taking = w.handOver.takeUp(level, stand, "Забираю свою зельеварку.");
        return switch (taking) {
            case WORKING -> { nextAt = 0; yield Leaving.GOING; }
            case FULL -> Leaving.done(" Зельеварку оставил: в сумке нет места.");
            case DONE -> { ownStand = false; nextAt = 0; yield Leaving.GOING; }
        };
    }

    /** The end of the pack-up: still going this tick (a walk, a take), or done with what is left at the stand. */
    private record Leaving(boolean finished, String note) {
        static final Leaving GOING = new Leaving(false, "");
        static Leaving done(String note) { return new Leaving(true, note); }
    }

    /** His bottles and ingredient go back into the bag, what fits. */
    private void takeBack(ServerLevel level) {
        CompanionEntity c = w.owner;
        BrewingStandBlockEntity brewer = standAt(level);
        look(level);
        for (int slot = 0; slot < 4; slot++) {
            ItemStack stack = brewer.getItem(slot);
            boolean his = slot < 3 ? (mine & 1 << slot) != 0 : put != null && stack.is(put);
            if (!his || !c.canStoreDrops(List.of(slot < 3 ? stack : stack.copyWithCount(1)))) continue;
            // Potions taken out this way are brewed all the same: «продолжай» must not brew them again.
            if (slot < 3 && potion.matches(stack)) done++;
            if (slot < 3) brewedFor(stack);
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
        c.claimDrops(level.getEntitiesOfClass(ItemEntity.class, new AABB(stand).inflate(3), drop -> hisDrop(drop.getItem())
                || top != null && drop.getItem().is(top) || own && drop.getItem().is(Items.BREWING_STAND)));
        String report = "Стойку сломали посреди варки — подбираю, что выпало." + tally();
        clear();
        w.finish(false, report);
    }

    /** A bottle that fell out of the broken stand: of what he last saw in his slots. */
    private boolean hisDrop(ItemStack drop) {
        for (int slot = 0; slot < 3; slot++)
            if ((mine & 1 << slot) != 0 && (seen[slot] == null ? bottle(drop) : CompanionPotion.inside(drop).equals(seen[slot]))) return true;
        return false;
    }

    private void clear() {
        potion = null; wanted = done = lost = 0; reloaded = refused = false; water.at = null; ending = null; fetch.clear(); forgetStand();
    }

    // ponytail: «отмена» keeps the order as «стоп» does, so «продолжай» may take it up again; no second kind of stop for one mechanic.
    /** The work ends some other way («стоп», another order): what is his comes out of a stand at hand, the order stays. */
    void cancel() {
        if (w.job != CompanionWork.Job.BREW) return;
        if (potion != null && w.owner.level() instanceof ServerLevel level) {
            at = level.getGameTime();
            if (stand != null && level.hasChunkAt(stand) && standAt(level) != null && near(level, 4.5)) takeBack(level);
        }
        fetch.clear(); ending = null; opened = source = null;
    }

    /** When the brew «продолжай» would take up was broken off; {@code Long.MIN_VALUE} when it gives way to anything else. */
    long brokenAt() {
        return potion == null || w.job == CompanionWork.Job.BREW || refused || !on || w.owner.level().getGameTime() - at > KEPT ? Long.MIN_VALUE : at;
    }

    /**
     * «Продолжай»: the order broken off goes on; null when there is none. One that cannot go on yet says why and is kept, giving way
     * to a walk.
     */
    CompanionActionResult resume() {
        if (potion == null || w.job == CompanionWork.Job.BREW) return null;
        if (w.owner.level().getGameTime() - at > KEPT) { clear(); return null; }
        resuming = true;
        turnedDown = false;
        CompanionActionResult result = w.owner.startWork(ACTION, potion.id, wanted);
        resuming = false;
        if (!result.success() && turnedDown) refused = true;
        return result;
    }

    /** Every tick, one flag: true once, when an order a save was made in the middle of is to be taken up. */
    boolean dueAfterLoad() {
        CompanionEntity c = w.owner;
        if (!reloaded || c.hasActiveWorkOrder() || !c.canWorkNow() || c.getOwnerPlayer() == null) return false;
        reloaded = false;
        return true;
    }

    void save(CompoundTag tag) {
        tag.putIntArray(FOR_PLAYER, forPlayer);
        if (potion == null) return;
        CompoundTag saved = new CompoundTag();
        saved.putString("Potion", potion.id);
        saved.putInt("Wanted", wanted); saved.putInt("Done", done); saved.putInt("Lost", lost); saved.putInt("Mine", mine);
        saved.putString("Dimension", dimension);
        if (stand != null) saved.putLong("Stand", stand.asLong());
        saved.putBoolean("Own", ownStand);
        for (int slot = 0; slot < 3; slot++) if ((mine & 1 << slot) != 0 && seen[slot] != null) saved.putString("Seen" + slot, seen[slot]);
        if (under != null) { saved.putString("Under", BuiltInRegistries.ITEM.getKey(under).toString()); saved.putInt("Lay", lay); saved.putLong("Ends", ends); }
        if (put != null) saved.putString("Put", BuiltInRegistries.ITEM.getKey(put).toString());
        boolean active = w.job == CompanionWork.Job.BREW || reloaded;
        saved.putBoolean("Active", active);
        saved.putBoolean("Refused", refused);
        saved.putLong("At", active ? w.owner.level().getGameTime() : at);
        if (water.at != null) saved.putLong("Water", water.at.asLong());
        tag.put(SAVED, saved);
    }

    void load(CompoundTag tag) {
        clear();
        int[] held = tag.getIntArray(FOR_PLAYER);
        for (int kind = 0; kind < forPlayer.length; kind++) forPlayer[kind] = kind < held.length ? held[kind] : 0;
        CompoundTag saved = tag.getCompound(SAVED);
        potion = CompanionPotion.byId(saved.getString("Potion"));
        if (potion == null) return;
        wanted = saved.getInt("Wanted"); done = saved.getInt("Done"); lost = saved.getInt("Lost"); mine = saved.getInt("Mine");
        dimension = saved.getString("Dimension");
        stand = saved.contains("Stand") ? BlockPos.of(saved.getLong("Stand")) : null;
        ownStand = saved.getBoolean("Own");
        put = saved.contains("Put") ? BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(saved.getString("Put"))) : null;
        for (int slot = 0; slot < 3; slot++) seen[slot] = saved.contains("Seen" + slot) ? saved.getString("Seen" + slot) : null;
        under = saved.contains("Under") ? BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(saved.getString("Under"))) : put;
        lay = saved.contains("Lay") ? saved.getInt("Lay") : 1;
        ends = saved.getLong("Ends");
        reloaded = saved.getBoolean("Active");
        at = saved.getLong("At");
        refused = saved.getBoolean("Refused");
        water.at = saved.contains("Water") ? BlockPos.of(saved.getLong("Water")) : null;
    }
}
