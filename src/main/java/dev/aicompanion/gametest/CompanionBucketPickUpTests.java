package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionObtain.Step;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * An empty bucket lying about him is taken up before one is made of iron, for every chain that fills a bucket (water, milk, lava,
 * snow, a fish); with a bucket in his bag nothing is taken up or made, and a bucket that is not his to take is left lying.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBucketPickUpTests {
    private static final int GROUND = 5;
    private static final Step PICK_UP = new Step("pick_up", "minecraft:bucket", 1);

    /** Plan only: water, milk, lava, powder snow and a cod each begin with taking up the bucket on the ground, no craft before it. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void aBucketOnTheGroundIsTakenUpBeforeAnyFillingChain(GameTestHelper h) {
        ground(h);
        for (int x = 21; x <= 23; x++) for (int z = 14; z <= 18; z++) for (int y = GROUND - 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        h.spawnWithNoFreeWill(EntityType.COD, 22, GROUND, 16);
        h.setBlock(new BlockPos(5, GROUND - 1, 24), Blocks.STONE);
        h.setBlock(new BlockPos(5, GROUND, 24), Blocks.LAVA);
        h.setBlock(new BlockPos(8, GROUND, 24), Blocks.POWDER_SNOW);
        h.spawnWithNoFreeWill(EntityType.COW, 14, GROUND + 1, 24);
        CompanionEntity c = spawn(h);
        drop(h, 15, 16, false);
        for (String bucket : List.of("minecraft:water_bucket", "minecraft:milk_bucket", "minecraft:lava_bucket", "minecraft:powder_snow_bucket", "minecraft:cod_bucket")) {
            var plan = c.obtainPlan(bucket, 1);
            h.assertTrue(!plan.refused() && plan.steps().getFirst().equals(PICK_UP) && plan.steps().stream().noneMatch(step -> step.type().equals("craft_item")),
                    bucket + ": " + plan);
        }
        h.succeed();
    }

    /** A bucket in his bag: none is taken up or made, though another lies there. With none lying about, it is made as before. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void aBucketInTheBagNeedsNoPickUpAndNoneLyingIsMade(GameTestHelper h) {
        ground(h);
        for (int x = 21; x <= 23; x++) for (int z = 14; z <= 18; z++) for (int y = GROUND - 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.BUCKET));
        drop(h, 15, 16, false);
        var carried = c.obtainPlan("minecraft:water_bucket", 1);
        h.assertTrue(carried.steps().equals(List.of(new Step("fill_bucket", "minecraft:water_bucket", 1))), "Bucket in the bag: " + carried);
        c.setItem(0, ItemStack.EMPTY);
        h.getLevel().getEntitiesOfClass(ItemEntity.class, c.getBoundingBox().inflate(32)).forEach(ItemEntity::discard);
        var none = c.obtainPlan("minecraft:water_bucket", 1);
        h.assertTrue(none.steps().stream().noneMatch(step -> step.type().equals("pick_up")), "Nothing lies there, yet: " + none);
        h.assertTrue(none.steps().contains(new Step("craft_item", "minecraft:bucket", 1)), "Nothing lies there: the bucket is made: " + none);
        h.succeed();
    }

    /** A bucket given to the player's own hand (a gift) is not his to take: he plans no pick-up of it. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void aBucketThatIsNotHisToTakeIsLeftLying(GameTestHelper h) {
        ground(h);
        for (int x = 21; x <= 23; x++) for (int z = 14; z <= 18; z++) for (int y = GROUND - 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        CompanionEntity c = spawn(h);
        drop(h, 15, 16, true);
        var plan = c.obtainPlan("minecraft:water_bucket", 1);
        h.assertTrue(plan.steps().stream().noneMatch(step -> step.type().equals("pick_up")), "A gift is planned to be taken: " + plan);
        h.succeed();
    }

    /** «Олег, принеси воды»: the bucket lies five blocks off, no iron in the bag; he walks to it, fills it at the lake and tosses it to the player. */
    @GameTest(template = "tall_tree", timeoutTicks = 1800)
    public static void bringWaterTakesUpTheBucketLyingNearby(GameTestHelper h) {
        ground(h);
        for (int x = 21; x <= 23; x++) for (int z = 14; z <= 18; z++) for (int y = GROUND - 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        CompanionEntity c = spawn(h);
        ItemEntity bucket = drop(h, 15, 16, false);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var plan = CompanionLocalCommands.actions(CompanionLocalCommands.route("Олег, принеси воды", "Олег"));
        CompletableFuture<CompanionPlanRunner.Outcome> future = CompanionPlanRunner.run(plan,
                new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-bucket-pickup", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(bucket.isRemoved(), "The bucket still lies there: " + future.join().report());
            boolean tossed = !h.getLevel().getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(4), item -> item.getItem().is(Items.WATER_BUCKET)).isEmpty();
            h.assertTrue(tossed || owner.getInventory().contains(new ItemStack(Items.WATER_BUCKET)), "No water at the player's feet: " + future.join().report());
            h.assertTrue(h.getLevel().getFluidState(h.absolutePos(new BlockPos(22, GROUND, 16))).isSourceOfType(Fluids.WATER), "The lake lost its water");
        });
    }

    private static ItemEntity drop(GameTestHelper h, int x, int z, boolean gift) {
        BlockPos at = h.absolutePos(new BlockPos(x, GROUND + 1, z));
        ItemEntity drop = new ItemEntity(h.getLevel(), at.getX() + .5, at.getY() + .2, at.getZ() + .5, new ItemStack(Items.BUCKET));
        drop.setDeltaMovement(0, 0, 0);
        if (gift) drop.getPersistentData().putBoolean("aicompanion:gift", true);
        h.getLevel().addFreshEntity(drop);
        return drop;
    }

    private static void ground(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 6; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            if (y <= GROUND) h.setBlock(new BlockPos(x, y, z), y == 0 || border ? Blocks.BEDROCK : y == GROUND ? Blocks.GRASS_BLOCK : Blocks.DIRT);
            else if (border) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
            else h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 10, GROUND + 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(8, GROUND + 1, 14));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(32);
        return c;
    }
}
