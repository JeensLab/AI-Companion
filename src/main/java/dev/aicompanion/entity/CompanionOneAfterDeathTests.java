package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** One companion after a death: the player's respawn does not forget him. */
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

    /** A mock player without the companion his login made at the world's spawn. */
    private static ServerPlayer mock(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        for (CompanionEntity made = owned(h, player); made != null; made = owned(h, player)) made.discard();
        for (String key : KEYS) player.getPersistentData().remove(key);
        return player;
    }

    private static CompanionEntity owned(GameTestHelper h, ServerPlayer owner) {
        for (var level : h.getLevel().getServer().getAllLevels()) for (var entity : level.getAllEntities())
            if (entity instanceof CompanionEntity companion && companion.isAlive() && owner.getUUID().equals(companion.getOwnerId())) return companion;
        return null;
    }
}
