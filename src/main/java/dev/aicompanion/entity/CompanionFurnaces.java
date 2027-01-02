package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class CompanionFurnaces {
    private static final int FAR_LOT = 24;
    /** Time on top of the cooking itself for walking to the furnace, loading it and taking the product out. */
    static final int SERVICE_ALLOWANCE_TICKS = 20 * 120;
    final CompanionWork w;
    /** Planks sawn for the fires of this order, and the logs of the raw kind among what was sawn. Not saved: after a reload the plain choice of fuel stands. */
    private final Set<Item> sawn = new HashSet<>();
    private int sawnRaw;

    CompanionFurnaces(CompanionWork w) { this.w = w; }

    /** A smelt that is a stage of another work (the glass of a building): the same furnaces, started afresh. */
    void begin(CompanionSmelting.Recipe recipe, int count) {
        w.smelt = recipe; w.smeltCount = w.requestedCount = count;
        w.whole = w.smeltAll = w.mixedMeat = w.lastRound = w.ownChain = w.ironPrep = false;
        w.mixedCooked = w.mixedKinds = w.tookEarlier = w.goneEarlier = w.burntEarlier = 0;
        w.mixedInputs.clear(); clear(); forgetSawn();
        w.craftAttempts = 0; w.phase = CompanionWork.Phase.FURNACE; w.resetTarget();
    }
    void forgetSawn() { sawn.clear(); sawnRaw = 0; }
    /** Forgets the furnaces taken; what stands in them stays there. */
    void clear() {
        w.lots.clear(); w.triedFurnaces.clear(); w.heading = w.furnaceRoom = null;
        w.ownFurnaceFailed = w.furnacesShort = w.smokerTried = false; w.furnacesPlaced = 0; w.benchClimbs = w.benchCutWait = 0; w.benchCutRescues = -1;
    }

    String furnaceNote() {
        // Smelting as its own order or as the iron step of a tool: either way the furnaces are ours.
        // «Всё» cut short also says how far it got; finishSmelt drops the flag once its own report has said it.
        String count = w.job == CompanionWork.Job.SMELT && w.whole ? tally() : "";
        return CompanionFurnaceReader.note(w.lots) + (count.isEmpty() ? "" : " " + count);
    }
    /** «Всё», every round together: what is smelt of the raw material there was, and what is left of it in the bag and the furnaces. */
    private String tally() {
        if (!(w.owner.level() instanceof ServerLevel level)) return "";
        int per = w.smelt.result().getCount(), done = (w.mixedCooked + w.tookEarlier) / per, left = 0, gone = w.goneEarlier, burnt = w.burntEarlier;
        for (CompanionWork.Lot lot : w.lots) {
            if (!lot.loaded) continue;
            if (!lot.emptied && oven(level, lot) != null) watch(level, lot);
            done += lot.ready; gone += lot.gone; burnt += lot.rawFuel;
            // Raw and still in a furnace: not smelt, not taken away, not back in the bag.
            if (!lot.emptied || lot.stuck) left += Math.max(0, lot.count - lot.ready - lot.gone - lot.rawBack);
        }
        for (ItemStack stack : w.items.carriedItems())
            if (w.mixedMeat ? stack.is(ItemTags.MEAT) && CompanionSmelting.recipeFor(level, stack) != null : stack.is(w.smelt.input())) left += stack.getCount();
        burnt = reallyBurnt(burnt);
        // With nothing smelt the reason it stopped says it all: no count of nothing.
        if (done == 0) return burntNote(burnt).strip();
        return "Переплавил всего " + done + " из " + (done + left + gone + burnt) + (w.mixedMeat ? " порций мяса" : " «" + CompanionWork.itemName(w.smelt.input()) + "»")
                + (left > 0 ? ", осталось " + left : "") + "." + burntNote(burnt);
    }
    /** Logs to charcoal and the like: what of the raw material went under the furnaces as fuel. */
    private static String burntNote(int burnt) { return burnt > 0 ? " " + burnt + " ушло на растопку." : ""; }
    /** A sawn log whose four planks still lie in the bag was not burnt. */
    private int reallyBurnt(int burnt) {
        if (sawnRaw == 0) return burnt;
        int lying = CompanionSmelting.count(w.items.carriedItems(), planksOf(w.smelt.input()));
        return Math.max(0, burnt - Math.min(sawnRaw, lying / 4));
    }
    private static Item planksOf(Item log) {
        String type = BuiltInRegistries.ITEM.getKey(log).getPath().replaceFirst("^stripped_", "").replaceFirst("_(log|wood|stem|hyphae)$", "");
        return BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(type + "_planks"));
    }
    private int loadedTotal() { return w.lots.stream().filter(lot -> lot.loaded).mapToInt(lot -> lot.count).sum(); }
    int smeltReady() { return w.lots.stream().mapToInt(lot -> lot.ready).sum(); }

    /** A big batch goes into several furnaces, about eight items each, as a player with spare furnaces would do. */
    private int wantedFurnaces() {
        int remaining = w.smeltCount - loadedTotal();
        if (remaining <= 0) return w.lots.size();
        int loaded = (int) w.lots.stream().filter(lot -> lot.loaded).count();
        return Math.min(CompanionWork.MAX_FURNACES, loaded + Math.max(1, (remaining + CompanionWork.ITEMS_PER_FURNACE - 1) / CompanionWork.ITEMS_PER_FURNACE));
    }

    /**
     * Free furnaces nearby are used like a player would; furnaces from the bag are set down beside them for a big batch.
     * With no furnace at all, one is made from real stone and set down.
     */
    void prepareFurnace(ServerLevel level) {
        if (w.trip.walk()) return;
        if (!w.owner.onGround() && !w.owner.isInWater()) return;
        int wanted = wantedFurnaces();
        while (w.lots.size() < wanted) {
            BlockPos free = findFurnace(level);
            if (free == null) break;
            w.lots.add(new CompanionWork.Lot(free, false));
        }
        if (w.lots.isEmpty() && w.trip.toStation("minecraft:furnace")) return;
        // Food cooks twice as fast in a smoker: with none free nearby he makes one from his bag (Oleg's choice, 10.11).
        boolean smoker = smokerWanted(level);
        if (smoker && !carries(Items.SMOKER)) { makeSmoker(level); return; }
        boolean carriesFurnace = carries(Items.FURNACE);
        if (smoker || w.lots.size() < wanted && carriesFurnace && w.furnacesPlaced < CompanionWork.MAX_FURNACES + 2) {
            BlockPos group = w.lots.isEmpty() ? null : w.lots.getFirst().pos;
            if (group != null && w.owner.distanceToSqr(group.getCenter()) > CompanionSight.REACH_SQR) {
                // Set the new furnaces down next to the free one, not where he happens to stand.
                if (!group.equals(w.heading)) { w.heading = group; w.resetApproach(); }
                w.owner.movementIntent(group);
                if (w.approach(level, group, 2.8D)) { w.owner.workStatus("Иду к печи на " + group.toShortString() + "."); return; }
            } else {
                if (w.furnaceRoom != null && w.owner.distanceToSqr(w.furnaceRoom.getCenter()) > 2.5 * 2.5) {
                    w.owner.movementIntent(w.furnaceRoom);
                    if (w.approach(level, w.furnaceRoom, 2.5D)) { w.owner.workStatus("Здесь тесно для печи, выхожу туда, где есть место."); return; }
                }
                if (w.lots.isEmpty() && w.furnaceRoom == null && w.trip.toHome()) return;
                // Afloat with no bank in reach, out onto the nearest dry cell first, as for his own bench.
                if (w.crafting.ashore(level, smoker ? Blocks.SMOKER : Blocks.FURNACE, smoker ? "коптильню" : "печь")) return;
                CompanionActionResult placed = w.trip.place(smoker ? "minecraft:smoker" : "minecraft:furnace");
                if (smoker) w.smokerTried = true;
                if (placed.success() && w.owner.lastPlacedPosition() != null && smoker) {
                    w.lots.addFirst(new CompanionWork.Lot(w.owner.lastPlacedPosition(), true));
                    // The smoker takes a furnace's place in the batch, it is not one furnace more.
                    if (w.lots.size() > wanted) for (int i = w.lots.size() - 1; i > 0; i--) if (!w.lots.get(i).loaded) { w.lots.remove(i); break; }
                    w.owner.workStatus("Ставлю коптильню: в ней еда жарится вдвое быстрее.");
                    w.cooldown = 10; return;
                }
                if (placed.success() && w.owner.lastPlacedPosition() != null) {
                    w.furnacesPlaced++;
                    w.lots.add(new CompanionWork.Lot(w.owner.lastPlacedPosition(), true));
                    w.owner.workStatus(w.lots.size() > 1 ? "Ставлю ещё печь, чтобы плавить быстрее: печей " + w.lots.size() + "." : "Ставлю печь.");
                    w.cooldown = 10; return;
                }
                // Like a player in a narrow cut: out to where the order came, and the furnace is set down there (marathon 23.10,
                // «долина»: down the slope for the stone, the bench took the one free cell of the cut, and the meat stayed raw).
                if (w.lots.isEmpty() && w.furnaceRoom == null && w.placementAnchor != null && w.owner.distanceToSqr(w.placementAnchor.getCenter()) > 3 * 3) {
                    w.furnaceRoom = w.placementAnchor; w.resetApproach(); return;
                }
                if (w.lots.isEmpty()) { w.finish(false, placed.message()); return; }
            }
        }
        if (w.lots.isEmpty()) {
            if (w.ownFurnaceFailed) { w.finish(false, "Свою печь поставил, но подойти к ней и заложить сырьё не получилось. Сырьё у меня."); return; }
            if (!w.crafting.approachCraftingTable() && w.items.moveHandMaterialsToBag()) craftFurnace();
            return;
        }
        // Every furnace taken is loaded and still more raw material is left: no room for more furnaces, say so at the end.
        if (w.lots.stream().allMatch(lot -> lot.loaded)) { w.smeltCount = loadedTotal(); w.furnacesShort = true; }
        w.phase = CompanionWork.Phase.COOK; w.heading = null; w.resetApproach();
    }

    private void craftFurnace() {
        // Smelting cobblestone itself: the new furnace must not eat the stone that was to go inside it.
        int reserved = new ItemStack(w.smelt.input()).is(ItemTags.STONE_CRAFTING_MATERIALS) ? w.smeltCount : 0;
        int missing = CompanionCraftCosts.stoneCost("minecraft:furnace") + reserved - w.items.countStoneMaterials();
        if (missing > 0) {
            if (++w.craftAttempts > 3) { w.finish(false, "Для печи не хватает камня, а добыть его не вышло. Сырьё у меня."); return; }
            w.owner.workStatus("Свободной печи рядом нет. Добуду камня и сделаю свою.");
            w.wantedStone = missing; w.stoneCollectedBefore = w.owner.collectedStone(); w.gathered = 0; w.phase = CompanionWork.Phase.PICKAXE; w.afterStone = CompanionWork.Phase.FURNACE;
            w.stoneSearch = null; w.stoneCandidates = null; w.rejected.clear(); w.dryAnchor = null; w.resetTarget();
            return;
        }
        w.owner.freeCell.forCraft("minecraft:furnace", 1, w.owner.hasCraftingTableNearby());
        CompanionActionResult crafted = w.owner.craftFromBag("minecraft:furnace", 1);
        if (!crafted.success()) {
            if (crafted.message().contains("места") || crafted.message().contains("безопасное место")) w.finish(false, crafted.message());
            else w.crafting.requestWood(CompanionWork.Phase.FURNACE);
        }
        // On success the crafting gesture finishes first; the furnace is set down on the next stage.
    }

    private boolean carries(Item item) { return w.items.carriedItems().stream().anyMatch(stack -> stack.is(item)); }

    /**
     * Food, and no smoker among the furnaces taken: one from the bag, or one he can make of a furnace (or its stone) and four
     * logs — at a bench he stands at or knows a short walk away — while what is left still burns the whole batch.
     */
    private boolean smokerWanted(ServerLevel level) {
        // On a deed of his own the wood he keeps in stock is not spent on a new block: a smoker standing free is still used.
        if (w.owner.ownPlacesOnly() || !CompanionSmelting.smokes(level, w.smelt) || w.lots.stream().anyMatch(lot -> CompanionFurnaceReader.fast(level, lot.pos))) return false;
        // A smoker he carries is his furnace for food: with no other one taken it is set down like one, also after a cramped first try.
        if (carries(Items.SMOKER)) return !w.smokerTried || w.lots.isEmpty();
        // A smoker stands near, if busy (the player's own): not a second one beside it.
        if (w.smokerTried || w.chests.blockEntitiesNear(level).stream().anyMatch(pos -> level.getBlockState(pos).is(Blocks.SMOKER))) return false;
        // No new bench for it either.
        if (!w.owner.hasCraftingTableNearby() && nearBench() == null) return false;
        var plan = CompanionCrafting.plan(level, w.owner.companionInventory, "minecraft:smoker", 1, true);
        if (!plan.success()) return false;
        long fuel = 0;
        // «Всё» burns the same fuel in every round: all of the raw material in the bag counts, not only this round's.
        int items = w.whole ? CompanionSmelting.count(w.items.carriedItems(), w.smelt.input()) : w.smeltCount - loadedTotal();
        for (ItemStack stack : plan.inventory()) {
            if (stack.isEmpty() || stack.is(w.smelt.input())) continue;
            if (CompanionSmelting.fuelRank(stack) >= 0) fuel += (long) stack.getCount() * CompanionSmelting.burnTicks(stack);
            // «Пожарь мясо» of every kind: the kinds after this one burn the same fuel.
            else if (w.mixedMeat && stack.is(ItemTags.MEAT) && CompanionSmelting.recipeFor(level, stack) != null) items += stack.getCount();
        }
        return fuel >= (long) items * w.smelt.cookTicks();
    }

    private BlockPos nearBench() {
        BlockPos here = w.owner.blockPosition();
        return w.owner.knownCraftingTables().stream().filter(pos -> pos.distSqr(here) <= CompanionWork.BENCH_TRIP * CompanionWork.BENCH_TRIP)
                .min(Comparator.comparingDouble(pos -> pos.distSqr(here))).orElse(null);
    }

    /** To the bench, then the smoker is crafted; set down on the next stage like a furnace from the bag. No way to the bench: furnaces. */
    private void makeSmoker(ServerLevel level) {
        BlockPos bench = w.owner.hasCraftingTableNearby() ? null : nearBench();
        if (bench != null) {
            if (!bench.equals(w.heading)) { w.heading = bench; w.resetApproach(); }
            w.owner.movementIntent(bench);
            if (w.approach(level, bench, 2.8D)) { w.owner.workStatus("Иду к верстаку сделать коптильню."); return; }
            w.smokerTried = true; w.heading = null; w.resetApproach(); return;
        }
        // From the bag only (the plan was made from it): nothing in his hands is moved, so a full bag cannot end the order here.
        w.smokerTried = !w.owner.craftFromBag("minecraft:smoker", 1).success();
        if (!w.smokerTried) w.owner.workStatus("Сделал коптильню: в ней еда жарится вдвое быстрее.");
    }

    private BlockPos findFurnace(ServerLevel level) {
        BlockPos center = w.owner.blockPosition();
        BlockPos group = w.lots.isEmpty() ? null : w.lots.getFirst().pos;
        return w.chests.blockEntitiesNear(level).stream().filter(pos -> !w.triedFurnaces.contains(pos)
                        && w.lots.stream().noneMatch(lot -> lot.pos.equals(pos)) && !w.owner.batches().reserved(level, pos)
                        && (group == null || pos.distSqr(group) <= CompanionWork.FURNACE_GROUP * CompanionWork.FURNACE_GROUP)
                        && level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity oven && CompanionSmelting.cooks(level, oven, w.smelt)
                        && freeFor(oven) && allowed(level, pos, oven, false))
                // A smoker for food, a blast furnace for ore: twice as fast, so taken before a nearer furnace.
                .min(Comparator.comparing((BlockPos pos) -> !CompanionFurnaceReader.fast(level, pos)).thenComparingDouble(pos -> pos.distSqr(center)))
                .map(BlockPos::immutable).orElse(null);
    }

    /**
     * On a deed of his own the player's furnace is taken only standing idle, with nothing of the player's in it to burn or mix
     * with: a new furnace beside it is waste (issue 62, stream 01.11). Looked at again at loading: the player may fill it meanwhile.
     * Not one with a hopper at it: an auto-smelter of the player carries the product off into the player's chest.
     * {@code again}: this work has just used it, so the area a deed keeps to does not refuse it for the next round.
     */
    private boolean allowed(ServerLevel level, BlockPos pos, AbstractFurnaceBlockEntity oven, boolean again) {
        if (!w.owner.ownPlacesOnly()) return true;
        if (!again && !w.owner.leashAllows(pos)) return false;
        if (w.owner.placedByMe(pos)) return true;
        if (!oven.isEmpty()) return false;
        for (Direction side : Direction.values()) if (level.getBlockState(pos.relative(side)).is(Blocks.HOPPER)) return false;
        return true;
    }

    /** Someone else's furnace at work stays theirs: only an empty input slot, and an output our product can join. */
    private boolean freeFor(AbstractFurnaceBlockEntity oven) { return oven.getItem(0).isEmpty() && outputRoom(oven) > 0; }

    private int outputRoom(AbstractFurnaceBlockEntity oven) {
        ItemStack out = oven.getItem(2);
        if (out.isEmpty()) return 64;
        return ItemStack.isSameItemSameComponents(out, w.smelt.result()) ? (out.getMaxStackSize() - out.getCount()) / w.smelt.result().getCount() : 0;
    }

    private void dropLot(CompanionWork.Lot lot) {
        w.triedFurnaces.add(lot.pos);
        if (lot.placed) w.ownFurnaceFailed = true;
        w.lots.remove(lot);
        w.heading = null; w.resetApproach();
    }

    private AbstractFurnaceBlockEntity oven(ServerLevel level, CompanionWork.Lot lot) { return CompanionFurnaceReader.oven(level, lot); }

    void cook(ServerLevel level) {
        if (!w.owner.onGround() && !w.owner.isInWater()) return;
        for (CompanionWork.Lot lot : List.copyOf(w.lots)) {
            if (oven(level, lot) != null) continue;
            if (!lot.loaded) dropLot(lot);
            else if (lot.open() && CompanionFurnaceReader.gone(level, lot)) { lot.gaveUp = true; w.owner.workStatus("Печь на " + lot.pos.toShortString() + " пропала или выгрузилась, пока плавилось."); }
        }
        int remaining = w.smeltCount - loadedTotal();
        CompanionWork.Lot next;
        if (remaining > 0) {
            next = w.lots.stream().filter(lot -> !lot.loaded).findFirst().orElse(null);
            if (next == null) { w.phase = CompanionWork.Phase.FURNACE; w.heading = null; return; }
        } else {
            w.lots.removeIf(lot -> !lot.loaded); // spare furnaces are not needed any more
            for (CompanionWork.Lot lot : w.lots) if (lot.open()) watch(level, lot);
            if (w.lots.stream().noneMatch(CompanionWork.Lot::open)) { finishSmelt(level); return; }
            next = w.lots.stream().filter(lot -> lot.open() && needsHands(level, lot))
                    .min(Comparator.comparingDouble(lot -> w.owner.distanceToSqr(lot.pos.getCenter()))).orElse(null);
            if (next == null) { if (!w.owner.batches().parkIfLong(w, level)) waitAtFurnaces(level); return; }
        }
        if (!next.pos.equals(w.heading)) { w.heading = next.pos; w.resetApproach(); }
        if (travelTo(level, next)) return;
        w.owner.movementIntent(next.pos);
        w.owner.getLookControl().setLookAt(next.pos.getX() + .5D, next.pos.getY() + .5D, next.pos.getZ() + .5D);
        if (w.owner.distanceToSqr(next.pos.getCenter()) > 3.2D * 3.2D || !w.items.visibleFrom(level, w.owner.getEyePosition(), next.pos)) {
            if (w.approach(level, next.pos, 2.8D)) { w.owner.workStatus(next.loaded ? "Иду к печи на " + next.pos.toShortString() + "." : "Иду к печи на " + next.pos.toShortString() + " закладывать."); return; }
            // A cow at the furnace or a crowd on the way blocks for a moment, not for good: once more, then another furnace.
            if (!next.loaded && ++next.misses < 2) { w.resetApproach(); w.owner.workStatus("К печи на " + next.pos.toShortString() + " не подойти, попробую ещё раз."); return; }
            if (!next.loaded) dropLot(next);
            else { next.gaveUp = true; w.heading = null; w.owner.workStatus("Не могу снова подойти к печи на " + next.pos.toShortString() + "."); }
            return;
        }
        w.owner.getNavigation().stop();
        AbstractFurnaceBlockEntity oven = oven(level, next);
        if (!next.loaded) loadLot(level, next, oven, remaining); else serviceLot(level, next, oven);
    }

    /** A furnace far off, or in a chunk nobody has loaded yet, is walked to leg by leg: the plain approach only knows the loaded neighbourhood. */
    private boolean travelTo(ServerLevel level, CompanionWork.Lot lot) {
        boolean far = !level.hasChunkAt(lot.pos) || w.owner.distanceToSqr(lot.pos.getCenter()) > FAR_LOT * FAR_LOT;
        if (!far) {
            var travel = w.owner.travel();
            if (lot.pos.equals(travel.goal())) travel.arrived(); else if (travel.goal() != null) travel.reset();
            return false;
        }
        var step = w.owner.travel().toward(lot.pos, FAR_LOT - 8);
        if (step == CompanionTravel.Step.WALKING) { w.owner.workStatus("Иду к печи на " + lot.pos.toShortString() + "."); return true; }
        w.owner.travel().reset();
        return !level.hasChunkAt(lot.pos); // no chunk to approach into: keep trying until the work's own deadline
    }

    /** Raw material into the top slot, fuel under it: the same two slots a player fills. */
    private void loadLot(ServerLevel level, CompanionWork.Lot lot, AbstractFurnaceBlockEntity oven, int remaining) {
        if (!freeFor(oven) || !lot.placed && !allowed(level, lot.pos, oven, lot.again)) { dropLot(lot); return; }
        int carried = CompanionSmelting.count(w.items.carriedItems(), w.smelt.input());
        if (carried <= 0) {
            w.smeltCount = loadedTotal();
            if (w.smeltCount > 0) return;
            // «Всё» after an earlier round: that is smelt, and the rest has left his bag meanwhile.
            if (w.whole && w.mixedCooked + w.tookEarlier > 0) finishSmelt(level);
            else w.finish(false, "Сырья для печи у меня не осталось.");
            return;
        }
        int unloaded = (int) w.lots.stream().filter(other -> !other.loaded).count();
        // No more than the slot holds of it: horse armour goes in one by one, and the second of two would vanish in setItem.
        int amount = Math.min(Math.min((remaining + unloaded - 1) / unloaded, w.smelt.input().getDefaultMaxStackSize()), Math.min(outputRoom(oven), carried));
        ItemStack fuelSlot = oven.getItem(1);
        int need = amount * w.smelt.cookTicks() - fuelSlot.getCount() * CompanionSmelting.burnTicks(fuelSlot);
        planksForFuel(level, need, Math.min(remaining, carried));
        var fuel = fuelFor(w.smelt.input(), Math.min(remaining, carried), need, fuelSlot);
        if (need > 0 && fuel == null && fuelSlot.isEmpty()) {
            // Nothing to burn: chop wood first, the raw material stays in the bag meanwhile.
            w.owner.workStatus("Нечем топить печь. Схожу за дровами.");
            w.crafting.requestWood(CompanionWork.Phase.COOK, CompanionSmelting.logsFor(need)); return;
        }
        ItemStack input = w.items.takeCarried(w.smelt.input(), amount);
        if (input.isEmpty()) return;
        lot.count = input.getCount();
        lot.outputBefore = oven.getItem(2).getCount();
        oven.setItem(0, input);
        if (fuel != null) addFuel(lot, oven, fuel);
        oven.setChanged();
        lot.loaded = true; lot.progressTick = level.getGameTime();
        // A kind of meat counts from its first load: what leaves the bag before that was never cooked.
        if (w.mixedMeat && w.mixedInputs.add(w.smelt.input())) w.mixedKinds++;
        // The recipe's own cooking time: ten seconds an item for ordinary smelting.
        w.deadline = Math.max(w.deadline, level.getGameTime() + (long) lot.count * w.smelt.cookTicks() + SERVICE_ALLOWANCE_TICKS);
        if (!lot.placed) w.owner.rememberObserved(lot.pos);
        w.owner.animateAction(3, lot.pos, new ItemStack(w.smelt.input()));
        dev.aicompanion.CompanionDiagnostics.event(w.owner.diagnosticTrace(), "furnace_loaded", "entity", w.owner.getUUID(), "position", lot.pos,
                "input", BuiltInRegistries.ITEM.getKey(w.smelt.input()), "count", lot.count, "fuel", fuel == null ? "none" : BuiltInRegistries.ITEM.getKey(fuel.item()) + " x" + fuel.count(),
                "fuelSlot", BuiltInRegistries.ITEM.getKey(oven.getItem(1).getItem()) + " x" + oven.getItem(1).getCount(), "placedByCompanion", lot.placed,
                "furnace", w.lots.indexOf(lot) + 1, "furnaces", w.lots.size());
        w.owner.workStatus("Заложил " + CompanionContainers.into(CompanionFurnaceReader.kind(level, lot.pos)) + " " + lot.count + " «" + CompanionWork.itemName(w.smelt.input()) + "»"
                + (fuel == null ? "" : " и " + fuel.count() + " «" + CompanionWork.itemName(fuel.item()) + "» на растопку")
                + (w.lots.size() > 1 ? " (печь " + (w.lots.indexOf(lot) + 1) + " из " + w.lots.size() + ")" : "") + ".");
        w.cooldown = 10;
    }

    /**
     * Like a player short of fuel: logs into planks first. A log burns for one and a half items, its four planks for six
     * (marathon 23.10: three logs went under eight pieces of meat, and he walked off for more wood halfway).
     * The slot takes one kind, so only coal of both kinds or planks of one kind that last by themselves spare the saw: sticks and other fuel are not added up.
     * A block of coal is saved by sawing, unless the spare logs are too few: it would burn after their planks all the same.
     * {@code raw} pieces of the raw material are still to be loaded; logs of its kind beyond them are fuel like any other (seed 7, 28.12: they burnt whole).
     */
    private void planksForFuel(ServerLevel level, int needTicks, int raw) {
        if (needTicks <= 0) return;
        int spare = Math.max(0, CompanionSmelting.count(w.items.carriedItems(), w.smelt.input()) - raw);
        if (blockBurnsAnyway(needTicks, raw)) return;
        for (ItemStack stack : w.items.carriedItems()) {
            if (coalTicks() >= needTicks || w.items.carriedItems().stream().anyMatch(fuel -> fuel.is(ItemTags.PLANKS)
                    && (long) CompanionSmelting.count(w.items.carriedItems(), fuel.getItem()) * CompanionSmelting.burnTicks(fuel) >= needTicks)) return;
            if (stack.isEmpty() || !stack.is(ItemTags.LOGS_THAT_BURN)) continue;
            boolean material = stack.is(w.smelt.input());
            Item planks = planksOf(stack.getItem());
            int have = CompanionSmelting.count(w.items.carriedItems(), planks);
            int logs = Math.min(material ? Math.min(stack.getCount(), spare) : stack.getCount(), (needTicks - have * 300 + 4 * 300 - 1) / (4 * 300));
            if (logs <= 0) continue;
            var plan = CompanionCrafting.saw(level, w.owner.companionInventory, stack.getItem(), planks, logs * 4);
            if (!w.owner.placement.craftFromBag(BuiltInRegistries.ITEM.getKey(planks).toString(), logs * 4, false, plan).success()) continue;
            sawn.add(planks);
            // Split, they are burnt raw material: the report says so, unless the planks end up lying in the bag.
            if (material) { spare -= logs; w.burntEarlier += logs; sawnRaw += logs; }
        }
    }

    /** What the coal and the charcoal of the bag burn together: one kind goes in after the other. */
    private long coalTicks() {
        return w.items.carriedItems().stream().filter(stack -> CompanionSmelting.fuelRank(stack) == 0).mapToLong(stack -> (long) stack.getCount() * CompanionSmelting.burnTicks(stack)).sum();
    }

    /** Nothing but a block of coal lasts, and no one kind of planks would with all its spare logs sawn: two kinds do not share the slot. */
    private boolean blockBurnsAnyway(int needTicks, int raw) {
        var bag = w.items.carriedItems();
        var fuel = CompanionSmelting.chooseFuel(bag, w.smelt.input(), raw, needTicks, ItemStack.EMPTY);
        if (fuel == null || fuel.item() != Items.COAL_BLOCK) return false;
        Map<Item, Integer> planks = new HashMap<>();
        for (ItemStack stack : bag) {
            if (stack.is(ItemTags.PLANKS)) planks.merge(stack.getItem(), stack.getCount(), Integer::sum);
            else if (stack.is(ItemTags.LOGS_THAT_BURN)) planks.merge(planksOf(stack.getItem()), stack.getCount() * 4, Integer::sum);
        }
        if (new ItemStack(w.smelt.input()).is(ItemTags.LOGS_THAT_BURN))
            planks.merge(planksOf(w.smelt.input()), -4 * Math.min(raw, CompanionSmelting.count(bag, w.smelt.input())), Integer::sum);
        return planks.values().stream().noneMatch(count -> count * 300L >= needTicks);
    }

    /**
     * {@link CompanionSmelting#chooseFuel}, except that sticks or a block of coal are not burnt while planks sawn for this order lie in the bag:
     * short of the whole load, they burn first and the rest is added once the slot is empty (#675: fourteen sticks burnt beside four new planks).
     */
    private CompanionSmelting.Fuel fuelFor(Item reserved, int reservedCount, int needTicks, ItemStack slot) {
        List<ItemStack> bag = w.items.carriedItems();
        var fuel = CompanionSmelting.chooseFuel(bag, reserved, reservedCount, needTicks, slot);
        if (fuel == null || CompanionSmelting.fuelRank(new ItemStack(fuel.item())) <= 1) return fuel;
        // Coal and charcoal that last together go in one after the other, before sticks.
        boolean coal = coalTicks() >= needTicks;
        var planks = CompanionSmelting.chooseFuel(bag.stream().filter(stack -> coal ? CompanionSmelting.fuelRank(stack) == 0 : sawn.contains(stack.getItem())).toList(), reserved, reservedCount, needTicks, slot);
        return planks != null ? planks : fuel;
    }

    private void addFuel(CompanionWork.Lot lot, AbstractFurnaceBlockEntity oven, CompanionSmelting.Fuel fuel) {
        ItemStack slot = oven.getItem(1);
        int theirs = slot.getCount();
        ItemStack added = w.items.takeCarried(fuel.item(), fuel.count());
        if (added.isEmpty()) return;
        if (slot.isEmpty()) oven.setItem(1, added);
        else if (ItemStack.isSameItemSameComponents(slot, added)) slot.grow(added.getCount());
        else { w.owner.storeLoot(added); return; }
        // Fuel is added only to an empty slot or once at loading, so what lay there before is someone else's.
        lot.fuelPut = fuel.item(); lot.fuelOurs = added.getCount(); lot.fuelTheirs = theirs;
        if (fuel.item() == w.smelt.input()) lot.rawFuel += added.getCount();
    }

    private void watch(ServerLevel level, CompanionWork.Lot lot) { CompanionFurnaceReader.watch(level, w.smelt, lot); }
    private int left(CompanionWork.Lot lot, AbstractFurnaceBlockEntity oven) { return CompanionFurnaceReader.left(w.smelt, oven); }
    private boolean lit(ServerLevel level, CompanionWork.Lot lot) { return CompanionFurnaceReader.lit(level, lot); }
    private boolean stalled(ServerLevel level, CompanionWork.Lot lot) { return CompanionFurnaceReader.stalled(level, w.smelt, lot); }
    private boolean needsHands(ServerLevel level, CompanionWork.Lot lot) { return CompanionFurnaceReader.needsHands(level, w.smelt, lot); }

    private void serviceLot(ServerLevel level, CompanionWork.Lot lot, AbstractFurnaceBlockEntity oven) {
        int left = left(lot, oven);
        if (left == 0 || lot.ready >= lot.count) { emptyLot(level, lot, oven, "done"); return; }
        // Out of fire and fuel is no stuck furnace (marathon 23.10: back from the wood with fuel, the minute of his walk counted as
        // «печь перестала плавить», and half the meat came back raw). It gets fuel; stuck is only a furnace that has fuel and makes nothing.
        boolean outOfFuel = !lit(level, lot) && oven.getItem(1).isEmpty();
        if (!outOfFuel && stalled(level, lot)) { emptyLot(level, lot, oven, "stalled"); return; }
        if (!outOfFuel) return;
        planksForFuel(level, left * w.smelt.cookTicks(), Math.max(0, w.smeltCount - loadedTotal()));
        var fuel = fuelFor(null, 0, left * w.smelt.cookTicks(), ItemStack.EMPTY);
        if (fuel == null && woodless && feed(lot, oven, left)) { lot.progressTick = level.getGameTime(); w.cooldown = 10; return; }
        if (fuel == null) {
            w.owner.workStatus("Топливо кончилось, схожу за дровами. Сырьё пока в печи.");
            w.crafting.requestWood(CompanionWork.Phase.COOK, CompanionSmelting.logsFor(left * w.smelt.cookTicks())); return;
        }
        addFuel(lot, oven, fuel); oven.setChanged();
        w.owner.animateAction(3, lot.pos, new ItemStack(fuel.item()));
        w.owner.workStatus("Подбросил в печь " + fuel.count() + " «" + CompanionWork.itemName(fuel.item()) + "».");
        lot.progressTick = level.getGameTime(); w.cooldown = 10;
    }

    /** No wood was found for the fire of these furnaces. */
    boolean woodless;

    /**
     * No wood within reach, but charcoal that came out already lies in the furnace: it burns under the rest, as a player would do. Before, he gave
     * the batch up with the ready charcoal in it (seed 7, void, 26.12: three of eight were made). Another furnace still without fuel gets none of it.
     */
    boolean feedsItself(ServerLevel level) {
        return woodless = !woodless && CompanionSmelting.fuelRank(w.smelt.result()) == 0
                && w.lots.stream().anyMatch(lot -> lot.open() && oven(level, lot) != null && !lit(level, lot) && oven(level, lot).getItem(1).isEmpty()
                        && left(lot, oven(level, lot)) > 0 && product(lot, oven(level, lot)) > 0);
    }

    private boolean feed(CompanionWork.Lot lot, AbstractFurnaceBlockEntity oven, int left) {
        int burn = CompanionSmelting.burnTicks(w.smelt.result()), count = Math.min(product(lot, oven), Math.ceilDiv(left * w.smelt.cookTicks(), burn));
        if (count <= 0) return false;
        ItemStack taken = oven.removeItem(2, count);
        lot.tookOut += count; lot.fed += count;
        oven.setItem(1, taken); oven.setChanged();
        lot.fuelPut = taken.getItem(); lot.fuelOurs = count; lot.fuelTheirs = 0;
        w.owner.animateAction(3, lot.pos, taken);
        w.owner.workStatus("Дров рядом нет: подбросил в печь " + count + " «" + CompanionWork.itemName(taken.getItem()) + "» из готового.");
        return true;
    }

    /** Nothing to do right now: stand by the furnaces and look at the one with the most left. */
    private void waitAtFurnaces(ServerLevel level) {
        CompanionWork.Lot nearest = w.lots.stream().filter(CompanionWork.Lot::open).min(Comparator.comparingDouble(lot -> w.owner.distanceToSqr(lot.pos.getCenter()))).orElseThrow();
        if (w.owner.distanceToSqr(nearest.pos.getCenter()) > CompanionSight.REACH_SQR) {
            if (!nearest.pos.equals(w.heading)) { w.heading = nearest.pos; w.resetApproach(); }
            w.owner.movementIntent(nearest.pos);
            if (w.approach(level, nearest.pos, 2.8D)) return;
        }
        // Waiting is no failed approach: the walk to take the product starts its own progress clock (test 23.10: after the
        // ten seconds of cooking the old clock had run out, and «не могу снова подойти» left the meat in the furnace).
        w.resetApproach();
        w.owner.getNavigation().stop();
        CompanionWork.Lot busiest = w.lots.stream().filter(CompanionWork.Lot::open).max(Comparator.comparingInt(lot -> lot.count - lot.ready)).orElse(nearest);
        w.owner.getLookControl().setLookAt(busiest.pos.getX() + .5D, busiest.pos.getY() + .5D, busiest.pos.getZ() + .5D);
        int furnaces = (int) w.lots.stream().filter(lot -> lot.loaded).count();
        w.owner.workStatus("Плавлю «" + CompanionWork.itemName(w.smelt.input()) + "»" + (furnaces > 1 ? " в " + furnaces + " печах" : "") + ": готово " + smeltReady() + " из " + w.smeltCount + ".");
    }

    private int product(CompanionWork.Lot lot, AbstractFurnaceBlockEntity oven) { return CompanionFurnaceReader.product(w.smelt, lot, oven); }

    /** Like a player at the furnace: the product, raw material still left and his own unburnt fuel go back into the bag. */
    private void emptyLot(ServerLevel level, CompanionWork.Lot lot, AbstractFurnaceBlockEntity oven, String reason) {
        int product = product(lot, oven);
        lot.taken = w.items.takeFromSlot(oven, 2, product);
        int raw = lot.productOnly ? 0 : left(lot, oven);
        lot.rawBack = w.items.takeFromSlot(oven, 0, raw);
        int fuelBack = lot.fuelPut != null && oven.getItem(1).is(lot.fuelPut)
                ? w.items.takeFromSlot(oven, 1, Math.min(lot.fuelOurs, oven.getItem(1).getCount() - lot.fuelTheirs)) : 0;
        oven.setChanged();
        // All that came of it, the product stuck in the output too; what is neither that nor raw in the top slot was taken out.
        lot.emptied = true; lot.ready = (product + lot.tookOut) / w.smelt.result().getCount();
        lot.gone = Math.max(0, lot.count - lot.ready - raw);
        if (lot.fuelPut == w.smelt.input()) lot.rawFuel -= fuelBack;
        lot.stuck = lot.taken < product || lot.rawBack < raw; lot.stalled = "stalled".equals(reason);
        // Of the ready charcoal put under the rest, what did not burn is product again.
        int unburnt = lot.fuelPut == w.smelt.result().getItem() ? Math.min(lot.fed, fuelBack) : 0;
        lot.fed -= unburnt; lot.tookOut -= unburnt; lot.taken += unburnt;
        w.owner.animateAction(3, lot.pos, w.smelt.result());
        level.playSound(null, lot.pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, .4F, 1F);
        dev.aicompanion.CompanionDiagnostics.event(w.owner.diagnosticTrace(), "furnace_emptied", "entity", w.owner.getUUID(), "position", lot.pos,
                "reason", reason, "product", product, "taken", lot.taken, "rawBack", lot.rawBack, "rawLeft", raw - lot.rawBack, "fuelBack", fuelBack);
        w.owner.workStatus("Забрал " + CompanionContainers.from(CompanionFurnaceReader.kind(level, lot.pos)) + " " + lot.taken + " «" + CompanionWork.itemName(w.smelt.result().getItem()) + "».");
        w.cooldown = 5;
    }

    private void finishSmelt(ServerLevel level) {
        w.owner.batches().keepLeftover(w, level);
        int per = w.smelt.result().getCount();
        int taken = w.lots.stream().mapToInt(lot -> lot.taken).sum(), rawBack = w.lots.stream().mapToInt(lot -> lot.rawBack).sum();
        List<CompanionWork.Lot> used = w.lots.stream().filter(lot -> lot.loaded).toList();
        int tookOut = used.stream().mapToInt(lot -> lot.tookOut).sum();
        int fed = used.stream().mapToInt(lot -> lot.fed).sum(), gone = w.goneEarlier + used.stream().mapToInt(lot -> lot.gone).sum(), burnt = w.burntEarlier + used.stream().mapToInt(lot -> lot.rawFuel).sum();
        String inName = CompanionWork.itemName(w.smelt.input()), outName = CompanionWork.itemName(w.smelt.result().getItem());
        String where = used.isEmpty() ? "" : (used.size() == 1 ? " Печь на " + used.getFirst().pos.toShortString() + "."
                : " Печи: " + String.join("; ", used.stream().map(lot -> lot.pos.toShortString()).toList()) + ".")
                + (used.stream().anyMatch(lot -> lot.placed && level.getBlockState(lot.pos).is(Blocks.SMOKER)) ? " Жарил в своей коптильне, она осталась стоять." : "");
        String stuck = used.stream().anyMatch(lot -> lot.stuck) ? " Часть не влезла в сумку и осталась в печи." : "";
        if (w.ironPrep && taken > 0) {
            // Iron for a tool: the ingots are counted from the bag in the next step; furnaces stay where they are.
            w.owner.noteDeed("Для «" + CompanionWork.itemName(w.ironTool) + "» переплавил " + taken / per + " «" + inName + "» и забрал " + taken + " «" + outName + "»." + where + stuck, true);
            w.oreMining.ironStageDone(); return;
        }
        boolean sound = stuck.isEmpty() && used.stream().noneMatch(lot -> lot.gaveUp || lot.stalled);
        // Every piece of this round came to his hands: what a smelt without WHOLE_STOCK needs for the next kind of meat or for success.
        boolean inFull = w.smeltCount == w.requestedCount && taken + fed >= w.smeltCount * per;
        // «Всё» goes on while the bag has some, whatever was taken out of the furnaces: a round cut short by too few furnaces
        // still gives way to the next one.
        if (sound && (w.whole || w.mixedMeat && inFull)) {
            CompanionSmelting.Recipe next = w.whole && !w.lastRound && CompanionSmelting.count(w.items.carriedItems(), w.smelt.input()) > 0 ? w.smelt : null;
            if (next == null && w.mixedMeat) {
                // Counted at its first load; this counts a batch saved before that was so.
                if (w.mixedInputs.add(w.smelt.input()) && !used.isEmpty()) w.mixedKinds++;
                if (!w.lastRound) next = CompanionSmelting.resolve(level, CompanionGame.ANY_MEAT,
                        w.items.carriedItems().stream().filter(stack -> !w.mixedInputs.contains(stack.getItem())).toList());
            }
            if (next != null) { nextRound(level, next, taken, tookOut); return; }
        }
        // A named number: every piece came to his hands. «Всё»: done once something is smelt, whoever took pieces out, raw or ready.
        int handed = w.mixedCooked + taken, smelt = handed + w.tookEarlier + tookOut;
        if (sound && (w.whole ? smelt > 0 : inFull)) {
            int more = CompanionSmelting.count(w.items.carriedItems(), w.smelt.input()) - rawBack;
            String rest = !w.whole && w.smeltAll && more > 0 ? " В сумке ещё " + more + " «" + inName + "» — больше стопки за раз не беру." : "";
            // Raw material that was its own fuel is told of for «всё» only: a named number has arrived in full.
            String burntToo = w.whole ? burntNote(reallyBurnt(burnt)) : "";
            String excess = w.whole || !w.mixedMeat || CompanionSmelting.resolve(level, CompanionGame.ANY_MEAT, w.items.carriedItems()) == null ? ""
                    : " Сырьё сверх стопки каждого вида осталось в сумке.";
            w.whole = false; // the report has every round in it: furnaceNote adds nothing
            String others = (fed > 0 ? " Дров рядом не нашёл: " + fed + " из готового ушло на растопку." : "") + (smelt > handed + fed || gone > 0 ? " Остальное забрали из печи до меня." : "");
            if (w.mixedMeat) {
                w.finish(true, "Пожарил и забрал " + handed + " порций мяса (видов: " + w.mixedKinds + ")." + others + excess + " В сумке: " + w.owner.getStoredItemsSummary() + ".");
                return;
            }
            w.finish(true, "Переплавил " + smelt / per + " «" + inName + "»" + (used.size() > 1 ? " в " + used.size() + " печах" : "") + " и забрал " + handed
                    + " «" + outName + "»." + where + others + burntToo + rest + " В сумке: " + w.owner.getStoredItemsSummary() + "."); return;
        }
        // What was loaded and neither came out as product nor came back raw was taken by someone (stream 29.11, #268: the player).
        int takenAway = used.stream().filter(lot -> lot.emptied && !lot.stuck).mapToInt(lot -> Math.max(0, lot.count - (lot.taken + lot.fed) / per - lot.rawBack)).sum();
        String why = used.stream().anyMatch(lot -> lot.stalled) ? " Печь перестала плавить."
                : used.stream().anyMatch(lot -> lot.gaveUp) ? " Печь пропала или недоступна: что в ней было, не забрать."
                : w.furnacesShort ? " Свободных печей на всё не хватило, остальное сырьё у меня."
                : !w.whole && w.smeltCount < w.requestedCount ? " Сырья было только " + w.smeltCount + " — на остальное не хватает." : "";
        if (fed > 0) why += " Дров рядом не нашёл: " + fed + " из готового ушло на растопку.";
        if (takenAway > 0 || w.whole && gone > 0) why += " Остальное забрали из печи до меня.";
        String counts = w.whole ? tally() : "Переплавил " + (taken + tookOut) / per + " из " + w.requestedCount + " «" + inName + "», забрал из печи " + taken + " «" + outName + "».";
        w.whole = false;
        w.finish(false, (counts + why + (rawBack > 0 ? " Непереплавленное сырьё (" + rawBack + ") забрал обратно." : "") + stuck).strip());
    }

    /**
     * «Всё» takes a stack a round: the same raw material again, or the next kind of meat. One work order; what the earlier rounds gave
     * is counted in mixedCooked (in his hands) and tookEarlier (taken by someone else), which a parked batch saves. One verified load
     * at a time: never burn someone else's input.
     */
    private void nextRound(ServerLevel level, CompanionSmelting.Recipe next, int taken, int tookOut) {
        int fed = w.lots.stream().mapToInt(lot -> lot.fed).sum();
        w.mixedCooked += taken; w.tookEarlier += tookOut - fed; w.burntEarlier += fed; woodless = false;
        for (CompanionWork.Lot lot : w.lots) { w.goneEarlier += lot.gone; w.burntEarlier += lot.rawFuel; }
        w.owner.workStatus(w.mixedMeat ? "Пожарил одну часть мяса, готовлю остальное."
                : "Переплавил " + (w.mixedCooked + w.tookEarlier) / w.smelt.result().getCount() + " «" + CompanionWork.itemName(w.smelt.input()) + "», закладываю остальное.");
        w.smelt = next; w.smeltCount = w.requestedCount = Math.min(64, CompanionSmelting.count(w.items.carriedItems(), next.input()));
        // The furnaces he has just emptied serve again, as many as this round wants: else a deed far from its area sets down a new one each round.
        var again = w.lots.stream().filter(lot -> oven(level, lot) != null && freeFor(oven(level, lot)))
                .limit((w.smeltCount + CompanionWork.ITEMS_PER_FURNACE - 1) / CompanionWork.ITEMS_PER_FURNACE)
                .map(lot -> { var fresh = new CompanionWork.Lot(lot.pos, lot.placed); fresh.again = true; return fresh; }).toList();
        w.lots.clear(); w.lots.addAll(again); w.triedFurnaces.clear(); w.heading = w.furnaceRoom = null;
        w.ownFurnaceFailed = w.furnacesShort = false; w.furnacesPlaced = 0; w.benchClimbs = w.benchCutWait = 0; w.benchCutRescues = -1;
        w.woodAttempts = w.craftAttempts = 0;
        w.phase = CompanionWork.Phase.FURNACE; w.resetTarget(); w.progressed();
        // A collection he went for, or was sent for, parks its further rounds too: each is then a step with its own limit, and a reload
        // or an order does not leave them untended. A plan behind it takes the batch back as its own (adopt).
        if (w.whole && (w.owner.autonomy().running() || w.owner.batches().collectingOrphan())) w.owner.batches().markDeedParkable(w.taskId);
    }
}
