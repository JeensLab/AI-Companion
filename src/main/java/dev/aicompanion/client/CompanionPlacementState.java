package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionBuildPlacement;
import dev.aicompanion.entity.CompanionFoundation;
import dev.aicompanion.entity.CompanionFoundation.Material;
import net.minecraft.core.BlockPos;

/**
 * The pure placement state of one ghost session: rotation, height offset, pinned spot, the foundation size and
 * material, the linked house and the preview request in flight. Movement, rotation and the preview answers are applied
 * here without Minecraft, keys or rendering, so a GameTest can check them; {@link CompanionGhostPlacement} owns the
 * widgets, keys and meshes and delegates every decision to this state.
 */
final class CompanionPlacementState {
    static final int ROTATIONS = 4;
    static final int DEFAULT_FOUNDATION_SIZE = 5;
    /** The estimate before the server has answered: the window shows «считаю…». */
    static final int UNESTIMATED = -2;
    private static final int ESTIMATE_MOVED_TICKS = 5;
    private static final int ESTIMATE_SETTLED_TICKS = 20;

    private int rotation, heightOffset;
    private BlockPos spot;
    private boolean locked;
    private int foundationWidth = DEFAULT_FOUNDATION_SIZE, foundationDepth = DEFAULT_FOUNDATION_SIZE;
    private Material foundationMaterial = Material.DIRT;
    private CompanionFoundation.Proposal foundationFor;
    private int foundationEstimate = UNESTIMATED, estimateTicks;
    private CompanionFoundation.Plan lastEstimate;
    private CompanionBuildPlacement.Preview preview;
    private int requestId;

    void close() {
        requestId++;
        preview = null;
        spot = null;
        foundationFor = null;
        lastEstimate = null;
        foundationEstimate = UNESTIMATED;
        rotation = heightOffset = 0;
        locked = false;
    }

    int rotation() { return rotation; }

    /** Turns the ghost by {@code steps} quarters; a foundation has one size, so it does not turn. */
    boolean rotate(int steps, boolean foundationSelected) {
        if (foundationSelected) return false;
        int next = Math.floorMod(rotation + steps, ROTATIONS);
        if (next == rotation) return false;
        rotation = next;
        preview = null;
        return true;
    }

    int heightOffset() { return heightOffset; }

    void raise() { heightOffset++; }

    void lower() { heightOffset--; }

    boolean locked() { return locked; }

    BlockPos spot() { return spot; }

    void setSpot(BlockPos value) { spot = value; }

    /** A nudge pins the centre where it moved; the height stays relative to the ground while aiming. */
    void nudge(BlockPos delta) {
        locked = true;
        spot = spot.offset(delta);
    }

    /** The follow key: the centre returns to the player's look and the height to the ground. */
    void followPlayer() {
        locked = false;
        heightOffset = 0;
    }

    /** A house to place after its foundation: its corner centre, rotation and height are pinned. */
    void pinAt(BlockPos spot, int rotation) {
        this.spot = spot;
        this.rotation = rotation;
        heightOffset = 0;
        locked = true;
    }

    boolean foundationLinked() { return foundationFor != null; }

    int foundationWidth() { return foundationFor == null ? foundationWidth : foundationFor.plan().width(); }

    int foundationDepth() { return foundationFor == null ? foundationDepth : foundationFor.plan().depth(); }

    int foundationEstimate() { return foundationEstimate; }

    Material foundationMaterial() { return foundationMaterial; }

    void adjustFoundation(boolean width, int by) {
        if (foundationLinked()) return;
        if (width) foundationWidth = Math.clamp(foundationWidth + by, CompanionFoundation.MIN_SIZE, CompanionFoundation.MAX_SIZE);
        else foundationDepth = Math.clamp(foundationDepth + by, CompanionFoundation.MIN_SIZE, CompanionFoundation.MAX_SIZE);
    }

    void toggleFoundationMaterial() {
        foundationMaterial = foundationMaterial == Material.DIRT ? Material.COBBLESTONE : Material.DIRT;
    }

    /** Ctrl+wheel swaps the sides of a square foundation; false when it is linked or already square. */
    boolean swapFoundationSides() {
        if (foundationLinked() || foundationWidth == foundationDepth) return false;
        int width = foundationWidth;
        foundationWidth = foundationDepth;
        foundationDepth = width;
        return true;
    }

    void linkFoundation(CompanionFoundation.Proposal value) { foundationFor = value; }

    void clearFoundationLink() { foundationFor = null; }

    CompanionFoundation.Proposal foundationFor() { return foundationFor; }

    CompanionFoundation.Plan foundationPlan(BlockPos corner) {
        return new CompanionFoundation.Plan(corner, foundationWidth(), foundationDepth(), foundationMaterial);
    }

    void beginFoundationPreview() {
        requestId++;
        estimateTicks = 0;
        lastEstimate = null;
        foundationEstimate = UNESTIMATED;
        preview = CompanionFoundation.preview(foundationWidth(), foundationDepth(), foundationMaterial);
    }

    /** True when the estimate may be asked for now; moves the delay on by one tick. */
    boolean estimateDue() { return estimateTicks-- <= 0; }

    /** Notes the plan the estimate was asked for; a moved plan is counted again after the shorter delay. */
    void beginEstimate(CompanionFoundation.Plan plan) {
        boolean moved = !plan.equals(lastEstimate);
        lastEstimate = plan;
        if (moved) foundationEstimate = UNESTIMATED;
        estimateTicks = moved ? ESTIMATE_MOVED_TICKS : ESTIMATE_SETTLED_TICKS;
    }

    void acceptEstimate(int estimate) { foundationEstimate = estimate; }

    int beginPreviewRequest() { return ++requestId; }

    int requestId() { return requestId; }

    boolean isCurrentRequest(int id) { return requestId == id; }

    CompanionBuildPlacement.Preview preview() { return preview; }

    void setPreview(CompanionBuildPlacement.Preview value) { preview = value; }

    void clearPreview() { preview = null; }

    /** The corner of the ghost: the linked foundation's own corner, or the centre shifted by the offset and height. */
    BlockPos corner() {
        if (foundationLinked()) return foundationFor.plan().corner();
        return spot.offset(-preview.sizeX() / 2, heightOffset, -preview.sizeZ() / 2);
    }
}
