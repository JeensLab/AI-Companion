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

}
