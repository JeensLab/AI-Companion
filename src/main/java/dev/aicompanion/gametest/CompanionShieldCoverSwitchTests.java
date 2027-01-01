package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionAbilities;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionBodyguard;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.Set;

/** The switch «Прикрывать щитом по просьбе» off: no order, plan or save starts the cover, and the ordinary guard stays. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionShieldCoverSwitchTests {
    private static final String ORDER = "Олег, прикрой меня щитом";

    private CompanionShieldCoverSwitchTests() { }

    /** The words in chat: the ordinary guard, saying why; the shield stays in the bag. «Охраняй меня» is as ever. */
    @GameTest(template = "tall_tree", batch = "shield_cover")
    public static void switchedOffTheWordsAreTheOrdinaryGuard(GameTestHelper h) {
        var s = CompanionShieldCoverTests.scene(h, false);
        s.c.setItem(0, new ItemStack(Items.SHIELD));
        CompanionBodyguard.setOn(s.c, false);
        String said = s.order(ORDER);
        h.assertTrue(said.contains("выключено в настройках"), "Said: " + said);
        h.assertTrue(s.c.isProtecting() && !covers(s) && s.c.getOffhandItem().isEmpty(), "The cover started");
        s.c.setFollowing(true);
        said = s.order("Олег, защищай меня");
        h.assertTrue(s.c.isProtecting() && !covers(s) && !said.contains("щит"), "The ordinary guard: " + said);
        h.succeed();
    }

    /** The same from a step of the model's plan. */
    @GameTest(template = "tall_tree", batch = "shield_cover")
    public static void switchedOffAPlanStepIsTheOrdinaryGuard(GameTestHelper h) {
        var s = CompanionShieldCoverTests.scene(h, false);
        s.c.setItem(0, new ItemStack(Items.SHIELD));
        CompanionBodyguard.setOn(s.c, false);
        String said = "";
        for (PlannedAction a : CompanionPlanCodec.parsePlan(JsonParser.parseString("{\"steps\":[{\"action\":\"protect\",\"item\":\"shield\"}]}")))
            said = CompanionEvents.executeAction(s.player, a.type(), a.item(), a.count(), a.slot()).message();
        h.assertTrue(said.contains("выключено в настройках"), "Said: " + said);
        h.assertTrue(s.c.isProtecting() && !covers(s) && s.c.getOffhandItem().isEmpty(), "The cover started");
        h.succeed();
    }

    /** A save with the cover under way, loaded with the switch off: the guard alone comes back. */
    @GameTest(template = "tall_tree", batch = "shield_cover")
    public static void switchedOffASavedCoverIsNotTakenUp(GameTestHelper h) {
        var s = CompanionShieldCoverTests.scene(h, true);
        s.order(ORDER);
        CompoundTag saved = s.c.saveWithoutId(new CompoundTag());
        h.assertTrue(saved.getBoolean("ShieldCover"), "No cover in the save");
        saved.putBoolean("ShieldCoverOn", false);
        s.c.setFollowing(true);
        s.c.load(saved);
        h.assertTrue(s.c.isProtecting() && !covers(s), "The cover came back with the save");
        h.succeed();
    }

    /** Switched off while he covers: the guard stays, and he goes for the skeleton as on guard. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "shield_cover")
    public static void switchedOffWhileCoveringHeGuardsOn(GameTestHelper h) {
        var s = CompanionShieldCoverTests.scene(h, true);
        Mob skeleton = s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            if (h.getTick() == 100) {
                h.assertTrue(covers(s) && s.fromLine(skeleton) < .8 && skeleton.getHealth() == skeleton.getMaxHealth(), "Not covering before");
                CompanionBodyguard.setOn(s.c, false);
                h.assertTrue(s.c.isProtecting() && !covers(s), "The guard is lost or the cover stays");
            }
            if (h.getTick() > 100 && skeleton.getHealth() < skeleton.getMaxHealth()) h.succeed();
            if (h.getTick() == 500) h.fail("Still away from the skeleton, at " + s.c.position().subtract(s.origin));
        });
    }

    /** «Расскажи все умения»: with the switch off the shield phrase alone is gone. */
    @GameTest(template = "empty")
    public static void theCoverIsNamedOnlyWithTheSwitchOn(GameTestHelper h) {
        String command = CompanionLocalCommands.route("расскажи все умения", "Олег");
        var before = CompanionWorkCommands.workContext();
        try {
            CompanionWorkCommands.useWorkContext(CompanionWorkCommands.workContext().withShieldCoverOn(() -> true));
            Set<String> on = items(CompanionAbilities.answer(command));
            CompanionWorkCommands.useWorkContext(CompanionWorkCommands.workContext().withShieldCoverOn(() -> false));
            Set<String> off = items(CompanionAbilities.answer(command));
            h.assertTrue(on.remove("прикрываю тебя щитом от стрел") && on.equals(off), "The switch must remove only the cover phrase: " + off);
        } finally {
            CompanionWorkCommands.useWorkContext(before);
        }
        h.succeed();
    }

    /** Whether the cover is ordered, as the save tells it. */
    private static boolean covers(CompanionShieldCoverTests.Scene s) { return s.c.saveWithoutId(new CompoundTag()).getBoolean("ShieldCover"); }

    private static Set<String> items(String answer) {
        Set<String> items = new HashSet<>();
        for (String item : answer.substring(answer.indexOf(": ") + 2, answer.length() - 1).split("; ")) items.add(item.substring(item.indexOf(") ") + 2));
        return items;
    }
}
