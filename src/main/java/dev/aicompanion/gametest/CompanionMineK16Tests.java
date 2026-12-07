package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFacts;
import dev.aicompanion.entity.CompanionMineSite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rig;

/**
 * Runs s1e/void: the kit left out on a hillside, and the walk back to the stairs where he was killed. Arena as in the other mine tests.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineK16Tests {
    private static final int HILL = 10, DEEP_STANDS = 12, ABOVE_THE_BODY = 10;

    private CompanionMineK16Tests() { }

    @AfterBatch(batch = "k16_agenda") public static void afterAgenda(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** s1e/void: on a hillside lower than the entrance he is not below the mine: under the open sky the kit is still to be made up, not skipped. */
    @GameTest(template = "marathon_cave", timeoutTicks = 100, skyAccess = true)
    public static void aHillsideLowerThanTheEntranceIsNotBelowTheMine(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        c.mineSite().start(h.absolutePos(new BlockPos(CENTER, GROUND + 1 + HILL, CENTER)), Direction.NORTH);
        h.assertTrue(!CompanionFacts.of(c).belowMine(), "Under the open sky " + HILL + " blocks lower than the entrance he counts as below the mine");
        h.succeed();
    }

    /**
     * s1e/void: killed in the mine, he comes back bare-handed and the monsters stand at his things, so he leaves them. The stairs that led there are no way
     * down any more: the end of them counts as a cave he fled from, or he walks down it to the same monsters with no armour and no food.
     */
    @GameTest(template = "tall_tree", batch = "k16_agenda", timeoutTicks = 600)
    public static void theStairsThatEndedInADeathAreLeftWhenMonstersHoldThePlace(GameTestHelper h) {
        ServerPlayer player = survivalPlayer(h);
        CompanionEntity c = body(h, player);
        c.setHealth(c.getMaxHealth());
        BlockPos place = h.absolutePos(new BlockPos(3, 1, 3));
        ItemEntity item = new ItemEntity(h.getLevel(), place.getX() + .5, place.getY(), place.getZ() + .5, new ItemStack(Items.IRON_INGOT, 3));
        item.getPersistentData().putUUID("aicompanion:belongings", player.getUUID());
        h.getLevel().addFreshEntity(item);
        var zombie = h.spawn(EntityType.ZOMBIE, 4, 1, 3);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        zombie.setPersistenceRequired();
        CompanionMineSite site = c.mineSite();
        BlockPos entrance = place.above(ABOVE_THE_BODY + DEEP_STANDS).south(DEEP_STANDS);
        site.start(entrance, Direction.NORTH);
        BlockPos step = entrance;
        for (int k = 1; k <= DEEP_STANDS; k++) { step = step.below().north(); site.reached(step); }
        var result = CompanionEvents.executeAction(player, "pursue_goal", "gear_up", 1);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
        CompanionAgenda.died(h.getLevel().getServer(), player.getUUID(), h.getLevel().dimension(), place);
        h.succeedWhen(() -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), player.getUUID());
            h.assertTrue(goal != null && goal.deathPlace() == null, "The try for the things was not made");
            h.assertTrue(site.firstShunned() >= 0, "The stairs that ended where he died stay a way down: " + c.autonomy().said());
        });
    }

    private static CompanionEntity body(GameTestHelper h, ServerPlayer player) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        player.teleportTo(c.getX() - 5, c.getY(), c.getZ() - 5);
        c.setOwnerId(player.getUUID());
        c.setSearchRadius(16);
        c.setLifestyle(false, false);
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        return c;
    }

    private static ServerPlayer survivalPlayer(GameTestHelper h) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.setInvulnerable(true);
        return p;
    }
}
