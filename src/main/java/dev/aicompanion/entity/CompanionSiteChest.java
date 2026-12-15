package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionBuildPlacement.Site;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Map;

/** The inventory belongs to one confirmed plan. The chest model is part of the easel, never a free block. */
final class CompanionSiteChest extends SimpleContainer {
    private final CompanionEntity owner;
    private final Site site;
    private CompanionBuildStand stand;
    private boolean approaching;

    CompanionSiteChest(CompanionEntity owner, Site site) {
        super(27);
        this.owner = owner;
        this.site = site;
    }

    CompanionBuildStand stand(ServerLevel level) {
        if (stand == null) {
            var model = CompanionBuildPlacement.preview(level, site.name(), site.rotation());
            if (model != null) stand = CompanionBuildStand.at(model, site, level);
        }
        return stand;
    }

    private Vec3 center(ServerLevel level) {
        var at = stand(level);
        return at == null ? null : at.chestCenter();
    }

    private static boolean visible(LivingEntity who, Vec3 eye, Vec3 pos) {
        return who.level().clip(new ClipContext(eye, pos, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, who)).getType() == HitResult.Type.MISS;
    }

    @Override public boolean stillValid(Player player) {
        if (!(player instanceof ServerPlayer p) || p.isSpectator() || !p.getUUID().equals(owner.getOwnerId())
                || !owner.isAlive() || owner.level() != p.level() || !owner.work.buildPlans.accessible(site, this)
                || !p.serverLevel().hasChunkAt(site.corner()) || !site.corner().closerToCenterThan(p.position(), 32)) return false;
        var pos = center(p.serverLevel());
        return pos != null && p.getEyePosition().distanceToSqr(pos) <= 36 && visible(p, p.getEyePosition(), pos);
    }

    boolean open(ServerPlayer player) {
        if (!stillValid(player)) return false;
        return player.openMenu(new SimpleMenuProvider((id, inventory, p) -> ChestMenu.threeRows(id, inventory, this),
                Component.literal("Стройка · " + site.name()))).isPresent();
    }

    @Override public void startOpen(Player player) { sound(true); }
    @Override public void stopOpen(Player player) {
        sound(false);
        owner.work.buildPlans.closed(site, this);
    }

    private void sound(boolean open) {
        if (stand != null) owner.level().playSound(null, BlockPos.containing(stand.chestCenter()),
                open ? SoundEvents.CHEST_OPEN : SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, .5F, 1);
    }

    static boolean supplies(CompanionEntity owner, Container chest, Map<Item, Integer> need) {
        return chest != null && chest.hasAnyMatching(stack -> !stack.isEmpty() && need.getOrDefault(stack.getItem(), 0) > 0
                && owner.canStore(stack.copyWithCount(1)));
    }

    /** Use the same bounded walk and partial bag insertion as a take-items order. */
    CompanionHouse.Result fetch(ServerLevel level, Map<Item, Integer> need) {
        if (!supplies(owner, this, need)) {
            stopWalking();
            return null;
        }
        Vec3 pos = center(level);
        if (pos == null) return null;
        BlockPos block = BlockPos.containing(pos);
        if (owner.distanceToSqr(pos) > 3.2 * 3.2 || !visible(owner, owner.getEyePosition(), pos)) {
            if (!approaching) owner.work.resetApproach();
            approaching = true;
            owner.movementIntent(block);
            owner.workStatus("Иду за материалами к сундуку у чертежа.");
            if (owner.work.approach(level, block, 2.5, cell -> true, eye -> visible(owner, eye, pos))) return CompanionHouse.Result.working();
            stopWalking();
            return CompanionHouse.Result.failed("Не могу подойти к сундуку у чертежа. Освободи проход и нажми «Продолжить».");
        }
        stopWalking();
        ItemStack shown = take(owner, this, need);
        if (!shown.isEmpty()) {
            sound(true);
            owner.animateAction(3, block, shown.copyWithCount(1));
            owner.workStatus("Взял материалы из сундука у чертежа.");
            return CompanionHouse.Result.working();
        }
        return null;
    }

    /** Both sources use the same server-side transfer. Only what really fit leaves the chest. */
    static ItemStack take(CompanionEntity owner, Container source, Map<Item, Integer> need) {
        ItemStack shown = ItemStack.EMPTY;
        for (int i = 0; i < source.getContainerSize(); i++) {
            ItemStack stack = source.getItem(i);
            int amount = Math.min(stack.getCount(), need.getOrDefault(stack.getItem(), 0));
            if (amount <= 0) continue;
            var offered = stack.copyWithCount(amount);
            owner.storeLoot(offered);
            int moved = amount - offered.getCount();
            if (moved == 0) continue;
            need.merge(stack.getItem(), -moved, Integer::sum);
            shown = source.removeItem(i, moved);
        }
        if (!shown.isEmpty()) {
            // A fresh delivery can unlock a layer that had no reachable blocks on the previous pass.
            owner.work.templateHouse.skipAffordable = false;
            source.setChanged();
            owner.setChanged();
        }
        return shown;
    }

    boolean approaching() { return approaching; }

    void stopWalking() {
        if (!approaching) return;
        approaching = false;
        owner.getNavigation().stop();
        owner.movementIntent(null);
        owner.work.resetApproach();
    }

    void release(ServerLevel level) {
        stopWalking();
        var player = owner.getOwnerPlayer();
        if (player != null && player.containerMenu instanceof ChestMenu menu && menu.getContainer() == this)
            player.closeContainer();
        if (isEmpty()) return;
        Vec3 pos = center(level);
        if (pos == null) pos = site.corner().above().getCenter();
        for (var stack : removeAllItems()) {
            var drop = new ItemEntity(level, pos.x, pos.y, pos.z, stack);
            drop.setUnlimitedLifetime();
            drop.setDefaultPickUpDelay();
            level.addFreshEntity(drop);
        }
    }
}
