package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * In game 31.12, at a Nether fortress: a fireball threw him off the edge he had taken cover at, into the lava; the next time he stood a step
 * from the edge by the player.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFortressEdgeTests {
    private static final int FLOOR = 10;

    private CompanionFortressEdgeTests() { }

    /** Two walls hide him from the blaze: the near one on the very edge over the lava, the other a few steps farther inland. He takes the second. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void heDoesNotHideOnTheEdge(GameTestHelper h) {
        CompanionEntity c = bridge(h, 14, 5, 15, 6);
        walls(h);
        Blaze blaze = h.spawn(EntityType.BLAZE, 14, FLOOR + 3, 24);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        h.runAtTickTime(5, () -> c.hurt(h.getLevel().damageSources().fireball(new SmallFireball(h.getLevel(), blaze, Vec3.ZERO), blaze), 1));
        h.runAtTickTime(90, () -> {
            BlockPos at = h.relativePos(c.blockPosition());
            h.assertTrue(!c.hasLineOfSight(blaze), "Not hidden at all: " + at.toShortString());
            // The scene is turned by some: the distance along the axis, not the sign.
            h.assertTrue(Math.abs(at.getZ()) >= 4, "Hides on the edge over the lava: " + at.toShortString());
            h.succeed();
        });
    }

    /** By the player he stands a step from the edge, a blaze across the gap aims at him: he steps in before its fireball, and the throw leaves him on the bridge. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void byThePlayerHeDoesNotStandOnTheEdge(GameTestHelper h) { shotAtByTheEdge(h, false); }

    /** The same with a bow and arrows: he shoots back, and not from the edge. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void norDoesHeShootFromTheEdge(GameTestHelper h) { shotAtByTheEdge(h, true); }

    /** A blaze takes aim from the side after he has begun chasing a zombie along the exposed edge. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void heStepsInFromTheEdgeWithoutAbandoningHisHunt(GameTestHelper h) {
        CompanionEntity c = bridge(h, 5, 3, 8, 5);
        var zombie = h.spawn(EntityType.ZOMBIE, 21, FLOOR + 1, 3);
        zombie.setNoAi(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        h.assertTrue(c.startWork("hunt_mobs", "", 1).success(), "Hunt refused");
        underFire(h, c, () -> !c.isWorking(), () ->
                h.assertTrue(!zombie.isAlive(), "Hunt abandoned: " + c.getLastTaskResult()));
    }

    /** The same danger while following a player still far ahead. He must step in before catching up. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void heStepsInWhileFollowingAcrossTheBridge(GameTestHelper h) {
        CompanionEntity c = bridge(h, 5, 3, 26, 3);
        var destination = h.absolutePos(new BlockPos(26, FLOOR + 1, 3)).getBottomCenter();
        underFire(h, c, () -> c.distanceToSqr(destination) < 8 * 8, () ->
                h.assertTrue(c.isFollowing(), "Stopped following"));
    }

    private static void underFire(GameTestHelper h, CompanionEntity c, java.util.function.BooleanSupplier arrived, Runnable check) {
        Blaze blaze = h.spawn(EntityType.BLAZE, 10, FLOOR + 2, 25);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        Vec3 start = c.position();
        boolean[] aimed = {false}, inland = {false};
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive() && c.getY() > start.y - 1, "Off the bridge");
            if (!aimed[0] && c.position().subtract(start).horizontalDistance() > 1 && !c.getNavigation().isDone()) {
                blaze.setTarget(c);
                aimed[0] = true;
            }
            BlockPos at = h.relativePos(c.blockPosition());
            if (aimed[0] && Math.abs(at.getX()) < 16 && Math.abs(at.getZ()) >= 6) inland[0] = true;
            if (!arrived.getAsBoolean()) return;
            h.assertTrue(aimed[0], "No shot lined up during the walk");
            h.assertTrue(inland[0], "Walked along the brink under fire");
            check.run();
            h.succeed();
        });
    }

    /** Told to wait at the edge, a blaze aiming at him: a step in, and never farther from the place, however often he looks for a better one. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void toldToWaitHeKeepsByHisPlace(GameTestHelper h) {
        CompanionEntity c = bridge(h, 14, 3, 15, 4);
        c.setFollowing(false);
        Vec3 told = c.position();
        Blaze blaze = h.spawn(EntityType.BLAZE, 14, FLOOR + 2, 24);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        blaze.setTarget(c);
        double[] most = {0};
        h.onEachTick(() -> {
            most[0] = Math.max(most[0], c.position().subtract(told).horizontalDistance());
            h.assertTrue(most[0] <= 2, "Off from where he was told to wait: " + most[0]);
            if (h.getTick() < 200) return;
            h.assertTrue(most[0] >= .7, "Still on the very edge: " + most[0]);
            h.succeed();
        });
    }

    /** «Жди» comes while he is on his way in from the edge: he stays where he was told it, not where he was going. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void toldToWaitOnTheWayInHeStops(GameTestHelper h) {
        CompanionEntity c = bridge(h, 14, 3, 15, 4);
        Blaze blaze = h.spawn(EntityType.BLAZE, 14, FLOOR + 2, 24);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        blaze.setTarget(c);
        ServerPlayer player = (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        Vec3 began = c.position();
        Vec3[] told = {null};
        long[] at = {0};
        h.onEachTick(() -> {
            if (told[0] == null) {
                if (c.position().subtract(began).horizontalDistance() < .3) return;
                CompanionEvents.executeAction(player, "wait", "", 1);
                h.assertTrue(!c.isFollowing(), "The order was not taken");
                told[0] = c.position();
                at[0] = h.getTick();
            }
            double off = c.position().subtract(told[0]).horizontalDistance();
            h.assertTrue(off <= 2, "Went on after the order: " + off);
            if (h.getTick() - at[0] >= 150) h.succeed();
        });
    }

    private static void shotAtByTheEdge(GameTestHelper h, boolean bow) {
        CompanionEntity c = bridge(h, 14, 3, 15, 4);
        if (bow) {
            c.setItem(0, new ItemStack(Items.BOW));
            c.setItem(1, new ItemStack(Items.ARROW, 64));
        }
        Blaze blaze = h.spawn(EntityType.BLAZE, 14, FLOOR + 2, 24);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        blaze.setTarget(c);
        // His arrows do not end the scene before the fireball does its work.
        blaze.setInvulnerable(true);
        if (bow) c.setTarget(blaze);
        double floor = c.getY();
        int[] hit = {0};
        h.onEachTick(() -> {
            if (hit[0] == 0 && h.getTick() >= 80 && h.getTick() % 40 == 0) {
                Vec3 from = blaze.getEyePosition(), way = c.getEyePosition().subtract(0, .5, 0).subtract(from).normalize();
                SmallFireball shot = new SmallFireball(h.getLevel(), blaze, way);
                shot.setPos(from.add(way));
                h.getLevel().addFreshEntity(shot);
            }
            h.assertTrue(c.isAlive() && c.getY() > floor - 1, "Thrown off the bridge at tick " + h.getTick());
            if (h.getTick() == 80) h.assertTrue(Math.abs(h.relativePos(c.blockPosition()).getZ()) >= 6, "By the edge still: " + h.relativePos(c.blockPosition()).toShortString());
            if (bow && h.getTick() == 80) h.assertTrue(c.getItem(1).getCount() < 64, "Not a shot");
            if (hit[0] == 0 && c.getHealth() < c.getMaxHealth()) hit[0] = (int) h.getTick();
            if (hit[0] > 0 && h.getTick() - hit[0] >= 30) h.succeed();
        });
    }

    /** The wall on the edge, right by him, and the one inland. */
    private static void walls(GameTestHelper h) {
        for (int y = FLOOR + 1; y <= FLOOR + 3; y++) {
            for (int x = 12; x <= 16; x++) h.setBlock(new BlockPos(x, y, 4), Blocks.NETHER_BRICKS);
            for (int x = 19; x <= 23; x++) h.setBlock(new BlockPos(x, y, 8), Blocks.NETHER_BRICKS);
        }
    }

    /** A bridge of nether brick seven wide with no parapet over a lake of lava, he in diamond on it and following the player who stands there. */
    private static CompanionEntity bridge(GameTestHelper h, int x, int z, int playerX, int playerZ) {
        for (int bx = 0; bx < 32; bx++) for (int bz = 0; bz < 32; bz++) for (int y = 0; y < 24; y++) {
            boolean shell = bx == 0 || bx == 31 || bz == 0 || bz == 31 || y == 0;
            boolean deck = y == FLOOR && bz >= 3 && bz <= 9;
            h.setBlock(new BlockPos(bx, y, bz), shell ? Blocks.BEDROCK : deck ? Blocks.NETHER_BRICKS : y == 1 ? Blocks.LAVA : Blocks.AIR);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), x, FLOOR + 1, z);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(playerX, FLOOR + 1, playerZ));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        CompanionEvents.executeAction(player, "follow", "", 1);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        return c;
    }
}
