package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.dream.Dream;
import dev.aicompanion.dream.DreamArtifacts;
import dev.aicompanion.dream.DreamJournal;
import dev.aicompanion.dream.DreamProject;
import dev.aicompanion.dream.DreamRewards;
import dev.aicompanion.dream.Dreams;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDreamGiftTests {
    private static boolean awarded(ServerPlayer player, String path) {
        var id = ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "dreams/" + path);
        var holder = player.server.getAdvancements().get(id);
        return holder != null && player.getAdvancements().getOrStartProgress(holder).isDone();
    }

    private static CompanionEntity nearby(GameTestHelper h, ServerPlayer player) {
        var oleg = CompanionEvents.getOwnedCompanion(player);
        if (oleg == null) {
            oleg = h.spawn(AICompanionMod.COMPANION.get(), 3, 2, 1);
            oleg.setOwnerId(player.getUUID());
            player.getPersistentData().putUUID("aicompanion:canonical_companion", oleg.getUUID());
        }
        var at = h.absolutePos(new BlockPos(1, 2, 1));
        player.teleportTo(at.getX(), at.getY(), at.getZ());
        oleg.moveTo(at.getX() + 2, at.getY(), at.getZ());
        oleg.setNoAi(true);
        return oleg;
    }

    private static CompanionBuildPlacement.Site place(GameTestHelper h, DreamProject project, BlockPos start, int turn) {
        var level = h.getLevel();
        var preview = CompanionBuildPlacement.preview(level, project.building, turn);
        for (var block : preview.blocks()) level.setBlock(start.offset(block.rel()), block.state(), 2);
        return new CompanionBuildPlacement.Site(project.building, start, turn);
    }

    @GameTest(template = "tall_tree")
    public static void onlyThePaidForThrowCountsOnceEvenWithAPause(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        var oleg = nearby(h, player);
        Dreams.configure(player, false);
        h.assertTrue(!awarded(player, "root"), "Disabled before first sync");
        Dreams.configure(player, true);
        var site = place(h, DreamProject.LIBRARY, h.absolutePos(new BlockPos(5, 2, 7)), 0);
        oleg.setItem(0, new ItemStack(Items.BOOK, 2));
        CompanionDreamGift.tick(oleg);
        h.assertTrue(Dreams.read(player).gift() == null, "A building without a board earned a gift");
        Dreams.built(player, site, 6);
        CompanionDreamGift.tick(oleg);
        h.assertTrue(Dreams.read(player).gift() == null && oleg.getItem(0).getCount() == 2, "Consumed a partial recipe");
        oleg.setItem(1, new ItemStack(Items.AMETHYST_SHARD, 2));
        for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
        CompanionDreamGift.tick(oleg);
        h.assertTrue(Dreams.read(player).gift() == null, "Threw the gift at a full inventory");
        player.getInventory().clearContent();
        Dreams.configure(player, false);
        CompanionDreamGift.tick(oleg);
        h.assertTrue(Dreams.read(player).gift() == null, "Crafted while paused");
        Dreams.configure(player, true);
        CompanionDreamGift.tick(oleg);
        var id = Dreams.read(player).gift();
        h.assertTrue(id != null && oleg.getItem(0).getCount() == 1 && oleg.getItem(1).getCount() == 1, "No paid throw");
        var drop = (ItemEntity) h.getLevel().getEntity(id);
        var fake = CompanionHandOver.toss(h.getLevel(), oleg, player, drop.getItem().copy());
        h.getLevel().addFreshEntity(fake);
        fake.setNoPickUpDelay();
        fake.playerTouch(player);
        h.assertTrue(!awarded(player, "librarian") && player.getMaxHealth() == 20, "A different drop counted");
        Dreams.configure(player, false);
        drop.setNoPickUpDelay();
        drop.playerTouch(player);
        h.assertTrue(drop.isAlive() && !awarded(player, "librarian"), "Gift lost on pause");
        Dreams.configure(player, true);
        DreamRewards.login(new PlayerEvent.PlayerLoggedInEvent(player));
        CompanionDreamGift.tick(oleg);
        h.assertTrue(id.equals(Dreams.read(player).gift()) && oleg.getItem(0).getCount() == 1, "Second craft on reload");
        drop.playerTouch(player);
        h.assertTrue(awarded(player, "librarian") && awarded(player, "heart_1") && !awarded(player, "heart_3")
                && player.getMaxHealth() == 22 && Dreams.read(player).active() == Dream.ARCHITECT, "Missing first heart");
        Dreams.configure(player, false);
        var clone = h.makeMockServerPlayerInLevel();
        CompanionEvents.onClone(new PlayerEvent.Clone(clone, player, true));
        DreamRewards.respawn(new PlayerEvent.PlayerRespawnEvent(clone, false));
        h.assertTrue(clone.getMaxHealth() == 22 && Dreams.read(clone).active() == Dream.ARCHITECT
                && !Dreams.enabled(clone), "Death lost the progress or switch");
        h.succeed();
    }

    /** Game 31.12: the first words in a new world were the advert of a setting. */
    @GameTest(template = "tall_tree")
    public static void theWishIsNotTheFirstThingSaidInANewWorld(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        var oleg = nearby(h, player);
        Dreams.configure(player, true);
        oleg.setLifestyle(false, true);
        CompanionDreamGift.tick(oleg);
        h.assertTrue(Dreams.read(player).announce("wish"), "Told of the dream in the first seconds of the world");
        playedAWhile(player);
        CompanionDreamGift.tick(oleg);
        h.assertTrue(!Dreams.read(player).announce("wish"), "Never told of the dream");
        h.succeed();
    }

    private static void playedAWhile(ServerPlayer player) {
        player.awardStat(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.PLAY_TIME), 20 * 60 * 5);
    }

    @GameTest(template = "tall_tree")
    public static void aWorkingCompanionWaitsForTheBoardAndKeepsTheOwnersShare(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        var oleg = nearby(h, player);
        Dreams.configure(player, true);
        oleg.setLifestyle(false, true);
        playedAWhile(player);
        oleg.autonomy().setEnabled(true);
        CompanionDreamGift.tick(oleg);
        h.assertTrue(Dreams.read(player).announce("wish"), "Interrupted independent work to ask for a board");
        oleg.autonomy().setEnabled(false);
        CompanionDreamGift.tick(oleg);
        h.assertTrue(!Dreams.read(player).announce("wish"), "Never offered help outside independent work");

        var project = DreamProject.LIBRARY;
        var corner = h.absolutePos(new BlockPos(5, 2, 7));
        var site = new CompanionBuildPlacement.Site(project.building, corner, 0);
        Dreams.built(player, new CompanionBuildPlacement.Site("сарай", corner, 0), 9);
        Dreams.configure(player, false);
        Dreams.built(player, site, 5);
        h.assertTrue(!Dreams.hasSite(player, project.dream), "An unrelated or disabled board advanced the dream");
        Dreams.configure(player, true);
        Dreams.built(player, site, 3);
        oleg.autonomy().setEnabled(true);
        CompanionDreamGift.tick(oleg);
        var journal = Dreams.read(player);
        h.assertTrue(!journal.announce("built") && Dreams.helpCount(player, project.dream) == 3,
                "Ignored an existing board or lost the owner's contribution");
        h.assertTrue(!journal.fulfilled() && journal.gift() == null, "A site without shelves earned a gift");
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void fourDreamGiftsAdvanceInOrderWithTwoPermanentHearts(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        var oleg = nearby(h, player);
        Dreams.configure(player, true);
        int count = 0;
        for (var project : DreamProject.values()) {
            Dream dream = project.dream;
            h.assertTrue(Dreams.read(player).active() == dream, "Wrong order at " + dream);
            // A save after completion, before Oleg takes ingredients from his bag.
            player.getPersistentData().getCompound("aicompanion:dreams").putBoolean("fulfilled", true);
            oleg.setItem(0, new ItemStack(project.ingredient));
            oleg.setItem(1, new ItemStack(Items.AMETHYST_SHARD));
            oleg.animateAction(0, player.blockPosition(), ItemStack.EMPTY);
            CompanionDreamGift.tick(oleg);
            var saved = DreamJournal.read(Dreams.read(player).save());
            h.assertTrue(saved.gift() != null && saved.fulfilled(), "No gift for " + dream);
            var drop = (ItemEntity) h.getLevel().getEntity(saved.gift());
            h.assertTrue(drop.getItem().is(DreamArtifacts.item(dream)), "Wrong gift for " + dream);
            h.assertTrue(oleg.getItem(0).isEmpty() && oleg.getItem(1).isEmpty(), "Unpaid gift for " + dream);
            drop.setNoPickUpDelay();
            Dreams.configure(player, false);
            drop.playerTouch(player);
            h.assertTrue(drop.isAlive() && saved.gift().equals(Dreams.read(player).gift())
                    && !awarded(player, dream.id()), "Paused gift was collected for " + dream);
            Dreams.configure(player, true);
            drop.playerTouch(player);
            count++;
            h.assertTrue(Dreams.read(player).received().size() == count && awarded(player, dream.id()), "Lost " + dream);
            h.assertTrue(player.getMaxHealth() == (count >= 3 ? 24 : 22), "Hearts stacked after " + dream);
            var pos = h.absolutePos(new BlockPos(6, 2, 6));
            var state = DreamArtifacts.item(dream).getBlock().defaultBlockState();
            h.getLevel().setBlock(pos, state, 2);
            var loot = Block.getDrops(state, h.getLevel(), pos, null);
            h.assertTrue(loot.size() == 1 && loot.getFirst().is(DreamArtifacts.item(dream)), "Display lost " + dream);
            h.getLevel().removeBlock(pos, false);
        }
        h.assertTrue(count == 4 && awarded(player, "heart_3") && Dreams.read(player).active() == null, "Final milestone");
        DreamRewards.login(new PlayerEvent.PlayerLoggedInEvent(player));
        h.assertTrue(player.getMaxHealth() == 24 && Dreams.read(player).active() == null, "Login restarted the sequence");
        Dreams.configure(player, false);
        var clone = h.makeMockServerPlayerInLevel();
        CompanionEvents.onClone(new PlayerEvent.Clone(clone, player, true));
        DreamRewards.respawn(new PlayerEvent.PlayerRespawnEvent(clone, false));
        h.assertTrue(!Dreams.enabled(clone) && clone.getMaxHealth() == 24, "Paused hearts lost on death");
        h.succeed();
    }

    private static ServerPlayer active(GameTestHelper h, Dream dream) {
        var player = h.makeMockServerPlayerInLevel();
        Dreams.configure(player, true);
        player.getPersistentData().getCompound("aicompanion:dreams").putString("active", dream.id());
        return player;
    }

    @GameTest(template = "tall_tree")
    public static void skyIslandsRequireAltitudeAndAirUnderTheBridges(GameTestHelper h) {
        var player = active(h, Dream.ARCHITECT);
        var corner = h.absolutePos(new BlockPos(3, 1, 3));
        Dreams.built(player, place(h, DreamProject.CITY, corner, 1), 0);
        h.assertTrue(!Dreams.read(player).fulfilled(), "Grounded city counted");
        var high = corner.atY(200);
        try {
            var site = place(h, DreamProject.CITY, high, 1);
            var support = high.offset(16, -1, 12);
            h.getLevel().setBlock(support, Blocks.DIRT.defaultBlockState(), 2);
            Dreams.built(player, site, 4);
            h.assertTrue(!Dreams.read(player).fulfilled(), "Still on its platform");
            h.getLevel().removeBlock(support, false);
            Dreams.check(player, Dreams.read(player));
            h.assertTrue(Dreams.read(player).fulfilled(), "Clear rotated islands did not count");
        } finally {
            var view = CompanionBuildPlacement.preview(h.getLevel(), DreamProject.CITY.building, 1);
            for (var block : view.blocks()) h.getLevel().removeBlock(high.offset(block.rel()), false);
        }
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void firstTwoResidentsSettleInTheKingdom(GameTestHelper h) {
        var player = active(h, Dream.KING);
        var corner = h.absolutePos(new BlockPos(4, 1, 4));
        var site = place(h, DreamProject.KINGDOM, corner, 2);
        Dreams.built(player, site, 0);
        h.assertTrue(!Dreams.read(player).fulfilled(), "A vacant castle counted");
        h.spawn(EntityType.VILLAGER, 15, 2, 15).setNoAi(true);
        Dreams.check(player, Dreams.read(player));
        h.assertTrue(!Dreams.read(player).fulfilled(), "One resident counted");
        h.spawn(EntityType.VILLAGER, 16, 2, 15).setNoAi(true);
        Dreams.check(player, Dreams.read(player));
        h.assertTrue(Dreams.read(player).fulfilled(), Dreams.answer(player, Dreams.QUESTION));
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void sanctuaryNeedsFreeRoamingPairsAndTwoSafeMeadows(GameTestHelper h) {
        var player = active(h, Dream.NATURALIST);
        var oleg = nearby(h, player);
        var corner = h.absolutePos(new BlockPos(3, 1, 4));
        for (var pos : BlockPos.betweenClosed(3, 0, 4, 27, 10, 24))
            h.setBlock(pos, pos.getY() == 0 ? Blocks.DIRT : pos.getY() == 1 ? Blocks.GRASS_BLOCK : Blocks.AIR);
        var site = place(h, DreamProject.RESERVE, corner, 0);
        Dreams.built(player, site, 0);
        h.assertTrue(!Dreams.read(player).fulfilled(), "Empty meadow counted");
        for (int x : new int[]{8, 20}) {
            var cow = h.spawn(EntityType.COW, x, 2, 7);
            cow.setNoAi(true);
            h.assertTrue(!oleg.fairTarget(cow, false), "Oleg could hunt inside the reserve");
            oleg.setTarget(cow);
            h.assertTrue(oleg.getTarget() == null, "Oleg accepted a target in the reserve");
            h.spawn(EntityType.SHEEP, x, 2, 9).setNoAi(true);
            h.spawn(EntityType.PIG, x, 2, 12).setNoAi(true);
            h.spawn(EntityType.CHICKEN, x, 2, 15).setNoAi(true);
        }
        Dreams.check(player, Dreams.read(player));
        h.assertTrue(!Dreams.read(player).fulfilled(), "No water");
        for (int x : new int[]{11, 23}) {
            h.setBlock(x, 1, 11, Blocks.WATER);
            h.setBlock(x + 1, 1, 11, Blocks.WATER);
        }
        var outside = h.spawn(EntityType.COW, 29, 2, 7);
        outside.setNoAi(true);
        h.assertTrue(oleg.fairTarget(outside, false), "Protection extends outside the reserve");
        h.setBlock(10, 2, 11, Blocks.CACTUS);
        Dreams.check(player, Dreams.read(player));
        h.assertTrue(!Dreams.read(player).fulfilled(), "Hazard counted");
        h.setBlock(10, 2, 11, Blocks.AIR);
        var wolf = h.spawn(EntityType.WOLF, 12, 2, 13);
        wolf.setNoAi(true);
        Dreams.check(player, Dreams.read(player));
        h.assertTrue(!Dreams.read(player).fulfilled(), "A wolf among sheep counted");
        wolf.discard();
        Dreams.check(player, Dreams.read(player));
        h.assertTrue(Dreams.read(player).fulfilled(), Dreams.answer(player, Dreams.QUESTION));
        h.succeed();
    }
}
