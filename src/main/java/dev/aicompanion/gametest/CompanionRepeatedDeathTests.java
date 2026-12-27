package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Monster;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.DeathTestKit.settle;
import static dev.aicompanion.gametest.DeathTestKit.spawn;
import static dev.aicompanion.gametest.DeathTestKit.yard;

/** Twice dead in one fight, he does not walk back into it by himself (ticket 294: six deaths in a minute at a spawner). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionRepeatedDeathTests {
    private CompanionRepeatedDeathTests() { }

    /** One death: he comes back into the danger as before. Two: he waits till it is over. */
    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void twiceDeadHeWaitsTillThePlayerIsOutOfDanger(GameTestHelper h) {
        secondDeath(h, (owner, foe) -> h.startSequence()
                .thenExecuteAfter(CompanionEvents.RETURN_TICKS + 60, () -> {
                    h.assertTrue(CompanionEvents.getOwnedCompanion(owner) == null, "He walked back into the fight");
                    foe.discard();
                }).thenWaitUntil(() -> h.assertTrue(CompanionEvents.getOwnedCompanion(owner) != null, "Calm, and still not back"))
                .thenSucceed());
    }

    /** Called by the player, he comes though the danger is still there. */
    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void twiceDeadHeStillComesWhenTold(GameTestHelper h) {
        secondDeath(h, (owner, foe) -> h.startSequence()
                .thenExecuteAfter(CompanionEvents.RETURN_TICKS + 30, () -> {
                    h.assertTrue(CompanionEvents.getOwnedCompanion(owner) == null, "He was back before the order");
                    CompanionEvents.executeAction(owner, "follow", "", 1);
                    h.assertTrue(CompanionEvents.getOwnedCompanion(owner) != null, "An order did not bring him");
                    foe.discard();
                }).thenSucceed());
    }

    /** Called within the first twenty seconds: told how long, and he comes when they are up though the foe is still there. */
    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void twiceDeadACallInTheFirstSecondsIsKept(GameTestHelper h) {
        secondDeath(h, (owner, foe) -> {
            String[] answer = {null};
            h.startSequence().thenExecuteAfter(40, () -> answer[0] = CompanionEvents.executeAction(owner, "follow", "", 1).message())
                    .thenExecuteAfter(CompanionEvents.RETURN_TICKS, () -> {
                        h.assertTrue(answer[0].contains("сек"), "Not told how long to wait: " + answer[0]);
                        h.assertTrue(CompanionEvents.getOwnedCompanion(owner) != null, "The call was lost");
                        foe.discard();
                    }).thenSucceed();
        });
    }

    /** A second and a half between two waves of a spawner is not calm. */
    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void twiceDeadAGapBetweenWavesIsNoCalm(GameTestHelper h) {
        secondDeath(h, (owner, foe) -> {
            Monster[] next = {null};
            h.startSequence().thenExecuteAfter(CompanionEvents.RETURN_TICKS + 60, () -> foe.discard())
                    .thenExecuteAfter(30, () -> next[0] = foe(h, owner))
                    .thenExecuteAfter(20, () -> {
                        h.assertTrue(CompanionEvents.getOwnedCompanion(owner) == null, "He came into the next wave");
                        next[0].discard();
                    }).thenSucceed();
        });
    }

    private interface Then { void run(net.minecraft.server.level.ServerPlayer owner, Monster foe); }

    private static void secondDeath(GameTestHelper h, Then then) {
        CompanionEntity first = spawn(h);
        settle(first);
        yard(h, first, 8);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(first.getOwnerId());
        // Onto the yard he has settled on: with nothing under the player nobody comes back to him at all.
        owner.teleportTo(first.getX() - 3, first.getY(), first.getZ() - 3);
        Monster[] foe = {null};
        CompanionEntity[] back = {null};
        first.clearContent();
        first.kill();
        foe[0] = foe(h, owner);
        h.startSequence().thenWaitUntil(() -> {
            back[0] = CompanionEvents.getOwnedCompanion(owner);
            h.assertTrue(back[0] != null && back[0].isAlive(), "After one death he did not come back");
        }).thenExecute(() -> {
            back[0].clearContent();
            back[0].kill();
            then.run(owner, foe[0]);
        });
    }

    private static Monster foe(GameTestHelper h, net.minecraft.server.level.ServerPlayer owner) {
        Monster foe = h.spawnWithNoFreeWill(EntityType.HUSK, 16, 2, 16);
        foe.moveTo(owner.getX() + 2, owner.getY(), owner.getZ() + 2);
        return foe;
    }
}
