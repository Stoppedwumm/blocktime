package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Phone;
import net.stoppedwumm.blocktime.SelfiePose;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.util.Arm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;

@Mixin(BipedEntityModel.class)
abstract class SelfieArm {
    @Inject(method="setAngles(Lnet/minecraft/client/render/entity/state/BipedEntityRenderState;)V", at=@At("TAIL"))
    private void blocktime$reach(BipedEntityRenderState state, CallbackInfo ci) {
        if (!Phone.camera || !Phone.selfie || !(state instanceof PlayerEntityRenderState avatar)) return;
        var player = MinecraftClient.getInstance().player;
        if (player == null || avatar.id != player.getId()) return;
        var model = (BipedEntityModel<?>)(Object)this;
        var hand = avatar.mainArm == Arm.RIGHT ? model.leftArm : model.rightArm;
        hand.pitch = SelfiePose.armAngle(avatar.pitch);
        hand.yaw = 0;
        hand.roll = 0;
    }
}
