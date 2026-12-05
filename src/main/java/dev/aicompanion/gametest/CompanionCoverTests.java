package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * #265 (stream 29.11, the blaze spawner): shot at by what he can reach neither with the blade nor with a bow, he stood in the fire
 * and ate. He goes where the shooter does not see him, as a player steps behind a corner, and waits there.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCoverTests {
    private static final int GROUND = 1;

    /**
     * A blaze hangs six blocks up, out of his reach; he has a sword and no bow, ten health and bread. A wall four high stands two
     * blocks off: behind it the blaze does not see him. Every second it sees him, a fireball of the blaze hits him.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void shotByWhatHeCannotReachHeGoesBehindAWall(GameTestHelper h) {
        CompanionEntity c = arena(h);
        Blaze blaze = h.spawn(EntityType.BLAZE, 8, GROUND + 7, 14);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        int[] hiddenSince = {-1};
        h.onEachTick(() -> {
            long tick = h.getTick();
            boolean seen = sees(h, blaze, c);
            if (seen) hiddenSince[0] = -1;
            else if (hiddenSince[0] < 0) hiddenSince[0] = (int) tick;
            if (seen && tick % 20 == 2) {
                var shot = new SmallFireball(h.getLevel(), blaze, Vec3.ZERO);
                c.hurt(h.getLevel().damageSources().fireball(shot, blaze), 1);
            }
            if (hiddenSince[0] >= 0 && tick - hiddenSince[0] >= 60) {
                h.assertTrue(c.isAlive() && c.getHealth() > 0, "Dead");
                h.succeed();
            }
            if (tick >= 280) h.fail("Never went out of the blaze's sight: at " + c.blockPosition().toShortString() + ", health " + c.getHealth()
                    + ", target " + c.getTarget() + ", hidden since " + hiddenSince[0]);
        });
    }

    /**
     * A skeleton on his own floor shoots him: his way leads to it, so he goes and strikes it, not behind the wall (Opus review: a way
     * search not finished in its tick read as «no way» and sent him from a skeleton he could reach).
     */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void shotByWhatHeCanReachHeFightsIt(GameTestHelper h) {
        CompanionEntity c = arena(h);
        var skeleton = h.spawn(EntityType.SKELETON, 8, GROUND + 1, 15);
        skeleton.setNoAi(true);
        h.runAtTickTime(2, () -> c.hurt(h.getLevel().damageSources().arrow(
                new net.minecraft.world.entity.projectile.Arrow(h.getLevel(), skeleton, new ItemStack(Items.ARROW), null), skeleton), 1));
        h.onEachTick(() -> {
            h.assertTrue(c.getZ() >= h.absoluteVec(new Vec3(0, 0, 7)).z, "He went behind the wall from a skeleton he can reach: " + c.blockPosition().toShortString());
            if (skeleton.getHealth() < skeleton.getMaxHealth()) h.succeed();
        });
    }

    /** A floor walled about, a wall four high across it, he stands before it with a sword, bread and ten health; the player waits away. */
    private static CompanionEntity arena(GameTestHelper h) {
        for (int x = 0; x < 24; x++) for (int z = 0; z < 24; z++) for (int y = 0; y <= GROUND + 10; y++) {
            boolean border = x == 0 || x == 23 || z == 0 || z == 23;
            h.setBlock(new BlockPos(x, y, z), y <= GROUND || border && y <= GROUND + 4 ? Blocks.BEDROCK : Blocks.AIR);
        }
        for (int x = 6; x <= 10; x++) for (int y = GROUND + 1; y <= GROUND + 4; y++) h.setBlock(new BlockPos(x, y, 6), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 8, GROUND + 1, 8);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(14, GROUND + 1, 16));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        CompanionEvents.executeAction(owner, "wait", "", 1);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        c.setItem(0, new ItemStack(Items.BREAD, 8));
        c.setHealth(10);
        return c;
    }

    /** Whether the shooter's eyes see his: blocks in between hide him. */
    private static boolean sees(GameTestHelper h, Blaze blaze, CompanionEntity c) {
        var hit = h.getLevel().clip(new ClipContext(blaze.getEyePosition(), c.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, blaze));
        return hit.getType() == HitResult.Type.MISS;
    }
}
