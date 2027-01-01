package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** harvest_hive: combs to his shears or honey to his bottle from a full hive or nest, with a campfire burning under it. */
final class HiveChore implements Chore {
    private final CompanionChores ctx;
    /** The full hive he works, the combs cut so far and until when those at his feet are waited for, whether a campfire of his was set. */
    private BlockPos hive;
    private int due;
    private long settle;
    private boolean lit;
    /** He has stood where his hand reaches this hive: only then is a campfire of his spent under it. */
    private boolean reached;
    /** The cells a block is worked from, the block they are for, his walks to them. */
    private Set<BlockPos> stands = Set.of();
    private BlockPos standsOf;
    private int legs, waited, crowded;
    private Path path;
    /** Hives he found no way to, and what he says of them. */
    private final Set<BlockPos> skipped = new HashSet<>();
    private String missed;

    HiveChore(CompanionChores ctx) { this.ctx = ctx; }

    @Override public boolean accepts(Item item) { return item == Items.HONEYCOMB || item == Items.HONEY_BOTTLE; }

    @Override
    public void begin() {
        due = 0; settle = 0; lit = false; missed = null;
        skipped.clear();
        release();
    }

    @Override
    public void release() {
        hive = null;
        standsOf = null;
        path = null;
        stands = Set.of();
        legs = waited = crowded = 0;
        reached = false;
    }

    @Override public String suffix() { return lit ? CompanionChores.LEFT : ""; }

    @Override public String jobName() { return ctx.item() == Items.HONEYCOMB ? "сбор сот" : "сбор мёда"; }

