package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEndCrystals;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionDragonBladeTests.FLOOR;
import static dev.aicompanion.gametest.CompanionDragonBladeTests.PORTAL;

/**
 * The blow that would kill the dragon, left to the player once a fight: the scene of CompanionDragonBladeTests, the dragon one health from
 * death and the player near the portal. «He left it» is read from his feet (came to it and walked out), what comes after it from the dragon.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDragonBlowTests {
    private static final String TAKE_IT = "Добивай, он твой!";

    private CompanionDragonBlowTests() { }

    @AfterBatch(batch = "blow_once") public static void afterOnce(ServerLevel level) { CompanionDragonBladeTests.clean(level); }
    @AfterBatch(batch = "blow_next") public static void afterNext(ServerLevel level) { CompanionDragonBladeTests.clean(level); }
    @AfterBatch(batch = "blow_arrow") public static void afterArrow(ServerLevel level) { CompanionDragonBladeTests.clean(level); }
    @AfterBatch(batch = "blow_players") public static void afterPlayers(ServerLevel level) { CompanionDragonBladeTests.clean(level); }
    @AfterBatch(batch = "blow_left") public static void afterLeft(ServerLevel level) { CompanionDragonBladeTests.clean(level); }
    @AfterBatch(batch = "blow_flapping") public static void afterFlapping(ServerLevel level) { CompanionDragonBladeTests.clean(level); }
    @AfterBatch(batch = "blow_stop") public static void afterStop(ServerLevel level) { CompanionDragonBladeTests.clean(level); }

    /** He says it once and leaves the blow to the player for the landing: no blow, no arrow, out of the way. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blow_once")
    public static void atTheFirstLandingHeSaysItOnceAndLeavesTheBlow(GameTestHelper h) {
        Scene s = new Scene(h, true);
        h.onEachTick(() -> {
            if (s.dragon.getHealth() < 1) h.fail("Took the blow at tick " + h.getTick());
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 700 && s.leftIt(), "Not yet: " + s.state());
            h.assertTrue(s.said() == 1, "Said " + CompanionEndCrystals.said(s.c));
            h.assertTrue(CompanionDragonBladeTests.arrowsLeft(s.c) == 16, "Arrows at the sitting dragon: " + (16 - CompanionDragonBladeTests.arrowsLeft(s.c)));
        });
    }

    /** It gets off its seat alive and sits down again: this time he kills it with the sword, the player as near as before. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, batch = "blow_next")
    public static void atTheNextLandingHeKillsItHimself(GameTestHelper h) {
        Scene s = new Scene(h, false);
        int[] up = {-1};
        h.onEachTick(() -> {
            if (up[0] < 0 && s.leftIt()) { up[0] = (int) h.getTick(); s.phase = EnderDragonPhase.HOVERING; }
            if (up[0] >= 0 && h.getTick() == up[0] + 60) s.sitAgain();
        });
        h.succeedWhen(() -> {
            h.assertTrue(up[0] >= 0 && s.dragon.getHealth() <= 0, "Not killed: " + s.state());
            h.assertTrue(s.said() == 1, "Said " + CompanionEndCrystals.said(s.c));
        });
    }

    /** It takes off alive, up past the height the game gives up the portal at: he shoots it down. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500, batch = "blow_arrow")
    public static void takenOffAliveHeShootsItDown(GameTestHelper h) {
        Scene s = new Scene(h, true);
        boolean[] up = {false};
        h.onEachTick(() -> {
            if (up[0] || !s.leftIt()) return;
            up[0] = true;
            s.phase = EnderDragonPhase.HOVERING;
            s.dragon.moveTo(s.seat.x, s.seat.y + 16, s.seat.z, 180, 0);
        });
        h.succeedWhen(() -> {
            h.assertTrue(up[0] && s.dragon.getHealth() <= 0, "Not shot down: " + s.state() + ", arrows " + CompanionDragonBladeTests.arrowsLeft(s.c));
            h.assertTrue(CompanionDragonBladeTests.arrowsLeft(s.c) < 16, "Down with no arrow of his");
            h.assertTrue(s.said() == 1, "Said " + CompanionEndCrystals.said(s.c));
        });
    }

    /** The player takes the blow left to them: the fight is over as at any win. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "blow_players")
    public static void thePlayerKillingItAtHisLandingEndsTheFight(GameTestHelper h) {
        Scene s = new Scene(h, false);
        boolean[] struck = {false};
        h.onEachTick(() -> {
            if (struck[0] || !s.leftIt()) return;
            struck[0] = true;
            s.phase = null;
            s.dragon.head.hurt(h.getLevel().damageSources().playerAttack(s.player), 20);
        });
        h.succeedWhen(() -> {
            h.assertTrue(struck[0] && s.dragon.getHealth() <= 0, "Not killed: " + s.state());
            h.assertTrue(CompanionEndCrystals.said(s.c).contains(CompanionEndCrystals.WON), "Said " + CompanionEndCrystals.said(s.c));
        });
    }

    /** The player goes past the sixteen blocks while the dragon still sits: he finishes it. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, batch = "blow_left")
    public static void thePlayerGoneFromThePortalHeFinishesIt(GameTestHelper h) {
        Scene s = new Scene(h, false);
        boolean[] gone = {false};
        h.onEachTick(() -> {
            if (gone[0] || !s.leftIt()) return;
            gone[0] = true;
            s.playerAt(20);
        });
        h.succeedWhen(() -> {
            h.assertTrue(gone[0] && s.dragon.getHealth() <= 0, "Not killed: " + s.state());
            h.assertTrue(s.said() == 1, "Said " + CompanionEndCrystals.said(s.c));
        });
    }

    /** The player steps out and back every two seconds: said once, and the wait is over at the first step out, not begun anew at each return. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, batch = "blow_flapping")
    public static void thePlayerInAndOutItIsSaidOnceAndTheWaitNotBegunAnew(GameTestHelper h) {
        Scene s = new Scene(h, false);
        int[] began = {-1};
        h.onEachTick(() -> {
            if (began[0] < 0 && s.leftIt()) began[0] = (int) h.getTick();
            if (began[0] >= 0 && (h.getTick() - began[0]) % 40 == 0) s.playerAt((h.getTick() - began[0]) % 80 == 0 ? 20 : 10);
        });
        h.succeedWhen(() -> {
            h.assertTrue(began[0] >= 0 && s.dragon.getHealth() <= 0, "Not killed: " + s.state());
            h.assertTrue(s.said() == 1, "Said " + CompanionEndCrystals.said(s.c));
        });
    }

    /** «Стоп» during the wait holds him; the dragon flies and sits again meanwhile; told to follow, he does not leave it to the player anew. */
    @GameTest(template = "tall_tree", timeoutTicks = 1600, batch = "blow_stop")
    public static void afterStopInTheWaitHeDoesNotLeaveItAgain(GameTestHelper h) {
        Scene s = new Scene(h, false);
        int[] stopped = {-1};
        h.onEachTick(() -> {
            int t = (int) h.getTick();
            if (stopped[0] < 0 && s.leftIt()) { stopped[0] = t; CompanionEvents.executeAction(s.player, "stop", "", 1); }
            if (stopped[0] < 0) return;
            if (t == stopped[0] + 20) s.phase = EnderDragonPhase.HOVERING;
            if (t == stopped[0] + 80) s.sitAgain();
            if (t > stopped[0] && t <= stopped[0] + 300 && s.dragon.getHealth() < 1) h.fail("Struck it after «стоп» at tick " + t);
            if (t == stopped[0] + 300) CompanionEvents.executeAction(s.player, "follow", "", 1);
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0] >= 0 && s.dragon.getHealth() <= 0, "Not killed: " + s.state());
            h.assertTrue(s.said() == 1, "Said " + CompanionEndCrystals.said(s.c));
        });
    }

    /** The dragon one health from death on its seat, his player ten blocks from the portal, he with a sword (and a bow) at the arena's edge. */
    private static final class Scene {
        final GameTestHelper h;
        final CompanionEntity c;
        final ServerPlayer player;
        final EnderDragon dragon;
        final Vec3 seat;
        /** What the dragon is held in (null: the game has it). */
        EnderDragonPhase<?> phase = EnderDragonPhase.SITTING_SCANNING;
        private double nearest = 1000;

        Scene(GameTestHelper h, boolean bow) {
            this.h = h;
            CompanionDragonBladeTests.arena(h);
            c = CompanionDragonBladeTests.oleg(h, true);
            if (bow) {
                c.setItem(1, new ItemStack(Items.BOW));
                c.setItem(2, new ItemStack(Items.ARROW, 16));
            }
            player = CompanionDragonBladeTests.owner(h, c, 10);
            dragon = CompanionDragonBladeTests.sitting(h);
            seat = dragon.position();
            CompanionDragonBladeTests.keepSitting(h, dragon, () -> phase);
            dragon.setHealth(1);
            h.onEachTick(() -> {
                nearest = Math.min(nearest, CompanionDragonBladeTests.away(h, c));
                if (c.getHealth() < c.getMaxHealth()) h.fail("Hurt by " + c.getLastDamageSource() + " at tick " + h.getTick());
            });
        }

        /** He came to it and walked out again, the dragon alive. */
        boolean leftIt() { return dragon.getHealth() >= 1 && nearest < 10 && CompanionDragonBladeTests.away(h, c) >= 17; }

        /** The next landing: the turn rate of the hover in place is noise, which he would read as the head turning. */
        void sitAgain() {
            dragon.yRotA = 0;
            phase = EnderDragonPhase.SITTING_SCANNING;
        }

        void playerAt(double away) {
            Vec3 at = h.absoluteVec(new Vec3(PORTAL + .5, FLOOR, PORTAL + .5 - away));
            player.teleportTo(at.x, at.y, at.z);
        }

        long said() { return CompanionEndCrystals.said(c).stream().filter(TAKE_IT::equals).count(); }

        String state() {
            return "the dragon has " + dragon.getHealth() + " in " + dragon.getPhaseManager().getCurrentPhase().getPhase() + ", he is " + CompanionDragonBladeTests.away(h, c)
                    + " from the portal (nearest " + nearest + "), said " + CompanionEndCrystals.said(c);
        }
    }
}
