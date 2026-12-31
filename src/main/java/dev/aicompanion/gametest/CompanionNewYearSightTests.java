package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionNewYearTests.game;
import static dev.aicompanion.gametest.CompanionNewYearTests.ground;
import static dev.aicompanion.gametest.CompanionNewYearTests.owner;
import static dev.aicompanion.gametest.CompanionNewYearTests.snow;
import static dev.aicompanion.gametest.CompanionNewYearTests.spawn;

/** Which monsters call the fun off: the ones they see and that want a fight; and the ask repeated while he gathers snow. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionNewYearSightTests {
    private static final int GROUND = 2;

    @GameTest(template = "empty", batch = "newyear_unseen", timeoutTicks = 200)
    public static void anUnseenMonsterDoesNotEndTheGame(GameTestHelper h) {
        ground(h);
        // A closed brick room seven blocks past the player.
        for (int x = 22; x <= 24; x++) for (int z = 15; z <= 17; z++) for (int y = GROUND + 1; y <= GROUND + 3; y++)
            if (x != 23 || z != 16 || y == GROUND + 3) h.setBlock(new BlockPos(x, y, z), Blocks.BRICKS);
        var zombie = h.spawn(EntityType.ZOMBIE, 23, GROUND + 1, 16);
        zombie.setNoAi(true);
        CompanionEntity c = game(h, 16);
        h.assertTrue(c.newYear().playing(), "A zombie behind a wall called the game off: " + c.autonomyLine());
        h.runAfterDelay(20, () -> {
            h.assertTrue(c.newYear().playing(), "A zombie behind a wall ended the game: " + c.autonomyLine());
            // The wall towards them falls: now they see it.
            for (int y = GROUND + 1; y <= GROUND + 2; y++) h.setBlock(new BlockPos(22, y, 16), Blocks.AIR);
            h.runAfterDelay(10, () -> {
                h.assertTrue(!c.newYear().active(), "He plays on with a zombie in sight");
                zombie.discard();
                h.succeed();
            });
        });
    }

    /** His snowball past the player would raise the whole group: a calm zombified piglin is a reason against all the same. */
    @GameTest(template = "empty", batch = "newyear_piglin", timeoutTicks = 200)
    public static void aCalmZombifiedPiglinCallsTheGameOff(GameTestHelper h) {
        ground(h);
        var piglin = h.spawn(EntityType.ZOMBIFIED_PIGLIN, 20, GROUND + 1, 20);
        piglin.setNoAi(true);
        CompanionEntity c = game(h, 16);
        h.assertTrue(!c.newYear().active(), "He throws snowballs beside a zombified piglin");
        piglin.discard();
        h.runAfterDelay(5, () -> {
            c.newYear().snowballs(owner(h, c));
            h.assertTrue(c.newYear().playing(), "No game with the piglin gone: " + c.autonomyLine());
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "newyear_again", timeoutTicks = 200)
    public static void askingAgainWhileHeGathersIsNoRefusal(GameTestHelper h) {
        ground(h);
        snow(h);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.IRON_SHOVEL));
        c.newYear().snowballs(owner(h, c));
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.newYear().active() && !c.newYear().playing(), "Not gathering: " + c.autonomyLine());
            c.newYear().snowballs(owner(h, c));
            h.assertTrue(!c.autonomyLine().contains("занят"), "Said while gathering for the game: " + c.autonomyLine());
            h.assertTrue(c.newYear().active(), "The second ask ended the gathering");
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "newyear_enderman", timeoutTicks = 200)
    public static void aCalmEndermanDoesNotEndTheGame(GameTestHelper h) {
        ground(h);
        var enderman = h.spawn(EntityType.ENDERMAN, 20, GROUND + 1, 20);
        enderman.setNoAi(true);
        CompanionEntity c = game(h, 16);
        h.assertTrue(c.newYear().playing(), "A calm enderman called the game off: " + c.autonomyLine());
        h.runAfterDelay(20, () -> {
            h.assertTrue(c.newYear().playing(), "A calm enderman ended the game: " + c.autonomyLine());
            enderman.setPersistentAngerTarget(owner(h, c).getUUID());
            h.runAfterDelay(10, () -> {
                h.assertTrue(!c.newYear().active(), "He plays on beside an angry enderman");
                enderman.discard();
                h.succeed();
            });
        });
    }
}
