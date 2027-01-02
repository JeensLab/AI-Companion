package dev.aicompanion.client;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionPickUp;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlanCodecStepTests {
    private static final List<CompanionPickUp.Drop> DROPS = List.of(
            new CompanionPickUp.Drop("minecraft:coal", "Уголь", 1),
            new CompanionPickUp.Drop("minecraft:coal_block", "Угольный блок", 1));

    @GameTest(template = "empty")
    public static void theModelPickIsValidatedByTheCodecAsAOneStepPlan(GameTestHelper h) {
        var ask = new CompanionPickUpCommands.Ask("уголь", 64);
        var chosen = CompanionPickUpCommands.chosen(ask, DROPS, "minecraft:coal_block");
        h.assertTrue(chosen != null && "minecraft:coal_block".equals(chosen.item()) && chosen.count() == 64,
                "The valid pick did not pass the codec: " + chosen);
        h.assertTrue(CompanionPickUpCommands.chosen(new CompanionPickUpCommands.Ask("уголь", 65), DROPS, "minecraft:coal") == null,
                "A step over the codec count limit was executed");
        h.assertTrue(CompanionPickUpCommands.chosen(ask, List.of(new CompanionPickUp.Drop("not an id", "X", 1)), "not an id") == null,
                "A step with an invalid item id was executed");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theModelGuideIsCheckedBeforeItBecomesALocalOffer(GameTestHelper h) {
        h.assertTrue(refused(() -> CompanionPlanCodec.parsePlan(JsonParser.parseString(
                        "{\"steps\":[{\"action\":\"offer_death_guide\",\"count\":2}]}"))),
                "The codec accepted an internal offer step from the model");
        h.assertTrue(refused(() -> CompanionPlanCodec.validateStep(new PlannedAction("offer_death_guide", 0, 2, ""))),
                "The codec validated an internal offer step from the model");
        var offer = CompanionChatActions.localDeathAction(new PlannedAction("guide_death", 0, 2, ""));
        h.assertTrue("offer_death_guide".equals(offer.type()) && offer.count() == 2 && offer.item().isEmpty(),
                "A valid model guide step did not become a local offer: " + offer);
        h.assertTrue(refused(() -> CompanionPlanCodec.validateStep(new PlannedAction("guide_death", 0, 11, ""))),
                "An offer over the death list was accepted");
        h.assertTrue(refused(() -> CompanionChatActions.localDeathAction(new PlannedAction("guide_death", 0, 11, ""))),
                "A local offer over the death list was accepted");
        h.assertTrue(refused(() -> CompanionPlanCodec.validateStep(new PlannedAction("guide_death", 0, 1, "дача"))),
                "A death order with an item was accepted");
        h.assertTrue(refused(() -> CompanionPlanCodec.parsePlan(JsonParser.parseString(
                        "{\"steps\":[{\"action\":\"recall_death\"},{\"action\":\"come\",\"count\":1}]}"))),
                "A death order beside another step was accepted");
        h.succeed();
    }

    private static boolean refused(Runnable action) {
        try {
            action.run();
            return false;
        } catch (IllegalStateException refused) {
            return true;
        }
    }
}
