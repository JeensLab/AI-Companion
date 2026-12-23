package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** One companion after a death: the player's respawn does not forget him, and his own return does not kill him again. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOneAfterDeathTests {
    private static final String[] KEYS = {"aicompanion:canonical_companion", "aicompanion:last_chunk", "aicompanion:last_dimension",
            "aicompanion:chunk_loading_enabled"};

    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void playerRespawnKeepsTheRegisteredCompanion(GameTestHelper h) {
        ServerPlayer player = mock(h);
        CompoundTag data = player.getPersistentData();
        UUID unloaded = UUID.randomUUID(); // registered, his chunk is not loaded
        data.putUUID(KEYS[0], unloaded);
        data.putLong(KEYS[1], 42L);
        data.putString(KEYS[2], "minecraft:the_nether");
        data.putBoolean(KEYS[3], false);
        ServerPlayer respawned = mock(h);
        respawned.restoreFrom(player, false);
        CompoundTag kept = respawned.getPersistentData();
        for (String key : KEYS) h.assertTrue(data.get(key).equals(kept.get(key)), "Lost at respawn: " + key);
        try {
            h.getLevel().getServer().getCommands().getDispatcher().execute("companion follow", respawned.createCommandSourceStack());
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { h.fail(e.getMessage()); }
        h.assertTrue(owned(h, respawned) == null && unloaded.equals(kept.getUUID(KEYS[0])), "A second companion was made");

        ServerPlayer stranger = mock(h);
        ServerPlayer again = mock(h);
        again.restoreFrom(stranger, false);
        for (String key : KEYS) h.assertTrue(!again.getPersistentData().contains(key), "Made up at respawn: " + key);
        h.succeed();
    }

    /** A player on a one-block pillar over lava: beside him is only air, so he comes back on the pillar itself. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void returnsOntoThePillarNotIntoTheLava(GameTestHelper h) {
        basin(h, 10, 22, 1, Blocks.LAVA);
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(16, y, 16), Blocks.STONE);
        ServerPlayer owner = owner(h, 16.5, 4, 16.5);
        fallen(h, owner);
        h.succeedWhen(() -> {
            CompanionEntity back = owned(h, owner);
            h.assertTrue(back != null, "He has not come back");
            h.assertTrue(back.position().distanceTo(owner.position()) < .7 && !back.isInLava(), "Put over the lava: " + back.position());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void waitsWhileThePlayerIsDeadOrOverNothing(GameTestHelper h) {
        basin(h, 10, 22, 1, Blocks.LAVA);
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(16, y, 16), Blocks.STONE);
        ServerPlayer owner = owner(h, 16.5, 4, 16.5);
        owner.setHealth(0);
        fallen(h, owner);
        h.startSequence()
                .thenExecuteFor(25, () -> h.assertTrue(owned(h, owner) == null, "Came back to a dead player"))
                .thenExecute(() -> {
                    owner.setHealth(20);
                    Vec3 air = h.absoluteVec(new Vec3(13.5, 4, 13.5));
                    owner.teleportTo(air.x, air.y, air.z);
                })
                .thenExecuteFor(25, () -> h.assertTrue(owned(h, owner) == null, "Came back into the air over lava"))
                .thenExecute(() -> {
                    Vec3 pillar = h.absoluteVec(new Vec3(16.5, 4, 16.5));
                    owner.teleportTo(pillar.x, pillar.y, pillar.z);
                })
                .thenWaitUntil(() -> h.assertTrue(owned(h, owner) != null, "Never came back to a safe player"))
                .thenSucceed();
    }

    /** The counter-cases: on open ground as before; swimming, into the water by the player; in the saddle, onto the ground by the horse. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void returnsOnGroundInWaterAndByAHorse(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        basin(h, 2, 10, 3, Blocks.WATER);
        ServerPlayer swimmer = owner(h, 6.5, 2, 6.5);
        ServerPlayer walker = owner(h, 20.5, 1, 6.5);
        ServerPlayer rider = owner(h, 20.5, 1, 20.5);
        var horse = h.spawnWithNoFreeWill(EntityType.HORSE, new BlockPos(20, 1, 20));
        h.assertTrue(rider.startRiding(horse, true), "Could not mount the horse");
        fallen(h, swimmer);
        fallen(h, walker);
        fallen(h, rider);
        Vec3[] first = new Vec3[3];
        ServerPlayer[] owners = {swimmer, walker, rider};
        h.onEachTick(() -> {
            for (int i = 0; i < 3; i++) {
                CompanionEntity back = owned(h, owners[i]);
                if (first[i] == null && back != null) first[i] = back.position();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(first[0] != null && first[1] != null && first[2] != null, "Not all came back");
            h.assertTrue(first[0].distanceTo(swimmer.position()) < .7, "Not by the swimmer: " + first[0]);
            h.assertTrue(first[1].distanceTo(walker.position().add(1, 0, 1)) < .5, "Not beside the walker: " + first[1]);
            h.assertTrue(first[2].distanceTo(horse.position()) < 2 && Math.abs(first[2].y - horse.getY()) < .2, "Not by the horse: " + first[2]);
        });
    }

    /** A square pool with glass round it, on bedrock: the walls at its edges, the fluid inside up to the given height. */
    private static void basin(GameTestHelper h, int from, int to, int depth, Block fluid) {
        for (int x = from; x <= to; x++) for (int z = from; z <= to; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            boolean wall = x == from || x == to || z == from || z == to;
            for (int y = 1; y <= depth; y++) h.setBlock(new BlockPos(x, y, z), wall ? Blocks.GLASS : fluid);
        }
    }

    private static ServerPlayer owner(GameTestHelper h, double x, double y, double z) {
        ServerPlayer owner = mock(h);
        Vec3 at = h.absoluteVec(new Vec3(x, y, z));
        owner.teleportTo(at.x, at.y, at.z);
        return owner;
    }

    /** A mock player without the companion his login made at the world's spawn. */
    private static ServerPlayer mock(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        for (CompanionEntity made = owned(h, player); made != null; made = owned(h, player)) made.discard();
        for (String key : KEYS) player.getPersistentData().remove(key);
        return player;
    }

    /** His companion died and the wait is over: the server's own tick brings him back. */
    private static void fallen(GameTestHelper h, ServerPlayer owner) {
        var server = h.getLevel().getServer();
        CompanionMemorial.get(server).died(owner.getUUID(), UUID.randomUUID(), new CompoundTag(), server.overworld().getGameTime() - 1);
    }

    private static CompanionEntity owned(GameTestHelper h, ServerPlayer owner) {
        for (var level : h.getLevel().getServer().getAllLevels()) for (var entity : level.getAllEntities())
            if (entity instanceof CompanionEntity companion && companion.isAlive() && owner.getUUID().equals(companion.getOwnerId())) return companion;
        return null;
    }
}
