package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.function.Predicate;

/** milk_animal: an empty bucket of his under a cow, a mooshroom or a goat comes back full. */
final class MilkChore extends TendChore {
    MilkChore(CompanionChores ctx) { super(ctx); }

    @Override public boolean accepts(Item item) { return item == Items.MILK_BUCKET; }

    @Override Item tool() { return Items.BUCKET; }

    @Override String noTool() { return "Пустого ведра нет: доить не во что."; }

    @Override Predicate<Animal> fits() { return CompanionChores::milked; }

    @Override String whom() { return "коровы, которую можно подоить"; }

    @Override String noWay() { return "Вижу, кого доить, но подойти не смог."; }

    @Override String going() { return "Иду доить."; }

    @Override
    void act(ServerLevel level, Animal animal, int got) {
        CompanionEntity c = ctx.c();
        ItemStack bucket = ctx.w().items.takeCarried(Items.BUCKET, 1);
        c.animateAction(3, animal.blockPosition(), bucket);
        level.playSound(null, animal, animal instanceof Goat ? SoundEvents.GOAT_MILK : SoundEvents.COW_MILK, SoundSource.PLAYERS, 1F, 1F);
        c.storeLoot(new ItemStack(Items.MILK_BUCKET));
    }

    @Override public String jobName() { return "дойка"; }
}
