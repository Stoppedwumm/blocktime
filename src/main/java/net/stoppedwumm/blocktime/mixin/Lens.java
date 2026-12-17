package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Phone;

import net.minecraft.client.render.Camera;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Arm;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class Lens {
    @Shadow private boolean thirdPerson;
    @Shadow private float yaw;
    @Shadow private float pitch;
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void moveBy(float forward, float up, float left);
    @Shadow private float clipToSpace(float distance) { throw new AssertionError(); }

    @Inject(method = "update", at = @At("TAIL"))
    private void blocktime$lens(CallbackInfo ci) {
        var mc = MinecraftClient.getInstance();
        if (!Phone.camera || mc.player == null || thirdPerson) return;
        // Test the space in front of the player using vanilla's camera collision rays.
        float y = yaw, p = pitch;
        setRotation(y + 180, -p);
        float distance = clipToSpace(Phone.selfie ? 1.35f : .52f);
        moveBy(-distance, 0, 0);
        float side = mc.player.getMainArm() == Arm.RIGHT ? -1 : 1;
        if (Phone.selfie) {
            thirdPerson = true;
            moveBy(0, .04f, -.16f * side);
            setRotation(y + 180 - side * 7, 12 - p);
        } else {
            setRotation(y, p);
            moveBy(0, -.10f, .16f * side);
        }
    }
}
