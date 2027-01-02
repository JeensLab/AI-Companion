package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * The owner's own numbers (28.11): the search box is the player's own search distance («Дальность поиска»), across and above
 * and below, capped at 128 — what he sees is the horizon he set, so a block seventy or a hundred across is in a hundred box
 * and the way reaches it, where a box of sixty-four refused it as «за коробкой 64 вбок». The setting and the way's switch are
 * kept in the save across a reload, and the switch off refuses with its reason in the line, never a silent «С этим пока не
 * справился».
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWayRadiusTests {
    private static final int GROUND = 5, FEET = GROUND + 1, HOME = 68, SIDE = 136, TOP = 48;

    /** A pumpkin forty-eight across and twenty-five up is in the owner's box, and the way reaches it. */
    @GameTest(template = "way_wide", timeoutTicks = 4000)
    public static void theBoxIsTheOwnersSixtyFour(GameTestHelper h) {
        flat(h);
        CompanionEntity c = spawn(h);
        h.setBlock(new BlockPos(HOME + 48, FEET + 25, HOME), Blocks.PUMPKIN);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.DIRT, 64));
        var future = new java.util.concurrent.atomic.AtomicReference<CompletableFuture<CompanionPlanRunner.Outcome>>();
        h.onEachTick(() -> {
            if (future.get() != null) return;
            var seen = dev.aicompanion.entity.CompanionObtainLook.of(c, "minecraft:pumpkin");
            if (seen.pending()) return;
            h.assertTrue(seen.some(), "A pumpkin 48 across and 25 up is not in the box: " + seen);
            String line = chosen(c, "minecraft:pumpkin");
            h.assertTrue(line != null, "No way_search line naming the chosen pumpkin: " + journal(c, "way_search"));
            h.assertTrue(line.contains("\"radius\":64") && line.contains("\"depth\":64"), "The box is not sixty-four: " + line);
            h.assertTrue(line.contains("коробка 64 вбок, 64 вверх и 64 вниз"), "The line does not say the box in words: " + line);
            // The way up: a column of the steps it asks, within the thirty-two the reach allows.
            h.assertTrue(line.contains("\"shape\":\"column\""), "A pumpkin 25 up is no column: " + line);
            future.set(run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:pumpkin\",\"count\":1}]"));
        });
        h.succeedWhen(() -> {
            var answer = future.get();
            h.assertTrue(answer != null && answer.isDone() && !answer.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.PUMPKIN) >= 1, "The pumpkin 25 up is not in the bag: " + answer.join().report());
            h.assertBlockPresent(Blocks.AIR, new BlockPos(HOME + 48, FEET + 25, HOME));
        });
    }

    /** A pumpkin eighty across is outside the box, and the line says it exists just outside — not that nothing is there. */
    @GameTest(template = "way_wide", timeoutTicks = 4000)
    public static void aBlockOutsideTheBoxIsSaidOutside(GameTestHelper h) {
        flat(h);
        CompanionEntity c = spawn(h);
        BlockPos far = new BlockPos(HOME + 65, FEET + 2, HOME);
        h.setBlock(far, Blocks.PUMPKIN);
        var seen = dev.aicompanion.entity.CompanionObtainLook.of(c, "minecraft:pumpkin");
        h.assertTrue(!seen.some(), "A pumpkin 65 across is in a sixty-four box: " + seen);
        List<String> lines = journal(c, "way_search").stream().filter(line -> line.contains("\"item\":\"minecraft:pumpkin\"")).toList();
        String outside = lines.stream().filter(line -> line.contains("\"outside\":")).findFirst().orElse(null);
        h.assertTrue(outside != null, "No «за коробкой» line for the pumpkin 65 across: " + lines);
        h.assertTrue(outside.contains("за коробкой 64 вбок есть 1"), "The line does not say the block is just outside the box: " + outside);
        h.assertBlockPresent(Blocks.PUMPKIN, far);
        h.succeed();
    }

    /** His own smaller setting is the box, and the line says so: sixteen across and sixteen up and down, never sixty-four. */
    @GameTest(template = "way_wide", timeoutTicks = 4000)
    public static void hisOwnSmallerRadiusIsTheBoxAndSaysSo(GameTestHelper h) {
        flat(h);
        CompanionEntity c = spawn(h);
        c.setSearchRadius(16);
        // One block past the horizon: the box holds none of it, and the line names it as seen outside, not as absent.
        h.setBlock(new BlockPos(HOME + 17, FEET + 4, HOME), Blocks.PUMPKIN);
        dev.aicompanion.entity.CompanionObtainLook.of(c, "minecraft:pumpkin");
        List<String> lines = journal(c, "way_search").stream().filter(line -> line.contains("\"item\":\"minecraft:pumpkin\"")).toList();
        String line = lines.stream().filter(entry -> entry.contains("\"candidates\":")).findFirst().orElse(null);
        h.assertTrue(line != null, "No search line for the pumpkin 20 across with a sixteen box: " + lines);
        h.assertTrue(line.contains("\"radius\":16") && line.contains("\"depth\":16"), "The box is not sixteen across and up: " + line);
        h.assertTrue(line.contains("коробка 16 вбок, 16 вверх и 16 вниз"), "The box is not said in words: " + line);
        h.assertTrue(line.contains("блоков не нашёл"), "The pumpkin 20 across was found in a sixteen box: " + line);
        String outside = lines.stream().filter(entry -> entry.contains("\"outside\":")).findFirst().orElse(null);
        h.assertTrue(outside != null && outside.contains("за коробкой 16 вбок"), "The block just outside the box is not said: " + lines);
        h.succeed();
    }

    /**
     * The box is as deep as it is wide: in a sixteen box a pumpkin twenty above is not seen at all — a box of sixteen across
     * with sixty-four up was no horizon the player set (28.11).
     */
    @GameTest(template = "way_wide", timeoutTicks = 4000)
    public static void aBlockTwentyUpIsNotInASixteenBox(GameTestHelper h) {
        flat(h);
        CompanionEntity c = spawn(h);
        c.setSearchRadius(16);
        h.setBlock(new BlockPos(HOME, FEET + 20, HOME), Blocks.PUMPKIN);
        var seen = dev.aicompanion.entity.CompanionObtainLook.of(c, "minecraft:pumpkin");
        h.assertTrue(!seen.some(), "A pumpkin 20 up is in a box sixteen up: " + seen);
        List<String> lines = journal(c, "way_search").stream().filter(line -> line.contains("\"item\":\"minecraft:pumpkin\"")).toList();
        String line = lines.stream().filter(entry -> entry.contains("\"candidates\":")).findFirst().orElse(null);
        h.assertTrue(line != null, "No search line for the pumpkin 20 up: " + lines);
        h.assertTrue(line.contains("\"depth\":16") && line.contains("искал в радиусе 16, ничего"), "The depth is not the setting: " + line);
        h.succeed();
    }

    /**
     * A pumpkin seventy above is in the hundred box the owner set, and the picking finds it: one box for the plan and for the
     * hands, never a second, shorter one — a block the plan promised seventy over his head was refused by the picking's own
     * sixty-four before (the judge, 30.11).
     */
    @GameTest(template = "way_high", timeoutTicks = 8000)
    public static void aBlockSeventyUpIsTakenInAHundredBox(GameTestHelper h) {
        flat(h);
        CompanionEntity c = spawn(h);
        c.setSearchRadius(100);
        // Beside the column line, not in it: a block in the column's own cells is no clear column to plan from. The pillar
        // takes absolute cells, the helper's setBlock relative ones.
        BlockPos relative = new BlockPos(HOME + 1, FEET + 70, HOME);
        BlockPos target = h.absolutePos(relative);
        h.setBlock(relative, Blocks.PUMPKIN);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.DIRT, 64));
        c.setItem(2, new ItemStack(Items.DIRT, 64));
        var seen = dev.aicompanion.entity.CompanionObtainLook.of(c, "minecraft:pumpkin");
        h.assertTrue(seen.some(), "A pumpkin 70 up is not in a hundred box: " + seen);
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:pumpkin\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.PUMPKIN) >= 1, "The pumpkin 70 up is not in the bag: " + future.join().report());
            h.assertBlockPresent(Blocks.AIR, relative);
        });
    }

    /** A pumpkin seventy across is in the box when the search is set to a hundred, and the way walks to it and takes it. */
    @GameTest(template = "way_wide", timeoutTicks = 8000)
    public static void aSeventyAcrossIsInTheBoxWhenTheSearchIsSetToAHundred(GameTestHelper h) {
        flat(h);
        CompanionEntity c = spawnAt(h, HOME - 50, HOME);
        c.setSearchRadius(100);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.DIRT, 16));
        BlockPos target = new BlockPos(HOME - 50 + 70, FEET, HOME);
        h.setBlock(target, Blocks.PUMPKIN);
        var future = new java.util.concurrent.atomic.AtomicReference<CompletableFuture<CompanionPlanRunner.Outcome>>();
        h.onEachTick(() -> {
            if (future.get() != null) return;
            var seen = dev.aicompanion.entity.CompanionObtainLook.of(c, "minecraft:pumpkin");
            if (seen.pending()) return;
            h.assertTrue(seen.some(), "A pumpkin 70 across is not in a hundred box: " + seen);
            String line = chosen(c, "minecraft:pumpkin");
            h.assertTrue(line != null, "No way_search line naming the chosen pumpkin: " + journal(c, "way_search"));
            h.assertTrue(line.contains("\"radius\":100") && line.contains("\"depth\":100"), "The box is not a hundred: " + line);
            h.assertTrue(line.contains("коробка 100 вбок, 100 вверх и 100 вниз"), "The line does not say the box in words: " + line);
            h.assertTrue(line.contains("70.0 вбок"), "The line does not say how far across the pumpkin is: " + line);
            h.assertTrue(line.contains("\"shape\":\"walk\""), "The pumpkin 70 across is seen but no way reaches it: " + line);
            future.set(run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:pumpkin\",\"count\":1}]"));
        });
        h.succeedWhen(() -> {
            var answer = future.get();
            h.assertTrue(answer != null && answer.isDone() && !answer.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.PUMPKIN) >= 1, "The pumpkin 70 across is not in the bag: " + answer.join().report());
            h.assertBlockPresent(Blocks.AIR, target);
        });
    }

    /** The box is measured: a pumpkin exactly a hundred across is in it — the way's own answer names it at 100.0 across. */
    @GameTest(template = "way_wide", timeoutTicks = 4000)
    public static void aPumpkinExactlyAHundredAcrossIsInAHundredBox(GameTestHelper h) {
        flat(h);
        CompanionEntity c = spawnAt(h, HOME - 60, HOME);
        c.setSearchRadius(100);
        c.setItem(1, new ItemStack(Items.DIRT, 16));
        BlockPos target = new BlockPos(HOME - 60 + 100, FEET, HOME);
        h.setBlock(target, Blocks.PUMPKIN);
        h.succeedWhen(() -> {
            var seen = dev.aicompanion.entity.CompanionObtainLook.of(c, "minecraft:pumpkin");
            h.assertTrue(!seen.pending() && seen.some(), "A pumpkin exactly 100 across is not in a hundred box: " + seen);
            String line = chosen(c, "minecraft:pumpkin");
            h.assertTrue(line != null, "No way_search line naming the chosen pumpkin: " + journal(c, "way_search"));
            h.assertTrue(line.contains("\"radius\":100") && line.contains("\"depth\":100") && line.contains("\"candidates\":1"),
                    "The box is not a hundred or the pumpkin is not the one seen: " + line);
            h.assertTrue(line.contains("100.0 вбок"), "The chosen pumpkin is not measured at 100.0 across: " + line);
        });
    }

    /** One block past the hundred box: the line says the pumpkin exists just outside it, not that nothing is there. */
    @GameTest(template = "way_wide", timeoutTicks = 4000)
    public static void aBlockJustOutsideTheHundredBoxIsSaidOutside(GameTestHelper h) {
        flat(h);
        CompanionEntity c = spawnAt(h, HOME - 60, HOME);
        c.setSearchRadius(100);
        BlockPos far = new BlockPos(HOME - 60 + 101, FEET, HOME);
        h.setBlock(far, Blocks.PUMPKIN);
        var seen = dev.aicompanion.entity.CompanionObtainLook.of(c, "minecraft:pumpkin");
        h.assertTrue(!seen.some(), "A pumpkin 101 across is in a hundred box: " + seen);
        List<String> lines = journal(c, "way_search").stream().filter(line -> line.contains("\"item\":\"minecraft:pumpkin\"")).toList();
        String outside = lines.stream().filter(line -> line.contains("\"outside\":")).findFirst().orElse(null);
        h.assertTrue(outside != null, "No «за коробкой» line for the pumpkin 101 across: " + lines);
        h.assertTrue(outside.contains("за коробкой 100 вбок есть 1"), "The line does not say the block is just outside: " + outside);
        h.assertBlockPresent(Blocks.PUMPKIN, far);
        h.succeed();
    }

    /** The radius and the way's switch are kept in the save across a reload; the radius is clamped to the setting's own range. */
    @GameTest(template = "empty")
    public static void theRadiusAndTheWaySwitchAreKeptInTheSave(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), HOME, FEET, HOME);
        // The owner's default: sixty-four across, the way on.
        h.assertTrue(c.getSearchRadius() == 64, "A new companion is not sixty-four across: " + c.getSearchRadius());
        h.assertTrue(c.buildWay(), "The way is off for a new companion");
        c.setSearchRadius(96);
        c.setBuildWay(false);
        var tag = new CompoundTag();
        c.addAdditionalSaveData(tag);
        CompanionEntity loaded = h.spawn(AICompanionMod.COMPANION.get(), HOME + 2, FEET, HOME);
        loaded.readAdditionalSaveData(tag);
        h.assertTrue(loaded.getSearchRadius() == 96, "The radius did not survive the save: " + loaded.getSearchRadius());
        h.assertTrue(!loaded.buildWay(), "The way's switch did not survive the save");
        // The setting's own range: sixteen at the least, the game's hundred and twenty-eight at the most.
        loaded.setSearchRadius(4);
        h.assertTrue(loaded.getSearchRadius() == 16, "A radius below sixteen is not clamped: " + loaded.getSearchRadius());
        loaded.setSearchRadius(500);
        h.assertTrue(loaded.getSearchRadius() == 128, "A radius above the game's most is not clamped: " + loaded.getSearchRadius());
        h.succeed();
    }

    /** The way's switch off: a block up the column is refused, and the line says why — «switch off», never a silent nothing. */
    @GameTest(template = "way_wide", timeoutTicks = 4000)
    public static void theWaySwitchOffRefusesAndSaysSo(GameTestHelper h) {
        flat(h);
        CompanionEntity c = spawn(h);
        c.setBuildWay(false);
        h.setBlock(new BlockPos(HOME + 3, FEET + 8, HOME), Blocks.PUMPKIN);
        var seen = dev.aicompanion.entity.CompanionObtainLook.of(c, "minecraft:pumpkin");
        h.assertTrue(!seen.some(), "A pumpkin eight up is reached with the way off: " + seen);
        List<String> lines = journal(c, "way_search").stream().filter(line -> line.contains("\"item\":\"minecraft:pumpkin\"")).toList();
        h.assertTrue(lines.stream().anyMatch(line -> line.contains("switch off")), "The refusal does not say the switch is off: " + lines);
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:pumpkin\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(c, Items.PUMPKIN) == 0, "A pumpkin appeared with the way off: " + report);
            h.assertTrue(report.contains("Рядом не вижу") || report.contains("вижу, но не достать"), "The refusal is not said with its reason: " + report);
            h.assertBlockPresent(Blocks.PUMPKIN, new BlockPos(HOME + 3, FEET + 8, HOME));
        });
    }

    // ---- helpers ----

    private static CompletableFuture<CompanionPlanRunner.Outcome> run(GameTestHelper h, CompanionEntity c, String json) {
        var reply = dev.aicompanion.client.CompanionPlanRequirements.apply("добудь",
                new dev.aicompanion.client.CompanionReply("", dev.aicompanion.client.CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString(json))));
        var result = new CompletableFuture<CompanionPlanRunner.Outcome>();
        // Let the companion stand on the ground for a tick before the order expands: a route search asked from mid-air is «still searching».
        h.runAfterDelay(2, () -> CompanionPlanRunner.run(reply.actions(),
                new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-way-radius", () -> false))
                .whenComplete((outcome, error) -> { if (error != null) result.completeExceptionally(error); else result.complete(outcome); }));
        return result;
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        return spawnAt(h, HOME, HOME);
    }

    /** A companion with his owner beside him at this cell of the arena: the owner is a mock player and the way is on. */
    private static CompanionEntity spawnAt(GameTestHelper h, int x, int z) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), x, FEET, z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(x - 2, FEET, z));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setInvulnerable(true);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(64);
        c.setLifestyle(false, false);
        return c;
    }

    /** The empty arena of the template, floored and walled; the air cells are left as they are. */
    private static void flat(GameTestHelper h) {
        for (int x = 0; x < SIDE; x++) for (int z = 0; z < SIDE; z++) {
            boolean border = x == 0 || x == SIDE - 1 || z == 0 || z == SIDE - 1;
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            for (int y = 1; y <= GROUND; y++) {
                if (border) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
                else h.setBlock(new BlockPos(x, y, z), y == GROUND ? Blocks.GRASS_BLOCK : Blocks.DIRT);
            }
            if (border) for (int y = GROUND + 1; y < TOP; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
    }

    private static String chosen(CompanionEntity c, String item) {
        return journal(c, "way_search").stream().filter(entry -> entry.contains("\"item\":\"" + item + "\"")
                && entry.contains("\"chosen\":\"") && !entry.contains("\"chosen\":\"\"")).findFirst().orElse(null);
    }

    private static List<String> journal(CompanionEntity c, String event) {
        dev.aicompanion.CompanionDiagnostics.flush();
        var directory = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("logs").resolve("aicompanion");
        List<String> lines = new ArrayList<>();
        for (String name : List.of("companion-3.jsonl", "companion-2.jsonl", "companion-1.jsonl", "companion-latest.jsonl")) {
            try { lines.addAll(java.nio.file.Files.readAllLines(directory.resolve(name))); } catch (java.io.IOException | java.io.UncheckedIOException ignored) { }
        }
        return lines.stream().filter(line -> line.contains(c.getUUID().toString()) && line.contains("\"event\":\"" + event + "\"")).toList();
    }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }
}
