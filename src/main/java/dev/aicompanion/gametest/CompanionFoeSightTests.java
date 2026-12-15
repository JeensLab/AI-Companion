package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionConversation;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A monster he newly sees: named at once with no model request and glanced at; once in a while for a crowd, never through a wall. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFoeSightTests {
    @GameTest(template = "tall_tree", batch = "foe_seen", timeoutTicks = 100)
    public static void aZombieHeSeesIsNamedAtOnceAndGlancedAt(GameTestHelper h) {
        var c = rig(h);
        var zombie = zombie(h, c, 0, 10);
        h.succeedWhen(() -> {
            String said = c.socialObservation();
            h.assertTrue(c.socialSequence() == 1 && CompanionConversation.isWarning(said), "No word for the zombie he sees: " + said);
            h.assertTrue(CompanionConversation.stripLine(said).toLowerCase(java.util.Locale.ROOT).contains("зомби"), "The zombie is not named: " + said);
            var look = c.getLookControl();
            h.assertTrue(look.isLookingAtTarget() && Math.abs(look.getWantedX() - zombie.getX()) < .5 && Math.abs(look.getWantedZ() - zombie.getZ()) < .5,
                    "He does not look at the zombie: " + look.getWantedX() + ", " + look.getWantedZ());
        });
    }

    @GameTest(template = "tall_tree", batch = "foe_hidden", timeoutTicks = 100)
    public static void noWordForAZombieBehindAWallNorForACalmZombifiedPiglin(GameTestHelper h) {
        var c = rig(h);
        for (int y = 1; y < 6; y++) for (int x = 6; x < 27; x++) h.setBlock(new BlockPos(x, y, 21), Blocks.STONE);
        var hidden = zombie(h, c, 0, 10);
        // Neutral: angry at nobody and set on neither of them, it would not be fought either.
        var piglin = h.spawn(EntityType.ZOMBIFIED_PIGLIN, 16, 1, 16);
        piglin.setNoAi(true);
        piglin.moveTo(c.getX(), c.getY(), c.getZ() - 6);
        h.runAfterDelay(45, () -> {
            hidden.discard(); piglin.discard();
            h.assertTrue(c.socialSequence() == 0, "A word for a monster behind a wall or a calm one: " + c.socialObservation());
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", batch = "foe_crowd", timeoutTicks = 300)
    public static void tenZombiesOneAfterAnotherGetOneWordInAWhile(GameTestHelper h) {
        var c = rig(h);
        var zombies = new java.util.ArrayList<Zombie>();
        for (int i = 0; i < 10; i++) {
            int k = i;
            h.runAfterDelay(1 + 20 * k, () -> zombies.add(zombie(h, c, k - 5, 10)));
        }
        h.runAfterDelay(240, () -> {
            zombies.forEach(Zombie::discard);
            h.assertTrue(c.socialSequence() == 1, "Not one word for the crowd: " + c.socialSequence() + ", " + c.socialObservation());
            h.succeed();
        });
    }

    /** A zombie standing still at the offset from him, a helmet on so the sun leaves it be. */
    private static Zombie zombie(GameTestHelper h, CompanionEntity c, double dx, double dz) {
        var zombie = h.spawn(EntityType.ZOMBIE, 16, 1, 16);
        zombie.setNoAi(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        zombie.moveTo(c.getX() + dx, c.getY(), c.getZ() + dz);
        return zombie;
    }

    /** Oleg standing, talking on his own, the player three blocks off within earshot. */
    private static CompanionEntity rig(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = h.makeMockServerPlayerInLevel();
        p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(p.getUUID());
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        c.setFollowing(false); c.setLifestyle(false, true); c.tickCount = 300;
        return c;
    }
}
