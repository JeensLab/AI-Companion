package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionShaftPlan;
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
 * Fight or not (ticket 44, CompanionDanger): a foe on him strikes while he cuts steps up out of a pit, which is what he does after a trip's alarm has ended the trip
 * (run y44on, seed 20261031, void-4: fifteen blows of three in 290 ticks, twelve loaves eaten, no stroke back). The back-off, where a blow corners him, never runs there:
 * the goal that cuts the steps outranks it and the melee goal, and nobody asked whether he was struck.
 * And the stairs of his own mine as the way up from a crowd: with the crowd on them above him they are none.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDangerStairsTests {
    private static final int PIT_DEPTH = 9, PLAYER_EAST = 11, ANSWER_WITHIN = 3 * 20, WATCH = 5 * 20, CROWD = 12, MOST_LOOKS = 15, BLOWS = 5, GIVE_WAY = 10,
            OVERWHELMING = 6, NEAR_FOOT = 2, HIGH_UP = 8, RETREAT_TICKS = 60, CLIMB_TICKS = 240, UP = 3, ON_THE_END = 4, TUNNEL = 4, ANSWER_AT_ONCE = 10;
    private static final float WOUNDED = 4, WEAK_BLOW = 1, FEEBLE_BLOW = .2F, ZOMBIE_HEALTH = 8, CROWD_WOUND = 8;
    private static final double SLOW_ZOMBIE = .2;

    private CompanionDangerStairsTests() { }

    /**
     * Wounded (4 of 20: a reserve of 4.3 against a zombie's 6, and no loaf to mend it) in a pit three wide and nine deep, a player waiting on the turf ten blocks off:
     * he cuts steps up the wall. A zombie then comes to him there and strikes with its hand; he is in danger, so the steps give way to the back-off, where a blow corners him:
     * he strikes back within three seconds of the first blow instead of cutting steps under it.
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
     * On a mine trip, sound, on his own stairs near their foot, when six zombies (36 against his 16: a stone sword) come down the steps at him: up is through their midst and no way at all, so he
     * does not go; the trip goes on and he strikes, as on any trip. The alarm sent him up into them (run q457 mobs-10, seed 20261031, dead on the last step).
     */
    @GameTest(template = "marathon_cave", batch = "mine_core", timeoutTicks = TIMEOUT)
    public static void anOverwhelmingCrowdOnHisStairsAboveHimIsFoughtAsOnAnyTrip(GameTestHelper h) { crowdOnHisStairs(h, NEAR_FOOT, OVERWHELMING, 0, false); }

    /** The same crowd on the steps below him: his stairs are free, and he goes up them. */
    @GameTest(template = "marathon_cave", batch = "mine_core", timeoutTicks = TIMEOUT)
    public static void anOverwhelmingCrowdOnHisStairsBelowHimSendsHimUp(GameTestHelper h) { crowdOnHisStairs(h, HIGH_UP, 0, OVERWHELMING, true); }

    /** Five of them below and one above him: one alone is no crowd in his way, it is struck down on it. (The five do not walk: on him before the one is down, they hold him in a fight, as any foe that has caught up does.) */
    @GameTest(template = "marathon_cave", batch = "mine_core", timeoutTicks = TIMEOUT)
    public static void oneZombieAboveHimOnHisStairsDoesNotBarTheWayUpFromACrowdBelow(GameTestHelper h) { crowdOnHisStairs(h, HIGH_UP, 1, OVERWHELMING - 1, true); }

    /**
     * The crowd above him once more, he on a step he has cut and not yet written down: a step is written down when he has arrived on it, which a fight puts off, and that is where he stood in
     * run q457 mobs-10. Most of them stand on the last step of the record: the next one over him, not his own.
     */
    @GameTest(template = "marathon_cave", batch = "mine_core", timeoutTicks = TIMEOUT)
    public static void anOverwhelmingCrowdOverAStepNotYetWrittenDownIsFoughtAsOnAnyTrip(GameTestHelper h) { crowdBeforeAManPastTheEnd(h, 0); }

    /** The same at the dead end of his tunnel, a cell farther than the record. */
    @GameTest(template = "marathon_cave", batch = "mine_core", timeoutTicks = TIMEOUT)
    public static void anOverwhelmingCrowdInHisTunnelBeforeACellNotYetWrittenDownIsFoughtAsOnAnyTrip(GameTestHelper h) { crowdBeforeAManPastTheEnd(h, TUNNEL); }

    /** Beside his way, in the second lane of his tunnel, the same crowd in the cells of it behind him: the way before him is free, and he gets to his stairs. (They do not walk: whether they catch him is not the question.) */
    @GameTest(template = "marathon_cave", batch = "mine_core", timeoutTicks = TIMEOUT)
    public static void anOverwhelmingCrowdBehindAManInTheOtherLaneOfHisTunnelSendsHimUp(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = CompanionMineFightTests.armed(h);
        List<BlockPos> stairs = carveMine(h, c, TUNNEL);
        BlockPos on = stairs.getLast().west(TUNNEL / 2), his = on.north();
        // The second lane from him on to the tunnel's end, so that he sees them.
        for (int k = 0; k <= TUNNEL / 2; k++) for (BlockPos cell : List.of(his.west(k), his.west(k).above())) h.getLevel().setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
        var crowd = new java.util.ArrayList<BlockPos>();
        for (int k = 0; k < OVERWHELMING; k++) crowd.add(on.west(k < ON_THE_END ? 1 : 2));
        crowdOnHisWay(h, c, stairs, his, crowd, true, true);
    }

    private static void crowdBeforeAManPastTheEnd(GameTestHelper h, int tunnel) {
        mountain(h, false);
        CompanionEntity c = CompanionMineFightTests.armed(h);
        List<BlockPos> stairs = carveMine(h, c, tunnel), way = pastTheEnd(h, c, stairs, tunnel);
        var crowd = new java.util.ArrayList<BlockPos>();
        for (int k = 0; k < OVERWHELMING; k++) crowd.add(way.get(k < ON_THE_END ? 1 : 2));
        crowdOnHisWay(h, c, stairs, way.getFirst(), crowd, false, false);
    }

    /** A step or a cell of a tunnel cut past the end of his recorded way, rock behind it; returns it, the end of the record and the cell before that. */
    private static List<BlockPos> pastTheEnd(GameTestHelper h, CompanionEntity c, List<BlockPos> stairs, int tunnel) {
        int last = stairs.size() - 1;
        if (tunnel > 0) {
            BlockPos end = stairs.get(last).west(tunnel);
            for (BlockPos cell : List.of(end.west(), end.west().above())) h.getLevel().setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
            return List.of(end.west(), end, end.east());
        }
        c.mineSite().truncate(last - 2);
        for (BlockPos cell : CompanionShaftPlan.column(stairs.get(last))) h.getLevel().setBlockAndUpdate(cell, Blocks.STONE.defaultBlockState());
        return List.of(stairs.get(last - 1), stairs.get(last - 2), stairs.get(last - 3));
    }

    /**
     * Wounded on such a step, the danger sense off, two zombies on the step over him within his reach: the way up is through them, so on the retreat too a blow of theirs is struck back at once. For the
     * twenty ticks the retreat is given to bring him nearer his way he held his blade instead (run q457 mobs-10: six health lost in thirteen ticks). There the crowd held him down on the step; here
     * he cannot jump, and the blow is dealt by the test, so that it falls within those ticks.
     */
    @GameTest(template = "marathon_cave", batch = "mine_core", timeoutTicks = TIMEOUT)
    public static void aWoundedManOnAStepNotYetWrittenDownStrikesBackAtTheZombiesOverHim(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = CompanionMineFightTests.armed(h);
        List<BlockPos> way = pastTheEnd(h, c, carveMine(h, c, 0), 0);
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BREAD) || c.getItem(slot).getItem() instanceof net.minecraft.world.item.BlockItem) c.setItem(slot, ItemStack.EMPTY);
        c.getAttribute(Attributes.JUMP_STRENGTH).setBaseValue(0);
        c.setHealth(CROWD_WOUND);
        CompanionMineFightTests.place(c, way.getFirst());
        var zombies = new java.util.ArrayList<Zombie>();
        for (int k = 0; k < 2; k++) zombies.add(CompanionDangerCaveTests.weakZombie(h, way.get(1)));
        zombies.forEach(CompanionDangerCaveTests::stand);
        start(h, c, 1);
        long[] retreat = {-1}, blow = {-1};
        h.onEachTick(() -> {
            String trace = CompanionDangerCaveTests.where(h, c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (retreat[0] < 0 && "RETREAT".equals(c.expeditionStage())) retreat[0] = h.getTick();
            h.assertTrue(retreat[0] >= 0 || h.getTick() < RETREAT_TICKS, "SETUP: no retreat" + trace);
            // The blow that sent him up does not count: this one is after it.
            if (retreat[0] < 0 || h.getTick() < retreat[0] + 2) return;
            if (blow[0] < 0 && c.hurt(c.damageSources().mobAttack(zombies.getFirst()), WEAK_BLOW)) {
                blow[0] = h.getTick();
                h.assertTrue(!CompanionDangerTests.hurt(zombies) && c.blockPosition().equals(way.getFirst()), "SETUP: he struck before the blow, or is off his step" + trace);
            }
            if (CompanionDangerTests.hurt(zombies)) { h.succeed(); return; }
            h.assertTrue(blow[0] < 0 || h.getTick() - blow[0] <= ANSWER_AT_ONCE, "A blow on the retreat was not struck back in " + ANSWER_AT_ONCE + " ticks" + trace);
        });
    }

    /**
     * He {@code fromFoot} steps above the foot of his stairs, {@code above} zombies on the steps from the second above him up and {@code below} from the second below him down, all of them set on
     * him. No blow takes health off him, so the crowd alone is in question and not a wound. {@code up}: he goes up his stairs from them; otherwise there is no retreat and he strikes.
     */
    private static void crowdOnHisStairs(GameTestHelper h, int fromFoot, int above, int below, boolean up) {
        mountain(h, false);
        CompanionEntity c = CompanionMineFightTests.armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        int at = stairs.size() - 1 - fromFoot;
        var crowd = new java.util.ArrayList<BlockPos>();
        for (int k = 2; k < above + 2; k++) crowd.add(stairs.get(at - k));
        for (int k = 2; k < below + 2; k++) crowd.add(stairs.get(at + k));
        crowdOnHisWay(h, c, stairs, stairs.get(at), crowd, above == 1, up);
    }

    /** He at {@code his} cell, a zombie at each cell of the {@code crowd}; {@code still}: they do not walk, but for one alone above him. */
    private static void crowdOnHisWay(GameTestHelper h, CompanionEntity c, List<BlockPos> stairs, BlockPos his, List<BlockPos> crowd, boolean still, boolean up) {
        boolean one = crowd.stream().filter(cell -> cell.getY() > his.getY()).count() == 1;
        // Beside his stairs he has to get to them, on them up them.
        int rise = stairs.contains(his) ? UP : 0;
        // No blocks for a column (CompanionHighGround), which once begun is finished and holds the turn.
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).getItem() instanceof net.minecraft.world.item.BlockItem) c.setItem(slot, ItemStack.EMPTY);
        CompanionDanger.configure(c, true);
        var zombies = new java.util.ArrayList<Zombie>();
        long[] woke = {-1};
        boolean[] retreated = {false};
        start(h, c, 1);
        h.onEachTick(() -> {
            String stage = c.expeditionStage();
            if (woke[0] < 0) {
                h.assertTrue(h.getTick() < TIMEOUT / 2, "SETUP: the descent never began" + CompanionDangerCaveTests.where(h, c));
                // The locating of the mine has no alarm: they come once the trip is under way.
                if (stage.isEmpty() || stage.equals("LOCATE")) return;
                woke[0] = h.getTick();
                CompanionDangerCaveTests.proof(c);
                CompanionMineFightTests.place(c, his);
                for (BlockPos cell : crowd) zombies.add(CompanionDangerCaveTests.weakZombie(h, cell));
                for (Zombie zombie : zombies) {
                    zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(SLOW_ZOMBIE);
                    // A crowd stays whole; the one alone in his way he can strike down.
                    if (one && zombie.getY() > his.getY()) continue;
                    CompanionDangerCaveTests.unkillable(zombie);
                    if (still) CompanionDangerCaveTests.stand(zombie);
                }
                CompanionDanger.dangerous(c);
                double[] scales = CompanionDanger.scales(c);
                h.assertTrue(scales[1] >= 2 * scales[0], "SETUP: he does not see a crowd twice his gear" + CompanionDangerCaveTests.where(h, c));
            }
            for (Zombie zombie : zombies) zombie.setTarget(c);
            long since = h.getTick() - woke[0];
            h.assertTrue(c.isAlive(), "Died" + CompanionDangerCaveTests.where(h, c));
            h.assertTrue(!stage.isEmpty(), "The trip ended in the midst of the crowd" + CompanionDangerCaveTests.where(h, c));
            retreated[0] |= "RETREAT".equals(stage);
            if (!up) {
                h.assertTrue(!retreated[0], "Sent up his stairs through the crowd on them, " + since + " ticks after it came" + CompanionDangerCaveTests.where(h, c));
                if (since < WATCH) return;
                h.assertTrue(CompanionDangerTests.hurt(zombies), "No zombie struck in " + WATCH + " ticks" + CompanionDangerCaveTests.where(h, c));
                h.succeed();
                return;
            }
            h.assertTrue(retreated[0] || since <= RETREAT_TICKS, "No retreat in " + RETREAT_TICKS + " ticks" + CompanionDangerCaveTests.where(h, c));
            // On a step of his, not thrown up by a blow.
            if (retreated[0] && c.getY() >= his.getY() + rise && stairs.contains(c.blockPosition())) { h.succeed(); return; }
            h.assertTrue(since <= CLIMB_TICKS, "He is not up his stairs in " + CLIMB_TICKS + " ticks" + CompanionDangerCaveTests.where(h, c));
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

    /** A pit three wide and nine deep in the stone of the mountain, he on its floor with a stone sword and danger sense on, following a player on the turf ten blocks off its edge: no way leads out, so he cuts steps up the wall. */
    private static CompanionEntity pit(GameTestHelper h) {
        mountain(h, false);
        for (int x = CENTER - 1; x <= CENTER + 1; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND - PIT_DEPTH + 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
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