    @Override
    public void tick(ServerLevel level) {
        CompanionEntity c = ctx.c();
        CompanionWork w = ctx.w();
        int got = ctx.got();
        long now = level.getGameTime();
        // The combs he cut lie at his feet: picked up before the next hive is looked for or the count is said.
        if (got < due && now < settle) return;
        boolean comb = ctx.item() == Items.HONEYCOMB;
        if (w.items.countCarried(comb ? Items.SHEARS : Items.GLASS_BOTTLE) == 0) { ctx.end(CompanionActionResult.blocked((comb ? "Ножниц нет: срезать соты нечем." : "Пустой бутылочки нет: набрать мёд не во что.") + ctx.part(got))); return; }
        if (hive != null && !CompanionChores.full(level.getBlockState(hive))) release();
        if (hive == null) {
            hive = CompanionChores.fullHive(c, level, skipped, true);
            if (hive == null) hive = CompanionChores.fullHive(c, level, skipped, false);
            if (hive == null) { ctx.out(got, missed == null ? "Рядом нет полного улья, под которым горит костёр или есть место для него. Пчёлы наполняют улей долго." : missed); return; }
        }
        if (!CampfireBlock.isSmokeyPos(level, hive)) {
            BlockPos fire = CompanionChores.hearth(level, hive, CompanionPicking.sites(c, level));
            if (fire == null) { skip("Под ульем не осталось места для костра, а без дыма пчёлы нападут."); return; }
            // Some cut already: obtain_item plans the rest again, a campfire first.
            if (w.items.countCarried(Items.CAMPFIRE) == 0) { ctx.out(got, "Под ульем нет дыма, а костра у меня нет: без дыма пчёлы нападут."); return; }
            // To the hive first: one he finds no way to (a nest over a trunk he cannot climb) gets no campfire of his.
            if (!reached) { if (!at(level, hive)) return; reached = true; }
            if (!at(level, fire)) return;
            // Someone stands under the hive (the player, a cow): no fire is set under their feet. They are waited for, not for ever.
            if (!level.isUnobstructed(net.minecraft.world.level.block.Blocks.CAMPFIRE.defaultBlockState(), fire, CollisionContext.empty())) {
                if (++crowded > CompanionChores.WAIT) skip("Под ульем кто-то стоит: костёр поставить некуда.");
                return;
            }
            ItemStack kit = w.items.takeCarried(Items.CAMPFIRE, 1);
            level.setBlock(fire, net.minecraft.world.level.block.Blocks.CAMPFIRE.defaultBlockState(), 3);
            dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), "block_placed", "entity", c.getUUID(), "block", "minecraft:campfire", "position", fire, "reason", "hive_smoke");
            c.animateAction(1, fire, kit);
            level.playSound(null, fire, net.minecraft.world.level.block.Blocks.CAMPFIRE.defaultBlockState().getSoundType().getPlaceSound(), SoundSource.BLOCKS, .7F, 1F);
            c.rememberPlaced(fire);
            c.setChanged();
            lit = true;
            w.cooldown = 6;
            return;
        }
        if (!at(level, hive)) return;
        BlockState state = level.getBlockState(hive);
        c.getLookControl().setLookAt(hive.getX() + .5, hive.getY() + .5, hive.getZ() + .5);
        if (comb) {
            if (!c.getMainHandItem().is(Items.SHEARS) && !c.equipForWork("minecraft:shears").success()) { ctx.end(CompanionActionResult.blocked(dev.aicompanion.CompanionFailureMessages.noRoomInHand("ножницы") + ctx.part(got))); return; }
            ItemStack shears = c.getMainHandItem();
            c.animateAction(3, hive, shears);
            level.playSound(null, hive, SoundEvents.BEEHIVE_SHEAR, SoundSource.BLOCKS, 1F, 1F);
            // The game's own three combs, at his feet as the wool is: under the hive they would lie on the campfire.
            c.dropHarvest(c.blockPosition(), List.of(new ItemStack(Items.HONEYCOMB, 3)));
            shears.hurtAndBreak(1, c, EquipmentSlot.MAINHAND);
            due += 3; settle = now + CompanionChores.SETTLE;
        } else {
            ItemStack bottle = w.items.takeCarried(Items.GLASS_BOTTLE, 1);
            c.animateAction(3, hive, bottle);
            level.playSound(null, hive, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1F, 1F);
            c.storeLoot(new ItemStack(Items.HONEY_BOTTLE));
        }
        // With the smoke under it the bees stay in and stay calm, as they do for a player.
        ((BeehiveBlock) state.getBlock()).resetHoneyLevel(level, state, hive);
        c.setChanged();
        w.cooldown = 8;
        release();
    }

    /** One tick of the walk to where the block is worked from: true once he stands there. A hive he finds no way to is passed over. */
    private boolean at(ServerLevel level, BlockPos block) {
        CompanionEntity c = ctx.c();
        CompanionRoute route = ctx.w().route;
        if (!block.equals(standsOf)) {
            standsOf = block; legs = waited = 0;
            // A hive has a body and is worked in sight; the cell of the campfire is empty yet: from the ground beside it.
            stands = block.equals(hive) ? CompanionChores.standsBy(c, hive) : new HashSet<>();
            if (!block.equals(hive)) for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                if ((dx != 0 || dz != 0) && CompanionMiningNavigation.standable(c, block.offset(dx, dy, dz))) stands.add(block.offset(dx, dy, dz));
        }
        if (stands.contains(c.blockPosition())) { c.getNavigation().stop(); return true; }
        c.workStatus("Иду к улью.");
        if (path != null && !route.legOver()) return false;
        if (!stands.isEmpty() && ++legs <= CompanionChores.LEGS) {
            CompanionRoute.Reach reach = route.cells(stands, 0);
            // He is in the air or the search goes on: asked again at the next tick, though not for ever.
            if (reach.busy() || CompanionRoute.NOT_SEARCHED.equals(reach.reason())) { legs--; if (++waited < CompanionChores.WAIT) return false; }
            else if (reach.found()) { waited = 0; path = reach.path(); route.walk(path); return false; }
        }
        skip("Вижу полный улей, но подойти не смог.");
        return false;
    }

    private void skip(String why) { missed = why; skipped.add(hive); release(); }
}
