package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What the one who comes back does about his things at the death place: only a healed body goes for them. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAgendaDeathTests {
    /** Above the health at which a goal pauses for danger (6), below the fit health he goes for his things with. */
    private static final float HURT = 10;

    private CompanionAgendaDeathTests() { }

    @AfterBatch(batch = "agenda_recover_hurt") public static void afterHurt(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_no_wood") public static void afterNoWood(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_mend") public static void afterMend(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_cave") public static void afterCave(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_descend") public static void afterDescend(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_foe_bare") public static void afterFoeBare(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_foe_armed") public static void afterFoeArmed(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_dead") public static void afterDead(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_foe_far") public static void afterFoeFar(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_recover_foe_round") public static void afterFoeRound(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Hurt, with nothing to eat and nothing to heal him: the try for the things is spent at once, with the reason, and he does not set out. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_hurt", timeoutTicks = 600)
    public static void aHurtBodyWithNothingToMendHimDoesNotGoForHisThings(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        c.setHealth(HURT);
        BlockPos place = lieAt(h, player);
        start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.deathPlace() == null, "The try for the things was not made");
            h.assertTrue(c.autonomy().said().stream().noneMatch(line -> line.contains("Иду за своими вещами")),
                    "He set out for his things hurt: " + c.autonomy().said());
            h.assertTrue(c.autonomy().said().stream().anyMatch(line -> line.contains("ранен")), "The reason was not said: " + c.autonomy().said());
        });
    }

    /** Hurt, with food: he waits and mends, and goes for his things only at fit health. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_mend", timeoutTicks = 3000)
    public static void aHurtBodyWithFoodMendsBeforeGoingForHisThings(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        c.setItem(0, new ItemStack(Items.COOKED_BEEF, 16));
        c.setHealth(HURT);
        BlockPos place = lieAt(h, player);
        start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        float[] healthAtTheTry = {-1};
        h.onEachTick(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            if (healthAtTheTry[0] < 0 && goal != null && goal.deathPlace() == null) healthAtTheTry[0] = c.getHealth();
        });
        h.succeedWhen(() -> {
            h.assertTrue(healthAtTheTry[0] >= 0, "The try for the things was never made: " + c.getHealth());
            h.assertTrue(healthAtTheTry[0] >= 18, "He went for his things at health " + healthAtTheTry[0]);
        });
    }

    /** His things lie in a cave the mine remembers as dangerous: he does not walk into it, the try is spent and the reason is said, so the things are not lost silently. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_cave", timeoutTicks = 600)
    public static void hisThingsInACaveTheMineShunsAreNotFetched(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        c.setHealth(c.getMaxHealth());
        BlockPos place = lieAt(h, player);
        c.mineSite().start(place, net.minecraft.core.Direction.NORTH);
        c.mineSite().shun(java.util.List.of(place));
        start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.deathPlace() == null, "The try for the things was not made");
            h.assertTrue(c.autonomy().said().stream().noneMatch(line -> line.contains("Иду за своими вещами")),
                    "He set out into the cave for his things: " + c.autonomy().said());
            // Issue 61: the reason is said aloud without the place.
            h.assertTrue(c.autonomy().said().stream().anyMatch(line -> line.contains("пещер") && !line.contains(place.toShortString())), "The reason was not said, or said with the place: " + c.autonomy().said());
        });
    }

    /** A zombie stands by his things and he has no weapon: going there is a second death, so the try is spent and the reason is said. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_foe_bare", timeoutTicks = 600)
    public static void withoutAWeaponHeDoesNotGoForThingsGuardedByAZombie(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        c.setHealth(c.getMaxHealth());
        BlockPos place = lieAt(h, player);
        guardWithAZombie(h);
        start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.deathPlace() == null, "The try for the things was not made");
            h.assertTrue(c.autonomy().said().stream().noneMatch(line -> line.contains("Иду за своими вещами")),
                    "He set out for his things with no weapon: " + c.autonomy().said());
            h.assertTrue(c.autonomy().said().stream().anyMatch(line -> line.contains("мобы") && !line.contains(place.toShortString())), "The reason was not said, or said with the place: " + c.autonomy().said());
        });
    }

    /** The same zombie and a sword in the bag: he goes, the sword is what the fight is done with. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_foe_armed", timeoutTicks = 600)
    public static void withASwordHeGoesForThingsGuardedByAZombie(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        c.setItem(0, new ItemStack(Items.IRON_SWORD));
        c.setHealth(c.getMaxHealth());
        BlockPos place = lieAt(h, player);
        guardWithAZombie(h);
        start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.deathPlace() == null, "The try for the things was not made");
            h.assertTrue(c.autonomy().said().stream().anyMatch(line -> line.contains("Иду за своими вещами")), "He did not set out: " + c.autonomy().said());
        });
    }

    /**
     * The real death: everything he carries, the sword too, falls where he dies, and the one who comes back has nothing in his hands. A zombie
     * shut in rock nine blocks away neither sees the place nor has a way to it, so it is no reason to leave his things lying (underground a
     * cube of rock around the place almost always has such a mob in it).
     */
    @GameTest(template = "tall_tree", batch = "agenda_recover_dead", timeoutTicks = 1500)
    public static void aMobShutInRockDoesNotKeepHimFromHisThingsAfterARealDeath(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        c.setItem(0, new ItemStack(Items.IRON_SWORD)); c.setItem(1, new ItemStack(Items.IRON_PICKAXE)); c.setItem(2, new ItemStack(Items.IRON_INGOT, 3));
        c.setHealth(c.getMaxHealth());
        shutInRock(h, 25, 1, 16);
        start(h, player);
        UUID oldId = c.getUUID();
        c.hurt(h.getLevel().damageSources().genericKill(), Float.MAX_VALUE);
        h.assertTrue(!c.isAlive() && belongingsOnGround(h, player.getUUID()) >= 3, "The death did not drop his things: " + belongingsOnGround(h, player.getUUID()));
        h.succeedWhen(() -> {
            var back = CompanionEvents.getOwnedCompanion(player);
            h.assertTrue(back != null && !back.getUUID().equals(oldId), "He did not come back");
            h.assertTrue(back.autonomy().said().stream().noneMatch(line -> line.contains("мобы")), "A mob in the rock kept him from his things: " + back.autonomy().said());
            h.assertTrue(back.autonomy().said().stream().anyMatch(line -> line.contains("Иду за своими вещами")), "He did not set out: " + back.autonomy().said());
            h.assertTrue(belongingsOnGround(h, player.getUUID()) == 0, "His things are still on the ground");
        });
    }

    /** A zombie in the open nine blocks from the place sees it and walks to it: bare-handed he does not go. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_foe_far", timeoutTicks = 600)
    public static void withoutAWeaponHeDoesNotGoForThingsAZombieInTheOpenWouldReach(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        c.setHealth(c.getMaxHealth());
        BlockPos place = lieAt(h, player);
        helmetedZombie(h, 12, 1, 3);
        start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        h.succeedWhen(() -> bareHandedAndTold(h, player, c));
    }

    /**
     * The threat rule itself (no player, so nobody draws the mob out from behind the wall into sight): a zombie behind a wall, out of sight, with
     * a way round the wall's end reaches the place.
     */
    @GameTest(template = "tall_tree", batch = "agenda_recover_foe_round", timeoutTicks = 100)
    public static void aZombieBehindAWallWithAWayRoundIsAThreatToTheThings(GameTestHelper h) {
        BlockPos place = h.absolutePos(new BlockPos(3, 1, 3));
        floor(h);
        wall(h, 12);
        var zombie = helmeted(h, net.minecraft.world.entity.EntityType.ZOMBIE, 11, 1, 3);
        h.runAfterDelay(10, () -> {
            h.assertFalse(h.getLevel().clip(new net.minecraft.world.level.ClipContext(zombie.getEyePosition(), net.minecraft.world.phys.Vec3.atCenterOf(place),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, zombie)).getType() == net.minecraft.world.phys.HitResult.Type.MISS,
                    "The wall does not hide the place, the test proves nothing");
            h.assertTrue(CompanionAgenda.reaches(h.getLevel(), zombie, place), "A zombie with a way round the wall was not counted");
            h.succeed();
        });
    }

    /** The way round is longer than a skeleton's follow range (16): it is still a way, and the skeleton still reaches the place. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_foe_round", timeoutTicks = 100)
    public static void aSkeletonWithAWayRoundLongerThanItsFollowRangeIsAThreat(GameTestHelper h) {
        BlockPos place = h.absolutePos(new BlockPos(3, 1, 3));
        floor(h);
        wall(h, 12);
        var skeleton = helmeted(h, net.minecraft.world.entity.EntityType.SKELETON, 11, 1, 3);
        h.runAfterDelay(10, () -> {
            h.assertTrue(skeleton.onGround(), "The skeleton has not landed");
            h.assertTrue(CompanionAgenda.reaches(h.getLevel(), skeleton, place), "A skeleton with a long way round the wall was not counted");
            h.succeed();
        });
    }

    /**
     * A spider in a closed room of rock is no threat, and asking whether it is one does not send it anywhere: a wall climber's own navigation
     * remembers the place it was asked a path to and turns the spider to it on every tick.
     */
    @GameTest(template = "tall_tree", batch = "agenda_recover_foe_round", timeoutTicks = 100)
    public static void aSpiderInARoomOfRockIsNoThreatAndIsNotSentToThePlace(GameTestHelper h) {
        BlockPos place = h.absolutePos(new BlockPos(3, 1, 3));
        floor(h);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = -1; dy <= 4; dy++) h.setBlock(new BlockPos(11 + dx, 1 + dy, 3 + dz), Blocks.STONE);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy <= 1; dy++) h.setBlock(new BlockPos(11 + dx, 1 + dy, 3 + dz), Blocks.AIR);
        var spider = helmeted(h, net.minecraft.world.entity.EntityType.SPIDER, 11, 1, 3);
        boolean[] asked = {false};
        h.runAfterDelay(10, () -> {
            h.assertFalse(CompanionAgenda.reaches(h.getLevel(), spider, place), "A spider shut in rock was counted");
            asked[0] = true;
        });
        h.onEachTick(() -> {
            var move = spider.getMoveControl();
            if (asked[0] && move.getWantedX() == place.getX() && move.getWantedZ() == place.getZ())
                h.fail("The spider was turned to the place by the question");
        });
        h.runAfterDelay(60, h::succeed);
    }

    /** A zombie in a room of rock whose only way out is an open door, off the line to the place: it walks through, as zombies do, so it is a threat. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_foe_round", timeoutTicks = 100)
    public static void aZombieBehindAnOpenDoorIsAThreatToTheThings(GameTestHelper h) {
        BlockPos place = h.absolutePos(new BlockPos(3, 1, 3));
        floor(h);
        roomOfRock(h, 11, 3);
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.OPEN, true)
                .setValue(net.minecraft.world.level.block.DoorBlock.FACING, net.minecraft.core.Direction.WEST);
        h.setBlock(new BlockPos(9, 1, 2), door);
        h.setBlock(new BlockPos(9, 2, 2), door.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        var zombie = helmeted(h, net.minecraft.world.entity.EntityType.ZOMBIE, 11, 1, 4);
        h.runAfterDelay(10, () -> {
            h.assertTrue(zombie.onGround(), "The zombie has not landed");
            h.assertFalse(h.getLevel().clip(new net.minecraft.world.level.ClipContext(zombie.getEyePosition(), net.minecraft.world.phys.Vec3.atCenterOf(place).add(0, .5, 0),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, zombie)).getType() == net.minecraft.world.phys.HitResult.Type.MISS,
                    "The zombie sees the place, the test proves nothing");
            h.assertTrue(CompanionAgenda.reaches(h.getLevel(), zombie, place), "A zombie with an open door out was not counted");
            h.succeed();
        });
    }

    /** A slime shut in rock jumps all the time: in the air it is still shut in, and no tick of its jumping makes it a threat. */
    @GameTest(template = "tall_tree", batch = "agenda_recover_foe_round", timeoutTicks = 100)
    public static void aJumpingSlimeShutInRockIsNoThreat(GameTestHelper h) {
        BlockPos place = h.absolutePos(new BlockPos(3, 1, 3));
        floor(h);
        roomOfRock(h, 11, 3);
        var slime = helmeted(h, net.minecraft.world.entity.EntityType.SLIME, 11, 1, 3);
        slime.setSize(1, true);
        boolean[] aloft = {false};
        h.onEachTick(() -> {
            if (h.getTick() < 5) return;
            aloft[0] |= !slime.onGround();
            if (CompanionAgenda.reaches(h.getLevel(), slime, place)) h.fail("A slime shut in rock was counted at tick " + h.getTick() + (slime.onGround() ? " on the ground" : " in a jump"));
        });
        h.runAfterDelay(80, () -> {
            h.assertTrue(aloft[0], "The slime never jumped, the test proves nothing");
            h.succeed();
        });
    }

    /** Solid rock five by five around (x, z), six high from the floor, with a room three by three and two high inside. */
    private static void roomOfRock(GameTestHelper h, int x, int z) {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = -1; dy <= 4; dy++) h.setBlock(new BlockPos(x + dx, 1 + dy, z + dz), Blocks.STONE);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy <= 1; dy++) h.setBlock(new BlockPos(x + dx, 1 + dy, z + dz), Blocks.AIR);
    }

    /** Bare ground: the tree of the template is cleared, so the only thing a foe meets on its way is the wall. */
    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) { h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK); for (int y = 1; y <= 12; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR); }
    }

    /** A wall across the arena at x = 8 from z = 0 to {@code to}, four blocks high: what is behind it does not see the place. */
    private static void wall(GameTestHelper h, int to) {
        for (int y = 1; y <= 4; y++) for (int z = 0; z <= to; z++) h.setBlock(new BlockPos(8, y, z), Blocks.STONE);
    }

    private static void bareHandedAndTold(GameTestHelper h, ServerPlayer player, CompanionEntity c) {
        var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
        h.assertTrue(goal != null && goal.deathPlace() == null, "The try for the things was not made");
        h.assertTrue(c.autonomy().said().stream().noneMatch(line -> line.contains("Иду за своими вещами")), "He set out bare-handed: " + c.autonomy().said());
        h.assertTrue(c.autonomy().said().stream().anyMatch(line -> line.contains("мобы")), "The reason was not said: " + c.autonomy().said());
    }

    /** A zombie in a one-block shaft in solid stone: no sight of the outside, no way out. */
    private static void shutInRock(GameTestHelper h, int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = -1; dy <= 3; dy++) h.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.STONE);
        h.setBlock(new BlockPos(x, y, z), Blocks.AIR); h.setBlock(new BlockPos(x, y + 1, z), Blocks.AIR);
        helmetedZombie(h, x, y, z);
    }

    private static int belongingsOnGround(GameTestHelper h, UUID owner) {
        return h.getLevel().getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(ItemEntity.class),
                item -> item.getPersistentData().hasUUID("aicompanion:belongings") && item.getPersistentData().getUUID("aicompanion:belongings").equals(owner)).size();
    }

    /** No bench in the bag and no tree in reach: the mine goal stops at the first search that finds no tree and says so (about 600 ticks here; one more search for each part and each step took about 1700). */
    @GameTest(template = "tall_tree", batch = "agenda_no_wood", timeoutTicks = 1200)
    public static void aGoalWithNoBenchAndNoTreeStopsWithTheReason(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 1; y <= 40; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        c.setHealth(c.getMaxHealth());
        // The only tree is walled up in bedrock: he sees it and has no way to it.
        for (int x = 22; x <= 26; x++) for (int z = 22; z <= 26; z++) for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        for (int y = 2; y <= 4; y++) { h.setBlock(new BlockPos(24, y, 24), Blocks.OAK_LOG); h.setBlock(new BlockPos(24, y, 23), Blocks.AIR); }
        h.setBlock(new BlockPos(24, 5, 24), Blocks.OAK_LEAVES);
        var result = CompanionEvents.executeAction(player, "pursue_goal", "find_diamonds", 1);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.state() == CompanionAgenda.State.BLOCKED, "The goal did not stop by tick " + h.getTick() + ": " + (goal == null ? null : goal.state()));
            h.assertTrue(goal.reason().contains("дерев"), "Stopped for another reason: " + goal.reason());
        });
    }

    /** The iron lies below the reach of the ore search and the iron pickaxe is gone (a death): he digs down with the stone one to where the search sees it, instead of standing and stopping the goal. */
    @GameTest(template = "tall_tree", batch = "agenda_descend", timeoutTicks = 6000)
    public static void ironBelowTheOreSearchIsSoughtByDiggingDown(GameTestHelper h) {
        var player = survivalPlayer(h);
        var c = body(h, player);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 1; y <= 14; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int x = 15; x <= 17; x++) for (int z = 15; z <= 17; z++) h.setBlock(new BlockPos(x, 2, z), Blocks.IRON_ORE);
        BlockPos stand = h.absolutePos(new BlockPos(16, 15, 16));
        c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setHealth(c.getMaxHealth());
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE, 2)); c.setItem(1, new ItemStack(Items.COBBLESTONE, 40)); c.setItem(2, new ItemStack(Items.TORCH, 24));
        c.setItem(3, new ItemStack(Items.STONE_SWORD)); c.setItem(4, new ItemStack(Items.CRAFTING_TABLE)); c.setItem(5, new ItemStack(Items.STICK, 8));
        c.setItem(6, new ItemStack(Items.BREAD, 8)); c.setItem(7, new ItemStack(Items.COAL, 8));
        var result = CompanionEvents.executeAction(player, "pursue_goal", "find_diamonds", 1);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
        double[] lowest = {c.getY()};
        h.onEachTick(() -> lowest[0] = Math.min(lowest[0], c.getY()));
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.state() != CompanionAgenda.State.BLOCKED, "The goal stopped on the surface: " + (goal == null ? null : goal.reason()));
            h.assertTrue(lowest[0] <= stand.getY() - 6, "He did not go down: lowest " + lowest[0] + ", started at " + stand.getY());
        });
    }

    private static void start(GameTestHelper h, ServerPlayer player) {
        var result = CompanionEvents.executeAction(player, "pursue_goal", "gear_up", 1);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
    }

    /** His things at the death place, tagged as the owner's, as they fall from a dead body. */
    private static BlockPos lieAt(GameTestHelper h, ServerPlayer player) {
        BlockPos place = h.absolutePos(new BlockPos(3, 1, 3));
        ItemEntity item = new ItemEntity(h.getLevel(), place.getX() + .5, place.getY(), place.getZ() + .5, new ItemStack(Items.IRON_INGOT, 3));
        item.getPersistentData().putUUID("aicompanion:belongings", player.getUUID());
        h.getLevel().addFreshEntity(item);
        return place;
    }

    /** A helmeted zombie beside the place, so the sun does not take it before the try is made. */
    private static void guardWithAZombie(GameTestHelper h) { helmetedZombie(h, 4, 1, 3); }

    private static void helmetedZombie(GameTestHelper h, int x, int y, int z) { helmeted(h, net.minecraft.world.entity.EntityType.ZOMBIE, x, y, z); }

    private static <T extends net.minecraft.world.entity.Mob> T helmeted(GameTestHelper h, net.minecraft.world.entity.EntityType<T> type, int x, int y, int z) {
        var mob = h.spawn(type, x, y, z);
        mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        mob.setPersistenceRequired();
        return mob;
    }

    private static CompanionEntity body(GameTestHelper h, ServerPlayer player) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        player.teleportTo(c.getX() - 5, c.getY(), c.getZ() - 5);
        c.setOwnerId(player.getUUID()); c.setSearchRadius(16); c.setLifestyle(false, false);
        c.setDiamondMine(true);
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        return c;
    }

    private static ServerPlayer survivalPlayer(GameTestHelper h) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.setInvulnerable(true);
        return p;
    }
}
