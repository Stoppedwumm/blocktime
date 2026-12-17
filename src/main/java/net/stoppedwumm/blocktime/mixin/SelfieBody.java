package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Phone;
import net.stoppedwumm.blocktime.Activity;
import net.stoppedwumm.blocktime.SelfiePose;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.util.Arm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.entity.PlayerLikeEntity;

@Mixin(PlayerEntityRenderer.class)
abstract class SelfieBody {
    @Inject(method="updateRenderState(Lnet/minecraft/entity/PlayerLikeEntity;Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;F)V", at=@At("TAIL"))
    private void blocktime$faceLens(PlayerLikeEntity player, PlayerEntityRenderState state, float delta, CallbackInfo ci) {
        if (player==MinecraftClient.getInstance().player ?
            !(Phone.camera && Phone.selfie) : Phone.remote(state.id)!=Activity.SELFIE) return;
        // Turn only the rendered torso. Keep movement and server-facing rotations intact.
        state.bodyYaw += state.relativeHeadYaw;
        var lens = SelfiePose.lens(state.pitch,state.mainArm == Arm.RIGHT ? 1 : -1);
        state.relativeHeadYaw = lens.yaw();
        state.pitch = SelfiePose.pitch(state.pitch);
    }
}
