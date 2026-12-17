package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Phone;
import net.stoppedwumm.blocktime.Activity;
import net.stoppedwumm.blocktime.SelfiePose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.world.entity.Avatar;

@Mixin(AvatarRenderer.class)
abstract class SelfieBody {
    @Inject(method="extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at=@At("TAIL"))
    private void blocktime$faceLens(Avatar player, AvatarRenderState state, float delta, CallbackInfo ci) {
        if (player==Minecraft.getInstance().player ?
            !(Phone.camera && Phone.selfie) : Phone.remote(state.id)!=Activity.SELFIE) return;
        // Turn only the rendered torso. Keep movement and server-facing rotations intact.
        state.bodyRot += state.yRot;
        var lens = SelfiePose.lens(state.xRot,state.mainArm == HumanoidArm.RIGHT ? 1 : -1);
        state.yRot = lens.yaw();
        state.xRot = SelfiePose.pitch(state.xRot);
    }
}
