package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** A drop of his own that the player has walked away from while he follows him. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionLeftBehindTests {
    private static final int START = 30, FAR = 85, LINE = 64;

    private CompanionLeftBehindTests() { }

    /** Fifty blocks behind the player it is let lie; the player comes back that way, and it is taken after all. */
    @GameTest(template = "large_search", timeoutTicks = 1200, skyAccess = true)
    public static void followingHeDoesNotGoBackForAFarDrop(GameTestHelper h) {
        CompanionEntity c = follower(h);
        ItemEntity drop = drop(h, c);
        double[] farthest = {0};
        h.onEachTick(() -> { if (h.getTick() <= 240) farthest[0] = Math.max(farthest[0], x(h, c)); });
        h.runAtTickTime(240, () -> {
            h.assertTrue(farthest[0] < START + 15, "He left the player for a drop far behind, as far as x=" + farthest[0]);
            put(h, c.getOwnerPlayer(), FAR - 12);
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 240 && drop.isRemoved(), "Not taken on the way back: x=" + x(h, c) + " " + c.getLastTaskResult());
            h.assertTrue(c.countItem(Items.DIAMOND) == 1, "Taken by somebody else");
        });
    }

    /** What fell out of the dead player is gone back for at any distance. */
    @GameTest(template = "large_search", timeoutTicks = 1200, skyAccess = true)
    public static void whatADeathLeftIsFetchedFromFarBehind(GameTestHelper h) {
        CompanionEntity c = follower(h);
        ItemEntity drop = drop(h, c);
        drop.getPersistentData().putBoolean(CompanionPlayersThings.MARK, true);
        h.succeedWhen(() -> h.assertTrue(drop.isRemoved(), "Left lying: x=" + x(h, c) + " " + c.getLastTaskResult()));
    }

    private static CompanionEntity follower(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.setInvulnerable(true);
        put(h, player, START - 4);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), START, 0, LINE);
        c.setOwnerId(player.getUUID());
        c.setFollowing(true);
        return c;
    }

    private static ItemEntity drop(GameTestHelper h, CompanionEntity c) {
        Vec3 at = h.absoluteVec(new Vec3(FAR + .5, .1, LINE + .5));
        var drop = new ItemEntity(h.getLevel(), at.x, at.y, at.z, new ItemStack(Items.DIAMOND), 0, 0, 0);
        h.getLevel().addFreshEntity(drop);
        c.loot.claim(List.of(drop));
        return drop;
    }

    private static void put(GameTestHelper h, ServerPlayer player, double x) {
        Vec3 at = h.absoluteVec(new Vec3(x + .5, 0, LINE + .5));
        player.teleportTo(at.x, at.y, at.z);
    }

    private static double x(GameTestHelper h, CompanionEntity c) { return h.relativeVec(c.position()).x; }
}
