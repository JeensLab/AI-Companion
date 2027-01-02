package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionPet;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionChatCommandsTests {
    private static final UUID PET = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @GameTest(template = "empty")
    public static void theNonWorkCommandLinesComeFromOnePlace(GameTestHelper h) {
        h.assertTrue("companion fishing_ask".equals(CompanionLocalCommands.FISHING_ASK), "The fishing ask command differs");
        h.assertTrue("companion fishing_decline".equals(CompanionLocalCommands.FISHING_DECLINE), "The fishing decline command differs");
        h.assertTrue("companion pet_reply ".equals(CompanionLocalCommands.PET_REPLY_PREFIX), "The pet reply prefix differs");
        h.assertTrue(("companion pet_reply " + PET + " CAT 7 да").equals(
                CompanionLocalCommands.petReply(PET, CompanionPet.CAT, 7, "да")), "The pet reply command differs");
        var point = CompanionLocalCommands.placePoint("дача");
        h.assertTrue(("companion place point дача").equals(point) && point.startsWith(CompanionLocalCommands.PLACE_POINT_PREFIX),
                "The place point command differs: " + point);
        h.assertTrue(!CompanionLocalCommands.cancelsPlans(CompanionLocalCommands.FISHING_ASK)
                && !CompanionLocalCommands.cancelsPlans(CompanionLocalCommands.FISHING_DECLINE)
                && !CompanionLocalCommands.cancelsPlans(CompanionLocalCommands.PET_REPLY_PREFIX + PET + " CAT 7 да")
                && !CompanionLocalCommands.cancelsPlans(point), "A non-work command cancels the plans");
        h.succeed();
    }
}
