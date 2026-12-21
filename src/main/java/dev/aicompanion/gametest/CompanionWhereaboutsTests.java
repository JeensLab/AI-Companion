package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionTaskBoard;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Task 48: «Где» and «Нужно» of the task window, and the local answer to «где ты?». */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWhereaboutsTests {
    private static final String COMMAND = "companion where_going here";

    @AfterBatch(batch = "whereabouts") public static void after(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Only the whole question is local; a longer one that holds the words stays with the model. */
    @GameTest(template = "empty", batch = "whereabouts")
    public static void whereAreYouIsLocalAndALongerPhraseIsNot(GameTestHelper h) {
        for (String phrase : List.of("где ты?", "Где ты", "ты где?", "ты сейчас где", "а где ты сейчас?", "Олег, ты где?", "где ты, Олег?", "Олег где же ты"))
            h.assertTrue(COMMAND.equals(route(phrase)), "«" + phrase + "» went to " + route(phrase));
        for (String phrase : List.of("где ты видел железо", "помнишь, где ты сдох", "ты где сам", "где ты взял алмазы", "где мой меч", "ты где будешь строить?"))
            h.assertTrue(!COMMAND.equals(route(phrase)), "«" + phrase + "» was swallowed as the question");
        h.assertTrue(!CompanionLocalCommands.cancelsPlans(COMMAND), "A question drops the plans in the queue");
        h.succeed();
    }

    /** Near, far and below, and in the Nether: the window's line and the answer; the voice gets no coordinates. */
    @GameTest(template = "empty", batch = "whereabouts")
    public static void heSaysWhereHeIs(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 1, 2, 1);
        ServerPlayer p = owner(h, c);
        String health = "здоровье 20/20";
        String coordinates = c.blockPosition().getX() + ", " + c.blockPosition().getY() + ", " + c.blockPosition().getZ();

        p.teleportTo(c.getX() + 3, c.getY(), c.getZ());
        h.assertTrue(here(p).equals("Рядом с тобой."), "Near: " + here(p));
        h.assertTrue(where(p).equals(coordinates + " · 3 блока · " + health), "Window, near: " + where(p));

        p.teleportTo(c.getX() + 40, c.getY() + 30, c.getZ());
        String far = here(p);
        h.assertTrue(far.equals("В 50 блоках от тебя, ниже на 30. Координаты: " + coordinates), "Far: " + far);
        h.assertTrue(CompanionDialogue.speakable(far).equals("В 50 блоках от тебя, ниже на 30."), "Read aloud: " + CompanionDialogue.speakable(far));
        h.assertTrue(where(p).equals(coordinates + " · 50 блоков, ниже на 30 · " + health), "Window, far: " + where(p));

        p.teleportTo(c.getX() + 21, c.getY(), c.getZ());
        h.assertTrue(here(p).startsWith("В 21 блоке от тебя. Координаты: "), "Twenty-one: " + here(p));

        // The player goes to the Nether, he stays: the world is named, and no distance between worlds.
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        double x = p.getX(), y = p.getY(), z = p.getZ();
        p.teleportTo(nether, c.getX(), 64, c.getZ(), 0, 0);
        String there = here(p), line = where(p);
        p.teleportTo(h.getLevel(), x, y, z, 0, 0);
        h.assertTrue(there.equals("Я в обычном мире."), "From the Nether: " + there);
        h.assertTrue(line.equals(coordinates + " · " + c.getName().getString() + " в обычном мире · " + health), "Window, from the Nether: " + line);
        h.succeed();
    }

    /** «Нужно» is empty for a healthy one and for a wounded one with food; it speaks up for a wounded one with nothing to eat. */
    @GameTest(template = "empty", batch = "whereabouts")
    public static void woundedWithNothingToEatHeNeedsFood(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 1, 2, 1);
        ServerPlayer p = owner(h, c);
        h.assertTrue(needs(p).isEmpty(), "Healthy: " + needs(p));
        c.setHealth(c.getMaxHealth() / 2);
        h.assertTrue(needs(p).contains("есть нечего"), "Wounded, empty bag: " + needs(p));
        c.setItem(0, new ItemStack(Items.BREAD));
        h.assertTrue(needs(p).isEmpty(), "Wounded with bread: " + needs(p));
        h.succeed();
    }

    /** A working goal keeps the report of its last step; «Нужно» shows it only while the goal stands and waits for food. */
    @GameTest(template = "empty", batch = "whereabouts")
    public static void aWorkingGoalsLastReportIsNoNeed(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 1, 2, 1);
        ServerPlayer p = owner(h, c);
        CompanionEvents.executeAction(p, "pursue_goal", "gear_up", 1);
        var goal = CompanionAgenda.goal(h.getLevel().getServer(), p.getUUID());
        goal.leaveReason("Время вылазки вышло.", 0);
        var shown = CompanionTaskBoard.read(p);
        h.assertTrue(shown.agenda().obstacle().equals("Время вылазки вышло.") && shown.needs().isEmpty(), "Working goal: " + shown.needs() + " / " + shown.agenda());
        c.setHealth(c.getMaxHealth() / 2);
        h.assertTrue(needs(p).contains("есть нечего"), "Wounded beside a working goal: " + needs(p));
        goal.leaveReason("нет еды для спуска", h.getLevel().getGameTime() + 1200);
        h.assertTrue(needs(p).equals("нет еды для спуска"), "Waiting for food: " + needs(p));
        CompanionEvents.executeAction(p, "goal_cancel", "", 1);
        h.succeed();
    }

    /** Dead and not back yet, he is not «не загружен»: the server knows he returns. */
    @GameTest(template = "empty", batch = "whereabouts")
    public static void deadHeSaysHeWillBeBack(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 1, 2, 1);
        ServerPlayer p = owner(h, c);
        c.kill();
        h.assertTrue(here(p).equals("Я погиб, скоро вернусь к тебе."), "Dead: " + here(p));
        h.succeed();
    }

    private static String route(String phrase) { return CompanionLocalCommands.route(phrase, "Олег", List.of(), false); }

    private static String here(ServerPlayer p) { return CompanionEvents.executeAction(p, "where_going", "here", 1).message(); }

    private static String where(ServerPlayer p) { return CompanionTaskBoard.read(p).where(); }

    private static String needs(ServerPlayer p) { return CompanionTaskBoard.read(p).needs(); }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        var p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        c.setOwnerId(p.getUUID()); c.setLifestyle(false, false);
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        return p;
    }
}
