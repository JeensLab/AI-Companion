package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionMoveCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMarkers;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** «Перенеси всё из этого сундука на дачу»: there and back until done; nothing is lost or doubled, his own kit stays. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMoveThingsTests {
    private static final int OLD = 10, DACHA = 44, Z = 64;
    private static final List<String> MARKERS = List.of("старый дом", "новый дом", "дача", "склад");

    @GameTest(template = "empty", timeoutTicks = 10)
    public static void movePhrasesNeedNoModel(GameTestHelper h) {
        String[][] said = {
                {"перенеси всё из этого сундука на дачу", "all here|дача"},
                {"Олег, перенеси, пожалуйста, все вещи из этих сундуков на дачу", "all these|дача"},
                {"перенеси вещи из старого дома в новый", "resources старый дом|новый дом"},
                {"а теперь перетащи всё с дачи домой и возвращайся", "all дача|home"},
                {"перевези ресурсы из дома на склад", "resources home|склад"},
                {"перенеси всё из сундука у метки склад на дачу", "all склад|дача"},
        };
        for (String[] one : said) {
            String command = CompanionMoveCommands.route(one[0], "Олег", MARKERS, true);
            h.assertTrue(("companion move " + one[1]).equals(command), one[0] + " → " + command);
            String routed = CompanionLocalCommands.route(one[0], "Олег", MARKERS, true);
            h.assertTrue(("companion move " + one[1]).equals(routed), "Taken by another phrase: " + one[0] + " → " + routed);
        }
        for (String other : new String[] {"не перенеси всё из этого сундука на дачу", "перенеси всё из этого сундука на дачу?",
                "ты перенёс всё из этого сундука на дачу", "перенеси 10 камня из этого сундука на дачу", "перенеси всё из этого сундука на дачу и ложись спать",
                "перенеси всё из этого сундука на дачу, потом спать", "перенеси всё из этого сундука в другой", "перенеси всё из печи на дачу",
                "перенеси всё из этого сундука на луну", "перенеси всё из этого сундука в сундук у метки склад", "перенеси всё с дачи на дачу",
                "перенеси меня из дома на дачу", "перенеси всё домой"}) {
            String command = CompanionMoveCommands.route(other, "Олег", MARKERS, true);
            h.assertTrue(command == null, other + " → " + command);
        }
        h.assertTrue(CompanionMoveCommands.route(said[0][0], "Олег", MARKERS, false) == null, "Switched off, yet taken");
        var plan = CompanionLocalCommands.actions("companion move resources старый дом|новый дом");
        h.assertTrue(plan.size() == 2 && "move:старый дом|новый дом".equals(plan.getFirst().location()) && "come".equals(plan.getLast().type()), "" + plan);
        h.succeed();
    }

    /** More than a bag holds, from two chests into two: his own pickaxe and stone stay with him. */
    @GameTest(template = "large_search", timeoutTicks = 4000)
    public static void severalTripsMoveAllAndKeepHisKit(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container a = chest(h, OLD, Z + 3), b = chest(h, OLD + 2, Z + 3), x = chest(h, DACHA, Z + 3), y = chest(h, DACHA + 2, Z + 3);
        for (int slot = 0; slot < 27; slot++) a.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        for (int slot = 0; slot < 18; slot++) b.setItem(slot, new ItemStack(Items.DIRT, 64));
        b.setItem(20, new ItemStack(Items.IRON_SWORD));
        b.setItem(21, new ItemStack(Items.BREAD, 5));
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(1, new ItemStack(Items.COBBLESTONE, 10));
        var link = link(h, c);
        var said = link.submit(plan("all дача"), "", () -> false);
        h.onEachTick(() -> conserved(h, c, Items.COBBLESTONE, 27 * 64 + 10, a, b, x, y));
        h.succeedWhen(() -> {
            h.assertTrue(said.isDone(), "Still moving: " + c.getLastTaskResult());
            h.assertTrue(a.isEmpty() && b.isEmpty(), "Left behind: " + said.join());
            h.assertTrue(count(x, y, Items.COBBLESTONE) == 27 * 64 && count(x, y, Items.DIRT) == 18 * 64 && count(x, y, Items.IRON_SWORD) == 1
                    && count(x, y, Items.BREAD) == 5, "Not at the dacha: " + said.join());
            h.assertTrue(carried(c, Items.IRON_PICKAXE) == 1 && carried(c, Items.COBBLESTONE) == 10, "Kit: " + c.getStoredItemsSummary());
            h.assertTrue(said.join().contains("Перенёс " + (45 * 64 + 6)), said.join());
            link.close();
        });
    }

    /** «Вещи» are not the tools and the food. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void toolsAndFoodStayUnlessAll(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container a = chest(h, OLD, Z + 3), x = chest(h, DACHA, Z + 3);
        a.setItem(0, new ItemStack(Items.IRON_SWORD));
        a.setItem(1, new ItemStack(Items.BREAD, 5));
        a.setItem(2, new ItemStack(Items.FLINT, 7));
        var link = link(h, c);
        var said = link.submit(plan("resources дача"), "", () -> false);
        h.succeedWhen(() -> {
            h.assertTrue(said.isDone(), "Still moving: " + c.getLastTaskResult());
            h.assertTrue(count(x, Items.FLINT) == 7 && count(a, Items.IRON_SWORD) == 1 && count(a, Items.BREAD) == 5
                    && count(x, Items.IRON_SWORD) == 0, said.join());
            h.assertTrue(said.join().contains("Перенёс 7") && said.join().contains("оставил там") && !said.join().contains("пусто"), said.join());
            link.close();
        });
    }

    /** A full target: told, the rest is in the bag; with room made, the same order puts exactly that away and not his own stone. */
    @GameTest(template = "large_search", timeoutTicks = 3000)
    public static void aFullTargetKeepsTheRestInTheBag(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container a = chest(h, OLD, Z + 3), x = chest(h, DACHA, Z + 3);
        for (int slot = 0; slot < 10; slot++) a.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        for (int slot = 0; slot < 26; slot++) x.setItem(slot, new ItemStack(Items.DIRT, 64));
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 10));
        var link = link(h, c);
        var said = link.submit(plan("all дача"), "", () -> false);
        int[] total = {650};
        h.onEachTick(() -> conserved(h, c, Items.COBBLESTONE, total[0], a, x));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(said.isDone(), "Still moving: " + c.getLastTaskResult())).thenExecute(() -> {
            h.assertTrue(said.join().contains("кончилось место") && said.join().contains("Перенёс 64") && said.join().contains("ещё 576 у меня"), said.join());
            h.assertTrue(carried(c, Items.COBBLESTONE) == 586, c.getStoredItemsSummary());
            total[0] -= count(x, Items.COBBLESTONE);
            x.clearContent();
            var again = link.submit(plan("all дача"), "", () -> false);
            h.assertTrue(!again.isDone(), "Refused: " + c.getLastTaskResult());
        }).thenWaitUntil(() -> {
            h.assertTrue(!c.isWorking() && count(x, Items.COBBLESTONE) == 576, "Cargo not delivered: " + c.getLastTaskResult());
            h.assertTrue(carried(c, Items.COBBLESTONE) == 10, "His own went too: " + c.getStoredItemsSummary());
        }).thenExecute(link::close).thenSucceed();
    }

    /** «Стоп», a reload and «продолжай» again and again on the way, with and without a load: nothing lost, nothing doubled. */
    @GameTest(template = "large_search", timeoutTicks = 6000)
    public static void stopReloadAndContinueLoseNothing(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container a = chest(h, OLD, Z + 3), x = chest(h, DACHA, Z + 3), y = chest(h, DACHA + 2, Z + 3);
        for (int slot = 0; slot < 27; slot++) a.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        Container b = chest(h, OLD + 2, Z + 3);
        for (int slot = 0; slot < 15; slot++) b.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        int total = 42 * 64 + 10;
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 10));
        var link = link(h, c);
        var said = new Object() { java.util.concurrent.CompletableFuture<String> last = link.submit(plan("all дача"), "", () -> false); };
        int[] ticks = {0}, stops = {0};
        h.onEachTick(() -> {
            conserved(h, c, Items.COBBLESTONE, total, a, b, x, y);
            int at = ++ticks[0] % 97;
            if (ticks[0] > 900) return;
            if (at == 60 && c.isWorking()) {
                stops[0]++;
                CompoundTag saved = new CompoundTag();
                c.addAdditionalSaveData(saved);
                c.readAdditionalSaveData(saved);
                link.markUrgent(false);
                link.cancelAll(false, false, true);
                CompanionEvents.executeAction(owner(h, c), "wait", "", 1);
            }
            if (at == 80 && !c.isWorking() && stops[0] > 0 && count(x, y, Items.COBBLESTONE) < total - 10)
                said.last = link.submit(actions("продолжай"), "", () -> false);
        });
        h.succeedWhen(() -> {
            h.assertTrue(stops[0] >= 3 && !c.isWorking() && count(x, y, Items.COBBLESTONE) == total - 10,
                    "At " + count(x, y, Items.COBBLESTONE) + " after " + stops[0] + " stops: " + c.getLastTaskResult());
            h.assertTrue(carried(c, Items.COBBLESTONE) == 10, c.getStoredItemsSummary());
            link.close();
        });
    }

    /** His death on the way: what fell lies on the ground, nothing is doubled, and none of it is cargo any more. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void deathOnTheWayLosesAndDoublesNothing(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container a = chest(h, OLD, Z + 3), x = chest(h, DACHA, Z + 3);
        for (int slot = 0; slot < 10; slot++) a.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        var link = link(h, c);
        link.submit(plan("all дача"), "", () -> false);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(carried(c, Items.COBBLESTONE) == 640, "Not loaded yet"))
                .thenExecute(() -> c.hurt(h.getLevel().damageSources().genericKill(), Float.MAX_VALUE))
                .thenIdle(5).thenExecute(() -> {
                    CompoundTag saved = new CompoundTag();
                    c.addAdditionalSaveData(saved);
                    h.assertTrue(!saved.contains("Moving"), "Cargo after death: " + saved.get("Moving"));
                    int lying = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(cell(OLD, Z))).inflate(40),
                            item -> item.getItem().is(Items.COBBLESTONE)).stream().mapToInt(item -> item.getItem().getCount()).sum();
                    h.assertTrue(lying + count(a, Items.COBBLESTONE) + count(x, Items.COBBLESTONE) == 640, "Fell " + lying);
                    link.close();
                }).thenSucceed();
    }

    /** «Этот сундук» is the one by the player: the next one stays as it was. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void thisChestIsTheOneByThePlayer(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container near = chest(h, OLD, Z + 2), other = chest(h, OLD, Z - 3), x = chest(h, DACHA, Z + 3);
        near.setItem(0, new ItemStack(Items.FLINT, 3));
        other.setItem(0, new ItemStack(Items.FLINT, 5));
        owner(h, c).teleportTo(h.absoluteVec(cell(OLD, Z + 1).getCenter()).x, c.getY(), h.absoluteVec(cell(OLD, Z + 1).getCenter()).z);
        var link = link(h, c);
        var said = link.submit(actions("перенеси всё из этого сундука на дачу"), "", () -> false);
        h.succeedWhen(() -> {
            h.assertTrue(said.isDone(), "Still moving: " + c.getLastTaskResult());
            h.assertTrue(near.isEmpty() && count(x, Items.FLINT) == 3 && count(other, Items.FLINT) == 5, said.join());
            link.close();
        });
    }

    /** A travelling bench of his within reach when the move ends: he packs it, and the world goes on. */
    @GameTest(template = "large_search", timeoutTicks = 2400, batch = "move_bench")
    public static void aTravellingBenchIsPackedAfterTheLastStack(GameTestHelper h) throws ReflectiveOperationException {
        CompanionEntity c = setup(h);
        Container a = chest(h, OLD, Z + 3), x = chest(h, DACHA, Z + 3);
        a.setItem(0, new ItemStack(Items.FLINT, 3));
        h.setBlock(cell(DACHA - 4, Z), Blocks.CRAFTING_TABLE);
        var benches = CompanionEntity.class.getDeclaredField("fieldBenches"); benches.setAccessible(true);
        @SuppressWarnings("unchecked") List<BlockPos> field = (List<BlockPos>) benches.get(c);
        field.add(h.absolutePos(cell(DACHA - 4, Z)));
        var link = link(h, c);
        var said = link.submit(plan("all дача"), "", () -> false);
        h.succeedWhen(() -> {
            h.assertTrue(said.isDone(), "Still moving: " + c.getLastTaskResult());
            h.assertTrue(count(x, Items.FLINT) == 3 && carried(c, Items.CRAFTING_TABLE) == 1, said.join());
            link.close();
        });
    }

    /** «Продолжай» keeps the chest the order began with, whatever the player looks at by then. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void continueKeepsTheFirstChest(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container a = chest(h, OLD - 6, Z), x = chest(h, DACHA, Z + 3);
        a.setItem(0, new ItemStack(Items.FLINT, 3));
        stand(h, c, OLD - 5, Z, OLD - 6, Z);
        var link = link(h, c);
        link.submit(actions("перенеси всё из этого сундука на дачу"), "", () -> false);
        var said = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<String>>();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(carried(c, Items.FLINT) == 3, "Not loaded yet"))
                .thenExecute(() -> stop(h, c, link)).thenIdle(5).thenExecute(() -> {
                    stand(h, c, DACHA, Z + 1, DACHA, Z + 3);
                    said.set(link.submit(actions("продолжай"), "", () -> false));
                }).thenWaitUntil(() -> h.assertTrue(said.get().isDone() && count(x, Items.FLINT) == 3 && a.isEmpty(),
                        "At the dacha " + count(x, Items.FLINT) + ": " + c.getLastTaskResult())).thenExecute(link::close).thenSucceed();
    }

    /** The same words said anew, standing by another chest without aiming at it, mean that chest. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void theSameWordsAnewMeanTheChestByThePlayer(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container a = chest(h, OLD - 7, Z), b = chest(h, OLD + 7, Z), x = chest(h, DACHA, Z + 3);
        a.setItem(0, new ItemStack(Items.FLINT, 3));
        b.setItem(0, new ItemStack(Items.FLINT, 5));
        stand(h, c, OLD - 6, Z, OLD - 7, Z);
        var link = link(h, c);
        link.submit(actions("перенеси всё из этого сундука на дачу"), "", () -> false);
        var said = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<String>>();
        h.startSequence().thenIdle(2).thenExecute(() -> stop(h, c, link)).thenIdle(5).thenExecute(() -> {
            h.assertTrue(carried(c, Items.FLINT) == 0, "Loaded before the stop");
            stand(h, c, OLD + 6, Z, OLD + 6, Z + 6); // looks away from every chest
            said.set(link.submit(actions("перенеси всё из этого сундука на дачу"), "", () -> false));
        }).thenWaitUntil(() -> h.assertTrue(said.get().isDone() && count(x, Items.FLINT) == 5 && count(a, Items.FLINT) == 3,
                "At the dacha " + count(x, Items.FLINT) + ": " + c.getLastTaskResult())).thenExecute(link::close).thenSucceed();
    }

    /** What is left in the bag from one move is not taken along by another, nor after the player took it out himself. */
    @GameTest(template = "large_search", timeoutTicks = 3000)
    public static void theLeftOverBelongsToItsOwnOrder(GameTestHelper h) {
        CompanionEntity c = setup(h);
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "склад", h.getLevel().dimension(), h.absolutePos(cell(29, Z + 1)), 3);
        Container a = chest(h, OLD, Z + 3), x = chest(h, DACHA, Z + 3), y = chest(h, 28, Z + 3);
        for (int slot = 0; slot < 10; slot++) a.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        for (int slot = 0; slot < 27; slot++) x.setItem(slot, new ItemStack(Items.DIRT, 64));
        var link = link(h, c);
        var said = new java.util.concurrent.atomic.AtomicReference<>(link.submit(plan("all дача"), "", () -> false));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(said.get().isDone(), "Still moving: " + c.getLastTaskResult())).thenExecute(() -> {
            a.setItem(0, new ItemStack(Items.FLINT, 3));
            said.set(link.submit(plan("all склад"), "", () -> false));
        }).thenWaitUntil(() -> h.assertTrue(said.get().isDone(), "Still moving: " + c.getLastTaskResult())).thenExecute(() -> {
            h.assertTrue(count(y, Items.FLINT) == 3 && count(y, Items.COBBLESTONE) == 0 && carried(c, Items.COBBLESTONE) == 640, said.get().join());
            // The first order again, then the player takes everything out of the bag window.
            c.clearContent();
            for (int slot = 0; slot < 10; slot++) a.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
            said.set(link.submit(plan("all дача"), "", () -> false));
        }).thenWaitUntil(() -> h.assertTrue(said.get().isDone(), "Still moving: " + c.getLastTaskResult())).thenExecute(() -> {
            h.assertTrue(carried(c, Items.COBBLESTONE) == 640, c.getStoredItemsSummary());
            c.startOpen(owner(h, c));
            c.clearContent();
            c.stopOpen(owner(h, c));
            c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
            x.clearContent();
            said.set(link.submit(plan("all дача"), "", () -> false));
        }).thenWaitUntil(() -> h.assertTrue(said.get().isDone(), "Still moving: " + c.getLastTaskResult())).thenExecute(() -> {
            h.assertTrue(x.isEmpty() && carried(c, Items.COBBLESTONE) == 64, "His own was moved: " + said.get().join());
            link.close();
        }).thenSucceed();
    }

    /** A shield and a sword on the way to the dacha stay in the bag: they are not his to wear. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void aMovedShieldAndSwordAreNotWorn(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container a = chest(h, OLD, Z + 3), x = chest(h, DACHA, Z + 3);
        a.setItem(0, new ItemStack(Items.SHIELD));
        a.setItem(1, new ItemStack(Items.DIAMOND_SWORD));
        var link = link(h, c);
        var said = link.submit(plan("all дача"), "", () -> false);
        h.onEachTick(c::selectWeaponForCombat);
        h.succeedWhen(() -> {
            h.assertTrue(said.isDone(), "Still moving: " + c.getLastTaskResult());
            h.assertTrue(count(x, Items.SHIELD) == 1 && count(x, Items.DIAMOND_SWORD) == 1, "Kept " + c.getMainHandItem() + " " + c.getOffhandItem() + ": " + said.join());
            link.close();
        });
    }

    /** A chest he cannot get to is not a full one. */
    @GameTest(template = "large_search", timeoutTicks = 3000)
    public static void anUnreachableTargetIsNotCalledFull(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container a = chest(h, OLD, Z + 3);
        chest(h, DACHA, Z + 3);
        a.setItem(0, new ItemStack(Items.FLINT, 3));
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (Math.abs(dx) == 2 || Math.abs(dz) == 2)
            for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(DACHA + dx, y, Z + 3 + dz), Blocks.BEDROCK);
        var link = link(h, c);
        var said = link.submit(plan("all дача"), "", () -> false);
        h.succeedWhen(() -> {
            h.assertTrue(said.isDone(), "Still moving: " + c.getLastTaskResult());
            h.assertTrue(said.join().contains("не подобраться") && !said.join().contains("кончилось место"), said.join());
            link.close();
        });
    }

    /** A chest he looks at with a block on its lid: told, and the one beside it is left alone. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void aShutChestIsNotSwappedForItsNeighbour(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container a = chest(h, OLD - 6, Z), b = chest(h, OLD - 6, Z + 2), x = chest(h, DACHA, Z + 3);
        a.setItem(0, new ItemStack(Items.FLINT, 3));
        b.setItem(0, new ItemStack(Items.FLINT, 5));
        h.setBlock(new BlockPos(OLD - 6, 2, Z), Blocks.BEDROCK);
        stand(h, c, OLD - 4, Z, OLD - 6, Z);
        var link = link(h, c);
        var said = link.submit(actions("перенеси всё из этого сундука на дачу"), "", () -> false);
        h.succeedWhen(() -> {
            h.assertTrue(said.isDone(), "Still moving: " + c.getLastTaskResult());
            h.assertTrue(count(b, Items.FLINT) == 5 && x.isEmpty() && said.join().contains("Крышку"), said.join());
            link.close();
        });
    }

    /** One chest of the old house is shut: what it holds is not called gone. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void aShutSourceChestIsNamed(GameTestHelper h) {
        CompanionEntity c = setup(h);
        Container a = chest(h, OLD, Z + 3), b = chest(h, OLD + 3, Z + 3), x = chest(h, DACHA, Z + 3);
        a.setItem(0, new ItemStack(Items.FLINT, 3));
        b.setItem(0, new ItemStack(Items.FLINT, 5));
        h.setBlock(new BlockPos(OLD + 3, 2, Z + 3), Blocks.BEDROCK);
        var link = link(h, c);
        var said = link.submit(plan("all дача"), "", () -> false);
        h.succeedWhen(() -> {
            h.assertTrue(said.isDone(), "Still moving: " + c.getLastTaskResult());
            h.assertTrue(count(x, Items.FLINT) == 3 && said.join().contains("крышку") && !said.join().contains("пусто"), said.join());
            link.close();
        });
    }

    /** The player stands by one cell and looks at a chest. */
    private static void stand(GameTestHelper h, CompanionEntity c, int x, int z, int chestX, int chestZ) {
        var player = owner(h, c);
        var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(x + .5, 1, z + .5));
        player.teleportTo(at.x, at.y, at.z);
        player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, h.absoluteVec(new net.minecraft.world.phys.Vec3(chestX + .5, 1.5, chestZ + .5)));
    }

    private static void stop(GameTestHelper h, CompanionEntity c, CompanionParkLink link) {
        link.markUrgent(false);
        link.cancelAll(false, false, true);
        CompanionEvents.executeAction(owner(h, c), "wait", "", 1);
    }

    private static List<PlannedAction> plan(String order) {
        String[] parts = order.split(" ");
        return CompanionLocalCommands.actions("companion move " + parts[0] + " старый дом|" + parts[1]);
    }

    private static List<PlannedAction> actions(String said) {
        String command = CompanionLocalCommands.route(said, "Олег", MARKERS, true);
        if (command == null) throw new net.minecraft.gametest.framework.GameTestAssertException("No local command for «" + said + "»");
        return CompanionLocalCommands.actions(command);
    }

    private static void conserved(GameTestHelper h, CompanionEntity c, Item item, int total, Container... chests) {
        int sum = carried(c, item);
        for (Container chest : chests) sum += count(chest, item);
        h.assertTrue(sum == total, "Lost or doubled: " + sum + " of " + total + " " + c.getLastTaskResult());
    }

    private static CompanionParkLink link(GameTestHelper h, CompanionEntity c) {
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), c.getOwnerId());
        return link;
    }

    /** A floor, the two markers, him by the old house with the player beside him. */
    private static CompanionEntity setup(GameTestHelper h) {
        for (int x = 0; x < 64; x++) for (int z = Z - 8; z < Z + 8; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), OLD, 1, Z);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(c.getX() + 1, c.getY(), c.getZ());
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setSearchRadius(16);
        var markers = CompanionMarkers.get(h.getLevel().getServer());
        markers.add(c.getOwnerId(), "старый дом", h.getLevel().dimension(), h.absolutePos(cell(OLD + 1, Z + 1)), 1);
        markers.add(c.getOwnerId(), "дача", h.getLevel().dimension(), h.absolutePos(cell(DACHA + 1, Z + 1)), 2);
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

    private static int count(Container first, Container second, Item item) { return count(first, item) + count(second, item); }

    private static int carried(CompanionEntity c, Item item) {
        int result = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) result += c.getItem(slot).getCount();
        return result;
    }
}
