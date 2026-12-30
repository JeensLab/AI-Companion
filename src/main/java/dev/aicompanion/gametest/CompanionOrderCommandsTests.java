package dev.aicompanion.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The orders typed as {@code /companion …}: each reaches him from the command tree and is taken. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOrderCommandsTests {
    @GameTest(template = "tall_tree", timeoutTicks = 60)
    public static void everyTypedOrderIsTaken(GameTestHelper h) throws CommandSyntaxException {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 3, 2, 1);
        oleg.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", oleg.getUUID());
        BlockPos beside = h.absolutePos(new BlockPos(1, 2, 1));
        player.teleportTo(beside.getX() + .5, beside.getY(), beside.getZ() + .5);
        ItemStack[] bag = {new ItemStack(Items.IRON_HELMET), new ItemStack(Items.OAK_PLANKS, 8), new ItemStack(Items.OAK_LOG, 2), new ItemStack(Items.DIRT, 4)};
        for (int slot = 0; slot < bag.length; slot++) oleg.setItem(slot, bag[slot]);
        taken(h, player, "equip minecraft:iron_helmet", 1);
        h.assertTrue(oleg.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "The helmet is not on his head");
        taken(h, player, "unequip head", 1);
        h.assertTrue(oleg.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "The helmet is still on his head");
        taken(h, player, "craft minecraft:stick", 0); // no count: the format is said instead
        for (String order : new String[]{"craft minecraft:stick 4", "place minecraft:dirt", "givewood", "gatherdirt 1", "gatherwood 1"}) {
            taken(h, player, order, 1);
            taken(h, player, "stop", 1);
        }
        h.succeed();
    }

    private static void taken(GameTestHelper h, ServerPlayer player, String order, int expected) throws CommandSyntaxException {
        int result = h.getLevel().getServer().getCommands().getDispatcher().execute("companion " + order, player.createCommandSourceStack());
        h.assertTrue(result == expected, "/companion " + order + " returned " + result);
    }
}
