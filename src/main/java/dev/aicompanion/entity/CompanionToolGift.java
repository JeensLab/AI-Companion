package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A tool or a sword the player threw to him (ticket 77): better than his best one is used, a second one is a spare, a third one
 * that is no better than either of those two is thrown back to the giver, from the hand-over's own reach and only where it cannot be
 * lost. Following, he walks up to a giver a few steps off first. Only what was just given is ever thrown; a named or enchanted one never is. While
 * he has an order, a goal or a fight he keeps it without a word. Nothing is saved: after a reload he simply keeps what he has.
 * Armor better than his own goes on him at once, whatever he is at, and is never thrown back.
 */
public final class CompanionToolGift {
    /** A tool or a sword, as the pick of the spare and the judgement of a gift see it. */
    private enum Kind {
        PICKAXE(ItemTags.PICKAXES), AXE(ItemTags.AXES), SHOVEL(ItemTags.SHOVELS), HOE(ItemTags.HOES), SWORD(ItemTags.SWORDS);

        final TagKey<Item> tag;
        Kind(TagKey<Item> tag) { this.tag = tag; }
    }

    /** {@code stack}: a copy as it was picked up, found again in the bag or the hands by its components. */
    private record Gift(ItemStack stack, Kind kind, UUID giver, long at) { }

    /** A pile thrown at once is judged together, this long after the last of it was taken up. */
    private static final int SETTLE_TICKS = 20;
    /** How long a return waits for the giver to be near and in sight before he keeps the thing. */
    private static final int RETURN_TICKS = 200;
    private static final int KEEP_TICKS = 20 * 60, CALM_TICKS = 100, FIGHT_RADIUS = 8, HURT_OWNER = 6;
    /** The hand-over's own reach (CompanionHandOver): a toss from farther falls short of the player and despawns. */
    private static final double REACH_SQR = 3.2 * 3.2, REACH_HEIGHT = 1.5;
    /** How far off a giver he still walks up to. */
    private static final double WALK_SQR = 12 * 12;
    /** By owner: the companions for which «оставь себе» has something to mean. Read by the client's thread of the same game; weak, so that a world left behind is not kept in memory. */
    private static final Map<UUID, WeakReference<CompanionToolGift>> OPEN = new ConcurrentHashMap<>();

    private final CompanionEntity c;
    private final List<Gift> waiting = new ArrayList<>();
    /** The player's switch, pushed by every sync (CompanionPreferences). */
    private boolean on = true;
    /** What went back lately, and what of it he was then told to keep if it comes again. */
    private final Set<Kind> returned = EnumSet.noneOf(Kind.class), kept = EnumSet.noneOf(Kind.class);
    private long returnedAt, keptUntil;
    private volatile long openUntil;
    /** A tool is to go back and the giver is out of reach; where the giver stood when the way to them was last searched. */
    private boolean due;
    private BlockPos asked;
    /** When the last piece of a thrown set went on, till he has said so, and till when he does not say it again: one line for a set thrown piece by piece. */
    private long worn, thankedUntil;

    CompanionToolGift(CompanionEntity c) { this.c = c; }

    public static void setOn(CompanionEntity c, boolean on) {
        c.equipment.gifts.on = on;
        if (!on) c.equipment.gifts.forget();
    }

    /** «Это тебе», «оставь себе»: what waits to go back stays; what has just gone back he keeps if it is thrown again. The answer to say. */
    public static String keep(CompanionEntity c) {
        CompanionToolGift gifts = c.equipment.gifts;
        long now = c.level().getGameTime();
        gifts.stopWaiting();
        boolean again = !gifts.returned.isEmpty() && now - gifts.returnedAt < KEEP_TICKS;
        if (again) {
            gifts.kept.addAll(gifts.returned);
            gifts.keptUntil = now + KEEP_TICKS;
        }
        gifts.refresh();
        return again ? "Ладно. Подбери и брось ещё раз — оставлю себе." : "Ладно, оставлю себе. Спасибо!";
    }

    /** Whether a gift of this player waits to be judged or went back within the last minute: only then the words are an answer to it. */
    public static boolean open(UUID owner) {
        WeakReference<CompanionToolGift> held = OPEN.get(owner);
        CompanionToolGift gifts = held == null ? null : held.get();
        return gifts != null && !gifts.c.isRemoved() && gifts.c.level().getGameTime() < gifts.openUntil;
    }

