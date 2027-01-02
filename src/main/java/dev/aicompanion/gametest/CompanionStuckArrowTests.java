package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.levelgen.feature.EndPodiumFeature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import java.util.Optional;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.SpectralArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Arrows stuck in a block (ticket 267): «собери стрелы» takes them as a player would, and his own misses he picks up himself. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionStuckArrowTests {
    private static final Function<Item, String> RU = item -> item == Items.ARROW ? "Стрела" : item == Items.SPECTRAL_ARROW ? "Спектральная стрела"
            : item == Items.TIPPED_ARROW ? "Стрела с эффектом" : new ItemStack(item).getHoverName().getString();

    @AfterBatch(batch = "stuck_arrows_sits") public static void afterSits(ServerLevel level) { for (EnderDragon dragon : level.getDragons()) dragon.discard(); }

    /** The words for it, with and without a number; a word that only looks like it stays what it was. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theWordsForArrows(GameTestHelper h) {
        for (String phrase : List.of("собери стрелы", "Олег, подбери стрелы", "подними стрелы", "собери все стрелы", "собери свои стрелы", "стрелы собери", "собери мои стрелы, пожалуйста"))
            h.assertTrue("companion work pick_up 64 minecraft:arrow".equals(route(phrase)), phrase + " -> " + route(phrase));
        for (String phrase : List.of("собери 5 стрел", "подбери 5 стрел", "подними 5 стрел"))
            h.assertTrue("companion work pick_up 5 minecraft:arrow".equals(route(phrase)), phrase + " -> " + route(phrase));
        for (String phrase : List.of("не собирай стрелы", "сделай 16 стрел", "собери стрелы из сундука", "принеси стрелы", "собери дрова", "собери урожай", "собери стрелка"))
            h.assertTrue(route(phrase) == null || !route(phrase).startsWith("companion work pick_up"), phrase + " -> " + route(phrase));
        h.succeed();
    }

    /** His own, the player's, an arrow lying as an item, a spectral one and a tipped one: all in the bag, each its own kind, none doubled on any tick. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void theOrderTakesHisArrowsAndThePlayers(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        ServerPlayer player = player(h, c);
        ItemStack tipped = PotionContents.createItemStack(Items.TIPPED_ARROW, Potions.POISON);
        List<AbstractArrow> arrows = List.of(arrow(h, 12, 8, c, new ItemStack(Items.ARROW)), arrow(h, 12, 11, player, new ItemStack(Items.ARROW)),
                spectral(h, 8, 13, player), arrow(h, 13, 5, c, tipped.copy()));
        h.startSequence().thenIdle(20).thenExecute(() -> {
            item(h, 9, 4, Items.ARROW, 2);
            var result = CompanionEvents.executeAction(player, "pick_up", "minecraft:arrow", 64);
            h.assertTrue(result.success(), "Refused: " + result.message());
            h.onEachTick(() -> h.assertTrue(bag(c) + lying(h) + (int) arrows.stream().filter(a -> !a.isRemoved()).count() == 6,
                    "Arrows lost or doubled: bag " + bag(c) + ", lying " + lying(h)));
        }).thenWaitUntil(() -> h.assertTrue(arrows.stream().allMatch(Entity::isRemoved) && bag(c) == 6 && c.workPhase().isEmpty(),
                "Bag " + bag(c) + ", phase " + c.workPhase() + ", " + c.getLastTaskResult())).thenExecute(() -> {
            h.assertTrue(count(c, Items.SPECTRAL_ARROW) == 1 && count(c, Items.ARROW) == 4, "Kinds: " + count(c, Items.ARROW));
            h.assertTrue(stack(c, Items.TIPPED_ARROW).getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.POISON), "The potion is gone");
            h.assertTrue(c.getLastTaskResult().contains("Подобрал"), "No report: " + c.getLastTaskResult());
        }).thenSucceed();
    }

    /** «Собери 2 стрелы» of four: two taken, two left. */
    @GameTest(template = "large_search", timeoutTicks = 500)
    public static void aNumberIsKept(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        List<AbstractArrow> arrows = new ArrayList<>();
        for (int z = 5; z <= 11; z += 2) arrows.add(arrow(h, 12, z, player(h, c), new ItemStack(Items.ARROW)));
        h.startSequence().thenIdle(20).thenExecute(() -> h.assertTrue(CompanionEvents.executeAction(player(h, c), "pick_up", "minecraft:arrow", 2).success(), "Refused"))
                .thenWaitUntil(() -> h.assertTrue(c.workPhase().isEmpty() && bag(c) == 2, "Bag " + bag(c) + " " + c.getLastTaskResult()))
                .thenIdle(40).thenExecute(() -> h.assertTrue(bag(c) == 2 && arrows.stream().filter(a -> !a.isRemoved()).count() == 2, "Bag " + bag(c)))
                .thenSucceed();
    }

    /** A skeleton's arrow and one of an Infinity bow are nobody's to take, and one in flight is not caught. */
    @GameTest(template = "large_search", timeoutTicks = 500)
    public static void whatNoPlayerCouldTakeStaysLying(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        AbstractArrow skeletons = arrow(h, 10, 8, null, new ItemStack(Items.ARROW));
        skeletons.pickup = AbstractArrow.Pickup.DISALLOWED;
        AbstractArrow infinity = arrow(h, 8, 10, c, new ItemStack(Items.ARROW));
        infinity.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        AbstractArrow flying = arrow(h, 8, 6, c, new ItemStack(Items.ARROW));
        flying.setNoGravity(true);
        flying.setDeltaMovement(Vec3.ZERO);
        flying.setPos(flying.getX(), flying.getY() + .6, flying.getZ());
        AbstractArrow mine = arrow(h, 13, 8, c, new ItemStack(Items.ARROW));
        h.startSequence().thenIdle(20).thenExecute(() -> CompanionEvents.executeAction(player(h, c), "pick_up", "minecraft:arrow", 64))
                .thenWaitUntil(() -> h.assertTrue(mine.isRemoved() && c.workPhase().isEmpty(), "Bag " + bag(c) + " " + c.getLastTaskResult()))
                .thenIdle(20).thenExecute(() -> h.assertTrue(bag(c) == 1 && !skeletons.isRemoved() && !infinity.isRemoved() && !flying.isRemoved(), "Taken: bag " + bag(c)))
                .thenSucceed();
    }

    /** A full bag: the arrow is named, stays where it is, and the answer says why. */
    @GameTest(template = "large_search", timeoutTicks = 300)
    public static void aFullBagIsSaid(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        AbstractArrow arrow = arrow(h, 12, 8, c, new ItemStack(Items.ARROW));
        h.startSequence().thenIdle(20).thenExecute(() -> {
            var result = CompanionEvents.executeAction(player(h, c), "pick_up", "minecraft:arrow", 64);
            h.assertTrue(!result.success() && result.message().contains("сумка полна"), "Answer: " + result.message());
        }).thenIdle(40).thenExecute(() -> h.assertTrue(!arrow.isRemoved(), "Taken into a full bag")).thenSucceed();
    }

    /** «Стой» on the way: the arrow not reached yet stays in the world, he does not go on by himself, and asking again takes it once. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void stopHalfWayLosesNothing(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        AbstractArrow near = arrow(h, 10, 8, c, new ItemStack(Items.ARROW)), far = arrow(h, 15, 8, c, new ItemStack(Items.ARROW));
        h.startSequence().thenIdle(20).thenExecute(() -> CompanionEvents.executeAction(player(h, c), "pick_up", "minecraft:arrow", 64))
                .thenWaitUntil(() -> h.assertTrue(near.isRemoved(), "The near one not taken: " + c.workPhase()))
                // Walking to the far one for a while, so that the walk has its own clock running when it is broken off.
                .thenIdle(8).thenExecute(() -> CompanionEvents.executeAction(player(h, c), "stop", "", 1))
                .thenIdle(80).thenExecute(() -> {
                    h.assertTrue(!far.isRemoved() && bag(c) == 1, "Went on after «стоп»: bag " + bag(c));
                    CompanionEvents.executeAction(player(h, c), "pick_up", "minecraft:arrow", 64);
                }).thenWaitUntil(() -> h.assertTrue(far.isRemoved() && bag(c) == 2 && c.workPhase().isEmpty(), "Bag " + bag(c)))
                .thenSucceed();
    }

    /** One high in a pillar and no way up: the order ends with an honest word instead of waiting on it. */
    @GameTest(template = "large_search", timeoutTicks = 500)
    public static void anArrowOutOfReachDoesNotHoldTheOrder(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        for (int y = 1; y <= 7; y++) h.setBlock(new BlockPos(14, y, 8), Blocks.OBSIDIAN);
        AbstractArrow high = arrow(h, new Vec3(13.6, 6.5, 8.5), new Vec3(1, 0, 0), c, new ItemStack(Items.ARROW));
        h.startSequence().thenIdle(20).thenExecute(() -> CompanionEvents.executeAction(player(h, c), "pick_up", "minecraft:arrow", 64))
                .thenWaitUntil(() -> h.assertTrue(c.workPhase().isEmpty() && c.getLastTaskResult().contains("Не достал"), c.workPhase() + " " + c.getLastTaskResult()))
                .thenExecute(() -> h.assertTrue(!high.isRemoved() && bag(c) == 0, "Taken from seven blocks below"))
                .thenSucceed();
    }

    /** Following and nothing to fight: his own misses he takes by himself, the player's arrow he leaves. */
    @GameTest(template = "large_search", timeoutTicks = 500)
    public static void afterTheFightHePicksUpHisOwn(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        c.setFollowing(true);
        AbstractArrow mine = arrow(h, 13, 8, c, new ItemStack(Items.ARROW)), theirs = arrow(h, 13, 11, player(h, c), new ItemStack(Items.ARROW));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(mine.isRemoved() && bag(c) == 1, "Not taken: bag " + bag(c)))
                .thenIdle(60).thenExecute(() -> h.assertTrue(!theirs.isRemoved() && bag(c) == 1, "The player's arrow taken unasked"))
                .thenSucceed();
    }

    /** Guard of the rule: told to wait, or with the ground pickup switched off, he does not walk after arrows. */
    @GameTest(template = "large_search", timeoutTicks = 300)
    public static void toldToWaitHeStays(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        CompanionEvents.executeAction(player(h, c), "stop", "", 1);
        AbstractArrow mine = arrow(h, 13, 8, c, new ItemStack(Items.ARROW));
        h.runAtTickTime(150, () -> h.succeedIf(() -> h.assertTrue(!mine.isRemoved(), "Walked off after «стоп»")));
    }

    @GameTest(template = "large_search", timeoutTicks = 300)
    public static void switchedOffHeLeavesThem(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        c.setPickUpNearby(false, 8);
        c.setFollowing(true);
        AbstractArrow mine = arrow(h, 13, 8, c, new ItemStack(Items.ARROW));
        h.runAtTickTime(150, () -> h.succeedIf(() -> h.assertTrue(!mine.isRemoved(), "Picked up with the pickup off")));
    }

    /** Few arrows left and the dragon far overhead: he picks up his misses before shooting on. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "stuck_arrows_dragon")
    public static void shortOfArrowsAtTheDragonHePicksUpHisMisses(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 5; y <= 36; y++) h.setBlock(new BlockPos(x, y, z), y == 5 ? Blocks.END_STONE : Blocks.AIR);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 6, 4);
        own(h, c, 13, 6, 4);
        c.setItem(0, new ItemStack(Items.BOW));
        c.setItem(1, new ItemStack(Items.ARROW, 2));
        List<AbstractArrow> misses = new ArrayList<>();
        for (int x = 19; x <= 23; x += 2) misses.add(arrow(h, new Vec3(x + .5, 7, 4.5), new Vec3(0, -1, 0), c, new ItemStack(Items.ARROW)));
        EnderDragon dragon = EntityType.ENDER_DRAGON.create(h.getLevel());
        Vec3 at = h.absoluteVec(new Vec3(16.5, 30, 28.5));
        dragon.moveTo(at.x, at.y, at.z, 0, 0);
        h.startSequence().thenIdle(20).thenExecute(() -> h.getLevel().addFreshEntity(dragon))
                .thenWaitUntil(() -> h.assertTrue(misses.stream().allMatch(Entity::isRemoved), "Misses still lie, bag " + bag(c)))
                .thenExecute(dragon::discard).thenSucceed();
    }

    /** A shot in the middle of the order is not counted against what he picked up. */
    @GameTest(template = "large_search", timeoutTicks = 600, batch = "stuck_arrows_shot")
    public static void aShotOnTheWayDoesNotSpoilTheCount(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.BOW));
        c.setItem(1, new ItemStack(Items.ARROW, 10));
        AbstractArrow far = arrow(h, 16, 8, player(h, c), new ItemStack(Items.ARROW));
        var husk = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(8, 1, 18));
        husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
        husk.setHealth(200);
        h.startSequence().thenIdle(20).thenExecute(() -> {
            CompanionEvents.executeAction(player(h, c), "pick_up", "minecraft:arrow", 1);
            c.setTarget(husk);
        }).thenWaitUntil(() -> h.assertTrue(count(c, Items.ARROW) <= 8, "No shot yet"))
                .thenExecute(() -> { husk.discard(); c.setTarget(null); })
                .thenWaitUntil(() -> h.assertTrue(far.isRemoved() && c.workPhase().isEmpty(), "Bag " + bag(c) + " " + c.getLastTaskResult()))
                .thenExecute(() -> h.assertTrue(c.getLastTaskResult().contains("(1 шт.)"), "Report: " + c.getLastTaskResult()))
                .thenSucceed();
    }

    /** The bag filled on the way: the report says why the rest stayed. */
    @GameTest(template = "large_search", timeoutTicks = 500)
    public static void aBagFilledOnTheWayIsSaid(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        c.setItem(0, new ItemStack(Items.ARROW, 63));
        AbstractArrow one = arrow(h, 11, 8, player(h, c), new ItemStack(Items.ARROW)), two = arrow(h, 14, 8, player(h, c), new ItemStack(Items.ARROW));
        h.startSequence().thenIdle(20).thenExecute(() -> CompanionEvents.executeAction(player(h, c), "pick_up", "minecraft:arrow", 64))
                .thenWaitUntil(() -> h.assertTrue(one.isRemoved() && c.workPhase().isEmpty(), "Bag " + bag(c) + " " + c.getLastTaskResult()))
                .thenExecute(() -> h.assertTrue(!two.isRemoved() && c.getLastTaskResult().contains("сумка полна"), "Report: " + c.getLastTaskResult()))
                .thenSucceed();
    }

    /** Only a skeleton's arrow about: the reason is named, not «nothing lies here». */
    @GameTest(template = "large_search", timeoutTicks = 200)
    public static void whyASkeletonsArrowStaysIsSaid(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        arrow(h, 12, 8, null, new ItemStack(Items.ARROW)).pickup = AbstractArrow.Pickup.DISALLOWED;
        h.startSequence().thenIdle(20).thenExecute(() -> {
            var result = CompanionEvents.executeAction(player(h, c), "pick_up", "minecraft:arrow", 64);
            h.assertTrue(!result.success() && result.message().contains("игра поднять не даёт"), "Answer: " + result.message());
        }).thenSucceed();
    }

    /** The player left through a portal while he was after his arrows: he goes after the player. */
    @GameTest(template = "large_search", timeoutTicks = 300, batch = "stuck_arrows_portal")
    public static void thePlayerThroughAPortalComesBeforeArrows(GameTestHelper h) {
        arena(h);
        for (int x = 1; x <= 4; x++) for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(x, y, 3), Blocks.OBSIDIAN);
        for (int x = 2; x <= 3; x++) for (int y = 2; y <= 4; y++) h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, 3)), Blocks.NETHER_PORTAL.defaultBlockState(), 18);
        for (int x = 2; x <= 3; x++) h.setBlock(new BlockPos(x, 1, 4), Blocks.OBSIDIAN);
        CompanionEntity c = spawn(h);
        ServerPlayer player = player(h, c);
        BlockPos by = h.absolutePos(new BlockPos(3, 1, 6)), portal = h.absolutePos(new BlockPos(3, 2, 3));
        player.teleportTo(by.getX() + .5, by.getY(), by.getZ() + .5);
        List<AbstractArrow> mine = new ArrayList<>();
        for (int z = 7; z <= 9; z++) mine.add(arrow(h, 16, z, c, new ItemStack(Items.ARROW)));
        double[] from = new double[1];
        h.startSequence().thenIdle(2).thenExecute(() -> c.setFollowing(true))
                .thenWaitUntil(() -> h.assertTrue(c.getX() > h.absoluteVec(new Vec3(10, 1, 8)).x, "Not on the way to the arrows"))
                .thenExecute(() -> {
                    from[0] = c.position().distanceTo(Vec3.atBottomCenterOf(portal));
                    ServerLevel nether = h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER);
                    player.teleportTo(nether, by.getX() + .5, 100, by.getZ() + .5, 0, 0);
                }).thenIdle(25).thenExecute(() -> {
                    double now = c.position().distanceTo(Vec3.atBottomCenterOf(portal));
                    int lie = (int) mine.stream().filter(one -> !one.isRemoved()).count();
                    player.teleportTo(h.getLevel(), by.getX() + .5, by.getY(), by.getZ() + .5, 0, 0);
                    h.assertTrue(now < from[0] - 1 && lie == 3, "To the portal " + from[0] + " -> " + now + ", arrows lie " + lie);
                }).thenSucceed();
    }

    /** The dragon sits down while he is after his arrows: the sword first. */
    @GameTest(template = "tall_tree", timeoutTicks = 700, batch = "stuck_arrows_sits")
    public static void theSittingDragonComesBeforeArrows(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < 32; y++) h.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.END_STONE : Blocks.AIR);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 9, 1, 3);
        own(h, c, 20, 1, 8);
        player(h, c).setInvulnerable(true);
        c.setItem(0, new ItemStack(Items.IRON_SWORD));
        c.setFollowing(true);
        List<AbstractArrow> mine = new ArrayList<>();
        for (int z = 2; z <= 4; z++) mine.add(arrow(h, 1, z, c, new ItemStack(Items.ARROW)));
        ServerLevel level = h.getLevel();
        BlockPos origin = h.absolutePos(new BlockPos(16, 1, 16));
        EnderDragon dragon = EntityType.ENDER_DRAGON.create(level);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(c.getX() < h.absoluteVec(new Vec3(8, 1, 3)).x, "Not on the way to the arrows"))
                .thenExecute(() -> {
            // The player beyond the 20 blocks in which a sitting dragon turns its head to one, and its scan started anew each tick so that it
            // neither turns nor tries to take off: every run is the same walk.
            Vec3 off = h.absoluteVec(new Vec3(30.5, 1, 1.5));
            player(h, c).teleportTo(off.x, off.y, off.z);
            new EndPodiumFeature(false).place(new FeaturePlaceContext<>(Optional.empty(), level, level.getChunkSource().getGenerator(), level.random, origin, NoneFeatureConfiguration.INSTANCE));
            dragon.setFightOrigin(origin);
            dragon.moveTo(origin.getX() + .5, origin.getY() + 4, origin.getZ() + .5, 140, 0);
            dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_SCANNING);
            level.addFreshEntity(dragon);
            h.onEachTick(() -> {
                dragon.getPhaseManager().getPhase(EnderDragonPhase.SITTING_SCANNING).begin();
                if (dragon.getPhaseManager().getCurrentPhase().getPhase() != EnderDragonPhase.SITTING_SCANNING) dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_SCANNING);
            });
        }).thenWaitUntil(() -> h.assertTrue(dragon.getHealth() < dragon.getMaxHealth(), "No blow yet, arrows lie " + mine.stream().filter(one -> !one.isRemoved()).count()
                + "; he at " + c.position().subtract(h.absoluteVec(Vec3.ZERO)) + ", health " + c.getHealth() + ", " + c.getActivityForAi() + "; the dragon's yaw " + dragon.getYRot()))
                .thenExecute(() -> {
                    long lie = mine.stream().filter(one -> !one.isRemoved()).count();
                    dragon.discard();
                    h.assertTrue(lie == 3, "Arrows first: " + lie + " left");
                }).thenSucceed();
    }

    /** A miss walled in: by himself he neither digs to it nor hangs about the wall; asked, he may dig as to anything else. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void aWallIsNotDugForAMiss(GameTestHelper h) {
        arena(h);
        List<BlockPos> wall = new ArrayList<>();
        for (int x = 12; x <= 16; x++) for (int z = 6; z <= 10; z++) for (int y = 1; y <= 3; y++)
            if (x == 12 || x == 16 || z == 6 || z == 10) wall.add(new BlockPos(x, y, z));
        wall.forEach(pos -> h.setBlock(pos, Blocks.DIRT));
        CompanionEntity c = spawn(h);
        c.setFollowing(true);
        AbstractArrow mine = arrow(h, 14, 8, c, new ItemStack(Items.ARROW));
        h.runAtTickTime(200, () -> {
            h.assertTrue(wall.stream().allMatch(pos -> h.getBlockState(pos).is(Blocks.DIRT)), "The wall was dug");
            h.assertTrue(!mine.isRemoved(), "Taken through the wall");
            // Following keeps a few blocks off and drifts in them; the pen's near side is six from the player.
            h.assertTrue(c.distanceTo(player(h, c)) < 6, "Not with the player: " + c.distanceTo(player(h, c)));
            h.succeed();
        });
    }

    /** Asked for the guitar on the way to his misses, he does not go on for them. */
    @GameTest(template = "large_search", timeoutTicks = 300, batch = "stuck_arrows_song")
    public static void theGuitarIsNotLeftForArrows(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        c.setFollowing(true);
        List<AbstractArrow> mine = new ArrayList<>();
        for (int z = 7; z <= 9; z++) mine.add(arrow(h, 16, z, c, new ItemStack(Items.ARROW)));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(c.getX() > h.absoluteVec(new Vec3(10, 1, 8)).x, "Not on the way to the arrows"))
                .thenExecute(() -> {
                    var result = CompanionEvents.executeAction(player(h, c), "campfire_song", "", 1);
                    h.assertTrue(result.success() && c.campfire().active(), "No guitar: " + result.message());
                }).thenIdle(100).thenExecute(() -> h.assertTrue(mine.stream().noneMatch(Entity::isRemoved) && c.campfire().active(), "Left the guitar for an arrow"))
                .thenSucceed();
    }

    /** «За мной» sends him to the player, not first to the arrows. */
    @GameTest(template = "large_search", timeoutTicks = 300)
    public static void toldToFollowHeComesFirst(GameTestHelper h) {
        arena(h);
        CompanionEntity c = spawn(h);
        AbstractArrow mine = arrow(h, 14, 8, c, new ItemStack(Items.ARROW));
        h.startSequence().thenIdle(20).thenExecute(() -> CompanionEvents.executeAction(player(h, c), "follow", "", 1))
                .thenIdle(100).thenExecute(() -> h.assertTrue(!mine.isRemoved(), "Went to the arrow first")).thenSucceed();
    }

    private static String route(String phrase) { return CompanionLocalCommands.route(phrase, "Олег", RU); }

    private static void arena(GameTestHelper h) {
        for (int x = 0; x < 24; x++) for (int z = 0; z < 24; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
    }

    /** Staying where he is, so only an order (or the test's own follow) moves him; a small radius keeps other scenes' arrows out. */
    private static CompanionEntity spawn(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        own(h, c, 6, 1, 8);
        c.setFollowing(false);
        c.setPickUpNearby(true, 9);
        return c;
    }

    private static void own(GameTestHelper h, CompanionEntity c, int x, int y, int z) {
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(x, y, z));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        // With nothing to do beside the player he strolls up to eight blocks from them: out of reach of the arrows, or farther than a scene allows.
        c.removeAllGoals(goal -> goal instanceof net.minecraft.world.entity.ai.goal.RandomStrollGoal);
        CompanionEvents.getOwnedCompanion(owner);
    }

    private static ServerPlayer player(GameTestHelper h, CompanionEntity c) {
        return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
    }

    /** An arrow shot down into the floor at that cell, as a miss lies. */
    private static AbstractArrow arrow(GameTestHelper h, int x, int z, Entity shooter, ItemStack stack) {
        return arrow(h, new Vec3(x + .5, 2, z + .5), new Vec3(0, -1, 0), shooter, stack);
    }

    private static AbstractArrow arrow(GameTestHelper h, Vec3 at, Vec3 way, Entity shooter, ItemStack stack) {
        Vec3 from = h.absoluteVec(at);
        return launch(h, new Arrow(h.getLevel(), from.x, from.y, from.z, stack, null), way, shooter);
    }

    private static AbstractArrow spectral(GameTestHelper h, int x, int z, Entity shooter) {
        Vec3 from = h.absoluteVec(new Vec3(x + .5, 2, z + .5));
        return launch(h, new SpectralArrow(h.getLevel(), from.x, from.y, from.z, new ItemStack(Items.SPECTRAL_ARROW), null), new Vec3(0, -1, 0), shooter);
    }

    private static AbstractArrow launch(GameTestHelper h, AbstractArrow arrow, Vec3 way, Entity shooter) {
        if (shooter != null) arrow.setOwner(shooter);
        arrow.pickup = AbstractArrow.Pickup.ALLOWED;
        arrow.setDeltaMovement(way);
        h.getLevel().addFreshEntity(arrow);
        return arrow;
    }

    private static void item(GameTestHelper h, int x, int z, Item item, int count) {
        BlockPos at = h.absolutePos(new BlockPos(x, 1, z));
        ItemEntity drop = new ItemEntity(h.getLevel(), at.getX() + .5, at.getY() + .2, at.getZ() + .5, new ItemStack(item, count));
        drop.setPickUpDelay(0);
        h.getLevel().addFreshEntity(drop);
    }

    private static int lying(GameTestHelper h) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(BlockPos.ZERO)).expandTowards(24, 8, 24),
                drop -> drop.getItem().is(net.minecraft.tags.ItemTags.ARROWS)).stream().mapToInt(drop -> drop.getItem().getCount()).sum();
    }

    private static int bag(CompanionEntity c) { return count(c, Items.ARROW) + count(c, Items.SPECTRAL_ARROW) + count(c, Items.TIPPED_ARROW); }

    private static int count(CompanionEntity c, Item item) {
        int total = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) total += c.getItem(slot).getCount();
        return total;
    }

    private static ItemStack stack(CompanionEntity c, Item item) {
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) return c.getItem(slot);
        return ItemStack.EMPTY;
    }
}
