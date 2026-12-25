package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;

/**
 * «Веди к адской крепости» over a sea of lava with no way round (ticket 261): a bridge of his own blocks, laid crouching, one before him at
 * a time, as a player lays it (CompanionCrossing, CompanionBridge). The sea lies from side to side of the arena at x 40, he comes from x 20.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionLavaSeaTests {
    private static final int START_X = 20, LINE = 64, SHORE = 40;

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1600)
    public static void aSeaTwelveBlocksWideIsBridged(GameTestHelper h) { bridged(h, 12); }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void aSeaThirtyBlocksWideIsBridged(GameTestHelper h) { bridged(h, 30); }

    private static void bridged(GameTestHelper h, int width) {
        CompanionEntity c = arena(h, width);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        long id = lead(h, c);
        watch(h, c, width);
        h.succeedWhen(() -> {
            arrived(h, c, id);
            h.assertTrue(laid(h, width) == width && c.work.items.countCarried(Items.COBBLESTONE) == 64 - width, "Laid " + laid(h, width) + ", left " + c.work.items.countCarried(Items.COBBLESTONE));
            h.assertTrue(c.getPose() == Pose.STANDING, "Still crouching on the ground");
        });
    }

    /** Five blocks for a sea of twelve: he digs what is short by the shore (here dirt, in the Nether netherrack), none of it from under the sea's edge, and goes over. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void whatIsShortForTheBridgeIsDugByTheShore(GameTestHelper h) {
        CompanionEntity c = arena(h, 12);
        for (int x = 26; x <= 33; x++) for (int z = LINE - 3; z <= LINE + 3; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.DIRT);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        long id = lead(h, c);
        watch(h, c, 12);
        h.succeedWhen(() -> {
            arrived(h, c, id);
            h.assertTrue(laid(h, 12) == 12, "Laid " + laid(h, 12));
            h.assertTrue(c.work.items.countCarried(Items.DIRT) <= 8, "Dug more than the bridge took: " + c.work.items.countCarried(Items.DIRT));
        });
    }

    /** A wall beside him by the shore and a floor that is no soil: what he is short of he cuts out of the wall. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void whatIsShortIsCutOutOfAWallByTheShore(GameTestHelper h) {
        CompanionEntity c = arena(h, 12);
        for (int x = 24; x <= 35; x++) for (int z = LINE + 5; z <= LINE + 6; z++) for (int y = 2; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        long id = lead(h, c);
        watch(h, c, 12);
        h.succeedWhen(() -> { arrived(h, c, id); h.assertTrue(laid(h, 12) == 12, "Laid " + laid(h, 12)); });
    }

    /** Something of his drops on the shore behind him: he goes for it and comes back to the bridge, the way not given up. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void aDropPickedUpOnTheWayDoesNotEndTheBridge(GameTestHelper h) {
        CompanionEntity c = arena(h, 20);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        long id = lead(h, c);
        watch(h, c, 20);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(laid(h, 20) >= 10, "Not out on the bridge yet: " + laid(h, 20)))
                .thenExecute(() -> c.dropHarvest(h.absolutePos(new BlockPos(SHORE - 30, 2, LINE + 10)), List.of(new ItemStack(Items.FLINT))))
                .thenWaitUntil(() -> { arrived(h, c, id); h.assertTrue(c.work.items.countCarried(Items.FLINT) == 1, "Left it lying"); }).thenSucceed();
    }

    /** No blocks and nothing to dig: he stops at the shore and says how many are short, nothing laid. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void withNothingToLayOrDigHeSaysHowManyAreShort(GameTestHelper h) {
        CompanionEntity c = arena(h, 12);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        long id = lead(h, c);
        watch(h, c, 12);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(!result.success() && result.message().contains("лава") && result.message().contains("на мост не хватает блоков: ещё 7"), result.message());
            h.assertTrue(laid(h, 12) == 0, "Half a bridge: " + laid(h, 12));
        });
    }

    /** «Стой» in the middle: he stands there, safe; «продолжай»: on from there over what he laid. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void toldToStopOnTheBridgeHeStandsAndGoesOnWhenTold(GameTestHelper h) {
        CompanionEntity c = arena(h, 20);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        lead(h, c);
        watch(h, c, 20);
        BlockPos[] stood = {null};
        long[] id = {0};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(laid(h, 20) >= 9, "Not in the middle yet: " + laid(h, 20)))
                .thenExecute(() -> { CompanionEvents.executeAction(owner(h, c), "wait", "", 0); stood[0] = c.blockPosition(); })
                .thenExecuteAfter(100, () -> {
                    h.assertTrue(!c.isWorking() && c.blockPosition().distManhattan(stood[0]) <= 1, "Did not stay: " + c.blockPosition() + " " + c.getLastTaskResult());
                    h.assertTrue(laid(h, 20) <= 11, "Laid on after «стой»: " + laid(h, 20));
                    var on = CompanionEvents.executeAction(owner(h, c), "goal_resume", "", 0);
                    h.assertTrue(on.success() && c.isWorking(), "Did not go on: " + on.message());
                    id[0] = c.activeWorkId();
                }).thenWaitUntil(() -> { arrived(h, c, id[0]); h.assertTrue(laid(h, 20) == 20, "Laid " + laid(h, 20)); }).thenSucceed();
    }

    /** The world loaded anew in the middle of the bridge, the way put aside: he is where he was, and «продолжай» takes him on. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void theWorldLoadedAnewOnTheBridgeHeGoesOnWhenTold(GameTestHelper h) {
        CompanionEntity c = arena(h, 20);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        lead(h, c);
        CompanionEntity[] again = {null};
        long[] id = {0};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(laid(h, 20) >= 9, "Not in the middle yet: " + laid(h, 20)))
                .thenExecute(() -> {
                    var player = owner(h, c);
                    CompanionEvents.executeAction(player, "wait", "", 0);
                    var saved = c.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                    var sites = c.work.course.sites.arena;
                    c.discard();
                    again[0] = AICompanionMod.COMPANION.get().create(h.getLevel());
                    again[0].load(saved);
                    h.getLevel().addFreshEntity(again[0]);
                    again[0].work.course.sites.arena = sites;
                    CompanionEvents.getOwnedCompanion(player);
                    h.onEachTick(() -> {
                        h.assertTrue(again[0].isAlive() && !again[0].isInLava() && !again[0].isOnFire(), "Burns after the load");
                        player.teleportTo(again[0].getX() - 2, again[0].getY(), again[0].getZ());
                    });
                }).thenExecuteAfter(40, () -> {
                    var on = CompanionEvents.executeAction(owner(h, again[0]), "goal_resume", "", 0);
                    h.assertTrue(on.success() && again[0].isWorking(), "Did not go on: " + on.message());
                    id[0] = again[0].activeWorkId();
                }).thenWaitUntil(() -> { arrived(h, again[0], id[0]); h.assertTrue(laid(h, 20) == 20, "Laid " + laid(h, 20)); }).thenSucceed();
    }

    /** A blow on the bridge throws him off it, as it would a player: he gets out of the lava and goes on, never left standing in it. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void struckOffTheBridgeHeDoesNotStayInTheLava(GameTestHelper h) {
        CompanionEntity c = arena(h, 20);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        // Dressed for the Nether: bare, the burning that follows kills him now and then, as it would a player.
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        lead(h, c);
        int[] burnt = {0};
        h.onEachTick(() -> {
            burnt[0] = c.isInLava() ? burnt[0] + 1 : 0;
            h.assertTrue(c.isAlive() && burnt[0] < 60, "Stays in the lava at " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString());
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(laid(h, 20) >= 8 && c.onGround(), "Not in the middle yet: " + laid(h, 20)))
                .thenExecute(() -> {
                    var type = h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.MOB_ATTACK);
                    h.assertTrue(c.hurt(new DamageSource(type, c.position().add(0, 0, -3)), 1), "Not hurt");
                    c.setDeltaMovement(0, .35, .2);
                })
                .thenWaitUntil(() -> h.assertTrue(c.isInLava(), "The blow did not throw him off: " + c.position()))
                .thenWaitUntil(() -> h.assertTrue(!c.isInLava() && !c.isOnFire() && c.onGround(), "Not out of it: " + c.position() + " " + c.getHealth())).thenSucceed();
    }

    /** His legs stopped again and again on the bridge (a new search, a drop, an order): he stays on it every time and gets over. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void hisLegsStoppedOnTheBridgeHeDoesNotStepOff(GameTestHelper h) {
        CompanionEntity c = arena(h, 20);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        long id = lead(h, c);
        watch(h, c, 20);
        h.onEachTick(() -> { if (c.isCrouching() && h.getTick() % 23 == 0) c.getNavigation().stop(); });
        h.succeedWhen(() -> { arrived(h, c, id); h.assertTrue(laid(h, 20) == 20, "Laid " + laid(h, 20)); });
    }

    /** A ghast over the sea: off the bridge, back to the shore; the sky clear again, on over the bridge. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void aGhastDrivesHimOffTheBridgeTillItIsGone(GameTestHelper h) {
        CompanionEntity c = arena(h, 20);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        long id = lead(h, c);
        watch(h, c, 20);
        Ghast[] ghast = {null};
        long[] seen = {0};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(laid(h, 20) >= 8, "Not in the middle yet: " + laid(h, 20)))
                .thenExecute(() -> { ghast[0] = h.spawn(EntityType.GHAST, SHORE + 24, 10, LINE + 6); ghast[0].setNoAi(true); seen[0] = h.getTick(); })
                .thenWaitUntil(() -> h.assertTrue(x(h, c) < SHORE && c.isWorking(), "Still on the bridge: " + x(h, c)))
                .thenExecute(() -> { h.assertTrue(h.getTick() - seen[0] < 400, "Off the bridge too late: " + (h.getTick() - seen[0])); ghast[0].discard(); })
                .thenWaitUntil(() -> { arrived(h, c, id); h.assertTrue(laid(h, 20) == 20, "Laid " + laid(h, 20)); }).thenSucceed();
    }

    /** A rock with sheer sides eight high: he cuts stairs down inside it, no fall deeper than one he may take, none of his blocks spent. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void offARockWithSheerSidesHeCutsStairsDown(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        for (int x = START_X - 6; x <= START_X + 14; x++) for (int z = LINE - 8; z <= LINE + 8; z++) for (int y = 2; y <= 9; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        c.moveTo(c.getX(), c.getY() + 8, c.getZ());
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        long id = lead(h, c);
        double[] top = {c.getY()};
        h.onEachTick(() -> {
            if (c.onGround()) top[0] = c.getY();
            h.assertTrue(top[0] - c.getY() <= CompanionMoves.LAND_DROP + .01, "Fell off the rock: " + c.position());
        });
        h.succeedWhen(() -> arrived(h, c, id));
    }

    /** A rock wider than a leg of the way, lava all over its top and no floor in it: he tunnels on through it, a leg at a time. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void aRockWiderThanALegIsTunnelledThrough(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        rock(h, 30, 84);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        long id = lead(h, c);
        h.succeedWhen(() -> arrived(h, c, id));
    }

    /** What drops behind him in the tunnel he goes for, and on with the same way: none of it counts against the way. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void dropsPickedUpInTheTunnelDoNotEndTheWay(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        rock(h, 30, 60);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        long id = lead(h, c);
        int[] dropped = {0};
        h.onEachTick(() -> {
            // Given up, he walked back out of the rock to try the way from somewhere else.
            h.assertTrue(dropped[0] == 0 || x(h, c) > 30, "Gave the way up and went back: " + x(h, c));
            // Again and again, each time he is back at the face: something falls far behind him, and he goes for it.
            if (dropped[0] < 10 && x(h, c) >= (dropped[0] == 0 ? 44 : 42) && c.isWorking()
                    && h.getLevel().getEntitiesOfClass(ItemEntity.class, c.getBoundingBox().inflate(20), item -> item.getItem().is(Items.FLINT)).isEmpty()) {
                dropped[0]++;
                c.dropHarvest(h.absolutePos(new BlockPos(36, 2, LINE)), List.of(new ItemStack(Items.FLINT)));
            }
        });
        h.succeedWhen(() -> arrived(h, c, id));
    }

    /** The way back to the shore he dug from is gone when the dig ends: the way on is asked from where he is, at once. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 4000)
    public static void theShoreCutOffBehindHisDiggingHeSetsOutFromWhereHeIs(GameTestHelper h) {
        CompanionEntity c = arena(h, 12);
        for (int x = 24; x <= 35; x++) for (int z = LINE + 14; z <= LINE + 15; z++) for (int y = 2; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        lead(h, c);
        watch(h, c, 12);
        BlockPos[] shore = {null};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(c.getLastTaskResult().contains("Накопаю"), "No dig: " + c.getLastTaskResult()))
                .thenExecute(() -> shore[0] = c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)))
                .thenWaitUntil(() -> h.assertTrue(c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).distSqr(shore[0]) > 36, "Still by the shore"))
                .thenExecute(() -> { h.setBlock(shore[0], Blocks.BEDROCK); h.setBlock(shore[0].above(), Blocks.BEDROCK); })
                // Far less than the minute and a quarter he would stand trying to get back.
                .thenExecuteAfter(600, () -> h.assertTrue(laid(h, 12) > 0, "Still not on his way: " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString() + " " + c.getLastTaskResult()))
                .thenSucceed();
    }

    /** The shore stands over the sea: he digs one layer of it and no pit under it, and says what is still short. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void theDigByTheSeaGoesOneLayerDeepAndNoMore(GameTestHelper h) {
        CompanionEntity c = arena(h, 12);
        for (int x = 1; x < 127; x++) for (int z = 1; z < 127; z++) for (int y = 2; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), x >= SHORE && x < SHORE + 12 ? Blocks.LAVA : Blocks.STONE);
        for (int x = 26; x <= 27; x++) for (int z = LINE + 3; z <= LINE + 4; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
        c.moveTo(c.getX(), c.getY() + 2, c.getZ());
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        long id = lead(h, c);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, c, id);
            h.assertTrue(!result.success() && result.message().contains("на мост не хватает блоков"), result.message());
            int under = 0;
            for (int x = 26; x <= 27; x++) for (int z = LINE + 3; z <= LINE + 4; z++) for (int y = 1; y <= 2; y++) if (h.getBlockState(new BlockPos(x, y, z)).is(Blocks.DIRT)) under++;
            h.assertTrue(under == 8, "Dug under the shore: " + (8 - under));
        });
    }

    /** A sea whose far shore is past the end of the walk: he digs for what he sees of it, not stacks of it that wear his pickaxe out. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void heDigsForTheSeaHeSeesAndNoMore(GameTestHelper h) { digsForTheSea(h, 4); }

    /** The same over lava one block deep: the floor under it is taken for no far shore, and he digs for all he sees. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void aFloorUnderTheLavaIsNoFarShore(GameTestHelper h) { digsForTheSea(h, 1); }

    private static void digsForTheSea(GameTestHelper h, int deep) {
        CompanionEntity c = arena(h, 126 - SHORE);
        for (int x = 1; x < 127; x++) for (int z = 1; z < 127; z++) for (int y = 2; y <= deep; y++) h.setBlock(new BlockPos(x, y, z), x >= SHORE ? Blocks.LAVA : Blocks.STONE);
        for (int x = 26; x <= 37; x++) for (int z = LINE - 8; z <= LINE + 8; z++) h.setBlock(new BlockPos(x, deep, z), Blocks.DIRT);
        c.moveTo(c.getX(), c.getY() + deep - 1, c.getZ());
        lead(h, c);
        h.succeedWhen(() -> {
            String said = c.getLastTaskResult();
            h.assertTrue(said.contains("Накопаю"), "No dig: " + said);
            int blocks = Integer.parseInt(said.replaceAll("\\D", ""));
            h.assertTrue(blocks >= 40 && blocks <= 90, "Sets out to dig " + blocks);
        });
    }

    /** In the Nether he asks for the blocks at narrow lava and does not go looking over all the netherrack for them in one tick. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void inTheNetherHeAsksForTheBlocksOfANarrowBridge(GameTestHelper h) {
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos at = new BlockPos(7208, 100, 7208);
        nether.getChunk(at);
        for (int x = -4; x <= 6; x++) for (int z = -4; z <= 4; z++) for (int y = -1; y <= 2; y++)
            nether.setBlockAndUpdate(at.offset(x, y, z), (y >= 0 ? Blocks.AIR : x == 2 ? Blocks.LAVA : Blocks.NETHERRACK).defaultBlockState());
        CompanionEntity c = AICompanionMod.COMPANION.get().create(nether);
        c.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.teleportTo(nether, at.getX() + 5.5, at.getY(), at.getZ() + .5, 0, 0);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        nether.addFreshEntity(c);
        c.setSearchRadius(16);
        boolean dug = CompanionLava.digsPlugs(c, player);
        String line = CompanionLava.noWayLine(c, player);
        c.discard();
        h.getLevel().getServer().getPlayerList().remove(player);
        h.assertTrue(!dug && line.equals(CompanionLava.NO_WAY_LAVA), "Digs in the Nether: " + dug + ", " + line);
        h.succeed();
    }

    /** «Стой» on a walk led by the compass: the way waits for «продолжай», and his own deeds go on meanwhile. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1200)
    public static void aWayPutAsideDoesNotHoldHisDeeds(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        ServerPlayer player = owner(h, c);
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "east", 100).success(), "Not accepted");
        h.runAfterDelay(40, () -> {
            CompanionEvents.executeAction(player, "wait", "", 0);
            CompanionEvents.executeAction(player, "follow", "", 0);
        });
        h.runAfterDelay(100, () -> {
            h.assertTrue(c.parked.hasRest(), "The way is gone");
            h.assertTrue(CompanionActivityOffers.free(player, c, 64), "A way put aside holds his deeds");
            var on = CompanionEvents.executeAction(player, "goal_resume", "", 0);
            h.assertTrue(on.success() && c.isWorking(), "Did not go on: " + on.message());
            h.succeed();
        });
    }

    /** A pickaxe at its last tenth and no way but through the Nether's own stone: that goes by hand, the pickaxe is kept. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void withAPickaxeAtItsEndHeBreaksNetherrackByHand(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        rock(h, 30, 84, Blocks.NETHERRACK);
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        int worn = pick.getMaxDamage() - pick.getMaxDamage() / 10;
        pick.setDamageValue(worn);
        c.setItem(0, pick);
        lead(h, c);
        boolean[] said = {false};
        h.onEachTick(() -> said[0] |= c.getLastTaskResult().contains("Кирка на исходе, дальше пробиваюсь руками."));
        h.succeedWhen(() -> {
            h.assertTrue(x(h, c) >= 36 && said[0], "Not into the rock by hand: " + x(h, c) + " " + c.getLastTaskResult());
            ItemStack now = c.getMainHandItem().is(Items.IRON_PICKAXE) ? c.getMainHandItem() : c.getItem(0);
            h.assertTrue(now.is(Items.IRON_PICKAXE) && now.getDamageValue() == worn, "The last tenth worn: " + now + " " + now.getDamageValue());
        });
    }

    /** His bridge broken behind him and too few blocks to patch it: he says how many are short at once, and keeps what he has. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1200)
    public static void hisBridgeBrokenBehindHimHeSaysHowManyAreShort(GameTestHelper h) {
        CompanionEntity c = arena(h, 20);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        long id = lead(h, c);
        watch(h, c, 20);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(laid(h, 20) >= 12, "Not in the middle yet: " + laid(h, 20)))
                .thenExecute(() -> {
                    c.setItem(0, new ItemStack(Items.COBBLESTONE, 1));
                    for (int x = SHORE + 3; x <= SHORE + 4; x++) for (int z = LINE - 12; z <= LINE + 12; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.LAVA);
                })
                .thenWaitUntil(() -> {
                    CompanionActionResult result = finished(h, c, id);
                    h.assertTrue(!result.success() && result.message().contains("на мост не хватает блоков: ещё "), result.message());
                    h.assertTrue(c.work.items.countCarried(Items.COBBLESTONE) == 1, "Spent his last block on a bridge he cannot patch");
                }).thenSucceed();
    }

    /** «Стой» and «продолжай» on the bridge: he still knows where the shore is, and a ghast drives him back to it. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2000)
    public static void toldToGoOnOnTheBridgeAGhastStillDrivesHimOff(GameTestHelper h) {
        CompanionEntity c = arena(h, 20);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        lead(h, c);
        watch(h, c, 20);
        long[] seen = {0};
        h.startSequence().thenWaitUntil(() -> h.assertTrue(laid(h, 20) >= 8, "Not in the middle yet: " + laid(h, 20)))
                .thenExecute(() -> CompanionEvents.executeAction(owner(h, c), "wait", "", 0))
                .thenExecuteAfter(40, () -> {
                    h.assertTrue(CompanionEvents.executeAction(owner(h, c), "goal_resume", "", 0).success(), "Did not go on");
                    h.spawn(EntityType.GHAST, SHORE + 24, 10, LINE + 6).setNoAi(true);
                    seen[0] = h.getTick();
                })
                .thenWaitUntil(() -> h.assertTrue(x(h, c) < SHORE && c.isWorking(), "Still on the bridge: " + x(h, c)))
                .thenExecute(() -> h.assertTrue(h.getTick() - seen[0] < 400, "Off the bridge too late: " + (h.getTick() - seen[0])))
                .thenSucceed();
    }

    /** Shot at by a ghast with a wall to hide behind by the shore: he stays behind it, not walked back out under fire; the ghast gone, on. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 3000)
    public static void behindAWallFromAGhastHeIsNotWalkedBackUnderFire(GameTestHelper h) {
        CompanionEntity c = arena(h, 20);
        // The crossing's own walk back is what is looked at: the sword he goes for the ghast with is another matter.
        c.goalSelector.removeAllGoals(goal -> goal instanceof CompanionCombat.PlayerPaceAttackGoal);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        long id = lead(h, c);
        Ghast[] ghast = {null};
        int[] charge = {0}, shots = {0}, behind = {0};
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive() && !c.isInLava(), "Dead or in the lava at " + x(h, c));
            if (ghast[0] == null || !ghast[0].isAlive()) return;
            boolean sees = ghast[0].hasLineOfSight(c);
            h.assertTrue(behind[0] == 0 || !sees, "Walked out from behind the wall " + (h.getTick() - behind[0]) + " ticks on, at " + x(h, c) + ", shot " + shots[0]);
            if (behind[0] == 0 && shots[0] > 0 && !sees && x(h, c) < SHORE - 7) behind[0] = (int) h.getTick();
            // As the game's own ghast shoots (Ghast.GhastShootFireballGoal), from where it hangs, once he is off the bridge.
            if (shots[0] == 0 && x(h, c) >= SHORE) return;
            if (!sees) { charge[0] = Math.max(0, charge[0] - 1); return; }
            if (++charge[0] < 20) return;
            charge[0] = -40;
            shots[0]++;
            Vec3 from = new Vec3(ghast[0].getX(), ghast[0].getY(.5) + .5, ghast[0].getZ());
            LargeFireball ball = new LargeFireball(h.getLevel(), ghast[0], c.position().add(0, c.getBbHeight() / 2, 0).subtract(from).normalize(), 1);
            ball.setPos(from);
            h.getLevel().addFreshEntity(ball);
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(laid(h, 20) >= 8, "Not in the middle yet: " + laid(h, 20)))
                .thenExecute(() -> {
                    for (int z = LINE - 4; z <= LINE + 4; z++) for (int y = 2; y <= 6; y++) h.setBlock(new BlockPos(SHORE - 8, y, z), Blocks.BEDROCK);
                    ghast[0] = h.spawn(EntityType.GHAST, SHORE + 24, 10, LINE + 6);
                    ghast[0].setNoAi(true);
                })
                .thenWaitUntil(() -> h.assertTrue(behind[0] > 0, "Not behind the wall: " + x(h, c) + ", shot " + shots[0]))
                .thenExecuteAfter(600, () -> ghast[0].discard())
                .thenWaitUntil(() -> {
                    // Not «unhurt»: the first fireballs found him on the shore.
                    CompanionActionResult result = finished(h, c, id);
                    h.assertTrue(result.success() && result.message().contains("крепость") && x(h, c) >= 80, result.message() + " " + x(h, c));
                }).thenSucceed();
    }

    /** A pickaxe at its last tenth and a fresh one in the bag: the fresh one is taken for the Nether's own stone, his hands are not used. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 800)
    public static void aWornPickaxeWithAFreshOneInTheBagTakesTheFreshOne(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        rock(h, 30, 84, Blocks.BLACKSTONE);
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        int worn = pick.getMaxDamage() - pick.getMaxDamage() / 10;
        pick.setDamageValue(worn);
        c.setItem(0, pick);
        c.setItem(1, new ItemStack(Items.STONE_PICKAXE));
        lead(h, c);
        h.succeedWhen(() -> {
            h.assertTrue(x(h, c) >= 34, "Not into the rock yet: " + x(h, c) + " " + c.getLastTaskResult());
            int iron = 0, stone = 0;
            for (ItemStack stack : List.of(c.getMainHandItem(), c.getItem(0), c.getItem(1), c.getItem(2), c.getItem(3))) {
                if (stack.is(Items.IRON_PICKAXE)) iron = stack.getDamageValue();
                if (stack.is(Items.STONE_PICKAXE)) stone = stack.getDamageValue();
            }
            h.assertTrue(iron == worn && stone > 0, "Iron " + iron + " of " + worn + ", stone " + stone);
        });
    }

    /** A step down under one side of him, lava level with the floor he stands on under the other: he does not take that step. */
    @GameTest(template = "large_search", skyAccess = true)
    public static void lavaLevelWithTheFloorBesideAStepDownHoldsHim(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        h.setBlock(new BlockPos(START_X + 1, 1, LINE + 1), Blocks.AIR);
        BlockPos from = h.absolutePos(new BlockPos(START_X, 2, LINE));
        c.moveTo(from.getX() + .7, from.getY(), from.getZ() + 1);
        Vec3 step = new Vec3(.6, 0, 0);
        h.setBlock(new BlockPos(START_X + 1, 1, LINE), Blocks.AIR);
        h.assertTrue(CompanionLava.heldAtEdge(c, step).x == step.x, "Held at a plain step down");
        h.setBlock(new BlockPos(START_X + 1, 1, LINE), Blocks.LAVA);
        h.assertTrue(CompanionLava.heldAtEdge(c, step).x == 0, "Steps down into the lava");
        h.succeed();
    }

    /** In the air after a hop by a wall on his bridge: the top of the wall, over his feet, is no floor, and he does not slide off along it. */
    @GameTest(template = "large_search", skyAccess = true)
    public static void theTopOfAWallBesideHisBridgeIsNoFloorInAHop(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        for (int x = START_X; x <= START_X + 1; x++) h.setBlock(new BlockPos(x, 1, LINE + 1), Blocks.LAVA);
        h.setBlock(new BlockPos(START_X, 2, LINE + 1), Blocks.STONE);
        BlockPos from = h.absolutePos(new BlockPos(START_X, 2, LINE));
        c.moveTo(from.getX() + 1, from.getY() + .5, from.getZ() + .7);
        c.setOnGround(false);
        Vec3 held = CompanionLava.heldAtEdge(c, new Vec3(0, -.1, .6));
        h.assertTrue(held.z == 0, "Slides off his bridge along the wall: " + held);
        h.succeed();
    }

    /** A vine up a wall is a way on foot, and none over a sea: called off halfway up it he would slide down into the lava. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 400)
    public static void aWayOverTheSeaDoesNotGoUpAVine(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        for (int x = START_X + 4; x <= START_X + 5; x++) for (int z = 1; z < 127; z++) for (int y = 2; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        for (int y = 2; y <= 4; y++) h.setBlock(new BlockPos(START_X + 3, y, LINE), Blocks.VINE.defaultBlockState().setValue(VineBlock.EAST, true));
        Set<BlockPos> top = Set.of(h.absolutePos(new BlockPos(START_X + 4, 5, LINE)));
        var nav = (CompanionNavigation) c.getNavigation();
        boolean[] walks = {false};
        h.succeedWhen(() -> {
            if (!walks[0]) {
                var walk = nav.search(top, 0);
                h.assertTrue(walk != CompanionNavigation.BUSY && walk != null, "Still searching on foot");
                h.assertTrue(walk.canReach(), "The vine is no way at all: the scene proves nothing");
                walks[0] = true;
            }
            var over = nav.cross(top, false);
            h.assertTrue(over != null && over.state() != CompanionSearch.State.RUNNING, "Still searching over the sea");
            h.assertTrue(!over.reached(), "Goes up the vine");
        });
    }

    /**
     * The blocks asked for a sea wider than he looks, or running into ground not loaded: for all he looks over, 128 past the end of the leg.
     * The count is asked directly, the arena being too small for such a sea: high in the air, nothing under any column of the way.
     */
    @GameTest(template = "large_search", skyAccess = true)
    public static void aSeaWiderThanHeLooksIsCountedAsFarAsHeLooks(GameTestHelper h) throws Exception {
        CompanionEntity c = arena(h, 0);
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "walk_heading", "east", 300).success(), "Not accepted");
        BlockPos end = h.absolutePos(new BlockPos(START_X, 40, LINE));
        var crossing = c.work.course.crossing;
        var way = CompanionCrossing.class.getDeclaredField("way");
        way.setAccessible(true);
        way.set(crossing, new Path(List.of(new Node(end.getX(), end.getY(), end.getZ())), end, true));
        var sea = CompanionCrossing.class.getDeclaredMethod("sea", ServerLevel.class);
        sea.setAccessible(true);
        int counted = (int) sea.invoke(crossing, h.getLevel());
        h.assertTrue(counted == 128, "Counted " + counted);
        h.succeed();
    }

    /** Lava over a rock from {@code from} to {@code to} across the whole arena, four high: no floor in it, none on it. */
    private static void rock(GameTestHelper h, int from, int to) { rock(h, from, to, Blocks.STONE); }

    private static void rock(GameTestHelper h, int from, int to, Block stone) {
        for (int x = from; x <= to; x++) for (int z = 0; z < 128; z++) {
            for (int y = 2; y <= 5; y++) h.setBlock(new BlockPos(x, y, z), z == 0 || z == 127 ? Blocks.BEDROCK : stone);
            h.setBlock(new BlockPos(x, 6, z), x == from || x == to || z == 0 || z == 127 ? Blocks.BEDROCK : Blocks.LAVA);
        }
    }

    /** No tick in the lava or on fire, one block of the bridge at a time, and laid crouching. */
    private static void watch(GameTestHelper h, CompanionEntity c, int width) {
        int[] before = {0};
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive() && !c.isInLava() && !c.isOnFire(), "Burns at " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString());
            int now = laid(h, width);
            h.assertTrue(now - before[0] <= 1, "Laid at once: " + (now - before[0]));
            h.assertTrue(now == before[0] || c.isCrouching(), "Laid standing up");
            before[0] = now;
        });
    }

    /** The blocks of his bridge: what lies on the straight way where there was lava. */
    private static int laid(GameTestHelper h, int width) {
        int n = 0;
        for (int x = SHORE; x < SHORE + width; x++) for (int z = LINE - 12; z <= LINE + 12; z++) {
            Block block = h.getBlockState(new BlockPos(x, 1, z)).getBlock();
            if (block == Blocks.COBBLESTONE || block == Blocks.DIRT) n++;
        }
        return n;
    }

    private static double x(GameTestHelper h, CompanionEntity c) { return c.getX() - h.absolutePos(BlockPos.ZERO).getX(); }

    private static void arrived(GameTestHelper h, CompanionEntity c, long id) {
        CompanionActionResult result = finished(h, c, id);
        h.assertTrue(result.success() && result.message().contains("Пришли") && result.message().contains("крепость"), result.message() + " at " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString());
        h.assertTrue(x(h, c) >= 80 && c.getHealth() == c.getMaxHealth(), "Not by the piece, or hurt: " + x(h, c) + ", " + c.getHealth() + " " + result.message() + " z " + (c.blockPosition().getZ() - h.absolutePos(BlockPos.ZERO).getZ()) + " y " + (c.blockPosition().getY() - h.absolutePos(BlockPos.ZERO).getY()));
    }

    /** A stone floor over bedrock with a bedrock border, the sea from side to side {@code width} blocks wide, the fortress past it. */
    private static CompanionEntity arena(GameTestHelper h, int width) {
        for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            boolean border = x == 0 || x == 127 || z == 0 || z == 127;
            h.setBlock(new BlockPos(x, 1, z), border ? Blocks.BEDROCK : x >= SHORE && x < SHORE + width ? Blocks.LAVA : Blocks.STONE);
            if (border) for (int y = 2; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), START_X, 2, LINE);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(START_X - 3, 2, LINE));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(60);
        c.work.course.sites.arena = List.of(BoundingBox.fromCorners(h.absolutePos(new BlockPos(90, 2, LINE - 3)), h.absolutePos(new BlockPos(96, 9, LINE + 3))));
        return c;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }

    /** The order, with the player two blocks behind him all the way, on the bridge too. */
    private static long lead(GameTestHelper h, CompanionEntity c) {
        ServerPlayer player = owner(h, c);
        var accepted = CompanionEvents.executeAction(player, "walk_heading", "fortress", 0);
        h.assertTrue(accepted.success(), "Not accepted: " + accepted.message());
        h.onEachTick(() -> { if (!c.isRemoved()) player.teleportTo(c.getX() - 2, c.getY(), c.getZ()); });
        return c.activeWorkId();
    }

    private static CompanionActionResult finished(GameTestHelper h, CompanionEntity c, long id) {
        CompanionActionResult result = c.workResult(id);
        h.assertTrue(result != null && !c.isWorking(), "Still walking: " + c.getLastTaskResult() + " at " + c.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString());
        return result;
    }
}
