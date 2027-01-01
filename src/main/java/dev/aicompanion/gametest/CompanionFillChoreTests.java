package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionObtain;
import dev.aicompanion.entity.CompanionObtain.Step;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static dev.aicompanion.gametest.CompanionChoreTestSupport.GROUND;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.count;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.ground;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.run;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.spawn;

/**
 * The player 15.11: a bucket of lava and of powder snow, as a player fills them: an empty bucket of his over lava's own source or
 * the powder snow, from the firm ground beside it; he never steps into either.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFillChoreTests {

    /** Plan only: an empty bucket of his is filled; with none about he says so before anything starts. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void aBucketOfLavaOrSnowIsPlanned(GameTestHelper h) {
        var level = h.getLevel();
        for (String bucket : List.of("minecraft:lava_bucket", "minecraft:powder_snow_bucket")) {
            var plan = CompanionObtain.plan(level, List.of(new ItemStack(Items.BUCKET, 2)), false, bucket, 2, thing -> true, thing -> false);
            h.assertTrue(plan.steps().equals(List.of(new Step("scoop_block", bucket, 2))), bucket + ": " + plan);
        }
        var lava = CompanionObtain.plan(level, List.of(new ItemStack(Items.BUCKET)), false, "minecraft:lava_bucket", 1, thing -> false, thing -> false);
        h.assertTrue(lava.refused() && lava.steps().isEmpty() && lava.refusal().contains("Рядом не вижу лавы"), "Lava bucket with no lava about: " + lava);
        var snow = CompanionObtain.plan(level, List.of(new ItemStack(Items.BUCKET)), false, "minecraft:powder_snow_bucket", 1, thing -> false, thing -> false);
        h.assertTrue(snow.refused() && snow.steps().isEmpty() && snow.refusal().contains("Рядом не вижу рыхлого снега"), "Snow bucket with no snow about: " + snow);
        h.succeed();
    }

    /**
     * «Добудь 3 ведра лавы» by a pool of lava in the ground, two by two: three of its four sources in his buckets, and he did not burn. Each bucket
     * stirs the sources beside the hole for a second or two: he waits for them, he does not give them up. A layer of lava
     * shut in the ground under him is nearer and none of his (in the Nether 15.11 such pockets in the rock were all he found first,
     * and he gave up: «Вижу лаву, но подойти не смог»).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void lavaIsScoopedFromTheBank(GameTestHelper h) {
        ground(h);
        for (int x = 18; x <= 19; x++) for (int z = 15; z <= 16; z++) {
            h.setBlock(new BlockPos(x, GROUND - 1, z), Blocks.STONE);
            h.setBlock(new BlockPos(x, GROUND, z), Blocks.LAVA);
        }
        for (int x = 4; x <= 16; x++) for (int z = 10; z <= 22; z++) h.setBlock(new BlockPos(x, GROUND - 2, z), Blocks.LAVA);
        // Magma on the near bank, as by the lava sea of the Nether: he does not stand on it.
        for (int x = 16; x <= 17; x++) for (int z = 13; z <= 19; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.MAGMA_BLOCK);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.BUCKET, 3));
        // Lava set down has its flow tick due for a while; lava of the world lies still, so the order waits for it to settle.
        List<CompletableFuture<CompanionPlanRunner.Outcome>> order = new java.util.ArrayList<>();
        h.runAfterDelay(40, () -> order.add(run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:lava_bucket\",\"count\":3}]")));
        h.succeedWhen(() -> {
            h.assertTrue(!order.isEmpty(), "Not ordered yet");
            var future = order.getFirst();
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.LAVA_BUCKET) == 3 && count(c, Items.BUCKET) == 0, "Lava " + count(c, Items.LAVA_BUCKET) + ": " + future.join().report());
            h.assertTrue(c.getHealth() == c.getMaxHealth() && !c.isOnFire(), "He burned: " + c.getHealth());
        });
    }

    /**
     * «Добудь 2 ведра рыхлого снега» by a patch of it: filled from the edge, he never stood in it (no frost on him). A strip of it
     * lies flush with the ground across his way, a player's trap: the game takes the cell over it for floor, he goes round it. The
     * strip is no target of his (an invisible light block over it: no air there), so the way is the only thing it tests.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void powderSnowIsScoopedFromTheEdge(GameTestHelper h) {
        ground(h);
        for (int x = 19; x <= 21; x++) for (int z = 15; z <= 17; z++) for (int y = GROUND - 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.POWDER_SNOW);
        for (int z = 6; z <= 26; z++) {
            h.setBlock(new BlockPos(14, GROUND, z), Blocks.POWDER_SNOW);
            h.setBlock(new BlockPos(14, GROUND + 1, z), Blocks.LIGHT);
        }
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.BUCKET, 2));
        int[] frozen = {0};
        h.onEachTick(() -> frozen[0] = Math.max(frozen[0], c.getTicksFrozen()));
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:powder_snow_bucket\",\"count\":2}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.POWDER_SNOW_BUCKET) == 2 && count(c, Items.BUCKET) == 0, "Snow " + count(c, Items.POWDER_SNOW_BUCKET) + ": " + future.join().report());
            h.assertTrue(frozen[0] == 0, "He stood in the powder snow: frozen " + frozen[0]);
            for (int z = 6; z <= 26; z++) h.assertBlockPresent(Blocks.POWDER_SNOW, new BlockPos(14, GROUND, z));
        });
    }
}
