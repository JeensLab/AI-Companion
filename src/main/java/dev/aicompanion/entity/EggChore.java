package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** collect_eggs: the eggs that lie about are walked to and picked up, each gone for once; no hen is waited for. */
final class EggChore implements CompanionChore {
    private final CompanionChores ctx;
    /** Eggs he has gone for once. */
    private final Set<UUID> passed = new HashSet<>();

    EggChore(CompanionChores ctx) { this.ctx = ctx; }

    @Override public boolean accepts(Item item) { return item == Items.EGG; }

    @Override public void begin() { passed.clear(); }

    @Override
    public void tick(ServerLevel level) {
        CompanionEntity c = ctx.c();
        int got = ctx.got();
        List<ItemEntity> eggs = CompanionChores.lying(c, level, passed);
        if (eggs.isEmpty()) {
            ctx.out(got, CompanionChores.lying(c, level, Set.of()).isEmpty() ? "Яиц рядом не лежит: куры несутся раз в 5–10 минут." : "Яйца вижу, но подобрать не смог.");
            return;
        }
        if (eggs.size() > ctx.wanted() - got) eggs = eggs.subList(0, ctx.wanted() - got);
        for (ItemEntity egg : eggs) passed.add(egg.getUUID());
        c.workStatus("Подбираю яйца.");
        c.claimDrops(eggs);
    }

    @Override public String jobName() { return "сбор яиц"; }
}
