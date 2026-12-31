package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Ticket 357: a thing thrown to him that falls short is gone up to; any other thing lying about is not. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionThrownToHimTests {
    /** The hand's own delay on a thrown stack is two seconds; then there is time enough for the few steps. */
    private static final int TAKEN = 160;

    private CompanionThrownToHimTests() { }

    /** A helmet thrown his way comes down three blocks short: he walks up, takes it, and it is on his head. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aHelmetThrownShortIsFetchedAndWorn(GameTestHelper h) {
        CompanionEntity c = setup(h);
        ItemEntity helmet = thrown(h, c, 90);
        h.assertTrue(c.distanceTo(helmet) > 3, "Not short of him: " + c.distanceTo(helmet));
        h.succeedWhen(() -> h.assertTrue(c.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET) && helmet.isRemoved(),
                "Left lying " + c.distanceTo(helmet) + " off: " + c.getLastTaskResult()));
    }

    /** Thrown away behind the player's back to him: nobody gave it to him. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void thrownTheOtherWayItIsLeftLying(GameTestHelper h) { leftLying(h, setup(h), -90); }

    /** Off, «Подбирать предметы с земли» leaves this too. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void switchedOffItIsLeftLying(GameTestHelper h) {
        CompanionEntity c = setup(h);
        c.setPickUpNearby(false, 16);
        leftLying(h, c, 90);
    }

    /** Told to wait, he keeps his place. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void toldToWaitHeDoesNotLeaveHisPlace(GameTestHelper h) {
        CompanionEntity c = setup(h);
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "wait", "", 1).success(), "Refused: " + c.getLastTaskResult());
        leftLying(h, c, 90);
    }

    /** Down a hole four blocks deep on the way to him: he does not climb after it. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void thrownDownAHoleItIsLeftLying(GameTestHelper h) {
        for (int x = 11; x <= 15; x++) for (int z = 8; z <= 12; z++) for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        CompanionEntity c = setup(h);
        for (int x = 12; x <= 14; x++) for (int z = 9; z <= 11; z++) for (int y = 1; y <= FLOOR; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        leftLying(h, c, 90);
    }

    private static final int FLOOR = 5;

    private static void leftLying(GameTestHelper h, CompanionEntity c, float yaw) {
        ItemEntity helmet = thrown(h, c, yaw);
        // On his way to the player he may step on it by chance and has it then: what counts is that he never sets out for it.
        h.onEachTick(() -> h.assertTrue(!c.hasPendingLoot(), "He means to go for it, " + c.distanceTo(helmet) + " off"));
        h.runAtTickTime(h.getTick() + TAKEN, h::succeed);
    }

    /** He stands six blocks west of the player, who follow each other nowhere: near enough for him to stay put. */
    private static CompanionEntity setup(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 1; y <= FLOOR; y++) h.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = FLOOR + 1; y <= FLOOR + 5; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 10, FLOOR + 1, 10);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(16.5, FLOOR + 1, 10.5));
        player.teleportTo(at.x, at.y, at.z);
        player.setInvulnerable(true);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setLifestyle(false, false);
        c.setFollowing(true);
        return c;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }

    /** The player's own Q with a helmet in the hand, facing this way (90 is west, to him). */
    private static ItemEntity thrown(GameTestHelper h, CompanionEntity c, float yaw) {
        ServerPlayer player = owner(h, c);
        player.setYRot(yaw);
        player.setXRot(20);
        ItemEntity helmet = player.drop(new ItemStack(Items.IRON_HELMET), true);
        h.assertTrue(helmet != null, "Not thrown");
        return helmet;
    }
}
