package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionChunks;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMusicLibrary;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Finished fixtures must not keep walking/loading chunks during the next batch's thirty-minute scenario. */
@GameTestHolder(AICompanionMod.MOD_ID)
public final class CompanionFixtureCleanup {
    @AfterBatch(batch = "defaultBatch")
    public static void afterAtomicTests(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "marathon")
    public static void afterMarathons(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "autonomy")
    public static void afterAutonomy(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "autonomy_night")
    public static void afterNight(ServerLevel level) { clean(level); }
    @AfterBatch(batch = "autonomy_session")
    public static void afterSessions(ServerLevel level) { clean(level); }

    /** Clears one finished test's own fixtures inside its arena, while its neighbours in the same batch keep running. */
    static void cleanTest(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        if (!(level.getServer() instanceof GameTestServer)) return;
        AABB area = h.getBounds().inflate(8);
        List<CompanionEntity> companions = new ArrayList<>();
        for (Entity entity : level.getEntitiesOfClass(Entity.class, area)) {
            if (entity instanceof CompanionEntity companion) companions.add(companion);
            else if (!(entity instanceof Player)) entity.discard();
        }
        Set<UUID> owners = new HashSet<>();
        for (CompanionEntity companion : companions) {
            if (companion.getOwnerId() != null) owners.add(companion.getOwnerId());
            companion.setLifestyle(false, false);
            CompanionChunks.release(companion.getUUID());
            companion.discard();
        }
        for (var player : List.copyOf(level.getServer().getPlayerList().getPlayers()))
            if (player.getGameProfile().getName().equals("test-mock-player")
                    && (owners.contains(player.getUUID()) || area.contains(player.position())))
                level.getServer().getPlayerList().remove(player);
    }

    static void clean(ServerLevel level) {
        if (!(level.getServer() instanceof GameTestServer)) return;
        // A batch that read another folder leaves the player's own folder to the game again.
        CompanionMusicLibrary.readFrom(null);
        List<CompanionEntity> completed = new ArrayList<>();
        for (var entity : level.getAllEntities()) if (entity instanceof CompanionEntity companion) completed.add(companion);
        for (var companion : completed) {
            companion.setLifestyle(false, false);
            CompanionChunks.release(companion.getUUID());
            companion.discard();
        }
        for (var player : List.copyOf(level.getServer().getPlayerList().getPlayers()))
            if (player.getGameProfile().getName().equals("test-mock-player")) level.getServer().getPlayerList().remove(player);
        CompanionChunks.stop();
    }
}
