package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Ticket 262: shot at by what he cannot get to, with nothing to hide behind, he stood in the fire and ate till the bread was gone.
 * He steps back from it, and a hunt that stays under such fire is given up and said why.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOutOfFireTests {
    private static final int GROUND = 5;

    /** Three blazes beyond a moat of lava on an open floor, iron and sixteen bread, «добудь стержни»: the order ends soon, with the bread mostly kept. */
    @GameTest(template = "tall_tree", timeoutTicks = 2000)
    public static void blazesBeyondLavaTheHuntIsGivenUp(GameTestHelper h) { givenUp(h, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:blaze_rod\",\"count\":7}]"); }

    @GameTest(template = "tall_tree", timeoutTicks = 2000)
    public static void monstersBeyondLavaTheHuntIsGivenUp(GameTestHelper h) { givenUp(h, "[{\"action\":\"hunt_mobs\"}]"); }

    private static void givenUp(GameTestHelper h, String plan) {
        floor(h);
        for (int x = 15; x <= 21; x++) for (int z = 1; z < 31; z++) for (int y = 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), y <= 1 ? Blocks.LAVA : Blocks.AIR);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(1, new ItemStack(Items.BREAD, 16));
        // As in the game, where he looks far about him; within 16 (the test world's) a few steps back already leave the blazes out of it.
        c.setSearchRadius(64);
        List<Mob> blazes = new ArrayList<>();
        for (int i = 0; i < 3; i++) blazes.add(h.spawn(EntityType.BLAZE, 25, GROUND + 1, 10 + i * 6));
        double line = h.absolutePos(new BlockPos(24, GROUND, 16)).getX(), his = h.absolutePos(new BlockPos(12, GROUND, 16)).getX();
        var server = h.getLevel().getServer();
        var run = CompanionPlanRunner.run(CompanionPlanCodec.parsePlan(JsonParser.parseString(plan)),
                new CompanionServerPlanPort(server, c.getOwnerId(), "gametest-out-of-fire", () -> false));
        h.onEachTick(() -> {
            // The blazes stay on their side of the moat, as over the lava of a fortress.
            for (Mob blaze : blazes) {
                if ((blaze.getX() - line) * Math.signum(line - his) < -1) blaze.teleportTo(line + .5, blaze.getY(), blaze.getZ());
                if (blaze.getTarget() == null) blaze.setTarget(c);
            }
            if (run.isDone()) {
                String report = run.join().report();
                // hunt_mobs may also end by its stall first, standing where he does not walk at them: as honest an end.
                h.assertTrue(report.contains("не дойти и не достать") || report.contains("Не смог добраться"), "Ended for another reason: " + report);
                h.assertTrue(c.isAlive() && bread(c) >= 8, "Bread left " + bread(c) + ": " + report);
                h.succeed();
            }
            if (h.getTick() >= 1800) h.fail("Still at it under the fire: bread " + bread(c) + ", health " + c.getHealth() + ", " + c.getLastTaskResult());
        });
    }

    /**
     * A skeleton in the air shoots across an open floor, nothing to hide behind: «стой» or not, he steps back out of its sixteen blocks.
     * Behind him lie a pool of lava and a pit: he goes round them and keeps from their edges.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void openFloorHeStepsBackFromTheShots(GameTestHelper h) {
        floor(h);
        for (int x = 6; x <= 7; x++) for (int z = 13; z <= 19; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.LAVA);
        for (int x = 2; x <= 5; x++) for (int z = 20; z <= 23; z++) for (int y = 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        CompanionEntity c = spawn(h, 12, 16);
        CompanionEvents.executeAction(h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()), "wait", "", 1);
        shootTillOutOfRange(h, c);
    }

    /** The same with «за мной» and the player by his side under the shots. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void followingHeStepsBackFromTheShots(GameTestHelper h) {
        floor(h);
        CompanionEntity c = spawn(h, 12, 16);
        CompanionEvents.executeAction(h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()), "follow", "", 1);
        shootTillOutOfRange(h, c);
    }

    /** A corridor three wide with no corner: he goes back down it. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void corridorHeStepsBackFromTheShots(GameTestHelper h) {
        floor(h);
        for (int x = 1; x < 31; x++) for (int y = GROUND + 1; y <= GROUND + 4; y++) { h.setBlock(new BlockPos(x, y, 14), Blocks.BEDROCK); h.setBlock(new BlockPos(x, y, 18), Blocks.BEDROCK); }
        CompanionEntity c = spawn(h, 12, 16);
        CompanionEvents.executeAction(h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()), "wait", "", 1);
        shootTillOutOfRange(h, c);
    }

    private static void shootTillOutOfRange(GameTestHelper h, CompanionEntity c) {
        var skeleton = h.spawn(EntityType.SKELETON, 20, GROUND + 4, 16);
        skeleton.setNoAi(true);
        skeleton.setNoGravity(true);
        double floor = c.getY();
        int[] quiet = {0};
        h.onEachTick(() -> {
            h.assertTrue(!c.isInLava() && c.getY() > floor - .5, "In the lava or down the pit: " + h.relativePos(c.blockPosition()).toShortString());
            // A skeleton shoots at what it sees within its sixteen blocks.
            boolean shot = c.distanceTo(skeleton) <= 16 && h.getLevel().clip(new ClipContext(skeleton.getEyePosition(), c.getEyePosition(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, skeleton)).getType() == HitResult.Type.MISS;
            quiet[0] = shot ? 0 : quiet[0] + 1;
            if (shot && h.getTick() % 20 == 2) c.hurt(h.getLevel().damageSources().arrow(
                    new net.minecraft.world.entity.projectile.Arrow(h.getLevel(), skeleton, new ItemStack(Items.ARROW), null), skeleton), 1);
            if (quiet[0] >= 60) h.succeed();
            if (h.getTick() >= 500) h.fail("Stands under the shots at " + h.relativePos(c.blockPosition()).toShortString() + ", health " + c.getHealth());
        });
    }

    private static int bread(CompanionEntity c) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.BREAD)) n += c.getItem(i).getCount();
        return n;
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 7; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            h.setBlock(new BlockPos(x, y, z), y == 0 || y == GROUND + 7 || border ? Blocks.BEDROCK : y <= GROUND ? Blocks.NETHER_BRICKS : Blocks.AIR);
        }
    }

    private static CompanionEntity spawn(GameTestHelper h, int x, int z) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), x, GROUND + 1, z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(x - 2, GROUND + 1, z - 1));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setItem(0, new ItemStack(Items.IRON_SWORD));
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        return c;
    }
}
