package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionShoutLines.Kind;
import dev.aicompanion.OpenRouterConfig;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The ready-line pauses and the return reminder follow the player's settings, not only their defaults. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPauseSettingsTests {
    @GameTest(template = "empty")
    public static void grumblePausesFollowConfiguredSecondsAndMinutes(GameTestHelper h) {
        var grumble = new CompanionGrumble();
        h.assertTrue(grumble.quietGap() == 20 * OpenRouterConfig.DEFAULT_HIT_GRUMBLE_SECONDS
                && grumble.foeGap() == grumble.quietGap() / 2 && grumble.grudgeGap() == CompanionInstantLines.Event.GRUDGE.gap,
                "The default grumble pauses do not come from the config defaults and the grudge event");
        grumble.configure(true, 10, 2);
        h.assertTrue(grumble.quietGap() == 200 && grumble.foeGap() == 100 && grumble.grudgeGap() == 2400,
                "Ten seconds and two minutes did not scale the grumble pauses: " + grumble.quietGap() + ", " + grumble.foeGap() + ", " + grumble.grudgeGap());
        long t = 5000;
        h.assertTrue(grumble.hit(t, false) == CompanionGrumble.Step.FIRST && grumble.hit(t + 10, false) == CompanionGrumble.Step.AGAIN
                && grumble.hit(t + 20, false) == CompanionGrumble.Step.AGAIN && grumble.hit(t + 30, false) == CompanionGrumble.Step.NONE,
                "The configured quiet did not hold the three blows and then silence");
        h.assertTrue(grumble.hit(t + 30 + 199, false) == CompanionGrumble.Step.NONE, "The ladder restarted a tick before the configured quiet");
        h.assertTrue(grumble.hit(t + 30 + 199 + 200, false) == CompanionGrumble.Step.FIRST, "The ladder did not restart at the configured quiet");
        var fighting = new CompanionGrumble();
        fighting.configure(true, 10, 2);
        h.assertTrue(fighting.hit(1000, true) == CompanionGrumble.Step.FOE && fighting.hit(1099, true) == CompanionGrumble.Step.NONE
                && fighting.hit(1100, true) == CompanionGrumble.Step.FOE, "The fight pause is not half the configured quiet");
        var shortest = new CompanionGrumble();
        shortest.configure(true, 1, 1);
        h.assertTrue(shortest.quietGap() == 20 && shortest.foeGap() == 20,
                "The fight pause went below its twenty-tick floor: " + shortest.foeGap());
        h.assertTrue(shortest.hit(2000, true) == CompanionGrumble.Step.FOE && shortest.hit(2019, true) == CompanionGrumble.Step.NONE
                && shortest.hit(2020, true) == CompanionGrumble.Step.FOE, "The fight pause floor is not twenty ticks");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void shoutPausesScaleWithSecondsAndThePlainKillFactor(GameTestHelper h) {
        var pace = new CompanionShouts.Pace();
        h.assertTrue(pace.gap() == 20 * OpenRouterConfig.DEFAULT_BATTLE_SHOUT_SECONDS
                && pace.plainGap() == 3 * pace.gap() && pace.moodGap() == 20 * OpenRouterConfig.DEFAULT_BATTLE_MOOD_SECONDS,
                "The default shout pauses do not come from the config defaults and the plain factor");
        pace.configure(true, 3, 10);
        h.assertTrue(pace.gap() == 60 && pace.plainGap() == 180 && pace.moodGap() == 200,
                "Three and ten seconds did not scale the shout pauses: " + pace.gap() + ", " + pace.plainGap() + ", " + pace.moodGap());
        pace.step(0, false, false, true);
        pace.kill(1000, Kind.SAVED);
        h.assertTrue(pace.step(1010, false, false, true) == Kind.SAVED, "No shout after a saved player");
        pace.kill(1011, Kind.SAVED);
        h.assertTrue(pace.step(1069, false, false, true) == null, "A second shout came a tick before the configured pause");
        var atGap = new CompanionShouts.Pace();
        atGap.configure(true, 3, 10);
        atGap.step(0, false, false, true);
        atGap.kill(1000, Kind.SAVED);
        atGap.step(1010, false, false, true);
        atGap.kill(1011, Kind.SAVED);
        h.assertTrue(atGap.step(1070, false, false, true) == Kind.SAVED, "A second shout did not come at the configured pause");
        var plain = new CompanionShouts.Pace();
        plain.configure(true, 3, 10);
        plain.step(0, false, false, true);
        plain.kill(2000, Kind.KILL);
        h.assertTrue(plain.step(2010, false, false, true) == Kind.KILL, "No shout for an ordinary kill");
        plain.kill(2011, Kind.KILL);
        h.assertTrue(plain.step(2189, false, false, true) == null, "An ordinary kill came a tick before three shout pauses");
        var plainAtGap = new CompanionShouts.Pace();
        plainAtGap.configure(true, 3, 10);
        plainAtGap.step(0, false, false, true);
        plainAtGap.kill(2000, Kind.KILL);
        plainAtGap.step(2010, false, false, true);
        plainAtGap.kill(2011, Kind.KILL);
        h.assertTrue(plainAtGap.step(2190, false, false, true) == Kind.KILL, "An ordinary kill did not wait three shout pauses");
        var alarmEarly = new CompanionShouts.Pace();
        alarmEarly.configure(true, 3, 10);
        alarmEarly.step(0, false, false, true);
        h.assertTrue(alarmEarly.step(1000, true, false, true) == Kind.ALARM, "No alarm at real peril");
        h.assertTrue(alarmEarly.step(1050, false, false, true) == null, "Relief came inside the shout pause");
        h.assertTrue(alarmEarly.step(1199, true, false, true) == null, "An alarm came a tick before the configured mood pause");
        var alarmAtGap = new CompanionShouts.Pace();
        alarmAtGap.configure(true, 3, 10);
        alarmAtGap.step(0, false, false, true);
        alarmAtGap.step(1000, true, false, true);
        alarmAtGap.step(1050, false, false, true);
        h.assertTrue(alarmAtGap.step(1200, true, false, true) == Kind.ALARM, "No alarm at the configured mood pause");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void commentPercentScalesTheReadyLinePause(GameTestHelper h) {
        var social = new CompanionSocial(null);
        h.assertTrue(social.commentGap(CompanionInstantLines.Event.RAIN) == CompanionInstantLines.Event.RAIN.gap,
                "The default percent changed the ready line pause");
        social.setCommentIntervalPercent(200);
        h.assertTrue(social.commentGap(CompanionInstantLines.Event.RAIN) == 12000 && social.commentGap(CompanionInstantLines.Event.BLAST) == 4800,
                "Two hundred percent did not double the pauses");
        social.setCommentIntervalPercent(25);
        h.assertTrue(social.commentGap(CompanionInstantLines.Event.RAIN) == 1500, "Quarter percent did not scale the pause");
        social.setCommentIntervalPercent(400);
        h.assertTrue(social.commentGap(CompanionInstantLines.Event.BLAST) == 9600, "Four hundred percent did not scale the pause");
        social.setCommentIntervalPercent(33);
        h.assertTrue(social.commentGap(CompanionInstantLines.Event.RAIN) == 1980, "An odd percent did not round down to ticks");
        social.setCommentIntervalPercent(0);
        h.assertTrue(social.commentGap(CompanionInstantLines.Event.RAIN) == 0, "Zero percent left a pause");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void returnReminderDelayWindowAndAbsenceFollowTheirSettings(GameTestHelper h) {
        h.assertTrue(CompanionRoad.returnDelayTicks(3) == 60 && CompanionRoad.returnDelayTicks(120) == 2400,
                "Seconds did not scale the reminder delay");
        h.assertTrue(CompanionRoad.returnWindowTicks(2) == 2400 && CompanionRoad.returnWindowTicks(60) == 72000,
                "Minutes did not scale the reminder window");
        long from = CompanionRoad.reminderFrom(1000, CompanionRoad.returnDelayTicks(3));
        h.assertTrue(CompanionRoad.reminderWaits(1059, from) && !CompanionRoad.reminderWaits(1060, from),
                "The reminder delay boundary moved");
        int window = CompanionRoad.returnWindowTicks(2);
        h.assertTrue(!CompanionRoad.reminderLate(from + window, from, window)
                && CompanionRoad.reminderLate(from + window + 1, from, window), "The reminder window boundary moved");
        h.assertTrue(CompanionHappeningEvents.absenceMillis(7) == 420_000L && CompanionHappeningEvents.absenceMillis(240) == 14_400_000L,
                "Minutes did not scale the absence");
        long absence = CompanionHappeningEvents.absenceMillis(5);
        h.assertTrue(!CompanionHappeningEvents.absent(absence, 0, absence) && CompanionHappeningEvents.absent(absence + 1, 0, absence),
                "Only an absence strictly longer than the setting is long");
        h.assertTrue(CompanionHappeningEvents.absenceMillis(OpenRouterConfig.DEFAULT_RETURN_REMINDER_MINUTES) == 30 * 60_000L
                && CompanionRoad.returnDelayTicks(OpenRouterConfig.DEFAULT_RETURN_REMINDER_DELAY_SECONDS) == 10 * 20
                && CompanionRoad.returnWindowTicks(OpenRouterConfig.DEFAULT_RETURN_REMINDER_WINDOW_MINUTES) == 5 * 60 * 20,
                "The return spans lost their usual defaults");
        h.succeed();
    }
}
