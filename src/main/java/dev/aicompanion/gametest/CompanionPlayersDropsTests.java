package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionChunks;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Road to the End, 25.12: the player killed in the Nether woke at his bed, his gear lay in sight of Oleg, who said «Я остался в прежнем мире» and
 * refused «подбери мои вещи» too. The player dies for real here and the game itself brings him to the Overworld.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlayersDropsTests {
    private static final Item[] GEAR = {Items.DIAMOND_SWORD, Items.DIAMOND_PICKAXE, Items.BLAZE_ROD, Items.IRON_CHESTPLATE};

    private CompanionPlayersDropsTests() { }

    /** Every tick after the death goes by with no player in the Nether, and his own bag is full: the gear is kept apart from it. */
    @GameTest(template = "empty", timeoutTicks = 2400, batch = "players_drops_fetched")
    public static void thePlayersGearIsTakenUpAfterHisDeathInTheNether(GameTestHelper h) {
        Scene scene = scene(h, true);
        for (int slot = 0; slot < scene.oleg.getContainerSize(); slot++) scene.oleg.setItem(slot, new ItemStack(Items.NETHERRACK, 64));
        scene.whenHeStands(scene::die);
        h.succeedWhen(() -> {
            scene.assertKept();
            h.assertTrue(scene.lines("Твои вещи у меня") == 1 && scene.lines("Я остался в прежнем мире") == 0, "Said " + scene.lines());
            scene.close();
        });
    }

    /** Told to wait he waits, and says nothing; asked from home he takes the gear up. */
    @GameTest(template = "empty", timeoutTicks = 2400, batch = "players_drops_asked")
    public static void askedFromHomeHeTakesUpThePlayersGear(GameTestHelper h) {
        Scene scene = scene(h, false);
        scene.whenHeStands(() -> {
            scene.die();
            h.runAfterDelay(20, () -> {
                h.assertTrue(scene.lines("Сейчас соберу") == 0 && !scene.oleg.hasPendingLoot(), "Told to wait he went: " + scene.lines());
                var asked = CompanionEvents.executeAction(scene.player(), "pick_up", "minecraft:any", 64);
                h.assertTrue(asked.success(), "Refused: " + asked.message());
            });
        });
        h.succeedWhen(() -> { scene.assertKept(); scene.close(); });
    }

    private record Scene(GameTestHelper h, ServerLevel nether, BlockPos floor, CompanionEntity oleg, UUID owner, io.netty.channel.embedded.EmbeddedChannel channel) {
        ServerPlayer player() { return h.getLevel().getServer().getPlayerList().getPlayer(owner); }

        /** A fresh Nether chunk takes a while to take him in, and its neighbours longer to tick what lies in them: a player who dies stands in ticking ones. */
        void whenHeStands(Runnable then) {
            boolean[] done = {false};
            h.onEachTick(() -> {
                boolean ticking = java.util.stream.Stream.of(floor.offset(-7, 1, -4), floor.offset(-7, 1, 4), floor.offset(7, 1, -4), floor.offset(7, 1, 4)).allMatch(nether::isPositionEntityTicking);
                if (!done[0] && (oleg.tickCount == 0 || !ticking)) java.util.concurrent.locks.LockSupport.parkNanos(10_000_000);
                if (done[0] || !ticking || oleg.tickCount < 10 || !oleg.onGround()) return;
                done[0] = true;
                then.run();
            });
        }

        void die() {
            ServerPlayer dying = player();
            for (Item item : GEAR) dying.getInventory().add(new ItemStack(item));
            dying.die(nether.damageSources().lava());
            dying.setHealth(0);
            h.runAfterDelay(5, () -> {
                h.getLevel().getServer().getPlayerList().respawn(dying, false, Entity.RemovalReason.KILLED);
                h.assertTrue(player().level().dimension() == Level.OVERWORLD, "He did not wake at home");
            });
        }

        void assertKept() {
            StringBuilder missing = new StringBuilder();
            for (Item item : GEAR) if (oleg.keptForPlayer(item) != 1) missing.append(item).append(' ');
            h.assertTrue(missing.isEmpty(), "Not kept for the player: " + missing + "at " + oleg.blockPosition().subtract(floor).toShortString() + " ticks " + oleg.tickCount
                    + " " + oleg.getLastTaskResult() + " said " + lines());
        }

        List<String> lines() {
            var lines = new ArrayList<String>();
            for (Object packet : channel.outboundMessages()) if (packet instanceof ClientboundSystemChatPacket chat) lines.add(chat.content().getString());
            return lines;
        }
        long lines(String words) { return lines().stream().filter(line -> line.contains(words)).count(); }

        void close() {
            CompanionChunks.release(oleg.getUUID());
            oleg.discard();
            h.getLevel().getServer().getPlayerList().remove(player());
        }
    }

    /** A closed room of the Nether, Oleg at one wall of it and the player at the other. */
    private static Scene scene(GameTestHelper h, boolean following) {
        var server = h.getLevel().getServer();
        var nether = server.getLevel(Level.NETHER);
        h.assertTrue(nether != null, "No Nether to test with");
        BlockPos origin = h.absolutePos(BlockPos.ZERO), floor = new BlockPos(origin.getX(), 70, origin.getZ());
        var centre = new ChunkPos(floor);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) nether.getChunk(centre.x + x, centre.z + z);
        nether.getChunkSource().addRegionTicket(TicketType.PORTAL, centre, 3, floor);
        for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-7, 0, -4), floor.offset(7, 5, 4)))
            nether.setBlockAndUpdate(pos, (Math.abs(pos.getX() - floor.getX()) == 7 || Math.abs(pos.getZ() - floor.getZ()) == 4
                    || pos.getY() == floor.getY() || pos.getY() == floor.getY() + 5 ? Blocks.BEDROCK : Blocks.AIR).defaultBlockState());
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var owner = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        var channel = new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, owner, cookie);
        owner.teleportTo(nether, floor.getX() + 5.5, floor.getY() + 1, floor.getZ() + .5, 0, 0);
        CompanionEntity oleg = AICompanionMod.COMPANION.get().create(nether);
        oleg.moveTo(floor.getX() - 4.5, floor.getY() + 1, floor.getZ() + .5);
        oleg.setOwnerId(owner.getUUID());
        // Registered before he joins: the mock player's login has already given him a companion of its own.
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", oleg.getUUID());
        h.assertTrue(nether.addFreshEntity(oleg), "He was not let into the Nether");
        oleg.setLifestyle(true, false); // Work away from the player on, no lines of his own.
        oleg.setFollowing(following);
        return new Scene(h, nether, floor, oleg, owner.getUUID(), channel);
    }
}
