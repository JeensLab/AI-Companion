package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.dream.DreamArtifacts;
import dev.aicompanion.dream.DreamProject;
import dev.aicompanion.dream.DreamWorkshop;
import dev.aicompanion.dream.Dreams;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDreamSurvivalTests {
    private static final int LIMIT = 24000;

    @GameTest(template = "tall_tree", batch = "dream_library", timeoutTicks = LIMIT)
    public static void buildsReadingRoomFromTrees(GameTestHelper h) {
        var project = DreamProject.LIBRARY;
        var level = h.getLevel();
        for (var pos : BlockPos.betweenClosed(1, 0, 1, 30, 12, 30)) {
            h.setBlock(pos, pos.getY() < 3 ? Blocks.DIRT : pos.getY() == 3 ? Blocks.GRASS_BLOCK : Blocks.AIR);
        }
        for (int x : new int[]{23, 28}) for (int z = 3; z <= 28; z += 5) {
            for (int y = 4; y < 9; y++) h.setBlock(x, y, z, Blocks.OAK_LOG);
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++)
                h.setBlock(x + i, 9, z + j, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        }
        var oleg = h.spawn(AICompanionMod.COMPANION.get(), 16, 4, 16);
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DreamTester"), false);
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        // Stand in the right bookshelf of the first candidate and stay there until the gift lands.
        var feet = h.absolutePos(new BlockPos(15, 4, 11));
        player.teleportTo(feet.getX() + .5, feet.getY(), feet.getZ() + .5);
        player.setGameMode(GameType.SURVIVAL);
        oleg.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", oleg.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        oleg.setSearchRadius(24);
        player.getInventory().clearContent();
        oleg.clearContent();
        oleg.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY);
        oleg.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, net.minecraft.world.item.ItemStack.EMPTY);
        h.assertTrue(!player.isCreative() && !player.isSpectator() && player.getInventory().isEmpty() && oleg.isEmpty(), "Expected empty survival start");
        Dreams.configure(player, true, 10);
        h.assertTrue(Dreams.read(player).active() == project.dream && DreamWorkshop.base(player, project) == null
                && !DreamWorkshop.plan(project).pieces().isEmpty(), "First dream needs a buildable plan and no saved site");
        oleg.autonomy().setEnabled(true);
        h.onEachTick(() -> {
            var journal = Dreams.read(player);
            if (journal.gift() != null && level.getEntity(journal.gift()) instanceof net.minecraft.world.entity.item.ItemEntity gift) {
                // An embedded connection sends no movement packets. Walk only the recipient to the landed gift.
                var delta = gift.position().subtract(player.position()).multiply(1, 0, 1);
                if (gift.onGround() && delta.length() > .3) player.move(net.minecraft.world.entity.MoverType.PLAYER, delta.normalize().scale(.15));
                if (player.getBoundingBox().inflate(1, .5, 1).intersects(gift.getBoundingBox())) gift.playerTouch(player);
            }
            if (h.getTick() == LIMIT - 2 && !journal.received().contains(project.dream))
                h.fail("Incomplete " + project + ": " + Dreams.answer(player, Dreams.QUESTION) + " " + oleg.autonomy().taskPreview()
                        + ", feet " + h.relativePos(oleg.blockPosition()) + ", heading for " + oleg.getNavigation().getTargetPos()
                        + ", bag " + oleg.getStoredItemsSummary());
            if (!journal.received().contains(project.dream)) return;
            var base = DreamWorkshop.base(player, project);
            h.assertTrue(base != null && !base.equals(h.absolutePos(new BlockPos(12, 4, 12))), "Chose the occupied shelf");
            int shelves = 0;
            for (var piece : DreamWorkshop.plan(project).pieces()) {
                var state = level.getBlockState(base.offset(piece.offset()));
                h.assertTrue(piece.matches(state), "Missing reading room block at " + piece.offset());
                if (state.is(Blocks.CHISELED_BOOKSHELF)) {
                    h.assertTrue(state.equals(piece.state()), "The shelf does not face the aisle");
                    shelves++;
                }
            }
            h.assertTrue(shelves == 12 && Dreams.helpCount(player, project.dream) == 0, "Expected twelve shelves built without help");
            h.assertTrue(DreamWorkshop.finished(player, project) && player.getMaxHealth() == 22, "Missing finished project or first heart");
            h.assertTrue(player.getInventory().countItem(DreamArtifacts.item(project.dream)) == 1, "Missing physical gift");
            h.assertTrue(oleg.isAlive() && !oleg.isRecoveringSupports() && oleg.onGround(), "Did not return safely");
            oleg.autonomy().setEnabled(false);
            level.getServer().getPlayerList().remove(player);
            h.succeed();
        });
    }
}
