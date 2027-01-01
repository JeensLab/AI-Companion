package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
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

    /** «убей монстров» takes no new comers from a spawner for its targets: by one it is given up as soon as anywhere. */
    @GameTest(template = "tall_tree", timeoutTicks = 2000)
    public static void monstersBeyondLavaByASpawnerTheHuntIsGivenUpAsSoon(GameTestHelper h) {
        givenUp(h, "[{\"action\":\"hunt_mobs\"}]", 1200);
        h.setBlock(new BlockPos(8, 2, 16), Blocks.SPAWNER);
    }

    /** With no order, live blazes shooting on: stepped back, he does not come to the moat again, the mark running out or not. */
    @GameTest(template = "tall_tree", timeoutTicks = 2000)
    public static void blazesBeyondLavaHeStaysAway(GameTestHelper h) { staysAway(h, ""); }

    /** The same through a hunt that is given up and after it. */
    @GameTest(template = "tall_tree", timeoutTicks = 2000)
    public static void theHuntGivenUpHeStaysAway(GameTestHelper h) { staysAway(h, "hunt_mobs"); }

    private static void staysAway(GameTestHelper h, String order) {
        CompanionEntity c = blazesBeyondLava(h);
        if (!order.isEmpty()) CompanionEvents.executeAction(owner(h, c), order, "", 1);
        double start = c.getX();
        boolean[] away = {false};
        h.onEachTick(() -> {
            // Four blocks back from where he stood is away; the last cell before the moat, two blocks past that spot, is the walk back.
            if (c.getX() < start - 4) away[0] = true;
            h.assertTrue(!away[0] || c.getX() < start + 1.7, "Back at the moat at tick " + h.getTick() + ": " + h.relativePos(c.blockPosition()).toShortString());
            if (h.getTick() >= 1500) {
                h.assertTrue(away[0] && c.isAlive(), "Never stepped back, or dead: " + h.relativePos(c.blockPosition()).toShortString());
                h.succeed();
            }
        });
    }

    /** Three live blazes beyond a moat of lava on an open floor; they stay on their side of it, as over the lava of a fortress. */
    private static CompanionEntity blazesBeyondLava(GameTestHelper h) {
        floor(h); moat(h);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(1, new ItemStack(Items.BREAD, 16));
        // As in the game, where he looks far about him; within 16 (the test world's) a few steps back already leave the blazes out of it.
        c.setSearchRadius(64);
        List<Mob> blazes = new ArrayList<>();
        for (int i = 0; i < 3; i++) blazes.add(h.spawn(EntityType.BLAZE, 25, GROUND + 1, 10 + i * 6));
        double line = h.absolutePos(new BlockPos(24, GROUND, 16)).getX(), his = h.absolutePos(new BlockPos(12, GROUND, 16)).getX();
        h.onEachTick(() -> {
            for (Mob blaze : blazes) {
                if ((blaze.getX() - line) * Math.signum(line - his) < -1) blaze.teleportTo(line + .5, blaze.getY(), blaze.getZ());
                if (blaze.getTarget() == null && c.isAlive()) blaze.setTarget(c);
            }
        });
        return c;
    }

    private static void givenUp(GameTestHelper h, String plan) { givenUp(h, plan, 1800); }

    private static void givenUp(GameTestHelper h, String plan, int deadline) {
        CompanionEntity c = blazesBeyondLava(h);
        var server = h.getLevel().getServer();
        var run = CompanionPlanRunner.run(CompanionPlanCodec.parsePlan(JsonParser.parseString(plan)),
                new CompanionServerPlanPort(new CompanionPlanScheduler(server), c.getOwnerId(), "gametest-out-of-fire", () -> false));
        h.onEachTick(() -> {
            if (run.isDone()) {
                String report = run.join().report();
                // hunt_mobs may also end by its stall first, standing where he does not walk at them: as honest an end.
                h.assertTrue(report.contains("не дойти и не достать") || report.contains("Не смог добраться"), "Ended for another reason: " + report);
                h.assertTrue(c.isAlive() && bread(c) >= 8, "Bread left " + bread(c) + ": " + report);
                h.succeed();
            }
            if (h.getTick() >= deadline) h.fail("Still at it under the fire: bread " + bread(c) + ", health " + c.getHealth() + ", " + c.getLastTaskResult());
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
        // Too high for the blade from under it.
        var skeleton = h.spawn(EntityType.SKELETON, 20, GROUND + 6, 16);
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

    /** A zombie at his side while a skeleton beyond the moat keeps hitting him: the zombie is struck, on no order, on guard and on a hunt. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void zombieAtHisSideIsStruck(GameTestHelper h) { zombieAtHisSide(h, ""); }

    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void onGuardTheZombieAtHisSideIsStruck(GameTestHelper h) { zombieAtHisSide(h, "protect"); }

    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void onAHuntTheZombieAtHisSideIsStruck(GameTestHelper h) { zombieAtHisSide(h, "hunt_mobs"); }

    private static void zombieAtHisSide(GameTestHelper h, String order) {
        floor(h); moat(h);
        CompanionEntity c = spawn(h, 12, 16);
        ServerPlayer player = owner(h, c);
        var skeleton = still(h, 23, GROUND + 1, 16);
        if (!order.isEmpty()) CompanionEvents.executeAction(player, order, "", 1);
        Mob[] zombie = {null};
        h.onEachTick(() -> {
            long tick = h.getTick();
            if (tick % 20 == 2) shoot(h, skeleton, c);
            if (tick == 45) {
                zombie[0] = h.spawn(EntityType.ZOMBIE, 1, GROUND + 1, 1);
                zombie[0].setTarget(c);
            }
            cling(zombie[0], c, player.blockPosition());
            if (zombie[0] != null && zombie[0].getHealth() < zombie[0].getMaxHealth()) h.succeed();
            if (tick == 85) h.fail("The zombie at his side is not struck: target " + c.getTarget() + ", health " + c.getHealth());
        });
    }

    /** On guard, shot at from beyond the moat on an open floor, a zombie comes for the player: he stops stepping back and strikes it. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void theSteppingBackGivesWayToThePlayersAttacker(GameTestHelper h) {
        floor(h); moat(h);
        CompanionEntity c = spawn(h, 12, 16);
        ServerPlayer player = owner(h, c);
        var skeleton = still(h, 23, GROUND + 1, 16);
        CompanionEvents.executeAction(player, "protect", "", 1);
        Mob[] zombie = {null};
        h.onEachTick(() -> {
            long tick = h.getTick();
            if (tick % 20 == 2) shoot(h, skeleton, c);
            if (tick == 40) {
                zombie[0] = h.spawn(EntityType.ZOMBIE, 1, GROUND + 1, 1);
                move(zombie[0], toward(player.blockPosition(), skeleton.blockPosition(), 1));
                // It stands by the player: a walking one leaves him behind, his run is at the player's pace.
                zombie[0].setNoAi(true);
                player.setLastHurtByMob(zombie[0]);
            }
            if (zombie[0] != null && tick % 20 == 0 && zombie[0].isAlive()) player.setLastHurtByMob(zombie[0]);
            if (zombie[0] != null && zombie[0].getHealth() < zombie[0].getMaxHealth()) h.succeed();
            if (tick == 140) h.fail("The player's attacker is not struck: at " + h.relativePos(c.blockPosition()).toShortString() + ", target " + c.getTarget());
        });
    }

    /** A second skeleton on his side of the moat is held back with the one that shoots only till a way to it is asked: then it is struck. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aNeighbourWithinReachIsNotHeldBack(GameTestHelper h) {
        floor(h); moat(h);
        CompanionEntity c = spawn(h, 12, 16);
        var shooter = still(h, 23, GROUND + 1, 16);
        var near = still(h, 9, GROUND + 1, 23);
        CompanionEvents.executeAction(owner(h, c), "hunt_mobs", "", 1);
        h.onEachTick(() -> {
            if (h.getTick() == 2 || h.getTick() == 22) shoot(h, shooter, c);
            if (near.getHealth() < near.getMaxHealth()) h.succeed();
            if (h.getTick() == 350) h.fail("The one he can get to is not struck: at " + h.relativePos(c.blockPosition()).toShortString() + ", target " + c.getTarget());
        });
    }

    /** A skeleton on a pillar two blocks high in the open: the blade reaches it from the floor beside, so «убей монстров» kills it. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void skeletonOnALowPillarIsStruck(GameTestHelper h) {
        floor(h);
        h.setBlock(new BlockPos(20, GROUND + 1, 16), Blocks.NETHER_BRICKS);
        h.setBlock(new BlockPos(20, GROUND + 2, 16), Blocks.NETHER_BRICKS);
        CompanionEntity c = spawn(h, 12, 16);
        var skeleton = still(h, 20, GROUND + 3, 16);
        CompanionEvents.executeAction(owner(h, c), "hunt_mobs", "", 1);
        h.onEachTick(() -> {
            if (h.getTick() % 20 == 2 && skeleton.isAlive()) shoot(h, skeleton, c);
            if (skeleton.getHealth() < skeleton.getMaxHealth()) h.succeed();
            if (h.getTick() == 500) h.fail("Never struck: at " + h.relativePos(c.blockPosition()).toShortString() + ", " + c.getLastTaskResult());
        });
    }

    /** Found beyond reach, then down by him: struck, and still chased when the blow throws it three blocks back. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void theShooterThatJumpedDownIsFoughtOn(GameTestHelper h) {
        floor(h); moat(h);
        CompanionEntity c = spawn(h, 12, 16);
        var skeleton = still(h, 23, GROUND + 1, 16);
        // On a hunt: with no order a target is let go once he is far from the player.
        CompanionEvents.executeAction(owner(h, c), "hunt_mobs", "", 1);
        float[] health = {skeleton.getMaxHealth()};
        int[] struck = {0};
        h.onEachTick(() -> {
            long tick = h.getTick();
            if (tick == 2 || tick == 22) shoot(h, skeleton, c);
            if (tick == 150) move(skeleton, toward(c.blockPosition(), skeleton.blockPosition(), 1));
            if (tick > 150 && skeleton.getHealth() < health[0]) {
                health[0] = skeleton.getHealth();
                if (++struck[0] == 2) h.succeed();
                // Thrown back by the blow.
                move(skeleton, toward(c.blockPosition(), middle(h), 4).atY(middle(h).getY()));
            }
            if (tick == 300) h.fail("Struck " + struck[0] + " times: at " + h.relativePos(c.blockPosition()).toShortString() + ", target " + c.getTarget());
        });
    }

    /** Found beyond reach, then it jumps down on his side and shoots the player: he goes and strikes it. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void theShooterThatJumpedDownAndShootsThePlayerIsStruck(GameTestHelper h) {
        floor(h); moat(h);
        CompanionEntity c = spawn(h, 12, 16);
        ServerPlayer player = owner(h, c);
        var skeleton = still(h, 23, GROUND + 1, 16);
        h.onEachTick(() -> {
            long tick = h.getTick();
            if (tick == 2 || tick == 22) shoot(h, skeleton, c);
            if (tick == 150) move(skeleton, toward(player.blockPosition(), c.blockPosition(), 4));
            if (tick > 150 && tick % 20 == 0) player.setLastHurtByMob(skeleton);
            if (skeleton.getHealth() < skeleton.getMaxHealth()) h.succeed();
            if (tick == 250) h.fail("Not struck: at " + h.relativePos(c.blockPosition()).toShortString() + ", target " + c.getTarget());
        });
    }

    /** His shield takes every shot and the floor under him burns: he steps out of the fire, and the hunt is given up all the same. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void shieldedInTheFireHeStepsOutAndTheHuntEnds(GameTestHelper h) {
        floor(h); moat(h);
        // A pocket on the moat's edge: wherever he steps in it the skeleton stays within the shield's sixteen blocks.
        for (int y = GROUND + 1; y <= GROUND + 3; y++) {
            for (int x = 9; x <= 14; x++) { h.setBlock(new BlockPos(x, y, 13), Blocks.BEDROCK); h.setBlock(new BlockPos(x, y, 19), Blocks.BEDROCK); }
            for (int z = 13; z <= 19; z++) h.setBlock(new BlockPos(9, y, z), Blocks.BEDROCK);
        }
        CompanionEntity c = spawn(h, 13, 16);
        c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        var skeleton = still(h, 23, GROUND + 1, 16);
        // A bow in its hand: the shield is raised against it.
        skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        CompanionEvents.executeAction(owner(h, c), "hunt_mobs", "", 1);
        BlockPos[] fire = {null};
        int[] burning = {0};
        h.onEachTick(() -> {
            long tick = h.getTick();
            // With the shield up and turned to the skeleton they are all taken by it.
            if (tick % 20 == 2 && tick > 20) shoot(h, skeleton, c);
            // The fake shots find him from any side, the shield does not: the scene is about the fire and the order's end.
            if (tick % 20 == 3) c.setHealth(c.getMaxHealth());
            // Lit once he has stepped back and stands held: a run to cover would carry him out of it by itself.
            if (tick == 250) {
                fire[0] = c.blockPosition();
                h.getLevel().setBlockAndUpdate(fire[0].below(), Blocks.NETHERRACK.defaultBlockState());
                h.getLevel().setBlockAndUpdate(fire[0], Blocks.FIRE.defaultBlockState());
            }
            if (tick > 250 && h.getLevel().getBlockState(c.blockPosition()).is(Blocks.FIRE)) burning[0]++; else burning[0] = 0;
            if (burning[0] > 40) h.fail("Stands in the fire: " + h.relativePos(c.blockPosition()).toShortString() + ", blocking " + c.isBlocking());
            if (c.getLastTaskResult().contains("не дойти и не достать")) h.succeed();
            if (tick == 1100) h.fail("The hunt goes on: " + c.getLastTaskResult());
        });
    }

    private static void moat(GameTestHelper h) {
        for (int x = 15; x <= 21; x++) for (int z = 1; z < 31; z++) for (int y = 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), y <= 1 ? Blocks.LAVA : Blocks.AIR);
    }

    private static Mob still(GameTestHelper h, int x, int y, int z) {
        Mob skeleton = h.spawn(EntityType.SKELETON, x, y, z);
        skeleton.setNoAi(true);
        return skeleton;
    }

    /** A zombie at his side stays there, whichever way he walks: a step from him towards {@code side}. */
    private static void cling(Mob zombie, CompanionEntity c, BlockPos side) {
        if (zombie != null && zombie.distanceToSqr(c) > 1.7) zombie.teleportTo(c.getX() + Integer.signum(side.getX() - c.getBlockX()), c.getY(), c.getZ());
    }

    private static void move(Mob mob, BlockPos to) { mob.teleportTo(to.getX() + .5, to.getY(), to.getZ() + .5); }

    /** {@code blocks} from one spot towards another, straight or slant. */
    private static BlockPos toward(BlockPos from, BlockPos to, int blocks) {
        return from.offset(Integer.signum(to.getX() - from.getX()) * blocks, 0, Integer.signum(to.getZ() - from.getZ()) * blocks);
    }

    private static BlockPos middle(GameTestHelper h) { return h.absolutePos(new BlockPos(8, GROUND + 1, 16)); }

    private static void shoot(GameTestHelper h, Mob by, CompanionEntity c) {
        var arrow = new net.minecraft.world.entity.projectile.Arrow(h.getLevel(), by, new ItemStack(Items.ARROW), null);
        // The push of a hit goes along the arrow's flight; an arrow at rest pushes him a random way, into the lava of the moat too.
        arrow.setDeltaMovement(c.position().subtract(by.position()).normalize());
        c.hurt(h.getLevel().damageSources().arrow(arrow, by), 1);
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }

    private static int bread(CompanionEntity c) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.BREAD)) n += c.getItem(i).getCount();
        return n;
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 9; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            h.setBlock(new BlockPos(x, y, z), y == 0 || y == GROUND + 9 || border ? Blocks.BEDROCK : y <= GROUND ? Blocks.NETHER_BRICKS : Blocks.AIR);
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
