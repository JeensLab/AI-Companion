package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * A stack the player throws to him and that comes down a few steps short: he goes up to it and takes it, as a friend does, and need
 * not be told. Thrown some other way, down a hole, or while he is told to wait, it is a plain thing lying there, taken at a touch.
 */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID)
public final class CompanionThrownToHim {
    /** Nobody throws to him from farther off, and he walks no farther for it; up or down no more than a step. */
    private static final double THROW = 8, RISE = 1.5;
    /** The player faces him within thirty degrees; at arm's length any way will do. */
    private static final double TOWARDS = .86, ARM = 1.5;
    /** How long he may be busy (a fight, a climb) and still go for it. */
    private static final int KEEP = 20 * 30;

    private record Thrown(CompanionEntity c, ItemEntity item, long till) { }
    /** What is in the air or cannot be taken yet: empty nearly always, and then a tick costs nothing. */
    private static final List<Thrown> COMING = new ArrayList<>();

    private CompanionThrownToHim() { }

    @SubscribeEvent
    public static void onToss(ItemTossEvent event) {
        ItemEntity item = event.getEntity();
        // What falls out for want of room in the player's bag has no thrower: it is meant for nobody.
        if (!(event.getPlayer() instanceof ServerPlayer player) || item.getOwner() != player) return;
        CompanionEntity c = CompanionEvents.getOwnedCompanion(player);
        if (c != null && towards(player, c)) COMING.add(new Thrown(c, item, player.level().getGameTime() + KEEP));
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (!COMING.isEmpty()) COMING.removeIf(CompanionThrownToHim::settled);
    }

    private static boolean towards(ServerPlayer player, CompanionEntity c) {
        if (player.level() != c.level() || player.distanceToSqr(c) > THROW * THROW) return false;
        Vec3 way = c.position().subtract(player.position()).multiply(1, 0, 1);
        return way.length() < ARM || way.normalize().dot(Vec3.directionFromRotation(0, player.getYRot())) > TOWARDS;
    }

    /** True when there is nothing more to wait for: taken, gone, too late, or it has come down and he goes for it or lets it lie. */
    private static boolean settled(Thrown thrown) {
        CompanionEntity c = thrown.c;
        ItemEntity item = thrown.item;
        if (item.isRemoved() || c.isRemoved() || item.level() != c.level() || c.level().getGameTime() > thrown.till) return true;
        if (item.hasPickUpDelay() || !item.onGround() && !item.isInWater()) return false;
        if (c.distanceToSqr(item) > THROW * THROW || Math.abs(item.getY() - c.getY()) > RISE) return true;
        if (!free(c)) return false;
        c.loot.claimSampleDrop(item);
        return true;
    }

    /** With the player and at no order: at one the stack would count as gathered for it. Told to wait, he keeps his place. */
    private static boolean free(CompanionEntity c) {
        return c.pickUpNearby() && c.canCollectItems() && (c.isFollowing() || c.isProtecting()) && !c.hasActiveWorkOrder()
                && c.getTarget() == null && !c.isSelfRescuing() && !c.isPassenger() && !c.isSleeping();
    }
}
