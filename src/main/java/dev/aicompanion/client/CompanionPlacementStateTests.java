package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionFoundation;
import dev.aicompanion.entity.CompanionFoundation.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlacementStateTests {
    private static final BlockPos SPOT = new BlockPos(10, 64, 10);

    @GameTest(template = "empty")
    public static void rotationHeightAndNudgeStayWithinTheirBounds(GameTestHelper h) {
        var state = new CompanionPlacementState();
        h.assertTrue(!state.rotate(1, true), "A foundation turned");
        h.assertTrue(state.rotation() == 0, "The refused turn changed the rotation");
        h.assertTrue(state.rotate(1, false) && state.rotation() == 1, "A quarter turn right did not turn");
        h.assertTrue(state.rotate(3, false) && state.rotation() == 0, "Three quarters did not come back");
        h.assertTrue(!state.rotate(4, false) && state.rotation() == 0, "A full turn was not a no-op");
        state.raise();
        state.raise();
        state.lower();
        h.assertTrue(state.heightOffset() == 1, "The height offset is wrong: " + state.heightOffset());
        state.setSpot(SPOT);
        state.nudge(new BlockPos(2, 0, -1));
        h.assertTrue(state.locked() && state.spot().equals(SPOT.offset(2, 0, -1)), "The nudge did not pin the moved spot");
        state.followPlayer();
        h.assertTrue(!state.locked() && state.heightOffset() == 0, "Following did not return the height to the ground");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theFoundationSizeMaterialAndLinkFollowTheRules(GameTestHelper h) {
        var state = new CompanionPlacementState();
        h.assertTrue(state.foundationWidth() == CompanionPlacementState.DEFAULT_FOUNDATION_SIZE
                && state.foundationDepth() == CompanionPlacementState.DEFAULT_FOUNDATION_SIZE, "The default foundation is not square");
        h.assertTrue(state.foundationMaterial() == Material.DIRT, "The default material is not dirt");
        state.adjustFoundation(true, 100);
        state.adjustFoundation(false, -100);
        h.assertTrue(state.foundationWidth() == CompanionFoundation.MAX_SIZE
                && state.foundationDepth() == CompanionFoundation.MIN_SIZE, "The size bounds were not kept: "
                + state.foundationWidth() + "×" + state.foundationDepth());
        state.toggleFoundationMaterial();
        h.assertTrue(state.foundationMaterial() == Material.COBBLESTONE, "The material did not change");
        state.adjustFoundation(true, -CompanionFoundation.MAX_SIZE);
        state.adjustFoundation(false, CompanionFoundation.MAX_SIZE);
        h.assertTrue(state.swapFoundationSides() && state.foundationWidth() == CompanionFoundation.MAX_SIZE
                && state.foundationDepth() == CompanionFoundation.MIN_SIZE, "The sides did not swap: "
                + state.foundationWidth() + "×" + state.foundationDepth());
        h.assertTrue(state.swapFoundationSides() && state.foundationWidth() == CompanionFoundation.MIN_SIZE
                && state.foundationDepth() == CompanionFoundation.MAX_SIZE, "The sides did not swap back");
        state.adjustFoundation(true, CompanionFoundation.MAX_SIZE);
        h.assertTrue(!state.swapFoundationSides() && !state.foundationLinked(), "Equal sides reported a change");
        state.linkFoundation(new CompanionFoundation.Proposal(new CompanionFoundation.Plan(SPOT, 7, 4, Material.COBBLESTONE), null));
        h.assertTrue(state.foundationLinked() && state.foundationWidth() == 7 && state.foundationDepth() == 4, "The linked house did not set the size");
        h.assertTrue(!state.swapFoundationSides(), "A linked foundation swapped its sides");
        h.assertTrue(state.foundationPlan(new BlockPos(3, 4, 5)).equals(
                new CompanionFoundation.Plan(new BlockPos(3, 4, 5), 7, 4, Material.COBBLESTONE)), "The plan differs");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void previewRequestsAndEstimatesFollowTheirBudgetsAndEpochs(GameTestHelper h) {
        var state = new CompanionPlacementState();
        state.setSpot(SPOT);
        state.beginFoundationPreview();
        h.assertTrue(state.preview() != null && state.corner().equals(SPOT.offset(-2, 0, -2)), "The corner of the 5×5 foundation is wrong: " + state.corner());
        state.raise();
        h.assertTrue(state.corner().equals(SPOT.offset(-2, 1, -2)), "The corner ignored the height offset: " + state.corner());
        int first = state.beginPreviewRequest();
        h.assertTrue(state.isCurrentRequest(first), "The new request is not current");
        int second = state.beginPreviewRequest();
        h.assertTrue(!state.isCurrentRequest(first) && state.isCurrentRequest(second), "An old request stayed current");
        state.close();
        h.assertTrue(!state.isCurrentRequest(second), "A closed session kept the request current");
        h.assertTrue(state.spot() == null && state.rotation() == 0 && state.heightOffset() == 0 && !state.locked(), "Close left stale state");
        var plan = state.foundationPlan(SPOT);
        h.assertTrue(state.estimateDue(), "A fresh estimate was not due");
        state.beginEstimate(plan);
        h.assertTrue(state.foundationEstimate() == CompanionPlacementState.UNESTIMATED, "A moved plan kept the old estimate");
        int waited = 0;
        while (!state.estimateDue()) waited++;
        h.assertTrue(waited == 5, "The moved plan was not counted again after five ticks: " + waited);
        state.acceptEstimate(12);
        h.assertTrue(state.foundationEstimate() == 12, "The estimate was not accepted");
        state.beginEstimate(plan);
        h.assertTrue(state.foundationEstimate() == 12, "An unchanged plan lost its estimate");
        waited = 0;
        while (!state.estimateDue()) waited++;
        h.assertTrue(waited == 20, "The unchanged plan was recounted after " + waited + " ticks");
        h.succeed();
    }
}
