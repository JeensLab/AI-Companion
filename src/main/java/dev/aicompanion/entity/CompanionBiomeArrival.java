package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;

import java.util.Locale;

/** What is said once a walk into a biome has come there: over the Nether the place picked may be under the feet or not be ground at all. */
final class CompanionBiomeArrival {
    private CompanionBiomeArrival() { }

    /** {@code here}: the biome was round the player at the order. */
    static String words(CompanionSites.Site site, boolean here, ServerLevel level, BlockPos feet) {
        String name = site.name.toLowerCase(Locale.ROOT);
        // On the bedrock roof the biome goes on up the column: nothing of it is there.
        if (level.dimensionType().hasCeiling() && feet.getY() >= level.getMinBuildHeight() + level.dimensionType().logicalHeight())
            return site.name + " прямо под нами, под крышей из бедрока.";
        String come = here ? "Мы уже здесь: " : "Пришли: ";
        if (overLava(level, feet)) return come + name + " вокруг, но под нами лава.";
        return here ? come + name + " вокруг. Хочешь дальше — скажи «веди в другую»." : come + "вот " + name + ". " + site.joke;
    }

    /** Lava lies at or under the floor on two sides of him or more: a bridge or a span, not a bank. */
    private static boolean overLava(ServerLevel level, BlockPos feet) {
        int sides = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos under = feet.below().relative(side);
            while (under.getY() > level.getMinBuildHeight() && level.getBlockState(under).isAir()) under = under.below();
            if (level.getFluidState(under).is(FluidTags.LAVA)) sides++;
        }
        return sides >= 2;
    }
}
