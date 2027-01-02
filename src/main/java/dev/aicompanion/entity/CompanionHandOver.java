package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;

public final class CompanionHandOver {
    final CompanionWork w;
    /** Where a walk in legs gave up without a single leg, and in which order: a new walk is tried only from elsewhere. */
    private BlockPos legsFailedAt;
    private long legsTask = -1;
    /** The walk in legs went at least one leg in this order since it was last reset. */
    private boolean legsWalked;
    /** Where the player stands whom the legs found no way to, while it is not known yet whether there is none ({@link CompanionRoute#noWay}). */
    private BlockPos asked;
    /** Near by the legs' measure but not yet within reach and sight: the last short step to the player's feet is being walked. */
    private boolean closing;
    /** What was in his right hand when the hand-over began: with «всё» it stays his, whatever the way took out instead. */
    private ItemStack handAtStart = ItemStack.EMPTY;

    /** Stairs cut up to a player who stands higher when no way leads to him; «иди ко мне» uses it too. */
    final CompanionClimbToPlayer climb;

    CompanionHandOver(CompanionWork w) { this.w = w; this.climb = new CompanionClimbToPlayer(w); }

    /** The requested item of a break_block order with «отдай»: the hand-over gives the stacks of {@link #bundle}, not one item. */
    static final String BUNDLE = "break_block";
    /** What the broken block gave, each stack (item and components) as many as he got: handed over by {@link #BUNDLE} only, set by the break. */
    java.util.List<ItemStack> bundle;
    /** A word on the end of the answer of a bundle: what someone else took first. */
    String note = "";

    private boolean bundled() { return bundle != null && BUNDLE.equals(w.requestedItem); }

    /** The stack of the bundle this one is (same item and components) with some left to give, else null: his own other stack of the item is not it. */
    private ItemStack templateOf(ItemStack stack) {
        for (ItemStack template : bundle) if (template.getCount() > 0 && ItemStack.isSameItemSameComponents(template, stack)) return template;
        return null;
    }

    /** «Печь ×1, Камень ×5»: the stacks in words. */
    static String list(java.util.List<ItemStack> stacks) {
        StringBuilder text = new StringBuilder();
        for (ItemStack stack : stacks) text.append(text.length() == 0 ? "" : ", ").append("«").append(stack.getHoverName().getString()).append("» ×").append(stack.getCount());
        return text.toString();
    }

    /** What the player asked for: no stack of it is thrown out to free a cell, however many of it he counted. */
    boolean asked(ItemStack stack) { return w.job == CompanionWork.Job.GIVE && giftMatches(stack); }

    private boolean giftMatches(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (bundled()) return templateOf(stack) != null;
        if (w.owner.goals().ownsWork(w.taskId) && !CompanionGoals.usable(stack)) return false;
        return all() || CompanionGiftKind.matches(w.owner, stack, w.requestedItem);
    }

    /**
     * How many of {@code stack} the hand-over under way keeps for the player: the gift is counted off the bag in the order it is given (the bag
     * and the hands by {@link #giftOrder}), so a stack of sixty-four with one asked for keeps one, and of two pickaxes one is his. Nothing of it is dug
     * with, sealed with, thrown out or stood on on the way to the player.
     */
    int reserved(ItemStack stack) {
        // «Всё» keeps nothing back on the way: the bag lays the steps and digs the way to the player, and what is left is given.
        if (w.job != CompanionWork.Job.GIVE || all()) return 0;
        int left = w.requestedCount, size = w.owner.getContainerSize();
        // A bundle keeps each kind's own share, as handOver gives it: the first stack does not keep the whole count.
        java.util.Map<ItemStack, Integer> share = new java.util.IdentityHashMap<>();
        for (int index : plainFirst(giftOrder())) {
            if (left <= 0) break;
            ItemStack held = index < size ? w.owner.getItem(index) : w.owner.getItemBySlot(handAt(index));
            if (!giftMatches(held) || keptInHand(held)) continue;
            int take = Math.min(left, held.getCount());
            if (bundled()) {
                ItemStack template = templateOf(held);
                int rest = share.getOrDefault(template, template.getCount());
                take = Math.min(take, rest);
                share.put(template, rest - take);
            }
            if (held == stack) return take;
            left -= take;
        }
        return 0;
    }

