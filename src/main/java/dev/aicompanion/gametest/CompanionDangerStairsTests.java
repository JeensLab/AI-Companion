package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rig;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/**
 * Fight or not (ticket 44, CompanionDanger): a foe on him strikes while he cuts steps up out of a pit (run y44on, seed 20261031, void-4: fifteen blows of three in 290 ticks, twelve loaves eaten, no stroke back). The back-off, where a blow corners him, never runs there:
 * the goal that cuts the steps outranks it and the melee goal, and nobody asked whether he was struck. Now he strikes from the steps and they go on.
 * And a mine trip, where the weighing is silent: a crowd twice his gear is met by the trip's own rules.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDangerStairsTests {
    private static final int PIT_DEPTH = 9, PLAYER_EAST = 11, ANSWER_WITHIN = 3 * 20, WATCH = 5 * 20, CROWD = 12, MOST_LOOKS = 15, BLOWS = 5, GIVE_WAY = 10,
            OVERWHELMING = 6, NEAR_FOOT = 2, HIGH_UP = 8, NARROW = 1, WIDE = 5;
    private static final float WOUNDED = 4, WEAK_BLOW = 1, FEEBLE_BLOW = .2F, ZOMBIE_HEALTH = 8;
    private static final double SLOW_ZOMBIE = .2, UNKILLABLE = 1024, BESIDE = 1.2, BACKED_OFF = 3.5;

    private CompanionDangerStairsTests() { }

    /**
     * Wounded (4 of 20: a reserve of 4.3 against a zombie's 6, and no loaf to mend it) in a pit three wide and nine deep, a player waiting on the turf ten blocks off:
     * he cuts steps up the wall. A zombie then comes to him there and strikes with its hand; he is in danger, but no crowd twice his gear is about:
     * he strikes back within three seconds of the first blow and goes on cutting steps.
     */
    @GameTest(template = "marathon_cave", batch = "danger_stairs", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void aZombieThatStrikesAWoundedManCuttingStepsOutOfAPitIsStruckBack(GameTestHelper h) {
        CompanionEntity c = pit(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BREAD)) c.setItem(slot, ItemStack.EMPTY);
        struckBack(h, c, WOUNDED);
    }

    /** The same at full health: one zombie is no danger to him, and the blow of its hand is answered all the same, not left to the steps (a loaf eaten between two blows ended the danger in run y44on). */
    @GameTest(template = "marathon_cave", batch = "danger_stairs", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void aZombieThatStrikesAHealthyManCuttingStepsOutOfAPitIsStruckBack(GameTestHelper h) {
        struckBack(h, pit(h), 0);
    }

    /**
     * The other half: the same wounded man in a pit eleven wide, where there is room on the floor to back off. A zombie that stands still strikes him as he begins the steps:
     * they let go of him, and he gets three and a half blocks away from it.
     */
    @GameTest(template = "marathon_cave", batch = "danger_stairs", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void aBlowWithRoomToBackOffMakesAWoundedManLeaveTheSteps(GameTestHelper h) {
        CompanionEntity c = pit(h, WIDE);
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BREAD)) c.setItem(slot, ItemStack.EMPTY);
        // A blow that moved him would be the scene's doing, not his.
        c.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        Zombie[] zombie = {null};
        long[] blow = {-1};
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "He died in the pit: health " + c.getHealth());
            if (zombie[0] == null) {
                if (!c.isSelfRescuing()) return;
                zombie[0] = h.spawn(EntityType.ZOMBIE, CENTER, GROUND - PIT_DEPTH + 1, CENTER);
                // On the side of the middle of the pit: he may be at the wall by now, and a zombie in the stone strikes nobody.
                var middle = h.absoluteVec(new Vec3(CENTER + .5, 0, CENTER + .5)).subtract(c.position()).multiply(1, 0, 1);
                var beside = c.position().add((middle.lengthSqr() < .01 ? new Vec3(1, 0, 0) : middle.normalize()).scale(BESIDE));
                zombie[0].moveTo(beside.x, beside.y, beside.z);
                zombie[0].setNoAi(true);
                zombie[0].setPersistenceRequired();
                zombie[0].addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
                zombie[0].getAttribute(Attributes.MAX_HEALTH).setBaseValue(UNKILLABLE);
                zombie[0].setHealth((float) UNKILLABLE);
                c.setHealth(WOUNDED);
                if (c.hurt(c.damageSources().mobAttack(zombie[0]), FEEBLE_BLOW)) blow[0] = h.getTick();
                h.assertTrue(blow[0] >= 0, "The blow did not land: the scene proves nothing");
                return;
            }
            c.setHealth(WOUNDED);
            if (h.getTick() - blow[0] == GIVE_WAY) h.assertTrue(!c.isSelfRescuing(), "He cuts steps under its blow with room to back off " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
        h.succeedWhen(() -> {
            h.assertTrue(blow[0] >= 0 && h.getTick() - blow[0] > GIVE_WAY, "Not struck yet, rescuing " + c.isSelfRescuing());
            h.assertTrue(c.distanceTo(zombie[0]) >= BACKED_OFF, "He did not back off, " + c.distanceTo(zombie[0]) + " from it");
        });
    }

    /** The man is brought down to {@code health} (when above 0) as the zombie comes: what he mends before it is not the scene's. */
    private static void struckBack(GameTestHelper h, CompanionEntity c, float health) {
        var zombies = new java.util.ArrayList<Zombie>();
        long[] firstBlow = {-1};
        boolean[] rescuedAtBlow = {false}, rescuing = {false};
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "He died in the pit: health " + c.getHealth() + " " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            boolean was = rescuing[0];
            rescuing[0] = c.isSelfRescuing();
            if (zombies.isEmpty() && rescuing[0]) { zombies.addAll(foes(h, c, 1, WEAK_BLOW)); if (health > 0) c.setHealth(health); }
            if (zombies.isEmpty()) return;
            // The first blow is the zombie's: a loaf he eats between two blows may keep his health up, so the health says nothing.
            if (firstBlow[0] < 0 && c.getLastHurtByMob() instanceof Zombie) { firstBlow[0] = h.getTick(); rescuedAtBlow[0] = was; }
            if (firstBlow[0] >= 0 && h.getTick() - firstBlow[0] <= GIVE_WAY) h.assertTrue(c.isSelfRescuing(), "He stopped cutting steps at its blow: " + c.getLastTaskResult());
            if (firstBlow[0] >= 0) h.assertTrue(CompanionDangerTests.hurt(zombies) || h.getTick() - firstBlow[0] <= ANSWER_WITHIN,
                    "He took blows for " + (h.getTick() - firstBlow[0]) + " ticks without a stroke back, cutting steps: " + c.isSelfRescuing() + " " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
        h.succeedWhen(() -> {
            h.assertTrue(!zombies.isEmpty(), "He never began cutting steps: " + c.getLastTaskResult() + " at " + c.blockPosition().toShortString());
            h.assertTrue(firstBlow[0] >= 0, "No zombie struck him: the scene proves nothing | he " + c.position() + " health " + c.getHealth() + " rescuing " + c.isSelfRescuing() + " | zombie " + zombies.get(0).position() + " alive " + zombies.get(0).isAlive());
            h.assertTrue(rescuedAtBlow[0], "He was not cutting steps when the blow came: the scene proves nothing");
            h.assertTrue(CompanionDangerTests.hurt(zombies), "He did not strike back");
        });
    }

    /**
     * The control: a crowd twice his gear (twelve zombies, 72 in all; a stone sword's 16 is outweighed twice by any six of them, and from a step up the wall he does not see them all) strikes him in the same pit at full health, and he does not turn on it while he cuts steps: no blow
     * corners him against a crowd like that, and the steps go on. (Their blows are feeble, so that the five seconds watched are not his death.)
     */
    @GameTest(template = "marathon_cave", batch = "danger_stairs", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void aCrowdTwiceHisGearThatStrikesHimWhileHeCutsStepsIsNotFought(GameTestHelper h) {
        CompanionEntity c = pit(h);
        // Nothing to build a column from: he gives a column up when a zombie stands in the cell of its next block, and that is not the blow's doing.
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).getItem() instanceof net.minecraft.world.item.BlockItem) c.setItem(slot, ItemStack.EMPTY);
        var zombies = new java.util.ArrayList<Zombie>();
        long[] firstBlow = {-1};
        boolean[] over = {false};
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "He died in the pit: health " + c.getHealth());
            // The steps may end of themselves (he is up, or gives them up): what follows is the back-off's, and in a pit's dead end it fights any crowd.
            if (over[0] |= firstBlow[0] >= 0 && h.getTick() - firstBlow[0] > GIVE_WAY && !c.isSelfRescuing()) return;
            if (zombies.isEmpty() && c.isSelfRescuing()) zombies.addAll(foes(h, c, CROWD, FEEBLE_BLOW));
            if (zombies.isEmpty()) return;
            if (firstBlow[0] < 0 && c.getLastHurtByMob() instanceof Zombie) firstBlow[0] = h.getTick();
            // The steps do not give way to the blow (they would within two ticks): a man who stood still and struck nobody would pass the rest.
            if (firstBlow[0] >= 0 && h.getTick() - firstBlow[0] <= GIVE_WAY) h.assertTrue(c.isSelfRescuing(), "He stopped cutting steps at the crowd's blow: " + c.getLastTaskResult() + " " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(!CompanionDangerTests.hurt(zombies), "He struck a zombie of the crowd: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
        h.succeedWhen(() -> {
            h.assertTrue(over[0] || firstBlow[0] >= 0 && h.getTick() - firstBlow[0] >= WATCH, "Not struck for " + WATCH + " ticks yet");
            h.assertTrue(CompanionDanger.scales(c)[1] >= 2 * CompanionDanger.scales(c)[0], "The crowd is not twice his gear: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
    }

    /**
     * The cost: a blow of one he never sees as a foe (a wolf, which is no hostile; the same of a player's slip, a golem, a ghast) is no reason to search for foes every other tick
     * for the hundred ticks the game keeps who struck him. Five blows of a wolf in a hundred ticks, a fifth of them within reach: the searches are the ordinary ones and one for each blow, not fifty.
     */
    @GameTest(template = "marathon_cave", batch = "danger_stairs", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void aBlowOfSomeoneHeNeverSeesAsAFoeCostsOneLookAndNotOneForEveryTick(GameTestHelper h) {
        CompanionEntity c = pit(h);
        net.minecraft.world.entity.animal.Wolf[] wolf = {null};
        long[] began = {-1};
        int[] looksThen = {0}, blows = {0};
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "He died in the pit: health " + c.getHealth());
            if (wolf[0] == null) {
                if (!c.isSelfRescuing()) return;
                wolf[0] = h.spawn(EntityType.WOLF, CENTER, GROUND - PIT_DEPTH + 1, CENTER);
                wolf[0].setNoAi(true);
                // He may turn on it or shut it in a step: dead, it would be forgotten and cost nothing.
                wolf[0].setInvulnerable(true);
                began[0] = h.getTick();
                looksThen[0] = CompanionDanger.looks(c);
            }
            long since = h.getTick() - began[0];
            if (since < WATCH && since % 20 == 0) {
                wolf[0].moveTo(c.getX(), c.getY(), c.getZ());
                if (c.hurt(c.damageSources().mobAttack(wolf[0]), FEEBLE_BLOW) && c.getLastHurtByMob() == wolf[0]) blows[0]++;
            }
            if (since < WATCH) return;
            h.assertTrue(blows[0] == BLOWS, "Only " + blows[0] + " of the wolf's " + BLOWS + " blows landed: the scene proves nothing");
            int looks = CompanionDanger.looks(c) - looksThen[0];
            h.assertTrue(looks <= MOST_LOOKS, looks + " searches for foes in " + WATCH + " ticks of a wolf's blows, at most " + MOST_LOOKS + " are the ordinary pace and one a blow");
            h.succeed();
        });
    }

    /**
     * On a mine trip, sound, on his own stairs, six zombies (36 against his 16: a stone sword) on the steps above him: the weighing is silent, there is no retreat and he strikes, as with the
     * setting off; the trip over, he weighs them again and holds off. An alarm sent him up into them (run q457 mobs-10, seed 20261031, dead on the last step).
     */
    @GameTest(template = "marathon_cave", batch = "mine_fight", timeoutTicks = TIMEOUT)
    public static void onATripACrowdOnHisStairsAboveHimIsFoughtByTheTripsOwnRules(GameTestHelper h) { crowdOnHisStairs(h, NEAR_FOOT, true); }

    /** The same crowd on the steps below him. */
    @GameTest(template = "marathon_cave", batch = "mine_fight", timeoutTicks = TIMEOUT)
    public static void onATripACrowdOnHisStairsBelowHimIsFoughtByTheTripsOwnRules(GameTestHelper h) { crowdOnHisStairs(h, HIGH_UP, false); }

    /** «Защищай меня» and «атакуй» said in chat on a trip: the request ends the trip, and he obeys as with the setting off (review of 24.12). */
    @GameTest(template = "marathon_cave", batch = "mine_fight", timeoutTicks = TIMEOUT)
    public static void aGuardOrderOnATripIsObeyed(GameTestHelper h) { orderOnATrip(h, "companion guard"); }

    @GameTest(template = "marathon_cave", batch = "mine_fight", timeoutTicks = TIMEOUT)
    public static void anAttackOrderOnATripIsObeyed(GameTestHelper h) { orderOnATrip(h, "companion work hunt_mobs 1 resources"); }

    private static void orderOnATrip(GameTestHelper h, String command) {
        var r = CompanionDiamondGoalTests.rig(h, false, CompanionDiamondGoalTests.supplies(32, 4));
        CompanionEntity c = r.c();
        List<BlockPos> stairs = carveMine(h, c, 0);
        CompanionDanger.configure(c, true);
        CompanionDiamondGoalTests.start(h, r, 1);
        var link = new dev.aicompanion.client.CompanionParkLink();
        link.bind(h.getLevel().getServer(), r.p().getUUID());
        List<Zombie> zombies = new java.util.ArrayList<>();
        long[] at = {-1};
        String[] said = {null};
        h.onEachTick(() -> {
            String stage = c.expeditionStage();
            if (at[0] < 0) {
                h.assertTrue(h.getTick() < TIMEOUT / 2, "SETUP: the descent never began");
                if (stage.isEmpty() || stage.equals("LOCATE")) return;
                at[0] = h.getTick();
                c.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, TIMEOUT, 4));
                int i = stairs.size() - 1 - NEAR_FOOT;
                CompanionMineFightTests.place(c, stairs.get(i));
                for (int k = 3; k < 9; k++) {
                    Zombie zombie = CompanionMineFightTests.zombie(h, stairs.get(i - k));
                    zombie.setTarget(c);
                    zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
                    zombies.add(zombie);
                }
                return;
            }
            long since = h.getTick() - at[0];
            if (since == GIVE_WAY) {
                h.assertTrue(!stage.isEmpty(), "SETUP: the trip is over before the order");
                link.submit(dev.aicompanion.client.CompanionLocalCommands.actions(command), "gametest-order-on-a-trip", () -> false).whenComplete((text, error) -> said[0] = text + (error == null ? "" : " ERROR " + error));
            }
            if (since < GIVE_WAY + WATCH) return;
            h.assertTrue(said[0] == null || !said[0].contains("План остановлен"), "The order was refused: " + said[0]);
            h.assertTrue(c.isProtecting() && !CompanionDanger.dangerous(c) && CompanionDangerTests.hurt(zombies), "He does not fight: guarding=" + c.isProtecting() + ", holds off=" + CompanionDanger.dangerous(c)
                    + ", said " + said[0] + ", " + CompanionMineArena.report(c));
            link.close();
            h.succeed();
        });
    }

    /** He {@code fromFoot} steps above the foot of his stairs, the crowd from the second step {@code above} or below him on. No blow takes health off him, so the crowd alone is in question and not a wound. */
    private static void crowdOnHisStairs(GameTestHelper h, int fromFoot, boolean above) {
        mountain(h, false);
        CompanionEntity c = CompanionMineFightTests.armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        int at = stairs.size() - 1 - fromFoot;
        // No blocks for a column (CompanionHighGround), which once begun is finished and holds the turn.
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).getItem() instanceof net.minecraft.world.item.BlockItem) c.setItem(slot, ItemStack.EMPTY);
        CompanionDanger.configure(c, true);
        var zombies = new java.util.ArrayList<Zombie>();
        long[] woke = {-1}, over = {-1};
        start(h, c, 1);
        h.onEachTick(() -> {
            String stage = c.expeditionStage(), trace = " | stage " + stage + ", he at " + c.blockPosition().toShortString() + ", health " + c.getHealth() + " | " + CompanionMineArena.report(c);
            if (woke[0] < 0) {
                h.assertTrue(h.getTick() < TIMEOUT / 2, "SETUP: the descent never began" + trace);
                if (stage.isEmpty() || stage.equals("LOCATE")) return;
                woke[0] = h.getTick();
                c.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, TIMEOUT, 4));
                CompanionMineFightTests.place(c, stairs.get(at));
                for (int k = 2; k < OVERWHELMING + 2; k++) {
                    Zombie zombie = CompanionMineFightTests.zombie(h, stairs.get(above ? at - k : at + k));
                    zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW);
                    zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(SLOW_ZOMBIE);
                    // The crowd stays whole.
                    zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(UNKILLABLE);
                    zombie.setHealth((float) UNKILLABLE);
                    zombies.add(zombie);
                }
            }
            for (Zombie zombie : zombies) zombie.setTarget(c);
            if (over[0] >= 0) {
                // On the turns of the stairs he sees one or two of them at a moment.
                if (CompanionDanger.dangerous(c)) h.succeed();
                else h.assertTrue(h.getTick() - over[0] <= WATCH, "The trip over, the crowd is no danger: " + java.util.Arrays.toString(CompanionDanger.scales(c)) + trace);
                return;
            }
            long since = h.getTick() - woke[0];
            h.assertTrue(c.isAlive() && !stage.isEmpty(), "The trip ended " + since + " ticks after the crowd came" + trace);
            h.assertTrue(!"RETREAT".equals(stage) && !CompanionDanger.dangerous(c), "The crowd was weighed on a trip, " + since + " ticks after it came" + trace);
            if (since < WATCH) return;
            h.assertTrue(CompanionDangerTests.hurt(zombies), "No zombie struck in " + WATCH + " ticks" + trace);
            dev.aicompanion.entity.CompanionEvents.executeAction(h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()), "stop", "", 1);
            over[0] = h.getTick();
        });
    }

    /** {@code n} zombies set on him, on the pit's floor (he may be up the steps by now), blows of {@code blow} health, a few hits of life (the fight is his to win, only his choice is in question), not burning in the day. */
    private static List<Zombie> foes(GameTestHelper h, CompanionEntity c, int n, float blow) {
        var zombies = new java.util.ArrayList<Zombie>();
        for (int i = 0; i < n; i++) {
            var zombie = h.spawn(EntityType.ZOMBIE, CENTER + i % 3 - 1, GROUND - PIT_DEPTH + 1, CENTER + i / 3 % 3 - 1);
            zombie.setPersistenceRequired();
            zombie.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
            zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(blow);
            zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(ZOMBIE_HEALTH);
            zombie.setHealth(ZOMBIE_HEALTH);
            zombie.setTarget(c);
            zombies.add(zombie);
        }
        return zombies;
    }

    private static CompanionEntity pit(GameTestHelper h) { return pit(h, NARROW); }

    /** A pit three wide (or {@code half} cells to each side of its middle) and nine deep in the stone of the mountain, he on its floor with a stone sword and danger sense on, following a player on the turf ten blocks off its edge: no way leads out, so he cuts steps up the wall. */
    private static CompanionEntity pit(GameTestHelper h, int half) {
        mountain(h, false);
        for (int x = CENTER - half; x <= CENTER + half; x++) for (int z = CENTER - half; z <= CENTER + half; z++) for (int y = GROUND - PIT_DEPTH + 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        CompanionEntity c = rig(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.setFollowing(true);
        CompanionDanger.configure(c, true);
        BlockPos floor = h.absolutePos(new BlockPos(CENTER, GROUND - PIT_DEPTH + 1, CENTER)), owner = h.absolutePos(new BlockPos(CENTER + PLAYER_EAST, GROUND + 1, CENTER));
        c.teleportTo(floor.getX() + .5, floor.getY(), floor.getZ() + .5);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(owner.getX() + .5, owner.getY(), owner.getZ() + .5);
        return c;
    }
}
