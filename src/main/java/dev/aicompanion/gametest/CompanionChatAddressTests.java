package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionChatAddress;
import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.OpenRouterConfig;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Idea KRPEW (#105): a line of the normal Minecraft chat reaches him only when it addresses him by the configured name.
 * The matcher is pure, so both directions are checked here without a client: what must fire and what must not.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionChatAddressTests {
    @GameTest(template = "empty")
    public static void anAddressIsTheNameAsAWholeWord(GameTestHelper h) {
        String name = CompanionIdentity.cleanName(OpenRouterConfig.COMPANION_NAME.getDefault());
        h.assertTrue("Олег".equals(name), "The default name is no longer «Олег»: " + name);
        // Punctuation around the name, any case, and the Russian case forms the idea asks for.
        for (String addressed : new String[]{
                "Олег, принеси воды", "олег принеси воды", "Олег!", "Эй, Олег?", "(Олег)", "— Олег, иди сюда",
                "Олега, принеси воды", "скажи Олегу", "с Олегом", "об Олеге", "Олег.", "Олег"}) {
            h.assertTrue(CompanionChatAddress.addresses(addressed, name), "An address is not heard: «" + addressed + "»");
        }
        // A message without the name, and the name inside another word, are not addresses.
        for (String notAddressed : new String[]{
                "принеси воды", "Олегович пришёл", "Олеговна", "Олежка", "Олег2", "СверхОлег", "пойдём, Олежек"}) {
            h.assertTrue(!CompanionChatAddress.addresses(notAddressed, name), "A non-address is heard: «" + notAddressed + "»");
        }
        h.succeed();
    }

    /** The name is the configured one: «Гриша» is caught, «Олег» is not, and a custom name keeps its own case forms. */
    @GameTest(template = "empty")
    public static void theConfiguredNameIsTheOneThatCounts(GameTestHelper h) {
        String custom = CompanionIdentity.cleanName("Гриша");
        h.assertTrue("Гриша".equals(custom), "The configured name is not kept: " + custom);
        for (String addressed : new String[]{"Гриша, иди сюда", "грише", "Гришу", "Гришей", "Эй, Гриша!"}) {
            h.assertTrue(CompanionChatAddress.addresses(addressed, custom), "The custom name is not heard: «" + addressed + "»");
        }
        h.assertTrue(!CompanionChatAddress.addresses("Олег, иди сюда", custom), "The old name is still heard");
        h.assertTrue(!CompanionChatAddress.addresses("Гришка", custom), "A diminutive of the custom name is heard");
        h.assertTrue(!CompanionChatAddress.addresses("Гриша2", custom), "The custom name with a digit is heard");
        h.assertTrue(CompanionChatAddress.addresses("Олег, принеси воды", "Олег") && !CompanionChatAddress.addresses("Олег, принеси воды", custom),
                "Renaming did not change what is caught");
        h.succeed();
    }

    /** «Слушать обычный чат» is on by default, and a disabled switch forwards nothing whatever the line says. */
    @GameTest(template = "empty")
    public static void theSwitchIsOnByDefaultAndOffForwardsNothing(GameTestHelper h) {
        h.assertTrue(OpenRouterConfig.LISTEN_NORMAL_CHAT.getDefault(), "«Слушать обычный чат» is off by default");
        String name = CompanionIdentity.cleanName(OpenRouterConfig.COMPANION_NAME.getDefault());
        h.assertTrue(CompanionChatAddress.shouldForward("Олег, принеси воды", name, true), "An address is not forwarded with the switch on");
        h.assertTrue(!CompanionChatAddress.shouldForward("Олег, принеси воды", name, false), "A disabled switch still forwarded an address");
        h.assertTrue(!CompanionChatAddress.shouldForward("принеси воды", name, true), "A line without the name was forwarded");
        h.assertTrue(!CompanionChatAddress.shouldForward("принеси воды", name, false), "A disabled switch forwarded a line without the name");
        h.assertTrue(!CompanionChatAddress.shouldForward(null, name, true), "A null line was forwarded");
        h.assertTrue(!CompanionChatAddress.shouldForward("Олег", null, true), "A null name was matched");
        h.succeed();
    }
}
