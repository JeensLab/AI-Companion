package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.gametest.CompanionPortalBuildTests;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** #274: a stage of a long goal that does not come off without the player is put aside, and the goal goes on with what does not wait for it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGoalDetourTests {
    private static final String FLINT = "stock:flint_and_steel", BUCKET = "stock:water_bucket";

    @AfterBatch(batch = "goal_detour")
    public static void after(ServerLevel level) {
        for (var owner : CompanionAgendaData.get(level.getServer()).owners()) CompanionAgendaData.get(level.getServer()).setActive(owner, null);
        CompanionAgenda.stop();
    }

    /** The scene of the ticket: no gravel anywhere. The bucket does not wait for the flint and steel, and one phrase says so. */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 3000)
    public static void noGravelPutsTheFlintAsideAndTheBucketIsMade(GameTestHelper h) {
        var f = scene(h); water(h);
        f.start("defeat_ender_dragon", 0);
        h.succeedWhen(() -> {
            h.assertTrue(f.count(Items.WATER_BUCKET) == 1, "No bucket: " + f.state());
            h.assertTrue(f.goal().state() != CompanionAgenda.State.BLOCKED, "The goal stopped: " + f.state());
            h.assertTrue(f.count(Items.FLINT_AND_STEEL) == 0, "A flint and steel out of nothing");
            h.assertTrue(f.said("Пока отложу") == 1, "Not said once: " + f.lines);
            h.assertTrue(f.said("загвоздка") == 0, "Stopped for the player: " + f.lines);
        });
    }

    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 3000)
    public static void flintInTheBagBringsBackThePutAsideStage(GameTestHelper h) {
        var f = scene(h); water(h);
        f.start("defeat_ender_dragon", 0);
        boolean[] given = {false};
        h.onEachTick(() -> {
            if (!given[0] && f.said("Пока отложу") == 1) { given[0] = true; f.c.setItem(10, new ItemStack(Items.FLINT)); }
        });
        h.succeedWhen(() -> {
            h.assertTrue(given[0] && f.count(Items.FLINT_AND_STEEL) == 1, "The flint and steel was not made: " + f.state());
            h.assertTrue(f.said("Пока отложу") == 1, "Said twice: " + f.lines);
        });
    }

    /** Neither gravel nor water: each is tried again once, and only then the goal stops and names both. «Продолжай» starts over. */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 4000)
    public static void whenNothingElseIsLeftTheGoalNamesWhatItLacks(GameTestHelper h) {
        var f = scene(h);
        f.c.setItem(8, new ItemStack(Items.BOW)); f.c.setItem(9, new ItemStack(Items.ARROW, 64)); f.c.setItem(20, new ItemStack(Items.ARROW, 32));
        f.start("defeat_ender_dragon", 0);
        h.succeedWhen(() -> {
            var goal = f.goal();
            h.assertTrue(goal.state() == CompanionAgenda.State.BLOCKED, "Still going: " + f.state());
            h.assertTrue(goal.reason().contains("огниво") && goal.reason().contains("ведро воды"), "Not both named: " + goal.reason());
            h.assertTrue(goal.reason().length() <= 200, "Too long: " + goal.reason().length());
            h.assertTrue(f.said("загвоздка") == 1, "Not said once: " + f.lines);
            h.assertTrue(CompanionEvents.executeAction(f.p, "goal_resume", "", 1).success(), "Not resumed");
            h.assertTrue(goal.state() == CompanionAgenda.State.ACTIVE && goal.aside.isEmpty() && goal.counter(FLINT)[1] == 0 && goal.counter(BUCKET)[1] == 0,
                    "The marks stayed: " + goal.aside.keySet());
        });
    }

    /** The portal wants the flint and steel: it is not begun without one, though everything else it takes is in the bag. */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 2000)
    public static void thePortalIsNotBegunWithoutTheFlintAndSteel(GameTestHelper h) {
        var f = scene(h);
        f.c.setItem(8, new ItemStack(Items.BOW)); f.c.setItem(9, new ItemStack(Items.ARROW, 64)); f.c.setItem(20, new ItemStack(Items.ARROW, 32));
        f.c.setItem(10, new ItemStack(Items.WATER_BUCKET)); f.c.setItem(11, new ItemStack(Items.OBSIDIAN, 10));
        f.start("defeat_ender_dragon", 0);
        h.succeedWhen(() -> {
            h.assertTrue(f.goal().state() == CompanionAgenda.State.BLOCKED && f.goal().reason().contains("огниво"), "Not stopped on the flint: " + f.state());
            h.assertTrue(f.count(Items.OBSIDIAN) == 10, "The portal was begun");
        });
    }

    /** The only gravel he has stays through a full bag while the goal has no flint and steel yet; dirt goes. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theGravelForTheFlintIsNotThrownOut(GameTestHelper h) {
        var f = scene(h);
        f.start("prepare_nether", 0);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        for (int slot = 0; slot < f.c.getContainerSize(); slot++) f.c.setItem(slot, ItemStack.EMPTY);
        f.c.setItem(0, new ItemStack(Items.GRAVEL, 3)); f.c.setItem(1, new ItemStack(Items.DIRT, 3)); f.c.setItem(2, new ItemStack(Items.COBBLESTONE, 40));
        h.assertTrue(CompanionExpeditionDig.tossSpare(f.c, h.getLevel()) && f.count(Items.DIRT) == 0, "The dirt was not thrown");
        h.assertTrue(!CompanionExpeditionDig.tossSpare(f.c, h.getLevel()) && f.count(Items.GRAVEL) == 3, "The gravel was thrown");
        f.c.setItem(3, new ItemStack(Items.FLINT));
        h.assertTrue(CompanionExpeditionDig.tossSpare(f.c, h.getLevel()) && f.count(Items.GRAVEL) == 0, "With a flint in the bag the gravel is rubble");
        h.succeed();
    }

    /** Arrows short (ticket 451): one stack of gravel for their flint is neither thrown out nor put in a chest; with the arrows made it is rubble again. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theGravelForTheArrowsIsNeitherThrownNorStored(GameTestHelper h) {
        var f = scene(h);
        f.start("defeat_ender_dragon", 0);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        for (int slot = 0; slot < f.c.getContainerSize(); slot++) f.c.setItem(slot, ItemStack.EMPTY);
        f.c.setItem(0, new ItemStack(Items.GRAVEL, 64)); f.c.setItem(1, new ItemStack(Items.GRAVEL, 20));
        f.c.setItem(2, new ItemStack(Items.FLINT, 5)); f.c.setItem(3, new ItemStack(Items.FLINT_AND_STEEL));
        f.c.setItem(4, new ItemStack(Items.BOW)); f.c.setItem(5, new ItemStack(Items.ARROW, 16));
        h.assertTrue(CompanionExpeditionDig.tossSpare(f.c, h.getLevel()) && f.count(Items.GRAVEL) == 64, "Not one stack left: " + f.count(Items.GRAVEL));
        h.assertTrue(!CompanionExpeditionDig.tossSpare(f.c, h.getLevel()) && f.count(Items.GRAVEL) == 64, "The gravel was thrown");
        int[] keeps = CompanionChests.leftoverKeeps(f.c, CompanionWork.SURPLUS);
        h.assertTrue(keeps[0] == 64, "Of the gravel only " + keeps[0] + " stays from a chest");
        f.c.setItem(5, new ItemStack(Items.ARROW, 64)); f.c.setItem(6, new ItemStack(Items.ARROW, 32));
        // What a store keeps for the goal is counted anew once a second.
        h.runAfterDelay(25, () -> {
            h.assertTrue(CompanionChests.leftoverKeeps(f.c, CompanionWork.SURPLUS)[0] < 64, "Kept from the chest with the arrows made");
            h.assertTrue(CompanionExpeditionDig.tossSpare(f.c, h.getLevel()) && f.count(Items.GRAVEL) == 0, "With the arrows made the gravel is rubble");
            h.succeed();
        });
    }

    /** No food and no animals beside a lit portal: the two of them do not set out for the Nether on an empty bag. Its own batch: a portal is a way for the tests beside it. */
    @GameTest(template = "tall_tree", batch = "goal_detour_portal", timeoutTicks = 2000)
    public static void theNetherWaitsForWhatIsPutAsideAtHome(GameTestHelper h) {
        var f = scene(h);
        for (int x = 4; x <= 7; x++) for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(x, y, 4), x == 4 || x == 7 || y == 1 || y == 5 ? Blocks.OBSIDIAN : Blocks.AIR);
        h.setBlock(new BlockPos(5, 2, 4), Blocks.FIRE);
        f.c.setItem(2, ItemStack.EMPTY);
        f.c.setItem(8, new ItemStack(Items.BOW)); f.c.setItem(9, new ItemStack(Items.ARROW, 64)); f.c.setItem(20, new ItemStack(Items.ARROW, 32));
        f.c.setItem(10, new ItemStack(Items.WATER_BUCKET)); f.c.setItem(11, new ItemStack(Items.OBSIDIAN, 10)); f.c.setItem(13, new ItemStack(Items.FLINT_AND_STEEL));
        f.start("defeat_ender_dragon", 0);
        f.goal().counter("food")[1] = CompanionAgenda.MAX_FAILURES - 1;
        h.succeedWhen(() -> {
            h.assertTrue(f.goal().state() == CompanionAgenda.State.BLOCKED && f.goal().reason().contains("дичи не нашёл"), "Not stopped for the food: " + f.state());
            h.assertTrue(f.said("Дальше вместе") == 0, "Set out for the Nether: " + f.lines);
            CompanionPortalBuildTests.putOut(h);
        });
    }

    /** Diamonds put aside, then the gear turns to iron: the mark of the diamonds does not outlive them, nor do its counts. */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 600)
    public static void theMarkOfTheDiamondsDoesNotOutliveThem(GameTestHelper h) {
        var f = scene(h);
        for (int slot = 0; slot < f.c.getContainerSize(); slot++) f.c.setItem(slot, ItemStack.EMPTY);
        for (var slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) f.c.setItemSlot(slot, ItemStack.EMPTY);
        f.c.setItem(0, new ItemStack(Items.IRON_PICKAXE)); f.c.setDiamondMine(false);
        f.start("gear_up", 2);
        var aside = new CompanionAgendaDetour.Aside();
        aside.retrying = true; aside.had.put(Items.DIAMOND, 0);
        f.goal().aside.put("materials:diamond", aside);
        f.goal().counter("materials:diamond")[1] = CompanionAgenda.FALLBACK_FAILURES - 1;
        h.succeedWhen(() -> {
            h.assertTrue(f.goal().fallback(), "No fallback yet: " + f.state());
            h.assertTrue(!f.goal().aside.containsKey("materials:diamond"), "The mark of the diamonds stayed: " + f.state());
        });
    }

    /** Empty trips for iron: all that is made of it goes aside, the material too, under one word; with nothing else left the goal stops as before. */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 100)
    public static void emptyTripsForIronPutAsideAllThatIsMadeOfIt(GameTestHelper h) {
        var f = scene(h);
        f.c.setItem(4, ItemStack.EMPTY);
        f.start("defeat_ender_dragon", 0);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        var trip = new CompanionMilestones.Milestone("expedition:iron", CompanionMilestones.Kind.EXPEDITION, null, null, Items.RAW_IRON, 4, "железо", true);
        f.goal().ironDug = true;
        h.assertTrue(CompanionAgendaDetour.setAside(f.goal(), f.c, trip, "железа не нашёл."), "Not put aside");
        h.assertTrue(f.goal().aside.containsKey(FLINT) && f.goal().aside.containsKey(BUCKET), "Not all: " + f.goal().aside.keySet());
        String listed = CompanionAgendaDetour.listed(f.goal(), 200);
        h.assertTrue(listed.equals("железо — железа не нашёл."), "Not one word: " + listed);
        h.assertTrue(CompanionAgendaDetour.noIronTrip(f.goal(), f.goal().book().milestone(FLINT)) == false, "Not being tried, yet barred");
        f.goal().aside.get(FLINT).retrying = true;
        h.assertTrue(CompanionAgendaDetour.noIronTrip(f.goal(), f.goal().book().milestone(FLINT)), "A new round of trips for iron");
        f.goal().aside.get(FLINT).iron = false;
        h.assertTrue(!CompanionAgendaDetour.noIronTrip(f.goal(), f.goal().book().milestone(FLINT)), "Put aside for gravel, barred from the mine");
        h.assertTrue(CompanionAgendaView.statusText(CompanionAgendaData.get(h.getLevel().getServer()), f.p.getUUID(), f.c).contains("Отложил — "), "Not told in the status");
        h.assertTrue(CompanionAgendaView.of(f.c).obstacle().startsWith("отложено: "), "Not told to the model");
        h.succeed();
    }

    /**
     * A trip that dug nothing (refused for food or for lack of ground) was no empty trip for iron: the one try of the stage may still go down.
     * One that did dig and brought none bars it.
     */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 100)
    public static void onlyATripThatDugBarsTheNextOneForIron(GameTestHelper h) {
        var f = scene(h);
        f.c.setItem(4, ItemStack.EMPTY);
        f.start("defeat_ender_dragon", 0);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        var trip = new CompanionMilestones.Milestone("expedition:iron", CompanionMilestones.Kind.EXPEDITION, null, null, Items.RAW_IRON, 4, "железо", true);
        for (boolean dug : new boolean[]{false, true}) {
            f.goal().ironDug = false;
            var before = trip.progress(CompanionFacts.of(f.c), false, f.goal().book().milestones());
            if (dug) {
                f.c.mineSite().start(h.absolutePos(new BlockPos(8, 1, 8)), net.minecraft.core.Direction.NORTH);
                f.c.mineSite().reached(h.absolutePos(new BlockPos(8, 0, 7)));
            }
            CompanionAgendaMine.brought(f.goal(), trip, before, f.c);
            f.goal().aside.clear();
            h.assertTrue(CompanionAgendaDetour.setAside(f.goal(), f.c, trip, "железа не нашёл."), "Not put aside");
            f.goal().aside.get(FLINT).retrying = true;
            h.assertTrue(CompanionAgendaDetour.noIronTrip(f.goal(), f.goal().book().milestone(FLINT)) == dug,
                    dug ? "A new round of trips for iron" : "Barred from the mine he never went down");
        }
        h.succeed();
    }

    /** What the player is asked to do about it is said with what is lacking. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theAskToLeadHimIsNotDroppedWithTheReason(GameTestHelper h) {
        String way = CompanionAgendaDetour.first("Не смог дойти до входа в шахту. Отведи меня туда, где земля или камень.");
        String ground = CompanionAgendaDetour.first("Для шахты нужна земля или камень, не песок. Отведи меня туда.");
        h.assertTrue(way.equals("Не смог дойти до входа в шахту. Отведи меня туда, где земля или камень")
                && ground.equals("Для шахты нужна земля или камень, не песок. Отведи меня туда"), way + " | " + ground);
        h.succeed();
    }

    /** The reason said aloud is what is lacking, not the counts a report opens with. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theReasonIsWhatIsLackingNotTheCounts(GameTestHelper h) {
        String flint = CompanionAgendaDetour.first("Выпало 0 из 1 кремня: гравия поблизости нет. Отведи меня.");
        String iron = CompanionAgendaDetour.first("Железа в сумке: 0 сырого. Ноги на высоте 5, ступеней вниз 0. Рядом нет места для входа в шахту.");
        String hunt = CompanionAgendaDetour.first("Никого не добыл из 16. Животных больше не нашёл.");
        h.assertTrue(flint.equals("гравия поблизости нет. Отведи меня") && iron.equals("Рядом нет места для входа в шахту") && hunt.equals("Животных больше не нашёл"),
                flint + " | " + iron + " | " + hunt);
        h.succeed();
    }

    /** No food for the mine and no animals: the flint and steel does not wait for the diamonds and is made. */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 4000)
    public static void noGameDoesNotStopWhatDoesNotWaitForTheMine(GameTestHelper h) {
        var f = scene(h);
        for (var slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) f.c.setItemSlot(slot, ItemStack.EMPTY);
        f.c.setItem(0, new ItemStack(Items.IRON_PICKAXE)); f.c.setItem(2, ItemStack.EMPTY); f.c.setItem(8, new ItemStack(Items.FLINT));
        f.start("prepare_nether", 0);
        h.succeedWhen(() -> h.assertTrue(f.count(Items.FLINT_AND_STEEL) == 1, "No flint and steel: " + f.state()));
    }

    /** One reason is said once, however many stages it stops; the list names them together. */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 100)
    public static void oneReasonIsSaidOnce(GameTestHelper h) {
        var f = scene(h);
        f.start("defeat_ender_dragon", 0);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        for (String key : new String[]{FLINT, BUCKET}) {
            h.assertTrue(CompanionAgendaDetour.setAside(f.goal(), f.c, f.goal().book().milestone(key), "Нет дерева рядом."), "Not put aside");
            f.listen();
        }
        h.assertTrue(f.said("Пока отложу") == 1, "Said again: " + f.lines);
        h.succeed();
    }

    /** With gear all of iron, empty trips leave nothing to go round to, its material included: the goal stops with the one plain reason. */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 100)
    public static void emptyTripsLeaveNoMaterialToGoRoundTo(GameTestHelper h) {
        var f = scene(h);
        for (var slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) f.c.setItemSlot(slot, ItemStack.EMPTY);
        for (int slot = 0; slot < f.c.getContainerSize(); slot++) f.c.setItem(slot, ItemStack.EMPTY);
        f.start("gear_up", 1);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        var trip = new CompanionMilestones.Milestone("expedition:iron", CompanionMilestones.Kind.EXPEDITION, null, null, Items.RAW_IRON, 29, "железо", true);
        h.assertTrue(!CompanionAgendaDetour.setAside(f.goal(), f.c, trip, "железа не нашёл."), "Went round to the same iron: " + f.goal().aside.keySet());
        h.succeed();
    }

    /** #672 gives the gear back its diamonds: what was put aside for want of iron is another thing now. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theDiamondsRegainedTakeTheMarkOfTheIronOff(GameTestHelper h) {
        var f = scene(h);
        for (var slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) f.c.setItemSlot(slot, ItemStack.EMPTY);
        for (int slot = 0; slot < f.c.getContainerSize(); slot++) f.c.setItem(slot, ItemStack.EMPTY);
        f.start("gear_up", 2);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        f.goal().settleForIron();
        var aside = new CompanionAgendaDetour.Aside();
        aside.iron = true; aside.why = "железа не нашёл.";
        f.goal().aside.put("piece:diamond:pickaxe", aside);
        f.c.setItem(0, new ItemStack(Items.DIAMOND, 64));
        CompanionAgendaDiamonds.regain(CompanionAgendaData.get(h.getLevel().getServer()), f.goal(), f.goal().book().milestones(), CompanionFacts.of(f.c));
        h.assertTrue(!f.goal().fallback(), "Still of iron");
        h.assertTrue(f.goal().aside.isEmpty(), "The mark of the iron stayed: " + CompanionAgendaDetour.listed(f.goal(), 200));
        h.succeed();
    }

    /** Obsidian put aside for want of a diamond pickaxe comes back with the diamonds for one, or with the pickaxe itself. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void diamondsInTheBagBringBackTheObsidian(GameTestHelper h) {
        var f = scene(h);
        f.c.setItem(0, ItemStack.EMPTY);
        f.start("defeat_ender_dragon", 0);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        var data = CompanionAgendaData.get(h.getLevel().getServer());
        for (var given : new ItemStack[]{new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.DIAMOND_PICKAXE)}) {
            f.c.setItem(10, ItemStack.EMPTY);
            f.goal().aside.clear();
            h.assertTrue(CompanionAgendaDetour.setAside(f.goal(), f.c, f.goal().book().milestone("stock:obsidian"), "нет алмазной кирки."), "Not put aside");
            f.c.setItem(10, given);
            CompanionAgendaDetour.stopped(data, f.p.getUUID(), f.goal(), f.c, CompanionFacts.of(f.c));
            h.assertTrue(f.goal().aside.get("stock:obsidian").retrying, "Not taken up again with " + given);
        }
        h.succeed();
    }

    /** «Продолжай» at a goal that works on: the player has opened the gate or freed the bag, so what was put aside is tried now. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void goOnAtAWorkingGoalTakesBackWhatIsPutAside(GameTestHelper h) {
        var f = scene(h);
        f.start("defeat_ender_dragon", 0);
        h.assertTrue(aside(f, FLINT, "гравия поблизости нет."), "Not put aside");
        f.goal().bowPutOff = true;
        f.goal().counter(FLINT)[0] = CompanionAgenda.MAX_ATTEMPTS;
        h.assertTrue(f.goal().state() == CompanionAgenda.State.ACTIVE, "Not working: " + f.state());
        String said = CompanionEvents.executeAction(f.p, "goal_resume", "", 1).message();
        h.assertTrue(said.startsWith("Пробую снова: ") && said.contains("огниво") && said.contains("лук"), "Answered: " + said);
        h.assertTrue(f.goal().aside.isEmpty() && !f.goal().bowPutOff && f.goal().counter(FLINT)[0] == 0, "The marks stayed: " + f.goal().aside.keySet());
        h.succeed();
    }

    /** What the player is asked to do reaches both the line of the status and the final reason, the food of a mine too. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theAskOfThePlayerIsKept(GameTestHelper h) {
        String pen = CompanionAgendaDetour.first(PENNED);
        String iron = CompanionAgendaDetour.first("сходил в шахту 5 раз, а железа не нашёл. Принеси железа или покажи, где руда.");
        h.assertTrue(pen.contains("Открой калитку") && pen.contains("Принеси хотя бы 16") && iron.contains("покажи, где руда"), pen + " | " + iron);
        var f = scene(h);
        f.c.setItem(4, ItemStack.EMPTY);
        f.start("defeat_ender_dragon", 0);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        var trip = ironTrip();
        f.goal().reason = "Не смог.";
        CompanionAgendaMine.giveUp(CompanionAgendaData.get(h.getLevel().getServer()), f.p.getUUID(), f.goal(), f.c, trip, null,
                trip.label(false) + ": Не смог. Принеси хотя бы 2 порции: хлеб или жареное мясо.");
        String listed = CompanionAgendaDetour.listed(f.goal(), 200);
        h.assertTrue(listed.contains("Принеси хотя бы 2 порции"), "The food is not asked: " + listed);
        h.succeed();
    }

    /** A short reason leaves its room to a long one, and what is cut of a long one is not the ask. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theAskIsNotTheFirstThingCut(GameTestHelper h) {
        var f = scene(h);
        f.start("defeat_ender_dragon", 0);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        h.assertTrue(aside(f, FLINT, PENNED) && aside(f, BUCKET, "Нет дерева рядом."), "Not put aside");
        String listed = CompanionAgendaDetour.listed(f.goal(), 200);
        h.assertTrue(listed.length() <= 200 && listed.contains("Открой калитку") && listed.contains("хлеб или жареное мясо"), "Cut: " + listed);
        f.goal().aside.get(FLINT).why = "а".repeat(250) + ". Принеси гравия.";
        listed = CompanionAgendaDetour.listed(f.goal(), 200);
        h.assertTrue(listed.length() <= 200 && listed.contains("Принеси гравия") && listed.contains("Нет дерева"), "Cut: " + listed);
        h.succeed();
    }

    /** A full bag is a wait for the player, as before: the goal stops on it, and a freed cell takes it up again. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void aFullBagPutsNothingAside(GameTestHelper h) {
        var f = scene(h);
        f.start("defeat_ender_dragon", 0);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        h.assertTrue(!aside(f, FLINT, "В сумке нет места для добычи. Освободи место.") && f.goal().aside.isEmpty(), "Put aside: " + f.goal().aside.keySet());
        h.succeed();
    }

    /** What is being tried right now is not told as put aside. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void whatIsBeingTriedIsNotToldAsPutAside(GameTestHelper h) {
        var f = scene(h);
        f.start("defeat_ender_dragon", 0);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        h.assertTrue(aside(f, FLINT, "гравия поблизости нет."), "Not put aside");
        f.goal().aside.get(FLINT).retrying = true;
        String listed = CompanionAgendaDetour.listed(f.goal(), 200);
        h.assertTrue(listed.isEmpty(), "Told: " + listed);
        h.succeed();
    }

    /** The mine put aside from under the ground: up first, what is left is not looked for from a tunnel. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theMinePutAsideBelowGroundSendsHimUp(GameTestHelper h) {
        var f = scene(h);
        f.c.setItem(4, ItemStack.EMPTY);
        f.start("defeat_ender_dragon", 0);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        for (int x = 14; x <= 18; x++) for (int z = 14; z <= 18; z++) h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
        f.c.mineSite().start(h.absolutePos(new BlockPos(8, 12, 8)), net.minecraft.core.Direction.NORTH);
        h.assertTrue(CompanionFacts.of(f.c).belowMine(), "Not below the mine");
        h.assertTrue(CompanionAgendaDetour.setAside(f.goal(), f.c, ironTrip(), "железа не нашёл."), "Not put aside");
        h.assertTrue(f.goal().ascendForWood, "Looks for gravel and water from the tunnel");
        h.succeed();
    }

    /** The material tried again with the pieces still put aside: the trip for its iron is still made. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theMaterialTriedAgainStillGoesForItsIron(GameTestHelper h) {
        var f = scene(h);
        for (var slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) f.c.setItemSlot(slot, ItemStack.EMPTY);
        for (int slot = 0; slot < f.c.getContainerSize(); slot++) f.c.setItem(slot, ItemStack.EMPTY);
        f.start("gear_up", 1);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        for (var stage : f.goal().book().milestones()) {
            var aside = new CompanionAgendaDetour.Aside();
            aside.retrying = stage.kind() == CompanionMilestones.Kind.MATERIALS;
            f.goal().aside.put(stage.key(), aside);
        }
        var trip = CompanionAgendaMine.trip(f.goal(), f.c, CompanionFacts.of(f.c));
        h.assertTrue(trip != null && CompanionAgendaMine.ironTrip(trip), "No trip for the iron: " + trip);
        h.succeed();
    }

    /** The diamonds of the gear put aside as their pickaxe: the attempts spent on them are not held against them later. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void theAttemptsOfTheMineAreNotHeldAgainstIt(GameTestHelper h) {
        var f = scene(h);
        f.c.setItem(0, ItemStack.EMPTY);
        f.start("defeat_ender_dragon", 0);
        CompanionEvents.executeAction(f.p, "stop", "", 1);
        var all = f.goal().book().milestones();
        var mine = f.goal().book().milestone("materials:diamond").mined(CompanionFacts.of(f.c), false, all);
        f.goal().counter("materials:diamond")[0] = CompanionAgenda.MAX_ATTEMPTS;
        h.assertTrue(CompanionAgendaDetour.setAside(f.goal(), f.c, mine, "Не смог."), "Not put aside");
        h.assertTrue(f.goal().counter("materials:diamond")[0] == 0, "Attempts kept: " + f.goal().counter("materials:diamond")[0]);
        h.succeed();
    }

    private static final String PENNED = "еды мало, а животные рядом заперты в загоне. Открой калитку, и я пойду вниз. Можно и так: Принеси хотя бы 16 порций: хлеб или жареное мясо.";

    private static boolean aside(Scene f, String key, String why) { return CompanionAgendaDetour.setAside(f.goal(), f.c, f.goal().book().milestone(key), why); }

    private static CompanionMilestones.Milestone ironTrip() {
        return new CompanionMilestones.Milestone("expedition:iron", CompanionMilestones.Kind.EXPEDITION, null, null, Items.RAW_IRON, 4, "железо", true);
    }

    @AfterBatch(batch = "goal_detour_portal")
    public static void afterPortal(ServerLevel level) { after(level); }

    private static void water(GameTestHelper h) {
        for (int x = 11; x <= 14; x++) for (int z = 11; z <= 14; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.WATER);
    }

    /**
     * Game 31.12: the 64 cobblestone of the dragon goal were topped up again after every single one spent, by 1–9 stones, with «Дальше: 64
     * булыжника» aloud each time. Once he has them, the stage stands until a quarter is gone.
     */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 200)
    public static void aFewCobblestoneSpentAreNotFetchedAtOnce(GameTestHelper h) {
        var f = scene(h);
        f.start("defeat_ender_dragon", 0);
        h.runAtTickTime(45, () -> {
            f.c.setItem(12, ItemStack.EMPTY);
            f.c.setItem(3, new ItemStack(Items.COBBLESTONE, 55));
            h.assertTrue(!"stock:cobblestone".equals(f.next()), "Off for nine cobblestone: " + f.state());
            f.c.setItem(3, new ItemStack(Items.COBBLESTONE, 40));
            // The goal looks at the facts again between two steps.
            CompanionAgenda.cancelRun(f.p.getUUID(), f.c);
        });
        h.runAtTickTime(90, () -> {
            h.assertTrue("stock:cobblestone".equals(f.next()), "A short stock is not topped up: " + f.next() + " " + f.state());
            h.succeed();
        });
    }

    /** Game 31.12: «Дальше: …» for the same step was said every time the step was taken up again. */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 600)
    public static void aStepTakenUpAgainIsNotAnnouncedAgain(GameTestHelper h) {
        var f = scene(h);
        f.c.setItem(12, ItemStack.EMPTY);
        f.c.setItem(3, ItemStack.EMPTY);
        f.start("defeat_ender_dragon", 0);
        // Cobblestone, food, cobblestone, food, cobblestone: the food stands before the cobblestone in the list.
        for (int turn = 1; turn <= 4; turn++) {
            boolean fed = turn % 2 == 0;
            h.runAtTickTime(turn * 45L, () -> {
                f.c.setItem(2, fed ? new ItemStack(Items.COOKED_BEEF, 16) : ItemStack.EMPTY);
                CompanionAgenda.cancelRun(f.p.getUUID(), f.c);
            });
        }
        h.runAtTickTime(230, () -> {
            h.assertTrue(f.said("Дальше: запас") == 1 && f.said("Дальше: 64 булыжника") <= 1, "Announced: " + f.lines);
            h.assertTrue(CompanionAgendaData.Goal.load(f.goal().save()).heard.equals(f.goal().heard), "Said again after a reload: " + f.goal().heard);
            h.succeed();
        });
    }

    /** Game 31.12: «продолжай» and «что делаешь» named the first unmet step of the list, not the one under way. */
    @GameTest(template = "tall_tree", batch = "goal_detour", timeoutTicks = 200)
    public static void theStepSaidIsTheStepUnderWay(GameTestHelper h) {
        var f = scene(h);
        f.c.setItem(12, ItemStack.EMPTY);
        f.c.setItem(3, ItemStack.EMPTY);
        for (int x = 4; x < 12; x++) for (int z = 4; z < 28; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        f.start("defeat_ender_dragon", 0);
        h.runAtTickTime(45, () -> {
            h.assertTrue(CompanionAgenda.running(f.p.getUUID()), "No step under way: " + f.state());
            f.c.setItem(2, ItemStack.EMPTY);
            var resumed = CompanionEvents.executeAction(f.p, "goal_resume", "", 1);
            h.assertTrue(resumed.message().contains("Сейчас: 64 булыжника") && !resumed.message().contains("Сделано"), "«Продолжай»: " + resumed.message());
            String told = CompanionAgenda.status(f.p, f.c).message();
            h.assertTrue(told.contains("Сейчас: 64 булыжника") && told.contains("запас готовой еды") && told.contains("огниво"), "Status: " + told);
            String urged = CompanionGoOn.answer(f.p, false);
            h.assertTrue(urged == null || urged.startsWith("Я и не бросал.") && !urged.contains("Сделано"), "Urged on: " + urged);
            h.succeed();
        });
    }

    private static Scene scene(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        h.setBlock(new BlockPos(17, 1, 16), Blocks.CRAFTING_TABLE);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, p, cookie); p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); p.setInvulnerable(true);
        p.teleportTo(c.getX() - 5, c.getY(), c.getZ() - 5); c.setOwnerId(p.getUUID()); c.setSearchRadius(16); c.setLifestyle(false, false);
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID()); CompanionEvents.getOwnedCompanion(p);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); c.setItem(1, new ItemStack(Items.DIAMOND_SWORD));
        Item[] armor = {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS};
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < slots.length; i++) c.setItemSlot(slots[i], new ItemStack(armor[i]));
        c.setItem(2, new ItemStack(Items.COOKED_BEEF, 16)); c.setItem(3, new ItemStack(Items.COBBLESTONE, 64)); c.setItem(12, new ItemStack(Items.COBBLESTONE, 64));
        c.setItem(4, new ItemStack(Items.IRON_INGOT, 4)); c.setItem(5, new ItemStack(Items.STICK, 4));
        var f = new Scene(h, c, p, new ArrayList<>(), new int[1]);
        h.onEachTick(f::listen);
        return f;
    }

    private record Scene(GameTestHelper h, CompanionEntity c, ServerPlayer p, List<String> lines, int[] serial) {
        void start(String goal, int tier) {
            var result = CompanionEvents.executeAction(p, "pursue_goal", goal, tier);
            h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + result.message());
        }
        CompanionAgendaData.Goal goal() { return CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID()); }
        void listen() {
            if (c.autonomyLineSerial() != serial[0]) { serial[0] = c.autonomyLineSerial(); lines.add(c.autonomyLine()); }
        }
        String next() { return CompanionAgenda.next(goal(), CompanionFacts.of(c)).key(); }
        long said(String words) { return lines.stream().filter(line -> line.contains(words)).count(); }
        String state() { return goal().state() + " " + goal().reason() + " / " + c.getStoredItemsSummary() + " / " + lines; }
        int count(Item item) {
            int count = 0;
            for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
            return count;
        }
    }
}
