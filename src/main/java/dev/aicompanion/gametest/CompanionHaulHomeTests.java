package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** «Отнеси ресурсы домой»: the loot goes into the chests of the home, his own kit stays with him, and he comes back (ticket 62). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHaulHomeTests {
    private static final int STAND = 8, HOME = 48, Z = 64;

    @GameTest(template = "empty", timeoutTicks = 10)
    public static void carryHomePhrasesNeedNoModel(GameTestHelper h) {
        for (String said : new String[] {"отнеси ресурсы домой", "отнеси всё домой", "Олег, отнеси добычу домой", "сложи всё дома",
                "разгрузись дома", "отнеси домой всё это, пожалуйста", "унеси лут домой", "сходи домой разгрузись", "разложи вещи по домашним сундукам"})
            plan(h, said, "resources");
        plan(h, "отнеси камень домой", "stone");
        plan(h, "отнеси все бревна домой", "logs");
        for (String said : new String[] {"не неси ресурсы домой", "отнеси ресурсы домой?", "Вася, отнеси всё домой", "отнеси всё домой и ложись спать",
                "отнеси меня домой", "иди домой", "разгрузись", "сложи всё в сундук", "отнеси кирку домой"}) {
            String command = CompanionLocalCommands.route(said, "Олег");
            h.assertTrue(command == null || !command.endsWith(" home"), said + " → " + command);
        }
        h.succeed();
    }

    /** The whole order from 40 blocks off: home by groups, the kit and a stock stay, a chest away from home is left alone, and back. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void lootGoesToTheChestsOfTheHomeAndHeComesBack(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container logs = chest(h, HOME + 14, Z), stone = chest(h, HOME - 3, Z), foreign = chest(h, STAND + 2, Z + 3);
        logs.setItem(0, new ItemStack(Items.OAK_LOG, 1));
        stone.setItem(0, new ItemStack(Items.COBBLESTONE, 1));
        nameHome(h, c, cell(HOME, Z));
        ItemStack[] bag = {new ItemStack(Items.COBBLESTONE, 40), new ItemStack(Items.OAK_LOG, 20), new ItemStack(Items.TORCH, 20), new ItemStack(Items.ARROW, 10),
                new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.STONE_SWORD), new ItemStack(Items.BREAD, 5),
                new ItemStack(Items.IRON_HELMET), new ItemStack(Items.DIAMOND, 3)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        var link = link(h, c);
        var said = link.submit(actions("отнеси добычу домой"), "", () -> false);
        h.succeedWhen(() -> {
            h.assertTrue(said.isDone(), "Still on the way: " + c.getLastTaskResult() + " at " + h.relativePos(c.blockPosition()));
            h.assertTrue(carried(c, Items.COBBLESTONE) == 32 && carried(c, Items.OAK_LOG) == 16 && carried(c, Items.TORCH) == 16 && carried(c, Items.DIAMOND) == 0,
                    "Stock: " + c.getStoredItemsSummary() + " / " + said.join());
            for (Item kit : new Item[] {Items.ARROW, Items.WATER_BUCKET, Items.IRON_PICKAXE, Items.STONE_SWORD, Items.BREAD, Items.IRON_HELMET})
                h.assertTrue(carried(c, kit) > 0, "Came back without " + kit + ": " + c.getStoredItemsSummary());
            h.assertTrue(count(stone, Items.COBBLESTONE) == 9 && count(logs, Items.OAK_LOG) == 5, "Not by groups: " + said.join());
            h.assertTrue(count(stone, Items.TORCH) + count(logs, Items.TORCH) == 4 && count(stone, Items.DIAMOND) + count(logs, Items.DIAMOND) == 3, "Surplus not home: " + said.join());
            h.assertTrue(foreign.isEmpty(), "A chest away from home was filled");
            h.assertTrue(c.distanceTo(owner(h, c)) < 8, "Did not come back: " + c.distanceTo(owner(h, c)) + " " + said.join());
            link.close();
        });
    }

    /** No chest, a full chest, a home past the walk: each said as it is, and nothing leaves the bag or gets made. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void carryHomeSaysWhyNotAndKeepsTheLoot(GameTestHelper h) {
        CompanionEntity c = setup(h);
        var markers = dev.aicompanion.entity.CompanionMarkers.get(h.getLevel().getServer());
        var nether = markers.add(c.getOwnerId(), "дом", net.minecraft.world.level.Level.NETHER, h.absolutePos(cell(STAND, Z)), 1).marker();
        String away = c.startWork("store_items", "resources", 1, "home").message();
        h.assertTrue(away.contains("в другом измерении"), "A home in another world: " + away);
        markers.remove(c.getOwnerId(), nether.id());
        nameHome(h, c, cell(STAND + 6, Z));
        c.setItem(0, new ItemStack(Items.DIAMOND, 3));
        c.setItem(1, new ItemStack(Items.OAK_PLANKS, 16));
        String[] why = {"нет сундука", "Сундуки дома забиты", "слишком далеко", "нести нечего"};
        int[] stage = {0};
        order(h, c);
        h.onEachTick(() -> {
            if (stage[0] >= why.length || c.isWorking() || c.isGatheringTask()) return;
            String result = c.getLastTaskResult();
            h.assertTrue(result.contains(why[stage[0]]), "Stage " + stage[0] + ": " + result);
            h.assertTrue(stage[0] == 3 || carried(c, Items.DIAMOND) == 3 && carried(c, Items.OAK_PLANKS) == 16, "The loot moved: " + c.getStoredItemsSummary());
            if (++stage[0] == 1) {
                Container full = chest(h, STAND + 8, Z);
                for (int slot = 0; slot < full.getContainerSize(); slot++) full.setItem(slot, new ItemStack(Items.DIRT, 64));
                order(h, c);
            } else if (stage[0] == 2) {
                nameHome(h, c, cell(STAND + 150, Z));
                order(h, c);
            } else if (stage[0] == 3) {
                nameHome(h, c, cell(STAND + 6, Z));
                c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
                c.setItem(1, ItemStack.EMPTY);
                order(h, c);
            }
        });
        h.succeedWhen(() -> h.assertTrue(stage[0] == why.length, "At stage " + stage[0] + ": " + c.getLastTaskResult()));
    }

    /** A reload on the way there keeps the bag; «стой» then «продолжай» finishes the same order, with nothing lost or doubled. */
    @GameTest(template = "large_search", timeoutTicks = 3000)
    public static void stayContinueAndReloadOnTheWayLoseNothing(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container stone = chest(h, HOME - 3, Z);
        nameHome(h, c, cell(HOME, Z));
        c.setItem(0, new ItemStack(Items.DIAMOND, 7));
        var link = link(h, c);
        link.submit(actions("отнеси всё домой"), "", () -> false);
        h.startSequence().thenIdle(30).thenExecute(() -> {
            h.assertTrue(c.isWorking(), "Not on the way: " + c.getLastTaskResult());
            CompoundTag saved = new CompoundTag();
            c.addAdditionalSaveData(saved);
            c.readAdditionalSaveData(saved);
            h.assertTrue(carried(c, Items.DIAMOND) == 7 && stone.isEmpty(), "After the reload: " + c.getStoredItemsSummary());
            link.cancelAll(false);
        }).thenIdle(20).thenExecute(() -> link.submit(actions("отнеси всё домой"), "", () -> false)).thenIdle(30).thenExecute(() -> {
            h.assertTrue(c.isWorking(), "Not on the way again: " + c.getLastTaskResult());
            link.markUrgent(false);
            link.cancelAll(false, false, true);
            CompanionEvents.executeAction(owner(h, c), "wait", "", 1);
        }).thenIdle(40).thenExecute(() -> {
            h.assertTrue(!c.isWorking() && carried(c, Items.DIAMOND) == 7 && stone.isEmpty(), "Did not stay: " + c.getStoredItemsSummary());
            link.submit(actions("продолжай"), "", () -> false);
        }).thenWaitUntil(() -> {
            h.assertTrue(count(stone, Items.DIAMOND) == 7 && carried(c, Items.DIAMOND) == 0, "Not finished: " + c.getLastTaskResult());
            h.assertTrue(!c.isWorking() && c.distanceTo(owner(h, c)) < 8, "Did not come back: " + c.distanceTo(owner(h, c)));
        }).thenExecute(link::close).thenSucceed();
    }

    private static List<PlannedAction> actions(String said) {
        String command = CompanionLocalCommands.route(said, "Олег");
        if (command == null) throw new net.minecraft.gametest.framework.GameTestAssertException("No local command for «" + said + "»");
        return CompanionLocalCommands.actions(command);
    }

    private static void plan(GameTestHelper h, String said, String item) {
        var plan = actions(said);
        h.assertTrue(plan.size() == 2 && "store_items".equals(plan.get(0).type()) && item.equals(plan.get(0).item())
                && "home".equals(plan.get(0).location()) && "come".equals(plan.get(1).type()), said + " → " + plan);
    }

    private static CompanionParkLink link(GameTestHelper h, CompanionEntity c) {
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), c.getOwnerId());
        return link;
    }

    private static void order(GameTestHelper h, CompanionEntity c) {
        var step = actions("отнеси всё домой").getFirst();
        CompanionEvents.executeAction(owner(h, c), step.type(), step.item(), step.count(), "auto", "", step.location());
    }

    private static void nameHome(GameTestHelper h, CompanionEntity c, BlockPos at) {
        ServerPlayer player = owner(h, c);
        player.setPos(h.absoluteVec(at.getCenter()));
        h.assertTrue(CompanionEvents.executeAction(player, "set_home", "", 1).success(), "Home not taken");
        player.teleportTo(c.getX() + 1, c.getY(), c.getZ());
    }

    private static CompanionEntity setup(GameTestHelper h) {
        for (int x = 0; x < 128; x++) for (int z = Z - 12; z < Z + 12; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), STAND, 1, Z);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(c.getX() + 1, c.getY(), c.getZ());
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setSearchRadius(16);
        return c;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }
    private static BlockPos cell(int x, int z) { return new BlockPos(x, 1, z); }

    private static Container chest(GameTestHelper h, int x, int z) {
        h.setBlock(cell(x, z), Blocks.CHEST);
        return (Container) h.getBlockEntity(cell(x, z));
    }

    private static int count(Container container, Item item) {
        int result = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) if (container.getItem(slot).is(item)) result += container.getItem(slot).getCount();
        return result;
    }

    private static int carried(CompanionEntity c, Item item) {
        int result = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) result += c.getItem(slot).getCount();
        return result;
    }
}
