package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaBelongings;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Which mobs near his things keep a bare-handed companion from them after a death, and which are shut off. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAgendaFoeTests {
    private CompanionAgendaFoeTests() { }

    @AfterBatch(batch = "agenda_foe_dead") public static void afterDead(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_foe_far") public static void afterFar(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_foe_shun") public static void after_shun(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_foe_shun_open") public static void after_shun_open(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_foe_rule") public static void afterRule(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }
    @AfterBatch(batch = "agenda_foe_many") public static void afterMany(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /**
     * The real death: everything he carries, the sword too, falls where he dies, and the one who comes back has nothing in his hands. A zombie
     * shut in rock nine blocks away neither sees the place nor has a way to it, so it is no reason to leave his things lying.
     */
    @GameTest(template = "tall_tree", batch = "agenda_foe_dead", timeoutTicks = 1500)
    public static void aMobShutInRockDoesNotKeepHimFromHisThingsAfterARealDeath(GameTestHelper h) {
        var player = CompanionAgendaDeathTests.survivalPlayer(h);
        var c = CompanionAgendaDeathTests.body(h, player);
        c.setItem(0, new ItemStack(Items.IRON_SWORD)); c.setItem(1, new ItemStack(Items.IRON_PICKAXE)); c.setItem(2, new ItemStack(Items.IRON_INGOT, 3));
        c.setHealth(c.getMaxHealth());
        roomOfRock(h, 26, 16);
        mob(h, EntityType.ZOMBIE, 26, 1, 16);
        CompanionAgendaDeathTests.start(h, player);
        UUID oldId = c.getUUID();
        c.hurt(h.getLevel().damageSources().genericKill(), Float.MAX_VALUE);
        h.assertTrue(!c.isAlive() && belongingsOnGround(h, player.getUUID()) >= 3, "The death did not drop his things: " + belongingsOnGround(h, player.getUUID()));
        h.succeedWhen(() -> {
            var back = CompanionEvents.getOwnedCompanion(player);
            h.assertTrue(back != null && !back.getUUID().equals(oldId), "He did not come back");
            h.assertTrue(back.autonomy().said().stream().noneMatch(line -> line.contains("мобы")), "A mob in the rock kept him from his things: " + back.autonomy().said());
            h.assertTrue(back.autonomy().said().stream().anyMatch(line -> line.contains("Иду за своими вещами")), "He did not set out: " + back.autonomy().said());
            h.assertTrue(belongingsOnGround(h, player.getUUID()) == 0, "His things are still on the ground");
            h.assertTrue(back.hasAnyMatching(stack -> stack.is(Items.IRON_SWORD)) || back.getMainHandItem().is(Items.IRON_SWORD), "The sword is not back with him");
        });
    }

    /** A zombie in the open nine blocks from the place sees it and walks to it: bare-handed he does not go. */
    @GameTest(template = "tall_tree", batch = "agenda_foe_far", timeoutTicks = 600)
    public static void withoutAWeaponHeDoesNotGoForThingsAZombieInTheOpenWouldReach(GameTestHelper h) {
        var player = CompanionAgendaDeathTests.survivalPlayer(h);
        var c = CompanionAgendaDeathTests.body(h, player);
        c.setHealth(c.getMaxHealth());
        BlockPos place = h.absolutePos(new BlockPos(16, 1, 8));
        ItemEntity item = new ItemEntity(h.getLevel(), place.getX() + .5, place.getY(), place.getZ() + .5, new ItemStack(Items.IRON_INGOT, 3));
        item.getPersistentData().putUUID("aicompanion:belongings", player.getUUID());
        h.getLevel().addFreshEntity(item);
        mob(h, EntityType.ZOMBIE, 25, 1, 8);
        CompanionAgendaDeathTests.start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.deathPlace() == null, "The try for the things was not made");
            h.assertTrue(c.autonomy().said().stream().noneMatch(line -> line.contains("Иду за своими вещами")), "He set out bare-handed: " + c.autonomy().said());
            h.assertTrue(c.autonomy().said().stream().anyMatch(line -> line.contains("мобы")), "The reason was not said: " + c.autonomy().said());
        });
    }

    /** A shut-off mob beside the things neither keeps him from them nor makes the mine shun its end, as one that reaches them does. */
    @GameTest(template = "tall_tree", batch = "agenda_foe_shun", timeoutTicks = 600)
    public static void aMobShutInRockDoesNotMakeTheMineShunItsEnd(GameTestHelper h) { mineAfterADeath(h, true); }

    @GameTest(template = "tall_tree", batch = "agenda_foe_shun_open", timeoutTicks = 600)
    public static void aMobAtTheThingsMakesTheMineShunItsEnd(GameTestHelper h) { mineAfterADeath(h, false); }

    /** The mine's entrance is far above the death place, so the place counts as deep in it. */
    private static void mineAfterADeath(GameTestHelper h, boolean sealed) {
        var player = CompanionAgendaDeathTests.survivalPlayer(h);
        var c = CompanionAgendaDeathTests.body(h, player);
        c.setHealth(c.getMaxHealth());
        BlockPos place = h.absolutePos(new BlockPos(16, 1, 8));
        ItemEntity item = new ItemEntity(h.getLevel(), place.getX() + .5, place.getY(), place.getZ() + .5, new ItemStack(Items.IRON_INGOT, 3));
        item.getPersistentData().putUUID("aicompanion:belongings", player.getUUID());
        h.getLevel().addFreshEntity(item);
        if (sealed) roomOfRock(h, 26, 8);
        mob(h, EntityType.ZOMBIE, sealed ? 26 : 25, 1, 8);
        BlockPos entrance = place.above(24);
        c.mineSite().start(entrance, Direction.NORTH);
        BlockPos stand = entrance.north().below();
        c.mineSite().reached(stand);
        CompanionAgendaDeathTests.start(h, player);
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.deathPlace() == null, "The try for the things was not made");
            h.assertTrue(c.mineSite().shunned(stand) != sealed, sealed ? "The mine's end was shunned for a mob shut in rock" : "The mine's end was not shunned");
        });
    }

    // The rule itself from here on: no player, so nobody draws a mob out of its place.

    @GameTest(template = "tall_tree", batch = "agenda_foe_rule", timeoutTicks = 100)
    public static void aZombieBehindAWallWithAWayRoundIsAThreatToTheThings(GameTestHelper h) { behindAWall(h, EntityType.ZOMBIE); }

    /** The way round is longer than a skeleton's follow range (16): it is still a way. */
    @GameTest(template = "tall_tree", batch = "agenda_foe_rule", timeoutTicks = 100)
    public static void aSkeletonWithAWayRoundLongerThanItsFollowRangeIsAThreat(GameTestHelper h) { behindAWall(h, EntityType.SKELETON); }

    @GameTest(template = "tall_tree", batch = "agenda_foe_rule", timeoutTicks = 100)
    public static void aCreeperWithAWayRoundTheWallIsAThreatToTheThings(GameTestHelper h) { behindAWall(h, EntityType.CREEPER); }

    /** The way round is longer than the finder follows: that is not «no way». */
    @GameTest(template = "tall_tree", batch = "agenda_foe_rule", timeoutTicks = 100)
    public static void aZombieWithAWayRoundTooLongToFollowIsAThreat(GameTestHelper h) {
        floor(h);
        wall(h, 29);
        hidden(h, mob(h, EntityType.ZOMBIE, 11, 1, 3), true);
    }

    /** A pen with no roof and no way out but over its wall: a zombie is shut in, a spider climbs. */
    @GameTest(template = "tall_tree", batch = "agenda_foe_rule", timeoutTicks = 100)
    public static void aSpiderThatCanClimbToTheThingsIsAThreat(GameTestHelper h) {
        floor(h);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (Math.abs(dx) == 2 || Math.abs(dz) == 2)
            for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(11 + dx, y, 3 + dz), Blocks.STONE);
        var zombie = mob(h, EntityType.ZOMBIE, 12, 1, 3);
        h.runAfterDelay(9, () -> h.assertFalse(CompanionAgendaBelongings.threaten(h.getLevel(), List.of(zombie), place(h)), "A zombie walled off was counted"));
        hidden(h, mob(h, EntityType.SPIDER, 10, 1, 3), true);
    }

    /** A drowned in a sealed pocket of water is as shut in as a zombie in a dry room. */
    @GameTest(template = "tall_tree", batch = "agenda_foe_rule", timeoutTicks = 100)
    public static void aDrownedInASealedPocketOfWaterIsNoThreat(GameTestHelper h) {
        floor(h);
        roomOfRock(h, 11, 3);
        for (int x = 10; x <= 12; x++) for (int z = 2; z <= 4; z++) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        hidden(h, mob(h, EntityType.DROWNED, 11, 1, 3), false);
    }

    @GameTest(template = "tall_tree", batch = "agenda_foe_rule", timeoutTicks = 100)
    public static void aCreeperShutInRockIsNoThreat(GameTestHelper h) {
        floor(h);
        roomOfRock(h, 11, 3);
        hidden(h, mob(h, EntityType.CREEPER, 11, 1, 3), false);
    }

    /** A hole one block high at its eyes: no way through it, but it sees the place. */
    @GameTest(template = "tall_tree", batch = "agenda_foe_rule", timeoutTicks = 100)
    public static void aSkeletonThatSeesTheThingsThroughAWindowIsAThreat(GameTestHelper h) {
        floor(h);
        roomOfRock(h, 11, 3);
        h.setBlock(new BlockPos(9, 2, 3), Blocks.AIR);
        var skeleton = mob(h, EntityType.SKELETON, 10, 1, 3);
        h.runAfterDelay(10, () -> {
            h.assertTrue(CompanionAgendaBelongings.threaten(h.getLevel(), List.of(skeleton), place(h)), "A skeleton at a window facing the things was not counted");
            h.succeed();
        });
    }

    /** The only way out of its room is an open door, off the line to the place: it walks through, as zombies do. */
    @GameTest(template = "tall_tree", batch = "agenda_foe_rule", timeoutTicks = 100)
    public static void aZombieBehindAnOpenDoorIsAThreatToTheThings(GameTestHelper h) {
        floor(h);
        roomOfRock(h, 11, 3);
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.OPEN, true).setValue(DoorBlock.FACING, Direction.WEST);
        h.setBlock(new BlockPos(9, 1, 2), door);
        h.setBlock(new BlockPos(9, 2, 2), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        hidden(h, mob(h, EntityType.ZOMBIE, 11, 1, 4), true);
    }

    /** The same way out, flooded: water does not shut a zombie in. */
    @GameTest(template = "tall_tree", batch = "agenda_foe_rule", timeoutTicks = 100)
    public static void aZombieWithAWayThroughWaterIsAThreatToTheThings(GameTestHelper h) {
        floor(h);
        roomOfRock(h, 11, 3);
        for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(9, y, 2), Blocks.WATER);
        hidden(h, mob(h, EntityType.ZOMBIE, 11, 1, 4), true);
    }

    /** One that swims is not judged by a walk, whatever shuts it off from the floor. */
    @GameTest(template = "tall_tree", batch = "agenda_foe_rule", timeoutTicks = 100)
    public static void aGuardianInAPoolIsAThreatToTheThings(GameTestHelper h) {
        floor(h);
        roomOfRock(h, 11, 3);
        for (int x = 10; x <= 12; x++) for (int z = 2; z <= 4; z++) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        hidden(h, mob(h, EntityType.GUARDIAN, 11, 1, 3), true);
    }

    /** He died in a jump or a fall: the things lie on the ground under the place, and a walk to them is a walk. */
    @GameTest(template = "tall_tree", batch = "agenda_foe_rule", timeoutTicks = 100)
    public static void aDeathInTheAirIsJudgedWhereTheThingsFall(GameTestHelper h) {
        floor(h);
        wall(h, 12);
        var zombie = mob(h, EntityType.ZOMBIE, 11, 1, 3);
        h.runAfterDelay(10, () -> {
            h.assertTrue(CompanionAgendaBelongings.threaten(h.getLevel(), List.of(zombie), place(h).above(3)), "A death above the ground hid the way to the things");
            h.succeed();
        });
    }

    /**
     * A spider in a closed room of rock is no threat, and asking whether it is one does not send it anywhere: a wall climber's own navigation
     * remembers the place it was asked a path to and turns the spider to it on every tick.
     */
    @GameTest(template = "tall_tree", batch = "agenda_foe_rule", timeoutTicks = 100)
    public static void aSpiderInARoomOfRockIsNoThreatAndIsNotSentToThePlace(GameTestHelper h) {
        BlockPos place = place(h);
        floor(h);
        roomOfRock(h, 11, 3);
        var spider = mob(h, EntityType.SPIDER, 11, 1, 3);
        boolean[] asked = {false};
        h.runAfterDelay(10, () -> {
            h.assertFalse(CompanionAgendaBelongings.threaten(h.getLevel(), List.of(spider), place), "A spider shut in rock was counted");
            asked[0] = true;
        });
        h.onEachTick(() -> {
            var move = spider.getMoveControl();
            if (asked[0] && move.getWantedX() == place.getX() && move.getWantedZ() == place.getZ()) h.fail("The spider was turned to the place by the question");
        });
        h.runAfterDelay(60, h::succeed);
    }

    /** A slime shut in rock jumps all the time: in the air it is still shut in. */
    @GameTest(template = "tall_tree", batch = "agenda_foe_rule", timeoutTicks = 100)
    public static void aJumpingSlimeShutInRockIsNoThreat(GameTestHelper h) {
        floor(h);
        roomOfRock(h, 11, 3);
        var slime = mob(h, EntityType.SLIME, 11, 1, 3);
        slime.setSize(1, true);
        boolean[] aloft = {false};
        h.onEachTick(() -> {
            if (h.getTick() < 5) return;
            aloft[0] |= !slime.onGround();
            if (CompanionAgendaBelongings.threaten(h.getLevel(), List.of(slime), place(h))) h.fail("A slime shut in rock was counted at tick " + h.getTick());
        });
        h.runAfterDelay(80, () -> {
            h.assertTrue(aloft[0], "The slime never jumped, the test proves nothing");
            h.succeed();
        });
    }

    /** Forty zombies shut in small rooms of rock all round the place: none is a threat, and asking is cheap. */
    @GameTest(template = "tall_tree", batch = "agenda_foe_many", timeoutTicks = 100)
    public static void manyMobsShutInRockAreNoThreat(GameTestHelper h) {
        floor(h);
        List<Mob> foes = new ArrayList<>();
        for (int i = 0; i < 7; i++) for (int j = 0; j < 7; j++) {
            if (i >= 2 && i <= 4 && j >= 2 && j <= 4) continue;
            int x = 4 + i * 4, z = 4 + j * 4;
            for (int y = 1; y <= 3; y++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                h.setBlock(new BlockPos(x + dx, y, z + dz), dx == 0 && dz == 0 && y < 3 ? Blocks.AIR : Blocks.STONE);
            foes.add(mob(h, EntityType.ZOMBIE, x, 1, z));
        }
        h.runAfterDelay(10, () -> {
            BlockPos place = h.absolutePos(new BlockPos(16, 1, 16));
            h.assertFalse(measured(h, "40 shut in", foes, place), "Mobs shut in rock were counted");
            h.succeed();
        });
    }

    /**
     * The worst case for the search: forty zombies in the open and the things shut off from all of them. The cells allowed run out, and
     * what cannot be told counts as a threat.
     */
    @GameTest(template = "tall_tree", batch = "agenda_foe_many", timeoutTicks = 100)
    public static void whenTheSearchRunsOutTheMobsCount(GameTestHelper h) {
        floor(h);
        roomOfRock(h, 4, 4);
        List<Mob> foes = new ArrayList<>();
        for (int i = 0; i < 40; i++) foes.add(mob(h, EntityType.ZOMBIE, 12 + i % 8 * 2, 1, 12 + i / 8 * 2));
        h.runAfterDelay(10, () -> {
            h.assertTrue(measured(h, "40 in the open", foes, h.absolutePos(new BlockPos(4, 1, 4))), "A search cut short was taken for no way");
            h.succeed();
        });
    }

    /** The question thirty times over, the first one cold; the times go to the log. */
    private static boolean measured(GameTestHelper h, String what, List<Mob> foes, BlockPos place) {
        boolean threat = false;
        long first = 0, worst = 0, sum = 0;
        for (int i = 0; i <= 30; i++) {
            long from = System.nanoTime();
            threat = CompanionAgendaBelongings.threaten(h.getLevel(), foes, place);
            long took = System.nanoTime() - from;
            if (i == 0) { first = took; continue; }
            sum += took; worst = Math.max(worst, took);
        }
        org.slf4j.LoggerFactory.getLogger("foe-cost").info("FOE_COST {}: first {} ms, then mean {} ms, worst {} ms", what, first / 1e6, sum / 30e6, worst / 1e6);
        return threat;
    }

    private static void behindAWall(GameTestHelper h, EntityType<? extends Mob> type) {
        floor(h);
        wall(h, 12);
        hidden(h, mob(h, type, 11, 1, 3), true);
    }

    /** After the mob has landed: it does not see the place, and the rule answers as expected. */
    private static void hidden(GameTestHelper h, Mob mob, boolean threat) {
        h.runAfterDelay(10, () -> {
            h.assertTrue(h.getLevel().clip(new ClipContext(mob.getEyePosition(), Vec3.atCenterOf(place(h)).add(0, .5, 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob)).getType() != HitResult.Type.MISS, "The mob sees the place, the test proves nothing");
            h.assertTrue(CompanionAgendaBelongings.threaten(h.getLevel(), List.of(mob), place(h)) == threat,
                    threat ? "A mob with a way to the things was not counted" : "A mob shut in rock was counted");
            h.succeed();
        });
    }

    private static BlockPos place(GameTestHelper h) { return h.absolutePos(new BlockPos(3, 1, 3)); }

    /** A helmeted mob, so the sun does not take it. */
    private static <T extends Mob> T mob(GameTestHelper h, EntityType<T> type, int x, int y, int z) {
        var mob = h.spawn(type, x, y, z);
        mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        mob.setPersistenceRequired();
        return mob;
    }

    /** Solid rock five by five around (x, z), six high from the floor, with a room three by three and two high inside. */
    private static void roomOfRock(GameTestHelper h, int x, int z) {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = -1; dy <= 4; dy++) h.setBlock(new BlockPos(x + dx, 1 + dy, z + dz), Blocks.STONE);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy <= 1; dy++) h.setBlock(new BlockPos(x + dx, 1 + dy, z + dz), Blocks.AIR);
    }

    /** Bare ground: the tree of the template is cleared. */
    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) { h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK); for (int y = 1; y <= 12; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR); }
    }

    /** A wall across the arena at x = 8 from z = 0 to {@code to}, four blocks high: what is behind it does not see the place. */
    private static void wall(GameTestHelper h, int to) {
        for (int y = 1; y <= 4; y++) for (int z = 0; z <= to; z++) h.setBlock(new BlockPos(8, y, z), Blocks.STONE);
    }

    private static int belongingsOnGround(GameTestHelper h, UUID owner) {
        return h.getLevel().getEntities(EntityTypeTest.forClass(ItemEntity.class),
                item -> item.getPersistentData().hasUUID("aicompanion:belongings") && item.getPersistentData().getUUID("aicompanion:belongings").equals(owner)).size();
    }
}
