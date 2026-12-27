package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What fell out of the dead player, picked up so it does not despawn. Kept apart from his bag, so nothing of it is eaten, worn,
 * spent or stored, and nothing is marked on the items: once the player is beside him again it is tossed at the player's feet
 * as a gift only the player can take. Saved with him and dropped where he dies, like his own things.
 * The mined diamonds of his goal that could not be handed over in time are kept the same way (CompanionAgendaDiamonds).
 */
public final class CompanionPlayersThings {
    /** On a drop of the dead player (LivingDropsEvent): his to keep for the player, not loot of Oleg's. */
    static final String MARK = "aicompanion:players";
    /** A player's inventory and armour, with room for stacks the merge left split. */
    private static final int MAX_STACKS = 64;
    private static final double HAND_REACH = 3.2;
    /** How far from where the player fell his things are looked for, how far off Oleg may be then, and how long he goes after them. */
    private static final int LIE_WITHIN = 32, GOES_FROM = 64, FETCH_TICKS = 20 * 120;

    private final CompanionEntity c;
    private final List<ItemStack> held = new ArrayList<>();
    /** What of the player's he is carrying, for the price of a walk back to it. */
    List<ItemStack> held() { return List.copyOf(held); }

    /** Where the player died in this world, from then till his things are taken up or left; ticks left to go after them, 0 before he begins. Not saved. */
    private BlockPos fell;
    private int fetchTicks;

    CompanionPlayersThings(CompanionEntity c) { this.c = c; }

    /**
     * The player died here and woke in another world (a death in the Nether, a bed at home): his whole gear lay three steps from Oleg, who told him
     * to call and left without it. He takes it up as any drop, on foot, and keeps it for him.
     */
    void playerDied(BlockPos at) { fell = at; fetchTicks = 0; }

    /** Any later order ends it, and so does the player's return to this world. */
    void letLie() { fell = null; fetchTicks = 0; }

    /** Every tick with the player in another world (CompanionPortals). An order in hand goes first. False when there is nothing of the player's to go for. */
    boolean fetch(ServerLevel level, ServerPlayer player) {
        if (fell == null) return false;
        if (c.busyForOrders()) return true;
        if (fetchTicks == 0) {
            var things = lying(level);
            if (things.isEmpty() && held.isEmpty() || !fell.closerThan(c.blockPosition(), GOES_FROM) || !CompanionErrand.holdsChunks(c, level)) { letLie(); return false; }
            fetchTicks = FETCH_TICKS;
            if (!things.isEmpty()) tell(player, "Сейчас соберу твои вещи.");
            c.claimDrops(things);
        }
        // A world with no player in it stops ticking after fifteen seconds.
        level.resetEmptyTime();
        if (c.hasPendingLoot() && --fetchTicks > 0) return true;
        String where = " у " + fell.getX() + " " + fell.getY() + " " + fell.getZ() + ".";
        tell(player, (lying(level).isEmpty() ? held.isEmpty() ? "Твои вещи пропали, собрать нечего." : "Твои вещи у меня."
                : held.isEmpty() ? "До твоих вещей не добраться, лежат" + where : "Собрал, что смог достать, остальное лежит" + where) + " Позови через /companion summon.");
        letLie();
        return true;
    }

    private List<ItemEntity> lying(ServerLevel level) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(fell).inflate(LIE_WITHIN), item -> item.isAlive() && item.getPersistentData().getBoolean(MARK));
    }

    private void tell(ServerPlayer player, String text) { player.sendSystemMessage(Component.literal(c.getName().getString() + ": " + text)); }

    /** Takes what fits of the stack; the rest stays in it, on the floor. */
    public void keep(ItemStack stack) { keep(stack, "Подобрал твои вещи, отдам, когда подойдёшь."); }

    /** {@code said}: what he says over the first thing kept; null where the one who keeps it says it himself (the diamonds of his goal, CompanionAgendaDiamonds). */
    void keep(ItemStack stack, String said) {
        if (held.isEmpty() && said != null && fell == null) c.autonomySay(said, false);
        for (ItemStack kept : held) {
            if (!ItemStack.isSameItemSameComponents(kept, stack)) continue;
            int move = Math.min(stack.getCount(), kept.getMaxStackSize() - kept.getCount());
            kept.grow(move); stack.shrink(move);
            if (stack.isEmpty()) return;
        }
        if (held.size() < MAX_STACKS) { held.add(stack.copy()); stack.setCount(0); }
    }

    int count(net.minecraft.world.item.Item item) {
        int total = 0;
        for (ItemStack kept : held) if (kept.is(item)) total += kept.getCount();
        return total;
    }

    /** The player alive and within reach and sight: everything goes back at once, aimed at the player. */
    void tick(ServerLevel level) {
        if (held.isEmpty() || c.tickCount % 10 != 0) return;
        ServerPlayer player = c.getOwnerPlayer();
        if (player == null || !player.isAlive() || player.isSpectator() || player.level() != level
                || c.distanceToSqr(player) > HAND_REACH * HAND_REACH || !c.hasLineOfSight(player)) return;
        var eye = c.getEyePosition();
        var toward = player.position().add(0, .3, 0).subtract(eye).normalize().scale(.3);
        for (var it = held.iterator(); it.hasNext(); ) {
            var entity = new ItemEntity(level, eye.x, eye.y - .3, eye.z, it.next().copy());
            entity.setDeltaMovement(toward.x, .2, toward.z);
            entity.setPickUpDelay(10);
            entity.setTarget(player.getUUID()); // only the player can pick it up
            entity.getPersistentData().putBoolean("aicompanion:gift", true); // «подбери» never takes it back
            if (level.addFreshEntity(entity)) it.remove();
        }
        c.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        level.playSound(null, c.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, .4F, .8F);
        if (held.isEmpty()) c.autonomySay("Вот твои вещи, подбери у ног.", false);
    }

    /** He died: the player's things fall with his own, still marked as the player's, so he takes them up for the player again. */
    java.util.List<ItemEntity> drop(UUID spot) {
        java.util.List<ItemEntity> fallen = new java.util.ArrayList<>();
        for (ItemStack stack : held) {
            var item = c.spawnAtLocation(stack.copy(), 0.5F);
            if (item == null) continue;
            item.setUnlimitedLifetime();
            item.getPersistentData().putBoolean(MARK, true);
            if (spot != null) item.getPersistentData().putUUID(CompanionBag.BELONGINGS_SPOT, spot);
            fallen.add(item);
        }
        held.clear();
        return fallen;
    }

    /** A duplicate companion merged into this one hands its kept things over too. */
    void takeFrom(CompanionPlayersThings other) {
        for (ItemStack stack : other.held) {
            ItemStack rest = stack.copy();
            keep(rest);
            if (!rest.isEmpty() && c.level() instanceof ServerLevel level) net.minecraft.world.level.block.Block.popResource(level, c.blockPosition(), rest);
        }
        other.held.clear();
    }

    void save(CompoundTag tag) {
        if (held.isEmpty()) return;
        ListTag list = new ListTag();
        for (ItemStack stack : held) list.add(stack.save(c.level().registryAccess()));
        tag.put("PlayersThings", list);
    }

    /** Absent in older saves: nothing kept. */
    void load(CompoundTag tag) {
        held.clear();
        ListTag list = tag.getList("PlayersThings", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(MAX_STACKS, list.size()); i++)
            ItemStack.parse(c.level().registryAccess(), list.getCompound(i)).ifPresent(held::add);
    }
}
