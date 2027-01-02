package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionHostiles;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.MagmaCube;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Parts of the model's snapshot that need no client class: {@link GameContext} prints them, a GameTest on the server reads them. */
public final class SnapshotLines {
    /** A flier shoots or dives from farther off than a walker comes: he meets it himself within this range too (CompanionCombat). */
    private static final double WALKERS = 18, FLIERS = 32;

    private SnapshotLines() { }

    /** The hour and the rain for his remarks; where there is neither, the place. The Nether and the End keep the clock of the Overworld and the rain the world was loaded in. */
    public static String sky(Level level) {
        if (level.dimensionType().hasSkyLight())
            return "Время=" + dev.aicompanion.entity.CompanionWorldClock.timeOfDay(level.getDayTime()) + "; дождь=" + level.isRaining();
        return "Мы оба " + (level.dimension() == Level.END ? "в Крае" : level.dimension() == Level.NETHER ? "в Незере" : "под землёй без неба") + "; дня, ночи и дождя тут нет";
    }

    /** The same from where he stands: with no light of the sky there is no rain and no window to speak of (game 31.12). */
    public static String sky(Level level, BlockPos eyes) {
        if (level.dimensionType().hasSkyLight() && level.getBrightness(LightLayer.SKY, eyes) == 0)
            return "Мы под землёй или в глухом помещении: ни неба, ни погоды отсюда не видно";
        return sky(level);
    }

    /** What of the great finds he already has, from the ids in his bag and gear: no «теперь бы железа найти» with a bag full of it. */
    public static String alreadyMined(String carried) {
        boolean diamonds = carried.matches("(?s).*minecraft:diamond(_|\\b).*");
        boolean iron = diamonds || carried.matches("(?s).*minecraft:(raw_iron|iron_ingot|iron_pickaxe)\\b.*");
        return (iron ? "; железо я уже добыл" : "") + (diamonds ? "; алмазы я уже добыл" : "");
    }

    /** All that the player carries, by kind with totals. Nothing is left out: the model takes the list for the whole and says «нет» of the rest. */
    public static String playerItems(Player player) {
        var inventory = player.getInventory();
        Map<String, Integer> bag = new LinkedHashMap<>();
        for (ItemStack stack : inventory.items) if (!stack.isEmpty()) bag.merge(name(stack), stack.getCount(), Integer::sum);
        List<String> carried = new ArrayList<>();
        bag.forEach((name, count) -> carried.add(count + " " + name));
        List<String> worn = inventory.armor.reversed().stream().filter(stack -> !stack.isEmpty()).map(SnapshotLines::name).toList();
        ItemStack offhand = inventory.offhand.getFirst();
        return "инвентарь игрока=" + (carried.isEmpty() ? "пусто" : String.join(", ", carried))
                + ", надето на игроке=" + (worn.isEmpty() ? "ничего" : String.join(", ", worn))
                + ", во второй руке игрока=" + (offhand.isEmpty() ? "пусто" : offhand.getCount() + " " + name(offhand));
    }

    /**
     * The foes in sight, the nearest first. By the game's own mark of an enemy, not by its Monster class: slimes, phantoms, ghasts, hoglins
     * and shulkers are none. The smallest green slime does no harm and is not told of.
     */
    public static List<String> threats(LivingEntity observer) {
        return observer.level().getEntitiesOfClass(Mob.class, observer.getBoundingBox().inflate(FLIERS), mob -> mob instanceof Enemy
                        && !(mob instanceof Slime slime && slime.isTiny() && !(mob instanceof MagmaCube))
                        && CompanionHostiles.observed(observer, mob, mob instanceof FlyingMob ? FLIERS : WALKERS)).stream()
                .sorted(Comparator.comparingDouble(observer::distanceToSqr)).limit(5)
                .map(mob -> mob.getName().getString() + " (" + Math.round(mob.distanceTo(observer)) + " блоков)").toList();
    }

    private static String name(ItemStack stack) { return stack.getHoverName().getString(); }
}
