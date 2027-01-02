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
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The way out of a lit fuse in a block of rock with a cave cut into it, no mine and no order: a lit creeper one blow from death is struck,
 * and the way never leads past the creeper.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCreeperEscapeTests {
    private static final int SIZE = 48, CENTER = 24, GROUND = 21, TIMEOUT = 600, TUNNEL_Y = 10, STAND = 6, FUSE_TICKS = 200;
    private static final int CHAMBER_REACH = 13, CHAMBER_HEIGHT = 4, AWAY_Z = 6, BURN_TICKS = 14;
    /** Health of a creeper that one blow kills (a stone sword does five). */
    private static final float ONE_BLOW = 3;
    /** The slope by the height at which he stands on each ledge, west to east, as the run's by its row z -47: a landing, steps of one, then drops of three, one, two, two. */
    private static final int[] FEET = {15, 15, 15, 14, 13, 12, 11, 8, 7, 5, 3, 2, 2, 2, 2, 2, 2};
    private static final int WEST = 28, NORTH = 30, WIDTH = 7, ROOF = 18, HIS_LEDGE = 5, ITS_LEDGE = 6, MIDDLE = 3, WATCH_TICKS = 200, NO_LANDING = 3, WIDER = 2, BESIDE = 2;
    private static final float KEPT = 10, AS_IN_THE_RUN = 15;
    private static final double STEP_DOWN = .5, RIGHT_BY = 2.4, A_LUNGE_OFF = 3.6;
    /** Ticks to his next swing right after a blow, as in the run. */
    private static final int SWING_LEFT = 6;
    /** The stairs scene, from where he stands: the entrance (a cell of the ground level) and the stairs north down from it, how many; the ticks to be in them and to be alive after. */
    private static final int STAIRS_WEST = 2, ENTRANCE_SOUTH = 4, STAIRS = 9, IN_TICKS = 20, ALIVE_AT = 45, WALL_REACH = 9;
    private static final String STRIKE_FIRST = "Бью крипера";
    /** What he says when he steps away from a creeper he does not fight. */
    private static final String WARY = "Рядом крипер";

    private CompanionCreeperEscapeTests() { }

    /**
     * Stuck where he stands (water under a ledge did that in run ct36 20261031 void-4: twenty ticks of the run went nowhere), a lit creeper
     * one blow from death two blocks off with a wall at its back, its fuse already half burned when he comes in sight, so that no blow
     * before the run is left: the blow that kills it is struck before the fuse burns down, and no blast comes.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLitCreeperOneBlowFromDeathWithinReachIsFinishedNotRunFrom(GameTestHelper h) {
        rock(h);
        CompanionEntity c = rig(h);
        BlockPos foot = chamber(h);
        for (int dy = 0; dy < 2; dy++) h.getLevel().setBlock(foot.offset(STAND + 3, dy, 0), Blocks.STONE.defaultBlockState(), 2 | 16);
        place(c, foot.offset(0, 0, -AWAY_Z));
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        Creeper creeper = spawn(h, new Vec3(foot.getX() + STAND + 2.5, foot.getY(), foot.getZ() + .5));
        creeper.setHealth(ONE_BLOW);
        creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        creeper.ignite();
        float health = c.getHealth();
        long begun = h.getTick();
        h.onEachTick(() -> {
            long elapsed = h.getTick() - begun;
            if (elapsed == BURN_TICKS) place(c, foot.offset(STAND, 0, 0));
            String trace = " | tick " + elapsed + ", creeper " + (creeper.isAlive() ? "fuse " + String.format("%.2f", creeper.getSwelling(0)) + "," : "gone,") + " health " + creeper.getHealth()
                    + "; he: health " + c.getHealth() + " | " + report(c);
            h.assertTrue(c.getHealth() >= health, "The blast hurt him" + trace);
            if (creeper.isAlive()) {
                h.assertTrue(elapsed < FUSE_TICKS, "The lit creeper never blew" + trace);
                return;
            }
            h.assertTrue(creeper.getHealth() <= 0, "The creeper blew up, it was not finished with the sword" + trace);
            h.succeed();
        });
    }

    /**
     * Run q130a-5 of seed 20261031 (series of 08.12): a creeper lit its fuse 2.4 blocks off right after his blow at a zombie. With a way out
     * of the blast he stood in reach six ticks for his swing to come back, the way was gone, and he ran round the creeper until it blew: dead
     * at eighteen health. Here the same: his swing six ticks off, a still creeper lit 2.4 blocks off in an open chamber. He runs at once, and
     * the blast, if any, leaves him more than half his health.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLitCreeperRightAfterHisBlowIsRunFromNotWaitedOut(GameTestHelper h) throws ReflectiveOperationException { rightAfterHisBlow(h, RIGHT_BY); }

    /** The same with the creeper out of his reach but within a lunge: no step in to it for a blow his swing is not ready for, he runs at once. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLitCreeperALungeOffRightAfterHisBlowIsNotSteppedInTo(GameTestHelper h) throws ReflectiveOperationException { rightAfterHisBlow(h, A_LUNGE_OFF); }

    private static void rightAfterHisBlow(GameTestHelper h, double gap) throws ReflectiveOperationException {
        rock(h);
        CompanionEntity c = rig(h);
        BlockPos foot = chamber(h);
        place(c, foot.offset(STAND, 0, 0));
        Creeper creeper = spawn(h, new Vec3(foot.getX() + STAND + .5 + gap, foot.getY(), foot.getZ() + .5));
        creeper.setHealth(AS_IN_THE_RUN);
        creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        creeper.ignite();
        Object combat = field(c, CompanionEntity.class, "combat");
        var nextSwing = combat.getClass().getDeclaredField("nextSwing");
        nextSwing.setAccessible(true);
        nextSwing.setInt(combat, c.tickCount + SWING_LEFT);
        long begun = h.getTick();
        boolean[] strikeFirst = {false};
        h.onEachTick(() -> {
            long elapsed = h.getTick() - begun;
            // The guard's word for the blow before the run: without it he ran as from any fuse, and the blow first was never in question.
            strikeFirst[0] |= c.getLastTaskResult().startsWith(STRIKE_FIRST);
            String trace = " | tick " + elapsed + ", he at " + c.blockPosition().toShortString() + ", health " + c.getHealth() + ", creeper "
                    + (creeper.isAlive() ? "gap " + String.format("%.1f", c.distanceTo(creeper)) + ", fuse " + String.format("%.2f", creeper.getSwelling(0)) : "gone")
                    + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(c.getHealth() >= KEPT, "The blast took him below half his health" + trace);
            // The swing comes back long before the fuse burns down: a blow at all means he stood by the fuse for it (or stepped in to it).
            h.assertTrue(!creeper.isAlive() || creeper.getHealth() >= AS_IN_THE_RUN, "He waited for his swing by the lit creeper and struck it" + trace);
            if (!creeper.isAlive()) {
                h.assertTrue(strikeFirst[0], "The guard never meant to strike first: the test missed its case" + trace);
                h.succeed();
            }
            else h.assertTrue(elapsed < FUSE_TICKS, "The lit creeper never blew" + trace);
        });
    }

    /**
     * Struck back at a zombie as the guard runs, the bow out for a foe far off: the blow is the sword's from the bag, and the bow is in hand
     * again. With the sword already in hand it stays there.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void struckBackWithTheBowOutItIsTheSwordThatStrikes(GameTestHelper h) throws ReflectiveOperationException {
        rock(h);
        CompanionEntity c = rig(h);
        BlockPos foot = chamber(h);
        place(c, foot.offset(STAND, 0, 0));
        c.tickCount = 300;
        Object guard = field(c, CompanionEntity.class, "creeperGuard");
        var strikeBack = guard.getClass().getDeclaredMethod("strikeBack", net.minecraft.server.level.ServerLevel.class);
        strikeBack.setAccessible(true);
        var near = zombie(h, foot.offset(STAND + 1, 0, 0));
        var far = zombie(h, foot.offset(STAND - 5, 0, 5));
        c.setTarget(far);
        c.setLastHurtByMob(near);
        ItemStack sword = c.getMainHandItem();
        float health = near.getHealth();
        strikeBack.invoke(guard, h.getLevel());
        h.assertTrue(near.getHealth() < health && c.getMainHandItem() == sword, "With the sword in hand: zombie " + near.getHealth() + ", hand " + c.getMainHandItem());

        c.setItem(0, sword);
        c.setItem(1, new ItemStack(Items.ARROW, 64));
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        Object combat = field(c, CompanionEntity.class, "combat");
        var nextSwing = combat.getClass().getDeclaredField("nextSwing");
        nextSwing.setAccessible(true);
        nextSwing.setInt(combat, 0);
        near.invulnerableTime = 0;
        near.setHealth(near.getMaxHealth());
        strikeBack.invoke(guard, h.getLevel());
        float lost = near.getMaxHealth() - near.getHealth();
        h.assertTrue(lost >= 3, "Struck with what was not the sword: " + lost);
        h.assertTrue(c.getMainHandItem().is(Items.BOW) && c.getItem(0).is(Items.STONE_SWORD), "Not as before the blow: hand " + c.getMainHandItem() + " | " + report(c));
        h.succeed();
    }

    private static net.minecraft.world.entity.monster.Zombie zombie(GameTestHelper h, BlockPos at) {
        var zombie = EntityType.ZOMBIE.create(h.getLevel());
        zombie.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        h.getLevel().addFreshEntity(zombie);
        return zombie;
    }

    private static Object field(Object of, Class<?> in, String name) throws ReflectiveOperationException {
        var field = in.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(of);
    }

    /** With the creeper one ledge below him on a slope with a dead end at its top: while the fuse burns he does not go down the slope, which is past the creeper, and the blast, if any, leaves him more than half his health. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLitCreeperOnTheLedgeBelowIsNotRunPastDownTheSlope(GameTestHelper h) { onTheLedgeAbove(h, false); }

    /** The same with the bag of the run (cobblestone, which there goes for a wall): he does not go down the slope either, and keeps more than half his health. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLitCreeperOnTheLedgeBelowIsNotRunPastWithBlocksForAWall(GameTestHelper h) { onTheLedgeAbove(h, true); }

    private static void onTheLedgeAbove(GameTestHelper h, boolean blocks) {
        rock(h);
        CompanionEntity c = rig(h);
        if (blocks) c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        for (int i = 0; i < FEET.length; i++) for (int dz = 0; dz < WIDTH; dz++) for (int y = FEET[i]; y <= ROOF; y++) {
            h.getLevel().setBlock(h.absolutePos(new BlockPos(WEST + i, y, NORTH + dz)), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        place(c, h.absolutePos(new BlockPos(WEST + HIS_LEDGE, FEET[HIS_LEDGE], NORTH + MIDDLE)));
        Creeper creeper = spawn(h, Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(WEST + ITS_LEDGE, FEET[ITS_LEDGE], NORTH + MIDDLE))));
        creeper.setHealth(AS_IN_THE_RUN);
        creeper.setTarget(c);
        long begun = h.getTick();
        double ledge = c.getY();
        h.onEachTick(() -> {
            long elapsed = h.getTick() - begun;
            if (creeper.isAlive() && creeper.getTarget() == null) creeper.setTarget(c);
            String trace = " | tick " + elapsed + ", he at " + c.blockPosition().toShortString() + ", health " + c.getHealth() + ", creeper "
                    + (creeper.isAlive() ? "at " + creeper.blockPosition().toShortString() + ", gap " + String.format("%.1f", c.distanceTo(creeper)) + ", fuse "
                    + String.format("%.2f", creeper.getSwelling(0)) + ", health " + creeper.getHealth() : "gone") + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(c.getHealth() >= KEPT, "The blast took him below half his health" + trace);
            h.assertTrue(!creeper.isAlive() || creeper.getSwellDir() <= 0 || c.getY() > ledge - STEP_DOWN, "He ran down the slope past the lit creeper" + trace);
            if (!creeper.isAlive() || elapsed >= WATCH_TICKS) h.succeed();
        });
    }

    /**
     * The far side before the fuse is lit: the guard judges whether he has a way out, and it must judge as the run will find it. No landing
     * behind him here, the slope is wide enough to pass the creeper, and the creeper stands still three ledges below him, after him, too far
     * for its fuse: the only way out that gets clear is past it, so that is no way out, he has no room to fight it and does not go down to
     * meet it (the player is beside him, as he meets a creeper by the player). Its fuse is never lit.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void anUnlitCreeperBelowWithNoWayOutButPastItIsNotGoneDownTo(GameTestHelper h) {
        rock(h);
        CompanionEntity c = rig(h);
        for (int i = NO_LANDING; i < FEET.length; i++) for (int dz = -WIDER; dz < WIDTH + WIDER; dz++) for (int y = FEET[i]; y <= ROOF; y++) {
            h.getLevel().setBlock(h.absolutePos(new BlockPos(WEST + i, y, NORTH + dz)), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        BlockPos top = h.absolutePos(new BlockPos(WEST + NO_LANDING, FEET[NO_LANDING], NORTH + MIDDLE));
        place(c, top);
        // The player beside him; in creative the creeper hunts him, not the player.
        ServerPlayer player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        player.setGameMode(GameType.CREATIVE);
        BlockPos beside = top.offset(top.subtract(h.absolutePos(new BlockPos(WEST + NO_LANDING, FEET[NO_LANDING], NORTH + MIDDLE - BESIDE))));
        player.teleportTo(beside.getX() + .5, beside.getY(), beside.getZ() + .5);
        Creeper creeper = creeper(h, h.absolutePos(new BlockPos(WEST + ITS_LEDGE, FEET[ITS_LEDGE], NORTH + MIDDLE)));
        creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        creeper.setTarget(c);
        long begun = h.getTick();
        boolean[] wary = {false};
        h.onEachTick(() -> {
            if (creeper.isAlive() && creeper.getTarget() == null) creeper.setTarget(c);
            String trace = " | tick " + (h.getTick() - begun) + ", he at " + rel(h, c.blockPosition()) + ", health " + c.getHealth() + ", creeper "
                    + (creeper.isAlive() ? "gap " + String.format("%.1f", c.distanceTo(creeper)) + ", health " + creeper.getHealth() : "gone") + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            h.assertTrue(creeper.isAlive() && creeper.getSwellDir() <= 0, "He went down to a creeper with no way out but past it, and its fuse was lit" + trace);
            wary[0] |= c.getLastTaskResult().contains(WARY);
            if (h.getTick() - begun < WATCH_TICKS) return;
            h.assertTrue(wary[0], "He took no notice of the creeper at all" + trace);
            h.succeed();
        });
    }

    /**
     * Run h2c-s314159 lava (series of 15.12, tick 840028): on the surface beside the open top of his own stairs two creepers are lit in one tick, 2.9 and 3.6 blocks off, right after his
     * blow; the way out of their sight is three blocks down into the stairs, a cell wide, and on down. Twenty-six ticks later he stood on the edge of the opening, and the blast killed him
     * at full health: at the run's pace he went over the opening and back. He drops into it.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void fromTwoFusesHeDropsIntoHisOwnStairsNotOverThem(GameTestHelper h) throws ReflectiveOperationException {
        rock(h);
        CompanionEntity c = rig(h);
        BlockPos stand = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER));
        for (int k = 0; k < STAIRS; k++) for (int dy = 0; dy < 3; dy++) h.getLevel().setBlock(stand.offset(-STAIRS_WEST, dy - k, ENTRANCE_SOUTH - k), Blocks.AIR.defaultBlockState(), 2 | 16);
        // The slope that was north of him: over the ground there is no other way out within the run's few steps.
        for (int x = -WALL_REACH; x <= WALL_REACH; x++) for (int dy = 0; dy < 3; dy++) h.getLevel().setBlock(stand.offset(x, dy, -1), Blocks.STONE.defaultBlockState(), 2 | 16);
        place(c, stand);
        Creeper near = spawn(h, new Vec3(stand.getX() + .6, stand.getY(), stand.getZ() + 3.4)), far = spawn(h, new Vec3(stand.getX() + 2.5, stand.getY(), stand.getZ() + 3.5));
        for (Creeper creeper : new Creeper[] {near, far}) {
            creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            creeper.ignite();
        }
        Object combat = field(c, CompanionEntity.class, "combat");
        var nextSwing = combat.getClass().getDeclaredField("nextSwing");
        nextSwing.setAccessible(true);
        nextSwing.setInt(combat, c.tickCount + SWING_LEFT);
        long begun = h.getTick();
        h.onEachTick(() -> {
            long elapsed = h.getTick() - begun;
            String trace = " | tick " + elapsed + ", he at " + String.format("%.2f %.2f %.2f", c.getX() - stand.getX(), c.getY() - stand.getY(), c.getZ() - stand.getZ())
                    + ", health " + c.getHealth() + ", creepers " + (near.isAlive() ? String.format("%.2f", near.getSwelling(0)) : "gone") + "/" + (far.isAlive() ? String.format("%.2f", far.getSwelling(0)) : "gone") + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (elapsed == IN_TICKS) h.assertTrue(c.getY() < stand.getY() - 1, "He is not in his stairs yet" + trace);
            if (elapsed < ALIVE_AT) return;
            h.assertTrue(c.getHealth() >= KEPT, "The blasts took him below half his health" + trace);
            h.succeed();
        });
    }

    /** A chamber cut into the rock under a roof, wide enough to cross; returns its first floor cell. */
    private static BlockPos chamber(GameTestHelper h) {
        BlockPos foot = h.absolutePos(new BlockPos(CENTER - STAND, TUNNEL_Y, CENTER));
        for (int dx = 0; dx <= CHAMBER_REACH; dx++) for (int dz = -CHAMBER_REACH / 2; dz <= CHAMBER_REACH / 2; dz++) for (int dy = 0; dy < CHAMBER_HEIGHT; dy++) {
            h.getLevel().setBlock(foot.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        return foot;
    }

    /** Bedrock floor and walls, stone, dirt and grass up to the ground: the rock the caves of these tests are cut into. */
    private static void rock(GameTestHelper h) {
        var level = h.getLevel();
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) for (int y = 0; y <= GROUND; y++) {
            boolean edge = x == 0 || z == 0 || x == SIZE - 1 || z == SIZE - 1;
            Block block = y == 0 || edge ? Blocks.BEDROCK : y < GROUND - 2 ? Blocks.STONE : y < GROUND ? Blocks.DIRT : Blocks.GRASS_BLOCK;
            level.setBlock(h.absolutePos(new BlockPos(x, y, z)), block.defaultBlockState(), 2 | 16);
        }
    }

    /** The companion on the rock with a stone sword in hand, and his owner by him. */
    private static CompanionEntity rig(GameTestHelper h) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        return companion;
    }

    private static String report(CompanionEntity c) { return c.getLastTaskResult() + " | bag: " + c.getStoredItemsSummary(); }

    private static String rel(GameTestHelper h, BlockPos world) { return world.toShortString(); }

    private static void place(CompanionEntity c, BlockPos stand) { c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5); }

    private static Creeper creeper(GameTestHelper h, BlockPos at) { return spawn(h, Vec3.atBottomCenterOf(at)); }

    /** At a world position, whatever way the structure is turned. */
    private static Creeper spawn(GameTestHelper h, Vec3 at) {
        Creeper creeper = EntityType.CREEPER.create(h.getLevel());
        creeper.moveTo(at.x, at.y, at.z, 0, 0);
        h.getLevel().addFreshEntity(creeper);
        creeper.setPersistenceRequired();
        return creeper;
    }
}
