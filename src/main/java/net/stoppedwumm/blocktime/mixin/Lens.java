package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Phone;
import net.stoppedwumm.blocktime.SelfiePose;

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
        float y = yaw, p = pitch;
        float side = mc.player.getMainArm() == Arm.RIGHT ? 1 : -1;
        if (Phone.selfie) {
            var lens = SelfiePose.lens(p,side);
            thirdPerson = true;
            // Clip along the entire shoulder-to-lens offset, including the lateral component.
            setRotation(y + 180 + lens.yaw(), lens.elevation());
            moveBy(-clipToSpace(lens.distance()), 0, 0);
            setRotation(y + 180 + lens.yaw(), lens.elevation() + 14f);
        } else {
            setRotation(y + 180, -p);
            moveBy(-clipToSpace(.52f), 0, 0);
            setRotation(y, p);
            moveBy(0, -.10f, -.16f * side);
        }
    }
}
