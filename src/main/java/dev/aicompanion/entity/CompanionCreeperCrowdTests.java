package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A burning creeper within reach while a zombie is on him: whose the ready swing is ({@code CompanionCreeperGuard.strikeBack}). Of the
 * creeper deaths of 12.12-22.12 nine in ten had the swings of the fatal fuse go to the zombie.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCreeperCrowdTests {
    private static final int Y = 3, TOUGH = 1000, FIRST_BLOW = 200, FUSE_RUNNING = 10;

    private CompanionCreeperCrowdTests() { }

    /**
     * Penned between two zombies, rock at his back and a creeper lit in the corridor before him: nowhere to go. His blow at it throws it
     * back before it goes off (run 462mobsa-1/mobs: the swings of the fuse went to the zombies, the creeper two blocks off, dead).
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 400)
    public static void aLitCreeperInReachIsStruckBeforeTheZombiesOnHim(GameTestHelper h) {
        rock(h);
        for (int x = 4; x <= 6; x++) carve(h, x, 5);
        for (int z = 6; z <= 13; z++) carve(h, 5, z);
        CompanionEntity c = armed(h, 5);
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        c.setCreeperWall(false);
        c.setCritJump(false);
        zombie(h, c, 6, 5);
        zombie(h, c, 4, 5);
        Creeper[] creeper = {null};
        boolean[] struck = {false};
        long begun = h.getTick();
        h.onEachTick(() -> {
            if (creeper[0] == null) {
                h.assertTrue(h.getTick() - begun < FIRST_BLOW, "SETUP: no zombie struck him");
                if (!(c.getLastHurtByMob() instanceof Zombie)) return;
                creeper[0] = creeper(h, c, new Vec3(5.5, Y, 7.9));
                creeper[0].ignite();
                return;
            }
            if (creeper[0].isAlive()) {
                struck[0] |= creeper[0].getLastHurtByMob() == c && creeper[0].getHealth() < creeper[0].getMaxHealth();
                return;
            }
            h.assertTrue(struck[0], "The creeper blew without a blow of his, he at " + c.getHealth() + " health");
            h.assertTrue(c.isAlive(), "Died of the blast after his blow");
            h.succeed();
        });
    }

    /**
     * The control: a way out, a zombie that has just struck him, his swing ready and a fuse just lit. His next swing still comes in time for the
     * creeper, so this one is the zombie's (with every swing of the fuse at the creeper three zombies killed him in 29 fights of 256, not in 10).
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void aFuseJustLitLeavesTheSwingToTheZombie(GameTestHelper h) {
        CompanionEntity c = inTheRoom(h);
        Zombie zombie = zombie(h, c, 8, 4);
        Creeper creeper = creeper(h, c, new Vec3(6, Y, 5.5));
        guardTurn(h, c, zombie, creeper);
        h.assertTrue(zombie.getHealth() < TOUGH && creeper.getHealth() == creeper.getMaxHealth(),
                "The swing was not the zombie's: creeper " + creeper.getHealth() + ", zombie " + zombie.getHealth());
        h.succeed();
    }

    /** Of two burning creepers in reach the swing goes to the one nearest to blowing, not to the one nearest to him (run h2d/void-4). */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void theSwingGoesToTheCreeperNearestToBlowing(GameTestHelper h) {
        CompanionEntity c = inTheRoom(h);
        Zombie zombie = zombie(h, c, 8, 4);
        Creeper nearer = creeper(h, c, new Vec3(6.5, Y, 5.5)), older = creeper(h, c, new Vec3(8.5, Y, 8));
        ObfuscationReflectionHelper.setPrivateValue(Creeper.class, older, FUSE_RUNNING, "oldSwell");
        guardTurn(h, c, zombie, nearer, older);
        h.assertTrue(older.getHealth() < older.getMaxHealth() && nearer.getHealth() == nearer.getMaxHealth() && zombie.getHealth() == TOUGH,
                "The swing was not the older fuse's: older " + older.getHealth() + ", nearer " + nearer.getHealth() + ", zombie " + zombie.getHealth());
        h.succeed();
    }

    /** The fuses lit, a blow of the zombie on him, and at once the guard's turn: its first tick, with nothing having run in between. */
    private static void guardTurn(GameTestHelper h, CompanionEntity c, Zombie zombie, Creeper... creepers) {
        for (Creeper creeper : creepers) creeper.ignite();
        h.assertTrue(c.hurt(h.getLevel().damageSources().mobAttack(zombie), 1) && c.combat.swingReady(), "SETUP: not struck, or his swing is not ready");
        h.assertTrue(c.creeperGuard.canStart(), "SETUP: the guard does not take the turn");
        c.creeperGuard.start();
        c.creeperGuard.tick();
    }

    /** An open room under rock with a way out to the east, he in it at x 8. */
    private static CompanionEntity inTheRoom(GameTestHelper h) {
        rock(h);
        for (int x = 2; x <= 18; x++) for (int z = 3; z <= 8; z++) carve(h, x, z);
        return armed(h, 8);
    }

    private static void rock(GameTestHelper h) {
        for (int x = 0; x <= 20; x++) for (int z = 0; z <= 16; z++) for (int y = 0; y <= 8; y++) {
            h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.BEDROCK : Blocks.STONE);
        }
    }

    private static void carve(GameTestHelper h, int x, int z) {
        for (int up = 0; up < 2; up++) h.setBlock(new BlockPos(x, Y + up, z), Blocks.AIR);
    }

    /** Him at (x, 5) with a stone sword and cobblestone, his owner on top of the rock. */
    private static CompanionEntity armed(GameTestHelper h, int x) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), new Vec3(x + .5, Y, 5.5));
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos top = h.absolutePos(new BlockPos(x, 9, 5));
        owner.teleportTo(top.getX() + .5, top.getY(), top.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        c.setItem(1, new ItemStack(Items.COBBLESTONE, 64));
        // Standing, as he is by the time a fuse is lit (a body just spawned has not yet touched the ground).
        c.setOnGround(true);
        return c;
    }

    /** A zombie that stands where it is put, on him, and takes any number of blows. */
    private static Zombie zombie(GameTestHelper h, CompanionEntity c, int x, int z) {
        Zombie zombie = h.spawn(EntityType.ZOMBIE, new Vec3(x + .5, Y, z + .5));
        zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        zombie.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(1);
        zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(TOUGH);
        zombie.setHealth(TOUGH);
        zombie.setPersistenceRequired();
        zombie.setTarget(c);
        return zombie;
    }

    private static Creeper creeper(GameTestHelper h, CompanionEntity c, Vec3 at) {
        Creeper creeper = h.spawn(EntityType.CREEPER, at);
        creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        creeper.setPersistenceRequired();
        creeper.setTarget(c);
        return creeper;
    }
}
