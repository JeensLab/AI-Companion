package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionPlayerDeaths;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/** The list of death places with what fell at each, and «веди к самой дорогой». */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDeathPointTests {
    @GameTest(template = "tall_tree", timeoutTicks = 6000)
    public static void listsWhatFellAndLeadsToTheDearest(GameTestHelper h) {
        for (int x = 12; x <= 23; x++) for (int z = 9; z <= 15; z++) h.setBlock(new BlockPos(x, 5, z), Blocks.STONE);
        var companion = h.spawn(AICompanionMod.COMPANION.get(), 14, 6, 12);
        var player = h.makeMockServerPlayerInLevel();
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        // High above, so that no other scene's things are within reach of the check.
        var rich = die(h, player, new BlockPos(20, 60, 12), new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.DIRT, 5));
        die(h, player, new BlockPos(20, 90, 12), new ItemStack(Items.DIRT, 7));
        die(h, player, new BlockPos(16, 120, 12));
        player.teleportTo(companion.getX(), companion.getY(), companion.getZ() + 1);

        var recall = CompanionPlayerDeaths.recall(player);
        String list = recall.answer().message();
        h.assertTrue(list.contains("Какой раз") && list.contains("№1 — вещей там не выпало")
                && list.contains("№2 — выпало: Dirt ×7;") && list.contains("№3 — выпало: Diamond ×3, Dirt ×5."), list);

        var shown = recall.choices();
        String where = CompanionLocalCommands.route("Олег, где больше лута?", "Олег", shown);
        h.assertTrue("companion work offer_death_guide 1 dearest".equals(where), "" + where);
        var offer = CompanionPlayerDeaths.offerGuide(player, 1, "dearest");
        h.assertTrue(offer.answer().message().contains("№3") && offer.destination().equals(shown.get(2))
                && !companion.hasActiveWorkOrder(), offer.answer().message());
        var empty = CompanionPlayerDeaths.offerGuide(player, 1, "");
        h.assertTrue(empty.answer().message().contains("№1: вещей там не выпало"), empty.answer().message());
        String second = CompanionLocalCommands.route("иди к точке 2", "Олег", shown);
        h.assertTrue(second != null && second.startsWith("companion work guide_death 2 "), "" + second);

        var walk = run(player, "Веди к самой дорогой точке", List.of());
        h.assertTrue(walk.status() == CompanionActionResult.Status.ACCEPTED && companion.hasActiveWorkOrder(), walk.message());
        // Said as he sets off: the accepted message itself never reaches the player through the plan.
        h.assertTrue(companion.autonomyLine().contains("№3: выпало: Diamond ×3"), "Said on the way: " + companion.autonomyLine());
        CompanionEvents.executeAction(player, "stop", "", 1);

        h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(rich.pos()).inflate(1)).forEach(ItemEntity::discard);
        force(h, rich.pos(), true);
        // The server runs its ticks as fast as it can: how many the chunks take to start ticking is not fixed.
        h.startSequence().thenWaitUntil(() -> h.assertTrue(loot(player, 2).getBoolean("Gone"), "Not looked at yet: " + loot(player, 2)))
                .thenExecute(() -> {
                    emptied(h, companion, player);
                    force(h, rich.pos(), false);
                }).thenSucceed();
    }

    private static void emptied(GameTestHelper h, CompanionEntity companion, ServerPlayer player) {
        String gone = CompanionPlayerDeaths.recall(player).answer().message();
        h.assertTrue(gone.contains("№3 — выпадало: Diamond ×3, Dirt ×5, но вещей там уже не видно"), gone);
        var none = CompanionPlayerDeaths.offerGuide(player, 1, "dearest");
        h.assertTrue(none.destination() == null && none.answer().message().contains("Не знаю ни одного"), none.answer().message());

        CompanionPlayerDeaths.setEnabled(player, false);
        var off = run(player, "веди к самой дорогой точке", List.of());
        h.assertTrue(off.status() == CompanionActionResult.Status.BLOCKED && !companion.hasActiveWorkOrder(), off.message());
    }

    @GameTest(template = "tall_tree", timeoutTicks = 6000)
    public static void anEmptiedPlaceIsRememberedAndFloatedThingsStillCount(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        var spot = h.absolutePos(new BlockPos(20, 60, 12));
        force(h, spot, true);
        die(h, player, new BlockPos(20, 60, 12), new ItemStack(Items.DIAMOND, 3));
        var emptied = still(h, spot);
        // Another death a few blocks off, whose cheap things stay: they say nothing of the first one.
        die(h, player, new BlockPos(20, 60, 15), new ItemStack(Items.IRON_INGOT, 7));
        var floated = still(h, spot.south(3));
        var away = h.absolutePos(new BlockPos(2, 6, 2));
        player.teleportTo(away.getX(), away.getY(), away.getZ());
        h.startSequence().thenExecuteAfter(20, () -> {
            h.assertTrue(!emptied.isEmpty() && !floated.isEmpty(), "No drops to move");
            emptied.forEach(ItemEntity::discard);
            floated.forEach(item -> item.teleportTo(item.getX(), item.getY() + 40, item.getZ()));
        // Written down with nothing asked: after the chunks are left nobody can look again.
        }).thenWaitUntil(() -> h.assertTrue(loot(player, 1).getBoolean("Gone"), "Recorded: " + loot(player, 1))).thenExecuteAfter(40, () -> {
            h.assertTrue(!loot(player, 0).getBoolean("Gone"), "Floated, not gone: " + loot(player, 0));
            String list = CompanionPlayerDeaths.recall(player).answer().message();
            h.assertTrue(list.contains("№1 — выпало: Iron Ingot ×7;") && list.contains("№2 — выпадало: Diamond ×3, но вещей там уже не видно."), list);
            var dearest = CompanionPlayerDeaths.offerGuide(player, 1, "dearest");
            h.assertTrue(dearest.answer().message().contains("№1: выпало: Iron Ingot ×7"), dearest.answer().message());
            floated.forEach(ItemEntity::discard);
            force(h, spot, false);
        }).thenSucceed();
    }

    @GameTest(template = "tall_tree")
    public static void twoDeathsOnOneBlockAreToldApartByTheNumber(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        die(h, player, new BlockPos(14, 180, 12), new ItemStack(Items.DIAMOND, 3));
        var place = die(h, player, new BlockPos(14, 180, 12));
        String key = CompanionPlayerDeaths.key(place);
        var second = CompanionPlayerDeaths.offerGuide(player, 2, key);
        h.assertTrue(second.answer().message().contains("№2: выпало: Diamond ×3"), second.answer().message());
        // «Да» to that offer arrives as number 1 with the key: better silent than the other death's contents.
        var accepted = CompanionPlayerDeaths.offerGuide(player, 1, key);
        h.assertTrue(accepted.note().isEmpty() && accepted.destination().equals(place), accepted.note());
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void dearestInAnotherDimensionAndAnOldDeathAreSaidAsTheyAre(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        // A death of an older version: the place alone.
        player.setLastDeathLocation(Optional.of(GlobalPos.of(h.getLevel().dimension(), BlockPos.ZERO)));
        String old = CompanionPlayerDeaths.recall(player).answer().message();
        h.assertTrue(old.equals("Помню. Какой раз тебя интересует?"), old);

        die(h, player, new BlockPos(14, 150, 12), new ItemStack(Items.DIAMOND));
        var place = player.getLastDeathLocation().orElseThrow();
        player.setLastDeathLocation(Optional.of(GlobalPos.of(Level.NETHER, place.pos())));
        CompanionPlayerDeaths.recordDeath(player);
        var list = CompanionPlayerDeaths.recall(player).answer().message();
        // The second record consumed no drops: it says nothing of what fell, and the diamond stays with its own place.
        h.assertTrue(list.contains("№1 в Незере — что выпало, не записано") && list.contains("№2 — выпало: Diamond ×1")
                && list.contains("№3 — что выпало, не записано"), list);
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        player.teleportTo(nether, .5, 100, .5, 0, 0);
        var away = CompanionPlayerDeaths.offerGuide(player, 1, "dearest");
        h.assertTrue(away.destination() == null && away.answer().message().contains("№2")
                && away.answer().message().contains("в обычном мире"), away.answer().message());
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void onlyWholePhrasesAskForTheDearest(GameTestHelper h) {
        var shown = List.of(GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO));
        for (String phrase : new String[]{"Не веди к самой дорогой точке", "Я водил к самой дорогой точке",
                "Веди к самой дорогой точке и копай", "Где больше лута в крепости?", "Не говори, где больше лута",
                "Веди к самым дорогим вещам", "Иди к точке 2 и стой"}) {
            String route = CompanionLocalCommands.route(phrase, "Олег", shown);
            h.assertTrue(route == null || !route.contains("_death"), phrase + " => " + route);
        }
        // Without the list shown these two speak of no death.
        for (String phrase : new String[]{"Где больше лута?", "Иди к точке 2", "Веди туда, где больше лута"}) {
            String route = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue(route == null || !route.contains("_death"), phrase + " => " + route);
        }
        for (String phrase : new String[]{"Веди меня к самой дорогой точке", "Олег, пойдём к самой ценной смерти, пожалуйста",
                "иди на самую жирную точку"}) {
            h.assertTrue("companion work guide_death 1 dearest".equals(CompanionLocalCommands.route(phrase, "Олег")), phrase);
        }
        h.assertTrue("companion work guide_death 1 dearest".equals(
                CompanionLocalCommands.route("веди туда, где больше лута", "Олег", shown)), "Follow-up walk");
        h.succeed();
    }

    private static CompoundTag loot(ServerPlayer player, int index) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .getList("aicompanion:player_death_loot", Tag.TAG_COMPOUND).getCompound(index);
    }

    private static void force(GameTestHelper h, BlockPos around, boolean on) {
        for (int x = (around.getX() - 32) >> 4; x <= (around.getX() + 32) >> 4; x++)
            for (int z = (around.getZ() - 32) >> 4; z <= (around.getZ() + 35) >> 4; z++) h.getLevel().setChunkForced(x, z, on);
    }

    /** The drops just fallen at the block, kept where they are: nobody walks off with them meanwhile. */
    private static List<ItemEntity> still(GameTestHelper h, BlockPos at) {
        var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(1));
        drops.forEach(item -> {
            item.setNoGravity(true);
            item.setDeltaMovement(Vec3.ZERO);
        });
        return drops;
    }

    private static GlobalPos die(GameTestHelper h, ServerPlayer player, BlockPos at, ItemStack... carried) {
        var block = h.absolutePos(at);
        player.teleportTo(block.getX() + .5, block.getY(), block.getZ() + .5);
        player.getInventory().clearContent();
        for (ItemStack stack : carried) player.getInventory().add(stack.copy());
        player.die(h.getLevel().damageSources().generic());
        return player.getLastDeathLocation().orElseThrow();
    }

    private static CompanionActionResult run(ServerPlayer player, String phrase, List<GlobalPos> shown) {
        var action = CompanionLocalCommands.action(CompanionLocalCommands.route(phrase, "Олег", shown));
        return CompanionEvents.executeAction(player, action.type(), action.item(), action.count());
    }
}
