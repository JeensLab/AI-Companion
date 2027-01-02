package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOrderViewTests {
    private static final String PICTURE = "eyes:1.0,2.0,3.0,45.0,10.0";

    @GameTest(template = "empty")
    public static void theViewIsCarriedBesideTheStepAndNeverWrittenIntoItsFields(GameTestHelper h) {
        var turn = new PlannedAction("row_turn", 0, 1, "left", "auto", "near_player");
        var picture = new CompanionOrderView(45F, PICTURE);
        h.assertTrue(PICTURE.equals(picture.slot(turn)), "The eye picture did not become the slot: " + picture.slot(turn));
        h.assertTrue("left".equals(picture.item(turn)), "The turn item changed: " + picture.item(turn));
        h.assertTrue(PICTURE.equals(picture.apply(turn).slot()), "The local fallback lost the picture");

        var pet = new PlannedAction("pet_location", 0, 1, "cat", "auto", "near_player");
        h.assertTrue("auto".equals(picture.slot(pet)), "The pet location took the picture: " + picture.slot(pet));
        h.assertTrue(picture.apply(pet) == pet, "The pet location step was rewritten");

        var boat = new PlannedAction("row_boat", 0, 1, "ride:sight", "auto", "near_player");
        var look = new CompanionOrderView(90F, "auto");
        h.assertTrue("ride:sight:90.0".equals(look.item(boat)), "The heading was not added to the course: " + look.item(boat));
        h.assertTrue("auto".equals(look.slot(boat)), "The own look changed the slot: " + look.slot(boat));
        h.assertTrue("ride:sight:90.0".equals(look.apply(boat).item()), "The local fallback lost the heading");
        h.assertTrue(PICTURE.equals(picture.slot(boat)), "The picture did not become the boat slot: " + picture.slot(boat));
        h.assertTrue("ride:sight".equals(picture.item(boat)), "The picture rewrote the boat item: " + picture.item(boat));
        h.succeed();
    }
}
