package dev.aicompanion.entity;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/**
 * What he takes to blazes when it is his goal that sends him: a bow with arrows and something to eat. In game 31.12 the goal sent him to them
 * with twelve arrows, no bow and the last berries eaten, and he burned twice in half a minute. The player's own order is obeyed without it.
 */
final class CompanionBlazeKit {
    /** Raw meat and a carrot are a meal, the berries of the Nether are none. */
    private static final int MEAL = 3;
    /** What was asked for, till he has it (kept with the goal, {@link CompanionAgendaData.Goal#blazesSaid}). */
    private static final int BOW = 32, ARROWS = 64, FOOD = 128, ALL = BOW | ARROWS | FOOD;

    private CompanionBlazeKit() { }

    /** What he asks for, or null when he has it all. */
    static String lack(CompanionEntity c) { return words(lacks(c)); }

    /** With a shield he needs no bow: behind it he takes the blazes whose floor he walks to with the blade ({@link CompanionMobDrops#byBlade}). */
    private static int lacks(CompanionEntity c) {
        boolean shield = shield(c.getOffhandItem()), bow = bow(c.getMainHandItem()) && !c.carriedForPlayer(c.getMainHandItem()), arrows = false, food = false;
        for (ItemStack stack : c.companionInventory) {
            if (stack.isEmpty() || c.carriedForPlayer(stack)) continue;
            bow |= bow(stack);
            arrows |= stack.is(net.minecraft.tags.ItemTags.ARROWS);
            food |= CompanionEating.safeFood(stack) && stack.get(DataComponents.FOOD).nutrition() >= MEAL && !c.forPlayer.playersFood(stack);
        }
        return (food ? 0 : FOOD) | (shield ? 0 : (bow ? 0 : BOW) | (arrows ? 0 : ARROWS));
    }

    private static boolean shield(ItemStack stack) { return stack.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK); }

    private static String words(int lacks) {
        if (lacks == 0) return null;
        boolean bow = (lacks & BOW) == 0, arrows = (lacks & ARROWS) == 0, food = (lacks & FOOD) == 0;
        List<String> without = new ArrayList<>(), give = new ArrayList<>();
        if (!bow) { without.add("лука"); give.add("лук"); }
        if (!arrows) { if (bow) without.add("стрел"); give.add("стрелы"); }
        if (!food) { without.add("еды"); give.add("мясо"); }
        String last = give.removeLast();
        return "На ифритов без " + String.join(" и ", without) + " не полезу: дай " + (give.isEmpty() ? "" : String.join(", ", give) + " и ") + last + ".";
    }

    private static boolean bow(ItemStack stack) { return stack.getItem() instanceof BowItem; }

    static boolean rods(CompanionMilestones.Milestone step) { return step.kind() == CompanionMilestones.Kind.PREY && step.item() == Items.BLAZE_ROD; }

    /** Said once each time he comes to lack it by the blazes, and once more when it is another thing he lacks; given it, he goes for them at once, not after the rest of the hunt that failed. True when he spoke: nothing else is said over it. */
    static boolean tell(CompanionAgendaData data, CompanionAgendaData.Goal goal, CompanionEntity c, CompanionMilestones.Milestone at) {
        if (!rods(at) || c.level().dimension() != Level.NETHER || !c.isFollowing() && !c.isProtecting()) return false;
        int lacks = lacks(c);
        if (lacks == (goal.blazesSaid & ALL)) return false;
        goal.blazesSaid = goal.blazesSaid & ~ALL | lacks;
        if (lacks != 0) c.autonomySay(words(lacks));
        else goal.restUntil = 0;
        data.setDirty();
        return lacks != 0;
    }

    /** The hunt his goal began goes on no longer than he has it; what has fallen he takes up first. */
    static boolean ends(CompanionMilestones.Milestone step, CompanionEntity c) {
        String lack = rods(step) && c.inventoryViewers == 0 && !c.hasPendingLoot() ? lack(c) : null;
        if (lack != null) c.work.drops.without(lack);
        return lack != null;
    }
}