    /** «Отдай всё» (issue 128): every stack of the bag; what is in his hands and on him stays his. */
    private boolean all() { return "all".equals(w.requestedItem); }

    /** «Отдай всё» is under way: the whole bag is on its way to the player, though nothing of it is {@link #reserved}. */
    boolean givingAll() { return w.job == CompanionWork.Job.GIVE && all(); }

    /** «Всё» of one thing (CompanionWholeStock): the tool in his hand stays his while the bag has one of the same to give. */
    private boolean keptInHand(ItemStack stack) {
        if (w.requestedCount != CompanionWholeStock.EVERY || !stack.isDamageableItem() || stack != w.owner.getMainHandItem() && stack != w.owner.getOffhandItem()) return false;
        for (int slot = 0; slot < w.owner.getContainerSize(); slot++) if (giftMatches(w.owner.getItem(slot))) return true;
        return false;
    }

    /**
     * The order the gift is counted off in: the whole ones first, so the new tool goes and his own worn one stays, and one with a name, an
     * enchantment or things inside last (CompanionForPlayer.another). The hands are after the bag, but not for a tool he has just made: the
     * craft puts it in his hand (CompanionWorkCrafting), and it is the one asked for. Asked for by its kind («дай кирку»), the weaker tool of
     * the bag goes first and his best one stays (ticket 77); of two alike the more worn one goes, unless he has just made one: that is the one asked for.
     */
    private int[] giftOrder() {
        int size = w.owner.getContainerSize(), slots = giftSlots();
        long[] keys = new long[slots];
        boolean byKind = CompanionToolGift.toolKind(w.requestedItem);
        long[] power = new long[slots];
        for (int index = 0; byKind && index < slots; index++) {
            ItemStack stack = index < size ? w.owner.getItem(index) : w.owner.getItemBySlot(handAt(index));
            power[index] = giftMatches(stack) ? CompanionToolGift.power(w.owner, stack) : Long.MAX_VALUE;
        }
        for (int index = 0; index < slots; index++) {
            ItemStack stack = index < size ? w.owner.getItem(index) : w.owner.getItemBySlot(handAt(index));
            long key = Long.MAX_VALUE >>> 8;
            if (giftMatches(stack) && (index < size || justMade(stack))) {
                // By kind: the one made for the player first (not one he made for himself), then the weaker before the stronger.
                long after = 0, wear = stack.getDamageValue();
                if (byKind && w.owner.forPlayer.kept(id(stack)) <= 0) {
                    after = 1;
                    if (!madeLately(stack)) wear = stack.getMaxDamage() - stack.getDamageValue();
                    for (long other : power) if (other < power[index]) after++;
                }
                key = (w.owner.forPlayer.another(stack) ? 1L << 40 : 0) + (after << 32) + wear;
            }
            keys[index] = key << 8 | index;
        }
        java.util.Arrays.sort(keys);
        return java.util.Arrays.stream(keys).mapToInt(key -> (int) (key & 0xFF)).toArray();
    }

    /** Potions of one effect: the plain one, which he brews, goes before a stronger or longer one of his own. */
    private int[] plainFirst(int[] order) {
        CompanionPotion potion = CompanionPotion.byGift(w.requestedItem);
        if (potion == null) return order;
        int size = w.owner.getContainerSize();
        return java.util.Arrays.stream(order).boxed().sorted(java.util.Comparator.comparing((Integer index) -> !ItemStack.isSameItemSameComponents(
                index < size ? w.owner.getItem(index) : w.owner.getItemBySlot(handAt(index)), potion.result()))).mapToInt(Integer::intValue).toArray();
    }

    /** Made by him and not given yet: still whole, or made so lately that he only had to fight with it on the way. */
    private boolean justMade(ItemStack stack) {
        // By the thing's own id: the order may name only its kind («дай кирку»).
        return w.owner.madeAt.containsKey(id(stack)) && (!stack.isDamaged() || madeLately(stack));
    }

