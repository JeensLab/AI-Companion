package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionArrowFlight;
import dev.aicompanion.entity.CompanionEndCrystals;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionJokeContext;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The crystals on the End's pillars, which Oleg's arrows break while the dragon lives: the dragon itself takes no harm from a mob, only from a
 * player (EnderDragon.hurt), the crystals heal it. A pillar of obsidian with a crystal on bedrock at its top, as the game builds them.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionEndCrystalTests {
    private static final int GROUND = 0, TOP = 14;

    /**
     * Each test with Oleg runs in a batch of its own: he looks for crystals 160 blocks round him and a dragon 192 off, so a test next door
     * would hand him its crystal or its dragon. After each batch the dragons (they hang over the arenas, out of reach of the structure's
     * clearing) and the crystals left standing are gone, or the next batch's Oleg would walk off to an old one.
     */
    private static void clean(ServerLevel level) {
        CompanionFixtureCleanup.afterAtomicTests(level);
        for (EnderDragon dragon : level.getDragons()) dragon.discard();
        java.util.List<EndCrystal> crystals = new java.util.ArrayList<>();
        for (var entity : level.getAllEntities()) if (entity instanceof EndCrystal crystal) crystals.add(crystal);
        crystals.forEach(EndCrystal::discard);
    }
    @AfterBatch(batch = "crystal_beside") public static void afterBeside(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_inside") public static void afterInside(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_blast") public static void afterBlast(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_caged") public static void afterCaged(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_dragon") public static void afterDragon(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_jokes") public static void afterJokes(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_empty") public static void afterEmpty(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_flight") public static void afterFlight(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_follow") public static void afterFollow(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_guard") public static void afterGuard(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_hers") public static void afterHers(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_lob") public static void afterLob(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_pocket") public static void afterPocket(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_platform") public static void afterPlatform(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_answers") public static void afterAnswers(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_aim") public static void afterAim(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_nobow") public static void afterNobow(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_ordered") public static void afterOrdered(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_near") public static void afterNear(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_own") public static void afterOwn(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_quiet") public static void afterQuiet(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_shot") public static void afterShot(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_stands") public static void afterStands(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_stay") public static void afterStay(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_stay_next") public static void afterStayNext(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_stop") public static void afterStop(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_stop_fight") public static void afterStopFight(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_sword") public static void afterSword(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_told") public static void afterTold(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "crystal_unreachable") public static void afterUnreachable(ServerLevel level) { clean(level); }

    @GameTest(template = "tall_tree", batch = "crystal_jokes")
    public static void timedJokesWaitForTheDragonFightToEnd(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        EnderDragon dragon = dragon(h);
        player.setPos(dragon.position().add(0, -32, 0));
        h.assertTrue(CompanionJokeContext.capture(player) == null, "A joke during the fight between hits");
        player.setPos(dragon.position().add(192, 0, 0));
        h.assertTrue(CompanionJokeContext.capture(player, true) == null, "A joke at the edge of the fight");
        player.setPos(dragon.position().add(193, 0, 0));
        h.assertTrue(CompanionJokeContext.capture(player) != null, "A distant dragon silenced jokes");
        player.setPos(dragon.position().add(0, -32, 0));
        dragon.discard();
        h.assertTrue(CompanionJokeContext.capture(player) != null, "No jokes after the fight");
        h.succeed();
    }

    /** The fight is on and the crystal in the open: his arrow breaks it, a real one out of his bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "crystal_shot")
    public static void whileTheDragonLivesHeShootsTheCrystalOffItsPillar(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        h.succeedWhen(() -> {
            h.assertTrue(crystal.isRemoved(), "The crystal still stands; arrows left " + count(companion, Items.ARROW));
            h.assertTrue(count(companion, Items.ARROW) < 16, "Broken with no arrow of his spent");
            h.assertTrue(said(companion, "Сбиваю кристаллы.") == 1 && said(companion, "Кристаллы на колоннах сбил.") == 1,
                    "Said " + CompanionEndCrystals.said(companion));
        });
    }

    /**
     * A crystal high on a wide pillar is got only by a lob longer than a draw: no second arrow leaves while his first is still on its way,
     * or a hit costs two or three arrows (live End 14.12: 51 of 104 arrows went up after the one that broke it). An arrow that missed and
     * flew past the crystal no longer counts: it falls on toward the ground, and the next may go.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1100, batch = "crystal_lob")
    public static void noSecondArrowLeavesWhileHisFirstIsStillInTheAir(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 4, 40);
        // Behind him, out of the lob's way.
        dragon(h, GROUND + 30, -20.5);
        CompanionEntity companion = archer(h, 16, 4);
        AABB around = new AABB(h.absolutePos(new BlockPos(16, 0, 16))).inflate(160);
        h.onEachTick(() -> {
            int onTheWay = 0;
            for (AbstractArrow arrow : h.getLevel().getEntitiesOfClass(AbstractArrow.class, around, arrow -> arrow.getOwner() == companion)) {
                CompoundTag state = new CompoundTag();
                arrow.saveWithoutId(state);
                Vec3 toCrystal = crystal.position().subtract(arrow.position()), moves = arrow.getDeltaMovement();
                if (!state.getBoolean("inGround") && moves.x * toCrystal.x + moves.z * toCrystal.z > 0) onTheWay++;
            }
            if (onTheWay > 1) h.fail(onTheWay + " arrows of his on the way at once; arrows left " + count(companion, Items.ARROW));
        });
        // Broken, or three arrows gone one after the other: either way the rule held.
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved() || count(companion, Items.ARROW) <= 13,
                "Neither broken nor three arrows shot; arrows left " + count(companion, Items.ARROW)));
    }

    /** The dragon struck him: it is not his target, and with «Стрелять в Дракона Края» off no arrow goes to it. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "crystal_dragon")
    public static void theDragonThatStrikesHimIsNoTargetOfHis(GameTestHelper h) {
        arena(h);
        EnderDragon dragon = dragon(h, GROUND + 8, 12.5);
        CompanionEntity companion = archer(h, 16, 4);
        // Not at his first tick: the game's «hit back» goal takes a blow dealt at tick 0 for no new one (HurtByTargetGoal.timestamp).
        h.runAtTickTime(5, () -> {
            companion.hurt(h.getLevel().damageSources().mobAttack(dragon), 1F);
            // The blow registered (it is forgotten after 100 ticks, so only here), else the checks below hold for nothing.
            h.assertTrue(companion.getLastHurtByMob() == dragon, "The dragon's blow did not register");
        });
        h.runAtTickTime(120, () -> h.succeedIf(() -> {
            h.assertTrue(companion.getTarget() != dragon, "The dragon is his target");
            h.assertTrue(count(companion, Items.ARROW) == 16, "Arrows sent at the dragon: " + (16 - count(companion, Items.ARROW)));
        }));
    }

    /**
     * The player stands nine blocks from the crystal on a low pillar, inside its blast (power 6 hurts out to 12): not one arrow until she
     * is away. On the ground beside it: up on a pillar she would set him climbing to her, an order that comes before the crystals.
     * She stays longer than a crystal may cost him: the wait costs it nothing, and he says once why he does not shoot.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1600, batch = "crystal_blast")
    public static void notAnArrowWhileThePlayerStandsByTheCrystal(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1, GROUND + 3);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        Vec3 beside = h.absoluteVec(new Vec3(24.5, GROUND + 1, 26.5));
        owner.teleportTo(beside.x, beside.y, beside.z);
        h.runAtTickTime(1000, () -> {
            h.assertTrue(said(companion, "Не стреляю: у кристалла кто-то из своих, взрывом заденет.") == 1
                    && CompanionEndCrystals.said(companion).stream().noneMatch(line -> line.contains("не достать")), "Said " + CompanionEndCrystals.said(companion));
            h.assertTrue(crystal.isAlive(), "Shot with the player nine blocks from it");
            h.assertTrue(count(companion, Items.ARROW) == 16, "Arrows sent while the player stood by it");
            Vec3 away = h.absoluteVec(new Vec3(13.5, GROUND + 1, 4.5));
            owner.teleportTo(away.x, away.y, away.z);
        });
        h.runAfterDelay(1001, () -> h.succeedWhen(() -> h.assertTrue(crystal.isRemoved(), "Not shot once the player was away")));
    }

    /** Penned inside the blast, the near stand within it too: he leaves the pen once he gave up, the crystal not tried. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600, batch = "crystal_stands")
    public static void noStandOutOfTheBlastKeepsTheCrystalForLater(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1, GROUND + 3);
        dragon(h);
        CompanionEntity companion = archer(h, 11, 18);
        for (int x = 8; x <= 14; x++) for (int z = 13; z <= 21; z++) if (x % 6 == 2 || z % 8 == 5) for (int y = 1; y <= 3; y++) h.setBlock(x, GROUND + y, z, Blocks.OBSIDIAN);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId()); owner.teleportRelative(5, 0, -14); // gone at once; a step on once the pen is open, for the following that found no way
        h.succeedWhen(() -> {
            if (h.getBlockState(new BlockPos(11, GROUND + 1, 13)).is(Blocks.OBSIDIAN) && CompanionEndCrystals.said(companion).stream().anyMatch(line -> line.contains("достать"))) { for (int x = 9; x <= 13; x++) for (int y = 1; y <= 3; y++) h.setBlock(x, GROUND + y, 13, Blocks.AIR); owner.teleportRelative(-6, 0, 0); }
            h.assertTrue(crystal.isRemoved(), "Given up for good: " + CompanionEndCrystals.state(companion) + CompanionEndCrystals.said(companion));
        });
    }

    /** The player stands by the nearest crystal: he goes on to a free one instead of waiting under hers. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "crystal_beside")
    public static void withThePlayerByTheNearestCrystalHeShootsAFreeOne(GameTestHelper h) {
        arena(h);
        EndCrystal free = onPillar(h, 1);
        h.setBlock(new BlockPos(2, GROUND + 1, 14), Blocks.BEDROCK);
        Vec3 at = h.absoluteVec(new Vec3(2.5, GROUND + 2, 14.5));
        EndCrystal hers = new EndCrystal(h.getLevel(), at.x, at.y, at.z);
        h.getLevel().addFreshEntity(hers);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        Vec3 beside = h.absoluteVec(new Vec3(2.5, GROUND + 1, 20.5));
        owner.teleportTo(beside.x, beside.y, beside.z);
        h.succeedWhen(() -> {
            h.assertTrue(free.isRemoved(), "The free one still stands; " + CompanionEndCrystals.state(companion));
            h.assertTrue(hers.isAlive(), "Shot the one the player stands by");
            // Not after giving hers up: that is the whole time a crystal may cost, stood under it.
            h.assertTrue(CompanionEndCrystals.state(companion).contains("left=0"), "Waited under hers till it was given up; " + CompanionEndCrystals.state(companion));
        });
    }

    /** Only he is inside the blast of the crystal, the player well away: he steps off and shoots it. */
    @GameTest(template = "tall_tree", timeoutTicks = 700, batch = "crystal_inside")
    public static void insideTheBlastHimselfHeStepsOffAndShoots(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1, GROUND + 3);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 16);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        Vec3 away = h.absoluteVec(new Vec3(2.5, GROUND + 1, 2.5));
        owner.teleportTo(away.x, away.y, away.z);
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved(), "Stands inside the blast; " + CompanionEndCrystals.state(companion)));
    }

    /** Iron bars round it, as the game guards two of the ten: no arrow gets in, so none is spent; he tells the player once. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "crystal_caged")
    public static void aCagedCrystalIsLeftToThePlayerAndHeSaysSo(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        for (int x = 14; x <= 18; x++) for (int z = 24; z <= 28; z++) for (int y = TOP + 1; y <= TOP + 4; y++)
            if (x == 14 || x == 18 || z == 24 || z == 28 || y == TOP + 4) h.setBlock(new BlockPos(x, y, z), Blocks.IRON_BARS);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        h.runAtTickTime(240, () -> h.succeedIf(() -> {
            h.assertTrue(crystal.isAlive() && count(companion, Items.ARROW) == 16, "Arrows at a caged crystal: " + (16 - count(companion, Items.ARROW)));
            h.assertTrue(said(companion, "Кристалл в клетке — его только ты: залезть и разбить. Или дай кирку и блоки на столб: 14 — залезу сам.") == 1, "Said " + CompanionEndCrystals.said(companion));
        }));
    }

    /** «Стой»: under a roof no arrow gets out to the crystal, and he does not step out from under it either. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "crystal_stay")
    public static void toldToStayHeShootsOnlyFromWhereHeStands(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        roof(h);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        companion.setFollowing(false);
        Vec3 start = companion.position();
        h.runAtTickTime(240, () -> h.succeedIf(() -> {
            h.assertTrue(crystal.isAlive() && count(companion, Items.ARROW) == 16, "Shot from under the roof");
            h.assertTrue(companion.position().distanceTo(start) < 1.5, "Told to stay, he went " + companion.position().distanceTo(start));
        }));
    }

    /** Following the player, he steps out from under the roof to where an arrow gets to the crystal, and shoots it. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "crystal_follow")
    public static void followingHeGoesWhereAnArrowGetsToTheCrystal(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        roof(h);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved(), "Still under the roof at " + companion.position()));
    }

    /** The player put a sword in his hand, so the sword is his weapon of choice: for the crystals the bow still comes out and stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "crystal_sword")
    public static void givenASwordByThePlayerHeStillShootsTheCrystal(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        companion.setEquipmentByPlayer(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved(), "Not shot with a sword the player gave him; in hand " + companion.getMainHandItem()));
    }

    /** Shut in obsidian, no arrow gets to it from anywhere: he leaves it and says so, and does not claim the crystals are down. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "crystal_unreachable")
    public static void aCrystalNoArrowGetsToIsLeftToThePlayerAndNotClaimedDown(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        for (int x = 14; x <= 18; x++) for (int z = 24; z <= 28; z++) for (int y = TOP + 1; y <= TOP + 4; y++)
            if (x == 14 || x == 18 || z == 24 || z == 28 || y == TOP + 4) h.setBlock(new BlockPos(x, y, z), Blocks.OBSIDIAN);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        h.succeedWhen(() -> {
            h.assertTrue(said(companion, "Один кристалл стрелой не достать — он на тебе.") == 1, "Said " + CompanionEndCrystals.said(companion));
            h.assertTrue(said(companion, "Кристаллы на колоннах сбил.") == 0 && crystal.isAlive(), "Claimed the crystals down");
        });
    }

    /** He left it to the player, and she broke it: that was her crystal, not his, so he does not say he shot them down after all. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "crystal_hers")
    public static void aCrystalThePlayerBrokeAfterHeLeftItIsNotClaimedAsHis(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        for (int x = 14; x <= 18; x++) for (int z = 24; z <= 28; z++) for (int y = TOP + 1; y <= TOP + 4; y++)
            if (x == 14 || x == 18 || z == 24 || z == 28 || y == TOP + 4) h.setBlock(new BlockPos(x, y, z), Blocks.OBSIDIAN);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        long[] brokeAt = {0};
        h.onEachTick(() -> {
            if (brokeAt[0] == 0 && said(companion, "Один кристалл стрелой не достать — он на тебе.") == 1) { crystal.discard(); brokeAt[0] = h.getTick(); }
        });
        h.succeedWhen(() -> {
            h.assertTrue(brokeAt[0] > 0 && h.getTick() > brokeAt[0] + 60, "Not left to the player yet");
            h.assertTrue(said(companion, "Кристаллы на колоннах сбил.") == 0, "Claimed the player's crystal: " + CompanionEndCrystals.said(companion));
        });
    }

    /**
     * The usual start of the End: the game's platform often sits in a pocket inside the island, with no way out and no arrow either, till the
     * player digs one. That says nothing of the crystal: once he has come off that place with her, he shoots it.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1400, batch = "crystal_pocket")
    public static void fromAShutPocketHeKeepsTheCrystalForLaterAndShootsItOnceOut(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        for (int x = 11; x <= 18; x++) for (int z = 2; z <= 6; z++) for (int y = GROUND + 1; y <= GROUND + 4; y++)
            if (x == 11 || x == 18 || z == 2 || z == 6 || y == GROUND + 4) h.setBlock(new BlockPos(x, y, z), Blocks.OBSIDIAN);
        dragon(h);
        shootsOnceOffThePlace(h, crystal, GROUND + 1, new Vec3(29.5, GROUND + 1, 21.5), () -> {
            for (int x = 12; x <= 17; x++) for (int y = GROUND + 1; y <= GROUND + 3; y++) h.setBlock(new BlockPos(x, y, 6), Blocks.AIR);
        });
    }

    /** Out of the pocket but still by the place he found no way from, as on digging out beside the platform: an arrow that gets there now is not held back. */
    @GameTest(template = "tall_tree", timeoutTicks = 1400, batch = "crystal_near")
    public static void outOfThePocketButStillNearItHeShootsAsSoonAsAnArrowGetsThere(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        for (int x = 11; x <= 18; x++) for (int z = 2; z <= 6; z++) for (int y = GROUND + 1; y <= GROUND + 4; y++)
            if (x == 11 || x == 18 || z == 2 || z == 6 || y == GROUND + 4) h.setBlock(new BlockPos(x, y, z), Blocks.OBSIDIAN);
        dragon(h);
        shootsOnceOffThePlace(h, crystal, GROUND + 1, new Vec3(10.5, GROUND + 1, 11.5), () -> {
            for (int x = 12; x <= 17; x++) for (int y = GROUND + 1; y <= GROUND + 3; y++) h.setBlock(new BlockPos(x, y, 6), Blocks.AIR);
        });
    }

    /** The other start: the platform over the void beside the island, the crystal out of his arrows' reach (here a roof and the island's cliff stop them), till the player lays a bridge. */
    @GameTest(template = "tall_tree", timeoutTicks = 1400, batch = "crystal_platform")
    public static void fromThePlatformOverTheVoidHeShootsTheCrystalOnceABridgeIsLaid(GameTestHelper h) {
        arena(h);
        int floor = GROUND + 20;
        for (int x = 11; x <= 18; x++) for (int z = 2; z <= 9; z++) { if (z <= 6) h.setBlock(new BlockPos(x, floor, z), Blocks.OBSIDIAN); h.setBlock(new BlockPos(x, floor + 4, z), Blocks.OBSIDIAN); }
        for (int x = 0; x < 32; x++) for (int z = 14; z < 32; z++) for (int y = floor; y <= (z == 14 ? floor + 12 : floor); y++) h.setBlock(new BlockPos(x, y, z), Blocks.END_STONE);
        EndCrystal crystal = onPillar(h, 1, floor + 12);
        dragon(h, floor + 24, -20.5);
        shootsOnceOffThePlace(h, crystal, floor + 1, new Vec3(29.5, floor + 1, 21.5), () -> {
            for (int x = 14; x <= 15; x++) {
                for (int z = 7; z < 14; z++) h.setBlock(new BlockPos(x, floor, z), Blocks.COBBLESTONE);
                for (int y = floor + 1; y <= floor + 3; y++) h.setBlock(new BlockPos(x, y, 14), Blocks.AIR);
            }
        });
    }

    /** Oleg at (16, 4) says that the crystal is out of reach; {@code open} makes a way, the player goes off along it to {@code to}, he comes after her and shoots the crystal. */
    private static void shootsOnceOffThePlace(GameTestHelper h, EndCrystal crystal, int y, Vec3 to, Runnable open) {
        CompanionEntity companion = archer(h, 16, 4);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        Vec3 start = h.absoluteVec(new Vec3(16.5, y, 4.5)), beside = h.absoluteVec(new Vec3(13.5, y, 4.5)), off = h.absoluteVec(to);
        companion.moveTo(start.x, start.y, start.z);
        owner.teleportTo(beside.x, beside.y, beside.z);
        boolean[] opened = {false};
        h.onEachTick(() -> {
            if (opened[0] || CompanionEndCrystals.said(companion).stream().noneMatch(line -> line.contains("не достать"))) return;
            opened[0] = true;
            open.run();
            owner.teleportTo(off.x, off.y, off.z);
        });
        h.succeedWhen(() -> {
            h.assertTrue(crystal.isRemoved(), "Not shot; opened " + opened[0] + ", he at " + h.relativePos(companion.blockPosition()) + ", said " + CompanionEndCrystals.said(companion) + ", " + CompanionEndCrystals.state(companion));
            h.assertTrue(opened[0], "Shot from the shut place: the test proves nothing");
            h.assertTrue(said(companion, "Один кристалл стрелой не достать — он на тебе.") == 0, "Said " + CompanionEndCrystals.said(companion));
        });
    }

    /** «Стой» by a crystal no arrow gets to from there: he tries the next one, which he can hit from where he stands, and shoots it. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "crystal_stay_next")
    public static void toldToStayHePassesOverACrystalHeCannotHitForOneHeCan(GameTestHelper h) {
        arena(h);
        EndCrystal far = onPillar(h, 1);
        h.setBlock(new BlockPos(6, GROUND + 1, 8), Blocks.BEDROCK);
        Vec3 at = h.absoluteVec(new Vec3(6.5, GROUND + 2, 8.5));
        EndCrystal hidden = new EndCrystal(h.getLevel(), at.x, at.y, at.z);
        h.getLevel().addFreshEntity(hidden);
        for (int x = 4; x <= 8; x++) for (int z = 6; z <= 10; z++) for (int y = GROUND + 1; y <= GROUND + 4; y++)
            if (x == 4 || x == 8 || z == 6 || z == 10 || y == GROUND + 4) h.setBlock(new BlockPos(x, y, z), Blocks.OBSIDIAN);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        companion.setFollowing(false);
        h.succeedWhen(() -> {
            h.assertTrue(far.isRemoved(), "Stuck on the hidden crystal; arrows left " + count(companion, Items.ARROW));
            h.assertTrue(hidden.isAlive(), "The hidden one broke");
        });
    }

    /**
     * «Стоп» as the command /companion stop, the moment he takes up the crystal: not one arrow at it after, though the stop sets him
     * following the player again; the next order of the player («иди за мной») sets him at the crystals again. The chat's «стоп», a step
     * of a plan, goes through executeAction (theStopHoldsForThisFightOnly): both end in CompanionAutonomy.playerOrder.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "crystal_stop")
    public static void toldToStopHeLeavesTheCrystalsUntilTheNextOrder(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        long[] stoppedAt = {-1};
        boolean[] resumed = {false};
        h.onEachTick(() -> {
            if (stoppedAt[0] < 0 && said(companion, "Сбиваю кристаллы.") == 1) {
                stoppedAt[0] = h.getTick();
                owner.getServer().getCommands().performPrefixedCommand(owner.createCommandSourceStack(), "companion stop");
            }
            if (stoppedAt[0] >= 0 && h.getTick() == stoppedAt[0] + 300) {
                h.assertTrue(crystal.isAlive() && count(companion, Items.ARROW) == 16,
                        "Shot after «стоп»: arrows left " + count(companion, Items.ARROW));
                resumed[0] = false;
                CompanionEvents.executeAction(owner, "follow", "", 1);
            }
            if (stoppedAt[0] >= 0 && h.getTick() > stoppedAt[0] + 300 && CompanionEndCrystals.shooting(companion)) resumed[0] = true;
        });
        // The bow's spread makes a hit on the small crystal a matter of luck: the order set him at the crystals again is the test.
        h.succeedWhen(() -> h.assertTrue(stoppedAt[0] >= 0 && h.getTick() > stoppedAt[0] + 300 && (resumed[0] || crystal.isRemoved()),
                "Not at the crystal again after «иди за мной»; arrows left " + count(companion, Items.ARROW)
                        + ", said " + CompanionEndCrystals.said(companion)
                        + ", state " + CompanionEndCrystals.state(companion)));
    }

    /** «Стоп» holds for this fight only: the dragon gone and a new one up, he takes up the crystals again by himself. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "crystal_stop_fight")
    public static void theStopHoldsForThisFightOnly(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        EnderDragon first = dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.runAtTickTime(5, () -> CompanionEvents.executeAction(owner, "stop", "", 1));
        h.runAtTickTime(200, () -> {
            h.assertTrue(crystal.isAlive() && count(companion, Items.ARROW) == 16, "Shot after «стоп»: arrows left " + count(companion, Items.ARROW));
            first.discard();
        });
        // The bow's spread makes a hit on the small crystal a matter of luck; the test is that the «стоп» did not outlive the
        // fight, so the reflex at a crystal again after the new dragon is the answer, and the break is only a stronger one.
        boolean[] resumed = {false};
        h.runAtTickTime(260, () -> { dragon(h); resumed[0] = false; });
        h.onEachTick(() -> { if (h.getTick() > 260 && CompanionEndCrystals.shooting(companion)) resumed[0] = true; });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 260 && (resumed[0] || crystal.isRemoved()),
                "Not at the crystal in the next fight; arrows left " + count(companion, Items.ARROW)
                        + ", said " + CompanionEndCrystals.said(companion)
                        + ", state " + CompanionEndCrystals.state(companion)
                        + ", at " + h.relativePos(companion.blockPosition()) + ", crystal " + (crystal.isAlive() ? "alive" : "gone")));
    }

    /**
     * «Убей дракона» said beside the dragon is about this fight, not the long goal of diamonds, food and a way to the End: he drops the work he is
     * on and the «стой», comes out from under the roof and shoots the crystal. The goal he was on waits for «продолжай».
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "crystal_ordered")
    public static void toldToKillTheDragonInTheFightHeFightsAndTakesNoLongGoal(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        roof(h);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        companion.setFollowing(false);
        dev.aicompanion.entity.CompanionDragonArrows.setOn(companion, true);
        h.runAtTickTime(5, () -> CompanionEvents.executeAction(owner, "pursue_goal", "gear_up", 1));
        h.runAtTickTime(20, () -> {
            var answer = CompanionEvents.executeAction(owner, "pursue_goal", "defeat_ender_dragon", 1);
            var goal = CompanionAgenda.goal(owner.server, owner.getUUID());
            h.assertTrue(goal.playbook().equals("gear_up") && goal.state() == CompanionAgenda.State.HELD, "The goal now: " + goal.playbook() + " " + goal.state() + ", said " + answer.message());
            h.assertTrue(answer.message().equals("Бью: сначала кристаллы, потом дракона."), "Said " + answer.message());
        });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 20 && crystal.isRemoved(), "Not shot; " + CompanionEndCrystals.state(companion) + ", at " + h.relativePos(companion.blockPosition())));
    }

    /** The order's answer promises only what he has the means for, and a guard is dropped, with a word of it, only for a fight he can join. */
    @GameTest(template = "tall_tree", timeoutTicks = 100, batch = "crystal_answers")
    public static void theAnswerToTheOrderPromisesOnlyWhatHeCanDo(GameTestHelper h) {
        arena(h);
        onPillar(h, 1);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        ItemStack bow = companion.getItem(0).copy();
        java.util.function.Consumer<String> answers = expected -> {
            String said = CompanionEvents.executeAction(owner, "pursue_goal", "defeat_ender_dragon", 1).message();
            h.assertTrue(said.equals(expected), "Expected «" + expected + "», said «" + said + "»");
        };
        answers.accept("Сбиваю кристаллы. Бить дракона нечем: дай меч.");
        companion.setItem(2, new ItemStack(Items.IRON_SWORD));
        companion.setProtecting(true);
        answers.accept("Бью: сначала кристаллы, потом дракона. Охрану пока снял.");
        h.assertTrue(!companion.isProtecting() && companion.isFollowing(), "Still guarding");
        companion.setItem(0, ItemStack.EMPTY);
        companion.setItem(2, ItemStack.EMPTY);
        companion.setProtecting(true);
        answers.accept("Дай лук и стрелы: кристаллы сбивать нечем.");
        h.assertTrue(companion.isProtecting(), "Guard dropped for a fight he cannot join");
        h.setBlock(new BlockPos(16, TOP + 2, 28), Blocks.IRON_BARS);
        dev.aicompanion.entity.CompanionDragonArrows.setOn(companion, true);
        answers.accept("Кристалл в клетке — его только ты: залезть и разбить. Бить дракона нечем: дай лук и стрелы.");
        companion.setItem(0, bow);
        answers.accept("Кристалл в клетке — его только ты: залезть и разбить. Или дай кирку и блоки на столб: 14 — залезу сам. Потом возьмусь за дракона. Охрану пока снял.");
        h.succeed();
    }

    /** In the fight its orders are taken at once, with no model to wait for; away from it they are the model's, as is anything more than the order. */
    @GameTest(template = "empty")
    public static void theOrdersOfTheFightNeedNoModel(GameTestHelper h) {
        var previous = CompanionWorkCommands.workContext();
        try {
            for (boolean fight : new boolean[] {true, false}) {
                CompanionWorkCommands.useWorkContext(CompanionWorkCommands.workContext().withDragonFight(() -> fight));
                for (String phrase : new String[] {"Олег, сбивай кристаллы", "сбей кристаллы", "стреляй по кристаллам", "сбей остальные кристаллы на колоннах",
                        "давай убьём дракона", "бей дракона, пожалуйста", "Стреляй в дракона!", "ну давай, атакуй дракона Края"}) {
                    String routed = CompanionLocalCommands.route(phrase, "Олег");
                    // «Давай убьём дракона» is «убей дракона» away from the fight too.
                    boolean goal = fight || phrase.startsWith("давай убьём");
                    h.assertTrue(java.util.Objects.equals(routed, goal ? "companion work pursue_goal 1 defeat_ender_dragon" : null), "«" + phrase + "», fight " + fight + " → " + routed);
                }
                for (String phrase : new String[] {"не бей дракона", "не трогай кристаллы", "убей дракона и собери опыт", "как убить дракона", "сбей кристаллы, кроме крайнего", "убей дракона?", "добудь кристаллы"}) {
                    String routed = CompanionLocalCommands.route(phrase, "Олег");
                    h.assertTrue(routed == null, "«" + phrase + "» → " + routed);
                }
                // «Убей дракона» is the order he names himself (CompanionRoad): taken at once in the fight and away from it.
                h.assertTrue("companion work pursue_goal 1 defeat_ender_dragon".equals(CompanionLocalCommands.route("убей дракона", "Олег")), "«убей дракона», fight " + fight);
                h.assertTrue(CompanionLocalCommands.cancelsPlans("companion work pursue_goal 1 defeat_ender_dragon") == fight, "The plans in the queue, fight " + fight);
                // Not after the wood he is on: the plans in the queue give way, to the model's order too.
                h.assertTrue(CompanionLocalCommands.priorityOrder(java.util.List.of(new PlannedAction("pursue_goal", 0, 1, "defeat_ender_dragon"))) == fight, "The model's order, fight " + fight);
            }
            h.assertTrue(!CompanionLocalCommands.cancelsPlans("companion work pursue_goal 3 find_diamonds"), "The diamonds drop the plans in the queue");
        } finally { CompanionWorkCommands.useWorkContext(previous); }
        h.succeed();
    }

    /** «Сколько кристаллов осталось?», «что ты делаешь?»: the model is told of the fight, the dragon's health and the crystals left, the caged ones apart. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "crystal_told")
    public static void theModelIsToldOfTheFight(GameTestHelper h) {
        arena(h);
        onPillar(h, 1);
        Vec3 at = h.absoluteVec(new Vec3(6.5, GROUND + 1, 26.5));
        h.getLevel().addFreshEntity(new EndCrystal(h.getLevel(), at.x, at.y, at.z));
        h.setBlock(new BlockPos(6, GROUND + 3, 26), Blocks.IRON_BARS);
        EnderDragon dragon = dragon(h);
        dragon.setHealth(150);
        CompanionEntity companion = archer(h, 16, 4);
        // The crystals heal it meanwhile.
        h.succeedWhen(() -> h.assertTrue(companion.getActivityForAi().matches("сбивает кристаллы из лука;.*; дракон Края: здоровье 1[5-9]\\d/200, летает; кристаллов на колоннах 2, из них в клетках 1;.*"),
                "Told " + companion.getActivityForAi()));
    }

    /** «Защищай меня»: with no arrow to the crystal from where he stands, he keeps by the player as she walks off, not by the crystal. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "crystal_guard")
    public static void guardingThePlayerHeKeepsByHerRatherThanWaitingForACrystal(GameTestHelper h) {
        arena(h);
        onPillar(h, 1);
        roof(h);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        companion.setProtecting(true);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        Vec3 off = h.absoluteVec(new Vec3(4.5, GROUND + 1, 4.5));
        h.runAtTickTime(20, () -> owner.teleportTo(off.x, off.y, off.z));
        h.runAtTickTime(200, () -> h.succeedIf(() -> h.assertTrue(companion.distanceTo(owner) < 5,
                "Stayed for the crystal " + companion.distanceTo(owner) + " blocks from the player he guards")));
    }

    /** No bow: nothing to shoot with, and he says so once, not every tick of the fight. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "crystal_nobow")
    public static void withoutABowHeSaysOnceThatHeHasNothingToShootWith(GameTestHelper h) {
        arena(h);
        onPillar(h, 1);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        companion.setItem(0, ItemStack.EMPTY);
        h.runAtTickTime(160, () -> h.succeedIf(() -> h.assertTrue(said(companion, "Нечем сбивать кристаллы: нужны лук и стрелы.") == 1,
                "Said " + CompanionEndCrystals.said(companion))));
    }

    /**
     * The arrows run out in the middle of a crystal and the player walks off: he goes after her instead of standing under it with an empty
     * bow. With new arrows he takes the same crystal up again, for it was never «стрелой не достать», and a second shortage is told too.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1000, batch = "crystal_empty")
    public static void outOfArrowsHeFollowsAndTakesTheCrystalUpAgainWithNewOnes(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        String none = "Нечем сбивать кристаллы: нужны лук и стрелы.";
        int[] step = {0};
        long[] since = {0};
        h.onEachTick(() -> {
            boolean at = CompanionEndCrystals.shooting(companion);
            switch (step[0]) {
                case 0, 2 -> {
                    if (!at) { since[0] = h.getTick(); return; }
                    // At it for half a second and more, a draw takes a whole one: no arrow has left yet.
                    if (h.getTick() - since[0] < 12) return;
                    companion.setItem(1, ItemStack.EMPTY);
                    if (step[0] == 0) {
                        Vec3 off = h.absoluteVec(new Vec3(2.5, GROUND + 1, 14.5));
                        owner.teleportTo(off.x, off.y, off.z);
                    }
                }
                case 1 -> {
                    h.assertTrue(h.getTick() - since[0] < 200, "Out of arrows he stays " + companion.distanceTo(owner)
                            + " blocks from the player: " + CompanionEndCrystals.state(companion));
                    if (at || companion.distanceTo(owner) >= 5) return;
                    companion.setItem(1, new ItemStack(Items.ARROW, 16));
                }
                default -> { return; }
            }
            step[0]++;
            since[0] = h.getTick();
        });
        h.succeedWhen(() -> {
            h.assertTrue(step[0] == 3 && said(companion, none) == 2, "Step " + step[0] + ", said " + CompanionEndCrystals.said(companion) + ", " + CompanionEndCrystals.state(companion));
            h.assertTrue(crystal.isAlive() && CompanionEndCrystals.said(companion).stream().noneMatch(line -> line.contains("не достать")), "Said " + CompanionEndCrystals.said(companion));
        });
    }

    /** No dragon: the crystals are no business of his. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "crystal_quiet")
    public static void withNoDragonTheCrystalsAreLeftAlone(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        CompanionEntity companion = archer(h, 16, 4);
        h.runAtTickTime(160, () -> h.succeedIf(() -> h.assertTrue(crystal.isAlive() && count(companion, Items.ARROW) == 16,
                "Shot with no dragon about")));
    }

    /** A crystal the player set down himself (no base: EndCrystalItem) is his, to bring the dragon back: never shot. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "crystal_own")
    public static void theCrystalThePlayerSetDownIsLeftAlone(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        crystal.setShowBottom(false);
        dragon(h);
        CompanionEntity companion = archer(h, 16, 4);
        h.runAtTickTime(160, () -> h.succeedIf(() -> h.assertTrue(crystal.isAlive() && count(companion, Items.ARROW) == 16,
                "Shot the player's own crystal")));
    }

    /** In the open a straight shot does it: the game's own arrow, sent the way the flight was worked out without any spread, breaks it. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "crystal_flight")
    public static void theWorkedOutFlightHitsACrystalInTheOpen(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 1);
        shootTheWorkedOutFlight(h, crystal);
    }

    /** Twenty blocks away, only pitches between 83 and 84 degrees clear the pillar and come down on the crystal. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "crystal_flight")
    public static void theLobBetweenWholeDegreesHitsTheCrystal(GameTestHelper h) {
        arena(h);
        shootTheWorkedOutFlight(h, onPillar(h, 4, 27), 6.5);
    }

    /** The same lob with his own bow, including the bow's spread. Standing still rules out a walk to an easier angle. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "crystal_aim")
    public static void threeArrowsAreEnoughForAWidePillarTwentyBlocksAway(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 4, 27);
        dragon(h, GROUND + 30, -20.5);
        CompanionEntity companion = archer(h, 16, 6);
        companion.setFollowing(false);
        h.succeedWhen(() -> {
            int spent = 16 - count(companion, Items.ARROW);
            h.assertTrue(crystal.isRemoved(), "The crystal still stands after " + spent + " arrows");
            h.assertTrue(spent >= 1 && spent <= 3, "Arrows spent: " + spent);
        });
    }

    /** A wide pillar hides the crystal from below: only an arrow sent high over its edge comes down on it. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "crystal_flight")
    public static void overAWidePillarTheArrowGoesHighAndComesDownOnIt(GameTestHelper h) {
        arena(h);
        EndCrystal crystal = onPillar(h, 3);
        Vec3 from = h.absoluteVec(new Vec3(16.5, GROUND + 2.5, 4.5));
        Vec3 at = crystal.getBoundingBox().getCenter();
        h.assertTrue(h.getLevel().clip(new net.minecraft.world.level.ClipContext(from, at, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, crystal)).getType() == net.minecraft.world.phys.HitResult.Type.BLOCK,
                "The pillar does not hide the crystal: the test proves nothing");
        shootTheWorkedOutFlight(h, crystal);
    }

    /**
     * Higher than any arrow climbs (some 66 blocks straight up): no flight, so he would not waste one; 40 up is within reach. Flown in
     * the open air over the arena: the game shuts every test structure in under a ceiling of barriers, which no flight would pass.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void aCrystalOutOfAnyArrowsReachHasNoFlight(GameTestHelper h) {
        Vec3 from = h.absoluteVec(new Vec3(16.5, 30.5, 16.5));
        var reached = net.minecraft.world.phys.AABB.ofSize(from.add(8, 40, 0), 2, 2, 2);
        var high = net.minecraft.world.phys.AABB.ofSize(from.add(8, 75, 0), 2, 2, 2);
        h.assertTrue(CompanionArrowFlight.toward(h.getLevel(), from, reached) != null, "No flight to a crystal 40 blocks up in the open");
        h.assertTrue(CompanionArrowFlight.toward(h.getLevel(), from, high) == null, "A flight to a crystal 75 blocks up");
        h.succeed();
    }

    private static void shootTheWorkedOutFlight(GameTestHelper h, EndCrystal crystal) {
        shootTheWorkedOutFlight(h, crystal, 4.5);
    }

    private static void shootTheWorkedOutFlight(GameTestHelper h, EndCrystal crystal, double z) {
        Vec3 from = h.absoluteVec(new Vec3(16.5, GROUND + 2.5, z));
        CompanionArrowFlight.Flight flight = CompanionArrowFlight.toward(h.getLevel(), from, crystal.getBoundingBox());
        h.assertTrue(flight != null, "No flight to the crystal");
        Arrow arrow = new Arrow(h.getLevel(), from.x, from.y, from.z, new ItemStack(Items.ARROW), null);
        Vec3 way = flight.aim().subtract(from);
        arrow.shoot(way.x, way.y, way.z, 3F, 0F);
        h.getLevel().addFreshEntity(arrow);
        h.succeedWhen(() -> h.assertTrue(crystal.isRemoved(), "The arrow missed: it is at " + arrow.position()));
    }

    /** A dragon without a mind high over the arena, out of the arrows' way: it neither flies nor breaks blocks (EnderDragon.aiStep). */
    private static EnderDragon dragon(GameTestHelper h) { return dragon(h, GROUND + 44, 16.5); }

    private static EnderDragon dragon(GameTestHelper h, int y, double z) {
        Vec3 at = h.absoluteVec(new Vec3(16.5, y, z));
        EnderDragon dragon = EntityType.ENDER_DRAGON.create(h.getLevel());
        dragon.setNoAi(true);
        dragon.moveTo(at.x, at.y, at.z, 0, 0);
        h.getLevel().addFreshEntity(dragon);
        return dragon;
    }

    /** Oleg with a bow and 16 arrows, following his player, who stands three blocks to the side. */
    private static CompanionEntity archer(GameTestHelper h, int x, int z) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), x, GROUND + 1, z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(x - 3, GROUND + 1, z));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setItem(0, new ItemStack(Items.BOW));
        companion.setItem(1, new ItemStack(Items.ARROW, 16));
        // The arrows counted here are the crystals'; those at the dragon are CompanionDragonArrowTests.
        dev.aicompanion.entity.CompanionDragonArrows.setOn(companion, false);
        return companion;
    }

    /** A roof three blocks over him from x 10 to 22 and z 0 to 10: every flight to the crystal from under it meets the roof. */
    private static void roof(GameTestHelper h) {
        for (int x = 10; x <= 22; x++) for (int z = 0; z <= 10; z++) h.setBlock(new BlockPos(x, GROUND + 4, z), Blocks.OBSIDIAN);
    }

    private static long said(CompanionEntity companion, String line) {
        return CompanionEndCrystals.said(companion).stream().filter(line::equals).count();
    }

    private static int count(CompanionEntity companion, Item item) {
        int count = companion.getItemBySlot(EquipmentSlot.MAINHAND).is(item) ? companion.getItemBySlot(EquipmentSlot.MAINHAND).getCount() : 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        return count;
    }

    /** Bedrock under everything and air over it, whatever the template held. */
    private static void arena(GameTestHelper h) {
        // Air well over the template too: a stand is found by the height map, and a block another test left above this cell of the
        // run (26 blocks up, CI shard 19.11) put every stand on top of it, out of his reach.
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < 48; y++)
            h.setBlock(new BlockPos(x, y, z), y <= GROUND ? Blocks.BEDROCK : Blocks.AIR);
    }

    private static EndCrystal onPillar(GameTestHelper h, int radius) { return onPillar(h, radius, TOP); }

    /** A pillar of obsidian round x 16, z 26, {@code radius} blocks from its middle up to {@code top}, bedrock on it and a crystal on that. */
    private static EndCrystal onPillar(GameTestHelper h, int radius, int top) {
        for (int x = 16 - radius; x <= 16 + radius; x++) for (int z = 26 - radius; z <= 26 + radius; z++)
            for (int y = GROUND + 1; y <= top; y++) h.setBlock(new BlockPos(x, y, z), Blocks.OBSIDIAN);
        h.setBlock(new BlockPos(16, top + 1, 26), Blocks.BEDROCK);
        Vec3 at = h.absoluteVec(new Vec3(16.5, top + 2, 26.5));
        EndCrystal crystal = new EndCrystal(h.getLevel(), at.x, at.y, at.z);
        h.getLevel().addFreshEntity(crystal);
        return crystal;
    }
}
