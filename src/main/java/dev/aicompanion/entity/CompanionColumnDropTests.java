package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * A fall from rest, as off the edge of his column, is the same fall every time: whether the bucket catches it is known before he
 * steps (CompanionWaterBucket.catches). Here the forecast is held against real falls of every height from 8 to 31.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionColumnDropTests {
    private static final int LOW = 8, HIGH = 31;

    /** For scenes outside this package: the work under way ends short while he stands on a support of his own, as after a climb. */
    public static void endWorkOnColumn(GameTestHelper h, CompanionEntity c, String why) {
        var feet = c.blockPosition();
        h.getLevel().setBlockAndUpdate(feet, Blocks.DIRT.defaultBlockState());
        c.teleportTo(c.getX(), feet.getY() + 1, c.getZ());
        c.temporaryPillar.base = feet;
        c.temporaryPillar.stand = true; // no way to a drop: the column is not held, it comes down
        c.temporaryPillar.supports.add(new CompanionPillar.Support(feet, h.getLevel().getBlockState(feet), false));
        c.work.finish(false, why);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 300, skyAccess = true)
    public static void theBucketCatchesEveryFallItIsForecastToCatch(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(x, 0, z, Blocks.STONE);
        List<CompanionEntity> all = new ArrayList<>();
        List<Boolean> forecast = new ArrayList<>();
        for (int height = LOW; height <= HIGH; height++) {
            int i = height - LOW;
            // Four apart: one fall's water, running two cells before it is scooped, never reaches the next.
            var at = h.absoluteVec(new Vec3(2.5 + 4 * (i % 8), 1 + height, 4.5 + 10 * (i / 8)));
            CompanionEntity c = AICompanionMod.COMPANION.get().create(h.getLevel());
            c.moveTo(at.x, at.y, at.z);
            h.getLevel().addFreshEntity(c);
            c.setItem(0, new ItemStack(Items.WATER_BUCKET));
            all.add(c);
            forecast.add(c.waterBucket.catches(h.getLevel(), height, net.minecraft.core.BlockPos.containing(at.x, at.y - height - 1, at.z)));
        }
        h.assertTrue(forecast.stream().filter(b -> b).count() >= forecast.size() / 2, "Forecast catches too few: " + forecast);
        h.succeedWhen(() -> {
            for (int i = 0; i < all.size(); i++) {
                CompanionEntity c = all.get(i);
                h.assertTrue(!c.isAlive() || c.onGround() && c.tickCount > 60, "Fall " + (LOW + i) + " not over");
                if (!forecast.get(i)) continue;
                h.assertTrue(c.isAlive() && c.getHealth() == c.getMaxHealth(), "Fall of " + (LOW + i) + " forecast caught, health " + c.getHealth());
                int buckets = 0;
                for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.WATER_BUCKET)) buckets++;
                h.assertTrue(buckets == 1, "Fall of " + (LOW + i) + ": water not taken back");
            }
        });
    }
}