    private boolean madeLately(ItemStack stack) {
        Long at = w.owner.madeAt.get(id(stack));
        return at != null && w.owner.level().getGameTime() - at <= CompanionEntity.REPEAT_WINDOW;
    }

    private static String id(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }

    /** «3 «Хлеб», 5 «Стейк»»: each sort thrown with its own count. */
    private static String sorts(java.util.List<ItemStack> tossed) {
        var counts = new java.util.LinkedHashMap<String, Integer>();
        for (ItemStack stack : tossed) counts.merge(stack.getHoverName().getString(), stack.getCount(), Integer::sum);
        return counts.entrySet().stream().map(sort -> sort.getValue() + " «" + sort.getKey() + "»").collect(java.util.stream.Collectors.joining(", "));
    }

    private int giftSlots() { return w.owner.getContainerSize() + (all() ? 0 : 2); }

    /** The armour slot he wears what is asked for in, or null: it is not given, but «нет» would be untrue. */
    private EquipmentSlot wornAt() {
        for (EquipmentSlot slot : EquipmentSlot.values())
            if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && giftMatches(w.owner.getItemBySlot(slot))) return slot;
        return null;
    }

    private EquipmentSlot handAt(int index) {
        return index == w.owner.getContainerSize() ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
    }

    /** A cell he can stand in by its floor: nothing in the way, or a low block (carpet, slab, path, farmland) with room above it. */
    private static boolean standable(ServerLevel level, BlockPos cell) {
        var shape = level.getBlockState(cell).getCollisionShape(level, cell);
        return shape.isEmpty() || shape.max(net.minecraft.core.Direction.Axis.Y) < 1 && level.getBlockState(cell.above()).getCollisionShape(level, cell.above()).isEmpty();
    }

    /** Walk up to the player and toss the items at their feet: a real item on the ground, picked up by the player. */
    void handOver(ServerLevel level) {
        var player = w.owner.getOwnerPlayer();
        if (player == null) { w.finish(false, "Не вижу тебя рядом, отдать не могу."); return; }
        int carried = 0;
        for (int index = 0; index < giftSlots(); index++) {
            ItemStack held = index < w.owner.getContainerSize() ? w.owner.getItem(index) : w.owner.getItemBySlot(handAt(index));
            if (giftMatches(held)) carried += held.getCount();
        }
        if (carried == 0) {
            // What he picked up at the player's death is not in the bag, and goes back by itself once the player is near.
            boolean theirs = !bundled() && w.owner.playersThings.held().stream().anyMatch(this::giftMatches);
            w.finish(false, theirs ? "Твои вещи у меня, подойди — отдам." : all() ? "Сумка пуста, отдавать нечего."
                    : bundled() ? "У меня нет того, что нужно отдать." : wornAt() != null ? CompanionGiftKind.worn(wornAt()) : CompanionGiftKind.none(w.requestedItem));
            return;
        }
        if (legsTask != w.taskId) { legsTask = w.taskId; legsFailedAt = null; legsWalked = false; closing = false; handAtStart = w.owner.getMainHandItem().copy(); }
        // Dead and not yet back: nobody would take it up. He stands and holds it until the player is alive; CompanionWorkWay.stalled bounds the wait.
        if (!player.isAlive()) {
            if (w.owner.travel().goal() != null) w.owner.travel().reset();
            w.owner.getNavigation().stop();
            w.owner.movementIntent(null);
            w.orderProgressPosition = null;
            w.owner.workStatus("Жду, пока ты вернёшься.");
            return;
        }
        w.owner.movementIntent(player.blockPosition());
        w.owner.getLookControl().setLookAt(player, 30, 30);
        if (w.owner.distanceToSqr(player) > 3.2 * 3.2 || !w.owner.hasLineOfSight(player)) {
            if (climb.running()) {
                if (climb.tick(level, player)) return;
                legsFailedAt = null; legsWalked = false; closing = false;
            }
            boolean walking = w.owner.travel().goal() != null;
            // In a jump the leg stays as it is.
            if (walking && !w.owner.onGround() && !w.owner.isInWater()) return;
            // In legs round walls and ridges, as far as the way goes, like «иди ко мне» (CompanionComeBack): a short
            // search would give up while the way round is longer than it walks.
            if (closing && !w.route.legOver()) {
                w.owner.workStatus("Несу тебе вещи.");
                if (w.orderHasStalled(level, 240)) w.finish(false, "Не смог к тебе подойти, вещи остались у меня.");
                return;
            }
            closing = false;
            boolean elsewhere = legsFailedAt == null || !legsFailedAt.closerThan(w.owner.blockPosition(), 3);
            if ((walking || elsewhere) && (w.owner.onGround() || w.owner.isInWater())) {
                // Asked on without new legs: their searches took the ticks' cells from the answer, and where blocks change nearby it came after
                // the self-rescue had begun to pile blocks up to a player on a pillar.
                var step = legsWalked && player.blockPosition().equals(asked) ? CompanionTravel.Step.FAILED : w.route.follow(player.blockPosition(), 3);
                asked = null;
                if (step == CompanionTravel.Step.WALKING) { legsWalked = true; if (!w.owner.travel().searchOnly()) w.orderProgressPosition = null; w.owner.workStatus("Несу тебе вещи."); return; }
                w.owner.travel().reset();
                w.owner.movementIntent(player.blockPosition());
                // Near by the legs' measure (to the block's centre) is not yet in hand-over reach (to his feet) and sight: a short step
                // through the route to the free cells round his feet (exact cells: with accuracy 1 he stayed behind the corner), as far as it goes.
                if (step == CompanionTravel.Step.NEAR) {
                    var feet = player.blockPosition();
                    java.util.Set<BlockPos> round = new java.util.HashSet<>();
                    for (BlockPos cell : new BlockPos[]{feet, feet.north(), feet.south(), feet.east(), feet.west()})
                        if (standable(level, cell)) round.add(cell);
                    var close = w.route.toCells(round, 0);
                    if (close == null || close.getNodeCount() <= 1 || close.getNodeCount() > 12) {
                        // The short step does not come (a wall between, the door far aside): on through the route to those cells, as far as it goes.
                        var reach = w.route.cells(round, 0);
                        if (reach.busy()) { w.owner.workStatus("Несу тебе вещи."); return; }
                        close = reach.found() && reach.path().getNodeCount() > 1 ? reach.path() : null;
                    }
                    if (close != null) { w.route.walk(close); closing = true; legsWalked = true; w.orderProgressPosition = null; w.owner.workStatus("Несу тебе вещи."); return; }
                }
                boolean walked = legsWalked;
                legsWalked = false;
                // Legs that went and then stood half a minute without coming closer: the end (the player is out of reach, like behind
                // a closed wall).
                if (step == CompanionTravel.Step.FAILED && walked) {
                    Boolean none = w.route.noWay(player.blockPosition());
                    if (none == null) { legsWalked = true; asked = player.blockPosition(); return; }
                    if (climb.startWhenStuck(player, none)) return;
                    w.finish(false, (none ? "Не могу к тебе пройти, вещи остались у меня."
                            : "Не смог к тебе подойти: застрял на " + w.owner.blockPosition().toShortString() + ". Вещи остались у меня.") + climb.whyText());
                    return;
                }
                // No leg at all from here (down a mine, game 28.10): the self-rescue takes the walk over while the work waits (the
                // hand-over does not give up at once without a leg); new legs only from another spot.
                if (step == CompanionTravel.Step.FAILED) legsFailedAt = w.owner.blockPosition();
            }
            if (w.orderHasStalled(level, 240)) {
                Boolean none = w.route.noWay(player.blockPosition());
                if (none == null) return;
                if (climb.startWhenStuck(player, none)) return;
                w.finish(false, (none ? "Не могу к тебе пройти, вещи остались у меня." : "Не смог к тебе подойти, вещи остались у меня.") + climb.whyText());
                return;
            }
            w.owner.workStatus("Несу тебе вещи.");
            return;
        }
        if (w.owner.travel().goal() != null) w.owner.travel().reset();
        w.owner.getNavigation().stop();
        // His own hand comes back before the throw (a pickaxe out to climb, a sword to fight on the way): what he held stays his,
        // and the tool goes into the bag and with it; so the bag is counted again, not by what it held before.
        if ((all() || w.requestedCount == CompanionWholeStock.EVERY) && !ItemStack.isSameItemSameComponents(w.owner.getMainHandItem(), handAtStart)) {
            if (handAtStart.isEmpty()) w.owner.unequipForSupport("mainhand");
            else {
                // The very stack he held, not the first of its item (as CompanionEquipment.putToolAway does).
                ItemStack same = w.owner.companionInventory.stream().filter(stack -> ItemStack.isSameItemSameComponents(stack, handAtStart)).findFirst().orElse(ItemStack.EMPTY);
                if (!same.isEmpty()) w.owner.equipment.equipStackForWork(same);
                else w.owner.equipForSupport(BuiltInRegistries.ITEM.getKey(handAtStart.getItem()).toString());
            }
            w.owner.forgetKeptHand();
        }
        int left = all() ? Integer.MAX_VALUE : Math.min(w.requestedCount, carried), given = 0;
        ItemStack shown = ItemStack.EMPTY;
        boolean spawnRefused = false;
        java.util.List<ItemStack> tossed = new java.util.ArrayList<>();
        // Give from the bag first; the tool in his own hand goes only if nothing else is left, or if it is the one just made (giftOrder).
        boolean keepMain = keptInHand(w.owner.getMainHandItem()), keepOff = keptInHand(w.owner.getOffhandItem());
        String kept = keepMain && giftMatches(w.owner.getMainHandItem()) || keepOff && giftMatches(w.owner.getOffhandItem())
                ? " В руке оставил себе одну штуку." : "";
        for (int index : plainFirst(giftOrder())) {
            if (left <= 0) break;
            EquipmentSlot hand = index < w.owner.getContainerSize() ? null : handAt(index);
            ItemStack stack = hand == null ? w.owner.getItem(index) : w.owner.getItemBySlot(hand);
            if (!giftMatches(stack) || hand == EquipmentSlot.MAINHAND && keepMain || hand == EquipmentSlot.OFFHAND && keepOff) continue;
            ItemStack gift = stack.split(Math.min(Math.min(left, stack.getCount()), bundled() ? templateOf(stack).getCount() : Integer.MAX_VALUE));
            if (hand != null && stack.isEmpty()) w.owner.setItemSlot(hand, ItemStack.EMPTY);
            var operation = w.owner.goals().prepareGift(w.taskId, gift);
            shown = gift.copyWithCount(1);
            var entity = toss(level, w.owner, player, gift);
            if (!level.addFreshEntity(entity)) {
                // Spawn refusal must not consume the real item or acknowledge delivery.
                stack.grow(gift.getCount());
                if (hand != null) w.owner.setItemSlot(hand, stack);
                if (w.sample == null || given == 0) {
                    w.finish(false, "Не удалось бросить предмет. Он остался у меня."); return;
                }
                spawnRefused = true;
                break;
            }
            left -= gift.getCount(); given += gift.getCount();
            CompanionBreakBlock.add(tossed, gift);
            if (bundled()) templateOf(gift).shrink(gift.getCount());
            w.owner.goals().giftSpawned(operation, entity.getUUID());
        }
        for (ItemStack gift : tossed) w.owner.forPlayer.given(id(gift)); // the order may name only its kind
        tossed.forEach(w.brewing::handedOver);
        w.owner.setChanged();
        w.owner.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        w.owner.animateAction(3, player.blockPosition(), shown);
        level.playSound(null, w.owner.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, .4F, .8F);
        CompanionAgendaDiamonds.givenByWord(w.owner, player.getUUID(), w.taskId, tossed.stream().filter(stack -> stack.is(Items.DIAMOND)).mapToInt(ItemStack::getCount).sum());
        // Fewer than asked for: said with no number (that of the plan is often not the player's), unless it was «всё» or the line about the bow says what is left.
        if (given < w.requestedCount && w.requestedCount != CompanionWholeStock.EVERY && bowNote(shown).isEmpty()) kept += " Больше в сумке нет.";
        if (w.sample != null) {
            String message = "Вот, держи «" + CompanionWork.itemName(w.requestedItem) + "» ×" + given + ".";
            if (given < w.requestedCount) message += spawnRefused ? " Остальное не удалось бросить, оно у меня."
                    : " Нашёл " + given + " из " + w.requestedCount + ".";
            w.finish(new CompanionActionResult(given == w.requestedCount, message + w.sample.craftNote())
                    .withEvidence(new CompanionActionResult.Evidence(w.taskId, "give_items", w.requestedItem, given, player.getUUID(), null, null)));
            return;
        }
        w.finish(CompanionActionResult.ok(bundled() ? "Бросил тебе " + list(tossed) + " — подбери у ног." + note
                : all() ? "Бросил тебе всё из сумки, " + given + " шт. — подбери у ног." : "Бросил тебе " + sorts(tossed) + " — подбери у ног." + bowNote(shown) + kept)
                .withEvidence(new CompanionActionResult.Evidence(w.taskId, "give_items", w.requestedItem, given, player.getUUID(),
                        w.owner.goals().ownsWork(w.taskId) ? w.owner.goals().operation() : null, w.owner.goals().ownsWork(w.taskId) ? w.owner.goals().giftEntity() : null)));
    }

    /** A real item thrown from his eyes towards the player, which only the player can pick up; the caller adds it to the level. */
    static net.minecraft.world.entity.item.ItemEntity toss(ServerLevel level, CompanionEntity c, net.minecraft.server.level.ServerPlayer player, ItemStack gift) {
        var eye = c.getEyePosition();
        var toward = player.position().add(0, .3, 0).subtract(eye).normalize().scale(.3);
        var entity = new net.minecraft.world.entity.item.ItemEntity(level, eye.x, eye.y - .3, eye.z, gift);
        entity.setDeltaMovement(toward.x, .2, toward.z);
        entity.setPickUpDelay(10);
        entity.setTarget(player.getUUID()); // only the player can pick it up
        entity.getPersistentData().putBoolean("aicompanion:gift", true);
        return entity;
    }

    /** Arrows given away from under his own bow: said how many are left for it, so the shortage is not a surprise in the next fight. */
    private String bowNote(ItemStack given) {
        if (!(given.getItem() instanceof net.minecraft.world.item.ArrowItem)) return "";
        boolean bow = w.owner.getMainHandItem().getItem() instanceof net.minecraft.world.item.BowItem;
        int arrows = 0;
        for (ItemStack stack : w.owner.companionInventory) {
            bow |= stack.getItem() instanceof net.minecraft.world.item.BowItem;
            if (stack.getItem() instanceof net.minecraft.world.item.ArrowItem) arrows += stack.getCount();
        }
        return bow ? (arrows == 0 ? " Для лука у меня стрел не осталось." : " Для лука у меня осталось стрел: " + arrows + ".") : "";
    }

    void packBench(ServerLevel level) {
        if (w.packTarget == null) {
            boolean pickedUp = w.items.countCarried(Items.CRAFTING_TABLE) > w.packedBenchBefore;
            String note = pickedUp ? " Походный верстак забрал с собой."
                    : " Разобранный верстак пока не подобрал" + (w.packedBenchFrom == null ? "." : " на " + w.packedBenchFrom.toShortString() + ".");
            w.finish(new CompanionActionResult(w.packResult.success(), w.packResult.message() + note, w.packResult.status(), w.packResult.evidence())); return;
        }
        if (!level.hasChunkAt(w.packTarget) || !level.getBlockState(w.packTarget).is(Blocks.CRAFTING_TABLE)) {
            if (level.hasChunkAt(w.packTarget)) w.mine.taken(w.packTarget);
            w.packTarget = null; w.finish(w.packResult); return;
        }
        if (!w.owner.onGround() && !w.owner.isInWater()) return;
        String left = " Походный верстак оставил на " + w.packTarget.toShortString() + ".";
        if (w.orderHasStalled(level, 300)) { BlockPos at = w.packTarget; w.packTarget = null;
            w.finish(new CompanionActionResult(w.packResult.success(), w.packResult.message() + " Походный верстак оставил на " + at.toShortString() + ".", w.packResult.status(), w.packResult.evidence())); return; }
        w.owner.movementIntent(w.packTarget);
        w.owner.getLookControl().setLookAt(w.packTarget.getX() + .5D, w.packTarget.getY() + .5D, w.packTarget.getZ() + .5D);
        int reach = w.items.reachBlock(level, w.packTarget, true);
        if (reach < 0) { w.packTarget = null; w.finish(new CompanionActionResult(w.packResult.success(), w.packResult.message() + left, w.packResult.status(), w.packResult.evidence())); return; }
        if (reach == 0) return;
        if (!CompanionMiningNavigation.preservesAutonomousReturn(w.owner, w.packTarget)) {
            w.packTarget = null; w.finish(new CompanionActionResult(w.packResult.success(), w.packResult.message() + left + " Он нужен для обратного хода.", w.packResult.status(), w.packResult.evidence())); return;
        }
        switch (takeUp(level, w.packTarget)) {
            case Taking.WORKING -> { }
            case FULL -> { w.packTarget = null;
                w.finish(new CompanionActionResult(w.packResult.success(), w.packResult.message() + left + " В сумке нет места.", w.packResult.status(), w.packResult.evidence())); }
            case DONE -> {
                w.mine.taken(w.packTarget);
                w.packedBenchFrom = w.packTarget;
                w.packTarget = null; // finished on the next tick, once the dropped bench has been picked up
            }
        }
    }

    enum Taking { WORKING, FULL, DONE }

    /** One tick of taking a block of his own up by hand, in reach: the tool for it, the cracks, then the drop falls to be picked up. */
    Taking takeUp(ServerLevel level, BlockPos pos) { return takeUp(level, pos, "Забираю свой походный верстак."); }

    Taking takeUp(ServerLevel level, BlockPos pos, String status) {
        w.owner.getNavigation().stop();
        BlockState state = level.getBlockState(pos);
        w.owner.selectToolForBlock(state);
        w.owner.workStatus(status);
        ItemStack tool = w.owner.getMainHandItem();
        var drops = CompanionTools.drops(state, level, pos, level.getBlockEntity(pos), w.owner, tool);
        // Before the cracks, on every call: a second call in the same tick makes no crack progress, and a FULL known only once they are done read as WORKING there and held a walk in front of the block.
        if (!w.items.canStore(drops)) { w.breaking.reset(); return Taking.FULL; }
        if (!w.breaking.tick(level, pos)) return Taking.WORKING;
        if (!level.destroyBlock(pos, false, w.owner, 512)) return Taking.WORKING;
        CompanionTools.wearOnBreak(tool, level, state, pos, w.owner);
        w.owner.dropHarvest(pos, drops);
        if (state.is(Blocks.CRAFTING_TABLE)) keepForHim(level, pos);
        w.breaking.reset();
        return Taking.DONE;
    }

    private static final String KEPT_UNTIL = "aicompanion:kept_until";
    /** Long enough for him to step onto the drop; after it the thing is anybody's again, whatever became of him. */
    private static final int KEPT_TICKS = 200;

    /** A player standing against the block would have the drop before him. */
    private void keepForHim(ServerLevel level, BlockPos pos) {
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos), found -> CompanionLoot.harvestedBy(found, w.owner) && found.getItem().is(Items.CRAFTING_TABLE)))
            item.getPersistentData().putLong(KEPT_UNTIL, level.getGameTime() + KEPT_TICKS);
    }

    /** No player picks it up while the companion it was taken up by is alive, still wants it and the time has not run out. */
    public static void keepTakenUp(ItemEntityPickupEvent.Pre event) {
        ItemEntity item = event.getItemEntity();
        var data = item.getPersistentData();
        if (item.level() instanceof ServerLevel level && level.getGameTime() < data.getLong(KEPT_UNTIL) && data.hasUUID(CompanionLoot.HARVESTER)
                && level.getEntity(data.getUUID(CompanionLoot.HARVESTER)) instanceof CompanionEntity companion && companion.isAlive())
            event.setCanPickup(TriState.FALSE);
    }
}
