package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionObtain;
import dev.aicompanion.entity.CompanionObtain.Step;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static dev.aicompanion.gametest.CompanionChoreTestSupport.GROUND;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.count;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.ground;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.run;
import static dev.aicompanion.gametest.CompanionChoreTestSupport.spawn;

/** shear_sheep: wool of a grown sheep of the colour, shorn with his shears; the sheep lives. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionShearChoreTests {
    /** Plan only: shears make the step; without the tool or a sheep that wears the wool the old way or an honest refusal. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void shearingIsPlanned(GameTestHelper h) {
        var level = h.getLevel();
        for (String wool : List.of("minecraft:white_wool", "minecraft:blue_wool")) {
            var shorn = CompanionObtain.plan(level, List.of(new ItemStack(Items.SHEARS)), false, wool, 3, thing -> true, thing -> false);
            h.assertTrue(shorn.steps().equals(List.of(new Step("shear_sheep", wool, 3))), wool + " with shears: " + shorn);
        }
        // Two ingots he carries become the shears; no mine is dug for them: bare hands hunt as before.
        var made = CompanionObtain.plan(level, List.of(new ItemStack(Items.IRON_INGOT, 2)), false, "minecraft:white_wool", 2, thing -> true, thing -> false);
        h.assertTrue(made.steps().equals(List.of(new Step("craft_item", "minecraft:shears", 1), new Step("shear_sheep", "minecraft:white_wool", 2))), "Wool with two ingots: " + made);
        var bare = CompanionObtain.plan(level, List.of(), false, "minecraft:white_wool", 2, thing -> true, thing -> false);
        h.assertTrue(bare.steps().equals(List.of(new Step("hunt_animals", "minecraft:sheep", 2))), "Wool with bare hands: " + bare);
        // No sheep about wears wool (they are shorn): none is killed for the wool it does not have.
        var none = CompanionObtain.plan(level, List.of(new ItemStack(Items.SHEARS)), false, "minecraft:white_wool", 2, thing -> false, thing -> false);
        h.assertTrue(none.refused() && none.steps().isEmpty() && none.refusal().contains("Рядом не вижу овцы"), "Wool with no sheep that wears it: " + none);
        h.succeed();
    }

    /** «Добудь 2 шерсти» with shears in the bag: the sheep are shorn and live. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void sheepAreShornAndLive(GameTestHelper h) {
        ground(h);
        List<Sheep> flock = new ArrayList<>();
        for (int i = 0; i < 3; i++) flock.add(h.spawnWithNoFreeWill(EntityType.SHEEP, 18 + i * 2, GROUND + 1, 14 + i * 2));
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.SHEARS));
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:white_wool\",\"count\":2}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.WHITE_WOOL) >= 2, "Not two wool: " + count(c, Items.WHITE_WOOL) + ", " + future.join().report());
            h.assertTrue(flock.stream().allMatch(Sheep::isAlive) && flock.stream().anyMatch(Sheep::isSheared), "A sheep was killed, or none is shorn");
            h.assertTrue(count(c, Items.SHEARS) == 1 && c.getMainHandItem().getDamageValue() > 0, "The shears are not worn");
        });
    }
}
