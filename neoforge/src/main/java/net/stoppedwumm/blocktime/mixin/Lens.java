package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Phone;
import net.stoppedwumm.blocktime.SelfiePose;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class Lens {
    @Shadow private boolean detached;
    @Shadow private float yRot;
    @Shadow private float xRot;
    @Shadow private float roll;
    @Shadow protected abstract void setRotation(float yRot, float xRot, float roll);
    @Shadow protected abstract void move(float forward, float up, float left);
    @Shadow private float getMaxZoom(float distance) { throw new AssertionError(); }

    @Inject(method = "setup", at = @At("TAIL"))
    private void blocktime$lens(CallbackInfo ci) {
        var mc = Minecraft.getInstance();
        if (!Phone.camera || mc.player == null || detached) return;
        float y = yRot, p = xRot;
        float side = mc.player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        if (Phone.selfie) {
            var lens = SelfiePose.lens(p,side);
            detached = true;
            // Clip along the entire shoulder-to-lens offset, including the lateral component.
            setRotation(y + 180 + lens.yaw(), lens.elevation(), roll);
            move(-getMaxZoom(lens.distance()), 0, 0);
            setRotation(y + 180 + lens.yaw(), lens.elevation() + 14f, roll);
        } else {
            setRotation(y + 180, -p, roll);
            move(-getMaxZoom(.52f), 0, 0);
            setRotation(y, p, roll);
            move(0, -.10f, -.16f * side);
        }
    }
}
