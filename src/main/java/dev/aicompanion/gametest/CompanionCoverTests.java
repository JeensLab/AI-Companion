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
     * The same scene, and the shot sets him alight (a blaze's fireball does, five seconds): the fire hurts him every second with no one behind
     * it, and that is no blow of a mob. No water about, so nothing for him to run to: he stays hidden while he burns.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void setAlightByTheShotHeStaysInTheCover(GameTestHelper h) {
        CompanionEntity c = arena(h);
        Blaze blaze = h.spawn(EntityType.BLAZE, 8, GROUND + 7, 14);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        int[] hiddenSince = {-1};
        boolean[] shot = {false};
        h.onEachTick(() -> {
            long tick = h.getTick();
            boolean seen = sees(h, blaze, c);
            if (seen) hiddenSince[0] = -1;
            else if (hiddenSince[0] < 0) hiddenSince[0] = (int) tick;
            if (seen && !shot[0] && tick >= 2) {
                shot[0] = true;
                var fireball = new SmallFireball(h.getLevel(), blaze, Vec3.ZERO);
                c.hurt(h.getLevel().damageSources().fireball(fireball, blaze), 1);
                c.igniteForSeconds(5);
            }
            if (hiddenSince[0] >= 0 && tick - hiddenSince[0] >= 40) {
                h.assertTrue(c.isAlive() && c.getHealth() > 0, "Dead");
                h.assertTrue(c.isOnFire(), "The fire was out, the scene proves nothing: " + c.getRemainingFireTicks());
                h.succeed();
            }
            if (tick >= 280) h.fail("Burning, he did not stay out of the blaze's sight: at " + c.blockPosition().toShortString() + ", health "
                    + c.getHealth() + ", fire " + c.getRemainingFireTicks() + ", hidden since " + hiddenSince[0]);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void theShooterComesWithinReachHeFightsItEvenId(GameTestHelper h) { comesWithinReach(h, 0); }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void theShooterComesWithinReachHeFightsItOddId(GameTestHelper h) { comesWithinReach(h, 1); }

    /**
     * Shot from the air, he goes behind the wall; a second later the blaze drops to the floor by him. The cover's hold lasts five seconds,
     * so a blaze struck before it is up is struck because the cover let go on the shooter coming within reach. Goals are asked only every
     * second tick, by the parity of the entity id: both parities are run.
     */
    private static void comesWithinReach(GameTestHelper h, int parity) {
        CompanionEntity c = arena(h, parity);
        Blaze blaze = h.spawn(EntityType.BLAZE, 8, GROUND + 7, 14);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        h.runAtTickTime(2, () -> c.hurt(h.getLevel().damageSources().fireball(new SmallFireball(h.getLevel(), blaze, Vec3.ZERO), blaze), 1));
        boolean[] covered = {false};
        h.runAtTickTime(20, () -> {
            h.assertTrue(covered[0], "The cover never began, the scene proves nothing about letting it go");
            Vec3 floor = h.absoluteVec(new Vec3(8.5, GROUND + 1, 3.5));
            blaze.teleportTo(floor.x, floor.y, floor.z);
        });
        h.onEachTick(() -> {
            if (h.getTick() < 20 && covering(c)) covered[0] = true;
            if (blaze.getHealth() < blaze.getMaxHealth()) {
                h.assertTrue(h.getTick() < 95, "Struck only when the hold was over, not when the blaze came within reach: " + h.getTick());
                h.assertTrue(!covering(c), "The cover still held when the blaze was struck");
                h.succeed();
            }
            if (h.getTick() >= 190) h.fail("He never struck the blaze at his feet: at " + c.blockPosition().toShortString() + ", target " + c.getTarget());
        });
    }

    /**
     * A skeleton on his own floor shoots him: his way leads to it, so he goes and strikes it, not behind the wall (Opus review: a way
     * search not finished in its tick read as "no way" and sent him from a skeleton he could reach).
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

    /**
     * The shot is followed at once by a fire (a fireball sets the floor and him alight, and the fire's hurt replaces the game's last damage
     * source ten ticks after, before the way to the cover is found when the searches are busy): no one is behind the last damage then. He
     * goes to the cover all the same, by the shooter noted when the shot hit. The scene: the fire's hurt lands in the very tick of the shot.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void theFireAfterTheShotDoesNotLoseTheShooter(GameTestHelper h) {
        CompanionEntity c = arena(h);
        Blaze blaze = h.spawn(EntityType.BLAZE, 8, GROUND + 7, 14);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        int[] hiddenSince = {-1};
        h.runAtTickTime(2, () -> {
            c.hurt(h.getLevel().damageSources().fireball(new SmallFireball(h.getLevel(), blaze, Vec3.ZERO), blaze), 1);
            c.igniteForSeconds(5);
            c.hurt(h.getLevel().damageSources().inFire(), 2);
            h.assertTrue(c.getLastDamageSource() != null && c.getLastDamageSource().getEntity() == null && c.getLastDamageSource().getDirectEntity() == null,
                    "The last damage is not the fire's, the scene proves nothing: " + c.getLastDamageSource());
        });
        h.onEachTick(() -> {
            long tick = h.getTick();
            if (sees(h, blaze, c)) hiddenSince[0] = -1;
            else if (hiddenSince[0] < 0) hiddenSince[0] = (int) tick;
            if (hiddenSince[0] >= 0 && tick - hiddenSince[0] >= 40) {
                h.assertTrue(c.isAlive(), "Dead");
                h.succeed();
            }
            if (tick >= 280) h.fail("Burning from the shot, he never went out of the blaze's sight: at " + c.blockPosition().toShortString()
                    + ", fire " + c.getRemainingFireTicks() + ", hidden since " + hiddenSince[0]);
        });
    }

    /**
     * Two blazes on two sides of a wall, a roof of stone to the side hides him from both. Each shoots when it sees him, in turns, its fireball
     * flying at him (and knocking him back from it). Hiding from the last shooter only, he went back and forth between the cells behind the
     * wall, each seen by the other blaze (Opus review): he must go under the roof at the second hit, and be hit no more than once after it.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void shotByTwoBlazesHeHidesFromBothAndStays(GameTestHelper h) {
        CompanionEntity c = arena(h);
        // The wall is three wide: round its end it is a few steps from the cells behind it on one side to the cells behind it on the other, and the
        // roof, hiding from both blazes, is a few more steps from either.
        for (int y = GROUND + 1; y <= GROUND + 4; y++) { h.setBlock(new BlockPos(6, y, 6), Blocks.AIR); h.setBlock(new BlockPos(10, y, 6), Blocks.AIR); }
        for (int x = 12; x <= 16; x++) for (int z = 5; z <= 8; z++) h.setBlock(new BlockPos(x, GROUND + 3, z), Blocks.STONE);
        Blaze[] blazes = {h.spawn(EntityType.BLAZE, 8, GROUND + 7, 14), h.spawn(EntityType.BLAZE, 8, GROUND + 7, 1)};
        for (Blaze blaze : blazes) { blaze.setNoAi(true); blaze.setNoGravity(true); }
        int[] hiddenSince = {-1}, hits = {0}, lastShot = {-100};
        h.onEachTick(() -> {
            long tick = h.getTick();
            boolean seen = sees(h, blazes[0], c) || sees(h, blazes[1], c);
            if (seen) hiddenSince[0] = -1;
            else if (hiddenSince[0] < 0) hiddenSince[0] = (int) tick;
            if (tick >= 2 && tick - lastShot[0] >= 20) {
                // In turns: the one whose turn it is, if it sees him, else the other.
                for (int i = 0; i < 2; i++) {
                    Blaze blaze = blazes[(hits[0] + i) % 2];
                    if (!sees(h, blaze, c)) continue;
                    c.hurt(h.getLevel().damageSources().fireball(new SmallFireball(h.getLevel(), blaze, c.getEyePosition().subtract(blaze.getEyePosition())), blaze), 1);
                    hits[0]++;
                    lastShot[0] = (int) tick;
                    break;
                }
            }
            if (hiddenSince[0] >= 0 && tick - hiddenSince[0] >= 60) {
                h.assertTrue(c.isAlive(), "Dead");
                h.assertTrue(hits[0] <= 3, "Hidden from both in the end, but hit " + hits[0] + " times on the way");
                h.succeed();
            }
            if (tick >= 280) h.fail("Shuttling between the blazes: at " + c.blockPosition().toShortString() + ", hit " + hits[0] + " times, hidden since "
                    + hiddenSince[0]);
        });
    }

    /** A blaze hangs just over his head, three blocks over his eyes: out of the blade's reach, and it shoots him. Cover, not a swing at the air. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void shotByABlazeJustOverHisHeadHeGoesBehindAWall(GameTestHelper h) {
        CompanionEntity c = arena(h);
        Blaze blaze = h.spawn(EntityType.BLAZE, 8.5f, GROUND + 5.7f, 8.5f);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        h.runAtTickTime(1, () -> h.assertTrue(!c.isWithinMeleeAttackRange(blaze), "The blaze is within his reach, the scene proves nothing"));
        boolean[] covered = {false};
        int[] hiddenSince = {-1};
        h.runAtTickTime(2, () -> c.hurt(h.getLevel().damageSources().fireball(new SmallFireball(h.getLevel(), blaze, Vec3.ZERO), blaze), 1));
        h.onEachTick(() -> {
            long tick = h.getTick();
            if (covering(c)) covered[0] = true;
            if (sees(h, blaze, c)) hiddenSince[0] = -1;
            else if (hiddenSince[0] < 0) hiddenSince[0] = (int) tick;
            if (hiddenSince[0] >= 0 && tick - hiddenSince[0] >= 40) {
                h.assertTrue(covered[0], "Hidden, but not by the cover");
                h.succeed();
            }
            if (tick >= 280) h.fail("He never went out of sight of the blaze over his head: at " + c.blockPosition().toShortString() + ", covered " + covered[0]);
        });
    }

    /**
     * Ticket 413: by a spawner with nothing left to eat he fought blaze after blaze to his death. Badly hurt, he goes out of the sight of one in his
     * reach as well and says why once; given bread, he comes out and strikes the one that comes at him.
     */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void hungryByASpawnerHeHidesTillHeIsFed(GameTestHelper h) {
        CompanionEntity c = hungry(h);
        h.setBlock(new BlockPos(8, GROUND + 1, 20), Blocks.SPAWNER);
        Blaze blaze = onTheFloor(h, c);
        int[] hidden = {0};
        int[] said = {-1};
        float[] health = {0};
        boolean[] met = {false};
        h.onEachTick(() -> {
            if (hidden[0] < 200) {
                // The blow already on its way as he turned is no fight.
                if (h.getTick() <= 20) health[0] = blaze.getHealth();
                h.assertTrue(blaze.getHealth() == health[0], "He fought on, hungry, with " + c.getHealth() + " at " + h.getTick());
                hidden[0] = covering(c) && !sees(h, blaze, c) ? hidden[0] + 1 : 0;
                if (hidden[0] == 200) {
                    h.assertTrue(c.autonomyLine().startsWith("Еда кончилась") && c.autonomyLine().contains("спавнер"), "Not a word of it: " + c.autonomyLine());
                    said[0] = c.autonomyLineSerial();
                    c.setItem(0, new ItemStack(Items.BREAD, 8));
                }
                h.assertTrue(h.getTick() < 500, "Never hidden: at " + c.blockPosition().toShortString() + ", " + c.getHealth());
            } else if (blaze.getHealth() < health[0]) {
                h.assertTrue(c.autonomyLineSerial() == said[0] || !c.autonomyLine().startsWith("Еда кончилась"), "Said it twice");
                h.succeed();
            } else if (!covering(c) && !met[0]) {
                // It comes at him where he has eaten: struck as ever.
                met[0] = true;
                blaze.teleportTo(c.getX() + 2, c.getY(), c.getZ());
                c.setLastHurtByMob(blaze);
            }
        });
    }

    /** A single blaze with no spawner by is fought as ever. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void hungryBeforeASingleBlazeHeFights(GameTestHelper h) { fights(h, false); }

    /** So is one by its spawner while the player is struck and badly hurt himself. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void hungryHeStandsUpForAPlayerInTrouble(GameTestHelper h) { fights(h, true); }

    private static void fights(GameTestHelper h, boolean trouble) {
        CompanionEntity c = hungry(h);
        if (trouble) h.setBlock(new BlockPos(8, GROUND + 1, 20), Blocks.SPAWNER);
        Blaze blaze = onTheFloor(h, c);
        var player = owner(h, c);
        h.onEachTick(() -> {
            if (trouble) { player.setHealth(8); player.setLastHurtByMob(blaze); }
            h.assertTrue(!covering(c), "He hides");
            if (blaze.getHealth() < blaze.getMaxHealth()) h.succeed();
        });
    }

    /** Ordered to fight while he hides: the order is not left hanging behind the cover, the hunt ends with its own word. */
    @GameTest(template = "empty", timeoutTicks = 800)
    public static void orderedToFightInTheCoverTheOrderEnds(GameTestHelper h) {
        CompanionEntity c = hungry(h);
        h.setBlock(new BlockPos(8, GROUND + 1, 20), Blocks.SPAWNER);
        onTheFloor(h, c);
        h.spawn(EntityType.BLAZE, 10, GROUND + 1, 14).setNoAi(true);
        h.runAtTickTime(100, () -> {
            h.assertTrue(covering(c), "Not hidden, the scene proves nothing");
            CompanionEvents.executeAction(owner(h, c), "hunt_mobs", "", 1);
            h.assertTrue(c.hasActiveWorkOrder(), "Not accepted: " + c.getLastTaskResult());
        });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 110 && !c.hasActiveWorkOrder(), "The order hangs, cover " + covering(c)));
    }

    /** Two blazes shut in stone, neither sees him: hungry and wounded, he still follows the player. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void blazesWalledInDoNotKeepHimFromFollowing(GameTestHelper h) {
        CompanionEntity c = hungry(h);
        for (int i = 0; i < 2; i++) {
            BlockPos cell = new BlockPos(4 + 8 * i, GROUND + 1, 3);
            for (BlockPos at : BlockPos.betweenClosed(cell.offset(-1, 0, -1), cell.offset(1, 2, 1))) h.setBlock(at, Blocks.STONE);
            h.setBlock(cell, Blocks.AIR);
            h.setBlock(cell.above(), Blocks.AIR);
            h.spawn(EntityType.BLAZE, cell.getX(), cell.getY(), cell.getZ()).setNoAi(true);
        }
        follows(h, c);
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 20 && c.distanceTo(owner(h, c)) < 6, "He does not follow: " + c.distanceTo(owner(h, c)) + ", cover " + covering(c)));
    }

    /** The player he follows stands beyond the blazes, as far off as he may be left: he does not go to and fro between the wall and him. */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void hidingAndFollowingAreNotTakenInTurns(GameTestHelper h) {
        CompanionEntity c = hungry(h);
        for (int i = 0; i < 2; i++) h.spawn(EntityType.BLAZE, 6 + 4 * i, GROUND + 1, 12).setNoAi(true);
        follows(h, c);
        int[] starts = {0};
        boolean[] was = {false};
        h.onEachTick(() -> {
            if (covering(c) && !was[0]) starts[0]++;
            was[0] = covering(c);
            h.assertTrue(starts[0] <= 4, "Hid " + starts[0] + " times by " + h.getTick());
            if (h.getTick() == 800) h.succeed();
        });
    }

    private static net.minecraft.server.level.ServerPlayer owner(GameTestHelper h, CompanionEntity c) {
        return (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
    }

    /** «За мной», the player by the far wall. */
    private static void follows(GameTestHelper h, CompanionEntity c) {
        CompanionEvents.executeAction(owner(h, c), "follow", "", 1);
        BlockPos far = h.absolutePos(new BlockPos(8, GROUND + 1, 21));
        owner(h, c).teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
    }

    /** Bread thrown to him where he hides, three blocks off: he fetches it. */
    @GameTest(template = "empty", timeoutTicks = 500)
    public static void breadThrownToHimInTheCoverIsFetched(GameTestHelper h) {
        CompanionEntity c = hungry(h);
        for (int i = 0; i < 2; i++) h.spawn(EntityType.BLAZE, 6 + 4 * i, GROUND + 1, 12).setNoAi(true);
        h.runAtTickTime(100, () -> {
            h.assertTrue(covering(c), "Not hidden, the scene proves nothing");
            var bread = new net.minecraft.world.entity.item.ItemEntity(h.getLevel(), c.getX() + 3, c.getY() + .2, c.getZ(), new ItemStack(Items.BREAD, 5), 0, 0, 0);
            bread.setPickUpDelay(40);
            h.getLevel().addFreshEntity(bread);
        });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 100 && c.getHealth() > 9, "The bread lies by him, cover " + covering(c)));
    }

    private static CompanionEntity hungry(GameTestHelper h) {
        CompanionEntity c = arena(h);
        c.setItem(0, ItemStack.EMPTY);
        c.setHealth(9);
        return c;
    }

    private static Blaze onTheFloor(GameTestHelper h, CompanionEntity c) {
        Blaze blaze = h.spawn(EntityType.BLAZE, 8, GROUND + 1, 10);
        blaze.setNoAi(true);
        c.setLastHurtByMob(blaze);
        return blaze;
    }

    /** Whether his cover goal is running. */
    private static boolean covering(CompanionEntity c) {
        for (var goal : c.goalSelector.getAvailableGoals()) if (goal.isRunning() && goal.getGoal().getClass().getSimpleName().equals("CompanionCover")) return true;
        return false;
    }

    /** A floor walled about, a wall four high across it, he stands before it with a sword, bread and ten health; the player waits away. */
    private static CompanionEntity arena(GameTestHelper h) { return arena(h, -1); }

    /** With {@code parity} 0 or 1 his entity id is even or odd: the ids are counted up, so markers are spawned till the next one is the wanted one. */
    private static CompanionEntity arena(GameTestHelper h, int parity) {
        for (int x = 0; x < 24; x++) for (int z = 0; z < 24; z++) for (int y = 0; y <= GROUND + 10; y++) {
            boolean border = x == 0 || x == 23 || z == 0 || z == 23;
            h.setBlock(new BlockPos(x, y, z), y <= GROUND || border && y <= GROUND + 4 ? Blocks.BEDROCK : Blocks.AIR);
        }
        for (int x = 6; x <= 10; x++) for (int y = GROUND + 1; y <= GROUND + 4; y++) h.setBlock(new BlockPos(x, y, 6), Blocks.STONE);
        if (parity >= 0) for (int guard = 0; guard < 2; guard++) {
            var marker = h.spawn(EntityType.MARKER, 1, GROUND + 1, 1);
            boolean right = (marker.getId() + 1 & 1) == parity;
            marker.discard();
            if (right) break;
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 8, GROUND + 1, 8);
        if (parity >= 0) h.assertTrue((c.getId() & 1) == parity, "The entity id has not the wanted parity: " + c.getId());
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
