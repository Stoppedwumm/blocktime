package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Phone;
import net.stoppedwumm.blocktime.SelfiePose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;

@Mixin(HumanoidModel.class)
abstract class SelfieArm {
    @Inject(method="setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at=@At("TAIL"))
    private void blocktime$reach(HumanoidRenderState state, CallbackInfo ci) {
        if (!Phone.camera || !Phone.selfie || !(state instanceof AvatarRenderState avatar)) return;
        var player = Minecraft.getInstance().player;
        if (player == null || avatar.id != player.getId()) return;
        var model = (HumanoidModel<?>)(Object)this;
        var hand = avatar.mainArm == HumanoidArm.RIGHT ? model.leftArm : model.rightArm;
        hand.xRot = SelfiePose.armAngle(avatar.xRot);
        hand.yRot = 0;
        hand.zRot = 0;
    }
}
