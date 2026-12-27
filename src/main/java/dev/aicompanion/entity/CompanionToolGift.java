package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.component.DataComponents;

/**
 * A tool or a sword the player threw to him (ticket 77): better than his best one is used, a second one is a spare, a third one
 * that is no better is thrown back to the giver. Only what was just given is ever thrown; a named or enchanted one never is. While
 * he has an order, a goal or a fight he keeps it without a word. Nothing is saved: after a reload he simply keeps what he has.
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
    private static final double REACH_SQR = 6 * 6;

    private final CompanionEntity c;
    private final List<Gift> waiting = new ArrayList<>();
    /** The player's switch, pushed by every sync (CompanionPreferences). */
    private boolean on = true;
    private long keepUntil, returnedAt = Long.MIN_VALUE / 2;

    CompanionToolGift(CompanionEntity c) { this.c = c; }

    public static void setOn(CompanionEntity c, boolean on) {
        c.equipment.gifts.on = on;
        if (!on) c.equipment.gifts.forget();
    }

    /** «Это тебе», «оставь себе»: what waits to go back stays, and so does what is thrown in the next minute. The answer to say. */
    public static String keep(CompanionEntity c) {
        CompanionToolGift gifts = c.equipment.gifts;
        long now = c.level().getGameTime();
        gifts.forget();
        gifts.keepUntil = now + KEEP_TICKS;
        return now - gifts.returnedAt < KEEP_TICKS ? "Ладно. Подбери и брось ещё раз — оставлю себе." : "Ладно, оставлю себе. Спасибо!";
    }

    /** An order of the player: whatever was to go back stays. */
    void forget() { waiting.clear(); }

    /** Called as he takes a drop up, with the stack as it lay. */
    void received(ItemEntity fell) {
        var data = fell.getPersistentData();
        if (!on || c.level().getGameTime() < keepUntil || data.getBoolean(CompanionPlayersThings.MARK)
                || data.hasUUID(CompanionBag.BELONGINGS) || data.hasUUID(CompanionBag.BELONGINGS_SPOT)) return;
        // Only what a player threw has a thrower: a block's drop, a mob's loot and a death's scatter have none or a mob.
        if (!(fell.getOwner() instanceof ServerPlayer giver) || !giver.getUUID().equals(c.getOwnerId())) return;
        Kind kind = kind(fell.getItem());
        if (kind != null && !busy()) waiting.add(new Gift(fell.getItem().copy(), kind, giver.getUUID(), c.level().getGameTime()));
    }

    /** Once a second; nothing to do unless a gift waits. */
    void tick() {
        if (waiting.isEmpty() || !(c.level() instanceof ServerLevel level)) return;
        if (busy()) { forget(); return; }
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
        order.sort((a, b) -> better(gifts.get(b).kind).compare(found.get(b), found.get(a)) > 0 ? 1 : -1);
        // His own of the kind: not the gifts, and not what he carries for the player.
        List<ItemStack> own = new ArrayList<>();
        for (ItemStack stack : carried()) if (!c.carriedForPlayer(stack) && found.stream().noneMatch(other -> other == stack)) own.add(stack);
        List<ItemStack> back = new ArrayList<>();
        ServerPlayer giver = null;
        boolean better = false;
        for (int i : order) {
            ItemStack stack = found.get(i);
            Gift gift = gifts.get(i);
            List<ItemStack> same = own.stream().filter(mine -> mine.is(gift.kind.tag)).toList();
            if (same.isEmpty() || same.stream().allMatch(mine -> better(gift.kind).compare(stack, mine) > 0)) better = true;
            else if (same.size() >= 2 && !stack.isEnchanted() && !stack.has(DataComponents.CUSTOM_NAME)) {
                giver = level.getServer().getPlayerList().getPlayer(gift.giver);
                back.add(stack);
                continue;
            }
            own.add(stack);
        }
        if (!back.isEmpty() && !reachable(giver)) {
            if (age < RETURN_TICKS) return;
            back.clear();
        }
        waiting.clear();
        ItemStack shown = ItemStack.EMPTY;
        for (ItemStack stack : back) {
            ItemStack thrown = stack.copy();
            if (!level.addFreshEntity(CompanionHandOver.toss(level, c, giver, thrown))) continue;
            remove(stack);
            shown = thrown.copyWithCount(1);
        }
        if (!shown.isEmpty()) {
            returnedAt = level.getGameTime();
            c.setChanged();
            c.swing(InteractionHand.MAIN_HAND);
            c.animateAction(3, giver.blockPosition(), shown);
            level.playSound(null, c.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, .4F, .8F);
            c.autonomySay("Мне хватает двух, да и те не хуже. Держи назад!", false);
        } else if (better) c.autonomySay("О, хорошая штука! Беру в дело.", false);
        else if (!found.isEmpty()) c.autonomySay("Спасибо, будет на запас.", false);
    }

    /** How good a thing of the kind is for its work, wear aside: the game's own speeds, as he picks a tool for a block or a weapon. */
    static int power(CompanionEntity c, ItemStack stack) {
        Kind kind = kind(stack);
        if (kind == null) return 0;
        return switch (kind) {
            // Diamond ore: gold digs fastest and gets nothing from it.
            case PICKAXE -> (stack.isCorrectToolForDrops(Blocks.DIAMOND_ORE.defaultBlockState()) ? 10000 : 0) + speed(c, stack, Blocks.DIAMOND_ORE);
            case AXE -> speed(c, stack, Blocks.OAK_LOG);
            case SHOVEL -> speed(c, stack, Blocks.DIRT);
            case HOE -> speed(c, stack, Blocks.HAY_BLOCK);
            case SWORD -> (int) (c.equipment.meleeScore(stack) / CompanionCombat.attackSpeed(stack) / 10000);
        };
    }

    private static int speed(CompanionEntity c, ItemStack stack, net.minecraft.world.level.block.Block block) {
        return Math.round(CompanionTools.breakSpeed(c, stack, block.defaultBlockState()) * 10);
    }

    /** Whether it is a tool of the four classes or a sword. */
    static boolean toolKind(String kind) {
        return java.util.Arrays.stream(Kind.values()).anyMatch(k -> k.name().equalsIgnoreCase(kind));
    }

    private Comparator<ItemStack> better(Kind kind) {
        return Comparator.<ItemStack>comparingInt(stack -> power(c, stack)).thenComparingInt(stack -> stack.getMaxDamage() - stack.getDamageValue());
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

    private boolean reachable(ServerPlayer giver) {
        return giver != null && giver.isAlive() && !giver.isSpectator() && giver.level() == c.level()
                && c.distanceToSqr(giver) <= REACH_SQR && c.hasLineOfSight(giver);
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
