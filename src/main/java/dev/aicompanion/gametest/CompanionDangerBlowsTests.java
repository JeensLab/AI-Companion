package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionDanger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Fight or not (ticket 44, CompanionDanger): a back-off that does not get him clear of the foes is no way out. Zombies keep pace with him and strike
 * from a block away, and a walk that still makes headway is no stall (run e44on, seed 20261031: he ran seventeen blocks under blows and died without a stroke).
 * Shots from afar are no better (CompanionDangerShotTests).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDangerBlowsTests {
    /** After the first blow on him he has this long to strike back, and this long between two strokes while a zombie is within reach of him: the corner stands for as long as it is. */
    private static final int STRIKE_WITHIN = 2 * 20, WEAK_BLOW = 1;
    /** A blow from this tick on lands a second and more into the back-off, which begins with the scene: the back-off has had its chance (CompanionDanger.BLOW_GRACE). */
    private static final int PROOF_FROM = 25;
    private static final double FAST_ZOMBIE = .7;
    private static final float HIGH_HEALTH = 2000, UNKILLABLE = 1_000_000;
    private static final int RENEW_CAP = 15 * 20;
    private static final double ON_HIM = 2.5;
    private static final float WOUNDED = 8;
    /** The tick a blow is made to land in the first moments of the back-off, and how long the man is watched for a corner from it (CompanionDanger.BLOW_GRACE is twenty ticks from the back-off's start). */
    private static final int BLOW_AT = 6, FIRST_MOMENTS = 18;
    /** The player's crowd stands this far from him; he has looked by this tick, and the player is no longer spared as one who has just come in (sixty ticks); and this long after the strike he is at them. */
    private static final double PLAYERS_CROWD_AT = 8;
    private static final int LOOKED = 65, JOINED = 100;

    /**
     * Three zombies (18 against a stone sword's 16) in the open, with the player far off: a blow that lands on him once he backs off shows the back-off
     * does not take him clear of them, and he strikes back within two seconds of it. The first one lands as the back-off begins and says nothing, and the zombies
     * are not sure to land the next one soon: until they do he is right to go on backing off.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 400)
    public static void aBlowOnHimWhileBackingOffFromZombiesThatKeepPaceMakesHimStrikeBack(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.CHASING);
        // Faster than he runs: they keep pace, which is the scene (the stock zombie is slower, and he gets clear of it).
        zombies.forEach(zombie -> zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(FAST_ZOMBIE));
        long[] proof = {-1};
        float[] health = {c.getHealth()};
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "He died without a stroke: health " + c.getHealth());
            if (proof[0] < 0 && c.getHealth() < health[0] && h.getTick() >= PROOF_FROM) proof[0] = h.getTick();
            health[0] = c.getHealth();
            if (proof[0] >= 0) h.assertTrue(CompanionDangerTests.hurt(zombies) || h.getTick() - proof[0] <= STRIKE_WITHIN,
                    "He ran without a stroke for " + (h.getTick() - proof[0]) + " ticks after a blow that shows the back-off fails: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
        h.succeedWhen(() -> {
            h.assertTrue(c.getHealth() < c.getMaxHealth(), "No zombie struck him: the scene proves nothing");
            h.assertTrue(CompanionDangerTests.hurt(zombies), "He did not strike back");
        });
    }

    /**
     * The same, and he goes on until they are dead, not back to the back-off when the corner's five seconds are out.
     * The blows are one health, so that the fight is his to win and only his choice is in question.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 600)
    public static void aBlowOnHimWhileBackingOffFromZombiesThatKeepPaceMakesHimFightThemToTheEnd(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.CHASING);
        zombies.forEach(zombie -> { zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW); zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(FAST_ZOMBIE); });
        long[] firstBlow = {-1}, lastStroke = {-1};
        float[] zombiesHealth = {Float.MAX_VALUE};
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "He died: health " + c.getHealth());
            // With the player far off nothing sets the crowd on his goals as a target (the guard's range is about the owner): given, as the bow test does.
            if (c.getTarget() == null || !c.getTarget().isAlive()) zombies.stream().filter(Zombie::isAlive).findFirst().ifPresent(c::setTarget);
            float left = 0;
            boolean onHim = false;
            for (Zombie zombie : zombies) if (zombie.isAlive()) { left += zombie.getHealth(); onHim |= c.distanceToSqr(zombie) < ON_HIM * ON_HIM; }
            if (firstBlow[0] < 0 && c.getHealth() < c.getMaxHealth()) { firstBlow[0] = h.getTick(); lastStroke[0] = h.getTick(); }
            // With the crowd thinned to what he can take he is in no danger, and a pause in the fight is no business of this test.
            double[] scales = CompanionDanger.scales(c);
            if (left < zombiesHealth[0] || !onHim || scales[1] <= scales[0]) lastStroke[0] = h.getTick();
            zombiesHealth[0] = left;
            if (firstBlow[0] >= 0) h.assertTrue(h.getTick() - lastStroke[0] <= STRIKE_WITHIN,
                    "He ran without a stroke for " + (h.getTick() - lastStroke[0]) + " ticks, " + (h.getTick() - firstBlow[0]) + " after the first blow: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
        h.succeedWhen(() -> {
            h.assertTrue(firstBlow[0] >= 0, "No zombie struck him: the scene proves nothing");
            h.assertTrue(zombies.stream().noneMatch(Zombie::isAlive), "The zombies are not all dead");
        });
    }

    /** The path with no blow: a pit too deep to climb out of, zombies in it that stand and never strike. A back-off that goes nowhere with a foe on him is a corner by itself (the stall), and he fights. */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 300)
    public static void aBackOffThatGoesNowhereIsACornerEvenWhenNoZombieStrikes(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        for (int x = 3; x <= 29; x++) for (int z = 3; z <= 29; z++) if (x < 15 || x > 17 || z < 15 || z > 17) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        rig.player().teleportTo(c.getX() - 5, c.getY() + 3, c.getZ());
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.GOALLESS);
        h.succeedWhen(() -> {
            h.assertTrue(c.getHealth() >= c.getMaxHealth(), "A zombie struck him: the scene proves nothing about the stall");
            h.assertTrue(CompanionDangerTests.hurt(zombies), "He did not strike back from the pit");
            h.assertTrue(!CompanionDanger.dangerous(c), "He holds off in the pit");
        });
    }

    /**
     * The pit again, wounded (8 of 20: a reserve of 8.5, so that three zombies of 18 were «twice it» and no corner at all by that wound) and the zombies strike with their own hand, the player on the rim within reach:
     * he has nowhere to step back to and is struck, and he fights back instead of dying in the pit without a stroke. A crowd twice his gear is another thing, not wounds.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 300)
    public static void aWoundedManInAPitWithZombiesThatStrikeStrikesBack(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.setHealth(WOUNDED);
        for (int x = 3; x <= 29; x++) for (int z = 3; z <= 29; z++) if (x < 15 || x > 17 || z < 15 || z > 17) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        rig.player().teleportTo(c.getX() - 5, c.getY() + 3, c.getZ());
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.CHASING);
        h.onEachTick(() -> h.assertTrue(c.isAlive() || CompanionDangerTests.hurt(zombies), "He died in the pit without a stroke: " + java.util.Arrays.toString(CompanionDanger.scales(c))));
        h.succeedWhen(() -> {
            h.assertTrue(c.getHealth() < WOUNDED, "No zombie struck him: the scene proves nothing");
            h.assertTrue(c.getY() < 3, "He is out of the pit: the scene proves nothing");
            h.assertTrue(CompanionDangerTests.hurt(zombies), "He did not strike back from the pit");
        });
    }

    /** The control: zombies on him that do not strike, and room to run: he steps back and does not fight, a foe at his side is no corner by itself. */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 200)
    public static void zombiesOnHimThatDoNotStrikeAreNoCornerAndHeStepsBack(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.GOALLESS);
        var centre = zombies.get(1).position();
        h.runAfterDelay(60, () -> {
            h.assertTrue(CompanionDanger.dangerous(c), "He stopped holding off: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(Math.hypot(c.getX() - centre.x, c.getZ() - centre.z) > 3.5, "He did not step back");
            h.assertTrue(!CompanionDangerTests.hurt(zombies), "He struck the zombies");
            h.succeed();
        });
    }

    /** A blow from before the back-off began says nothing of it: the same zombies, one of them has struck him a moment ago, and the back-off, which is yet to prove itself, goes on. */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 200)
    public static void aBlowFromBeforeTheBackOffBeganIsNoCorner(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.GOALLESS);
        var centre = zombies.get(1).position();
        c.hurt(c.damageSources().mobAttack(zombies.get(0)), WEAK_BLOW);
        h.assertTrue(c.getHealth() < c.getMaxHealth(), "The blow did not land: the scene proves nothing");
        h.runAfterDelay(60, () -> {
            h.assertTrue(CompanionDanger.dangerous(c), "A blow from before the back-off made him fight: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(Math.hypot(c.getX() - centre.x, c.getZ() - centre.z) > 3.5, "He did not step back");
            h.assertTrue(!CompanionDangerTests.hurt(zombies), "He struck the zombies");
            h.succeed();
        });
    }

    /**
     * A crowd of twice his gear and more (six zombies, 36 against 16) is no fight to be cornered into by a blow: he goes on backing off and never strikes,
     * as with a warden, whose weight is a boss's and whom he never strikes at all. His health is high so that the blows of the crowd that keeps pace do not end the scene.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 400)
    public static void aBlowFromACrowdHeCannotTakeIsNoCornerAndHeKeepsBackingOff(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HIGH_HEALTH);
        c.setHealth(HIGH_HEALTH);
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = CompanionDangerTests.crowd(h, c, 6, 1, CompanionDangerTests.Mode.CHASING);
        zombies.forEach(zombie -> zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW));
        long[] firstBlow = {-1};
        h.onEachTick(() -> {
            if (firstBlow[0] < 0 && c.getHealth() < c.getMaxHealth()) firstBlow[0] = h.getTick();
            h.assertTrue(!CompanionDangerTests.hurt(zombies), "He struck the crowd that outweighs him twice: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
        h.succeedWhen(() -> {
            h.assertTrue(firstBlow[0] >= 0, "No zombie struck him: the scene proves nothing");
            h.assertTrue(h.getTick() - firstBlow[0] >= 100, "Too early to tell");
            h.assertTrue(CompanionDanger.dangerous(c), "He is cornered by a blow from a crowd he cannot take: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
    }

    /**
     * A corner is renewed while a foe is on him, but not for ever: three zombies he cannot kill (a million health) keep at his side, and after the cap
     * (fifteen seconds from the first blow) the corner lapses and he is sent off again.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 800)
    public static void aCornerRenewedByFoesOnHimLapsesAtTheCap(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HIGH_HEALTH);
        c.setHealth(HIGH_HEALTH);
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.CHASING);
        zombies.forEach(zombie -> {
            zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW);
            zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(UNKILLABLE);
            zombie.setHealth(UNKILLABLE);
        });
        long[] firstBlow = {-1};
        h.onEachTick(() -> { if (firstBlow[0] < 0 && c.getHealth() < c.getMaxHealth()) firstBlow[0] = h.getTick(); });
        h.succeedWhen(() -> {
            h.assertTrue(firstBlow[0] >= 0, "No zombie struck him: the scene proves nothing");
            h.assertTrue(h.getTick() - firstBlow[0] >= RENEW_CAP, "Too early to tell");
            h.assertTrue(CompanionDanger.dangerous(c), "He is cornered still, " + (h.getTick() - firstBlow[0]) + " ticks after the first blow: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
    }

    /**
     * The pit of {@link #aBackOffThatGoesNowhereIsACornerEvenWhenNoZombieStrikes} with a crowd twice his gear in it (two vindicators, 48 against 16) that stands and never strikes: a stall is no corner to fight such a crowd from (the class's rule: no fight to be
     * cornered into), but the pit is a dead end (no path to the player's spot, no step back and no way away, the search found none), and that is a corner whatever the crowd: he strikes.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 300)
    public static void aPitWithACrowdHeCannotTakeInItIsACornerAllTheSame(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        for (int x = 3; x <= 29; x++) for (int z = 3; z <= 29; z++) if (x < 15 || x > 17 || z < 15 || z > 17) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        rig.player().teleportTo(c.getX() - 5, c.getY() + 3, c.getZ());
        var vindicators = CompanionDangerTests.foes(h, c, EntityType.VINDICATOR, 2, 1, vindicator -> { vindicator.setNoAi(false); vindicator.goalSelector.removeAllGoals(goal -> true); vindicator.targetSelector.removeAllGoals(goal -> true); });
        h.succeedWhen(() -> {
            h.assertTrue(c.getHealth() >= c.getMaxHealth(), "A vindicator struck him: the scene proves nothing about the stall");
            h.assertTrue(c.getY() < 3, "He is out of the pit: the scene proves nothing");
            h.assertTrue(vindicators.stream().anyMatch(vindicator -> vindicator.getHealth() < vindicator.getMaxHealth()), "He did not strike back from a dead end: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
    }

    /**
     * A dead end: a slit in the rock five blocks long, closed at both ends and too deep to climb out of, he at one end and a crowd twice his gear and more in it (four zombies, 24 against his fists' 10) between him and
     * the open, the player on the rock above, near. There is no path to the spot behind the player, no step back and no way away: whatever the crowd, he is cornered and strikes back before the zombies kill him.
     * A crowd he cannot take is no fight to be cornered into by a blow, a stall or a shot, but a dead end is not a back-off that fails.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 300)
    public static void inADeadEndHeStrikesBackAtACrowdHeCannotTakeWithThePlayerNear(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        for (int x = 3; x <= 29; x++) for (int z = 3; z <= 29; z++) if (z != 16 || x < 16 || x > 20) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        rig.player().teleportTo(c.getX() - 5, c.getY() + 3, c.getZ());
        var zombies = new java.util.ArrayList<Zombie>();
        for (int i = 0; i < 4; i++) {
            var zombie = h.spawn(EntityType.ZOMBIE, 17 + i, 1, 16);
            zombie.setTarget(c);
            zombie.setPersistenceRequired();
            zombie.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, net.minecraft.world.effect.MobEffectInstance.INFINITE_DURATION));
            zombies.add(zombie);
        }
        h.onEachTick(() -> {
            // With the player near nothing sets the crowd on his goals as a target: given, as the bow test does.
            if (c.getTarget() == null || !c.getTarget().isAlive()) zombies.stream().filter(Zombie::isAlive).findFirst().ifPresent(c::setTarget);
            h.assertTrue(c.isAlive() || CompanionDangerTests.hurt(zombies), "He died in the dead end without a stroke: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
        h.succeedWhen(() -> {
            h.assertTrue(c.getHealth() < c.getMaxHealth(), "No zombie struck him: the scene proves nothing");
            h.assertTrue(c.getY() < 3, "He is out of the slit: the scene proves nothing");
            h.assertTrue(CompanionDangerTests.hurt(zombies), "He did not strike back from the dead end");
        });
    }

    /**
     * A wounded man in good gear (four health, the full set of iron and an iron sword, no shield to take the blows: a gear of 26 against three zombies' 18) has the zombies on him as the danger begins, in the open, the player near. A blow of theirs in the first moments
     * of the back-off (the zombies standing on him as it began strike once on their way out of reach; one of them is made to again, five ticks in, the second thing that can happen there) is no corner: he runs, and a man who stands among them to answer is killed in a second or two.
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 100)
    public static void aBlowInTheFirstMomentsOfTheBackOffOfAWoundedManInGoodGearIsNoCorner(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        CompanionDangerTests.iron(c);
        c.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        c.setHealth(WOUNDED / 2);
        var zombies = CompanionDangerTests.crowd(h, c, 3, 1, CompanionDangerTests.Mode.CHASING);
        boolean[] blow = {false};
        h.onEachTick(() -> {
            // The zombie's own blow of the tick it spawns by him has landed by now and invulnerability runs ten more ticks: a harder one goes through for the difference.
            if (h.getTick() == BLOW_AT) blow[0] = c.hurt(c.damageSources().mobAttack(zombies.stream().min(java.util.Comparator.comparingDouble(c::distanceToSqr)).orElseThrow()), 4);
            h.assertTrue(c.isAlive(), "He died: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            if (h.getTick() < FIRST_MOMENTS) h.assertTrue(!CompanionDangerTests.hurt(zombies), "He stood and struck back in the first moments of the back-off, " + h.getTick() + " ticks, health " + c.getHealth() + ": " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() >= FIRST_MOMENTS, "Too early to tell");
            h.assertTrue(blow[0], "The blow did not land: the scene proves nothing");
        });
    }

    /**
     * A creeper beside him gives the turn to the creeper guard (CompanionCreeperGuard), which outranks the back-off: nobody else answers a blow and nothing corners him.
     * The zombies on him are struck back all the same (mine run mobs, seed 20261031: nine blows in a row unanswered, dead).
     */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 60)
    public static void aBlowWhileTheCreeperGuardHoldsTheTurnIsAnswered(GameTestHelper h) { guardedBlow(h, true); }

    /** The control: with the setting off the same guard answers. */
    @GameTest(template = "empty", batch = "danger_blows", timeoutTicks = 60)
    public static void aBlowWhileTheCreeperGuardHoldsTheTurnIsAnsweredWithTheSettingOff(GameTestHelper h) { guardedBlow(h, false); }

    private static void guardedBlow(GameTestHelper h, boolean sense) {
        var rig = CompanionDangerTests.rig(h, sense);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.setHealth(WOUNDED);
        var creeper = h.spawn(EntityType.CREEPER, 13, 1, 16);
        creeper.goalSelector.removeAllGoals(goal -> true);
        creeper.targetSelector.removeAllGoals(goal -> true);
        creeper.setPersistenceRequired();
        var zombies = CompanionDangerTests.crowd(h, c, 2, 1, CompanionDangerTests.Mode.CHASING);
        zombies.forEach(zombie -> zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW));
        boolean[] guarded = {false};
        h.onEachTick(() -> {
            guarded[0] |= c.goalSelector.getAvailableGoals().stream().anyMatch(goal -> goal.isRunning() && goal.getGoal().getClass().getSimpleName().equals("GuardGoal"));
            h.assertTrue(c.isAlive(), "He died: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
        h.succeedWhen(() -> {
            h.assertTrue(guarded[0], "The creeper guard never held the turn: the scene proves nothing");
            h.assertTrue(c.getHealth() < WOUNDED, "No zombie struck him: the scene proves nothing");
            h.assertTrue(CompanionDangerTests.hurt(zombies), "He did not strike back: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
    }

    /**
     * Three zombies (18) against a stone sword and no armour (16): dangerous, but not hopeless (that begins at 32). Before a blow he holds off; once one of them has struck the
     * player he goes for them, and goes on when they have turned on him.
     */
    @GameTest(template = "empty", batch = "danger_player", timeoutTicks = 460)
    public static void aCrowdThatStrikesThePlayerIsFoughtThoughItOutweighsHim(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        var zombies = CompanionDangerTests.crowd(h, c, 3, PLAYERS_CROWD_AT, CompanionDangerTests.Mode.GOALLESS);
        // Weak blows and foes that outlive the scene: only his choice is in question.
        zombies.forEach(zombie -> { zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HIGH_HEALTH); zombie.setHealth(HIGH_HEALTH); zombie.setTarget(rig.player()); });
        h.runAfterDelay(LOOKED, () -> {
            h.assertTrue(CompanionDanger.dangerous(c), "Three zombies are no danger to him: the scene proves nothing: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(!CompanionDangerTests.hurt(zombies), "He struck before any of them struck the player");
            strikePlayer(h, rig.player(), zombies.getFirst());
        });
        h.runAfterDelay(LOOKED + JOINED, () -> {
            h.assertTrue(CompanionDangerTests.hurt(zombies), "He left the player to them: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(CompanionDanger.scales(c)[1] > CompanionDanger.scales(c)[0], "The crowd no longer outweighs him");
            zombies.forEach(zombie -> { zombie.setHealth(HIGH_HEALTH); zombie.setTarget(c); });
        });
        // The player was struck longer ago than the goal remembers; now one of them strikes him.
        h.runAfterDelay(LOOKED + JOINED + 120, () -> {
            h.assertTrue(!CompanionDanger.dangerous(c), "He gave the fight up once they turned on him: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            zombies.forEach(zombie -> zombie.setHealth(HIGH_HEALTH));
            c.hurt(h.getLevel().damageSources().mobAttack(zombies.getFirst()), WEAK_BLOW);
        });
        h.runAfterDelay(LOOKED + JOINED + 180, () -> {
            h.assertTrue(!CompanionDanger.dangerous(c), "Struck, he gave the fight up: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(CompanionDangerTests.hurt(zombies), "Struck, he did not strike back");
            h.succeed();
        });
    }

    /** Six zombies (36 against 16) are more than twice what he can take: he does not go for them even for the player. */
    @GameTest(template = "empty", batch = "danger_player", timeoutTicks = 260)
    public static void aHopelessCrowdThatStrikesThePlayerIsStillLeft(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        var zombies = CompanionDangerTests.crowd(h, c, 6, PLAYERS_CROWD_AT, CompanionDangerTests.Mode.GOALLESS);
        zombies.forEach(zombie -> zombie.setTarget(rig.player()));
        h.runAfterDelay(LOOKED, () -> strikePlayer(h, rig.player(), zombies.getFirst()));
        h.runAfterDelay(LOOKED + JOINED, () -> {
            h.assertTrue(CompanionDanger.dangerous(c) && !CompanionDangerTests.hurt(zombies), "He went for a hopeless crowd: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.succeed();
        });
    }

    /** «За мной» calls him off: the strike before it no longer brings him in, the next one does. */
    @GameTest(template = "empty", batch = "danger_player", timeoutTicks = 260)
    public static void calledOffHeLeavesThePlayersFightUntilThePlayerIsStruckAgain(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        var zombies = CompanionDangerTests.crowd(h, c, 3, PLAYERS_CROWD_AT, CompanionDangerTests.Mode.GOALLESS);
        zombies.forEach(zombie -> { zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HIGH_HEALTH); zombie.setHealth(HIGH_HEALTH); zombie.setTarget(rig.player()); });
        h.runAfterDelay(LOOKED, () -> strikePlayer(h, rig.player(), zombies.getFirst()));
        h.runAfterDelay(LOOKED + 1, () -> {
            h.assertTrue(!CompanionDanger.dangerous(c), "The strike did not bring him in");
            dev.aicompanion.entity.CompanionEvents.executeAction(rig.player(), "follow", "", 1);
            h.assertTrue(CompanionDanger.dangerous(c), "Called off, he still goes for them");
        });
        h.runAfterDelay(LOOKED + 30, () -> {
            h.assertTrue(CompanionDanger.dangerous(c), "The strike from before the call brought him in again");
            rig.player().invulnerableTime = 0;
            strikePlayer(h, rig.player(), zombies.getLast());
        });
        h.runAfterDelay(LOOKED + 31, () -> {
            h.assertTrue(!CompanionDanger.dangerous(c), "A new strike did not bring him in");
            // His wounds count: the same three are more than twice what is left of him.
            c.setHealth(WOUNDED);
            h.assertTrue(CompanionDanger.dangerous(c), "At eight health he still goes for them: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            c.setHealth(c.getMaxHealth());
            h.assertTrue(!CompanionDanger.dangerous(c), "Whole again, he does not come back to the fight");
            // The player is gone: nobody to stand up for.
            rig.player().teleportTo(c.getX() + 40, c.getY(), c.getZ());
            h.assertTrue(CompanionDanger.dangerous(c), "With the player gone he fights them alone");
            h.succeed();
        });
    }

    /** One blow of one health from this zombie, recorded by the game as any mob's blow is. */
    private static void strikePlayer(GameTestHelper h, net.minecraft.server.level.ServerPlayer player, Zombie zombie) {
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.hurt(h.getLevel().damageSources().mobAttack(zombie), WEAK_BLOW);
        h.assertTrue(player.getLastHurtByMob() == zombie, "The blow did not land on the player: the scene proves nothing");
    }
}