    /** An order of the player: whatever was to go back stays, and the words are about the order again. */
    void forget() {
        stopWaiting();
        returned.clear();
        openUntil = 0;
    }

    private void refresh() {
        openUntil = !waiting.isEmpty() ? waiting.getLast().at + RETURN_TICKS + 20 : returned.isEmpty() ? 0 : returnedAt + KEEP_TICKS;
    }

    /** Called as he takes a drop up, with the stack as it lay. */
    void received(ItemEntity fell) {
        var data = fell.getPersistentData();
        if (data.getBoolean(CompanionPlayersThings.MARK)
                || data.hasUUID(CompanionBag.BELONGINGS) || data.hasUUID(CompanionBag.BELONGINGS_SPOT)) return;
        // Only what a player threw has a thrower: a block's drop, a mob's loot and a death's scatter have none or a mob.
        if (!(fell.getOwner() instanceof ServerPlayer giver) || !giver.getUUID().equals(c.getOwnerId())) return;
        if (c.equipment.wearGift(fell.getItem())) { worn = c.level().getGameTime(); return; }
        Kind kind = kind(fell.getItem());
        if (!on || kind == null || kept.contains(kind) && c.level().getGameTime() < keptUntil || busy()) return;
        waiting.add(new Gift(fell.getItem().copy(), kind, giver.getUUID(), c.level().getGameTime()));
        OPEN.put(giver.getUUID(), new WeakReference<>(this));
        refresh();
    }

    /** Once a second; nothing to do unless a gift waits. */
    void tick() {
        if (worn != 0 && c.level().getGameTime() - worn >= SETTLE_TICKS) {
            worn = 0;
            if (c.level().getGameTime() >= thankedUntil) c.autonomySay("О, броня! Уже на мне, спасибо.", false);
            thankedUntil = c.level().getGameTime() + KEEP_TICKS;
        }
        if (waiting.isEmpty() || !(c.level() instanceof ServerLevel level)) return;
        if (busy()) { stopWaiting(); refresh(); return; }
        long age = level.getGameTime() - waiting.getLast().at;
        if (age < SETTLE_TICKS) return;
        List<ItemStack> found = new ArrayList<>();
        List<Gift> gifts = new ArrayList<>();
        for (Gift gift : waiting) {
            // Used, given away or broken meanwhile: it is not the thing that was given any more.
            for (ItemStack stack : carried()) if (ItemStack.isSameItemSameComponents(stack, gift.stack) && found.stream().noneMatch(other -> other == stack)) {
                found.add(stack); gifts.add(gift); break;
            }
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < gifts.size(); i++) order.add(i);
        order.sort((a, b) -> better(gifts.get(b).kind).compare(found.get(b), found.get(a)));
        // His own of the kind: not the gifts, and not what he carries for the player.
        List<ItemStack> own = new ArrayList<>();
        for (ItemStack stack : carried()) if (!c.carriedForPlayer(stack) && found.stream().noneMatch(other -> other == stack)) own.add(stack);
        List<ItemStack> back = new ArrayList<>();
        Set<Kind> kinds = EnumSet.noneOf(Kind.class);
        ServerPlayer giver = null;
        boolean better = false;
        for (int i : order) {
            ItemStack stack = found.get(i);
            Gift gift = gifts.get(i);
            List<ItemStack> same = own.stream().filter(mine -> mine.is(gift.kind.tag)).sorted(better(gift.kind).reversed()).toList();
            if (same.isEmpty() || better(gift.kind).compare(stack, same.getFirst()) > 0) better = true;
            // Thrown back only when it is no better than either of the two he keeps.
            else if (same.size() >= 2 && better(gift.kind).compare(stack, same.get(1)) <= 0
                    && !stack.isEnchanted() && !stack.has(DataComponents.CUSTOM_NAME)) {
                giver = level.getServer().getPlayerList().getPlayer(gift.giver);
                back.add(stack);
                kinds.add(gift.kind);
                continue;
            }
            own.add(stack);
        }
        boolean silent = false;
        if (!back.isEmpty()) {
            boolean late = age >= RETURN_TICKS;
            if (!late && !reachable(level, giver)) { due = true; return; }
            // Too late, or no room in the giver's bag: it would lie there until it is gone. He keeps it and says nothing.
            if (late || giver.getInventory().items.stream().filter(ItemStack::isEmpty).count() < back.size()) {
                back.clear();
                silent = true;
            }
        }
        stopWaiting();
        ItemStack shown = ItemStack.EMPTY;
        for (ItemStack stack : back) {
            ItemStack thrown = stack.copy();
            if (!level.addFreshEntity(CompanionHandOver.toss(level, c, giver, thrown))) continue;
            remove(stack);
            shown = thrown.copyWithCount(1);
        }
        if (!shown.isEmpty()) {
            returnedAt = level.getGameTime();
            returned.clear();
            returned.addAll(kinds);
            c.setChanged();
            c.swing(InteractionHand.MAIN_HAND);
            c.animateAction(3, giver.blockPosition(), shown);
            level.playSound(null, c.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, .4F, .8F);
            c.autonomySay("Мне хватает двух, да и те не хуже. Держи назад!", false);
        } else if (better) c.autonomySay("О, хорошая штука! Беру в дело.", false);
        else if (!found.isEmpty() && !silent) c.autonomySay("Спасибо, будет на запас.", false);
        refresh();
    }

