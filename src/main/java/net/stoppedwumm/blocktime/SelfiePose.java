package net.stoppedwumm.blocktime;

/** Player model coordinates are in blocks before the avatar renderer's 15/16 scale. */
public final class SelfiePose {
    public static final float REACH = .64f, GRIP = .156f;
    private static final float SCALE = 15f/16, SHOULDER = 5f/16;
    private SelfiePose() {}

    public static float pitch(float degrees) { return Math.clamp(degrees,-43f,36f); }
    public static float armAngle(float degrees) {
        return (float)Math.toRadians(pitch(degrees)-94f);
    }

    public record Lens(float distance, float yaw, float elevation) {}

    public static Lens lens(float degrees, float side) {
        double angle = armAngle(degrees);
        double forward = -REACH*Math.sin(angle);
        double horizontal = Math.hypot(forward,SHOULDER);
        // Lens at screen row 17, relative to the phone's center at row 122.
        double height = (GRIP + 105*.00175 - REACH*Math.cos(angle))*SCALE - .33;
        return new Lens((float)Math.hypot(horizontal*SCALE,height),
            (float)Math.toDegrees(Math.atan2(-side*SHOULDER,forward)),
            (float)Math.toDegrees(Math.atan2(height,horizontal*SCALE)));
    }
}
