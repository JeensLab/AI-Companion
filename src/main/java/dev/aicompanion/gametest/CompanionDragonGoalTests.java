package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionAgendaView;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFacts;
import dev.aicompanion.entity.CompanionPlaybooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.BuriedTreasurePieces;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * «Победи дракона» past what he can alone: the bow and the arrows are made before the portal, the eyes of what is in the two bags,
 * and the Nether, the fortresses and the End are waited for together instead of ending the goal. The state is compared by its name,
 * so the same scenes run on a main that has no such state.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDragonGoalTests {
    private static final String TOGETHER = "TOGETHER", BATCH = "dragon_goal";
    private static final EquipmentSlot[] ARMOR_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** Each scene in the Nether has a box of its own there: copies of it run side by side. */
    private static final AtomicInteger BOXES = new AtomicInteger();

    @AfterBatch(batch = BATCH) public static void after(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** String, feathers, flint and wood in the bag: the bow and 96 arrows are made while the portal is still to be built, and stand before it in the list. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 2400)
    public static void bowAndArrowsAreMadeBeforeThePortal(GameTestHelper h) {
        var s = scene(h); s.kitWithoutBow();
        s.c.setItem(10, new ItemStack(Items.STRING, 3)); s.c.setItem(11, new ItemStack(Items.STICK, 27));
        s.c.setItem(12, new ItemStack(Items.FEATHER, 24)); s.c.setItem(13, new ItemStack(Items.FLINT, 24));
        s.start();
        var labels = CompanionAgendaView.of(s.c).lines().stream().map(CompanionAgendaView.Line::label).toList();
        h.assertTrue(labels.indexOf("лук и 96 стрел") < labels.indexOf("портал в Незер") && labels.contains("лук и 96 стрел"), "The bow is not before the portal: " + labels);
        h.succeedWhen(() -> h.assertTrue(s.count(Items.BOW) == 1 && s.count(Items.ARROW) == 96, "Bow " + s.count(Items.BOW) + ", arrows " + s.count(Items.ARROW) + ": " + s.told()));
    }

    /**
     * The arrows did not come off (a live run: a full bag) and the bow was put off with the bow in the bag: it is said aloud, not talked over by
     * the next step's name, and the arrows are tried once more before he is led through the portal.
     */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 3000)
    public static void theArrowsPutOffAreTriedAgainBeforeTheNether(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
        var s = scene(h, 4); s.kitWithoutBow(); s.c.setItem(7, new ItemStack(Items.BOW));
        s.start();
        boolean[] given = {false};
        h.onEachTick(() -> {
            if (given[0] || !s.saved().getBoolean("BowPutOff")) return;
            h.assertTrue(s.c.autonomyLine().startsWith("Лук пока отложу"), "The bow was put off without a word: " + s.c.autonomyLine());
            s.c.setItem(10, new ItemStack(Items.STICK, 27)); s.c.setItem(11, new ItemStack(Items.FEATHER, 24)); s.c.setItem(12, new ItemStack(Items.FLINT, 24));
            given[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(given[0] && s.state().equals(TOGETHER) && s.count(Items.ARROW) == 96, "Arrows " + s.count(Items.ARROW) + ": " + s.told());
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** At the End's door without arrows he says so before the player goes in, and «продолжай» sends him for them once more. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 3000)
    public static void atTheEndsDoorTheLackOfArrowsIsSaidAndTheyAreTriedAgain(GameTestHelper h) {
        var s = scene(h); s.kitWithoutBow(); s.c.setItem(7, new ItemStack(Items.BOW)); s.start();
        come(s, "set_out", "trip:nether", "trip:fortress", "eyes", "trip:stronghold");
        boolean[] asked = {false};
        h.onEachTick(() -> {
            if (asked[0] || !s.state().equals(TOGETHER)) return;
            String said = s.order("goal_status").message();
            h.assertTrue(said.contains("вставь очи") && said.contains("стрел нет"), "Called into the End in silence: " + said);
            s.c.setItem(10, new ItemStack(Items.STICK, 27)); s.c.setItem(11, new ItemStack(Items.FEATHER, 24)); s.c.setItem(12, new ItemStack(Items.FLINT, 24));
            s.order("goal_resume");
            asked[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(asked[0] && s.state().equals(TOGETHER) && s.count(Items.ARROW) == 96, "Arrows " + s.count(Items.ARROW) + ": " + s.told());
            h.assertTrue(!s.order("goal_status").message().contains("стрел нет"), "Still said: " + s.order("goal_status").message());
        });
    }

    /** A bag with the 64 arrows the goal used to ask for is topped up to what the dragon takes: two a shot on average, some spent at the crystals. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 2400)
    public static void aBagOf64ArrowsIsToppedUpForTheDragon(GameTestHelper h) {
        var s = scene(h); s.kitWithoutBow(); s.c.setItem(7, new ItemStack(Items.BOW)); s.c.setItem(8, new ItemStack(Items.ARROW, 64));
        s.c.setItem(10, new ItemStack(Items.STICK, 8)); s.c.setItem(11, new ItemStack(Items.FEATHER, 8)); s.c.setItem(12, new ItemStack(Items.FLINT, 8));
        s.start();
        h.succeedWhen(() -> h.assertTrue(s.count(Items.ARROW) == 96, "Arrows " + s.count(Items.ARROW) + ": " + s.told()));
    }

    /** With no feather to be had the 64 of an old save do not stop the goal: the rest is put off and the portal is passed. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 3000)
    public static void sixtyFourArrowsAndNoFeathersDoNotStopTheGoal(GameTestHelper h) {
        // Ground he can dig, and no portal yet: with one lit the next step is the player's, and its words take the place of these in the same tick.
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
        var s = scene(h, 4); s.kitWithoutBow(); s.c.setItem(7, new ItemStack(Items.BOW)); s.c.setItem(8, new ItemStack(Items.ARROW, 64));
        s.c.setItem(10, new ItemStack(Items.STICK, 8)); s.c.setItem(11, new ItemStack(Items.FLINT, 8));
        s.start();
        boolean[] told = {false};
        h.onEachTick(() -> {
            h.assertTrue(s.goal().state() != CompanionAgenda.State.BLOCKED, "The goal stopped: " + s.told());
            if (told[0] || !s.saved().getBoolean("BowPutOff")) return;
            // He has a bow and arrows: what he says is how many, not that he puts the bow off.
            h.assertTrue(s.c.autonomyLine().startsWith("Стрел у меня 64, больше пока не набрать"), "Said: " + s.c.autonomyLine());
            told[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(told[0] && s.state().equals(TOGETHER) && s.count(Items.ARROW) == 64, "Not past the arrows: " + s.told());
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** A goal that set out with 64 arrows is not sent for more at home, though it has what they are made of: the next step is the player's. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void aGoalThatSetOutWith64ArrowsIsNotSentForMore(GameTestHelper h) {
        var s = scene(h); s.kitWithoutBow(); s.c.setItem(7, new ItemStack(Items.BOW)); s.c.setItem(8, new ItemStack(Items.ARROW, 64));
        s.c.setItem(10, new ItemStack(Items.STICK, 8)); s.c.setItem(11, new ItemStack(Items.FEATHER, 8)); s.c.setItem(12, new ItemStack(Items.FLINT, 8));
        s.start();
        s.restore("set_out");
        h.runAtTickTime(400, () -> h.succeedIf(() -> h.assertTrue(s.state().equals(TOGETHER) && s.count(Items.ARROW) == 64, "Went for arrows: " + s.count(Items.ARROW) + " " + s.told())));
    }

    /** A full bag with a bow and 64 arrows: the hunt for feathers has nowhere to put its drop; the rest of the arrows waits, the goal does not stop. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 2400)
    public static void aFullBagPutsOffTheRestOfTheArrows(GameTestHelper h) {
        var s = scene(h); s.kitWithoutBow(); s.c.setItem(7, new ItemStack(Items.BOW)); s.c.setItem(8, new ItemStack(Items.ARROW, 64));
        s.c.setItem(10, new ItemStack(Items.STICK, 8)); s.c.setItem(11, new ItemStack(Items.FLINT, 8));
        for (int slot = 0; slot < s.c.getContainerSize(); slot++) if (s.c.getItem(slot).isEmpty()) s.c.setItem(slot, new ItemStack(Items.COAL, 64));
        h.spawn(EntityType.CHICKEN, 20, 1, 16).setNoAi(true);
        s.start();
        h.onEachTick(() -> h.assertTrue(s.goal().state() != CompanionAgenda.State.BLOCKED, "The goal stopped: " + s.told()));
        h.succeedWhen(() -> h.assertTrue(s.saved().getBoolean("BowPutOff") && s.c.autonomyLine().startsWith("Стрел у меня 64, а сумка полна. "),
                "Said: " + s.c.autonomyLine() + " | " + s.told()));
    }

    /** An hour with no headway while the arrows are the step: they are put off, and the steps after them are not stopped by the same hour. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 3000)
    public static void anHourOverTheArrowsPutsThemOff(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
        var s = scene(h, 4); s.kitWithoutBow(); s.c.setItem(7, new ItemStack(Items.BOW));
        s.c.setItem(8, new ItemStack(Items.ARROW, 64)); s.c.setItem(20, new ItemStack(Items.ARROW, 16));
        s.start();
        // The steps already made count as seen: a higher count than before would start the hour anew.
        set(s, "done", 99); set(s, "workTicks", 20L * 60 * 60);
        boolean[] told = {false};
        h.onEachTick(() -> {
            h.assertTrue(s.goal().state() != CompanionAgenda.State.BLOCKED, "The goal stopped: " + s.told());
            if (told[0] || !s.saved().getBoolean("BowPutOff")) return;
            h.assertTrue(s.c.autonomyLine().startsWith("Стрел у меня 80, больше пока не набрать. "), "Said: " + s.c.autonomyLine());
            told[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(told[0] && s.state().equals(TOGETHER) && s.count(Items.ARROW) == 80, "Not past the arrows: " + s.count(Items.ARROW) + " " + s.told());
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** At the End's door the arrows put off are not made after all while he has some to shoot. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void atTheEndsDoorArrowsPutOffWaitWhileHeCanShoot(GameTestHelper h) {
        var s = scene(h); s.kitWithoutBow(); s.c.setItem(7, new ItemStack(Items.BOW)); s.c.setItem(8, new ItemStack(Items.ARROW, 64));
        s.c.setItem(10, new ItemStack(Items.STICK, 8)); s.c.setItem(11, new ItemStack(Items.FEATHER, 8)); s.c.setItem(12, new ItemStack(Items.FLINT, 8));
        s.start();
        come(s, "set_out", "trip:nether", "trip:fortress", "eyes", "trip:stronghold");
        set(s, "bowPutOff", true);
        h.runAtTickTime(400, () -> h.succeedIf(() -> h.assertTrue(s.state().equals(TOGETHER) && s.count(Items.ARROW) == 64, "Went for arrows: " + s.count(Items.ARROW) + " " + s.told())));
    }

    /** 96 arrows made, 16 left after the Nether: home again, before the way to the stronghold, he digs the flint and makes more. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 6000)
    public static void arrowsSpentInTheNetherAreMadeUpBeforeTheStronghold(GameTestHelper h) {
        var s = scene(h); s.kit(); s.start();
        come(s, "set_out", "trip:nether", "trip:fortress", "eyes");
        boolean[] spent = {false};
        h.onEachTick(() -> {
            if (spent[0] || !s.state().equals(TOGETHER)) return;
            spend(h, s);
            spent[0] = true;
        });
        h.succeedWhen(() -> h.assertTrue(spent[0] && s.count(Items.ARROW) >= 32, "Arrows " + s.count(Items.ARROW) + ": " + s.told()));
    }

    /** «Стоп» in the middle of that try holds the goal, and «продолжай» has him finish it. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 6000)
    public static void stopInTheTryForArrowsAndGoOn(GameTestHelper h) {
        var s = triesBeforeTheStronghold(h);
        int[] step = {0};
        long[] at = {0};
        h.onEachTick(() -> {
            if (step[0] == 0 && trying(s)) {
                s.order("stop");
                h.assertTrue(s.goal().state() == CompanionAgenda.State.HELD, "Stop did not hold the goal: " + s.told());
                step[0] = 1; at[0] = h.getTick();
            } else if (step[0] == 1 && h.getTick() == at[0] + 60) {
                h.assertTrue(s.goal().state() == CompanionAgenda.State.HELD && s.count(Items.ARROW) == 16, "Went on after «стоп»: " + s.told());
                s.order("goal_resume");
                step[0] = 2;
            }
        });
        h.succeedWhen(() -> h.assertTrue(step[0] == 2 && s.count(Items.ARROW) >= 32, "Step " + step[0] + ": " + s.told()));
    }

    /** «За мной» in the middle of the try: he comes along and does not go for the arrows again. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 2000)
    public static void followMeEndsTheTryForArrows(GameTestHelper h) {
        var s = triesBeforeTheStronghold(h);
        long[] at = {0};
        h.onEachTick(() -> {
            if (at[0] == 0 && trying(s)) {
                s.order("follow");
                at[0] = h.getTick();
            } else if (at[0] != 0) {
                s.goal().restOver();
                h.assertTrue(s.state().equals(TOGETHER), "Went for the arrows again: " + s.told());
            }
        });
        h.succeedWhen(() -> h.assertTrue(at[0] != 0 && h.getTick() > at[0] + 200, "No try: " + s.told()));
    }

    /** Nothing to make arrows of, before the portal and before the stronghold: the count is said once and the goal goes on. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 3000)
    public static void arrowsNotToBeGotAreToldOnce(GameTestHelper h) {
        var s = scene(h); s.kitWithoutBow(); s.c.setItem(7, new ItemStack(Items.BOW)); s.c.setItem(8, new ItemStack(Items.ARROW, 16));
        CompanionPortalBuildTests.litPortal(h, 2, 1, 2);
        s.start();
        int[] told = {0}, step = {0};
        String[] last = {""};
        h.onEachTick(() -> {
            h.assertTrue(s.goal().state() != CompanionAgenda.State.BLOCKED, "The goal stopped: " + s.told());
            String line = s.c.autonomyLine();
            if (!line.equals(last[0]) && line.startsWith("Стрел у меня 16")) told[0]++;
            last[0] = line;
            boolean off = s.saved().getBoolean("BowPutOff");
            if (step[0] == 0 && off && s.state().equals(TOGETHER)) {
                come(s, "trip:nether", "trip:fortress", "eyes");
                step[0] = 1;
            } else if (step[0] == 1 && !off) step[0] = 2;
            else if (step[0] == 2 && off && s.state().equals(TOGETHER)) step[0] = 3;
        });
        h.succeedWhen(() -> {
            h.assertTrue(step[0] == 3 && told[0] == 1, "Step " + step[0] + ", told " + told[0] + ": " + s.told());
            h.assertTrue(s.mark("найти крепость Края").equals("CURRENT") && s.count(Items.ARROW) == 16, "Not on the way: " + CompanionAgendaView.of(s.c).lines());
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** A bag with no cell for a chicken's feathers, no arrow at all: the goal does not stop, the stronghold is next. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 3000)
    public static void aFullBagDoesNotStopTheGoalOverNoArrows(GameTestHelper h) {
        var s = scene(h); s.kit(); s.start();
        makings(s, 8); s.c.setItem(8, ItemStack.EMPTY); s.c.setItem(11, ItemStack.EMPTY);
        for (int slot = 0; slot < s.c.getContainerSize(); slot++) if (s.c.getItem(slot).isEmpty()) s.c.setItem(slot, new ItemStack(Items.DIAMOND, 64));
        h.spawn(EntityType.CHICKEN, 20, 1, 16).setNoAi(true);
        come(s, "set_out", "trip:nether", "trip:fortress", "eyes");
        h.onEachTick(() -> h.assertTrue(s.goal().state() != CompanionAgenda.State.BLOCKED, "The goal stopped: " + s.told()));
        h.succeedWhen(() -> {
            h.assertTrue(s.saved().getBoolean("BowPutOff") && s.state().equals(TOGETHER), "Not past the arrows: " + s.told());
            h.assertTrue(s.mark("найти крепость Края").equals("CURRENT"), "Next step: " + CompanionAgendaView.of(s.c).lines());
        });
    }

    /** Before the portal too: they have set out, the arrows are shot, and with the makings in the bag they are made up. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 1200)
    public static void arrowsShortBeforeThePortalAreMadeUp(GameTestHelper h) {
        var s = scene(h); s.kit(); s.start();
        makings(s, 4);
        come(s, "set_out");
        h.succeedWhen(() -> h.assertTrue(s.count(Items.ARROW) == 32, "Arrows " + s.count(Items.ARROW) + ": " + s.told()));
    }

    /** With 64 arrows the makings in the bag are no reason for another step. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void arrowsEnoughAreNotGoneForAgain(GameTestHelper h) {
        var s = scene(h); s.kit(); s.start();
        makings(s, 4); s.c.setItem(8, new ItemStack(Items.ARROW, 64));
        come(s, "set_out", "trip:nether", "trip:fortress", "eyes");
        stays(h, s, 64);
    }

    /** Down in his mine he does not climb out for arrows on the way to the stronghold. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void downInTheMineNoArrowsAreGoneFor(GameTestHelper h) {
        var s = scene(h); s.kit(); s.start();
        makings(s, 4);
        come(s, "set_out", "trip:nether", "trip:fortress", "eyes");
        for (int x = 12; x <= 20; x++) for (int z = 12; z <= 20; z++) h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
        s.c.mineSite().start(s.c.blockPosition().above(8), net.minecraft.core.Direction.EAST);
        h.assertTrue(CompanionFacts.of(s.c).belowMine(), "The scene is not down in a mine");
        stays(h, s, 16);
    }

    /** At the End's door with arrows to shoot there is no step back for more. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void atTheEndsDoorFewArrowsDoNotSendHimBack(GameTestHelper h) {
        var s = scene(h); s.kit(); s.start();
        makings(s, 4); s.c.setItem(8, new ItemStack(Items.ARROW, 48));
        come(s, "set_out", "trip:nether", "trip:fortress", "eyes", "trip:stronghold");
        stays(h, s, 48);
    }

    /** With the player far off nothing is started; the try is there when he is back. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 2000)
    public static void noTryForArrowsWithThePlayerFarOff(GameTestHelper h) {
        var s = scene(h); s.kit(); s.start();
        makings(s, 4);
        come(s, "set_out", "trip:nether", "trip:fortress", "eyes");
        var home = s.p.position();
        var stood = s.c.position();
        var far = h.absoluteVec(new net.minecraft.world.phys.Vec3(-24, 1, -24));
        s.p.teleportTo(far.x, far.y, far.z);
        h.runAtTickTime(200, () -> {
            h.assertTrue(s.count(Items.ARROW) == 16, "Went with the player far off: " + s.told());
            s.p.teleportTo(home.x, home.y, home.z);
            // He has set off after the far player meanwhile.
            s.c.teleportTo(stood.x, stood.y, stood.z);
        });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 200 && s.count(Items.ARROW) == 32, "Arrows " + s.count(Items.ARROW) + ": " + s.told()));
    }

    /** At night nothing is started and nothing waited for; by day he goes. */
    @GameTest(template = "tall_tree", batch = "arrows_night", timeoutTicks = 3000)
    public static void noTryForArrowsAndNoWaitAtNight(GameTestHelper h) {
        h.getLevel().setDayTime(18000);
        // The sky darkens with the level's next tick only: a goal that picks its step in this very one (each twentieth) would still see day.
        h.getLevel().updateSkyBrightness();
        var s = scene(h); s.kitWithoutBow(); s.c.setItem(7, new ItemStack(Items.BOW)); s.c.setItem(8, new ItemStack(Items.ARROW, 16));
        s.start();
        come(s, "set_out", "trip:nether", "trip:fortress", "eyes");
        int[] step = {0};
        h.onEachTick(() -> {
            if (step[0] == 0) {
                h.getLevel().setDayTime(18000);
                if (h.getTick() < 100) return;
                h.assertTrue(s.state().equals(TOGETHER) && !s.saved().getBoolean("BowPutOff"), "Tried at night: " + s.told());
                h.getLevel().setDayTime(1000);
                step[0] = 1;
            }
        });
        h.succeedWhen(() -> h.assertTrue(step[0] == 1 && s.saved().getBoolean("BowPutOff") && s.state().equals(TOGETHER), "Step " + step[0] + ", waits: " + s.told()));
    }

    /** 16 arrows, the feathers and sticks for one lot, a flint short, and gravel to dig it from. */
    private static void spend(GameTestHelper h, Scene s) {
        makings(s, 3);
        s.c.setItem(13, new ItemStack(Items.STONE_SHOVEL));
        for (int x = 20; x < 24; x++) for (int z = 14; z < 18; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.GRAVEL);
    }

    private static void makings(Scene s, int flint) {
        s.c.setItem(7, new ItemStack(Items.BOW)); s.c.setItem(8, new ItemStack(Items.ARROW, 16)); s.c.setItem(20, ItemStack.EMPTY);
        s.c.setItem(10, new ItemStack(Items.STICK, 4)); s.c.setItem(11, new ItemStack(Items.FEATHER, 4)); s.c.setItem(12, new ItemStack(Items.FLINT, flint));
    }

    private static Scene triesBeforeTheStronghold(GameTestHelper h) {
        var s = scene(h); s.kit(); s.start();
        spend(h, s);
        come(s, "set_out", "trip:nether", "trip:fortress", "eyes");
        return s;
    }

    /** The one more try for the arrows is under way. */
    private static boolean trying(Scene s) { return !s.state().equals(TOGETHER) && CompanionAgenda.running(s.p.getUUID()); }

    private static void stays(GameTestHelper h, Scene s, int arrows) {
        h.onEachTick(() -> {
            if (h.getTick() > 20) h.assertTrue(s.state().equals(TOGETHER) && s.count(Items.ARROW) == arrows, "Went for arrows: " + s.count(Items.ARROW) + " " + s.told());
        });
        h.runAtTickTime(300, h::succeed);
    }

    private static void set(Scene s, String name, Object value) {
        try {
            var field = CompanionAgendaData.Goal.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(s.goal(), value);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    /** The places the two have come to, put into the goal as its record keeps them. */
    @SuppressWarnings("unchecked")
    private static void come(Scene s, String... keys) {
        try {
            var field = CompanionAgendaData.Goal.class.getDeclaredField("reached");
            field.setAccessible(true);
            ((java.util.Set<String>) field.get(s.goal())).addAll(List.of(keys));
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    /** No spider about for the string: the bow is put off and the portal goes up, the goal does not stop at it. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 3000)
    public static void withNoSpiderAboutTheBowIsPutOffAndThePortalIsBuilt(GameTestHelper h) {
        // Ground he can dig: the bottom of the portal's frame goes into it.
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
        var s = scene(h, 4); s.kitWithoutBow();
        s.c.setItem(10, new ItemStack(Items.ARROW, 64)); s.c.setItem(20, new ItemStack(Items.ARROW, 32));
        s.start();
        h.onEachTick(() -> h.assertTrue(s.goal().state() != CompanionAgenda.State.BLOCKED, "The goal stopped: " + s.told()));
        h.succeedWhen(() -> {
            h.assertTrue(s.state().equals(TOGETHER) && s.count(Items.BOW) == 0, "Not past the portal: " + s.told());
            h.assertTrue(s.mark("портал в Незер").equals("DONE") && !s.mark("лук и 96 стрел").equals("DONE"), "Steps: " + CompanionAgendaView.of(s.c).lines());
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** All he can do alone is done: the goal waits for the player with one next step, counts no failure and leaves him free for his other deeds. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 400)
    public static void theGoalWaitsForTheTripTogetherInsteadOfStopping(GameTestHelper h) {
        var s = scene(h); s.kit(); CompanionPortalBuildTests.litPortal(h, 2, 1, 2);
        s.start();
        h.succeedWhen(() -> {
            h.assertTrue(s.state().equals(TOGETHER) && !CompanionAgenda.suppressesDeeds(s.c), "Not waiting together: " + s.told());
            String status = s.order("goal_status").message(), line = CompanionAgendaView.line(s.c);
            h.assertTrue(status.contains("поход в Незер") && !status.contains("не умею") && line.contains("поход в Незер") && !line.contains("не умею"), "Next step: " + status + " | " + line);
            h.assertTrue(CompanionAgendaView.of(s.c).lines().stream().filter(l -> l.mark() == CompanionAgendaView.Mark.CURRENT).map(CompanionAgendaView.Line::label).toList()
                    .equals(List.of("поход в Незер")), "Current step on the screen: " + CompanionAgendaView.of(s.c).lines());
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** «За мной» on the way to the portal is the goal's own way and does not hold it; «стой» does, until «продолжай». */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void followMeDoesNotHoldTheTripButStopDoes(GameTestHelper h) {
        var s = scene(h); s.kit(); CompanionPortalBuildTests.litPortal(h, 2, 1, 2);
        s.start();
        int[] step = {0};
        h.onEachTick(() -> {
            if (step[0] == 0 && s.state().equals(TOGETHER)) {
                for (String along : List.of("follow", "come", "protect", "stop_protect")) {
                    s.order(along);
                    h.assertTrue(s.state().equals(TOGETHER), "«" + along + "» held the goal: " + s.told());
                }
                s.order("stop");
                h.assertTrue(s.goal().state() == CompanionAgenda.State.HELD, "Stop did not hold the goal: " + s.told());
                s.order("goal_resume");
                h.assertTrue(s.goal().state() == CompanionAgenda.State.ACTIVE, "«Продолжай» did not take it up: " + s.told());
                step[0] = 1;
            } else if (step[0] == 1 && s.state().equals(TOGETHER)) step[0] = 2;
        });
        h.succeedWhen(() -> { h.assertTrue(step[0] == 2, "Step " + step[0] + ": " + s.told()); CompanionPortalBuildTests.putOut(h); });
    }

    /** With the player in the Nether the trip is done, what is made at home is not asked for there; with a blaze about he takes its rods himself. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 3000)
    public static void inTheNetherTheTripIsDoneAndHeTakesTheRods(GameTestHelper h) {
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos base = new BlockPos(4032 + 128 * BOXES.getAndIncrement(), 150, 3104);
        box(nether, base);
        Scene[] made = {null};
        int[] step = {0};
        h.onEachTick(() -> {
            if (made[0] == null) {
                if (!nether.areEntitiesLoaded(new ChunkPos(base).toLong())) return;
                made[0] = in(h, nether, base);
                // Not the whole kit: he has eaten on the way, and the water boiled away.
                made[0].gear(); made[0].forBlazes();
                made[0].c.setItem(5, new ItemStack(Items.ENDER_PEARL, 15)); made[0].c.setItem(6, new ItemStack(Items.BLAZE_ROD, 5));
                made[0].start();
                return;
            }
            var s = made[0];
            h.assertTrue(s.goal().state() != CompanionAgenda.State.BLOCKED, "The goal stopped: " + s.told());
            if (step[0] == 0 && s.state().equals(TOGETHER) && s.mark("найти крепость Незера").equals("CURRENT")) {
                h.assertTrue(s.mark("поход в Незер").equals("DONE"), "The trip is not done in the Nether: " + CompanionAgendaView.of(s.c).lines());
                for (int i = 0; i < 6; i++) blaze(nether, base, i);
                fortress(nether, base);
                step[0] = 1;
            }
            // A blaze drops a rod every other time: six in a row left none in one copy of sixteen, so the fallen are replaced till he has it.
            if (step[0] == 1 && h.getTick() % 40 == 0 && s.count(Items.ENDER_EYE) + s.count(Items.BLAZE_POWDER) + 2 * s.count(Items.BLAZE_ROD) < 15
                    && nether.getEntitiesOfClass(Blaze.class, new AABB(base).expandTowards(16, 10, 16), Entity::isAlive).size() < 3) blaze(nether, base, (int) (h.getTick() / 40 % 6));
        });
        h.succeedWhen(() -> {
            h.assertTrue(step[0] == 1, "Never at the fortress step: " + (made[0] == null ? "not loaded" : made[0].told()));
            var s = made[0];
            // The rods past the fifth are his own kills', and the fifteen eyes (three to spare for the throws) come of the bag.
            h.assertTrue(s.count(Items.ENDER_EYE) == 15, "Eyes " + s.count(Items.ENDER_EYE) + ", rods " + s.count(Items.BLAZE_ROD) + ": " + s.told());
            h.assertTrue(s.state().equals(TOGETHER) && s.mark("найти крепость Края").equals("CURRENT"), "Next step: " + s.told());
            // «Веди к крепости» here would be the Nether's own fortress: the way home is named first.
            h.assertTrue(s.order("goal_status").message().contains("Она в обычном мире: скажи «веди к порталу»"), "Sent to the wrong fortress: " + s.order("goal_status").message());
            s.leave(h);
            nether.setChunkForced(new ChunkPos(base).x, new ChunkPos(base).z, false);
        });
    }

    /** The player picks up the rods: the hunt goes on while the two bags are short of them, and ends once they are not, though Oleg's own are fewer. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 6000)
    public static void rodsThePlayerPickedUpEndTheHunt(GameTestHelper h) {
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos base = new BlockPos(4032 + 128 * BOXES.getAndIncrement(), 150, 3104);
        box(nether, base);
        // The ground about the box is made here, not while the scene's ticks run: the test server ticks in under a millisecond and new
        // Nether ground takes real time, up to 1166 of 1200 ticks on a fresh world (review #689). The hunt itself takes about a hundred.
        var home = new ChunkPos(base);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) nether.getChunk(home.x + x, home.z + z);
        Scene[] made = {null};
        long[] step = {0, 0};
        h.onEachTick(() -> {
            if (made[0] == null) {
                if (!nether.isPositionEntityTicking(base) || !nether.areEntitiesLoaded(home.toLong())) return;
                made[0] = in(h, nether, base);
                made[0].gear(); made[0].forBlazes();
                made[0].c.setItem(5, new ItemStack(Items.ENDER_PEARL, 15)); made[0].c.setItem(6, new ItemStack(Items.BLAZE_ROD, 5));
                made[0].start();
                return;
            }
            var s = made[0];
            h.assertTrue(s.goal().state() != CompanionAgenda.State.BLOCKED, "The goal stopped: " + s.told());
            if (step[0] == 0 && s.state().equals(TOGETHER) && s.mark("найти крепость Незера").equals("CURRENT")) {
                // Whole blazes: he does not kill them all before the player's rods are counted.
                for (int i = 0; i < 6; i++) blaze(nether, base, i);
                nether.getEntitiesOfClass(Blaze.class, new AABB(base).expandTowards(16, 10, 16)).forEach(blaze -> blaze.setHealth(blaze.getMaxHealth()));
                fortress(nether, base);
                step[0] = 1;
            } else if (step[0] == 1 && s.c.hasActiveWorkOrder() && CompanionAgenda.running(s.p.getUUID())) {
                s.p.getInventory().add(new ItemStack(Items.BLAZE_ROD, 2));
                step[0] = 2; step[1] = h.getTick();
            } else if (step[0] == 2 && h.getTick() >= step[1] + 30) {
                // A rod of his own kill may have made the third already.
                h.assertTrue(CompanionAgenda.running(s.p.getUUID()) || s.count(Items.BLAZE_ROD) > 5, "Seven rods of eight and the hunt is over: " + s.told());
                s.p.getInventory().add(new ItemStack(Items.BLAZE_ROD));
                step[0] = 3; step[1] = h.getTick();
            } else if (step[0] == 3 && h.getTick() >= step[1] + 60) {
                h.assertTrue(!CompanionAgenda.running(s.p.getUUID()) && !s.c.hasActiveWorkOrder(), "He hunts on with eight rods between them: " + s.told());
                h.assertTrue(s.count(Items.BLAZE_ROD) < 8 && !nether.getEntitiesOfClass(Blaze.class, new AABB(base).expandTowards(16, 10, 16), Entity::isAlive).isEmpty(),
                        "He got them all himself: " + s.told());
                h.assertTrue(s.mark("8 огненных стержней").equals("DONE"), "The rods are not counted: " + CompanionAgendaView.of(s.c).lines());
                step[0] = 4;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(step[0] == 4, "Step " + step[0] + ": " + (made[0] == null ? "not loaded" : made[0].told()));
            made[0].leave(h);
            nether.setChunkForced(home.x, home.z, false);
        });
    }

    /** Among blazes with a rod too few he fights on without a word; with the rods enough he says once that it is time to leave. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 3000)
    public static void withRodsEnoughHeCallsThePlayerAwayFromTheBlazes(GameTestHelper h) {
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos base = new BlockPos(4032 + 128 * BOXES.getAndIncrement(), 150, 3104);
        box(nether, base);
        var home = new ChunkPos(base);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) nether.getChunk(home.x + x, home.z + z);
        Scene[] made = {null};
        long[] step = {0, 0, 0, -1};
        h.onEachTick(() -> {
            if (made[0] == null) {
                if (!nether.isPositionEntityTicking(base) || !nether.areEntitiesLoaded(home.toLong())) return;
                made[0] = in(h, nether, base);
                made[0].gear(); made[0].forBlazes();
                made[0].c.setItem(5, new ItemStack(Items.ENDER_PEARL, 3)); made[0].c.setItem(6, new ItemStack(Items.BLAZE_ROD, 7));
                fortress(nether, base);
                made[0].start();
                return;
            }
            var s = made[0];
            boolean said = s.c.autonomyLine().startsWith("Стержней хватит");
            if (said && s.c.autonomyLineSerial() != step[3]) { step[2]++; step[3] = s.c.autonomyLineSerial(); }
            // The spawner: one falls, another comes.
            if (h.getTick() % 20 == 0 && nether.getEntitiesOfClass(Blaze.class, new AABB(base).expandTowards(16, 10, 16), Entity::isAlive).size() < 3) {
                blaze(nether, base, (int) (h.getTick() / 20 % 6));
                nether.getEntitiesOfClass(Blaze.class, new AABB(base).expandTowards(16, 10, 16)).forEach(blaze -> blaze.setHealth(blaze.getMaxHealth()));
            }
            // His own kills drop rods too: till the player hands some over the two have too few.
            if (step[0] == 0) {
                nether.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(base).inflate(16)).forEach(Entity::discard);
                if (!(s.c.getTarget() instanceof Blaze) || h.getTick() < 200) return;
                h.assertTrue(step[2] == 0 && s.count(Items.BLAZE_ROD) <= 7, "Called away with seven rods of eight: " + s.told());
                s.p.getInventory().add(new ItemStack(Items.BLAZE_ROD, 6));
                step[0] = 1; step[1] = h.getTick();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(step[0] == 1 && h.getTick() >= step[1] + 400, "Step " + step[0] + ": " + (made[0] == null ? "not loaded" : made[0].told()));
            h.assertTrue(step[2] == 1, "Said " + step[2] + " times: " + made[0].told() + " / " + made[0].c.autonomyLine());
            h.assertTrue(made[0].state().equals(TOGETHER) || made[0].state().equals("ACTIVE"), "The goal stopped: " + made[0].told());
            h.assertTrue(reachedAfterReload(h, made[0].p).contains("rods_said"), "Said once a goal: after the world is opened again he would say it once more");
            made[0].leave(h);
            nether.setChunkForced(home.x, home.z, false);
        });
    }

    /** A blaze just killed is still his target for a while: the word about the rods is not said then, or the goal's next words take its place in the same tick. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 3000)
    public static void theWordAboutTheRodsIsNotTalkedOverByTheNextStep(GameTestHelper h) {
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos base = new BlockPos(4032 + 128 * BOXES.getAndIncrement(), 150, 3104);
        box(nether, base);
        var home = new ChunkPos(base);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) nether.getChunk(home.x + x, home.z + z);
        Scene[] made = {null};
        Blaze[] blaze = {null};
        long[] step = {0, 0};
        h.onEachTick(() -> {
            if (made[0] == null) {
                if (!nether.isPositionEntityTicking(base) || !nether.areEntitiesLoaded(home.toLong())) return;
                made[0] = in(h, nether, base);
                made[0].gear(); made[0].forBlazes();
                made[0].c.setItem(5, new ItemStack(Items.ENDER_PEARL, 3)); made[0].c.setItem(6, new ItemStack(Items.BLAZE_ROD, 7));
                fortress(nether, base);
                made[0].start();
                return;
            }
            var s = made[0];
            if (step[0] == 0) {
                if (!s.state().equals(TOGETHER) || !s.mark("найти крепость Незера").equals("DONE")) return;
                s.p.getInventory().add(new ItemStack(Items.BLAZE_ROD));
                blaze[0] = EntityType.BLAZE.create(nether);
                blaze[0].moveTo(base.getX() + 8.5, base.getY() + 1, base.getZ() + 8.5);
                blaze[0].setHealth(0);
                step[0] = 1; step[1] = h.getTick();
            }
            if (step[0] == 1 && h.getTick() >= step[1] + 60) {
                blaze[0].setHealth(blaze[0].getMaxHealth());
                step[0] = 2; step[1] = h.getTick();
            }
            s.c.setTarget(blaze[0]);
        });
        h.succeedWhen(() -> {
            h.assertTrue(step[0] == 2 && h.getTick() >= step[1] + 40, "Step " + step[0] + ": " + (made[0] == null ? "not loaded" : made[0].told()));
            h.assertTrue(made[0].c.autonomyLine().startsWith("Стержней хватит"), "Not said: " + made[0].told() + " / " + made[0].c.autonomyLine());
            made[0].leave(h);
            nether.setChunkForced(home.x, home.z, false);
        });
    }

    /** What the goal of this player holds as reached once the world is saved and opened again. */
    private static List<String> reachedAfterReload(GameTestHelper h, net.minecraft.world.entity.player.Player player) {
        var registries = h.getLevel().registryAccess();
        var saved = CompanionAgendaData.get(h.getLevel().getServer()).save(new net.minecraft.nbt.CompoundTag(), registries);
        var goals = CompanionAgendaData.load(saved, registries).save(new net.minecraft.nbt.CompoundTag(), registries).getList("Active", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < goals.size(); i++) if (goals.getCompound(i).getUUID("Owner").equals(player.getUUID()))
            return goals.getCompound(i).getList("Reached", net.minecraft.nbt.Tag.TAG_STRING).stream().map(net.minecraft.nbt.Tag::getAsString).toList();
        throw new IllegalStateException("The goal was not loaded");
    }

    /** Rods with him and pearls with the player: the two bags are enough, the Nether is not asked for, he makes no eye of another's pearls and says what to give him. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 1200)
    public static void theEyesAreMadeOfBothBagsAndWhatIsMissingIsNamed(GameTestHelper h) {
        var s = scene(h); s.kit(); CompanionPortalBuildTests.litPortal(h, 2, 1, 2);
        s.c.setItem(12, new ItemStack(Items.BLAZE_ROD, 8)); s.c.setItem(13, new ItemStack(Items.ENDER_PEARL, 5));
        s.p.getInventory().add(new ItemStack(Items.ENDER_PEARL, 10));
        s.start();
        int[] step = {0};
        long[] left = {0, 0};
        h.onEachTick(() -> {
            if (step[0] == 1 && h.getTick() >= left[0] + 60) {
                h.assertTrue(s.c.autonomyLineSerial() == left[1] && s.state().equals(TOGETHER), "With the player's bag gone from sight he counts anew: " + s.told());
                s.p.teleportTo(s.c.getX() - 5, s.c.getY(), s.c.getZ() - 5);
                s.p.getInventory().clearContent();
                s.c.setItem(14, new ItemStack(Items.ENDER_PEARL, 10));
                step[0] = 2;
            }
            if (step[0] != 0 || !s.state().equals(TOGETHER)) return;
            String said = s.order("goal_status").message();
            h.assertTrue(s.count(Items.ENDER_EYE) == 5 && s.mark("поход в Незер").equals("DONE") && said.contains("жемчужин Края — 10") && !said.contains("огненных стержней —"),
                    "Eyes " + s.count(Items.ENDER_EYE) + ": " + said);
            // Off to one side for three seconds: the wait stays as it is, nothing new is said.
            s.p.teleportTo(s.c.getX() - 60, s.c.getY(), s.c.getZ());
            left[0] = h.getTick(); left[1] = s.c.autonomyLineSerial();
            step[0] = 1;
        });
        h.succeedWhen(() -> {
            h.assertTrue(step[0] == 2 && s.count(Items.ENDER_EYE) == 15 && s.count(Items.ENDER_PEARL) == 0, "Eyes " + s.count(Items.ENDER_EYE) + ": " + s.told());
            h.assertTrue(s.state().equals(TOGETHER) && s.mark("найти крепость Края").equals("CURRENT"), "Next step: " + s.told());
            // An eye thrown for the way is no eye to make again.
            s.c.clearContent(); s.gear();
            h.assertTrue(s.mark("15 очей Края").equals("DONE") && s.mark("поход в Незер").equals("DONE"), "The eyes were asked for again: " + CompanionAgendaView.of(s.c).lines());
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** A goal saved by the version that stopped at «дальше пока не умею» goes on by itself; the steps made together are kept in the save. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void anOldSaveGoesOnAndTheStepsMadeTogetherAreKept(GameTestHelper h) {
        var s = scene(h); s.kit(); CompanionPortalBuildTests.litPortal(h, 2, 1, 2);
        s.start();
        CompoundTag old = s.saved();
        old.putString("State", "BLOCKED");
        old.putString("Reason", "дальше пока не умею: поход в Незер, найти крепость Незера, 7 огненных стержней.");
        old.putString("Announced", "portal");
        var loaded = s.load(old);
        h.assertTrue(loaded != null && loaded.state() == CompanionAgenda.State.ACTIVE && loaded.id().equals(s.goal().id()), "The old goal stands: " + (loaded == null ? null : loaded.state() + " " + loaded.reason()));
        // Another reason to stand is the player's to clear, as before.
        old.putString("Reason", "давно нет продвижения.");
        h.assertTrue(s.load(old).state() == CompanionAgenda.State.BLOCKED, "A goal stopped for another reason woke by itself");
        h.succeedWhen(() -> {
            h.assertTrue(s.state().equals(TOGETHER), "Not waiting together: " + s.told());
            CompoundTag now = s.saved();
            var reached = now.getList("Reached", Tag.TAG_STRING);
            reached.add(net.minecraft.nbt.StringTag.valueOf("trip:nether")); reached.add(net.minecraft.nbt.StringTag.valueOf("no:such"));
            now.put("Reached", reached);
            var again = s.data(now).save(new CompoundTag(), h.getLevel().registryAccess()).getList("Active", Tag.TAG_COMPOUND).getCompound(0);
            String kept = again.getList("Reached", Tag.TAG_STRING).toString();
            h.assertTrue(again.getString("State").equals(TOGETHER) && kept.contains("trip:nether") && !kept.contains("no:such"), "Not kept: " + again);
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** «Стой здесь», then «продолжай» while he waits to be led: he comes along again. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void afterStayAndGoOnHeFollows(GameTestHelper h) {
        var s = scene(h); s.kit(); CompanionPortalBuildTests.litPortal(h, 2, 1, 2); s.start();
        int[] step = {0};
        long[] at = {0};
        h.onEachTick(() -> {
            if (step[0] == 0 && s.state().equals(TOGETHER)) { s.order("wait"); s.order("goal_resume"); step[0] = 1; }
            else if (step[0] == 1 && s.state().equals(TOGETHER)) { step[0] = 2; at[0] = h.getTick(); s.p.teleportTo(s.c.getX() - 12, s.c.getY(), s.c.getZ() - 12); }
        });
        h.succeedWhen(() -> {
            h.assertTrue(step[0] == 2 && h.getTick() > at[0] + 200, "Step " + step[0] + ": " + s.told());
            h.assertTrue(s.c.isFollowing() && s.c.distanceTo(s.p) < 8, "He stands, distance " + s.c.distanceTo(s.p) + ": " + s.told());
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** The player gone ahead into another world while the goal was at the common road: it waits for him together, with no term. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void thePlayerGoneAheadIsWaitedForTogether(GameTestHelper h) {
        var s = scene(h); s.kit(); CompanionPortalBuildTests.litPortal(h, 2, 1, 2); s.start();
        boolean[] gone = {false};
        h.onEachTick(() -> {
            if (gone[0] || !s.state().equals(TOGETHER)) return;
            s.order("stop"); s.order("goal_resume");
            var nether = h.getLevel().getServer().getLevel(Level.NETHER);
            s.p.teleportTo(nether, 8.5, 100, 8.5, 0, 0);
            gone[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(gone[0] && s.state().equals(TOGETHER), "Gone " + gone[0] + ": " + s.told());
            CompanionPortalBuildTests.putOut(h);
            s.leave(h);
        });
    }

    /** Twelve eyes, one thrown for the way, «стоп» and «продолжай»: nobody is sent for obsidian and a Nether portal. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 900)
    public static void anEyeThrownThenGoOnAsksForNoPortal(GameTestHelper h) {
        var s = scene(h); s.kit(); s.c.setItem(4, ItemStack.EMPTY); s.c.setItem(6, new ItemStack(Items.ENDER_EYE, 12)); s.start();
        int[] step = {0};
        long[] at = {0};
        h.onEachTick(() -> {
            if (step[0] != 0 || !s.state().equals(TOGETHER)) return;
            s.c.setItem(6, new ItemStack(Items.ENDER_EYE, 11));
            s.order("stop"); s.order("goal_resume");
            step[0] = 1; at[0] = h.getTick();
        });
        h.succeedWhen(() -> {
            h.assertTrue(step[0] == 1 && h.getTick() > at[0] + 100, "Step " + step[0] + ": " + s.told());
            h.assertTrue(s.mark("15 очей Края").equals("DONE"), "The spare thrown is no eye to make: " + CompanionAgendaView.of(s.c).lines());
            h.assertTrue(s.state().equals(TOGETHER) && s.mark("портал в Незер").equals("DONE") && s.mark("10 обсидиана").equals("DONE"),
                    "Sent for the Nether again: " + CompanionAgendaView.of(s.c).lines() + " " + s.told());
            // The flint and steel went with the portal: no trip to the mine for the iron of another. Preparing for the Nether alone still asks for one.
            h.assertTrue(s.mark("огниво").equals("DONE") && s.count(Items.FLINT_AND_STEEL) == 0, "Flint and steel for no portal: " + CompanionAgendaView.of(s.c).lines());
            var prepare = CompanionPlaybooks.of("prepare_nether", 0);
            h.assertFalse(prepare.milestone("stock:flint_and_steel").satisfied(CompanionFacts.of(s.c), false, prepare.milestones()), "Off to the Nether with no flint and steel");
        });
    }

    /** The bow put off stays so over a reload of the goal's record, and is made when the string is there. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 3000)
    public static void theBowPutOffIsTakenUpWithStringAfterAReload(GameTestHelper h) {
        var s = scene(h); s.kitWithoutBow(); s.c.setItem(10, new ItemStack(Items.ARROW, 64)); s.c.setItem(20, new ItemStack(Items.ARROW, 32)); CompanionPortalBuildTests.litPortal(h, 2, 1, 2); s.start();
        boolean[] reloaded = {false};
        h.onEachTick(() -> {
            if (reloaded[0] || !s.state().equals(TOGETHER)) return;
            s.reload();
            s.c.setItem(11, new ItemStack(Items.STRING, 3)); s.c.setItem(12, new ItemStack(Items.STICK, 8));
            reloaded[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(reloaded[0] && s.count(Items.BOW) == 1, "No bow: " + s.told());
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** String in the bag and no wood: once the bow is put off the same bag is no reason to go for it again; sticks given are. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 4000)
    public static void theBowPutOffForWantOfWoodWaitsForWood(GameTestHelper h) {
        var s = scene(h); s.kitWithoutBow(); s.c.setItem(10, new ItemStack(Items.ARROW, 64)); s.c.setItem(20, new ItemStack(Items.ARROW, 32)); CompanionPortalBuildTests.litPortal(h, 2, 1, 2);
        s.c.setItem(11, new ItemStack(Items.STRING, 3)); s.start();
        int[] waited = {0};
        h.onEachTick(() -> {
            if (waited[0] == 0 && !(s.state().equals(TOGETHER) && s.saved().getBoolean("BowPutOff")) || waited[0] > 100) return;
            h.assertTrue(s.state().equals(TOGETHER), "Went for the bow with nothing new: " + s.told());
            s.goal().restOver();
            if (++waited[0] > 100) s.c.setItem(12, new ItemStack(Items.STICK, 8));
        });
        h.succeedWhen(() -> {
            h.assertTrue(waited[0] > 100 && s.count(Items.BOW) == 1, "No bow: " + s.told());
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** A spider he cannot get to is tried for once, not every minute; the next one to come about is tried for again. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 9000, skyAccess = true)
    public static void theSameSpiderIsNotHuntedForTheBowAgain(GameTestHelper h) {
        var s = scene(h); s.kitWithoutBow(); s.c.setItem(10, new ItemStack(Items.ARROW, 64)); s.c.setItem(20, new ItemStack(Items.ARROW, 32)); CompanionPortalBuildTests.litPortal(h, 2, 1, 2);
        for (int x = 23; x <= 27; x++) for (int z = 23; z <= 27; z++) for (int y = 1; y <= 5; y++)
            if (x == 23 || x == 27 || z == 23 || z == 27) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        var spider = new Object() { net.minecraft.world.entity.Mob mob = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.SPIDER, 25, 1, 25); };
        s.start();
        int[] waited = {0};
        h.onEachTick(() -> {
            if (waited[0] == 0 && !(s.state().equals(TOGETHER) && s.saved().getBoolean("BowPutOff")) || waited[0] > 140) return;
            if (waited[0] == 0) h.assertTrue(spider.mob.isAlive(), "The spider was got to: " + s.told());
            if (waited[0] <= 100) h.assertTrue(s.state().equals(TOGETHER), "Went for the same spider again: " + s.told());
            s.goal().restOver();
            waited[0]++;
            if (waited[0] == 101) spider.mob.discard();
            if (waited[0] == 141) spider.mob = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.SPIDER, 25, 1, 25);
        });
        h.succeedWhen(() -> {
            h.assertTrue(waited[0] > 140 && !s.state().equals(TOGETHER), "The new spider is not gone for: " + s.told());
            spider.mob.discard();
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** The bow put off, some food eaten, the string there: he goes back for the bow alone, and «за мной» does not hold the goal. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 2600)
    public static void onTheRoadStringSendsHimForTheBowOnly(GameTestHelper h) {
        var s = scene(h); s.kitWithoutBow(); s.c.setItem(10, new ItemStack(Items.ARROW, 64)); s.c.setItem(20, new ItemStack(Items.ARROW, 32)); CompanionPortalBuildTests.litPortal(h, 2, 1, 2); s.start();
        int[] step = {0};
        h.onEachTick(() -> {
            if (step[0] == 0 && s.state().equals(TOGETHER)) {
                s.c.setItem(3, new ItemStack(Items.COOKED_BEEF, 10)); s.c.setItem(11, new ItemStack(Items.STRING, 3)); s.c.setItem(12, new ItemStack(Items.STICK, 8));
                s.order("follow");
                step[0] = 1;
            } else if (step[0] == 1 && !s.state().equals(TOGETHER) && CompanionAgenda.running(s.p.getUUID())) {
                h.assertTrue(s.mark("лук и 96 стрел").equals("CURRENT") && !s.mark("запас готовой еды: 16").equals("CURRENT"), "Went not for the bow: " + CompanionAgendaView.of(s.c).lines());
                s.order("follow");
                h.assertTrue(s.state().equals(TOGETHER), "«За мной» held the goal: " + s.told());
                step[0] = 2;
            } else if (step[0] == 1 && s.state().equals(TOGETHER) && s.count(Items.BOW) > 0) {
                // Beside the bench the bow is made between two looks of this scene: the goal is back at its wait with the meat left as it was.
                h.assertTrue(s.count(Items.COOKED_BEEF) == 10, "Went for food too: " + s.told());
                step[0] = 2;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(step[0] == 2, "Step " + step[0] + ": " + s.told());
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** «Убей дракона» in the End in the middle of a fight: nothing made at home is promised, and the minute of danger does not stop the goal. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 1800)
    public static void saidInTheEndOnlyTheDragonIsAheadAndAFightDoesNotStopTheGoal(GameTestHelper h) {
        var end = h.getLevel().getServer().getLevel(Level.END);
        BlockPos base = new BlockPos(4032 + 128 * BOXES.getAndIncrement(), 100, 3104);
        box(end, base);
        Scene[] made = {null};
        net.minecraft.world.entity.monster.Zombie[] foe = {null};
        int[] since = {0};
        h.onEachTick(() -> {
            if (made[0] == null) {
                if (!end.areEntitiesLoaded(new ChunkPos(base).toLong())) return;
                var s = made[0] = in(h, end, base);
                s.gear();
                foe[0] = EntityType.ZOMBIE.create(end);
                foe[0].moveTo(base.getX() + 12.5, base.getY() + 1, base.getZ() + 8.5, 0, 0); foe[0].setNoAi(true); foe[0].setInvulnerable(true);
                end.addFreshEntity(foe[0]);
                s.c.setTarget(foe[0]);
                String said = s.start(), status = s.order("goal_status").message(), line = CompanionAgendaView.line(s.c);
                for (String told : List.of(said, status, line)) h.assertTrue(!told.contains("запас готовой еды"), "Food is promised in the End: " + told);
                h.assertTrue(said.contains("победить дракона Края") && !said.contains("портал в Незер") && !said.contains("поход в Незер"), "Promised in the End: " + said);
                return;
            }
            made[0].c.setTarget(foe[0]);
            since[0]++;
            h.assertTrue(made[0].goal().state() != CompanionAgenda.State.BLOCKED, "The goal stopped in the fight: " + made[0].told());
        });
        h.succeedWhen(() -> {
            h.assertTrue(since[0] > 1400, "Fighting " + since[0]);
            foe[0].discard(); made[0].leave(h); end.setChunkForced(new ChunkPos(base).x, new ChunkPos(base).z, false);
        });
    }

    /** Enough for the twelve frames and no portal to the Nether: the eyes are made of it, and nobody goes for the spare unless he likes. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 1200)
    public static void enoughForTheFramesIsNotSentToTheNetherForTheSpare(GameTestHelper h) {
        var s = scene(h); s.kit(); s.c.setItem(6, ItemStack.EMPTY);
        s.c.setItem(12, new ItemStack(Items.BLAZE_ROD, 6)); s.c.setItem(13, new ItemStack(Items.ENDER_PEARL, 12));
        s.start();
        h.succeedWhen(() -> {
            h.assertTrue(s.count(Items.ENDER_EYE) == 12 && s.state().equals(TOGETHER), "Eyes " + s.count(Items.ENDER_EYE) + ": " + s.told());
            String said = s.order("goal_status").message();
            h.assertTrue(said.contains("На рамки хватает") && said.contains("веди к крепости"), "Not called to the stronghold: " + said);
            h.assertTrue(s.mark("портал в Незер").equals("DONE") && s.mark("10 обсидиана").equals("DONE") && s.mark("поход в Незер").equals("DONE"),
                    "Sent to the Nether for the spare: " + CompanionAgendaView.of(s.c).lines());
        });
    }

    /** Stronghold found, the frames not counted: whatever he holds, the next step is the order that counts them. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 100)
    public static void withTheStrongholdFoundTheFramesAreCountedNext(GameTestHelper h) {
        var s = scene(h); s.kit(); s.c.setItem(12, new ItemStack(Items.ENDER_EYE, 11));
        s.start();
        h.assertTrue(s.mark("15 очей Края").equals("TOGETHER") || s.mark("15 очей Края").equals("LATER"), "No spare asked: " + CompanionAgendaView.of(s.c).lines());
        s.restore("trip:stronghold");
        h.assertTrue(s.mark("12 очей Края").equals("DONE") && s.mark("открыть портал и войти в Край").equals("CURRENT"),
                "Sent for eyes before the frames are counted: " + CompanionAgendaView.of(s.c).lines());
        h.succeed();
    }

    /** The eyes he lacks are in the player's bag: nothing is made anew, he only asks for them. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 100)
    public static void eyesInThePlayersBagAreNotMadeAgain(GameTestHelper h) {
        var s = scene(h); s.kit(); s.start();
        s.p.getInventory().add(new ItemStack(Items.ENDER_EYE, 2));
        var frames = ring(h, 2);
        String answer = s.order("open_end_portal").message();
        h.assertTrue(s.mark("12 очей Края").equals("DONE"), answer + " | " + CompanionAgendaView.of(s.c).lines());
        frames.forEach(pos -> h.setBlock(pos, Blocks.AIR));
        h.succeed();
    }

    /**
     * The game of 26.12: two frames of the portal more than he has eyes for. He puts what he has, the goal that had its eyes counts the two, says what
     * they take and makes just those.
     */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 2400)
    public static void theFramesLeftEmptyAreCountedAndTheirEyesMade(GameTestHelper h) {
        var s = scene(h); s.kit(); s.c.setItem(12, new ItemStack(Items.ENDER_EYE, 9));
        s.start();
        for (String done : List.of("set_out", "trip:nether", "trip:fortress", "eyes", "trip:stronghold")) s.restore(done);
        var frames = ring(h, 11);
        CompanionActionResult ordered = s.order("open_end_portal");
        h.assertTrue(ordered.success(), "Order refused: " + ordered.message());
        int[] step = {0};
        h.onEachTick(() -> {
            if (step[0] != 0 || !s.state().equals(TOGETHER) || !s.mark("огненные стержни: 1").equals("CURRENT")) return;
            String said = s.order("goal_status").message();
            h.assertTrue(said.contains("огненных стержней — 1") && said.contains("Вставил сам") && s.mark("жемчуг Края: 2").equals("TOGETHER") && s.mark("очи Края: 2").equals("TOGETHER"), "What the two eyes take is not said: " + said);
            s.reload();
            h.assertTrue(s.mark("очи Края: 2").equals("TOGETHER"), "The count is lost with the world: " + CompanionAgendaView.of(s.c).lines());
            s.c.setItem(13, new ItemStack(Items.ENDER_PEARL, 4)); s.c.setItem(14, new ItemStack(Items.BLAZE_ROD, 3));
            step[0] = 1;
        });
        h.succeedWhen(() -> {
            if (step[0] == 1 && s.count(Items.ENDER_EYE) == 2 && s.mark("очи Края: 2").equals("DONE") && s.state().equals(TOGETHER)) {
                h.assertTrue(s.count(Items.ENDER_PEARL) == 2, "Made more than the frames take: " + s.told());
                h.assertTrue(s.order("goal_status").message().contains("Отведи меня к порталу Края"), "Not called back: " + s.told());
                CompanionActionResult again = s.order("open_end_portal");
                h.assertTrue(again.success(), "Order refused: " + again.message());
                step[0] = 2;
            }
            h.assertTrue(step[0] == 2 && h.getBlockState(new BlockPos(8, 1, 8)).is(Blocks.END_PORTAL), "Step " + step[0] + ": " + s.told());
            h.assertTrue(s.mark("открыть портал и войти в Край").equals("CURRENT"), "Next step: " + CompanionAgendaView.of(s.c).lines());
            frames.forEach(pos -> h.setBlock(pos, Blocks.AIR));
            for (int x = 7; x <= 9; x++) for (int z = 7; z <= 9; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.AIR);
        });
    }

    /** At the portal he has just opened «продолжай» is no trip home for cobblestone and a bucket of water: what is left is to go in. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 900)
    public static void goOnAtTheOpenPortalIsNoTripForSupplies(GameTestHelper h) {
        var s = scene(h); s.kit(); s.c.setItem(2, ItemStack.EMPTY); s.c.setItem(5, ItemStack.EMPTY); s.c.setItem(12, new ItemStack(Items.ENDER_EYE, 12));
        s.start();
        var frames = ring(h, 3);
        CompanionActionResult ordered = s.order("open_end_portal");
        h.assertTrue(ordered.success(), "Order refused: " + ordered.message());
        long[] at = {0};
        h.succeedWhen(() -> {
            if (at[0] == 0) {
                h.assertTrue(h.getBlockState(new BlockPos(8, 1, 8)).is(Blocks.END_PORTAL), "Not open yet: " + s.told());
                s.order("goal_resume");
                at[0] = h.getTick();
            }
            h.assertTrue(h.getTick() > at[0] + 60, "Going on");
            h.assertTrue(s.state().equals(TOGETHER) && s.mark("открыть портал и войти в Край").equals("CURRENT"), "Off for supplies: " + s.told() + " " + CompanionAgendaView.of(s.c).lines());
            frames.forEach(pos -> h.setBlock(pos, Blocks.AIR));
            for (int x = 7; x <= 9; x++) for (int z = 7; z <= 9; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.AIR);
        });
    }

    /** A portal that stands open asks for no eye, whatever the goal had counted. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 100)
    public static void aPortalFoundOpenAsksForNoEyes(GameTestHelper h) {
        var s = scene(h); s.kit(); s.start();
        var frames = ring(h, 0);
        h.setBlock(new BlockPos(8, 1, 8), Blocks.END_PORTAL);
        h.assertTrue(!s.mark("15 очей Края").equals("DONE") && !s.mark("15 очей Края").equals("absent"), "Before: " + CompanionAgendaView.of(s.c).lines());
        String answer = s.order("open_end_portal").message();
        h.assertTrue(s.mark("12 очей Края").equals("DONE"), answer + " | " + CompanionAgendaView.of(s.c).lines());
        h.setBlock(new BlockPos(8, 1, 8), Blocks.AIR);
        frames.forEach(pos -> h.setBlock(pos, Blocks.AIR));
        h.succeed();
    }

    /** A number named by the player is that number: the spare is the goal's own. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void anOrderForTwelveEyesMakesTwelve(GameTestHelper h) {
        var s = scene(h);
        s.c.setItem(12, new ItemStack(Items.BLAZE_ROD, 8)); s.c.setItem(13, new ItemStack(Items.ENDER_PEARL, 16));
        CompanionActionResult ordered = CompanionEvents.executeAction(s.p, "craft_item", "minecraft:ender_eye", 12);
        h.assertTrue(ordered.success(), "Order refused: " + ordered.message());
        h.succeedWhen(() -> h.assertTrue(s.count(Items.ENDER_EYE) == 12 && s.count(Items.ENDER_PEARL) == 4, "Eyes " + s.count(Items.ENDER_EYE) + ": " + s.c.getLastTaskResult()));
    }

    // ---- Fixture ----

    /** A ring of the End's frames on the floor about (8, 1, 8), the first {@code empty} of them without an eye: the ring of the game of 26.12 had one already. */
    private static List<BlockPos> ring(GameTestHelper h, int empty) {
        List<BlockPos> frames = new java.util.ArrayList<>();
        List<net.minecraft.core.Direction> facing = new java.util.ArrayList<>();
        for (int i = -1; i <= 1; i++) {
            frames.add(new BlockPos(8 + i, 1, 6)); facing.add(net.minecraft.core.Direction.SOUTH);
            frames.add(new BlockPos(8 + i, 1, 10)); facing.add(net.minecraft.core.Direction.NORTH);
            frames.add(new BlockPos(6, 1, 8 + i)); facing.add(net.minecraft.core.Direction.EAST);
            frames.add(new BlockPos(10, 1, 8 + i)); facing.add(net.minecraft.core.Direction.WEST);
        }
        for (int i = 0; i < frames.size(); i++)
            h.setBlock(frames.get(i), Blocks.END_PORTAL_FRAME.defaultBlockState().setValue(net.minecraft.world.level.block.EndPortalFrameBlock.FACING, facing.get(i))
                    .setValue(net.minecraft.world.level.block.EndPortalFrameBlock.HAS_EYE, i >= empty));
        return frames;
    }

    static void box(ServerLevel nether, BlockPos base) {
        var chunk = new ChunkPos(base);
        nether.setChunkForced(chunk.x, chunk.z, true);
        // The test world outlives the run, and the fortress of the last one with it.
        nether.getChunkAt(base).setAllStarts(java.util.Map.of()); nether.getChunkAt(base).setAllReferences(java.util.Map.of());
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y <= 9; y++) {
            boolean shell = x == 0 || x == 15 || z == 0 || z == 15 || y == 0 || y == 9;
            nether.setBlockAndUpdate(base.offset(x, y, z), (shell ? Blocks.BEDROCK : Blocks.AIR).defaultBlockState());
        }
    }

    static void blaze(ServerLevel nether, BlockPos base, int i) {
        var blaze = EntityType.BLAZE.create(nether);
        blaze.moveTo(base.getX() + 9.5 + i % 3 * 2, base.getY() + 1, base.getZ() + 4.5 + i / 3 * 7, 0, 0);
        blaze.removeFreeWill();
        nether.addFreshEntity(blaze);
        blaze.setHealth(1);
    }

    /** A start of the structure whose one piece is under his feet, as the game's own chunks name it. */
    static void fortress(ServerLevel level, BlockPos base) {
        Structure structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.FORTRESS);
        var chunk = level.getChunkAt(base);
        chunk.setStartForStructure(structure, new StructureStart(structure, chunk.getPos(), 0, new PiecesContainer(List.of(new BuriedTreasurePieces.BuriedTreasurePiece(base.offset(6, 1, 8))))));
        chunk.addReferenceForStructure(structure, chunk.getPos().toLong());
    }

    static Scene in(GameTestHelper h, ServerLevel level, BlockPos base) {
        level.getEntities((Entity) null, new AABB(base).inflate(16, 0, 16).expandTowards(0, 12, 0), e -> !(e instanceof Player)).forEach(Entity::discard);
        var c = new CompanionEntity(AICompanionMod.COMPANION.get(), level);
        c.moveTo(base.getX() + 4.5, base.getY() + 1, base.getZ() + 8.5, 0, 0);
        level.addFreshEntity(c);
        var p = player(h);
        p.teleportTo(level, base.getX() + 2.5, base.getY() + 1, base.getZ() + 8.5, 0, 0);
        return bind(h, c, p);
    }

    private static Scene scene(GameTestHelper h) { return scene(h, 1); }

    private static Scene scene(GameTestHelper h, int feet) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        h.setBlock(new BlockPos(17, feet, 16), Blocks.CRAFTING_TABLE);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, feet, 16);
        var p = player(h);
        p.teleportTo(c.getX() - 5, c.getY(), c.getZ() - 5);
        return bind(h, c, p);
    }

    private static Scene bind(GameTestHelper h, CompanionEntity c, ServerPlayer p) {
        c.setOwnerId(p.getUUID()); c.setSearchRadius(16); c.setLifestyle(false, false);
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID()); CompanionEvents.getOwnedCompanion(p);
        return new Scene(h, c, p);
    }

    private static ServerPlayer player(GameTestHelper h) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); p.setInvulnerable(true);
        return p;
    }

    record Scene(GameTestHelper h, CompanionEntity c, ServerPlayer p) {
        /** Diamond gear in hand and on him: everything of the goal before the food. */
        void gear() {
            c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); c.setItem(1, new ItemStack(Items.DIAMOND_SWORD));
            Item[] armor = {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS};
            for (int i = 0; i < ARMOR_SLOTS.length; i++) c.setItemSlot(ARMOR_SLOTS[i], new ItemStack(armor[i]));
        }

        void kitWithoutBow() {
            gear();
            c.setItem(2, new ItemStack(Items.COBBLESTONE, 64)); c.setItem(3, new ItemStack(Items.COOKED_BEEF, 24)); c.setItem(4, new ItemStack(Items.FLINT_AND_STEEL));
            c.setItem(5, new ItemStack(Items.WATER_BUCKET)); c.setItem(6, new ItemStack(Items.OBSIDIAN, 10));
        }

        void forBlazes() { c.setItem(7, new ItemStack(Items.BOW)); c.setItem(8, new ItemStack(Items.ARROW, 64)); c.setItem(3, new ItemStack(Items.COOKED_BEEF, 24)); } void kit() { kitWithoutBow(); c.setItem(7, new ItemStack(Items.BOW)); c.setItem(8, new ItemStack(Items.ARROW, 64)); c.setItem(20, new ItemStack(Items.ARROW, 32)); }

        String start() {
            var result = CompanionEvents.executeAction(p, "pursue_goal", "defeat_ender_dragon", 1);
            h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
            return result.message();
        }

        /** The goal the server holds is replaced by what a saved world would give back. */
        void reload() { put(load(saved())); }

        @SuppressWarnings("unchecked")
        private void put(CompanionAgendaData.Goal loaded) {
            try {
                var field = CompanionAgendaData.class.getDeclaredField("active");
                field.setAccessible(true);
                ((java.util.Map<UUID, CompanionAgendaData.Goal>) field.get(CompanionAgendaData.get(h.getLevel().getServer()))).put(p.getUUID(), loaded);
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        }

        CompanionAgendaData.Goal goal() { return CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID()); }
        /** The goal as a world that kept {@code reached} among what the two have made gives it back. */
        void restore(String reached) {
            CompoundTag record = saved();
            var list = record.getList("Reached", Tag.TAG_STRING);
            list.add(net.minecraft.nbt.StringTag.valueOf(reached));
            record.put("Reached", list);
            put(load(record));
        }

        String state() { return goal().state().name(); }
        String told() { return goal().state() + " " + goal().reason() + " | " + c.getLastTaskResult() + " | " + c.getStoredItemsSummary(); }
        CompanionActionResult order(String action) { return CompanionEvents.executeAction(p, action, "", 1); }
        String mark(String label) {
            return CompanionAgendaView.of(c).lines().stream().filter(line -> line.label().equals(label)).map(line -> line.mark().name()).findFirst().orElse("absent");
        }

        int count(Item item) {
            int n = 0;
            for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(item)) n += c.getItem(i).getCount();
            for (var slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (c.getItemBySlot(slot).is(item)) n += c.getItemBySlot(slot).getCount();
            return n;
        }

        /** The goal's record as the world saves it, and one read back from such a record. */
        CompoundTag saved() {
            var all = CompanionAgendaData.get(h.getLevel().getServer()).save(new CompoundTag(), h.getLevel().registryAccess()).getList("Active", Tag.TAG_COMPOUND);
            for (int i = 0; i < all.size(); i++) if (all.getCompound(i).getUUID("Owner").equals(p.getUUID())) return all.getCompound(i).copy();
            throw new AssertionError("The goal is not saved");
        }

        CompanionAgendaData.Goal load(CompoundTag goal) { return data(goal).active(p.getUUID()); }

        CompanionAgendaData data(CompoundTag goal) {
            CompoundTag file = new CompoundTag();
            var list = new net.minecraft.nbt.ListTag();
            list.add(goal.copy());
            file.putInt("Schema", 1); file.put("Active", list);
            return CompanionAgendaData.load(file, h.getLevel().registryAccess());
        }

        void leave(GameTestHelper h) {
            c.discard();
            BlockPos back = h.absolutePos(BlockPos.ZERO);
            p.teleportTo(h.getLevel(), back.getX() + .5, back.getY() + 1, back.getZ() + .5, 0, 0);
        }
    }
}