    /**
     * A gift waits and its giver is about, within a dozen blocks: following, his legs are the return's (FollowPlayerGoal), so that
     * no stroll takes him off. A fight or danger ends it at once, and he keeps the thing.
     */
    boolean holdsFor(ServerPlayer owner) {
        if (waiting.isEmpty() || !waiting.getLast().giver.equals(owner.getUUID()) || !owner.isAlive() || owner.isSpectator()
                || owner.level() != c.level() || c.level().getGameTime() - waiting.getLast().at >= RETURN_TICKS
                || c.distanceToSqr(owner) > WALK_SQR) return false;
        if (!busy()) return true;
        stopWaiting();
        refresh();
        return false;
    }

    /**
     * One tick of the walk up to the giver: a plain way only (the search neither digs nor bridges here), asked once and again only
     * when the giver has moved over three blocks. With no such way he stays where he is.
     */
    void walkBack(ServerPlayer giver) {
        if (!(c.level() instanceof ServerLevel level)) return;
        var nav = (CompanionNavigation) c.getNavigation();
        if (!due) { nav.stop(); return; }
        if (reachable(level, giver)) { nav.stop(); tick(); return; }
        if (!c.onGround() || asked != null && giver.blockPosition().distSqr(asked) <= 9) return;
        // Not the following's own way to the same player, which may dig or bridge: the search would hand it on.
        nav.stop();
        Path way = nav.search(Set.of(giver.blockPosition()), 2);
        if (way == CompanionNavigation.BUSY) return;
        asked = giver.blockPosition();
        if (way != null && way.canReach() && onFoot(level, way)) c.work.route.walk(way);
    }

    /** No water, no ladder or vine, and no jump over a gap (lava, a drop) on the way. */
    private static boolean onFoot(ServerLevel level, Path way) {
        for (int i = 0; i < way.getNodeCount(); i++) {
            BlockPos cell = way.getNodePos(i);
            var state = level.getBlockState(cell);
            if (!state.getFluidState().isEmpty() || state.is(BlockTags.CLIMBABLE)) return false;
            if (i == 0) continue;
            BlockPos from = way.getNodePos(i - 1);
            if (Math.abs(cell.getX() - from.getX()) > 1 || Math.abs(cell.getZ() - from.getZ()) > 1) return false;
        }
        return true;
    }

    private void stopWaiting() {
        waiting.clear();
        due = false;
        asked = null;
    }

    /**
     * How good a thing of the kind is, wear aside. A tool by its full durability first: it rises with the material, while speed does not
     * (gold digs, chops and tills faster than diamond, and breaks at once); then by the game's own speed, Efficiency with it. A sword by
     * its blow, as he picks a weapon.
     */
    static long power(CompanionEntity c, ItemStack stack) {
        Kind kind = kind(stack);
        if (kind == null) return 0;
        return switch (kind) {
            case PICKAXE -> tool(c, stack, Blocks.STONE);
            case AXE -> tool(c, stack, Blocks.OAK_LOG);
            case SHOVEL -> tool(c, stack, Blocks.DIRT);
            case HOE -> tool(c, stack, Blocks.HAY_BLOCK);
            case SWORD -> (long) (c.equipment.meleeScore(stack) / CompanionCombat.attackSpeed(stack) / 10000);
        };
    }

