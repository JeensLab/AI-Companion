package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.*;
import dev.aicompanion.entity.*;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.List;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SnapshotLinesTests {

    /**
     * The game's class Monster has no slime, phantom or hoglin in it: the model was told «монстры не замечены» beside them. The nearest are told first:
     * the farther zombies stand first in the game's own list (spawned before the others and at lower x and z), so without the sorting they would take all five places.
     */
    @GameTest(template = "tall_tree", batch = "snapshotthreats")
    public static void theSnapshotNamesEveryFoeInSightTheNearestFirst(GameTestHelper h) {
        var c = CompanionSpecTestKit.setup(h); c.setNoAi(true);
        for (int z = 10; z <= 14; z++) h.spawn(EntityType.ZOMBIE, 8, 1, z).setNoAi(true);
        var slime = h.spawn(EntityType.SLIME, 18, 1, 16); slime.setSize(2, true);
        var tiny = h.spawn(EntityType.SLIME, 16, 1, 18); tiny.setSize(1, true);
        var phantom = h.spawn(EntityType.PHANTOM, 16, 4, 20);
        var hoglin = h.spawn(EntityType.HOGLIN, 21, 1, 16);
        for (net.minecraft.world.entity.Mob mob : List.of(slime, tiny, phantom, hoglin)) mob.setNoAi(true);
        var told = SnapshotLines.threats(c);
        h.assertTrue(told.size() == 5 && told.get(0).startsWith(slime.getName().getString() + " (") && told.stream().filter(foe -> foe.startsWith(slime.getName().getString())).count() == 1
                && told.subList(1, 3).stream().anyMatch(foe -> foe.startsWith(phantom.getName().getString()))
                && told.subList(1, 3).stream().anyMatch(foe -> foe.startsWith(hoglin.getName().getString())), "Told of the foes: " + told);
        h.succeed();
    }

    /** The list ended after eight stacks, without a word of it: with a full hotbar he said «железа нет» of what lay in the bag. */
    @GameTest(template = "empty")
    public static void theSnapshotNamesAllThatThePlayerCarries(GameTestHelper h) {
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var bag = player.getInventory();
        var hotbar = List.of(Items.STONE_SWORD, Items.STONE_PICKAXE, Items.STONE_AXE, Items.STONE_SHOVEL, Items.BREAD, Items.TORCH, Items.COBBLESTONE, Items.BUCKET, Items.OAK_LOG);
        for (int slot = 0; slot < hotbar.size(); slot++) bag.items.set(slot, new ItemStack(hotbar.get(slot)));
        bag.items.set(20, new ItemStack(Items.IRON_INGOT, 12)); bag.items.set(21, new ItemStack(Items.IRON_INGOT, 12)); bag.items.set(35, new ItemStack(Items.RED_BED));
        bag.armor.set(3, new ItemStack(Items.IRON_HELMET)); bag.offhand.set(0, new ItemStack(Items.SHIELD));
        String told = SnapshotLines.playerItems(player);
        for (String part : List.of("24 " + shown(Items.IRON_INGOT), "1 " + shown(Items.RED_BED), "1 " + shown(Items.OAK_LOG), "надето на игроке=" + shown(Items.IRON_HELMET), ", во второй руке игрока=1 " + shown(Items.SHIELD)))
            h.assertTrue(told.contains(part), "Not told: " + part + " in " + told);
        bag.clearContent();
        h.assertTrue(SnapshotLines.playerItems(player).equals("инвентарь игрока=пусто, надето на игроке=ничего, во второй руке игрока=пусто"), "An empty bag: " + SnapshotLines.playerItems(player));
        h.succeed();
    }

    private static String shown(net.minecraft.world.item.Item item) { return new ItemStack(item).getHoverName().getString(); }
}
