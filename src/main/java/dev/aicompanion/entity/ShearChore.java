package dev.aicompanion.entity;

import dev.aicompanion.CompanionFailureMessages;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.function.Predicate;

/** shear_sheep: a grown sheep of the colour is shorn with his shears and lives, one to three wool fall. */
final class ShearChore extends TendChore {
    private DyeColor colour;

    ShearChore(CompanionChores ctx) { super(ctx); }

    @Override public boolean accepts(Item item) { return item != null && CompanionChores.fleece(item) != null; }

    @Override public void begin() {
        colour = CompanionChores.fleece(ctx.item());
        super.begin();
    }

    @Override Item tool() { return Items.SHEARS; }

    @Override String noTool() { return "Ножниц нет: стричь нечем."; }

    @Override Predicate<Animal> fits() { return CompanionChores.shorn(colour); }

    @Override String whom() { return "овцы, которую можно постричь"; }

    @Override String noWay() { return "Вижу, кого стричь, но подойти не смог."; }

    @Override String going() { return "Иду стричь овцу."; }

    @Override
    void act(ServerLevel level, Animal animal, int got) {
        CompanionEntity c = ctx.c();
        if (!c.getMainHandItem().is(Items.SHEARS) && !c.equipForWork("minecraft:shears").success()) { ctx.end(CompanionActionResult.blocked(CompanionFailureMessages.noRoomInHand("ножницы") + ctx.part(got))); return; }
        ItemStack shears = c.getMainHandItem();
        c.animateAction(3, animal.blockPosition(), shears);
        // The game's own shearing: the sound, the bare sheep and its one to three wool. They fall at his feet, not at the sheep's:
        // shorn over a fence, the wool inside the pen would lie where he does not get.
        List<ItemStack> wool = ((Sheep) animal).onSheared(null, shears, level, animal.blockPosition());
        shears.hurtAndBreak(1, c, EquipmentSlot.MAINHAND);
        c.dropHarvest(c.blockPosition(), wool);
    }

    @Override public String jobName() { return "стрижка овец"; }
}