    private static long tool(CompanionEntity c, ItemStack stack, net.minecraft.world.level.block.Block block) {
        return stack.getMaxDamage() * 100_000L + Math.round(CompanionTools.breakSpeed(c, stack, block.defaultBlockState()) * 10);
    }

    /** Whether it is a tool of the four classes or a sword. */
    static boolean toolKind(String kind) {
        return java.util.Arrays.stream(Kind.values()).anyMatch(k -> k.name().equalsIgnoreCase(kind));
    }

    private Comparator<ItemStack> better(Kind kind) {
        return Comparator.<ItemStack>comparingLong(stack -> power(c, stack)).thenComparingInt(stack -> stack.getMaxDamage() - stack.getDamageValue());
    }

    private static Kind kind(ItemStack stack) {
        for (Kind kind : Kind.values()) if (stack.is(kind.tag)) return kind;
        return null;
    }

    private boolean busy() {
        if (c.busyForOrders() || c.goals().outstanding() || CompanionAgenda.suppressesDeeds(c) || CompanionAgenda.requestRunning(c)
                || c.recovery.active() || c.getTarget() != null || c.isOnFire()
                || c.getLastHurtByMob() != null && c.tickCount - c.getLastHurtByMobTimestamp() < CALM_TICKS) return true;
        ServerPlayer owner = c.getOwnerPlayer();
        if (owner != null && owner.isAlive() && owner.getHealth() < HURT_OWNER) return true;
        return !c.level().getEntitiesOfClass(Monster.class, c.getBoundingBox().inflate(FIGHT_RADIUS),
                monster -> CompanionHostiles.observed(c, monster, FIGHT_RADIUS)).isEmpty();
    }

    private boolean reachable(ServerLevel level, ServerPlayer giver) {
        return giver != null && giver.isAlive() && !giver.isSpectator() && giver.level() == c.level()
                && c.distanceToSqr(giver) <= REACH_SQR && Math.abs(giver.getY() - c.getY()) <= REACH_HEIGHT
                && c.hasLineOfSight(giver) && safeBetween(level, giver.position());
    }

    /** No lava, fire, cactus or drop in the cells from him to the player, nor in the one past the player, where a toss may come down. */
    private boolean safeBetween(ServerLevel level, Vec3 to) {
        Vec3 from = c.position(), way = new Vec3(to.x - from.x, 0, to.z - from.z);
        double length = way.length();
        Vec3 step = length < .01 ? Vec3.ZERO : way.scale(1 / length);
        double y = Math.min(from.y, to.y) + .01;
        for (double at = 0; at <= length + 1; at += .25) {
            BlockPos cell = BlockPos.containing(from.x + step.x * at, y, from.z + step.z * at);
            for (BlockPos pos : new BlockPos[]{cell.below(), cell, cell.above()}) {
                var state = level.getBlockState(pos);
                if (state.getFluidState().is(FluidTags.LAVA) || state.is(BlockTags.FIRE) || state.is(Blocks.CACTUS)) return false;
            }
            if (level.getBlockState(cell).getCollisionShape(level, cell).isEmpty() && level.getFluidState(cell).isEmpty()
                    && level.getBlockState(cell.below()).getCollisionShape(level, cell.below()).isEmpty()
                    && level.getFluidState(cell.below()).isEmpty()) return false;
        }
        return true;
    }

    /** The tools and swords of the bag and of both hands, the stacks themselves. */
    private List<ItemStack> carried() {
        List<ItemStack> stacks = new ArrayList<>();
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (kind(c.getItem(slot)) != null) stacks.add(c.getItem(slot));
        for (ItemStack held : new ItemStack[]{c.getMainHandItem(), c.getOffhandItem()}) if (kind(held) != null) stacks.add(held);
        return stacks;
    }

    private void remove(ItemStack stack) {
        for (EquipmentSlot hand : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND})
            if (c.getItemBySlot(hand) == stack) { c.setItemSlot(hand, ItemStack.EMPTY); return; }
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot) == stack) { c.setItem(slot, ItemStack.EMPTY); return; }
    }
}
