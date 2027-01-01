package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionDeathBoard;
import dev.aicompanion.entity.CompanionDeathSpots;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

import static dev.aicompanion.gametest.DeathTestKit.place;
import static dev.aicompanion.gametest.DeathTestKit.setOut;
import static dev.aicompanion.gametest.DeathTestKit.settle;
import static dev.aicompanion.gametest.DeathTestKit.spawn;
import static dev.aicompanion.gametest.DeathTestKit.stack;
import static dev.aicompanion.gametest.DeathTestKit.walk;
import static dev.aicompanion.gametest.DeathTestKit.yard;

/** The places list shown to the player: numbering and forgetting one place. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDeathBoardTests {
    /** The number he says is the place's position in the settings list: the dearest first, and the list follows a taken place. */
    @GameTest(template = "empty")
    public static void theNumberHeSaysIsThePlacePositionInTheList(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        settle(c);
        yard(h, c, 12);
        BlockPos dearest = c.blockPosition().offset(6, 0, 0);
        var first = stack(h, dearest, new ItemStack(Items.DIAMOND, 4));
        UUID firstId = place(h, c, dearest, 60, first);
        BlockPos middle = c.blockPosition().offset(-4, 0, 0);
        var second = stack(h, middle, new ItemStack(Items.GOLDEN_APPLE, 2));
        UUID secondId = place(h, c, middle, 40, second);
        BlockPos last = c.blockPosition().offset(0, 0, 6);
        var third = stack(h, last, new ItemStack(Items.IRON_INGOT, 8));
        UUID thirdId = place(h, c, last, 20, third);
        var store = CompanionDeathSpots.get(h.getLevel().getServer());
        var list = CompanionDeathBoard.places(owner);
        h.assertTrue(list.size() == 3, "The list does not hold every place: " + list);
        h.assertTrue(list.get(0).number() == 1 && list.get(0).id().equals(firstId), "The dearest is not number one: " + list);
        h.assertTrue(list.get(1).number() == 2 && list.get(1).id().equals(secondId), "The second place is not number two: " + list);
        h.assertTrue(list.get(2).number() == 3 && list.get(2).id().equals(thirdId), "The last place is not number three: " + list);
        h.assertTrue(list.get(0).world().equals("world") && list.get(0).x() == dearest.getX() && list.get(0).z() == dearest.getZ(),
                "The list names another world or point: " + list.get(0));
        h.assertTrue(setOut(h, c), "He did not set out");
        h.assertTrue(c.deathTrip.lastLine().equals("Иду за вещами №1."), "He did not say the place's number: " + c.deathTrip.lastLine());
        h.assertTrue(c.deathTrip.spotId().equals(firstId), "He set out for another place: " + c.deathTrip.spotId());
        // The companion sets out again at once for the next place, so the walk is followed only until this one is gone.
        for (int tick = 0; tick < 600 && store.byId(c.getOwnerId(), firstId) != null; tick++) c.tick();
        h.assertTrue(first.isRemoved() || first.getItem().isEmpty(), "The dearest stack was not taken");
        // A place that is taken leaves the list, and the places after it move up a number.
        var after = CompanionDeathBoard.places(owner);
        h.assertTrue(after.size() == 2 && after.get(0).id().equals(secondId) && after.get(0).number() == 1,
                "The taken place stayed in the list or the numbers did not follow: " + after);
        h.succeed();
    }

    /** A place he has given up leaves the list, and the next place is spoken of by the number it has there now. */
    @GameTest(template = "empty")
    public static void theNumberIsTheListsWhenTheDearestIsGivenUp(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        settle(c);
        yard(h, c, 12);
        BlockPos dearest = c.blockPosition().offset(6, 0, 0);
        var first = stack(h, dearest, new ItemStack(Items.DIAMOND, 4));
        UUID firstId = place(h, c, dearest, 60, first);
        BlockPos second = c.blockPosition().offset(-5, 0, 0);
        var secondStack = stack(h, second, new ItemStack(Items.GOLDEN_APPLE, 2));
        UUID secondId = place(h, c, second, 40, secondStack);
        var store = CompanionDeathSpots.get(h.getLevel().getServer());
        h.assertTrue(CompanionDeathBoard.places(owner).get(1).number() == 2, "The second place was not number two to begin with");
        for (int i = 0; i < 5; i++) store.attempted(c.getOwnerId(), firstId);
        h.assertTrue(c.deathTrip.begin(), "He did not set out for the second place");
        // The given-up place left the list, so the place he set out for is number one there: he must say that number,
        // not the one it had before the drop.
        var after = CompanionDeathBoard.places(owner);
        h.assertTrue(after.size() == 1 && after.get(0).id().equals(secondId) && after.get(0).number() == 1,
                "The list did not follow the given-up place: " + after);
        h.assertTrue(c.deathTrip.lastLine().equals("Иду за вещами №1."),
                "The number is not the place's in the list: " + c.deathTrip.lastLine());
        h.assertTrue(c.deathTrip.spotId().equals(secondId), "He set out for another place: " + c.deathTrip.spotId());
        h.succeed();
    }

    /** The delete button's command forgets exactly the place it names: a neighbour stays, and the list follows. */
    @GameTest(template = "empty")
    public static void theDeleteCommandForgetsExactlyOnePlace(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        settle(c);
        yard(h, c, 12);
        BlockPos dearest = c.blockPosition().offset(6, 0, 0);
        var first = stack(h, dearest, new ItemStack(Items.DIAMOND, 4));
        UUID firstId = place(h, c, dearest, 60, first);
        BlockPos second = c.blockPosition().offset(-5, 0, 0);
        var secondStack = stack(h, second, new ItemStack(Items.GOLDEN_APPLE, 2));
        UUID secondId = place(h, c, second, 40, secondStack);
        var store = CompanionDeathSpots.get(h.getLevel().getServer());
        var shown = CompanionDeathBoard.places(owner);
        h.assertTrue(shown.size() == 2 && shown.get(1).id().equals(secondId), "The list does not show both places: " + shown);
        // The button sends the id of the row it stands on: number two, the golden apples.
        h.assertTrue(CompanionDeathBoard.forget(owner, shown.get(1).id()), "The delete was refused");
        h.assertTrue(store.byId(owner.getUUID(), secondId) == null, "The place the button named is still remembered");
        h.assertTrue(store.byId(owner.getUUID(), firstId) != null, "A neighbour place was forgotten with it");
        var after = CompanionDeathBoard.places(owner);
        h.assertTrue(after.size() == 1 && after.get(0).id().equals(firstId) && after.get(0).number() == 1,
                "The list did not follow the delete: " + after);
        // A second press on the same row changes nothing.
        h.assertTrue(!CompanionDeathBoard.forget(owner, secondId), "An unknown place was reported forgotten");
        h.assertTrue(CompanionDeathBoard.places(owner).size() == 1, "A second press took another place");
        h.succeed();
    }
}
