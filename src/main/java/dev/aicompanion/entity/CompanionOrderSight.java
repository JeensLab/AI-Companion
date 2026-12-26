package dev.aicompanion.entity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

/**
 * The picture an order by sight was given over («плыви вон туда», «поставь метку по прицелу») when it was not the player's own look: he was
 * looking through the companion's eyes (CompanionCamera). The client takes it as the words are said, and it travels to the server as text in the
 * slot of the step; the model's plans cannot name one (CompanionPlanCodec). A slot without one means the player's own look, read by the server.
 */
public record CompanionOrderSight(Vec3 eye, float yaw, float pitch) {
    private static final String PREFIX = "eyes:";
    /** He goes on with his work while the words are recognised; a picture from farther off than this was not his. */
    private static final double DRIFT = 64;

    public static CompanionOrderSight of(Entity eyes) {
        return new CompanionOrderSight(eyes.getEyePosition(), eyes.getViewYRot(1), eyes.getViewXRot(1));
    }

    public String slot() { return PREFIX + eye.x + "," + eye.y + "," + eye.z + "," + yaw + "," + pitch; }

    static boolean valid(String slot) { return "auto".equals(slot) || picture(slot); }

    public static boolean picture(String slot) { return parse(slot) != null; }

    /** The refusal when nothing is in the middle. The mouse does not turn his head, so over his picture the player is not told to aim. */
    public static String missing(String slot, String byAim, String inPicture) { return picture(slot) ? inPicture : byAim; }

    /** The picture of this slot, or null when it holds none. */
    static CompanionOrderSight parse(String slot) {
        if (slot == null || !slot.startsWith(PREFIX)) return null;
        try {
            double[] n = Arrays.stream(slot.substring(PREFIX.length()).split(",", -1)).mapToDouble(Double::parseDouble).filter(Double::isFinite).toArray();
            return n.length != 5 ? null : new CompanionOrderSight(new Vec3(n[0], n[1], n[2]), (float) n[3], (float) n[4]);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    Vec3 look() { return Vec3.directionFromRotation(pitch, yaw); }

    boolean near(CompanionEntity companion, Level level) {
        return companion != null && companion.level() == level && companion.getEyePosition().distanceToSqr(eye) <= DRIFT * DRIFT;
    }
}
