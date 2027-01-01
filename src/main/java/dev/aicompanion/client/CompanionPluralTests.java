package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The shared Russian plural rule: one place for the forms every count in the mod used to write by hand. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPluralTests {
    @GameTest(template = "empty")
    public static void pluralCoversTheRussianBoundaries(GameTestHelper h) {
        h.assertTrue("блок".equals(CompanionNumbers.plural(1, "блок", "блока", "блоков")), "1");
        h.assertTrue("блока".equals(CompanionNumbers.plural(2, "блок", "блока", "блоков")), "2");
        h.assertTrue("блоков".equals(CompanionNumbers.plural(5, "блок", "блока", "блоков")), "5");
        h.assertTrue("блоков".equals(CompanionNumbers.plural(11, "блок", "блока", "блоков")), "11");
        h.assertTrue("блоков".equals(CompanionNumbers.plural(12, "блок", "блока", "блоков")), "12");
        h.assertTrue("блок".equals(CompanionNumbers.plural(21, "блок", "блока", "блоков")), "21");
        h.assertTrue("блока".equals(CompanionNumbers.plural(22, "блок", "блока", "блоков")), "22");
        h.assertTrue("блоков".equals(CompanionNumbers.plural(111, "блок", "блока", "блоков")), "111");
        h.assertTrue("блоков".equals(CompanionNumbers.plural(112, "блок", "блока", "блоков")), "112");
        h.assertTrue("11 блоков".equals(CompanionNumbers.blocks(11)), "blocks(11)");
        h.assertTrue("22 бревна".equals(CompanionStepReport.logs(22)), "logs(22)");
        h.assertTrue("21 лист".equals(CompanionStepReport.leavesWord(21)), "leavesWord(21)");
        h.assertTrue("11 секунд".equals(dev.aicompanion.entity.CompanionBreathBet.seconds(11)), "seconds(11)");
        h.succeed();
    }
}
