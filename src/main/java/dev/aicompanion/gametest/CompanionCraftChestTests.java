package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionCraftSupply;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/** A craft the bag cannot make takes what it lacks from the chests, and says what is still short (idea UELYJ). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCraftChestTests {
    private static final BlockPos STORE = new BlockPos(11, 1, 8);

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void threeDoorsFromAChestTakeOnlyWhatTheyNeed(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(8, 1, 10), Blocks.CRAFTING_TABLE);
        Container chest = chest(h, STORE, new ItemStack(Items.OAK_PLANKS, 30));
        var run = run(h, companion, doors("oak"), new AtomicBoolean());
        h.succeedWhen(() -> {
            String report = report(h, companion, run);
            h.assertTrue(count(companion, Items.OAK_DOOR) == 3 && count(chest, Items.OAK_PLANKS) == 24 && count(companion, Items.OAK_PLANKS) == 0,
                    "doors " + count(companion, Items.OAK_DOOR) + ", left " + count(chest, Items.OAK_PLANKS) + " | " + report);
            h.assertTrue(report.contains("Взял из сундука: «"), report);
        });
    }

    /** The bench is lacked too: its planks are taken with the rest, and nothing over. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void noBenchTakesItsPlanksToo(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        Container chest = chest(h, STORE, new ItemStack(Items.BIRCH_PLANKS, 30));
        var run = run(h, companion, doors("birch"), new AtomicBoolean());
        h.succeedWhen(() -> {
            String report = report(h, companion, run);
            h.assertTrue(count(companion, Items.BIRCH_DOOR) == 3 && count(chest, Items.BIRCH_PLANKS) == 20, "left " + count(chest, Items.BIRCH_PLANKS) + " | " + report);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void switchOffLeavesTheChestAlone(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.autonomy().setStoresInPlayersChests(false);
        h.setBlock(new BlockPos(8, 1, 10), Blocks.CRAFTING_TABLE);
        Container chest = chest(h, STORE, new ItemStack(Items.SPRUCE_PLANKS, 30));
        var run = run(h, companion, doors("spruce"), new AtomicBoolean());
        h.succeedWhen(() -> {
            String report = report(h, companion, run);
            h.assertTrue(count(chest, Items.SPRUCE_PLANKS) == 30 && count(companion, Items.SPRUCE_DOOR) == 0, report);
            h.assertTrue(report.contains("Не хватает «" + new ItemStack(Items.SPRUCE_LOG).getHoverName().getString() + "»: нужно ещё 2."), report);
        });
    }

    /** Coal for a part is in the chest, the rest and the sticks' wood are nowhere: both are named with their numbers. */
    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void torchesShortOfTwoThingsNameBoth(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        Container chest = chest(h, STORE, new ItemStack(Items.COAL, 5));
        var run = run(h, companion, List.of(new PlannedAction("craft_item", 0, 64, "minecraft:torch")), new AtomicBoolean());
        h.succeedWhen(() -> {
            String report = report(h, companion, run);
            h.assertTrue(count(chest, Items.COAL) + count(companion, Items.COAL) == 5, "coal lost | " + report);
            h.assertTrue(report.contains("«" + new ItemStack(Items.COAL).getHoverName().getString() + "» — 11") && report.contains("брёвна — 2"), report);
            // What he says aloud keeps the things and their numbers too.
            String spoken = CompanionDialogue.summarize(List.of(new PlannedAction("craft_item", 0, 64, "minecraft:torch")), run.join().report());
            h.assertTrue(spoken.contains("— 11") && spoken.contains("брёвна — 2"), "spoken: " + spoken);
        });
    }

    /** A named stack is somebody's keepsake: not taken, and the chest beside it serves nothing of that kind. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void namedStackIsNotTaken(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(8, 1, 10), Blocks.CRAFTING_TABLE);
        ItemStack named = new ItemStack(Items.ACACIA_PLANKS, 30);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("на лодку"));
        Container chest = chest(h, STORE, named);
        var run = run(h, companion, doors("acacia"), new AtomicBoolean());
        h.succeedWhen(() -> {
            String report = report(h, companion, run);
            h.assertTrue(count(chest, Items.ACACIA_PLANKS) == 30, report);
        });
    }

    /** A chest behind walls: the take fails, the craft goes on to say what it lacks, and nothing moves. */
    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void chestOutOfReachStillSaysWhatIsMissing(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(8, 1, 10), Blocks.CRAFTING_TABLE);
        Container chest = chest(h, new BlockPos(13, 1, 8), new ItemStack(Items.JUNGLE_PLANKS, 30));
        for (int x = 11; x <= 15; x++) for (int z = 6; z <= 10; z++) if (x == 11 || x == 15 || z == 6 || z == 10)
            for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        var run = run(h, companion, doors("jungle"), new AtomicBoolean());
        h.succeedWhen(() -> {
            String report = report(h, companion, run);
            h.assertTrue(count(chest, Items.JUNGLE_PLANKS) == 30 && report.contains("Не хватает «" + new ItemStack(Items.JUNGLE_LOG).getHoverName().getString() + "»: нужно ещё 2."), report);
        });
    }

    /** «Стоп» on the way to the chest loses nothing, and «продолжай» takes once, not twice. */
    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void stopThenContinueTakesOnce(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(8, 1, 10), Blocks.CRAFTING_TABLE);
        Container chest = chest(h, new BlockPos(14, 1, 8), new ItemStack(Items.CHERRY_PLANKS, 30));
        AtomicBoolean stop = new AtomicBoolean();
        var first = run(h, companion, doors("cherry"), stop);
        AtomicBoolean stopped = new AtomicBoolean();
        var second = new java.util.concurrent.atomic.AtomicReference<CompletableFuture<CompanionPlanRunner.Outcome>>();
        h.onEachTick(() -> {
            if (companion.activeWorkId() != 0 && !stopped.getAndSet(true)) { stop.set(true); companion.stopGathering(); }
            if (second.get() == null && first.isDone()) {
                var rest = first.join().rest();
                h.assertTrue(count(chest, Items.CHERRY_PLANKS) == 30 && rest.stream().noneMatch(step -> "take_items".equals(step.type())), "rest " + rest);
                second.set(run(h, companion, rest.isEmpty() ? doors("cherry") : rest, new AtomicBoolean()));
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(second.get() != null, "not stopped yet");
            String report = report(h, companion, second.get());
            h.assertTrue(count(companion, Items.CHERRY_DOOR) == 3 && count(chest, Items.CHERRY_PLANKS) == 24, "left " + count(chest, Items.CHERRY_PLANKS) + " | " + report);
        });
    }

    /** The chest of the home is farther than he looks round himself: he walks home to it. */
    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void chestOfTheHomeIsWalkedTo(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.teleportTo(h.absolutePos(new BlockPos(1, 1, 1)).getX() + .5, h.absolutePos(new BlockPos(1, 1, 1)).getY(), h.absolutePos(new BlockPos(1, 1, 1)).getZ() + .5);
        h.setBlock(new BlockPos(2, 1, 2), Blocks.CRAFTING_TABLE);
        Container chest = chest(h, new BlockPos(14, 1, 14), new ItemStack(Items.MANGROVE_PLANKS, 30));
        var owner = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(companion.getOwnerId());
        BlockPos home = h.absolutePos(new BlockPos(12, 1, 12));
        owner.teleportTo(home.getX() + .5, home.getY(), home.getZ() + .5);
        var run = run(h, companion, List.of(new PlannedAction("set_home", 0, 1), doors("mangrove").getFirst()), new AtomicBoolean());
        h.succeedWhen(() -> {
            String report = report(h, companion, run);
            h.assertTrue(count(companion, Items.MANGROVE_DOOR) == 3 && count(chest, Items.MANGROVE_PLANKS) == 24, report);
        });
    }

    /** The line in every shape it is said in: a stop, one thing only, and a part given up by a plan that goes on. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void shortageLineIsSpokenWithItsNumbers(GameTestHelper h) {
        var craft = new PlannedAction("craft_item", 0, 4, "minecraft:chest");
        String one = CompanionDialogue.summarize(List.of(craft), "План остановлен: Не хватает: «Доски» — 4. Не могу сделать «Сундук»: не хватает «Доски». Материалы сохранены.");
        h.assertTrue(one.equals("Не хватает: «Доски» — 4."), "one: " + one);
        String part = CompanionDialogue.summarize(List.of(craft, new PlannedAction("come", 0, 1)),
                CompanionDialogue.PARTIAL_PREFIX + "«Факел»: Не хватает: «Уголь» — 11, брёвна — 2. Не нашёл руду.\nИду к тебе.");
        h.assertTrue(part.contains("«Уголь» — 11, брёвна — 2"), "part: " + part);
        h.succeed();
    }

    /** A take turned away while he finishes something is tried again, not dropped for the mine. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void busyTakeIsRetried(GameTestHelper h) {
        List<String> ran = new java.util.ArrayList<>();
        var port = new CompanionPlanRunner.Port() {
            private boolean busy;
            @Override public String trace() { return "gametest-craft-busy"; }
            @Override public boolean cancelled() { return false; }
            @Override public CompletableFuture<CompanionPlanRunner.State> state(PlannedAction action) {
                var state = new CompanionPlanRunner.State(busy, -1);
                busy = false;
                return CompletableFuture.completedFuture(state);
            }
            @Override public CompletableFuture<Void> pause(int seconds) { return CompletableFuture.completedFuture(null); }
            @Override public CompletableFuture<List<PlannedAction>> craftTakes(PlannedAction craft, boolean forPlayer) {
                return CompletableFuture.completedFuture(ran.isEmpty() ? List.of(new PlannedAction("take_items", 0, 6, "minecraft:oak_planks")) : List.of());
            }
            @Override public CompletableFuture<CompanionPlanRunner.Attempt> run(PlannedAction action) {
                ran.add(action.type());
                boolean turnedAway = ran.size() == 1;
                busy = turnedAway;
                return CompletableFuture.completedFuture(new CompanionPlanRunner.Attempt(turnedAway
                        ? dev.aicompanion.entity.CompanionActionResult.failed("Занят.") : dev.aicompanion.entity.CompanionActionResult.ok("Готово."), !turnedAway));
            }
        };
        CompanionPlanRunner.run(doors("oak"), port).join();
        h.assertTrue(ran.equals(List.of("take_items", "take_items", "craft_item")), "ran " + ran);
        h.succeed();
    }

    /** The bench the take counted on is not there when he comes to craft: the planks of a new one are taken too, no felling. */
    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void benchLostAfterTheTakeIsMadeFromTheChest(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(8, 1, 10), Blocks.CRAFTING_TABLE);
        Container chest = chest(h, STORE, new ItemStack(Items.DARK_OAK_PLANKS, 64));
        var run = run(h, companion, List.of(new PlannedAction("craft_item", 0, 3, "minecraft:chest")), new AtomicBoolean());
        h.onEachTick(() -> {
            if (count(chest, Items.DARK_OAK_PLANKS) < 64) h.setBlock(new BlockPos(8, 1, 10), Blocks.AIR);
        });
        h.succeedWhen(() -> {
            String report = report(h, companion, run);
            h.assertTrue(count(companion, Items.CHEST) == 3 && count(chest, Items.DARK_OAK_PLANKS) == 36, "left " + count(chest, Items.DARK_OAK_PLANKS) + " | " + report);
        });
    }

    /** A log in the bag is sawn: only what it does not cover comes out of the chest. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void ownLogIsSawnBeforeChestPlanksAreTaken(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(8, 1, 10), Blocks.CRAFTING_TABLE);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 1));
        chest(h, STORE, new ItemStack(Items.BIRCH_PLANKS, 64));
        var takes = CompanionCraftSupply.takes(companion, "minecraft:chest", 1, true);
        h.assertTrue(takes.stream().mapToInt(PlannedAction::count).sum() == 4, "takes " + takes);
        h.succeed();
    }

    /** A store room of a thousand stacks: the server thread only copies it, and the count that follows never looks at the world. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void largeStoreRoomIsPlannedOnce(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        List<Item> kinds = List.of(Items.COBBLESTONE, Items.DIRT, Items.SAND, Items.GRAVEL, Items.OAK_PLANKS, Items.BIRCH_PLANKS,
                Items.SPRUCE_PLANKS, Items.JUNGLE_PLANKS, Items.ACACIA_PLANKS);
        for (int x = 1; x <= 13; x += 2) for (int z = 1; z <= 6; z += 1) {
            h.setBlock(new BlockPos(x, 1, z), Blocks.CHEST);
            Container chest = (Container) h.getBlockEntity(new BlockPos(x, 1, z));
            for (int slot = 0; slot < 27; slot++) chest.setItem(slot, new ItemStack(kinds.get((slot + z) % kinds.size()), 20));
        }
        long start = System.nanoTime();
        var count = CompanionCraftSupply.takesLater(companion, "minecraft:chest", 64, true);
        long read = System.nanoTime();
        for (int x = 1; x <= 13; x += 2) for (int z = 1; z <= 6; z += 1) ((Container) h.getBlockEntity(new BlockPos(x, 1, z))).clearContent();
        long counting = System.nanoTime();
        var takes = count.get();
        AICompanionMod.LOGGER.info("craft-supply timing: server thread {} us, off it {} us", (read - start) / 1_000, (System.nanoTime() - counting) / 1_000);
        h.assertTrue(takes.stream().mapToInt(PlannedAction::count).sum() == 516, "takes " + takes);
        h.succeed();
    }

    /**
     * The chain a craft becomes needs more wood than the craft itself (a pickaxe for the coal): it is taken from the chest too,
     * not reported as «брёвна — 1» with eleven logs standing by (ticket 333).
     */
    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void chainOfACraftTakesItsWoodFromTheChest(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(8, 1, 10), Blocks.CRAFTING_TABLE);
        for (int z = 5; z <= 10; z++) h.setBlock(new BlockPos(3, 1, z), Blocks.COAL_ORE); // two to spare
        Container chest = chest(h, STORE, new ItemStack(Items.OAK_LOG, 11));
        var run = run(h, companion, List.of(new PlannedAction("craft_item", 0, 16, "minecraft:torch")), new AtomicBoolean());
        h.succeedWhen(() -> {
            String report = report(h, companion, run);
            // One log is the torches' sticks; the pickaxe's comes from the chest as well.
            h.assertTrue(count(companion, Items.TORCH) == 16 && count(chest, Items.OAK_LOG) <= 9,
                    "torches " + count(companion, Items.TORCH) + ", left " + count(chest, Items.OAK_LOG) + " | " + report);
        });
    }

    /** «Добудь» said by the player is gathered in the world: the chests are for a craft's chain only. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void obtainOrderOfThePlayerAsksNoChest(GameTestHelper h) {
        AtomicBoolean asked = new AtomicBoolean(), gathered = new AtomicBoolean();
        var port = new CompanionPlanRunner.Port() {
            @Override public String trace() { return "gametest-obtain-no-chest"; }
            @Override public boolean cancelled() { return false; }
            @Override public CompletableFuture<CompanionPlanRunner.State> state(PlannedAction action) {
                return CompletableFuture.completedFuture(new CompanionPlanRunner.State(false, -1));
            }
            @Override public CompletableFuture<Void> pause(int seconds) { return CompletableFuture.completedFuture(null); }
            @Override public CompletableFuture<CompanionPlanRunner.Expansion> expand(PlannedAction action) {
                return CompletableFuture.completedFuture(new CompanionPlanRunner.Expansion(gathered.get() ? List.of()
                        : List.of(new PlannedAction("gather_wood", 0, 1, "")), null));
            }
            @Override public CompletableFuture<List<PlannedAction>> chestInstead(PlannedAction gather) {
                asked.set(true);
                return CompletableFuture.completedFuture(List.of());
            }
            @Override public CompletableFuture<CompanionPlanRunner.Attempt> run(PlannedAction action) {
                gathered.set(true);
                return CompletableFuture.completedFuture(new CompanionPlanRunner.Attempt(dev.aicompanion.entity.CompanionActionResult.ok("Готово."), true));
            }
        };
        CompanionPlanRunner.run(List.of(new PlannedAction("obtain_item", 0, 1, "minecraft:oak_log")), port).join();
        h.assertTrue(gathered.get() && !asked.get(), "gathered " + gathered.get() + ", chest asked " + asked.get());
        h.succeed();
    }

    /** A wood to each scene: the arenas stand side by side, and a door takes the planks of its own wood only. */
    private static List<PlannedAction> doors(String wood) {
        return List.of(new PlannedAction("craft_item", 0, 3, "minecraft:" + wood + "_door"));
    }

    private static CompletableFuture<CompanionPlanRunner.Outcome> run(GameTestHelper h, CompanionEntity companion, List<PlannedAction> plan, AtomicBoolean stop) {
        return CompanionPlanRunner.run(plan, new CompanionServerPlanPort(h.getLevel().getServer(), companion.getOwnerId(), "gametest-craft-chest", stop::get));
    }

    private static String report(GameTestHelper h, CompanionEntity companion, CompletableFuture<CompanionPlanRunner.Outcome> run) {
        h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
        return run.join().report().replace('\n', ' ');
    }

    private static Container chest(GameTestHelper h, BlockPos pos, ItemStack stack) {
        h.setBlock(pos, Blocks.CHEST);
        Container chest = (Container) h.getBlockEntity(pos);
        chest.setItem(0, stack);
        return chest;
    }

    private static int count(Container container, Item item) {
        int total = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) if (container.getItem(slot).is(item)) total += container.getItem(slot).getCount();
        return total;
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(5, 1, 8));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setFollowing(false);
        companion.setSearchRadius(16);
        return companion;
    }
}
